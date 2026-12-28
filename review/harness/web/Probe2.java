public class Probe2 {
  public static void main(String[] a) throws Exception {
    for (int k : new int[] {50, 100, 200, 400}) {
      StringBuilder p = new StringBuilder("/orgs/o");
      for (int i = 0; i < k; i++) p.append("/repos/a/issues/a");
      System.out.println("k=" + k + " len=" + p.length() + " " + Probe.routeArgs("GET", p.toString(), "/orgs/{org}/repos/{repo}/issues/{n}/comments", "/orgs/{org}/repos/{repo}", "/orgs/{org}"));
    }
    for (int k : new int[] {50, 100, 200, 400}) {
      StringBuilder p = new StringBuilder("/orgs/o");
      for (int i = 0; i < k; i++) p.append("/repos/a/issues/a");
      System.out.println("only k=" + k + " len=" + p.length() + " " + Probe.routeArgs("GET", p.toString(), "/orgs/{org}/repos/{repo}/issues/{n}/comments").replaceAll("args=.*", ""));
    }
  }
}
