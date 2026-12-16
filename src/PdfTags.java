package io.alex.listok;

import static java.nio.charset.StandardCharsets.*;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.*;
import java.util.zip.InflaterInputStream;

// Read only the optional structure index. Never evaluate actions or follow URLs.
// Every displayed string still comes from Android's PDF renderer or an Alt tag.
final class PdfTags {
  static final int LIMIT = 24 * 1024 * 1024;

  static final class Ref {
    int id;

    Ref(int n) {
      id = n;
    }
  }

  static final class Dict extends HashMap<String, Object> {
    String name(String key) {
      return get(key) instanceof String ? (String) get(key) : "";
    }
  }

  static final class Lit {
    String raw;

    Lit(String s) {
      raw = s;
    }

    String text() {
      if (raw.startsWith("\u00fe\u00ff") || raw.startsWith("\u00ff\u00fe"))
        return new String(raw.getBytes(ISO_8859_1), UTF_16);
      return raw;
    }
  }

  static class Role {
    String kind, alt = "", actual = "";
    int table = -1, row, col, span = 1, rows, cols;

    Role(String s) {
      kind = s;
    }
  }

  static class Part {
    int start, end;
    Role role;

    Part(int a, int b, Role r) {
      start = a;
      end = b;
      role = r;
    }

    boolean image() {
      return role != null && role.kind.equals("/Figure");
    }

    boolean heading() {
      return role != null && role.kind.matches("/H[1-6]?");
    }
  }

  static class Page {
    List<Part> parts = new ArrayList<>();

    void add(int a, int b, Role r) {
      if (a == b && r == null) return;
      if (!parts.isEmpty()) {
        Part p = parts.get(parts.size() - 1);
        if (p.role == r && a == p.end) {
          p.end = b;
          return;
        }
      }
      parts.add(new Part(a, b, r));
    }
  }

  static class Mark {
    Role r;
    StringBuilder text = new StringBuilder();
    int units;

    Mark(Role r) {
      this.r = r;
    }
  }

  static boolean white(char c) {
    return c <= 32;
  }

  static boolean delim(char c) {
    return white(c) || "<>[]{}/()%".indexOf(c) >= 0;
  }

  static class Parser {
    String s;
    int pos, budget = 450000;

    Parser(String x) {
      s = x;
    }

    char ch() {
      return pos < s.length() ? s.charAt(pos) : 0;
    }

    void skip() {
      while (pos < s.length()) {
        if (white(ch())) pos++;
        else if (ch() == '%') {
          while (pos < s.length() && ch() != '\n' && ch() != '\r') pos++;
        } else break;
      }
    }

    String word() {
      skip();
      int a = pos;
      if (pos < s.length()) pos++;
      while (pos < s.length() && !delim(ch())) pos++;
      return s.substring(a, pos);
    }

    static boolean digits(String x) {
      if (x.length() == 0 || x.length() > 9) return false;
      for (int i = 0; i < x.length(); i++) if (x.charAt(i) < '0' || x.charAt(i) > '9') return false;
      return true;
    }

