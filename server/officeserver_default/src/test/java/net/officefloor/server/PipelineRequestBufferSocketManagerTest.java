/*-
 * #%L
 * Default OfficeFloor HTTP Server
 * %%
 * Copyright (C) 2005 - 2020 Daniel Sagenschneider
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

package net.officefloor.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferPool;
import net.officefloor.server.stream.impl.ThreadLocalStreamBufferPool;

/**
 * <p>
 * Ensures the {@link StreamBuffer} instances containing a request are not
 * released while the request is still being serviced.
 * <p>
 * Responses are always sent to the client in the order of the requests.
 * However, pipelined requests are serviced independently. Therefore, a later
 * request may write its response before an earlier request. Such a response is
 * held until all earlier requests have responded.
 * <p>
 * A read {@link StreamBuffer} may contain the bytes of multiple pipelined
 * requests. Therefore, a later request writing its response must not release
 * the {@link StreamBuffer} of an earlier request that is yet to write its
 * response. Otherwise, the {@link StreamBuffer} is re-used from the
 * {@link StreamBufferPool} (possibly by another connection) and the earlier
 * request reads another request's bytes.
 *
 * @author Daniel Sagenschneider
 */
public class PipelineRequestBufferSocketManagerTest extends AbstractSocketManagerTester {

	/**
	 * Size of the {@link StreamBuffer}.
	 */
	private static final int BUFFER_SIZE = 16;

	@Override
	protected int getBufferSize() {
		return BUFFER_SIZE;
	}

	@Override
	protected StreamBufferPool<ByteBuffer> createStreamBufferPool(int bufferSize) {
		// Pool as per production, so released buffers are re-used
		return new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(bufferSize), 10, 10);
	}

	/**
	 * Ensure the first pipelined request can still read its bytes after the second
	 * pipelined request has written its response. The second response is held, so
	 * the client still receives the responses in the order of the requests.
	 */
	@Test
	public void requestBuffersKeptUntilEarlierPipelinedRequestsRespond() throws Exception {
		this.tester = new SocketManagerTester(1);

		// State of the server (only accessed by the single socket listener thread)
		AtomicInteger connectionCount = new AtomicInteger(0);
		@SuppressWarnings("unchecked")
		StreamBuffer<ByteBuffer>[] firstRequestBuffer = new StreamBuffer[1];
		ResponseWriter[] firstRequestWriter = new ResponseWriter[1];
		CountDownLatch isSecondResponseWritten = new CountDownLatch(1);

		// Bind to server socket
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> {
			if (connectionCount.incrementAndGet() == 1) {

				// First connection, with a request per buffer
				AtomicInteger bufferCount = new AtomicInteger(0);
				return (buffer, bytesRead, isNewBuffer) -> {
					if (!isNewBuffer) {
						return;
					}
					switch (bufferCount.incrementAndGet()) {
					case 1:
						// First request is within the first buffer
						firstRequestBuffer[0] = buffer;
						requestHandler.handleRequest(1);
						break;
					case 2:
						// Second request completes in the second buffer
						requestHandler.handleRequest(2);
						break;
					}
				};

			} else {
				// Another connection, with request once filled a buffer
				AtomicInteger totalBytes = new AtomicInteger(0);
				return (buffer, bytesRead, isNewBuffer) -> {
					int previousTotal = totalBytes.getAndAdd((int) bytesRead);
					if ((previousTotal < BUFFER_SIZE) && (totalBytes.get() >= BUFFER_SIZE)) {
						requestHandler.handleRequest(3);
					}
				};
			}
		}, (socketServicer) -> (request, responseWriter) -> {
			switch (request) {
			case 1:
				// First request is still being serviced (writes its response later)
				firstRequestWriter[0] = responseWriter;
				break;

			case 2:
				// Second request writes its response immediately. The response is not
				// sent to the client, as held until the first request responds.
				responseWriter.write(null, this.tester.createStreamBuffer(responseWriter, 2));
				isSecondResponseWritten.countDown();
				break;

			case 3:
				// Request on other connection has arrived
				responseWriter.write(null, this.tester.createStreamBuffer(responseWriter, 3));

				// First request now reads its bytes to write its response
				ByteBuffer firstRequestBytes = firstRequestBuffer[0].pooledBuffer;
				ResponseWriter writer = firstRequestWriter[0];
				StreamBuffer<ByteBuffer> response = writer.getStreamBufferPool().getPooledStreamBuffer();
				for (int i = 0; i < BUFFER_SIZE; i++) {
					response.write(firstRequestBytes.get(i));
				}
				writer.write(null, response);
				break;

			default:
				fail("Invalid request " + request);
			}
			return null;
		});

		this.tester.start();

		// Bytes of the requests
		byte[] firstRequest = new byte[BUFFER_SIZE];
		Arrays.fill(firstRequest, (byte) 'A');
		byte[] otherConnectionRequest = new byte[BUFFER_SIZE];
		Arrays.fill(otherConnectionRequest, (byte) 'Z');

		try (Socket client = this.tester.getClient()) {

			// Pipeline the first request (fills buffer) and second request
			OutputStream outputStream = client.getOutputStream();
			outputStream.write(firstRequest);
			outputStream.write('B');
			outputStream.flush();

			// Wait for second request to write its response (held, so nothing sent)
			assertTrue(isSecondResponseWritten.await(3, TimeUnit.SECONDS), "Second request should be serviced");

			// Send request on another connection (allowing re-use of released buffers)
			try (Socket otherClient = this.tester.getClient()) {
				OutputStream otherOutputStream = otherClient.getOutputStream();
				otherOutputStream.write(otherConnectionRequest);
				otherOutputStream.flush();
				assertEquals(3, otherClient.getInputStream().read(), "Incorrect response on other connection");

				// First request should respond with its own bytes
				byte[] firstResponse = client.getInputStream().readNBytes(BUFFER_SIZE);
				assertEquals(new String(firstRequest), new String(firstResponse),
						"First request should read its own bytes (and not bytes of another connection)");

				// Held second response is only sent after the first response
				assertEquals(2, client.getInputStream().read(), "Incorrect second response");
			}
		}
	}

}
