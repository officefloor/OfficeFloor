import java.io.*;
import net.officefloor.compile.spi.office.*;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.server.http.*;
import net.officefloor.server.http.mock.*;
import net.officefloor.web.*;
import net.officefloor.web.build.*;
import net.officefloor.web.compile.WebCompileOfficeFloor;
import net.officefloor.plugin.section.clazz.Next;

public class Full {
  @HttpParameters
  public static class P implements Serializable {
    protected String param;
    public void setParam(String param) { this.param = param; }
  }
  public static class Svc {
    public void service(P p, ServerHttpConnection c) throws IOException { c.getResponse().getEntityWriter().write("Parameter=" + p.param); }
  }
  public static class Val {
    public void service(@HttpQueryParameter("param") String p, ServerHttpConnection c) throws IOException { c.getResponse().getEntityWriter().write("Q=" + p); }
  }
  public static class Redir {
    @Next("redirect") public void service() {}
  }
  static MockHttpServer server;
  static String show(MockHttpResponse r) {
    String e = r.getEntity(null); 
    StringBuilder sb = new StringBuilder(r.getStatus().getStatusCode() + " [" + (e.length() > 150 ? e.substring(0,150) : e) + "]");
    for (WritableHttpCookie c : r.getCookies()) sb.append(" cookie:" + c.toResponseHeaderValue());
    return sb.toString();
  }
  public static void main(String[] a) throws Exception {
    WebCompileOfficeFloor compile = new WebCompileOfficeFloor(null);
    compile.officeFloor((context) -> {
      server = MockHttpServer.configureMockHttpServer(context.getDeployedOffice().getDeployedOfficeInput(WebArchitect.HANDLER_SECTION_NAME, WebArchitect.HANDLER_INPUT_NAME));
    });
    compile.web((context) -> {
      context.link(false, "POST", "/form", Svc.class);
      context.link(false, "GET", "/q", Val.class);
      HttpUrlContinuation cont = context.link(false, "/path", Svc.class);
      OfficeArchitect office = context.getOfficeArchitect();
      OfficeSection s = context.addSection("REDIRECT", Redir.class);
      office.link(context.getWebArchitect().getHttpInput(false, "POST", "/redirect").getInput(), s.getOfficeSectionInput("service"));
      office.link(s.getOfficeSectionOutput("redirect"), cont.getRedirect(null));
    });
    OfficeFloor of = compile.compileAndOpenOfficeFloor();
    try {
      for (String m : new String[]{"HEAD","OPTIONS"}) { MockHttpResponse hr = server.send(MockHttpServer.mockRequest("/q?param=v").method(HttpMethod.getHttpMethod(m))); System.out.println("M " + m + ": " + show(hr) + " allow=" + hr.getHeader("allow")); }
      System.out.println("HO no content-type json: " + show(server.send(MockHttpServer.mockRequest("/form").method(HttpMethod.POST).header("Content-Type", "APPLICATION/X-WWW-FORM-URLENCODED").entity("param=value"))));
      System.out.println("F1 plain: " + show(server.send(MockHttpServer.mockRequest("/form").method(HttpMethod.POST).header("Content-Type", "application/x-www-form-urlencoded").entity("param=value"))));
      System.out.println("F2 charset: " + show(server.send(MockHttpServer.mockRequest("/form").method(HttpMethod.POST).header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8").entity("param=value"))));
      System.out.println("F3 eq-in-value: " + show(server.send(MockHttpServer.mockRequest("/form").method(HttpMethod.POST).header("Content-Type", "application/x-www-form-urlencoded").entity("param=abc=="))));
      System.out.println("Q1 flag: " + show(server.send(MockHttpServer.mockRequest("/form?flag&param=x").method(HttpMethod.POST))));
      System.out.println("Q2 token==: " + show(server.send(MockHttpServer.mockRequest("/q?param=abc=="))));
      System.out.println("Q3 utf8: " + show(server.send(MockHttpServer.mockRequest("/q?param=%C3%A9"))));
      System.out.println("Q4 ofr cookie: " + show(server.send(MockHttpServer.mockRequest("/q?param=v").header("cookie", "ofr=1"))));
      MockHttpResponse r = server.send(MockHttpServer.mockRequest("/redirect?param=ORIGINAL").method(HttpMethod.POST));
      System.out.println("RD1: " + show(r));
      MockHttpResponse r2 = server.send(MockHttpServer.mockRequest("/path").cookies(r));
      System.out.println("RD2 follow: " + show(r2));
      MockHttpResponse r3 = server.send(MockHttpServer.mockRequest("/path?param=NEW").cookies(r));
      System.out.println("RD3 later request to same path with new param: " + show(r3));
      MockHttpResponse r4 = server.send(MockHttpServer.mockRequest("/path/sub?param=NEW").cookies(r));
      System.out.println("RD4: " + show(r4));
    } finally { of.closeOfficeFloor(); }
  }
}