    Object val(int depth) {
      if (depth > 56 || --budget < 0) throw new IllegalArgumentException();
      skip();
      if (pos >= s.length()) throw new IllegalArgumentException();
      if (s.startsWith("<<", pos)) {
        pos += 2;
        Dict d = new Dict();
        skip();
        while (!s.startsWith(">>", pos)) {
          String k = word();
          if (!k.startsWith("/")) throw new IllegalArgumentException();
          d.put(k.substring(1), val(depth + 1));
          skip();
        }
        pos += 2;
        return d;
      }
      if (ch() == '[') {
        pos++;
        ArrayList<Object> a = new ArrayList<>();
        skip();
        while (ch() != ']') {
          a.add(val(depth + 1));
          skip();
        }
        pos++;
        return a;
      }
      if (ch() == '(') {
        pos++;
        StringBuilder b = new StringBuilder();
        int nest = 1;
        while (pos < s.length()) {
          char c = s.charAt(pos++);
          if (c == '\\' && pos < s.length()) {
            c = s.charAt(pos++);
            if (c == '\r' || c == '\n') {
              if (c == '\r' && ch() == '\n') pos++;
              continue;
            }
            int ix = "nrtbf".indexOf(c);
            if (ix >= 0) c = "\n\r\t\b\f".charAt(ix);
            else if (c >= '0' && c <= '7') {
              int v = c - '0';
              for (int i = 0; i < 2 && ch() >= '0' && ch() <= '7'; i++)
                v = v * 8 + s.charAt(pos++) - '0';
              c = (char) (v & 255);
            }
          } else if (c == '(') nest++;
          else if (c == ')' && --nest == 0) break;
          b.append(c);
        }
        return new Lit(b.toString());
      }
      if (ch() == '<') {
        pos++;
        int odd = -1;
        StringBuilder b = new StringBuilder();
        while (pos < s.length() && ch() != '>') {
          int n = Character.digit(s.charAt(pos++), 16);
          if (n < 0) continue;
          if (odd < 0) odd = n;
          else {
            b.append((char) (odd * 16 + n));
            odd = -1;
          }
        }
        if (odd >= 0) b.append((char) (odd * 16));
        if (ch() == '>') pos++;
        return new Lit(b.toString());
      }
      String t = word();
      if (digits(t)) {
        int n = Integer.parseInt(t), p = pos;
        skip();
        if (ch() >= '0' && ch() <= '9' && digits(word())) {
          skip();
          if (ch() == 'R' && (pos + 1 >= s.length() || delim(s.charAt(pos + 1)))) {
            pos++;
            return new Ref(n);
          }
        }
        pos = p;
        return n;
      }
      return t;
    }
  }

  final Map<Integer, Object> objects = new HashMap<>();
  final IdentityHashMap<Dict, String> streams = new IdentityHashMap<>();
  final IdentityHashMap<Dict, Map<Integer, Role>> roles = new IdentityHashMap<>();
  final ArrayList<Dict> pages = new ArrayList<>();
  final Map<Integer, List<Role>> cells = new HashMap<>();
  final IdentityHashMap<Dict, Set<Role>> figures = new IdentityHashMap<>();
  int fuel = 140000, remaining = 32 * 1024 * 1024, tableNo;
  Dict roleMap;

  Object ref(Object o) {
    return o instanceof Ref ? objects.get(((Ref) o).id) : o;
  }

  Dict dict(Object o) {
    Object d = ref(o);
    return d instanceof Dict ? (Dict) d : null;
  }

  static int num(Object o) {
    return o instanceof Integer ? (Integer) o : 0;
  }

  static String str(Object x) {
    return x instanceof Lit ? ((Lit) x).text() : "";
  }

  static final Pattern OBJ =
      Pattern.compile("(?m)(?:^|[\\r\\n\\t ])(\\d{1,9})\\s{1,6}\\d{1,5}\\s{1,6}obj\\b");

  String stream(Dict d) throws Exception {
    String raw = streams.get(d);
    if (raw == null) return "";
    Object f = ref(d.get("Filter"));
    if (f instanceof List && ((List<?>) f).size() == 1) f = ((List<?>) f).get(0);
    if (f == null) return raw;
    if (!"/FlateDecode".equals(f) || remaining <= 0) return "";
    try (InputStream z =
        new InflaterInputStream(new ByteArrayInputStream(raw.getBytes(ISO_8859_1)))) {
      byte[] b = Book.read(z, Math.min(remaining, 6 * 1024 * 1024));
      remaining -= b.length;
      return new String(b, ISO_8859_1);
    }
  }

  static PdfTags index(byte[] bytes, int count) {
    return index(bytes, count, () -> true);
  }

  static PdfTags index(byte[] bytes, int count, BooleanSupplier current) {
    try {
      if (!current.getAsBoolean()) return null;
      String data = new String(bytes, ISO_8859_1);
      if (!data.contains("/Outlines")
          && !data.contains("/StructTreeRoot")
          && !data.contains("/ObjStm")
          && !data.contains("/Annots")) return null;
      PdfTags tags = new PdfTags();
      tags.read(data, current);
      if (!current.getAsBoolean()) return null;
      tags.keepPageStreams();
      tags.indexHeadings();
      return tags.pages.size() == count ? tags : null;
    } catch (Exception | StackOverflowError | OutOfMemoryError ex) {
      return null;
    }
  }

