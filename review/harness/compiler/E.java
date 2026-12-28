import java.util.*;
public class E {
  static class NotFoundException extends RuntimeException {}
  public static void main(String[] a) {
    Map<String,Class<?>> names = new LinkedHashMap<>();
    names.put("java.lang.RuntimeException", RuntimeException.class);
    names.put("java.sql.SQLException", java.sql.SQLException.class);
    names.put("net.example.NotFoundException", NotFoundException.class);
    Comparator<String> c = (x, y) -> { Class<?> A = names.get(x), B = names.get(y);
      if (A != B) { if (A.isAssignableFrom(B)) return 1; else if (B.isAssignableFrom(A)) return -1; }
      return String.CASE_INSENSITIVE_ORDER.compare(x, y); };
    String[] k = names.keySet().toArray(new String[0]);
    int[][] perms = {{0,1,2},{0,2,1},{1,0,2},{1,2,0},{2,0,1},{2,1,0}};
    for (int[] p : perms) { List<String> l = new LinkedList<>(); for (int i : p) l.add(k[i]);
      String in = l.toString(); Collections.sort(l, c); System.out.println(in + " -> " + l); }
    Map<String,Object> hm = new HashMap<>(); for (String s : k) hm.put(s, s);
    System.out.println("HashMap order: " + hm.keySet());
  }
}
