import java.io.*;
import net.officefloor.activity.compose.*;
import net.officefloor.activity.compose.build.*;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.office.*;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.plugin.section.clazz.*;
import net.officefloor.plugin.variable.*;
public class H {
  public static StringBuilder log = new StringBuilder();
  public static class Trigger { @Next("handle") public String trigger(@Parameter String p) { return p; } }
  public static class Thrower { public void service() throws IOException, FileNotFoundException { throw new FileNotFoundException("x"); } }
  public static class IoH { public void h(@Parameter IOException e) { log.append("IOException-handler "); } }
  public static class FnfH { public void h(@Parameter FileNotFoundException e) { log.append("FileNotFound-handler "); } }
  public static class One { public void only() { log.append("only "); } }
  public static class Other { public void other() { log.append("other "); } }
  public static class Prod { public void p(Out<Integer> o) { o.set(5); log.append("prod "); } }
  public static class Cons { public void c(@Val Long v, In<String> s, @Val Number n) { log.append("cons v=" + v + " s=" + s.get() + " n=" + n + " "); } }
  public static class RetInt { public Integer r() { return 1; } }
  public static class TakeStr { public void t(@Parameter String s) { log.append("take " + s); } }
  public static class TakePrim { public void t(@Parameter int s) { log.append("takeprim " + s); } }
  public static void main(String[] a) throws Throwable {
    for (String f : a) {
      log.setLength(0);
      try {
        CompileOfficeFloor compiler = new CompileOfficeFloor();
        compiler.office((office) -> {
          ComposeArchitect ca = ComposeEmployer.employComposeArchitect(office.getOfficeArchitect(), office.getOfficeSourceContext());
          PropertyList props = office.getOfficeSourceContext().createPropertyList();
          OfficeSectionInput input = ca.addComposition("compose", ComposeContext::getStartFunction, "y/" + f, props, ComposeConfiguration.class);
          OfficeSection trigger = office.addSection("trigger", Trigger.class);
          office.getOfficeArchitect().link(trigger.getOfficeSectionOutput("handle"), input);
        });
        try (OfficeFloor of = compiler.compileAndOpenOfficeFloor()) {
          CompileOfficeFloor.invokeProcess(of, "trigger.trigger", null);
        }
        System.out.println("### " + f + " OK: " + log);
      } catch (Throwable t) {
        String m = String.valueOf(t); System.out.println("### " + f + " FAIL (" + log + "): " + m.substring(0, Math.min(700, m.length())));
      }
    }
  }
}
