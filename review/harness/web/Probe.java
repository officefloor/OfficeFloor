import java.util.*;
import net.officefloor.server.http.*;
import net.officefloor.server.http.mock.*;
import net.officefloor.web.route.*;
import net.officefloor.web.state.HttpArgument;
import net.officefloor.web.tokenise.HttpRequestTokeniser;
import net.officefloor.web.accept.*;
import net.officefloor.web.build.*;

public class Probe {
  static String routeArgs(String method, String reqPath, String... routes) {
    WebRouterBuilder b = new WebRouterBuilder(null);
    StringBuilder out = new StringBuilder();
    for (String r : routes) {
      b.addRoute(HttpMethod.GET, r, (args, conn, ctx) -> {
        out.append("route=" + r + " args=");
        for (HttpArgument a = args; a != null; a = a.next) out.append(a.name + "=[" + a.value + "] ");
      });
    }
    WebRouter router = b.build();
    MockServerHttpConnection c = MockHttpServer.mockConnection(MockHttpServer.mockRequest(reqPath));
    try {
      long t = System.nanoTime();
      WebServicer s = router.getWebServicer(c, null);
      long ms = (System.nanoTime() - t) / 1000000;
      out.append("(" + s.getMatchResult() + ", " + ms + "ms) ");
      s.service(c);
    } catch (Throwable ex) { out.append(" EX " + ex); }
    return out.toString();
  }
  static String tok(String uri) {
    StringBuilder out = new StringBuilder();
    try {
      HttpRequestTokeniser.tokeniseHttpRequest(MockHttpServer.mockRequest(uri).build(), null,
        (n, v, l) -> { if (l == HttpValueLocation.QUERY) out.append("<" + n + ">=<" + v + "> "); });
    } catch (Throwable ex) { out.append(" EX " + ex); }
    return out.toString();
  }
  static String accept(String accept, String contentType, String... handlers) throws Exception {
    AcceptNegotiatorBuilderImpl<String> b = new AcceptNegotiatorBuilderImpl<>(String.class);
    for (String h : handlers) b.addHandler(h, h);
    AcceptNegotiator<String> n = b.build();
    MockHttpRequestBuilder r = MockHttpServer.mockRequest("/");
    if (accept != null) r.header("accept", accept);
    if (contentType != null) r.header("content-type", contentType);
    String[] hs = n.getHandler(r.build());
    return hs == null ? "null" : Arrays.toString(hs);
  }
  public static void main(String[] a) throws Exception {
    System.out.println("R1 " + routeArgs("GET", "/user/123/?x=1", "/user/{id}"));
    System.out.println("R1b " + routeArgs("GET", "/user/123/", "/user/{id}"));
    System.out.println("R2 " + routeArgs("GET", "/user/a+b", "/user/{id}"));
    System.out.println("R3 " + routeArgs("GET", "/user/%C3%A9", "/user/{id}"));
    System.out.println("R4 " + routeArgs("GET", "/user/a/b/c", "/user/{id}"));
    System.out.println("R5 " + routeArgs("GET", "/user/%zz", "/user/{id}"));
    System.out.println("R6 " + routeArgs("GET", "/a/./b", "/a/b"));
    System.out.println("R7 " + routeArgs("GET", "/user/", "/user/{id}"));
    System.out.println("R8 " + routeArgs("GET", "/user", "/user/{id}"));
    System.out.println("R9 " + routeArgs("GET", "/user/1/orders", "/user/{id}", "/user/{id}/orders"));
    System.out.println("R10 " + routeArgs("GET", "/user/1/orders/x", "/user/{id}", "/user/{id}/orders"));
    for (int n : new int[] {50, 100, 200}) {
      StringBuilder p = new StringBuilder();
      for (int i = 0; i < n; i++) p.append("/a");
      String r = routeArgs("GET", p.toString(), "/{a}/{b}/{c}/{d}/end");
      System.out.println("DOS n=" + n + " len=" + p.length() + " " + r);
    }
    for (String u : new String[] {"/p?token=abc==", "/p?a=b=c&d=e", "/p?flag&x=1", "/a&b", "/a;b?x=1", "/p?n=%C3%A9", "/p?a=1&a=2", "/p?a=", "/p?a", "/p?a=%", "/p?a=%4", "/p?x=1#frag", "/a=b"})
      System.out.println("T " + u + " -> " + tok(u));
    System.out.println("A1 " + accept("application/a, application/b;q=0.5", null, "application/a", "application/b"));
    System.out.println("A2 " + accept("application/b;q=0.5, application/a", null, "application/a", "application/b"));
    System.out.println("A3 " + accept("application/a;q=0, application/b", null, "application/a", "application/b"));
    System.out.println("A4 " + accept("*/*", "application/b; charset=utf-8", "application/a", "application/b"));
    System.out.println("A5 " + accept("*/*", "application/b", "application/a", "application/b"));
    System.out.println("A6 " + accept("application/b,", null, "application/a", "application/b"));
    System.out.println("A7 " + accept("text/html", null, "application/a", "application/b"));
  }
}
