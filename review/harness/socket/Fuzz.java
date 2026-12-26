import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.officefloor.server.http.*;
import net.officefloor.server.http.impl.*;
import net.officefloor.server.http.parse.*;
import net.officefloor.server.http.parse.HttpRequestParser.HttpRequestParserMetaData;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.impl.*;

public class Fuzz {
  static String describe(HttpRequestParser p) {
    StringBuilder sb = new StringBuilder();
    sb.append(p.getMethod().get().getName()).append(' ').append(p.getRequestURI().get()).append(' ').append(p.getVersion().getName()).append('\n');
    for (NonMaterialisedHttpHeader h : p.getHeaders()) { HttpHeader m = h.materialiseHttpHeader(); sb.append(m.getName()).append('=').append(m.getValue()).append('\n'); }
    ByteSequence e = p.getEntity(); sb.append("E:");
    for (int i = 0; i < e.length(); i++) sb.append((char) (e.byteAt(i) & 0xff));
    return sb.toString();
  }
  public static void main(String[] a) throws Exception {
    // (a) content-length overflow
    {
      ThreadLocalStreamBufferPool pool = new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(8192), 0, 0);
      HttpRequestParser p = new HttpRequestParser(new HttpRequestParserMetaData(50, 2048, 1024 * 1024));
      String head = "GET / HTTP/1.1\r\nContent-Length: ";
      // total length = head + 20 digits + 4
      int total = head.length() + 20 + 4;
      java.math.BigInteger v = java.math.BigInteger.ONE.shiftLeft(64).subtract(java.math.BigInteger.valueOf(total));
      String req = head + v.toString() + "\r\n\r\n";
      System.out.println("req len " + req.length() + " total " + total + " : " + req.replace("\r\n", "\\r\\n"));
      StreamBuffer<ByteBuffer> b = pool.getPooledStreamBuffer();
      b.pooledBuffer.put(req.getBytes(StandardCharsets.US_ASCII));
      p.appendStreamBuffer(b);
      int count = 0;
      try { while (p.parse()) { count++; if (count >= 100000) break; } } catch (Throwable ex) { System.out.println("ex " + ex); }
      System.out.println("OVERFLOW: parse() returned true " + count + " times for ONE request; entity length=" + p.getEntity().length());
    }
    // (b) fuzz
    String[] reqs = {
      "GET /a HTTP/1.1\r\nHost: x\r\n\r\n",
      "POST /b?x=1 HTTP/1.1\r\nHost: yy\r\nContent-Length: 5\r\n\r\nhello",
      "PUT /c HTTP/1.0\r\nContent-Length: 11\r\nA: b\r\n\r\nhello world",
      "DELETE /d HTTP/1.1\r\n\r\n",
      "OPTIONS * HTTP/1.1\r\nX-Long: aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\r\n\r\n",
      "HEAD / HTTP/1.1\r\nAccept:  */*  \r\n\r\n",
      "PATCH /e HTTP/1.1\r\nContent-Length: 3\r\n\r\n\r\n\r",
      "GET / HTTP/1.1\r\nEmpty:\r\nB: c\r\n\r\n",
      "CONNECT h:1 HTTP/1.1\r\n\r\n",
      "GET /z HTTP/2\r\nH: \u00ff\u00ff\r\n\r\n",
    };
    Random rnd = new Random(42);
    int failures = 0; Map<String,Integer> kinds = new TreeMap<>();
    for (int iter = 0; iter < 200000 && failures < 400; iter++) {
      int cap = 1 + rnd.nextInt(rnd.nextBoolean() ? 20 : 300);
      ThreadLocalStreamBufferPool pool = new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(cap), 0, 0);
      HttpRequestParser p = new HttpRequestParser(new HttpRequestParserMetaData(50, 2048, 1024 * 1024));
      int n = 1 + rnd.nextInt(5);
      List<String> exp = new ArrayList<>(); java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
      for (int i = 0; i < n; i++) {
        String r = reqs[rnd.nextInt(reqs.length)];
        bo.write(r.getBytes(StandardCharsets.ISO_8859_1));
        // expected from single-shot parse
        ThreadLocalStreamBufferPool p1 = new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(4096), 0, 0);
        HttpRequestParser single = new HttpRequestParser(new HttpRequestParserMetaData(50, 2048, 1024 * 1024));
        StreamBuffer<ByteBuffer> sbuf = p1.getPooledStreamBuffer(); sbuf.pooledBuffer.put(r.getBytes(StandardCharsets.ISO_8859_1));
        single.appendStreamBuffer(sbuf);
        if (!single.parse()) throw new IllegalStateException("single parse failed " + r);
        exp.add(describe(single));
      }
      byte[] data = bo.toByteArray();
      List<String> got = new ArrayList<>(); String err = null; StringBuilder splits = new StringBuilder();
      StreamBuffer<ByteBuffer> cur = null; int pos = 0;
      try {
        while (pos < data.length) {
          int chunk = Math.min(data.length - pos, 1 + rnd.nextInt(rnd.nextInt(4) == 0 ? 3 : 40));
          splits.append(chunk).append(',');
          // deliver chunk as socket manager would: fill cur, service after each read
          int rem = chunk;
          while (rem > 0) {
            if (cur == null || cur.pooledBuffer.remaining() == 0) cur = pool.getPooledStreamBuffer();
            int w = Math.min(rem, cur.pooledBuffer.remaining());
            cur.pooledBuffer.put(data, pos, w); pos += w; rem -= w;
            p.appendStreamBuffer(cur);
            while (p.parse()) got.add(describe(p));
          }
        }
      } catch (Throwable ex) { err = ex.toString() + (ex instanceof HttpException ? " " + ((HttpException) ex).getHttpStatus() : ""); }
      if (err != null || !got.equals(exp)) {
        failures++;
        String kind = err != null ? err : (got.size() != exp.size() ? "count " + got.size() + " vs " + exp.size() : "content differs");
        kinds.merge(kind.length() > 90 ? kind.substring(0, 90) : kind, 1, Integer::sum);
        if (failures <= 6) {
          System.out.println("FAIL cap=" + cap + " splits=" + splits + " err=" + err + "\n data=" + new String(data, StandardCharsets.ISO_8859_1).replace("\r\n", "\\r\\n") + "\n got=" + got.toString().replace("\n", "|") + "\n exp=" + exp.toString().replace("\n", "|"));
        }
      }
    }
    System.out.println("failures=" + failures + " kinds=" + kinds);
  }
}