  void read(String data, BooleanSupplier current) throws Exception {
    Matcher m = OBJ.matcher(data);
    Parser p = new Parser(data);
    int at = 0;
    ArrayList<Dict> compressed = new ArrayList<>();
    while (at < data.length() && m.find(at)) {
      if (!current.getAsBoolean()) return;
      int id = Integer.parseInt(m.group(1));
      p.pos = m.end();
      at = p.pos;
      Object x = p.val(0);
      objects.put(id, x);
      p.skip();
      if (x instanceof Dict && data.startsWith("stream", p.pos)) {
        Dict d = (Dict) x;
        int start = p.pos + 6;
        while (start < data.length() && data.charAt(start) == ' ') start++;
        if (data.startsWith("\r", start)) start++;
        if (data.startsWith("\n", start)) start++;
        int size = num(d.get("Length"));
        int end = size > 0 ? start + size : data.indexOf("endstream", start);
        if (end < start || end > data.length()) throw Book.bad();
        at = end;
        if (!d.name("Subtype").equals("/Image")) streams.put(d, data.substring(start, end));
        if (d.name("Type").equals("/ObjStm")) compressed.add(d);
      }
    }
    for (Dict d : compressed) {
      if (!current.getAsBoolean()) return;
      Parser q = new Parser(stream(d));
      int first = num(d.get("First")), n = num(d.get("N"));
      if (n > 20000) throw Book.big();
      for (int i = 0; i < n; i++) {
        if (!current.getAsBoolean()) return;
        int id = Integer.parseInt(q.word()), off = Integer.parseInt(q.word()), save = q.pos;
        q.pos = first + off;
        objects.putIfAbsent(id, q.val(0));
        q.pos = save;
      }
    }
    for (Object obj : objects.values())
      if (obj instanceof Dict) {
        if (!current.getAsBoolean()) return;
        Dict root = (Dict) obj;
        if (!root.name("Type").equals("/Catalog")) continue;
        Dict tree = dict(root.get("StructTreeRoot"));
        pageTree(root.get("Pages"), 0);
        Dict names = dict(root.get("Names"));
        Dict named = dict(root.get("Dests"));
        if (named != null) for (String key : named.keySet()) destinations.put(key, named.get(key));
        if (names != null) readDestinations(names.get("Dests"), 0);
        Dict outline = dict(root.get("Outlines"));
        if (outline != null) readOutline(outline.get("First"), 0, new IdentityHashMap<>());
        if (tree == null) return;
        roleMap = dict(tree.get("RoleMap"));
        walk(tree.get("K"), null, null, 0);
        for (List<Role> list : cells.values()) {
          int rows = 0, cols = 0;
          for (Role role : list) {
            rows = Math.max(rows, role.row + 1);
            cols = Math.max(cols, role.col + role.span);
          }
          for (Role role : list) {
            role.rows = rows;
            role.cols = cols;
          }
        }
        return;
      }
  }

