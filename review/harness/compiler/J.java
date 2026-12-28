import net.officefloor.activity.compose.*;
import net.officefloor.activity.compose.build.ComposeEmployer;
public class J {
  public static void main(String[] a) throws Exception {
    String[] ys = {
      "service:\n  class: A\n  nxt: other\n  output: {x: y}\n",
      "service:\n  class: A\n  next: b\nb:\n  class: B\nb:\n  class: C\n",
      "service:\n  class: A\n  class: B\n",
      "service:\n  class: A\n  outputs:\n    x: one\n    x: two\n",
      "service:\nb:\n  class: B\n",
      "",
      "composition:\n  escalation:\n    java.lang.Exception: h\nservice:\n  class: A\n",
      "service:\n  class: A\n  govern: tx\n",
      "service: hello\n",
    };
    for (String y : ys) {
      try { ComposeConfiguration c = ComposeEmployer.MAPPER.readValue(y, ComposeConfiguration.class);
        System.out.println(c); } catch (Exception e) { System.out.println("EX " + e.getClass().getSimpleName()+": "+e.getMessage().split("\n")[0]); }
    }
  }
}
