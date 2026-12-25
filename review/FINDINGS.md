# OfficeFloor framework review — findings and work list

Review run 2026-12-21 on `master` at `03b38f55d9`, by six parallel reviewers (Claude Fable 5.2),
one per subsystem. Work happens on branch `framework-review`.

This file is the single source of truth for the work. Any session picking this up: read
"How to work this list" first, then continue at the first item whose status is not `done`.

## How to work this list

Rule from Daniel (1.1): never change the meaning of what a client sent. Input that cannot be
represented or honoured is rejected with the appropriate status; it is never coerced, capped or defaulted.

Daniel quality-assures every change. For each finding, **one at a time**:

1. Re-read the code and confirm the finding still holds (line numbers drift as fixes land).
2. Consider the whole framework in running, not the isolated method: who else calls this code,
   which threads touch it (socket listener threads vs team threads vs managed object source
   threads), what the buffer/lock ownership rules are, and which other findings share the root cause.
3. Write a test in the module's normal test tree that fails for the reason in the finding. Run it; see it fail.
4. Write the fix. Run the new test plus the module's existing tests (not only the new test).
5. Report to Daniel, in this order: **the problem**, **the test code**, **the fix code**, and what was run.
6. **Stop and wait for Daniel's approval.** Do not start the next finding, and do not commit, until he approves.
7. On approval: commit (one commit per finding), then update this file — set the status,
   add the commit hash and any notes — and move to the next.

Statuses: `todo` · `in-progress` (test/fix in working tree, awaiting QA) · `done <commit>` ·
`wontfix <reason>` · `needs-decision` (Daniel must decide design first).

Verification levels of a finding as reported:
- **Checked** — the coordinating session read the code and it matches the report.
- **Reproduced** — the reviewer ran it in a scratch harness (sources in `review/harness/<area>/`).
- **By reading** — the reviewer read the code only.

Useful commands (offline, single module, single test):

    mvn -o -q -f server/officeserver_default/pom.xml test -Dtest=SomeTest -DfailIfNoTests=false
    ./build-local.sh        # install everything, no tests
    ./test-local.sh         # CI-equivalent, without stress tests

`review/harness/` holds the reviewers' scratch programs. They ran against `target/classes`
outside Maven; treat them as a starting point for the real test, then delete each once its
finding is `done`. Delete the whole `review/` directory when the list is finished.

Path shorthands used below:
- `SD/` = `server/officeserver_default/src/main/java/net/officefloor/server/`
- `SV/` = `server/officeserver/src/main/java/net/officefloor/server/`
- `EX/` = `core/officeframe/src/main/impl/net/officefloor/frame/impl/execute/`
- `WEB/` = `web/officeweb/src/main/impl/net/officefloor/web/`
- `CMP/` = `activity/officecompose/src/main/impl/net/officefloor/activity/compose/`

---

## Group 1 — Socket server: cross-connection data leaks and denial of service

Shared background for 1.2–1.4: a pooled read `StreamBuffer` is not owned by one request. It can
hold bytes of several pipelined requests, and the parser/request objects (lazy headers, URI,
entity) keep referencing it after parsing. Releasing it to `ThreadLocalStreamBufferPool` while any
such request is still executing lets another connection's read overwrite it. Fix these with one
consistent ownership rule rather than three local patches; decide the rule in 1.2 and apply it in 1.3 and 1.4.