  // Once the index is built, only tagged pages need their original content streams.
  // Font data, compressed object containers and untagged page streams are no longer read.
  private void keepPageStreams() {
    Set<Dict> live = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Dict page : pages) {
      if (!roles.containsKey(page) && !figures.containsKey(page)) continue;
      Object content = ref(page.get("Contents"));
      if (content instanceof List) {
        for (Object item : (List<?>) content) {
          Dict stream = dict(item);
          if (stream != null) live.add(stream);
        }
      } else {
        Dict stream = dict(content);
        if (stream != null) live.add(stream);
      }
    }
    streams.keySet().retainAll(live);
  }

  final Map<String, Object> destinations = new HashMap<>();
  final IdentityHashMap<Dict, Integer> pageNumbers = new IdentityHashMap<>();

  void readDestinations(Object x, int depth) {
    if (depth > 32 || --fuel < 0) return;
    Dict d = dict(x);
    if (d == null) return;
    Object names = ref(d.get("Names"));
    if (names instanceof List) {
      List<?> pairs = (List<?>) names;
      for (int i = 1; i < pairs.size() && --fuel > 0; i += 2)
        destinations.put(str(ref(pairs.get(i - 1))), pairs.get(i));
    }
    Object kids = ref(d.get("Kids"));
    if (kids instanceof List)
      for (Object child : (List<?>) kids) {
        if (fuel < 0) break;
        readDestinations(child, depth + 1);
      }
  }

  static float number(Object v) {
    return v instanceof Integer ? (Integer) v : Float.parseFloat(String.valueOf(v));
  }

  static final class Entry {
    final String title;
    final int row, offset;

    Entry(String title, int row, int offset) {
      this.title = title;
      this.row = row;
      this.offset = offset;
    }
  }

  final List<Entry> bookmarks = new ArrayList<>();
  final List<Integer> headingPages = new ArrayList<>();

  void readOutline(Object item, int depth, IdentityHashMap<Dict, Boolean> seen) {
    if (depth > 32) return;
    for (Dict node = dict(item);
        node != null && seen.size() < 10000;
        node = dict(node.get("Next"))) {
      if (seen.put(node, true) != null) return;
      String title = str(ref(node.get("Title"))).trim();
      Object dest = node.get("Dest");
      Dict a = dict(node.get("A"));
      if (dest == null && a != null && a.name("S").equals("/GoTo")) dest = a.get("D");
      int page = destinationPage(dest);
      if (page >= 0 && page < pages.size() && !title.isEmpty())
        bookmarks.add(new Entry(title, page, -1));
      readOutline(node.get("First"), depth + 1, seen);
    }
  }

  void indexHeadings() {
    for (int i = 0; i < pages.size(); i++) {
      Map<Integer, Role> map = roles.get(pages.get(i));
      if (map != null)
        for (Role r : map.values())
          if (r.kind.matches("/H[1-6]?")) {
            headingPages.add(i);
            break;
          }
    }
  }

  int destinationPage(Object target) {
    Object v = ref(target);
    if (v instanceof String || v instanceof Lit)
      v = ref(destinations.get(v instanceof String ? ((String) v).replaceFirst("^/", "") : str(v)));
    if (v instanceof Dict) v = ref(((Dict) v).get("D"));
    if (!(v instanceof List) || ((List<?>) v).isEmpty()) return -1;
    Object first = ((List<?>) v).get(0);
    if (first instanceof Integer) return (Integer) first;
    Integer index = pageNumbers.get(dict(first));
    return index == null ? -1 : index;
  }

  // Some devices omit direct /Dest and named destinations from getGotoLinks().
  interface Hotspot {
    void add(float x1, float y1, float x2, float y2, String target);
  }

  void annotations(int n, Hotspot sink) {
    Dict page = pages.get(n);
    Object entries = ref(page.get("Annots"));
    if (!(entries instanceof List)) return;
    Object media = null, crop = null, rotation = null;
    Dict current = page;
    for (int i = 0; i < 32 && current != null; i++) {
      if (media == null) media = ref(current.get("MediaBox"));
      if (crop == null) crop = ref(current.get("CropBox"));
      if (rotation == null) rotation = ref(current.get("Rotate"));
      current = dict(current.get("Parent"));
    }
    List<?> bounds = (List<?>) (crop == null ? media : crop);
    if (bounds == null || bounds.size() < 4) return;
    float left = number(bounds.get(0)),
        bottom = number(bounds.get(1)),
        right = number(bounds.get(2)),
        top = number(bounds.get(3));
    if (right <= left || top <= bottom) return;
    int rotationAngle = (num(rotation) + 360) % 360, limit = 512;
    for (Object entry : (List<?>) entries) {
      if (--limit < 0) break;
      try {
        Dict a = dict(entry);
        if (a == null || !a.name("Subtype").equals("/Link") || (num(a.get("F")) & 35) != 0)
          continue;
        Object dest = a.get("Dest");
        Dict action = dict(a.get("A"));
        String url = null;
        if (action != null) {
          if (action.name("S").equals("/GoTo")) dest = action.get("D");
          else if (action.name("S").equals("/URI"))
            url = Refs.external(str(ref(action.get("URI"))));
          else continue;
        }
        if (url == null) {
          int index = destinationPage(dest);
          if (index < 0 || index >= pages.size()) continue;
          url = "#page=" + index;
        }
        List<?> box = (List<?>) ref(a.get("Rect"));
        float[] xy = new float[4];
        for (int i = 0; i < 4; i += 2) {
          float x = (number(box.get(i)) - left) / (right - left),
              y = (top - number(box.get(i + 1))) / (top - bottom);
          for (int j = 0; j < rotationAngle; j += 90) {
            float temp = x;
            x = 1 - y;
            y = temp;
          }
          xy[i] = x;
          xy[i + 1] = y;
        }
        sink.add(
            Math.min(xy[0], xy[2]),
            Math.min(xy[1], xy[3]),
            Math.max(xy[0], xy[2]),
            Math.max(xy[1], xy[3]),
            url);
      } catch (RuntimeException ignored) {
      }
    }
  }

  void pageTree(Object x, int depth) {
    if (depth > 64 || --fuel < 0) throw new IllegalArgumentException();
    Dict d = dict(x);
    if (d == null) return;
    if (d.name("Type").equals("/Page")) {
      pageNumbers.put(d, pages.size());
      pages.add(d);
    } else if (ref(d.get("Kids")) instanceof List)
      for (Object item : (List<?>) ref(d.get("Kids"))) pageTree(item, depth + 1);
  }

  void walk(Object x, Dict pg, Role parent, int depth) {
    if (depth > 72 || --fuel < 0) throw new IllegalArgumentException();
    Object val = ref(x);
    if (val instanceof List) {
      for (Object child : (List<?>) val) walk(child, pg, parent, depth + 1);
      return;
    }
    if (val instanceof Integer) {
      if (pg != null && parent != null)
        roles.computeIfAbsent(pg, k -> new HashMap<>()).put((Integer) val, parent);
      return;
    }
    if (!(val instanceof Dict)) return;
    Dict d = (Dict) val;
    if (d.containsKey("Pg")) pg = dict(d.get("Pg"));
    if (d.containsKey("MCID")) {
      walk(d.get("MCID"), pg, parent, depth + 1);
      return;
    }
    String name = d.name("S");
    if (roleMap != null && name.startsWith("/") && roleMap.containsKey(name.substring(1)))
      name = roleMap.name(name.substring(1));
    Role role = parent;
    if (name.equals("/Table")) {
      role = new Role(name);
      role.table = tableNo++;
      role.row = -1;
      cells.put(role.table, new ArrayList<>());
    }
    if (name.equals("/TR") && parent != null && parent.kind.equals("/Table")) {
      parent.row++;
      parent.col = 0;
    }
    if ((name.equals("/TH") || name.equals("/TD"))
        && parent != null
        && parent.kind.equals("/Table")) {
      role = new Role(name);
      role.table = parent.table;
      role.row = Math.max(0, parent.row);
      role.col = parent.col;
      Dict attr = dict(d.get("A"));
      if (attr != null) role.span = Math.min(64, Math.max(1, num(attr.get("ColSpan"))));
      parent.col += role.span;
      cells.get(role.table).add(role);
    }
    if (name.matches("/H[1-6]?|/Figure")
        || name.equals("/P") && (role == null || role.table < 0 && !role.kind.matches("/H[1-6]?")))
      role = new Role(name);
    if (role != null && role != parent) {
      role.alt = str(ref(d.get("Alt")));
      role.actual = str(ref(d.get("ActualText")));
      if (pg != null && name.equals("/Figure"))
        figures.computeIfAbsent(pg, k -> new LinkedHashSet<>()).add(role);
    }
    if (d.get("K") != null) walk(d.get("K"), pg, role, depth + 1);
  }

  static void append(Mark m, Object arg) {
    if (arg instanceof List) {
      for (Object item : (List<?>) arg) append(m, item);
      return;
    }
    if (!(arg instanceof Lit)) return;
    Lit x = (Lit) arg;
    String v = x.text();
    m.text.append(v);
    m.units += v.length();
  }

  static String compact(String s) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < s.length(); i++)
      if (!Character.isWhitespace(s.charAt(i))) b.append(s.charAt(i));
    return b.toString();
  }

  Page decode(int n, String text) throws Exception {
    Dict pg = pages.get(n);
    Map<Integer, Role> map = roles.get(pg);
    if (map == null && !figures.containsKey(pg)) return null;
    if (map == null) map = Collections.emptyMap();
    ArrayList<Mark> marks = new ArrayList<>();
    Object streams = ref(pg.get("Contents"));
    List<?> list = streams instanceof List ? (List<?>) streams : Collections.singletonList(streams);
    if (list.size() > 200) return null;
    ArrayList<Mark> stack = new ArrayList<>();
    int total = 0;
    for (Object obj : list) {
      Dict d = dict(obj);
      if (d == null) continue;
      String content = stream(d);
      if ((total += content.length()) > 6000000) return null;
      Parser p = new Parser(content);
      Object prior = null;
      while (p.pos < content.length()) {
        p.skip();
        if (p.pos >= content.length()) break;
        Object op = p.val(0);
        if ("BI".equals(op)) return null;
        if ("BDC".equals(op) || "BMC".equals(op)) {
          Role role = null;
          if (prior instanceof Dict && ((Dict) prior).containsKey("MCID"))
            role = map.get(num(((Dict) prior).get("MCID")));
          Mark marker =
              role == null
                  ? (stack.isEmpty() ? null : stack.get(stack.size() - 1))
                  : new Mark(role);
          stack.add(marker);
          if (role != null) marks.add(marker);
        } else if ("EMC".equals(op)) {
          if (!stack.isEmpty()) stack.remove(stack.size() - 1);
        } else if (!stack.isEmpty()
            && ("Tj".equals(op) || "TJ".equals(op) || "'".equals(op) || "\"".equals(op))) {
          Mark marker = stack.get(stack.size() - 1);
          if (marker != null) append(marker, prior);
        }
        prior = op;
      }
    }
    if (marks.size() > 1200) return null;
    String flat = compact(text);
    int[] offset = new int[flat.length() + 1];
    int k = 0;
    for (int i = 0; i < text.length(); i++)
      if (!Character.isWhitespace(text.charAt(i))) offset[k++] = i;
    offset[k] = text.length();
    int cursor = 0, last = 0;
    Page result = new Page();
    Set<Role> seen = new HashSet<>();
    int units = 0;
    for (Mark m : marks) units += m.units;
    boolean two =
        units > 0
            && units % 2 == 0
            && units / 2 == text.replace("\n", "").replace("\r", "").length();
    int exact = 0;
    for (Mark m : marks) {
      Role role = m.r;
      if (role.kind.equals("/Figure")) {
        if (seen.add(role)) result.add(last, last, role);
        continue;
      }
      String raw = m.text.toString();
      String key = compact(role.actual.isEmpty() ? raw : role.actual);
      if (key.isEmpty() || role.kind.equals("/Table")) continue;
      int loc = flat.indexOf(key, cursor), end;
      if (loc >= 0) {
        end = offset[loc + key.length()];
      } else if (two && m.units % 2 == 0) {
        int a = last;
        end = a;
        int left = m.units / 2;
        while (end < text.length() && left > 0) {
          char c = text.charAt(end++);
          if (c != '\r' && c != '\n') left--;
        }
        if (left > 0) continue;
        loc = cursor;
      } else continue;
      int begin = offset[loc];
      if (begin < last || end <= begin) continue;
      if (begin > last && !text.substring(last, begin).trim().isEmpty())
        result.add(last, begin, null);
      result.add(begin, end, role);
      last = end;
      exact++;
      while (cursor < flat.length() && offset[cursor] < end) cursor++;
    }
    if (last < text.length() && !text.substring(last).trim().isEmpty())
      result.add(last, text.length(), null);
    if (figures.containsKey(pg))
      for (Role r : figures.get(pg)) if (seen.add(r)) result.add(last, last, r);
    if (result.parts.size() > 240 || exact == 0 && seen.isEmpty()) return null;
    return result;
  }
}
