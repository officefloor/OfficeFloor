import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.officefloor.server.http.*;
import net.officefloor.server.http.impl.*;
import net.officefloor.server.http.mock.*;
import net.officefloor.server.stream.*;

public class Scratch {
	static class Cap implements HttpResponseWriter<ByteBuffer> {
		HttpStatus status; HttpHeaderValue ct; long len; StreamBuffer<ByteBuffer> content; WritableHttpHeader h; WritableHttpCookie c;
		public void writeHttpResponse(HttpVersion version, HttpStatus status, WritableHttpHeader httpHeader, WritableHttpCookie httpCookie, long contentLength, HttpHeaderValue contentType, StreamBuffer<ByteBuffer> content) {
			this.status=status; this.ct=contentType; this.len=contentLength; this.content=content; this.h=httpHeader; this.c=httpCookie;
		}
		public void writeHttpExternalResponse() {}
		String body() { if (content==null) return null; MockStreamBufferPool.releaseStreamBuffers(content); return MockStreamBufferPool.getContent(content, StandardCharsets.UTF_8); }
	}
	static MockStreamBufferPool pool = new MockStreamBufferPool();
	static ProcessAwareHttpResponse<ByteBuffer> resp(Cap cap) {
		ProcessAwareServerHttpConnectionManagedObject<ByteBuffer> conn = new ProcessAwareServerHttpConnectionManagedObject<ByteBuffer>(
			new HttpServerLocationImpl(), false, () -> HttpMethod.GET, () -> "/", HttpVersion.HTTP_1_1, null, null, null, null, false, cap, pool);
		return new ProcessAwareHttpResponse<ByteBuffer>(conn, HttpVersion.HTTP_1_1, new MockManagedObjectContext());
	}
	static void t(String name, java.util.concurrent.Callable<Object> c) {
		try { System.out.println(name + " => " + c.call()); } catch (Throwable ex) { System.out.println(name + " => THROWS " + ex); }
	}
	static String esc(String s){ return s.replace("\r","\\r").replace("\n","\\n"); }
	public static void main(String[] a) throws Exception {
		t("date", () -> DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.parse("2026-12-03T10:00:00Z").atZone(ZoneOffset.UTC)));
		for (String cookie : new String[] {"a=\"", "a=\" ; b=2", "=x; a=b", "a=1; a=2", "A=1"}) {
			t("cookie[" + cookie + "]", () -> {
				List<HttpHeader> hs = new ArrayList<>(); hs.add(new SerialisableHttpHeader("cookie", cookie));
				MaterialisingHttpRequestCookies cs = new MaterialisingHttpRequestCookies(new SerialisableHttpRequestHeaders(hs));
				StringBuilder sb = new StringBuilder("len=" + cs.length() + " ");
				for (HttpRequestCookie c : cs) sb.append(c.getName()+"="+c.getValue()+",");
				sb.append(" get(a)=" + (cs.getCookie("a")==null?null:cs.getCookie("a").getValue()));
				for (int i=0;i<cs.length();i++) cs.cookieAt(i);
				return sb;
			});
		}
		t("header CRLF", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			r.getHeaders().addHeader("X-A", "v\r\nSet-Cookie: evil=1");
			r.getCookies().setCookie("n", "v\u010D\u010AX-Injected: 1").setPath("/\r\nX-P: 2");
			r.flushResponseToHttpResponseWriter(null);
			StreamBuffer<ByteBuffer> head = pool.getPooledStreamBuffer();
			cap.h.write(head, pool); cap.c.write(head, pool);
			MockStreamBufferPool.releaseStreamBuffers(head);
			return esc(MockStreamBufferPool.getContent(head, StandardCharsets.ISO_8859_1)); });
		t("reset retained writer", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			ServerWriter w = r.getEntityWriter(); w.write("PARTIAL"); r.reset(); w.write("NEW");
			r.flushResponseToHttpResponseWriter(null); return cap.status + " len=" + cap.len + " body=" + cap.body(); });
		t("reset retained writer + flush", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			ServerWriter w = r.getEntityWriter(); w.write("PARTIAL"); r.reset(); w.write("NEW"); w.flush();
			r.flushResponseToHttpResponseWriter(null); return cap.status + " len=" + cap.len + " ct=" + cap.ct.getValue() + " body=" + cap.body(); });
		t("escalation after unflushed writer", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			ServerWriter w = r.getEntityWriter(); w.write("PARTIAL");
			r.setEscalationHandler(ctx -> { w.write("ERR"); return true; });
			r.flushResponseToHttpResponseWriter(new Exception("x")); return cap.status + " len=" + cap.len + " body=" + cap.body(); });
		t("setContentType(null,null)", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			r.setContentType((String) null, null); return "ok " + r.getContentType(); });
		t("removeHeader empty", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			HttpHeader h = r.getHeaders().addHeader("a","b"); r.getHeaders().removeHeader(h); return r.getHeaders().removeHeader(h); });
		t("removeCookie empty", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			HttpResponseCookie h = r.getCookies().setCookie("a","b"); r.getCookies().removeCookie(h); return r.getCookies().removeCookie(h); });
		t("HttpException entity", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			r.flushResponseToHttpResponseWriter(new HttpException(HttpStatus.BAD_REQUEST, null, "{\"error\":\"bad\"}")); return cap.status + " ct=" + cap.ct.getValue() + " body=" + cap.body(); });
		t("mixed writer then stream", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			r.getEntityWriter().write("AAA"); r.getEntity().write("BBB".getBytes()); r.flushResponseToHttpResponseWriter(null); return "len=" + cap.len + " body=" + cap.body(); });
		t("write after send", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			ServerWriter w = r.getEntityWriter(); w.write("AAA"); r.send(); w.write("BBB"); r.flushResponseToHttpResponseWriter(null); return "len=" + cap.len + " body=" + cap.body(); });
		t("cookie expires LocalDateTime", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			return ((WritableHttpCookie) r.getCookies().setCookie("a","b").setExpires(LocalDateTime.of(2026,12,3,1,2,3))).toResponseHeaderValue(); });
		t("cookie expires Instant", () -> { Cap cap = new Cap(); ProcessAwareHttpResponse<ByteBuffer> r = resp(cap);
			return ((WritableHttpCookie) r.getCookies().setCookie("a","b").setExpires(Instant.parse("2026-12-03T01:02:03Z"))).toResponseHeaderValue(); });
		Locale.setDefault(new Locale("tr","TR"));
		t("turkish header", () -> new String(new HttpHeaderName("X-Request-ID").getName().getBytes(StandardCharsets.US_ASCII)));
	}
}