### 1.1 Content-Length overflow hangs a listener thread — `done 6e932020a0`
- **Where:** `SD/buffer/StreamBufferByteSequence.java:647-673` (`toLong`), `SD/http/parse/HttpRequestParser.java:591-598`, `SD/buffer/StreamBufferScanner.java:457-461` (`scanBytes`).
- **Level:** Checked + Reproduced (`harness/socket/Fuzz.java`).
- **Problem:** `toLong` has no overflow check; a 20-digit value wraps negative. Negative passes `contentLength > maxEntityLength`; `scanBytes(negative)` → `createByteSequence((int) n)` moves `currentBufferStartPosition` backwards.
- **Scenario:** `GET / HTTP/1.1\r\nContent-Length: 18446744073709551560\r\n\r\n` (56 bytes) wraps to -56 = request length; `parse()` returns true forever on the same bytes. Listener spins in `while (parse()) handleRequest(...)`; other connections on that listener starve; heap grows to OOM. Other negative values re-parse earlier buffer bytes (a previous request's body) as a new request.
- **Fix direction:** reject overflow in `toLong`; reject `contentLength < 0` in the parser; guard `scanBytes` against negatives.
- **Done:** `toLong` takes a second factory and **fails** when all characters are digits but the value is beyond a long — it never alters the value (Daniel rejected saturating at `Long.MAX_VALUE`: the meaning of the header must never change). Invalid characters still take precedence (411). The parser passes one per-parser `exceptionEntityTooLarge` supplier for both beyond-long and `> maxEntityLength`, answering 413 with the existing message. `scanBytes` throws `IllegalArgumentException` on a negative count. Tests: `tooLong_ContentLengthBeyondLong`, `nonIntegerContentLengthValueBeyondLong` (parser, x3 buffer modes), `toMaxLong`, `toLongWithLeadingZeros`, `toLongBeyondLong`, `invalidLongBeyondLong` (byte sequence), `scanNegativeBytes` (scanner). Module `officeserver_default`: 498 tests pass.
- **Noticed, not changed:** `toLong` passes the digit offset (`character - '0'`), not the character, to the exception factory; the only caller ignores it. `maxEntityLength` is a `long` but `scanBytes` casts to `int` for data in previous buffers, so a configured max above `Integer.MAX_VALUE` is unsafe.

### 1.2 Pipelined request buffers released while an earlier request still reads them — `done 20ccfcd2d4`
- **Where:** `SD/SocketManager.java:1252-1259` (`unsafeWriteResponse`), with `1566-1570` and `1679`.
- **Level:** Checked + Reproduced (`harness/socket/Srv.java` T1).
- **Problem:** once the current read buffer fills it is attached to the next request that completes parsing, and released when that request's response is written — before the in-order check.
- **Scenario:** one connection sends `POST /slow` (100-byte body, handled on another thread) then pipelined `GET /fast` with ~10KB headers. `/fast` answers synchronously, releasing the 8K buffer holding `/slow`'s headers and body; another connection's read reuses it. `/slow` echoed another connection's `Authorization` header. A parse-failure 400 releases the same way.
- **Fix direction:** release `socketRequest.headRequestBuffer` only in the in-order compaction loop when `this.head` advances past that request (~line 1381), or reference-count buffers per request.
- **Ownership rule (decided here; apply in 1.3 and 1.4):** a filled read buffer is pushed to `releaseRequestBuffers` when the next read starts a new buffer, and is attached to the *next* `SocketRequest` created. That request is at or after every request with bytes in the buffer (all requests wholly inside a buffer are handed over during that buffer's own `handleRead`, before it is pushed). So the buffer is free once that request **and all earlier requests** have written their response — i.e. when `head` advances past it in the in-order compaction loop.
- **Done:** release loop moved from the top of `unsafeWriteResponse` into the compaction loop just before `this.head = this.head.next`. New test `PipelineRequestBufferSocketManagerTest.requestBuffersKeptUntilEarlierPipelinedRequestsRespond` (production `ThreadLocalStreamBufferPool`, 16-byte buffers, two connections): before the fix request 1 read `ZZZZ…` (the other connection's bytes) instead of `AAAA…`. Module `officeserver_default`: 499 tests pass, including the buffer-management tests that assert every buffer is returned.
- **Not covered by this fix:** HTTPS (the parser reads the unwrap buffer, 1.3) and client disconnect (1.4). The early `return` at "no response yet" is 1.8.

### 1.3 HTTPS plaintext buffer released while the parser still references it — `done a17ced3f36`
- **Where:** `SD/ssl/SslSocketServicerFactory.java:662-668`; related dead branch at 593 and 600 chains `currentAppToWrapBuffer` where `currentUnwrapToAppBuffer` is meant (becomes live once the release is removed).
- **Level:** Checked + Reproduced (`Srv.java` ST2, ST3; ST7 shows >8192-byte records unaffected).
- **Scenario A:** headers in one TLS record, 100-byte body in the next, synchronous handler → LIFO pool returns the same buffer, body unwrapped at position 0 over the headers; request never completes, no response.
- **Scenario B:** one-record `POST` handled on another thread while other HTTPS connections are active → handler's entity is another connection's bytes.
- **Fix direction:** do not release after `service()`; keep as current unwrap buffer until full, then hand to the request for release under the 1.2 rule.
- **Done:** in `SslSocketServicer.process` the unwrap buffer is no longer released after `service()`. Further records are unwrapped onto the end of the same buffer (delegate gets `bytesProduced` and `isNewBuffer` only for the buffer's first data). When full — or when a record does not fit in what remains — it is retired to `previousRequestBuffers`, which the existing in-order release in `write` frees under the 1.2 rule. The dead branch that chained `currentAppToWrapBuffer` is gone (`retireUnwrapToAppBuffer`). An unpooled overflow buffer is wrapped once (`ServiceUnpooledStreamBuffer`) and kept, so its identity is stable for the parser. `release()` now also frees `previousRequestBuffers`. The "input not fully consumed" check moved after the final unwrap. Tests: `SslRequestBufferSocketManagerTest.requestAcrossTlsRecords` and `.requestBytesKeptWhileServicingRequest` (pre-fix the latter read another connection's TLS handshake bytes). Module: 501 tests pass.
- **Noticed, not changed:** (a) `process()` is re-entered from inside the delegate's `service()` when a handler responds synchronously (write → `requestHandler.execute` runs inline on the listener thread → `process`), so the HTTP parser can be re-entered inside its own parse loop — pre-existing. (b) `socketToUnwrapBuffers` holds duplicates of the socket read buffer without copying; if `process` returns early (handshake task running) they can outlive the read buffer's release. (c) `HttpServicer.service` ignores `isNewBuffer` and relies on buffer identity.

### 1.4 Client disconnect releases buffers of requests still executing — `done 437e11eeb6`
- **Where:** `SD/SocketManager.java:775-778` → `terminteSelectionKey` → `releaseStreamBuffers` (1613-1633).
- **Level:** Reproduced (`Srv.java` T10, T5).
- **Scenario:** client sends `POST` (60-byte body) and closes while the handler is on another thread; handler reads another connection's request as its entity (`processManager.cancel()` does not stop a running function). Also: a client that half-closes after sending (`shutdownOutput`) gets no response for an async request.
- **Fix direction:** on terminate leave in-flight requests' buffers alone; release when that request's `write()` arrives or its process completes. Consider treating read EOF as "stop reading" while responses are pending.
- **Done:**
  - `SocketManager.AcceptedSocketServicer.terminate(isShuttingDown)` replaces the body of `releaseStreamBuffers()`. Response-side buffers (compacted, write chain, queued responses) are released at once and each request is cancelled. Request-side buffers (read buffer, `releaseRequestBuffers`, each request's `headRequestBuffer`, and the `SocketServicer`'s) are released only if no request is still being serviced (`SocketRequest.isResponseWritten` false) or the listener is shutting down. Otherwise the connection is added to `SocketListener.terminatedServicingConnections` and `SocketServicer.terminate()` (new default method) is called.
  - `unsafeWriteResponse` on a terminated connection discards (releases) the response and, once the last request has written, calls `releaseRequestStreamBuffers()` → `SocketServicer.release()`. This also fixes the 1.10 item "response buffers arriving for an already-terminated connection are never released".
  - Listener shutdown releases everything still in `terminatedServicingConnections` (existing tests leave requests unanswered and assert all buffers returned).
  - `SslSocketServicer.terminate()` sets `isTerminated`: `process()` does nothing further, and an application response arriving afterwards is released and passed down as `write(null, null)` so `SocketManager` sees the request as written.
  - `releaseRequestStreamBuffers()` is deliberately re-runnable: terminating inside a read lets the read loop obtain one more buffer before it finds the channel closed.
  - Relies on: a cancelled process still writes a response when it ends (`ProcessCancelledEscalation` → the connection's `FlowCallback` → `flushResponseToHttpResponseWriter`). A request that never writes keeps its buffers until listener shutdown.
  - Tests: `TerminatedConnectionRequestBufferSocketManagerTest` (plain and TLS × production pool for the leak, mock pool for release once responded). Pre-fix: read `ZZZZ…` from the other connection; mock pool reported an unreleased buffer. Module: all pass.
- **Half-close:** split out as 1.11 (Daniel, 2026-12-21).

### 1.5 `Transfer-Encoding` ignored — request smuggling behind a proxy — `done a8a257f8e8`
- **Where:** `SD/http/parse/HttpRequestParser.java` (HEADERS/ENTITY states).
- **Level:** Checked (no `chunked`/`Transfer-Encoding` handling under `server/*/src/main`).
- **Problem:** a chunked request is treated as zero-length; its chunk data is parsed as the next pipelined request (TE.CL desync). Duplicate `Content-Length` accepted (last wins); `Content-Length :` with space before the colon accepted via `headerName.trim()`.
- **Decision (Daniel, 2026-12-21):** reject for now; implement chunked decoding later (recorded as 1.12).
- **Part A — parser rejections. Done 05bdf168d1:** in `HttpRequestParser`: any `Transfer-Encoding` header → 501 "Transfer-Encoding is not supported"; a second `Content-Length` with a different value → 400 "Conflicting Content-Length headers" (same value repeated is accepted); white space or tab between a header name and its colon → 400 (was trimmed and accepted). Tests in `AbstractHttpRequestParserTestCase` (x3 buffer modes): `transferEncodingNotSupported`, `transferEncodingNotSupportedWithContentLength`, `conflictingContentLengths`, `conflictingZeroContentLength`, `repeatedSameContentLength`, `whiteSpaceBetweenHeaderNameAndColon`, `tabBetweenHeaderNameAndColon`. Module: 526 tests, 0 failures, 26 skipped.
- **Part B — close the connection after a parse failure. Done a8a257f8e8:**
  - **Confirmed by running (pre-fix):** all bytes in one read → one 501, connection left open with the parser in a failed state. Further bytes in a later read → a second 501 for the one request (more responses than requests), connection still open.
  - New `RequestHandler.closeConnectionAfterResponses()` (socket thread only), implemented in `SocketManager.AcceptedSocketServicer`: no further `handleRequest` (throws `IllegalStateException`); further data is read but discarded (not passed to the `SocketServicer`; the read buffers holding request data are moved to `releaseRequestBuffers` and kept until termination, a fresh buffer is re-used for discarding); requests already handled keep being serviced and their responses go out in order; once `head`, `compactedResponseHead` and `writeResponseHead` are all empty the output is shut down (`unsafeShutdownOutputOnceResponded`, checked after each flush, after an `OP_WRITE` drain, and when the operation is called outside a read); the connection terminates when the client closes (read EOF).
  - Why not close straight after the responses: closing with unread client data makes the OS reset the connection, which can lose the error response. This matters most for exactly these rejections (a body the server refuses to read).
  - `AbstractHttpServicerFactory.HttpServicer.service`: on parse failure calls `handleRequest` for the error response then `closeConnectionAfterResponses()`; ignores all data once `parseFailure` is set. Applies to every parse failure (400/413/414/431/501...).
  - `readOps()` always reads while closing after responses (discarding creates no requests, and reading is how the client's close is seen, so in-flight requests are still cancelled on disconnect).
  - Tests: `HttpServerSocketManagedObjectSourceTest` `closeConnectionAfterParseFailure`, `closeSecureConnectionAfterParseFailure`, `respondToRequestsBeforeParseFailure`, `discardDataAfterParseFailure` (all failed pre-fix); `AbstractSocketManagerTestCase` `closeConnectionAfterResponses`, `closeConnectionAfterDelayedResponses`, `issueIfHandleRequestOnceClosingConnectionAfterResponses` (x8 pool/TLS variants; new API so no pre-fix run). Module: 554 tests, 0 failures, 26 skipped.
  - **Not done / noticed:** (a) no deadline on the wait for the client to close, nor for a request that never responds: belongs with 1.7 (idle timeout); (b) TLS: output is shut down without a TLS `close_notify` (same as every existing server-side close path); (c) the error response carries no `Connection: close` header; (d) with stack traces off, `HttpException.writeHttpResponse` writes no `Content-Length` (already listed in Group 5), which is now at least delimited by the close for parse failures; (e) this operation is what 1.11 (half-close) needs: on read EOF, stop reading and close after responses.

### 1.6 No write backpressure — `done f97036c28d`
- **Where:** `SD/SocketManager.java:1219-1221` (`readOps`), 1384-1389, 1442-1458.
- **Level:** Reproduced (`Srv.java` T8).
- **Problem:** `activeSocketRequests` is decremented on compaction, not on socket write; `writeResponseHead` grows unbounded for a client that never reads. 3000 pipelined `GET /big` (63KB sent, 100KB responses), nothing read → 327MB direct memory.
- **Fix direction:** count queued-but-unwritten response bytes/buffers per connection and drop `OP_READ` above a threshold; decrement on socket write.
- **Part A — stop reading while the socket is full. Done 50154e939d:** `AcceptedSocketServicer.readOps()` returns 0 while `writeOps != 0` (a write did not fit in the socket, so responses are queued); the compaction path that re-enables reading now uses `readOps()` instead of forcing `OP_READ`. Reading resumes when the `OP_WRITE` drain completes (existing code). No threshold of its own: the kernel socket buffer is the threshold. Test `WriteBackpressureSocketManagerTest` (plain + TLS; one request at a time, 1MB responses, client not reading): pre-fix all 32 requests handled (32MB queued); post-fix reading stops, no further requests handled until the client reads, then all responses arrive intact. Module: all pass.
- **Part B — stop servicing requests already read. Done f97036c28d** (design approved by Daniel 2026-12-21):
  - Measured before: with Part A only, 3000 pipelined requests in one write, 100KB responses, client not reading → 1820 handled, 177MB queued. HTTP-level test pre-fix: 1000 of 1000 serviced (plain), 909 (TLS).
  - `HttpServicer` parses the next request only while `requestHandler.isReadingInput()`; new `SocketServicer.resume()` (default no-op) continues with data already held.
  - `SocketManager`: `isReadHalted` set whenever reading goes off (write blocked, or `maxActiveSocketRequests` reached); `unsafeResumeServicing()` re-enables reading and calls `resume()` in a loop until the servicer has consumed its data or is halted again. Called only from listener top level: after an `OP_WRITE` drain, at the end of `handleRead`, and via the socket-runnable pipe when compaction drops below the request maximum outside servicing. **Invariant: the servicer is never given new data while it holds unserviced requests** (needed by the HTTP scanner and by the buffer-ownership rule of 1.2-1.4). The read loop also stops when halted (`isContinueReading`).
  - Responses written during a read are flushed during the read once more buffers are queued than fill the socket send buffer (`socketSendBufferCount`), so a client not reading is detected. A first version flushing after one buffer cost throughput and was replaced.
  - `maxActiveSocketRequests` is now a strict per-connection limit on pipelined requests being serviced.
  - TLS: `SslSocketServicer.resume()` resumes the delegate then continues `process()`; application data is not unwrapped while reading is halted.
  - **Pre-existing bug found and fixed here:** a request responding synchronously re-entered `process()` from inside the HTTP parse loop, which unwrapped the next TLS record and appended a new buffer to the parser mid-way ("Leading spaces for request invalid"). Test `securePipelinedRequestsSpanningRecords` (5000 pipelined requests over TLS) fails at 4546 responses on the code before 1.3 and at 50154e939d; fixed by `isDelegateServicing`.
  - Tests: `HttpServerSocketManagedObjectSourceTest` `stopServicingPipelinedRequestsWhileClientNotReadingResponses` (+secure), `securePipelinedRequestsSpanningRecords`; `WriteBackpressureSocketManagerTest` `stopHandlingPipelinedRequestsWhileClientNotReadingResponses` (+secure), `limitActivePipelinedRequests` (+secure). Module: 563 tests, 0 failures, 26 skipped. Stress set (`*Pipelining`, `*HeavyLoad`): 8 pass.
  - Benchmarks (laptop with other load, indicative only): three runs each, requests/sec. bytesPipelining after 132K/147K/164K vs before 150K/174K/168K; bufferPipelining after 140K/128K/162K vs before 152K/155K/157K; rawPipelining after 254K/265K/293K vs before 262K/256K/282K. Ranges overlap; a small cost on bytes/buffer pipelining is possible and not resolved by these runs. **Re-measure on a quiet machine.**
  - Noticed, not changed: `fileHeavyLoad` stress test needs ~290s of its 300s limit on this laptop on unchanged code; a client that half-closes or never reads holds the halted connection until an idle timeout exists (1.7).

### 1.7 No idle/header-read timeout; unbounded leading CRLFs retain read buffers — `done 31944876f0`
- **Where:** `SD/SocketManager.java:1566-1570` + `HttpRequestParser` LEADING_CRLF loop.
- **Level:** By reading.
- **Problem:** filled read buffers are only released via `handleRequest`; an endless stream of `\r\n` never yields a request, so every 8K buffer stays chained. No idle or header-read deadline anywhere in `SocketManager`.
- **Fix direction:** cap leading CRLFs; release fully consumed buffers the parser no longer references; idle/read deadline sweep (the 50ms select tick exists).
- **Decision (Daniel, 2026-12-21):** at most 16 blank lines before a request; idle timeout default 60 seconds (0 disables).
- **Done:**
  - `HttpRequestParser`: `MAX_LEADING_BLANK_LINES = 16`, counted per request (`leadingBlankLineCount`, kept across reads); the 17th → 400 "Too many blank lines before request", which closes the connection via the 1.5 path. This bounds the buffers held by blank lines, so no separate buffer release was needed.
  - `SocketManager`: new constructor arguments `idleTimeout` (seconds) and `Clock<Long>` (seconds; the existing constructor disables the timeout). **Time comes from the framework `Clock` (Daniel, 2026-12-21), so tests set the time and do not wait.** Each listener reads the clock once per select (only when enabled); connections stamp `lastActivityTime` from that on data received, data sent, and a request writing its response. Data discarded after `closeConnectionAfterResponses` is not activity. `closeIdleConnections()` runs when the clock's second changes and terminates connections with no request awaiting its response (`head == null`) and no activity for the timeout.
  - `HttpServerSocketManagedObjectSource`: clock from `mosContext.getClock`; system property `officefloor.socket.idle.timeout` (seconds), default `DEFAULT_IDLE_TIMEOUT` = 60. The socket manager is a singleton, so it uses the clock of the first HTTP source started. `createSocketManager(strategy, capture)` keeps working with a system clock.
  - Covers: connection never sending; idle keep-alive; partial request; client not reading responses (1.6); client not closing after a parse failure (1.5). Never closes a connection with a request being serviced.
  - Tests: `AbstractHttpRequestParserTestCase` `maximumLeadingBlankLines`, `tooManyLeadingBlankLines`, `onlyBlankLines` (latter two fail pre-fix); `IdleTimeoutSocketManagerTest` (7 tests, time controlled via `AbstractSocketManagerTester.currentTimeSeconds`, whole class about 0.6s); `HttpServerSocketManagedObjectSourceTest.closeIdleConnection` (`MockClockFactory`, 0.08s). Idle tests use new configuration, so have no pre-fix run. Module: 580 tests, 0 failures, 26 skipped.
- **Not done:** no separate header-read deadline, so a client sending one byte just inside every idle period keeps its connection (bounded in size by the header and entity limits); a request that never responds keeps its connection (no request timeout here); other modules' tests not run against the new 60s default. The framework clock only advances with its monitor (see 6.9), so a connection may be closed up to that interval late.

### 1.8 Early `return` skips the flush — `done 4e72a8be81`
- **Where:** `SD/SocketManager.java:1284-1289`. **Level:** Reproduced (T6).
- **Problem:** when the next pipelined request has no response yet, `return` bypasses `bulkFlushWrites` at 1393-1397. Pipelined `/async` then `/slow` (2s): first response byte after 2059ms.
- **Fix direction:** `break` instead of `return` so the flush check runs.
- **Done:** `break` in the compaction loop of `SocketManager.unsafeWriteResponse`, so the responses compacted for earlier requests are flushed (bulk flush, or the mid-read flush check from 1.6). Test `AbstractSocketManagerTestCase.sendResponseWhileNextPipelinedRequestBeingServiced` (x8 pool/TLS variants): pre-fix (plain, production pool) the first response was not received within the 10s client timeout. Module: 588 tests, 0 failures, 26 skipped.
- **Noticed, not changed:** a request is treated as "no response yet" while both its header writer and buffers are null, so a request that writes an empty response (`write(null, null)`) on a live connection never lets the pipeline advance. `isResponseWritten` (added in 1.4) could replace this check, but the TLS layer may write to the same request more than once, so it needs its own look.

### 1.9 Compaction consumes the caller's `ByteBuffer` — `done 684ecc1a7f`
- **Where:** `SD/SocketManager.java:1344`; `SV/stream/impl/BufferPoolServerOutputStream.java:187`. **Level:** Reproduced (T9).
- **Problem:** `pooledBuffer.put(buffer)` advances the app's unpooled buffer position. A handler writing a static cached `ByteBuffer` returns the body once, then `204 No Content` forever; two listeners race on it.
- **Fix direction:** `buffer.duplicate()` in `BufferPoolServerOutputStream.write(ByteBuffer)` or at compaction.
- **Done:** `buffer.duplicate()` in `BufferPoolServerOutputStream.write(ByteBuffer)` (the one place a handler's buffer enters a response; `ServerWriter.write(ByteBuffer)` and the `ProcessAware*` wrappers delegate to it). Done there rather than at compaction so every server implementation is covered and the socket/TLS write paths (which also move the position) need no change. Tests: `BufferPoolServerOutputStreamTest.byteBufferNotChangedBySending` (officeserver) and `HttpServerSocketManagedObjectSourceTest.writeCachedByteBufferForManyResponses` (officeserver_default); both fail pre-fix (second response was 204 with no content). Modules: officeserver 188 tests / 0 failures / 18 skipped; officeserver_default 589 / 0 / 26 skipped.
- **Cost:** one small object per `write(ByteBuffer)`. Callers that already duplicate now duplicate twice; harmless, their `duplicate()` can be removed later.

### 1.10 Socket server low-severity items — `done 350c741dce`
- `SD/SocketManager.java:487`: `this.socketSendBufferSize = socketReceiveBufferSize;` ignores the constructor argument. **Checked.**
- `SD/SocketManager.java:1004-1026`: if `safelyHandleEvent` throws an uncaught type, the rest of the drained batch is dropped (other connections' queued responses lost). Plausible. Fix: per-event try/catch closing only the offending connection.
- `SD/SocketManager.java` `terminate`/`unsafeWriteResponse`: file buffers dropped on close never get `callback.complete(file, false)` (file descriptor leak). By reading. (Response buffers arriving for a terminated connection are now released — fixed in 1.4.)
- `SD/buffer/StreamBufferByteSequence.java:523`: `low > 10` should be `> 9`; `%3:` decodes as if `:` were a hex digit. By reading.
- `SD/buffer/StreamBufferScanner.java:197`: `bufferLongByteCount < currentBufferScanStart` heuristic misfires for a keep-alive request at non-zero offset with first read < 8 bytes; results still correct in fuzz. By reading.
- **Done** — all five confirmed with a failing test first:
  - Send buffer: `SocketManager` now uses the `socketSendBufferSize` argument. No change with defaults (send defaults to the receive size). Test `ConnectionFailureSocketManagerTest.sendBufferSizeAsConfigured`.
  - Dropped batch: a `ResponseHeaderWriter` throwing a `RuntimeException` was caught by the key loop against the *pipe's* key, which is ignored silently: the remaining queued responses (other connections) were lost and the failing connection was left open. Now each event is handled in its own try/catch; safe-write and flush handlers close only the offending connection. Test `responseFailureDoesNotLoseResponsesOfOtherConnections`.
  - File callbacks: new `StreamBufferUtil.releaseUnwritten(head)` (officeserver) notifies `complete(file, false)` then releases; used in `SocketManager.terminate`, the response-after-terminated path, and the TLS servicer (`release()` and response-after-terminated). TLS `release()` also now releases `currentAppToWrapBuffer` (responses queued for encryption were never released). Plain `complete(file, true)` now runs after the buffer is moved off the write list, so a throwing callback cannot be notified twice. Tests `notifyFileNotWritten…` (4, plain and TLS).
  - `%3:`: `low > 9`. Test `StreamBufferByteSequenceTest.onlyHexadecimalDigitsInUriEncoding` (every printable character in both digit positions).
  - **Scanner `buildLong` — was a real bug, not low severity.** With bytes of the long already built, and the long not at the start of the buffer, a later call read the long from the scan start and skipped the built bytes. A keep-alive request after another request, whose first read had fewer than 8 bytes, was serviced with a different method: `GEGET /x` was serviced as `GET /x`. Fix: read directly only when no bytes are built (`bufferLongByteCount == 0`); otherwise append as before. Tests `StreamBufferScannerTest.buildLongOverMultipleReadsIntoSameBufferNotAtStart` and new `FragmentedFollowingRequestHttpRequestParserTest`.
  - Modules: officeserver 188 tests / 0 failures / 18 skipped; officeserver_default 598 / 0 / 26 skipped. Stress set not run.
- **Noticed, not changed:** TLS encrypts a whole file response into memory regardless of how fast the client reads (and calls `complete(file, true)` once encrypted, not once sent), so a large file to a slow TLS client is held in memory — the 1.6 write backpressure does not cover it. TLS `complete(file, true)` is still called before the buffer is moved on, so a throwing callback there could be notified twice. `StreamBufferScanner.skipBytes` of fewer bytes than are built leaves `currentBufferScanStart` before the remaining built bytes; the parser never does this, not tested.

### 1.11 Half-closed client gets no response for a request still being serviced — `deferred`
- **Where:** `SD/SocketManager.java` read loop (`bytesRead < 0` → `terminteSelectionKey`).
- **Level:** Reproduced (`harness/socket/Srv.java` T5).
- **Problem:** a client that sends its request and then shuts down only its sending side (`shutdownOutput`, e.g. `printf ... | nc`) is terminated on read end-of-stream, exactly as a full close. If the handler answers later on another thread the response is discarded. A handler answering on the listener thread normally gets its response out first, though a response larger than the socket buffer is cut off.
- **Fix direction:** treat end-of-stream as "stop reading": drop `OP_READ`, let requests being serviced respond, then close once the responses are written (or a write fails). Cost: a client that has really gone away is no longer cancelled until a write fails.
- **Decision (Daniel, 2026-12-21):** separate finding, low priority, behaviour left alone for now. Before fixing, check whether the load balancer in front of OfficeAssistant deployments half-closes.
- **Checked 2026-12-21 (read `~/OfficeCloud/docs/design.md`, `decisions.md`, `~/OfficeAssistant/docs/architecture.md`):** there is no load balancer in front of the socket server. Deployed applications run on Lambda behind a function URL and CloudFront, through OfficeCloud's own Lambda HTTP server (`officecloud_lambda`), which takes events and does not use `officeserver_default` sockets at all. The socket server is used locally: OfficeAssistant's own web server on `localhost:7878` and applications run on the person's computer, reached by a browser, which does not half-close. ECS with a load balancer is "later, if needed". So only command-line clients (`nc`, scripts) are affected. **Decision (Daniel, 2026-12-21): deferred; revisit if `officecloud_ecs` is built.**
- **Wider note for the review:** in AWS the shared code is `officeserver` (streams, headers, `ProcessAwareServerHttpConnectionManagedObject`) and the framework core, not the socket server. Group 1 socket fixes protect local runs and OfficeAssistant itself; 1.9 (`BufferPoolServerOutputStream`) also applies on Lambda.

### 1.12 Implement chunked request decoding — `deferred`
- **Decision (Daniel, 2026-12-21): deferred.** Proposed behaviour, not yet agreed, for when it is picked up:
  - Accept only `Transfer-Encoding: chunked` exactly (case-insensitive, HTTP/1.1). Any other coding or list (`gzip, chunked`) stays 501.
  - `Transfer-Encoding` together with `Content-Length` → 400 (the request-smuggling case; RFC 9112 allows closing after, rejecting is stricter).
  - Decoded entity limited by the existing max entity length → 413 as soon as the running total exceeds it. Chunk-size line limited in length; invalid hex or overflow → 400.
  - Chunk extensions: ignored, as RFC 9112 requires for unrecognised extensions, within the line limit.
  - Trailer fields: cannot be represented (headers are already final and merging trailers into headers is forbidden unless the field allows it) → proposal 501 "Trailers are not supported". Alternative: read and discard, which RFC 9110 permits.
  - Entity presented to the handler as one `ByteSequence` of the chunk data only; `Content-Length` is not invented.
  - Not needed on Lambda (bodies arrive whole in the event); matters for the socket server only.
- **Decision (Daniel, 2026-12-21):** `Transfer-Encoding` is rejected with 501 for now (1.5); implement chunked decoding later.
- **Scope when done:** decode `Transfer-Encoding: chunked` request bodies in `HttpRequestParser` (chunk-size line with hex overflow check, chunk extensions, trailers, total size against `maxEntityLength`); reject any other transfer coding with 501; reject `Transfer-Encoding` together with `Content-Length` (400); only for HTTP/1.1.

---

## Group 2 — Remotely triggerable from one request

### 2.1 Route matching backtracks polynomially — `done f2f18bc19f`
- **Where:** `WEB/route/ParameterWebRouteNode.java:148-173`. **Level:** Checked + Reproduced (`harness/web/`).
- **Problem:** `{param}` matches across `/` and recurses at every candidate terminator: ~O(n^k) for k parameters; each attempt allocates a substring, decodes and creates an `HttpArgument`. Route `/orgs/{org}/repos/{repo}/issues/{n}/comments` with `/orgs/o` + `/repos/a/issues/a` × k: 1.7KB → 0.44s, 3.4KB → 5.6s, 6.8KB → 88s. Also `GET /user/1/orders/x` matches `/user/{id}` with `id="1/orders/x"`.
- **Fix direction:** parameter matches a single segment (stop at `/`, `?`, `#`), explicit opt-in for rest-of-path wildcard; defer decoding and `HttpArgument` creation until a leaf matches. Behaviour change — confirm with Daniel. Also fixes 5.9.
- **Done — performance only, matching rules unchanged:**
  - The existing rules are deliberate and tested (`{path}` matching the whole path, `/prefix{}`, `{filename}.png`, non-greedy with back-out), so single-segment parameters were **not** done; that is a separate decision for Daniel (see below).
  - New `WebRouteMatchState`: remembers, per request, each (parameter node, path index) that did not match. Whether a node matches from an index does not depend on how the earlier path was matched, so it is attempted once. Created only when a route has a parameter; its table only when a second or later parameter fails.
  - New `WebRoutePathValue` (start/end into the path) replaces creating a substring, decoding it and creating an `HttpArgument` for every candidate value. `LeafWebRouteNode` decodes and creates the arguments once the route matches.
  - Tests in `AbstractWebRouterTest` (run with and without context path): `testNoMatchWithManyCandidateParameterValues` (3.4KB path, must be under 1s; pre-fix 6.4s), `testMatchWithManyCandidateParameterValues`, `testDecodeParameterValue`, `testOnlyDecodeParameterValuesOfMatchedRoute` (last three pass pre-fix too; they pin behaviour).
  - Measured after (noisy laptop, includes warm-up): 1.7KB 13-28ms, 3.4KB 29-85ms, 6.8KB 34-147ms (was 88s), 17KB about 200ms. A first version with only the remembering still did not finish a 68KB path in 10 minutes because of the per-candidate substrings; hence the second part.
  - Module `web/officeweb`: 474 tests, 0 failures.
- **Moved to 2.7:** `GET /user/1/orders/x` still matches `/user/{id}` with `id="1/orders/x"`. Changing a parameter to stop at `/` would break the tested uses above unless there is an explicit rest-of-path form.

### 2.2 Response header injection through headers, cookies and status message — `done 132e0bb08b`
- **Where:** `SV/http/HttpHeaderValue.java:52`, `SV/http/HttpHeaderName.java:59`, `SV/http/WritableHttpCookie.java:232-267`, `SV/stream/StreamBuffer.java:187,307`, `SV/http/HttpStatus.java:493`. **Level:** Checked (header value) + Reproduced (`harness/http-api/Scratch.java`).
- **Problem:** nothing rejects CR/LF. `addHeader("X-A", "v\r\nSet-Cookie: evil=1")` reaches the wire. Cookies are written with `(byte) char` truncation: `setCookie("n", "v\u010D\u010AX-Injected: 1")` emits CR LF even if the app strips `\r\n`. `;` in a cookie value unchecked. `AbstractHttpServicerFactory.java:282` feeds `IOException.getMessage()` into `new HttpStatus(code, msg)`.
- **Fix direction:** validate in `HttpHeaderName`/`HttpHeaderValue`/`HttpStatus` constructors (reject < 0x20 except HTAB in values, and 0x7F; names RFC 7230 tokens); validate in `WritableHttpCookie` (ctor, `setValue`, `setDomain`, `setPath`, `addExtension`); in `StreamBuffer.write(CharSequence)`/`getAppendable` throw or substitute `?` for chars > 0x7F.
- **Done:**
  - New `SV/http/HttpContentValidator`: rejects with `IllegalArgumentException` (never strips or replaces; message gives the character code and index, not the text).
    - Header name, cookie name: RFC token characters only, not empty.
    - Header value, status message: visible US-ASCII, space and tab only.
    - Cookie value, domain, path, extension: visible US-ASCII and space, except `;`. `null` domain/path still means unset.
  - Applied in the constructors of `HttpHeaderName`, `HttpHeaderValue`, `HttpStatus` and in `WritableHttpCookie` (constructor, `setValue`, `setDomain`, `setPath`, `addExtension`). Being in the constructors, it covers every server implementation (socket, Lambda, servlet), not only the socket writer. `StreamBuffer.write(CharSequence)` left unchanged: everything that reaches it for the response head is now validated as US-ASCII.
  - `AbstractHttpServicerFactory`: an `IOException` from servicing no longer puts its message in the status line (`new HttpException(INTERNAL_SERVER_ERROR, ex)`).
  - Test `SV` `ResponseInjectionTest` (7 tests; the 5 rejection tests fail pre-fix, the 2 valid-content tests pass both ways).
  - Modules: officeserver 195 / 0 failures / 18 skipped; officeserver_test 18 / 0; officeserver_default 598 / 0 / 26 skipped; web/officeweb 474 / 0. Other modules not run.
- **Behaviour changes (approved by Daniel 2026-12-21):** (1) non-ASCII in a header value, status message or cookie is now an exception; before, a header value was sent with `?` in place of each such character and a cookie with the low byte of each character. (2) `;` in a cookie value is an exception. (3) Space, comma, quote and backslash in cookie values are still allowed although RFC 6265 excludes them; browsers accept them and they cannot inject.

### 2.3 Malformed `Cookie` header throws on every cookie access — `done 29a0b7bb69`
- **Where:** `SV/http/impl/MaterialisingHttpRequestCookies.java:203-215`. **Level:** Checked + Reproduced.
- **Problem:** `Cookie: a="` throws `StringIndexOutOfBoundsException` (lone `"` matches as open and close; guard at :209 compares to `nameStart` not `valueStart`). `head` never cached so every call throws → 500 for every request from that browser.
- **Fix direction:** strip quotes only when `valueEnd - valueStart >= 2`; guard `valueEnd < valueStart`.
- **Related, same file :150-151:** `cookieCount++` runs when `createCookie` rejects (`Cookie: =x; a=b` → `length()==2`, `cookieAt(1)` throws). Cookies are prepended so iteration is reversed and `getCookie` returns the last duplicate; `getCookie` uses `equalsIgnoreCase` (names are case-sensitive); response-side `ProcessAwareHttpResponseCookies.getCookie:330` mismatches `safeSetCookie` which uses `equals`.
- **Part 1 done `a33c2efa10`:** quotes stripped only when the value has both an opening and a closing quote (length at least 2), so `a="` is the value `"`; the bogus `valueEnd <= nameStart` guard removed; a cookie is only counted when created, so `length()` matches. Tests in `MaterialisingHttpRequestCookiesTest`: `testOnlyOpeningQuote`, `testMalformedCookieAmongstCookies` (both `StringIndexOutOfBounds` pre-fix), `testNotCountCookieWithoutName` (count 2 not 1 pre-fix), plus `testUnclosedQuote`, `testOnlyClosingQuote`, `testQuotedEmptyValue` (pass pre-fix, pin behaviour). Module officeserver: 201 tests, 0 failures, 18 skipped.
- **Part 2 — decision (Daniel, 2026-12-21): change all three.** The three were: (a) cookies iterate in reverse of the header and `getCookie` returns the *last* duplicate; browsers send the most specific path first and other frameworks return the first; (b) `getCookie` ignores case on request and response sides although cookie names are case-sensitive, and response `safeSetCookie` uses `equals`; (c) a cookie with an empty value (`a=`) is dropped unless quoted (`a=""`).
- **Part 2 done:** cookies kept in header order (appended), so `getCookie` returns the first of a name, as the `HttpRequestCookies` javadoc already said; `getCookie` compares names exactly on request and response sides; a cookie with an empty value (`a=`, `a=   `, trailing `a=`) is provided with value `""`. Tests: `MaterialisingHttpRequestCookiesTest` `testFirstCookieOfSameName`, `testCookieNameCaseSensitive`, `testEmptyValue`, `testSpacesOnlyValue`, existing `testMultipleCookies` and `testMalformedCookieAmongstCookies` expectations changed to header order; `ProcessAwareHttpResponseCookiesTest.cookieNameCaseSensitive`. All seven fail on the part 1 code. Modules: officeserver 206, officeserver_test 18, officeserver_default 598, web/officeweb 474, all 0 failures. Callers of `getCookie` in the repo (session id, redirect cookie, JWT tutorials) use fixed names; not run: their modules beyond officeweb.

### 2.4 Stack traces sent to clients by default — `done c1274c3a1d`
- **Where:** `SV/http/HttpServer.java:263-264`. **Level:** Checked.
- **Fix direction:** default `http.include.stacktrace` to false. Behaviour change — tutorials/tests relying on it need the property set.
- **Checked 2026-12-21, nothing changed (trial reverted), awaiting Daniel's decision:**
  - The default is in two places: `HttpServer.java:264` (property default `true`) and `HttpServerSocketManagedObjectSource.isIncludeEscalationStackTrace = true`.
  - In AWS it is already off: `OfficeCloudLambda` passes `false` when creating the connection. OfficeCloud `docs/decisions.md` item 31 suggests (not yet agreed) keeping it on locally.
  - Trial of default `false` over officeserver, officeserver_test, officeserver_default, web/officeweb: only `AbstractHttpServerImplementationTestCase.handleError` (expects the stack trace as the body) and `teamPressureOverload` (expects the failure message in the 503 body) fail. That test case is shared by every server implementation module, so those two would need the property set, or their expectations changed. Other server implementations, tutorials and remaining web modules were not run.
  - With it off, an unhandled failure gives the status line and an empty body; the failure is still printed to `System.err`.
- **Decision (Daniel, 2026-12-21): default off, local runs opt in.**
- **Working tree (awaiting QA, not committed):** both defaults now `false` (`HttpServer` property default, `HttpServerSocketManagedObjectSource` field). `AbstractHttpServerImplementationTestCase`: `handleError` and `teamPressureOverload` set `http.include.stacktrace=true` (`SystemPropertiesRule`); new `handleErrorNotSendingStackTraceByDefault` (500 with empty body). Wide run of every module depending on officeserver (`-pl server/officeserver -amd`, stress skipped): 56 modules built and tested with 0 test failures (servers, servlet, web, WoOF, security, JWT, OpenAPI, Thymeleaf, polyglot, tutorials); the Kotlin module could not compile in the sandbox (its compiler writes under `~/.local/share/kotlin`), so its tests were not run.
- **Local runs:** OfficeBuild runs an application locally through the Lambda handler (`FunctionRunner` → `OfficeCloudLambda`), which never sends stack traces, so nothing there needs to opt in. The opt-in (`-Dhttp.include.stacktrace=true` or the property) only concerns things run on the socket server directly.

### 2.5 JSON escalation responder sends raw exception messages — `done d183c19aed`
- **Where:** `web/officejson_default/src/main/java/net/officefloor/web/json/JacksonHttpObjectResponderFactory.java:90`. **Level:** Reproduced.
- **Fix direction:** generic message for 5xx; log detail server-side.
- **Found while confirming (2026-12-22):**
  - Nothing logged a failure in servicing: `ProcessAwareServerHttpConnectionManagedObject` takes the escalation as the flow callback and only writes the response. Applies to the socket server and to OfficeCloud's Lambda server (both use `ProcessAwareHttpResponse`). So after 2.4 (stack traces off) a failure was an empty 500 with no trace anywhere. The 2.4 report wrongly said failures were printed to `System.err`.
  - `HttpException` never reaches the JSON responder (`isOfficeFloorEscalation`), so the responder only sees other throwables: always 500, or 503 for overload. `new HttpException(status, "message")` sends the status and an empty body: the message is not sent anywhere (design gap, not changed).
- **Fix (committed):**
  - `ProcessAwareHttpResponse.logEscalation`: 5xx logged at SEVERE with the throwable (java.util.logging, logger named after the class); 4xx not logged; overload (`RejectedExecutionException`, `TeamOverloadException`) at FINE; failure of the escalation handler also logged.
  - `JacksonHttpObjectResponderFactory`: `{"error":"<status message>"}`, never the exception message or class name. `MockWoofServer.assertJsonError` expects the same.
  - Tests: `ProcessAwareHttpResponseTest` (6 log tests), `DefaultJsonTest` (3 error tests), `JacksonJsonTest.testJacksonException` expectation changed.

### 2.6 Malformed JWTs return 500; mixed key set rejects valid tokens — `done 72232dd16b`
- **Where:** `web/officejwt/.../JwtHttpSecuritySource.java:420,435,450,461,467,488`. **Level:** Reproduced (`harness/web/JwtProbe.java`).
- **Problem:** `Bearer hdr.%%%.sig` → "Illegal base64 character" 500; claims/header JSON `null` → NPE; `alg` `FOO` or `none` with signature → `valueOf` throws; `alg: HS256` vs RSA keys → validator ctor throws. With keys `[EC, RSA]` a valid RS256 token gets 500 (validator constructed outside the `try`); `[RSA, EC]` works.
- **Fix direction:** catch `IllegalArgumentException` around both base64 decodes; null-check; `SignatureAlgorithm.forName` in a try; move validator construction inside the `try`; preferably restrict algorithm to the key's family. Design gaps (not bugs): token without `exp` accepted indefinitely; `aud`/`iss` not checked.

- **Fix (committed):** `JwtHttpSecuritySource.authenticate`: null token, base64 decode failures (claims and header), JSON `null` claims/header, unknown algorithm (`SignatureAlgorithm.forName` in try) and validator construction (moved inside the `try`) all challenge with INVALID JWT. Tests: 9 added to `JwtHttpSecurityIntegrateTest` (all 9 failed before the fix, 8 of them with 500). Run: `-pl web/officejwt -amd` 7 modules, 142 tests, 0 failures. Not changed: design gaps (no `exp` accepted indefinitely; `aud`/`iss` not checked). Noticed: `multipleDecodeKeysActive` signs with key one both times, so never tested the second key (new `validWithKeysOfDifferentTypes` does).

### 2.7 Path parameter matches across `/` — `done 0cd5948aa1`
- **Where:** `WEB/route/ParameterWebRouteNode.java`, `WebRouterBuilder.java`. **Opened 2026-12-21 by Daniel from 2.1.**
- **Problem:** `{param}` runs to the next literal character of the route and may cross `/`: `GET /user/1/orders/x` matches `/user/{id}` with `id="1/orders/x"`. Spring, JAX-RS, ASP.NET Core, Go, Express, Rails, Django, FastAPI and the prefix-tree routers all match a single segment by default and need an explicit form for the rest of the path. People reason about which handler and which security rule a URL reaches on that basis.
- **Proposed direction (to confirm):** `{id}` stops at `/` (and `?`, `#`); keep parameters mixed within a segment (`{filename}.png`, `mix-{param}-in`); add an explicit rest-of-path form, for example `{*path}`, allowed only at the end.
- **Behaviour change.** Tested behaviours that would change: `{path}` matching the whole path, `/prefix{}` matching `/extra`, `{filename}.png` capturing a leading `/` (`AbstractWebRouterTest`).
- **First step:** find where WoOF itself, the tutorials, OfficeCloud and generated applications rely on those (only the router's own tests have been looked at), then report to Daniel before changing anything.
- **Usage check done 2026-12-22 (reported to Daniel, awaiting decision):**
  - Trial (parameter stops at `/`, trailing `/` still allowed; reverted) run over `-pl web/officeweb -amd`: 53 modules, 1622 tests; only 5 router tests fail (in both `ContextWebRouterTest` and `NoContextWebRouterTest`): `testMatchWholePath`, `testMatchOptions` (`{path}`), `testMatchingIgnoringRemaining` (`/prefix{}`), `testMatchExtension` (`{filename}.png` capturing the leading `/`), `testMatchWithManyCandidateParameterValues` (from 2.1, last parameter takes the rest). Nothing in WoOF, templates, security, REST, OpenAPI or the tutorials relies on crossing `/`. Kotlin not compiled (sandbox).
  - No main code in OfficeFloor, OfficeCloud, OfficeBuild, OfficeAssistant or OfficeBootstrap registers `{path}`, `/prefix{}` or `{name}.ext`; only tests do.
  - Generated applications define routes as files (`officefloor/rest/api/orders/{id}.GET.yml`, `.../{order}/receipt.GET.yml`): a parameter is a file or directory name, so one segment.
  - OfficeBuild `RequestRecorder.name` already matches by segment count, so it disagrees with the router today (`/api/orders/1/extra` is served by `{id}` but recorded as not of the API).
  - OfficeCloud registers only `/login/{provider}`; OfficeAssistant's route files have no parameters.

---

## Group 3 — Transactions and the execution core

### 3.1 Transaction commits when a governed function fails and a `FlowCallback` handles it — `done 035b8c4e21`
- **Where:** `EX/flow/FlowImpl.java:345-375`, `EX/function/ManagedFunctionContainerImpl.java:~1031`; only disregard-on-failure is `EX/thread/ThreadStateImpl.java:652-658`. **Level:** Reproduced (`harness/managed-objects/CallbackGovTest.java`).
- **Scenario:** A (not governed) calls `doFlow(B, callback)` same thread; B governed, throws; callback swallows. Result `enforced=true, disregarded=false`. Same flow with a spawned thread state → `disregarded=true`. No existing test pins either.
- **Decision needed from Daniel:** should a failure swallowed by a `FlowCallback` roll back? Related: an escalation handler function requiring the same governance keeps the transaction alive and it later commits.

- **Decision (Daniel, 2026-12-22):** roll back. In `ManagedFunctionContainerImpl.FlowCompletionImpl.flowComplete`, when the flow failed, disregard governance that is active but not required by the calling function, before running the callback. Governance the calling function itself requires is left alone. The escalation-handler case is finding 3.15.

### 3.2 Process completes twice on an unhandled failure — `done 12d4b91b47`
- **Where:** `EX/thread/ThreadStateImpl.java:660-689`, `EX/process/ProcessStateImpl.java:387`. **Level:** Checked + Reproduced (`harness/threading/DoubleCallbackTest.java`, `DoubleCompleteTest.java`).
- **Problem:** `handleEscalation` chains `this.complete()` before `spawnThreadState(..., true)`; failing thread leaves `activeThreads` so the process completes, then the escalation thread joins the completed process and completes it again. Process `FlowCallback`, `Executive.processComplete`, `ThreadLocalAwareExecutor.processComplete`, profiler all fire twice; process-scoped managed objects unload before the escalation handler runs.
- **Fix direction:** register the escalation thread state before completing the failing thread; add an already-complete guard in `ProcessStateImpl.threadComplete`.

### 3.3 `StackOverflowError` cancelling a flow with a pending spawn — `done 657d6e7211`
- **Where:** `EX/flow/FlowImpl.java:503`. **Level:** Checked + Reproduced (`SpawnThenThrowTest.java`).
- **Problem:** `FunctionLogicFunctionState.cancel()` returns `FlowImpl.this.cancel()`, which cancels each active function including itself. A function that calls `doFlow` on a spawn-thread flow and then throws gets `StackOverflowError`.
- **Fix direction:** `cancel()` returns an operation removing itself from `activeFunctions` and completing the flow if last. Must not return null until 3.4 is fixed — do 3.4 first.

### 3.4 `LinkedListSetPromise` drops work when a translate returns null — `done ede1bd661b`
- **Where:** `EX/function/LinkedListSetPromise.java:135, 244, 230`. **Level:** Checked + Reproduced in isolation (`LlsPromise.java`).
- **Problem:** :135 retry loop discards the translate result (entries `[null, B]` → nothing runs). :244 `return null` discards `nextPreviousFunction` (`[A, null]` → A's follow-up dropped). :230 `headFunction` runs inline without re-checking its thread state/team (in `AssetManagerImpl`, after one `checkOnAsset` throws the next runs under the wrong thread-state lock).
- **Real trigger (by reading):** `flow.cancel()` returns null for an empty flow; during thread-level escalation an empty flow in `activeFlows` makes cancel of other flows partial, so their function-bound managed objects are never unloaded.
- **Fix direction:** assign in the loop at 135; return `nextPreviousFunction` at 244; return a new promise for the head rather than executing inline.

### 3.5 Default timeout of 0 fails any asynchronously sourced managed object — `done 2e2f2e5288`
- **Where:** `EX/managedobject/ManagedObjectContainerImpl.java:332, 1121`; defaults at `ManagedObjectBuilderImpl:102`, compiler `ManagedObjectSourceNodeImpl:154`. **Level:** Checked + Reproduced (`ZeroTimeoutTest.java`).
- **Fix direction:** treat 0 as no timeout (`timeout > 0 && idleTime > timeout`) at both sites, or a sane default. Interacts with 6.x early-timeout clock finding.

### 3.6 `ThreadLocalAwareExecutorImpl` leaks one map entry per process — `done f51bbb5907`
- **Where:** `EX/officefloor/ThreadLocalAwareExecutorImpl.java:113` (put at :76 with `getProcessIdentifier()`, remove with `processState`). **Level:** Checked (found by two reviewers).
- **Also :92-96:** `execute(Job)` NPEs for processes never registered through `runInContext` (startup, recycle) if assigned to the thread-local-aware team.

### 3.7 Process-bound managed object governed only by the first thread state — `done f3482ae016`
- **Where:** `EX/managedobject/ManagedObjectContainerImpl.java:511-533`. **Level:** Reproduced (`SpawnGovTest.java`: enforce received 0 extensions, expected 1).
- **Fix direction:** track registrations per (governance, thread state) and register with the requesting thread's container at `OBJECT_AVAILABLE`; or reject at build time. Design-sensitive — discuss with Daniel alongside 3.1.

### 3.8 Managed object sourcing races with the unlocked initial loop — `done 4fe793ac78`
- **Where:** `EX/managedobject/ManagedObjectContainerImpl.java:400-425`, reached from `UnsafeLoop` in `EX/job/FunctionLoopImpl.java`. **Level:** Reproduced with forced interleaving (`UnsafeSourceRaceTest` — source not saved; re-create).
- **Problem:** source thread calls `setManagedObject` after loop thread read `managedObject == null` but before it writes `asynchronousStartTime` → NPE on null `operationsLatch` (or timeout for an async MO).
- **Fix direction:** `lockThreadState()` before `sourceManagedObject` (as `createAsynchronousFlow` does), or set `asynchronousStartTime`/`isRequireThreadStateSafety` before calling the source.

### 3.9 `AsynchronousContext.start/complete` from an unmanaged thread mutates `activeFlows` unlocked — `done 871163d4a8`
- **Where:** `EX/thread/ThreadStateImpl.java:194-206, 1064-1093`; called from `ManagedObjectContainerImpl.java:801-815`. **Level:** Reproduced (`AsyncCtxUnlockedTest.java`).
- **Problem:** `currentThreadContext` builds `new ActiveThreadState(fallbackThreadState, null)` so `createFunction` always takes the active branch; the `runThreadSafeOperation` fallback is unreachable.
- **Fix direction:** leave `threadState` null in the temporary context, or check `isAttachedToThread()`.

### 3.10 Unbounded recursion when the default team rejects a job — `done 7da075ffaf`
- **Where:** `EX/job/FunctionLoopImpl.java:119-133`, `EX/thread/ThreadStateImpl.java:1512-1536`. **Level:** Reproduced (`DefaultTeamOverloadTest.java`).
- **Fix direction:** when the rejecting team is (or the handler resolves to) the default team, run the handler on the current thread with `new SafeLoop(handler, teamId).run()`.

### 3.11 Failed `AsynchronousFlow` with a pending `doFlow` callback loses the real exception — `done 1045e00038`
- **Where:** `EX/function/ManagedFunctionContainerImpl.java` `handleEscalation` → `cancel(false)`, `FlowCompletionImpl`. **Level:** Reproduced (`AsyncFailTest.java`).
- **Problem:** callback invoked with null as if `b` succeeded (it never ran); process fails with `IllegalStateException: Should not attempt to execute ManagedFunctionContainer when in failed state`.

### 3.12 `OfficeFloorImpl.close` stops at the first exception — `done 53a410e262`
- **Where:** `EX/officefloor/OfficeFloorImpl.java:504-548`. **Level:** By reading.
- **Also:** `isNotifyOfficeFloorClosed` (:496) never read; if open fails between :189 and :233 `close` returns early at :499 and the executive is never stopped.

### 3.13 Spawn failure leaves a thread state registered forever — `done 6da87d44ad`
- **Where:** `EX/process/ProcessStateImpl.java:316-347`. **Level:** By reading.

### 3.14 Lower-severity execution items — `done 67d7d6d1fb`
- Governance extension extracted from the pool wrapper not the sourced object: `ManagedObjectContainerImpl.java:526` (Reproduced `PoolGovTest.java`; latent — no in-repo wrapping pool).
- Manual enforce/disregard of inactive governance NPEs: `EX/governance/GovernanceContainerImpl.java:363-365, 383-385` (Reproduced `AdminGovTest.java`); `activateGovernance()` twice re-governs every object (:335-345).
- Timeout on the load path can prevent rollback: `ManagedObjectContainerImpl.java:332-346` + `FailManagedObjectOperation` :1176-1192 does not reset `asynchronousStartTime`; `checkReady` :862-865 (plausible, not run).
- `EX/executive/DefaultExecutive.java:139,152,173`: a `Throwable` escaping `runAssetChecks` silently cancels the fixed-delay task — monitoring stops for good.
- `EX/clock/ClockFactoryImpl.java:83-86`: `clock.run()` reschedules itself then :86 schedules again — two update chains per clock (by reading; verify).

---

### 3.15 Escalation handler requiring the same governance commits the failed transaction — `done 9179d37009`
- **Opened 2026-12-22 by Daniel from 3.1.** **Where:** `EX/thread/ThreadStateImpl.handleEscalation` (`OFFICE` case), `ManagedFunctionContainerImpl` governance set up (~386-417). **Level:** read, not reproduced.
- **Problem:** an office escalation handler function is created with `isEnforceGovernance=false`, so governance it does not require is disregarded when it starts. If the handler requires the same governance, the governance of the failed function stays active and later commits with the handler's work.
- **Fix direction (to confirm):** disregard active governance before the handler function starts, so the handler gets a fresh one. Report which existing tests rely on the current behaviour before changing.

### 3.16 Failed governance disregard on thread clean up is retried without end — `done 94acd33a4e` (pin test only; covered by 3.14 part C)
- **Opened 2026-12-25 by Daniel from 3.14 part C.** **Where:** `EX/thread/ThreadStateImpl.handleEscalation` (`FLOW_COMPLETION` case disregards active governance; `LOG` case). **Level:** seen once through 3.14 part C (cause there now fixed); not reproduced on its own.
- **Problem:** the disregard of active governance is added to the clean up on every escalation of the thread state. If the disregard itself fails (its managed object ready check fails, or the governance `disregard` throws) the governance stays active, the failure comes back to `handleEscalation` (now at `LOG`), which logs "Unhandle escalation" and disregards again. This repeats on the calling thread without end: the process never completes and the log fills the disk (6 GB in about ten minutes in 3.14 part C).
- **Fix direction (to confirm):** attempt the disregard of each governance once per thread state; a failure of it is logged and the thread state still completes. First reproduce with a governance whose `disregard` throws, and check what `GovernanceContainerImpl` does with its state on a failed activity.

### 3.17 `WebThreadAffinityExecutive` never monitors the offices — `done 621d249733`
- **Opened 2026-12-25 by Daniel from 3.14 part D.** **Where:** `web/officeweb_executive/.../WebThreadAffinityExecutive.startManaging` (~187), `schedule` (~230, ~264). **Level:** by reading, not reproduced.
- **Problem:** `startManaging` ignores `ExecutiveStartContext.getDefaultOfficeManagers()`, so `OfficeManager.runAssetChecks()` is never scheduled (`DefaultExecutive` is the only caller in the repo). With this executive no office is monitored: no time out of managed object sourcing, asynchronous operations or asynchronous flows found by monitoring, and the monitor clock is not updated by it (see 6.9). Its two `schedule` methods also give bare runnables to the `ScheduledExecutorService`, so their failures are kept silently (fixed for `DefaultExecutive` in 3.14 part D).
- **Fix direction (to confirm):** schedule the monitoring of each default office as `DefaultExecutive` does, with failures logged and not propagated; consider sharing that code so every `Executive` gets it. First reproduce with a managed object time out under this executive. Check `RequestScopedExecutive` (stress test) and executives outside this repo.

### 3.18 Clock lower-severity items — `done d6d387d7c9`
- **Opened 2026-12-25 by Daniel from 3.14 part E.** **Where:** `EX/clock/ClockFactoryImpl.java`. **Level:** by reading, not reproduced.
- A translator that throws in `ClockImpl.run` ends that clock's updates (the reschedule follows the translate), leaving its time stale for good.
- After the OfficeFloor closes the clock keeps its last time (never cleared), so a clock used after close — or until a re-open runs it again — gives a stale time rather than computing it.
- A clock created after `startBackgroundScheduling` is never scheduled: correct (computes the time on each call) but never cached.
- `clocks` is an unsynchronised `LinkedList` added to by `createClock` and iterated by `startBackgroundScheduling`.

## Group 4 — Configuration that compiles but is wrong (matters most for AI-written YAML)

### 4.1 Function-level escalations not ordered specific-to-generic — `done 7401938774`
- **Where:** `core/officeframe/src/main/impl/net/officefloor/frame/impl/construct/escalation/EscalationFlowFactory.java:104` (TODO); first-match in `EscalationProcedureImpl.getEscalation`. **Level:** Checked + Reproduced (`harness/compiler/H.java`).
- **Scenario:** `throws IOException, FileNotFoundException`, YAML handlers for both → `IOException` handler runs for `FileNotFoundException`.
- **Fix direction:** topological sort (inheritance depth descending, then name) — share one implementation with 4.2.

### 4.2 Office-level escalation ordering uses a non-transitive comparator over HashMap order — `done c02d9528a3`
- **Where:** `core/officecompiler/src/main/impl/net/officefloor/compile/impl/structure/OfficeNodeImpl.java:1311-1326` (map at :276). **Level:** Checked + simulated (`harness/compiler/E.java`). Same defect in `activity/officeactivity/src/main/impl/net/officefloor/activity/ActivityLoaderImpl.java:660`.

### 4.3 Unknown or misspelt YAML keys silently ignored — `done 8294854480`
- **Where:** `CMP/build/ComposeEmployer.java:61`, `TeamEmployer.java:45`, `SupplierEmployer.java:40`; `@JsonAnySetter` in `CompositionConfiguration`. **Level:** Checked + Reproduced.
- **Scenario:** `nxt: other` drops the flow; `composition: {escalation: ...}` (singular) swallowed; misspelt `managed-object:` becomes a function then NPEs.
- **Fix direction:** `FAIL_ON_UNKNOWN_PROPERTIES` on all three mappers; track consumed composition keys in `ComposeContext.getConfiguration` and raise an issue for the rest.

### 4.4 Duplicate YAML keys silently overwrite — `done f07e68383e`
- **Where:** `activity/officecompose/src/main/java/net/officefloor/activity/compose/ComposeConfiguration.java:57`. **Level:** Reproduced.
- **Fix direction:** `StreamReadFeature.STRICT_DUPLICATE_DETECTION` and/or issue in `setFunction`.

### 4.5 No check that a read variable has a producer — `done 90a1acbb79`
- **Where:** `core/officecompiler/src/main/plugin/net/officefloor/plugin/variable/VariableOfficeExtensionService.java:151`; `VariableAnnotation` has no direction. **Level:** Reproduced.
- **Scenario:** `Out<Integer>` vs `@Val Long`, `In<String>`, `@Val Number` → all null at runtime; primitive `@Val int` NPEs unboxing. Identity is the exact type-name string.
- **Fix direction:** record READ/WRITE direction; issue for readers with no writer, suggesting near-miss names. (See memory note: ProcedureType drops variable direction.)

### 4.6 Composition-level `escalations` match by exact class name; unmatched entries never reported — `done 7c7ffa2b29`
- **Where:** `CMP/section/ComposeSectionSource.java:117, 141`. **Level:** Reproduced.

### 4.7 `method:` ignored with one public method; overloads picked arbitrarily; conflicting keys ignored — `done b09479d294`
- **Where:** `CMP/section/ComposeSectionSource.java:383, 206`; `activity/officeprocedure/src/main/impl/net/officefloor/activity/impl/procedure/ClassProcedureSource.java:74`. **Level:** Reproduced (`H2.java`).

### 4.8 YAML `properties:` dropped — `done 92cc5edb3b`
- **Where:** `CMP/section/ComposeSectionSource.java:559`; `activity/officemanagedobject/.../ManagedObjectEmployer.java:99-108`; `activity/officegovern/.../GovernanceEmployer.java:95-104`. **Level:** By reading. Also `GovernanceEmployer.java:134,155` `link()` is a no-op TODO.

### 4.9 Team auto-wire ambiguity silently yields no team — `done ce2dfb7354`
- **Where:** `core/officecompiler/.../structure/ManagedFunctionNodeImpl.java:378-383`; same at `GovernanceNodeImpl:294`, `AdministrationNodeImpl:322`, `ManagedObjectSourceNodeImpl:888,1158`. **Level:** By reading.

### 4.10 `isUseFactory` never set false; last matching dependency manufacturer wins — `done 8ac5c995ea`
- **Where:** `core/officecompiler/src/main/plugin/net/officefloor/plugin/clazz/dependency/ClassDependenciesManager.java:369-396`. **Level:** By reading.

### 4.11 NPE instead of a clear issue on empty YAML sections — `in-progress`
- **Where:** `CMP/build/ComposeEmployer.java:349`; `ComposeSectionSource.java:206`; `ManagedObjectEmployer.java:99`; `GovernanceEmployer.java:95`; `TeamEmployer.createTeam`. **Level:** Reproduced (function case).

### 4.12 Governance and administration `outputs:` / `escalations:` handlers are never linked — `todo`
- **Where:** `activity/officegovern/.../GovernanceEmployer.java` and `activity/officeadmin/.../AdministrationEmployer.java` (`ComposeLinkHandler.link` is a `// TODO` no-op for flows and for escalations); `core/officecompiler/.../spi/office/OfficeGovernance.java`, `OfficeAdministration.java` (no flow or escalation to link — only `OfficeManagedObjectFlow` exists). **Level:** By reading (split out of 4.8).
- **Problem:** a handler configured for a governance or administration flow or escalation is checked against the type and then silently not linked.
- **Decision (Daniel, 2026-12-25):** to be implemented — add the compiler API and link them, not report them as unsupported. `AdministrationTest` has `isSupportFlows` / `isSupportGovernance` switched off with the same TODO, and `admin/complex.yml` has the `outputs:` / `escalations:` commented out.

---

## Group 5 — Request-handling correctness

### 5.1 `=` inside a query or form value corrupts the parameter — `todo`
- `WEB/tokenise/HttpRequestTokeniser.java:137-143, 249-254`. Checked + Reproduced. Fix: `=` separates only while `name == null`.

### 5.2 Valueless query parameter → 500 — `todo`
- `HttpRequestTokeniser.java:156`; `WEB/value/load/RootStatelessValueLoader.java:72`. Reproduced. `?flag&param=x` NPEs; `&`/`;` in the path emits a null-named argument.

### 5.3 Percent-decoding is byte-to-char, not UTF-8; `+` → space in path parameters — `todo`
- `HttpRequestTokeniser.java:378, 352`; via `ParameterWebRouteNode.java:130`. Checked + Reproduced.

### 5.4 Form body ignored unless Content-Type is exactly `application/x-www-form-urlencoded` — `todo`
- `HttpRequestTokeniser.java:208`. Checked + Reproduced. Same for JSON: `WEB/state/HttpObjectManagedObjectSource.java:244-262` (null `@HttpObject` → 500 instead of 415).

### 5.5 `reset()`/escalation do not clear writer state — `todo`
- `SV/http/impl/ProcessAwareHttpResponse.java:442-447` (nulls `entityWriter` then tests it). Checked + Reproduced three ways. Best fixed together with 6.7 (direct-encoding `ServerWriter`) and 5.12.

### 5.6 Redirect cookie `ofr` and session momento never cleared — `todo`
- `WEB/HttpRouteFunction.java:104-110`, `HttpRedirectFunction.java:145-149`, `HttpHandleRedirectFunction.java:99-113`. Reproduced. Also `Cookie: ofr=x` without momento → 500.

### 5.7 Server session created for every secured request — `todo`
- `web/officeweb_security/.../HandleAuthenticationRequiredFunction.java:106-111`; `WEB/session/store/MemoryHttpSessionStore.java`. Reproduced. Each 401 also stores a `ChallengeMomento` with the request entity (by reading).

### 5.8 Bodies emitted for HEAD and 204/304; HEAD/OPTIONS return 405 — `todo`
- `SV/http/impl/ProcessAwareHttpResponse.java:340-374`, `SD/http/AbstractHttpServicerFactory.java:245-263` (by reading); `WEB/route/LeafWebRouteNode.java:167`, `WebRouterBuilder.java:270-273` (Reproduced).

### 5.9 Trailing slash leaks into a path parameter when a query follows — `todo`
- `ParameterWebRouteNode.java:159`. Reproduced. Disappears with 2.1.

### 5.10 Accept negotiation treats missing `q` as 0 — `todo`
- `WEB/accept/AcceptNegotiatorImpl.java:301, 330, 486`. Checked (default) + Reproduced. Also `q=0` accepted, q compared as strings, trailing comma drops last type.

### 5.11 Session cookie attributes; no id rotation at login; store revives expired sessions and shares a `HashMap` — `todo`
- `WEB/session/HttpSessionManagedObject.java:408` (Checked); `MemoryHttpSessionStore.java:166-184, 134` (by reading). `WritableHttpCookie` has no `SameSite`.

### 5.12 HTTP API smaller bugs — `todo`
- `HttpException.writeHttpResponse` emits no Content-Length and drops the entity: `SV/http/HttpException.java:210-214` (plausible).
- `setContentType((String) null, charset)` NPE: `ProcessAwareHttpResponse.java:543` (Checked).
- `HttpException` entity sent as `application/octet-stream`: `ProcessAwareHttpResponse.java:314-324` (Reproduced).
- Date / cookie `Expires` single-digit day; `setExpires(LocalDateTime)` throws on write: `SV/http/HttpServer.java:253`, `WritableHttpCookie.java:72` (Reproduced).
- `removeHeader`/`removeCookie` NPE on empty list: `ProcessAwareHttpResponseHeaders.java:100-101`, `ProcessAwareHttpResponseCookies.java:99-100` (Reproduced).
- Header names lower-cased with default locale: `HttpHeaderName.java:60` (Reproduced).
- Mixing `getEntityWriter()` and `getEntity()` reorders output: `SV/stream/impl/BufferPoolServerOutputStream.java:343-345` (Reproduced).
- Negative number at a buffer boundary: `SV/stream/StreamBuffer.java:229` (plausible).
- Generated redirect paths not URL-encoded: `WEB/HttpPathFactoryImpl.java:124` (by reading).
- `CredentialStoreUtil.java:112` non-constant-time compare; `DigestHttpSecuritySource.java:451` `-sess` never applies, digest `uri` unchecked (by reading).
- `WEB/response/HttpResponder.java`: non-volatile copy-on-write cache; `ObjectResponse.send(null)` NPE at :399 (by reading).

---

## Group 6 — Performance

Measure before and after each; none of these has a benchmark yet.

- **6.1** `EX/service/SafeManagedObjectService.java:145-157` — `synchronized service()` calls the servicer inside the monitor; serialises servlet-filter input, web-security authenticate/logout. Checked + Reproduced (`SafeSvc.java`). Fix: hold the monitor only to read `serviceContext`.
- **6.2** `SD/ssl/SslSocketServicerFactory.java:712, 759-779` — wrap into 8192 bytes always `BUFFER_OVERFLOW` (packet size 16709): failed wrap + 16.7KB alloc + second wrap + copy. Unwrap of >8192 records allocates 16.6KB each (:626-640). Probe: `harness/socket/Eng.java`.
- **6.3** `EX/thread/ThreadStateImpl.java:270` (`new ReentrantLock(true)`), `EX/asset/AssetManagerImpl.java:100,112` — one office-wide fair lock taken twice per latch wait/release. Fix: own non-fair lock in `AssetManagerImpl`.
- **6.4** `EX/managedobject/ManagedObjectContainerImpl.java:639` via `AssetLatchImpl.releaseFunctions` — a release job dispatched to the default team per sourced object even when synchronous. Not measured.
- **6.5** `SV/stream/impl/ThreadLocalStreamBufferPool.java:125` — `ConcurrentLinkedDeque.size()` O(n) on every core-pool release; only listener threads get thread-local pools.
- **6.6** `SD/SocketManager.java:1339-1368, 1278-1281, 1310-1312, 1445-1450, 1393-1397, 766` — every body copied into compaction buffers; chains walked to the tail (O(n²) under backlog); two pipe round trips per off-thread response; `slice()` per read.
- **6.7** `SV/stream/impl/BufferPoolServerOutputStream.java:344` — JDK `OutputStreamWriter` per text response. Fix: `ServerWriter` encoding directly into pooled buffers (also fixes 5.5 and the reorder in 5.12).
- **6.8** `WEB/state/HttpArgumentManagedObjectSource.java` `loadObjects` re-walks all arguments/headers/cookies per parameter; Jackson reader/writer not pre-built per type.
- **6.9** `EX/asset/MonitorClockImpl.java:42` — clock advances only in `runAssetChecks`, so timeouts can fire up to one interval early (correctness + liveness; pair with 3.5).
- **6.10** `EX/executive/DefaultExecutive.java:139,152,173` — delayed processes run on the single scheduler thread; a blocking function stalls all timeouts and clocks.
- **6.11** Minor: `ManagedFunctionContainerImpl.java:77,87` two `StrictLinkedListSet` per function (allocate lazily); `ThreadStateImpl.then`/`flatten` walk to tail per append.

---

## Found sound (do not re-review)

- Parser across buffer boundaries (200,000-iteration differential fuzz, zero mismatches); no other byte-255-class sentinel bug; header count/length limits; pipelined response ordering; `OP_WRITE` resume; pipe wake-up protocol; double-release safety on terminate.
- Content-Length matches body across byte/ByteBuffer/file/writer writes; multi-byte chars across pooled buffers; send-once logic; escalation handler that throws; date header thread-safety.
- Attach/detach lock accounting in `ThreadStateImpl`; `UnsafeLoop`→`SafeLoop` handoff; spawned-thread `FlowCompletion` delivery; `AssetLatchImpl`; `StrictLinkedListSet` add/remove; `EscalationProcedureImpl`, `TeamExecutor`, `TeamManagementImpl`.
- Managed object recycle/pool return exactly once; cleanup escalations; unload ordering; governance disregard on thread-level escalation; coordinating-object ready checks; scope indexing.
- `next` argument type compatibility; unknown flow targets raise issues; managed object auto-wire ambiguity raises "Duplicate auto-wire targets"; qualifier extraction; `Var<String>` does not bind to `Var<Integer>`.
- Route precedence (static beats parameter); malformed `%` escapes → 400; session ids from `SecureRandom`; role checks; no path-normalisation bypass; JWT `nbf`/`exp`/`alg: none`; bad JSON → 400.

## Not reviewed

`ActivityChangesImpl`/`ActivityRepositoryImpl`, officeadmin, supplier internals; `AdministrationMetaDataImpl`, `GovernanceMetaDataImpl`, `ManagedObjectSourceInstanceImpl`, `OfficeFloorMetaDataImpl`, startup function classes, `impl/construct/` beyond timeout defaults; persistence, polyglot, servlet bridge, officeweb_template/thymeleaf/openapi, maven plugin.

## Log

- 2026-12-21 — review run; file created; branch `framework-review`; 1.1 started.
- 2026-12-21 — 1.1 approved (413) and committed 6e932020a0; 1.2 started.
- 2026-12-21 — 1.2 approved and committed 20ccfcd2d4 (test reworded: responses are always sent in request order; only the handlers' writes can be out of order). 1.3 next.
- 2026-12-21 — 1.3 approved and committed a17ced3f36. 1.4 started.
- 2026-12-21 — 1.4 approved and committed 437e11eeb6; half-close recorded as 1.11 (low priority). 1.5 next: needs Daniel's choice between implementing chunked decoding and rejecting `Transfer-Encoding`.
- 2026-12-21 — 1.5 decision: reject now, chunked decoding later (1.12). 1.5 Part A (parser rejections) in working tree awaiting QA; Part B (close after parse failure) proposed.
- 2026-12-21 — 1.5 Part A approved and committed 05bdf168d1. Part B started.
- 2026-12-21 — 1.5 Part B implemented in working tree (close after responses, lingering close), awaiting QA.
- 2026-12-21 — 1.5 Part B approved and committed a8a257f8e8; 1.5 done. 1.6 next.
- 2026-12-21 — 1.6 Part A in working tree awaiting QA; Part B design proposed (measured gap 177MB).
- 2026-12-21 — 1.6 Part A approved and committed 50154e939d. Part B design approved, started.
- 2026-12-21 — 1.6 Part B approved and committed f97036c28d; 1.6 done. Found and fixed pre-existing TLS pipelining corruption. 1.7 next.
- 2026-12-21 — 1.7 implemented in working tree (blank line cap 16, idle timeout 60s), awaiting QA.
- 2026-12-21 — 1.7 reworked to use the framework Clock (seconds) so tests control time; awaiting QA.
- 2026-12-21 — 1.7 approved and committed 31944876f0; 1.7 done. 1.8 started.
- 2026-12-21 — 1.8 fixed in working tree, awaiting QA.
- 2026-12-21 — 1.8 approved and committed 4e72a8be81. 1.9 started.
- 2026-12-21 — 1.9 fixed in working tree, awaiting QA.
- 2026-12-21 — 1.9 approved and committed 684ecc1a7f. 1.10 started.
- 2026-12-21 — 1.10 (all five items) fixed in working tree, awaiting QA. Scanner item was a real method-misparse bug.
- 2026-12-21 — 1.10 approved and committed 350c741dce. 1.11 started.
- 2026-12-21 — 1.11: checked deployments, no half-closing proxy in the path; recommend leaving deferred. 1.12: behaviour proposal recorded, awaiting decisions.
- 2026-12-21 — Daniel: 1.11 and 1.12 deferred. Group 1 complete apart from those. Group 2 started.
- 2026-12-21 — 2.1 performance fixed in working tree (rules unchanged), awaiting QA; single-segment question open.
- 2026-12-21 — 2.1 approved and committed f2f18bc19f. 2.7 opened (single-segment path parameters). 2.2 next.
- 2026-12-21 — 2.2 fixed in working tree, awaiting QA.
- 2026-12-21 — 2.2 approved and committed 132e0bb08b. 2.3 started.
- 2026-12-21 — 2.3 crash and count fixed in working tree, awaiting QA; order/case/empty-value questions open.
- 2026-12-21 — 2.3 part 1 committed a33c2efa10; part 2 (order, case, empty values) in working tree, awaiting QA.
- 2026-12-21 — 2.3 part 2 approved and committed 29a0b7bb69; 2.3 done. 2.4 started.
- 2026-12-21 — 2.4 investigated; trial reverted; awaiting decision on the default.
- 2026-12-21 — 2.4 default off in working tree; wide run clean apart from Kotlin (sandbox). Awaiting QA.
- 2026-12-22 — 2.4 approved and committed c1274c3a1d; 2.4 done. 2.5 started.
- 2026-12-22 — 2.5 fix in working tree (log failures; JSON error only tells of the status). Awaiting wide run and QA.
- 2026-12-22 — 2.5 wide run (`-pl server/officeserver -amd`, stress skipped): 56 modules, 2444 tests, 0 failures; Kotlin not compiled (sandbox). Awaiting QA.
- 2026-12-22 — 2.5 approved and committed d183c19aed; 2.5 done. 2.6 started. Not verified: log output on Lambda. Possible new finding (not opened): `HttpException(status, message)` sends an empty body.
- 2026-12-22 — 2.6 fix in working tree; awaiting QA.
- 2026-12-22 — 2.6 approved and committed 72232dd16b; 2.6 done. 2.7 usage check started.
- 2026-12-22 — 2.7 usage check done and reported; trial reverted; awaiting decision on the form for rest-of-path.
- 2026-12-22 — 2.7 decision (Daniel): single-segment matching with explicit `{*path}` for the rest of the path. Fix in working tree, awaiting QA: `HttpInputPathSegment.isRestOfPath`, `WebRouterBuilder` (parses `{*name}`, must end the route, `REST_OF_PATH` choice after parameter choice), new `RestOfPathWebRouteNode`, `ParameterWebRouteNode` stops at `/`, `HttpInputPathImpl.isMatchPath` the same; tests in `AbstractWebRouterTest`; `{path}` in `AbstractWebArchitectVerification` now `{*path}`; docs/yaml-endpoint-configuration.md. Open points raised with Daniel: `*` is not allowed in Windows file names (REST route files); OpenAPI path key would contain `{*path}`.
- 2026-12-22 — 2.7 form changed (Daniel) from `{*path}` to `{path+}` (`*` is not allowed in Windows file names; `+` is, and is the AWS API Gateway form). OpenAPI lists it as `{path}` (`OpenApiEmployer`, `DefaultOpenApiOperationBuilder`; tests `testRestOfPathParameter`, `testRestOfPathHttpParameters`). Awaiting QA.
- 2026-12-22 — 2.7 approved and committed 0cd5948aa1; 2.7 done. Group 2 complete. Left open: OfficeBuild `RequestRecorder` does not know `{path+}`; deployed applications not checked; `{path+}` file name not tried on Windows. Group 3 next (3.1 needs Daniel's design decision).
- 2026-12-22 — 3.1 decision: roll back for the `FlowCallback` case; 3.15 opened for the escalation-handler case. 3.1 started.
- 2026-12-22 — 3.1 fix in working tree (`ManagedFunctionContainerImpl.FlowCompletionImpl.flowComplete`; test `DisregardGovernanceOnFlowFailureTest`, 1 of 4 failed before). Run: officeframe, officecompiler, officegovern, officeweb_configuration, officejdbc, officejpa: 2978 tests, 0 failures, 23 skipped. Manually managed governance unaffected (`requiredGovernance` is null). Not run: other modules, stress. Awaiting QA.
- 2026-12-22 — 3.1 approved and committed 035b8c4e21; 3.1 done. 3.2 started.
- 2026-12-22 — 3.2 fix in working tree: `ThreadStateImpl.handleEscalation` starts the OfficeFloor escalation thread state before completing the failing thread state; `ProcessStateImpl.threadComplete` completes only once (`isComplete`). Test `ProcessCompleteOnceOnFailureTest` (2, both failed before). Run: officeframe, officecompiler, officegovern, officeserver, officeserver_test, officeserver_default, officeweb, officeweb_security, woof, officejdbc, officejpa: 4270 tests, 0 failures, 67 skipped. Not run: other modules, stress. Awaiting QA.
- 2026-12-22 — 3.1/3.2 checked against ~/OfficeSpring (Daniel asked): copy of the repository in scratch (not edited), tests run with this branch's compiled classes of officeframe, officeserver, officeserver_default, officeweb, officejson_default in place of the installed 4.1.0 jars (surefire `maven.test.dependency.excludes` + `maven.test.additionalClasspath`). Spring Integration 16, Spring Data Integration 9 (`SpringDataTest`), REST Spring Boot Starter Tests 306 (incl. `OfficeFloorGovernanceTest` 3, `OfficeFloorDataJpaTest` 31, `OfficeFloorEscalationTest` 4), Spring REST Governance tutorial 2: 0 failures. Mockito needed `-javaagent` in the sandbox (self-attach blocked). Rest of OfficeSpring not run.
- 2026-12-22 — 3.2 approved and committed 12d4b91b47; 3.2 done. 3.3 started.
- 2026-12-22 — 3.4 taken before 3.3 (3.3 depends on it). Fix in working tree: `LinkedListSetPromise` assigns the translate in the head loop, returns the previous chain when remaining entries have nothing, and returns a new promise after the previous chain so the head is executed indicating its own thread state/team. Test `LinkedListSetPromiseTest` (7; 3 failed before). Awaiting QA. Note: a `-pl` run must include `core/officeframe`, else other modules use the installed jar.
- 2026-12-22 — 3.4 approved and committed ede1bd661b; 3.4 done. Back to 3.3.
- 2026-12-22 — 3.3 fix in working tree: `FlowImpl.FunctionLogicFunctionState.cancel()` cancels only itself (removes from active functions via `managedFunctionComplete`, completing the flow if last); `isComplete` guards execute after cancel and cancel after execute. Test `FailAfterSpawnThreadStateTest` (3; all `StackOverflowError` before). Awaiting QA.
- 2026-12-22 — 3.3 approved and committed 657d6e7211; 3.3 done. 3.5 started.
- 2026-12-22 — 3.5 fix in working tree: `RawManagedObjectMetaData.createManagedObjectMetaData` takes the office default asynchronous flow timeout (10s unless configured) and uses it when the managed object timeout is not positive; execution sites unchanged. `AsynchronousManagedObject` still requires an explicit timeout. Test `_timeout_DefaultDelayedSourceManagedObjectTest` (5; all failed before). Awaiting QA. Daniel to confirm default-timeout over no-timeout.
- 2026-12-24 — 3.5 approved (office default timeout) and committed 2e2f2e5288; 3.5 done. 3.6 started.
- 2026-12-24 — 3.6 fix in working tree: `ThreadLocalAwareExecutorImpl.processComplete` removes by process identifier (was the `ProcessState`, so never removed); `execute(Job)` runs the job with the invoking thread when the process was not run in context (was NPE). Tests `ThreadLocalAwareExecutorImplTest` (2) and `ThreadLocalAwareTeamTest.testStartupFunctionWithThreadLocalAwareness`; all 3 failed before. Awaiting QA.
- 2026-12-24 — 3.6 approved and committed f51bbb5907; 3.6 done. 3.7 started.
- 2026-12-24 — 3.7: Daniel decided (after discussion) that a process-bound managed object is governed ONLY by the main thread state; other thread states use it within that governance and their own governance does not govern it. Per-thread registration was implemented then dropped. Fix in working tree: `ManagedObjectContainerImpl` registers with `responsibleThreadState` governance (main thread state for process-bound) instead of the loading function's thread state. Test `GovernProcessManagedObjectByMainThreadStateTest` (3; 1 failed before, 2 pin the rule). Javadoc on `DependencyMappingBuilder.mapGovernance`. Accepted consequences: spawned function's own governance gets no process-bound objects (silent, documented); governance ends when the main thread state completes. Awaiting QA.
- 2026-12-24 — 3.7 approved and committed f3482ae016; 3.7 done. 3.8 started.
- 2026-12-24 — 3.8 fix in working tree: `ManagedObjectContainerImpl` load, when the source did not provide the object on the sourcing thread, takes `responsibleThreadState.lockThreadState()` then re-checks failure and managed object before recording the start time and waiting. Synchronous sources take no lock. Test `SourceManagedObjectByAnotherThreadTest` (2; managed object case NPE before, failure case passed before). Not closed: the unlocked first read of `managedObject` can still see a value written by the other thread (no lock on that path). Awaiting QA.
- 2026-12-24 — 3.8 approved and committed 4fe793ac78; 3.8 done. 3.9 started.
- 2026-12-24 — 3.9 fix in working tree: `ThreadStateImpl.ActiveThreadState.createFunction` no longer creates the flow when called; it returns a function (requiring thread state safety) that creates the flow, logic function and flow completion when executed, so `activeFlows` is only changed under the lock. The unreachable `runThreadSafeOperation` branch is removed. Test `AsynchronousContextByExternalThreadTest` (2; both failed before; reads private `lock`/`activeFlows` by reflection). Observation not changed: when called from a thread attached to a different thread state, the operation still runs under that active thread state, not the managed object's responsible thread state. Awaiting QA.
- 2026-12-24 — 3.9 approved and committed 871163d4a8; 3.9 done. 3.10 started.
- 2026-12-24 — 3.10 fix in working tree: `FunctionLoopImpl.delegateFunction`, when the overload handler resolves to the same team that rejected (null → default team), runs the handler on the current thread with `new SafeLoop(handler, teamId).run()`; otherwise delegates as before. Test `BackPressureDefaultTeamTest` (1; before the fix `flow.complete` never returned — observed as a hang for the 10s join, not a StackOverflowError). Awaiting QA.
- 2026-12-25 — 3.10 approved and committed 7da075ffaf; 3.10 done. 3.11 started.
- 2026-12-25 — 3.11 fix in working tree (wide run pending): `ManagedFunctionContainerImpl` — new `isCancelled` flag set by `cancel(true)`; `FlowCompletionImpl.flowComplete` operation removes its entry and returns without the callback when the function is cancelled, FAILED or COMPLETED. Wider than the finding: also happens when the function itself throws after `doFlow` with callback, and (callback run as success, no ISE) when a thread-level failure such as governance enforce cancels a waiting function. Test `FailWithPendingFlowCallbackTest` (4; 3 failed before). Note, not fixed: an escalation delivered to the callback of an already failed function (e.g. from a spawned thread state finishing later) is now dropped rather than causing the ISE. Awaiting QA.
- 2026-12-25 — 3.11 approved and committed 1045e00038 (eleven modules 4,300 tests, 0 failures, 67 skipped); 3.11 done. 3.12 started.
- 2026-12-25 — 3.12 fix in working tree (wide run pending): `OfficeFloorImpl.close` attempts every step (services, sources, teams, executive, pools, listeners), throws the first failure with later ones suppressed; new `isRequireClose` field set at the start of open so a failure before `offices` is set still stops the executive and notifies listeners. Unused `isNotifyOfficeFloorClosed` parameter removed rather than honoured: listeners must be told of close even when open fails (`SupplierNodeImpl` terminates its supplier there, `OfficeFloorMain` waits on it). Test `CloseOfficeFloorTest` (2; both failed before). Awaiting QA.
- 2026-12-25 — 3.12 approved and committed 53a410e262 (eleven modules 4,302 tests, 0 failures, 67 skipped); 3.12 done. 3.13 started.
- 2026-12-25 — 3.13 fix in working tree (wide run pending): `ProcessStateImpl.spawnThreadState` wraps everything after registering the thread state in try/catch; on failure returns `threadState.handleEscalation(ex, null)` so the spawned thread state fails as any spawned thread state does (callback given the failure, else OfficeFloor escalation handler), completes, and the process can complete. Before: failure went to the main thread state and the process never completed (main callback never invoked). Test `FailSpawnThreadStateTest` (2, executive whose executor rejects; both failed before). Awaiting QA.
- 2026-12-25 — 3.13 approved and committed 6da87d44ad (eleven modules 4,304 tests, 0 failures, 67 skipped); 3.13 done. 3.14 started.
- 2026-12-25 — 3.14 split into parts A–E (one per bullet, in order). Part A fix in working tree (wide run pending): GOVERNING step in `ManagedObjectContainerImpl` extracts the governance extension from `pool.getSourcedManagedObject(...)` (as `extractExtension` and coordination already do). Test `GovernPooledManagedObjectTest` (1; failed before). Awaiting QA.
- 2026-12-25 — 3.14 part A approved and committed 960672c2ce (eleven modules 4,305 tests, 0 failures, 67 skipped). Part B started.
- 2026-12-25 — 3.14 part B fix in working tree (wide run pending): `GovernanceContainerImpl` — `enforceGovernance`/`disregardGovernance` do nothing when governance is not active (was NPE); `activateGovernance` does nothing when already active (was governing every registered managed object again). No-op chosen over rejecting: since 3.2 a failed flow can disregard governance before a later manual enforce. Test `AdministerInactiveGovernanceTest` (3; all failed before). Awaiting QA.
- 2026-12-25 — 3.14 part B approved and committed 537dea6ccc (eleven modules 4,308 tests, 0 failures, 67 skipped). Part C started.
- 2026-12-25 — 3.14 part C fix in working tree (wide run pending — held while another session's OfficeBootstrap end to end stages use the machine and `~/.m2`; do not `mvn install` until they finish): worse than reported. A time out found by a function loading the managed object (not by the monitoring) left `asynchronousStartTime` set, so disregarding the governance waited on the permanently failed latch, failed, and was attempted again without end (process never completes, "Unhandle escalation" logged until the disk fills). `FailManagedObjectOperation` now resets `asynchronousStartTime`, as `checkOnAsset` already does. Test `_timeout_GovernedAsynchronousManagedObjectTest` (2; `timeOutFoundByLoadingManagedObject` loops before, `timeOutFoundByMonitoring` passes before). Run: managed object and governance test packages of officeframe, 78 classes 209 tests, 0 failures. Possible new finding (not opened): any failure of governance disregard at escalation level `LOG` is retried without end by `ThreadStateImpl.handleEscalation`. Awaiting QA.
- 2026-12-25 — 3.14 part C approved and committed c71b3801c5. **Wide run still owed** (eleven modules; held for the other session's end to end stages) — run it before or with part D's. 3.16 opened from it. Part D started.
- 2026-12-25 — 3.14 part D fix in working tree (wide run pending, as for part C): `DefaultExecutive` wraps what it gives its scheduler (`safe(...)`) — a failure is logged at SEVERE to the framework logger and not propagated. So a failure of `runAssetChecks` no longer cancels the monitoring of the office, and a failure of a scheduled `Runnable` (both `schedule` methods) is no longer kept silently by the `ScheduledExecutorService`. Test `DefaultExecutiveFailureTest` (3; all failed before). Run: officeframe packages officefloor, clock, function.asynchronous, managedobject and `*Executive*Test`, 83 classes 223 tests, 0 failures. Possible new finding (not opened): `WebThreadAffinityExecutive.startManaging` never schedules `runAssetChecks`, so with that executive no office is monitored (no time outs, monitor clock not updated); its `schedule` also keeps failures silently. Awaiting QA.
- 2026-12-25 — 3.14 part D approved and committed a37b6df3cb. **Wide run still owed** for parts C and D. 3.17 opened from it. Part E started.
- 2026-12-25 — 3.14 part E fix in working tree (wide run pending, as for parts C and D): confirmed — `ClockFactoryImpl.startBackgroundScheduling` ran each clock (which schedules its next update) and then scheduled it again, so every clock had two update chains for the life of the OfficeFloor. The second `schedule` is removed. Test `ClockFactoryTest.scheduleEachClockOnlyOnce` (4 scheduled for 2 clocks before). Run: officeframe clock, officefloor, construct.source packages and `DefaultExecutiveFailureTest`, 8 classes 42 tests, 0 failures. Noticed, not changed: (a) a translator that throws in `ClockImpl.run` ends that clock's updates, leaving its time stale for good; (b) after the OfficeFloor closes the clock keeps its last time, as the time is never cleared; (c) a clock created after background scheduling starts is never scheduled (it computes the time on each call, so is correct but not cached); (d) `clocks` is an unsynchronised `LinkedList`. Awaiting QA.
- 2026-12-25 — 3.14 part E approved and committed 67d7d6d1fb; 3.14 done (parts A 960672c2ce, B 537dea6ccc, C c71b3801c5, D a37b6df3cb, E 67d7d6d1fb). **Wide run still owed** for parts C, D and E. 3.18 opened from it. 3.15 started.
- 2026-12-25 — 3.15 reproduced and trial fix in working tree (not approved; wide run pending). Test `GovernEscalationHandlerTest` (2: function escalation handler, office escalation handler; before: `[task, handle, enforce[FAILED, HANDLED]]`). Trial: active governance is disregarded before the handler function, in `ManagedFunctionContainerImpl.handleEscalation` (function escalation) and `ThreadStateImpl.handleEscalation` (`OFFICE` case). Result `[task, disregard[FAILED], handle, enforce[FAILED, HANDLED]]` — the thread bound managed object of the failed function is governed again by the handler's new governance. **No existing test relies on the old behaviour**: officeframe execute packages governance, function, thread, administration, managedobject, office: 141 classes 354 tests, 0 failures with the trial. **Decision needed from Daniel:** a function escalation handler runs inside a caller still in progress (`parallelOwner`); if that caller requires the same governance the trial rolls back the caller's work too, and the caller carries on under the handler's new governance. Leave governance the caller requires alone (as decided for 3.1), or always disregard?
- 2026-12-25 — 3.15 decision (Daniel): leave alone governance required by a caller still in progress (as 3.1). Fix in working tree (wide run pending): before a function's escalation handler, `ManagedFunctionContainerImpl.handleEscalation` disregards active governance unless a function awaiting on the failed function (its `parallelOwner` chain) requires it (`isGovernanceRequiredByOwner`); `ThreadStateImpl.handleEscalation` (`OFFICE` case) disregards all active governance, as no function of the thread state is then in progress. Test `GovernEscalationHandlerTest` (3: function handler, office handler, governance kept for governed caller). Run: officeframe execute packages governance, function, thread, administration, managedobject, office, process: 144 classes 360 tests, 0 failures. Noticed, not changed: (a) with a function escalation handler, the `FlowCallback` of the caller runs before the handler (events `caller, task, callback, handle`) and is told the flow succeeded, whatever the handler then does; (b) a handler not requiring governance that the awaiting caller requires still disregards it on starting (`isEnforceGovernance=false`), so the caller carries on without it. Awaiting QA.
- 2026-12-25 — 3.15 approved and committed 9179d37009; 3.15 done. **Wide run still owed** for 3.14 parts C, D, E and 3.15. Group 3 remaining: 3.16, 3.17, 3.18 (opened today).
- 2026-12-25 — 3.16 not reproduced after 3.14 part C; no change to main code. (1) A governance whose `disregard` throws is attempted once: `GovernanceContainerImpl.disregardGovernance` clears the governance before calling it, so `handleEscalation` finds it inactive; the process completes with the failure of the function, the managed object is recycled and the disregard failure goes to the OfficeFloor escalation handler. Pinned by new test `_fail_DisregardGovernanceTest.disregardFails` (untracked, passes on current code). (2) The retry needs the disregard to fail before its activity runs, every time. Routes read: the managed object ready check awaiting a permanently failed latch — only with `asynchronousStartTime` left set on a failed container, which no path now does for a loaded (so governable) managed object; an overloaded governance team — the retry avoids that team. (3) The fix direction listed (attempt once per thread state) is not safe as written: a disregard failed by its ready check is completed by the retry. Seen, not explained: on thread clean up the disregard did not wait for an asynchronous operation in progress on its governed managed object (it ran at once). **Decision needed from Daniel:** close as covered by 3.14 part C (keeping the pin test), or add a bound on the retries anyway.
- 2026-12-25 — The other session stopped its end to end run (laptop restart), so the hold on wide runs and on installing into `~/.m2/repository` is over. Wide run owed for 3.14 parts C, D, E and 3.15 can go ahead after the restart. 3.16 still awaits the decision above.
- 2026-12-25 — After the restart: wide run of the committed branch (bb41c888a4, for 3.14 parts C, D, E and 3.15) started from a clone in `target/wide-run` (`mvn -B -o -fae -f bom/pom.xml install -DskipStress`, log `target/wide-run.log`), so work in the working tree does not enter it. 3.16 left at `needs-decision` (recommend: close as covered by 3.14 part C, keep the pin test); 3.17 started as it does not depend on it.
- 2026-12-25 — 3.17 reproduced and fix in working tree (awaiting QA, not committed). Confirmed: under `WebThreadAffinityExecutive` a managed object that never completes sourcing never times out (the process waits for good). Fix, in `WebThreadAffinityExecutive` only: `startManaging` schedules `runAssetChecks` of each default office at its monitor interval on the first scheduler, as `DefaultExecutive` does; both `schedule` methods and the monitoring log a failure at SEVERE to the framework logger and do not propagate it (`safe(...)`, copied from `DefaultExecutive`, not shared — sharing needs a new public API, for Daniel to decide); `stopManaging` stops the schedulers with `shutdownNow` after the executors end, as `DefaultExecutive` does — with `shutdown` what was yet to run still ran after the stop (each clock's next update, up to a second later, delaying the close) and then failed to schedule again, which would now be logged on every close. Test `WebThreadAffinityExecutiveMonitorTest` (5: time out sourcing a managed object, monitoring continues after a failure, failure logged for both `schedule` methods, stop with a runnable that schedules itself; the first 4 failed before, the fifth failed with the logging and `shutdown`). Run: `officeweb_executive` 10 tests and its only dependant `ThreadAffinityHttpServer` 1 test, 0 failures. Noticed, not changed: (a) `RequestScopedExecutive` (stress test only) hires an office manager per process and never monitors it either; no other `Executive` in this repo — OfficeSpring/OfficeExtras not checked; (b) the monitoring and background scheduling run on the thread bound to the first logical CPU; (c) as in `DefaultExecutive`, a runnable in progress at `shutdownNow` that schedules again is rejected and logged.
- 2026-12-25 — Wide run done for 3.14 parts C, D, E and 3.15 (committed branch bb41c888a4, whole build, stress skipped): 106 modules, 104 built, tested and installed; 5548 tests, 0 failures, 3 errors — all in `OfficeFloorDockerUtilTest` (the sandbox does not allow the Docker socket). Kotlin did not compile (sandbox, as before). No module was skipped for these two. **No wide run is owed now.** Clone `target/wide-run` and `target/wide-run.log` can be deleted.
- 2026-12-25 — 3.17 approved and committed 621d249733; 3.17 done. 3.16 decision (Daniel): close as covered by 3.14 part C, keeping the pin test — committed 94acd33a4e; 3.16 done, no change to main code. 3.18 started (last of group 3).
- 2026-12-25 — 3.18 (all four items) reproduced and fix in working tree (awaiting QA, not committed; wide run of the working tree running: `mvn -B -o -fae -f bom/pom.xml verify -DskipStress`, log `target/wide-run-3.18.log`). `ClockFactoryImpl`: (a) a translator failure in an update no longer ends the updates — the clock is scheduled again, its time is cleared (not left stale) so `getTime()` translates on the call and gives the failure to the user of the clock; a failure on starting no longer stops the other clocks starting nor the open; (b) new `BackgroundScheduling.stopBackgroundScheduling()`, called by `OfficeFloorImpl.close` before the executive stops: times are cleared and updates yet to run do nothing (each start has its own `Scheduling`, so an update of an earlier start can not carry on after a re-open); time is also cleared if the scheduler rejects the next update; (c) a clock created after starting is started on creation; (d) `createClock`, start and stop are synchronised on the factory (`getTime()` stays a volatile read). Tests: `ClockFactoryTest` (4 new: `continueUpdatesAfterTranslateFailure`, `notKeepTimeOnceStopped`, `scheduleClockCreatedAfterStarting`, `createClocksWhileStarting` — all failed before, the last with `ConcurrentModificationException`), `ClockTest.testDefaultClockOnceClosed` (real OfficeFloor opened and closed; a second stale before). Run: all of officeframe, stress skipped: 1143 tests, 0 failures, 9 skipped. Noticed, not changed: a custom `ClockFactory` (`setClockFactory`) is not a `BackgroundScheduling`, so it is told of neither start nor stop.
- 2026-12-25 — 3.18 approved and committed d6d387d7c9; 3.18 done. **Group 3 complete.** Wide run for 3.18 still running (`target/wide-run-3.18.log`); record its result here. Group 4 next (4.1).
- 2026-12-25 — 4.1 reproduced and fix in working tree (awaiting QA, not committed; wide run owed, to run after 3.18's finishes). Worse than listed: the frame took the first match for every escalation procedure, so the **office** escalations were also order dependent in the frame (the compiler's ordering, 4.2, was the only thing ordering them). Fix: `EscalationFlowFactory.SPECIFIC_TO_GENERIC` (public `Comparator<Class<?>>`: inheritance depth descending, then class name — a total order, as a type is always deeper than its super types) and `sortSpecificToGeneric(EscalationFlow[])`; applied in `createEscalationFlows` (function, administration and governance escalations; replaces the TODO) and in `RawOfficeMetaDataFactory` (office escalations). `EscalationProcedureImpl` still takes the first match. Test `EscalationOrderTest` (8: function and office, each for most specific, super type, unrelated type, most generic, with handlers configured most generic first; 6 failed before — every failure went to the `Throwable` handler). Run: all of officeframe, stress skipped: 1151 tests, 0 failures, 9 skipped. For 4.2: the office result is now right whatever order the compiler gives; still to do there — replace the non-transitive comparators in `OfficeNodeImpl` and `ActivityLoaderImpl` (the latter matches in its own array, so is still wrong) with `SPECIFIC_TO_GENERIC`.
- 2026-12-25 — 4.1 approved and committed 7401938774; 4.1 done. **Wide runs owed:** 3.18 (running, `target/wide-run-3.18.log`) and 4.1. 4.2 next.
- 2026-12-25 — Wide run done for 3.18 (working tree before 4.1, whole build, `verify`, stress skipped): 104 of 106 modules; 5559 tests, 0 failures, 3 errors — all `OfficeFloorDockerUtilTest` (Docker socket not allowed in the sandbox); Kotlin not compiled (sandbox). Nothing owed for 3.18.
- 2026-12-25 — 4.2 fix in working tree (awaiting QA, not committed; wide run of the working tree, covering 4.1 and 4.2, running: `target/wide-run-4.2.log`). Both comparators replaced by `EscalationFlowFactory.SPECIFIC_TO_GENERIC` (4.1): `ActivityLoaderImpl` (catches) and `OfficeNodeImpl` (office escalations; unused `Comparator` import removed). Activity was a real misrouting: its comparator gave 0 for unrelated types, so with `IOException`, `SQLException`, `FileNotFoundException` configured in that order `FileNotFoundException` went to the `IOException` handling — test `ActivityLoaderTest.testExceptionOrder` (new `ExceptionOrder.activity.xml`; failed before). Office: since 4.1 the frame orders the office escalations itself, so the compiler's comparator no longer decides the handler and no failing test is possible for it; the change makes the build order total and deterministic. `OfficeSectionEscalationTest.testMostSpecificOfficeEscalation` added to pin the result through the compiler with the cyclic case (`RuntimeException`, `SQLException`, sub type of `RuntimeException`) — it passes before this change (because of 4.1). Run: the two test classes through the reactor, 7 tests, 0 failures. Noticed, not changed: `officecompiler` and `officeactivity` now use a class of the frame's `impl` package (as they already do for others).
- 2026-12-25 — Wide run done for 4.1 and 4.2 (working tree with the 4.2 fix, whole build, `verify`, stress skipped): 104 of 106 modules; 5569 tests, 0 failures, 3 errors — all `OfficeFloorDockerUtilTest` (Docker socket not allowed in the sandbox); Kotlin not compiled (sandbox). **No wide run is owed now.** 4.2 awaits QA.
- 2026-12-25 — 4.2 approved and committed c02d9528a3; 4.2 done. No wide run owed. 4.3 next.
- 2026-12-25 — 4.3 fix in working tree (awaiting QA, not committed; wide run of the working tree running: `target/wide-run-4.3.log`). (1) The three YAML mappers (`ComposeEmployer.MAPPER`, `TeamEmployer`, `SupplierEmployer`) now built with `FAIL_ON_UNKNOWN_PROPERTIES` (Jackson 3 defaults it off). (2) `composition` keys: `ComposeContext.getConfiguration(name, type)` records the name read on the `ComposeSectionSource` (`addReadCompositionContent`); `sourceSection` raises `Unknown composition configuration "<key>"` for each key not read. The check is in `sourceSection` because REST decorators read the keys after `addComposition` returns; the section is sourced after the office is extended, so late reads count. (3) Misspelt `managed-object` / `governance` / `administration` is read as a function (any top level key is a function name), so the block was null and gave a `NullPointerException` under "Failed to source item"; now `Must configure <block> for <name>`. Tests: `ComposeUnknownConfigurationTest` (5; 3 failed before), `TeamTest.unknownKey`, `SupplierTest.unknownKey`, `ManagedObjectTest.unknownKey`/`misspeltManagedObject`, `GovernanceTest.misspeltGovernance`, `AdministrationTest.misspeltAdministration` (failed before, except `ManagedObjectTest.unknownKey` which was first run with the compose fix), `RestTest.unknownCompositionKey` (not run before the fix). **Existing tests changed:** `RestTest` setup now adds a decorator reading `test` and `level`, as 6 of its tests loaded YAML with those `composition` keys while nothing read them (now an issue). Run: officecompose 35; team, supplier, managed object, govern, admin, escalation test classes; `RestTest` 17, `RestSecurityTest` 19, woof 64 — 0 failures. Noticed, not changed: path level REST files (`RestEndpointConfig`, `@JsonAnySetter`) still accept any key (read only when a method does not set the key, so reads cannot tell unknown from unused); `HttpSecurityConfiguration` any-setter is keyed by security name; a misspelt block whose content is also valid for a function with a class (e.g. `managedobject: {class: X}`) is reported as the block missing, not as a misspelling; users of `ComposeEmployer.MAPPER` outside this repository (OfficeSpring) are now strict too — not checked here.
- 2026-12-25 — 4.3 approved (including the `RestTest` setup change) and committed 8294854480; 4.3 done. **Wide run owed for 4.3** (running on the same tree: `target/wide-run-4.3.log`; result to be logged here). 4.4 next.
- 2026-12-25 — 4.4 fix in working tree (awaiting QA, not committed). `StreamReadFeature.STRICT_DUPLICATE_DETECTION` enabled on the three YAML mappers (`ComposeEmployer.MAPPER`, `TeamEmployer`, `SupplierEmployer`), so a key given twice at any level fails the read with `Duplicate Object property "<key>"` (an issue for compositions; the exception for teams and suppliers). No change to `setFunction` needed: the parser rejects the second function before it is set. Tests: `ComposeDuplicateConfigurationTest` (3: function, key of a function, key of a mapping), `TeamTest.duplicateKey`, `SupplierTest.duplicateKey` — all failed before. Run (each module alone, as the 4.3 wide run was still using the reactor): officecompose 38, officeteam 7, officesupplier 5 — 0 failures. **Owed:** the modules that depend on these (managed object, govern, admin, escalation, REST, security, woof, tutorials) have not been run with 4.4 — to be covered by a wide run once the 4.3 one finishes.
- 2026-12-25 — 4.4 approved and committed f07e68383e; 4.4 done. **Wide runs owed:** 4.3 (running, `target/wide-run-4.3.log`) and 4.4 (dependant modules not yet run with it). 4.5 next.
- 2026-12-25 — 4.5 fix in working tree (awaiting QA, not committed; only officecompiler run so far — wide run owed, to start when the 4.3 one finishes). `VariableAnnotation` now carries direction (`isRead()`, `isWrite()`; new 4 argument constructor; the 2 argument one stays and means both, for sources that do not know — the script procedure source uses it). `@Val` and `In` read, `Out` writes, `Var` does both (`AbstractVariableClassDependencyManufacturer.isRead()/isWrite()`). `VariableOfficeExtensionService` records per variable the functions reading it and whether anything writes it, and registers an office `CompletionExplorer` that raises `Variable <name> is read by <functions> but nothing writes it (variables written: <same qualifier or same type>)`. A variable given a decorator (`CompileOfficeFloor` `variable(...)`, made available outside the functions) counts as written. Test `VariableProducerTest` (6: `@Val` and `In` with no writer, written as `Integer` but read as `Long`; no issue for `Out<Integer>` read as `int`, for `Var`, for a decorated variable; 3 failed before). Run: officecompiler `net.officefloor.plugin.**` and `net.officefloor.compile.**`: 1389 tests, 0 failures. Noticed, not changed: `@Val Number` against `Out<Integer>` is still a different variable (identity is the exact type name) — it is now reported at compile rather than null at runtime, not matched; `ProcedureVariableType` still does not expose direction; the check is per office and only knows writers that are function parameters.
- 2026-12-25 — Wide run done for 4.3 (whole build, `verify`, stress skipped; started on the 4.3 tree, the 4.4 and 4.5 edits came after their modules were packaged so it does not cover them): 104 of 106 modules; 5581 tests, 0 failures, 3 errors — all `OfficeFloorDockerUtilTest` (Docker socket not allowed in the sandbox); Kotlin not compiled (sandbox). **Wide run owed for 4.4 and 4.5** — running on the working tree: `target/wide-run-4.5.log`.
- 2026-12-25 — Wide run done for 4.4 and 4.5 (working tree with the 4.5 fix, whole build, `verify`, stress skipped): 104 of 106 modules; 5592 tests, 0 failures, 3 errors — all `OfficeFloorDockerUtilTest` (Docker socket not allowed in the sandbox); Kotlin not compiled (sandbox). No existing test or tutorial reads a variable that nothing writes. **No wide run is owed now.** 4.5 awaits QA.
- 2026-12-25 — 4.5 approved and committed 90a1acbb79; 4.5 done. No wide run owed. 4.6 next.
- 2026-12-25 — 4.6 fix in working tree (awaiting QA, not committed; wide run of the working tree running: `target/wide-run-4.6.log`). Wider than listed: the function level `escalations` matched by exact name too (a super type there was reported as "does not escalate"). `ComposeSectionSource.link` has a new overload taking a class loader function and a callback: an escalation is handled by the same name, else by the most specific configured type it is assignable to (`EscalationFlowFactory.SPECIFIC_TO_GENERIC`, 4.1); **the function's (or item's) own `escalations` are used before the composition's**, whatever their specificity (my choice — as an inner catch before an outer one). Flows still match by name only (old overload). Each composition escalation able to handle some escalation (even if overridden or shadowed by a more specific one) is flagged on the `ComposeSectionSource`; at the end of `sourceSection` the rest are reported: `Composition configures escalation <type> but nothing escalates it` / `but it is an unknown class`. `ComposeContext.linkEscalations` (governance, administration) goes through the same matching. Test `ComposeEscalationTest` (6: composition super type, function super type, most specific, function before composition, not escalated, unknown class — all failed before, `mostSpecific` because the thrown type was a sub type of both keys). Run: compose 44, team, supplier, managed object, govern, admin, escalation, `RestTest`, `RestSecurityTest`, woof — 0 failures. Noticed, not changed: only escalations declared by a function can be handled (an undeclared `RuntimeException` has no output to link), so `java.lang.Exception` on a composition whose functions declare nothing is now reported as nothing escalating it; administration escalation linking is still a TODO no-op.
- 2026-12-25 — Wide run done for 4.6 (working tree with the 4.6 fix, whole build, `verify`, stress skipped): 104 of 106 modules; 5598 tests, 0 failures, 3 errors — all `OfficeFloorDockerUtilTest` (Docker socket not allowed in the sandbox); Kotlin not compiled (sandbox). **No wide run is owed now.** 4.6 awaits QA (including the choice: function level `escalations` before the composition's).
- 2026-12-25 — 4.6 approved (function level `escalations` before the composition's) and committed 7c7ffa2b29; 4.6 done. No wide run owed. 4.7 next.
- 2026-12-25 — 4.7 fix in working tree (awaiting QA, not committed; wide run of the working tree running: `target/wide-run-4.7.log`). (1) `method:` is never ignored: `ComposeSectionSource.loadProcedure` checks a configured method against the (distinct) method names listed for the class — `Method <name> not found for <function> (<class> has public methods: …)`; without `method:` the only name is used, else it is required. (2) Overloads: `ClassProcedureSource.loadMethod` counts the non bridge methods of the name and fails with `Method <name> is overloaded on <class> (<n> methods of that name), so unable to determine which to use` rather than taking the first of `getMethods()`; this is in the procedure module, so it applies to every user of class procedures (woof, activity), not only compose. (3) Conflicting keys: `class` may not also have `procedure`, `resource`, `source`, `location`, `input`; `procedure` may not also have `source`, `location`, `input`; `source` may not also have `method`, `resource` — `Function <name> is configured with <key>, so may not also configure <keys>`. (4) Same as (1) for `input:` on a section with the one input: checked, not ignored. Test `ComposeMethodTest` (12; 9 failed before; `matchingMethod`, `matchingInput` and `bridgeMethod` are pins that pass before). Run: officeprocedure 50, officecompose 56 — 0 failures. Noticed, not changed: `ClassProcedureSource.listProcedures` still lists an overloaded or bridged name more than once (tools see duplicates); a function with none of `class`, `procedure`, `source` goes to the section path with a null source; `properties:` on a custom procedure is not passed (4.8).
- 2026-12-25 — Wide run done for 4.7 (working tree with the 4.7 fix, whole build, `verify`, stress skipped): 104 of 106 modules; 5610 tests, 0 failures, 3 errors — all `OfficeFloorDockerUtilTest` (Docker socket not allowed in the sandbox); Kotlin not compiled (sandbox). No existing test or tutorial relies on an overloaded method name. **No wide run is owed now.** 4.7 awaits QA.
- 2026-12-25 — 4.7 approved and committed b09479d294; 4.7 done. No wide run owed. 4.8 next.
- 2026-12-25 — 4.8 fix in working tree (awaiting QA, not committed; wide run of the working tree running: `target/wide-run-4.8.log`). `properties:` was dropped in four places: a custom procedure of a composition (an empty list was passed), and a `class:` managed object, governance and administration (only the `source:` branch read them). Now: `ComposeSectionSource.loadProcedureProperties` (the existing loading of the class procedure, extracted) is used for custom procedures too — so the `{function}.procedure.{name}` context properties also reach them; the three employers add the configured properties to the class based source and to the list its type is loaded with. Tests: `ComposeArchitectTest.customProcedureProperties` (`MockCustomProcedureSource` now records `mock.property`), `ManagedObjectTest.classProperties` (constructor `@Property`), `AdministrationTest.classProperties` (method `@Property`) — all failed before. **No failing test for governance:** a governance class has no means to read a property (`ClassGovernanceSource` requires exactly the one parameter), so the change there is by reading only. Run: officeprocedure 50, officecompose 57, officemanagedobject 9, officegovern 4, officeadmin 6 — 0 failures. **Not fixed, for Daniel to decide:** governance and administration `outputs:` / `escalations:` are checked against the type but `link()` is a no-op TODO — the compiler has no API to link a flow or escalation of an `OfficeGovernance` / `OfficeAdministration` (only `OfficeManagedObjectFlow`), so a configured handler is silently not linked; fixing needs new compiler API, or else an issue saying it is not supported (which would fail `GovernanceTest.complete`, whose YAML configures them).
- 2026-12-25 — 4.8 approved and committed 92cc5edb3b; 4.8 done (wide run still running: `target/wide-run-4.8.log`, result to be logged here). Daniel: governance and administration handlers are to be implemented — added as 4.12. 4.9 next.
- 2026-12-25 — 4.9 fix in working tree (awaiting QA, not committed; only officecompiler run so far — **wide run owed**, to start when the 4.8 one finishes). The four team auto-wire sites (`ManagedFunctionNodeImpl`, `GovernanceNodeImpl`, `AdministrationNodeImpl`, `ManagedObjectSourceNodeImpl` twice) used `findAutoWireLinks` and linked only when exactly one team matched, so two matching teams gave no team and no issue. New `AutoWirer.findAutoWireLink` (no match is fine, more than one match raises the auto-wirer's existing issue: `Multiple auto-wires (…) matching multiple targets (…)` / `Duplicate auto-wire targets (…)`) used at those sites. Test `AutoWireTeamAmbiguityTest` (3: one team used, two teams reported — failed before, no team is no issue). Run: officecompiler `net.officefloor.compile.**` and `net.officefloor.plugin.**`: 1392 tests, 0 failures. Noticed, not changed: the match is by rounds (qualifier and exact type first), so teams matched in different rounds are not ambiguous — the earlier round wins, as before.
- 2026-12-25 — Wide run done for 4.8 (whole build, `verify`, stress skipped; the 4.9 edits came after officecompiler was packaged, so it does not cover them): 104 of 106 modules; 5613 tests, 0 failures, 3 errors — all `OfficeFloorDockerUtilTest` (Docker socket not allowed in the sandbox); Kotlin not compiled (sandbox). Nothing owed for 4.8. **Wide run owed for 4.9** — running on the working tree: `target/wide-run-4.9.log`.
- 2026-12-25 — 4.9 approved and committed ce2dfb7354; 4.9 done. **Wide run owed for 4.9** (running: `target/wide-run-4.9.log`; result to be logged here). 4.10 next.
- 2026-12-25 — Sandbox (Daniel's choice): `~/.claude/settings.json` now has `sandbox.network.allowAllUnixSockets: true` (Linux cannot allow only the Docker socket) and `~/.local/share/kotlin` in `sandbox.filesystem.allowWrite` (the Kotlin daemon writes there). Runs started after this should no longer lose the Docker tests and the Kotlin module; the 4.9 wide run was started before it.
- 2026-12-25 — 4.10 fix in working tree (awaiting QA, not committed; only officecompiler run so far — **wide run owed**, to start when the 4.9 one finishes). `ClassDependenciesManager.createClassDependencyFactory`: `isUseFactory` was reset to true per parameter but never set false, so every matching manufacturer replaced the factory (last wins, the opposite of the "provided by … earlier in services listing" log) and each also registered its dependencies, flows and escalations. Now set false once the first factory is taken (later manufacturers still run, so their annotations are added, but `build()` gives no index and escalations are not added) and reset to true after the manufacturers. The log named the array class, not the manufacturer (`useManufacturer.getClass()` → `useManufacturer[0].getClass()`). Test `FirstDependencyManufacturerTest` (`@Property("property") Logger` — `Logger` is listed before `Property`; failed before as the property `String` was the dependency). Run: officecompiler `net.officefloor.compile.**` and `net.officefloor.plugin.**`: 1393 tests, 0 failures. Noticed, not changed: a parameter matched by two manufacturers is still only logged at info, not reported as an issue; annotations of the ignored manufacturers are still added (so `@Property @Val` would still register a variable annotation).
- 2026-12-25 — 4.10 approved and committed 8ac5c995ea; 4.10 done. **Wide runs owed:** 4.9 (running, `target/wide-run-4.9.log`) and 4.10. 4.11 next.
