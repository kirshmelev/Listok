package io.alex.listok;

import java.net.URI;
import java.util.*;
import java.util.regex.*;

// Ranges are UTF-16 offsets, shared by the parsers, TextView and accessibility services.
final class Refs {
  static final class Link {
    final int start, end;
    final String target;

    Link(int a, int b, String to) {
      start = a;
      end = b;
      target = to;
    }
  }

  static final Pattern AUTO =
      Pattern.compile(
          "(?iu)(?<![\\p{L}\\p{N}_@])(?:(?:https?://|www\\.)[^\\s<>\"\\p{Z}\\p{Cc}]{1,2048}|(?:mailto:)?[\\p{L}0-9._%+~-]{1,80}@[\\p{L}0-9.-]{1,240}\\.[\\p{L}]{2,30})");

  static String external(String url) {
    if (url == null || url.length() > 4096) return null;
    String s = url.trim();
    if (s.startsWith("//")) s = "https:" + s;
    if (s.regionMatches(true, 0, "www.", 0, 4)) s = "https://" + s;
    try {
      for (int i = 0; i < s.length(); i++) if (s.charAt(i) < 32 || s.charAt(i) == '\\') return null;
      URI u = new URI(s.replace(" ", "%20"));
      String scheme = u.getScheme();
      if (scheme == null) return null;
      String kind = scheme.toLowerCase(Locale.ROOT);
      if (kind.equals("https") || kind.equals("http")) {
        if (u.getRawAuthority() == null
            || u.getRawAuthority().contains("@")
            || u.getRawAuthority().contains("%")) return null;
      } else if (!kind.equals("mailto") && !kind.equals("tel")) return null;
      return kind + ":" + u.toString().substring(scheme.length() + 1);
    } catch (Exception e) {
      return null;
    }
  }

  static String resolve(String file, String target) {
    if (target == null || target.trim().isEmpty()) return null;
    String t = target.trim(), url = external(t);
    if (url != null) return url;
    try {
      String path = file.startsWith("/") ? file : "/" + file;
      URI base = new URI(null, null, path, null);
      URI result = base.resolve(t.replace(" ", "%20")).normalize();
      if (result.isAbsolute() || result.getAuthority() != null || result.getPath() == null)
        return null;
      return "@"
          + result.getPath()
          + (result.getFragment() == null ? "" : "#" + result.getFragment());
    } catch (Exception ex) {
      return null;
    }
  }

  static String key(String file, String id) {
    return "@" + (file.startsWith("/") ? file : "/" + file) + (id.isEmpty() ? "" : "#" + id);
  }

  static void put(List<Link> dest, int a, int b, String to) {
    if (to != null && !to.isEmpty() && a >= 0 && b > a && dest.size() < 4096)
      dest.add(new Link(a, b, to));
  }

  static void detect(String s, List<Link> out) {
    Matcher m = AUTO.matcher(s);
    int count = 0;
    while (m.find() && count++ < 1024) {
      int a = m.start(), b = m.end();
      String raw = m.group();
      int unbalanced = 0;
      for (int i = 0; i < raw.length(); i++) {
        if (raw.charAt(i) == '(') unbalanced++;
        if (raw.charAt(i) == ')') unbalanced--;
      }
      while (b > a) {
        char c = s.charAt(b - 1);
        if (c == ')' && unbalanced < 0) {
          unbalanced++;
          b--;
          continue;
        }
        if (".,!?:;…»”’'\\]}".indexOf(c) < 0) break;
        b--;
      }
      boolean overlap = false;
      for (Link link : out)
        if (link.start < b && link.end > a) {
          overlap = true;
          break;
        }
      if (overlap) continue;
      String to = s.substring(a, b);
      if (to.contains("@") && !to.contains(":")) to = "mailto:" + to;
      put(out, a, b, external(to));
    }
    out.sort(Comparator.comparingInt(l -> l.start));
  }

  static final Pattern FIELD =
      Pattern.compile(
          "(?i)\\bHYPERLINK\\s+(?:(\\\\l)\\s+)?(?:\"([^\"]{1,4096})\"|([^\\s{}]{1,4096}))");

  static String field(String s) {
    Matcher m = FIELD.matcher(s.trim());
    if (!m.find()) return null;
    return (m.group(1) != null ? "#" : "") + (m.group(2) != null ? m.group(2) : m.group(3));
  }

  // Temporary markers carry field results through the paragraph splitter.
  final List<String> destinations = new ArrayList<>();
  final String prefix = "\ue001" + UUID.randomUUID().toString().substring(0, 8) + ":";
  final String heading = prefix + "H\ue002";
  final Pattern token = Pattern.compile(prefix + "(\\d{1,7}|-)\\ue002");
  final List<String> bookmarks = new ArrayList<>();
  final Pattern bookmark = Pattern.compile(prefix + "B(\\d{1,7})\\ue002");

  String destination(String name) {
    if (bookmarks.size() > 50000 || name == null || name.isEmpty()) return "";
    bookmarks.add(name);
    return prefix + "B" + (bookmarks.size() - 1) + "\ue002";
  }

  String indexBookmarks(String text, Book book) {
    if (!text.contains(prefix)) return text;
    Matcher m = bookmark.matcher(text);
    while (m.find()) {
      int pos = Integer.parseInt(m.group(1));
      if (pos < bookmarks.size()) book.anchor(bookmarks.get(pos));
    }
    return m.replaceAll("");
  }

  String begin(String target) {
    if (destinations.size() > 100000) return "";
    destinations.add(target);
    return prefix + (destinations.size() - 1) + "\ue002";
  }

  String end() {
    return prefix + "-\ue002";
  }

  String mark(String label, String to) {
    return to == null ? label : begin(to) + label + end();
  }

  String decode(String s, List<Link> ranges) {
    if (!s.contains(prefix)) return s;
    StringBuilder plain = new StringBuilder();
    Matcher m = token.matcher(s);
    int last = 0, start = 0;
    String dest = null;
    while (m.find()) {
      plain.append(s, last, m.start());
      last = m.end();
      if (m.group(1).equals("-")) {
        put(ranges, start, plain.length(), dest);
        dest = null;
      } else {
        int id = Integer.parseInt(m.group(1));
        dest = id < destinations.size() ? destinations.get(id) : null;
        start = plain.length();
      }
    }
    plain.append(s, last, s.length());
    put(ranges, start, plain.length(), dest);
    return plain.toString();
  }

  static final Pattern MD =
      Pattern.compile(
          "(?<!!)\\[([^\\]\\n"
              + "]{1,1600})\\](?:\\(\\s*(?:<([^>]+)>|((?:[^()\\s]|\\([^()\\s]*\\))++))(?:\\s+\"[^\"]*\")?\\s*\\)|\\[([^\\]]*)\\])|<((?i:https?://|mailto:)[^<>\\s]+)>");
  static final Pattern DEF =
      Pattern.compile("(?m)^ {0,3}\\[([^\\]\\n]+)\\]:[ \\t]*<?([^\\s>]+)>?[^\\n]*$");
  final Map<String, String> defs = new HashMap<>();

  String markdown(String s) {
    Matcher d = DEF.matcher(s);
    while (d.find()) defs.put(d.group(1).toLowerCase(Locale.ROOT), d.group(2));
    s = d.replaceAll("");
    Matcher m = MD.matcher(s);
    StringBuffer out = new StringBuffer();
    while (m.find()) {
      String label = m.group(1), to = m.group(2) != null ? m.group(2) : m.group(3);
      if (m.group(5) != null) label = to = m.group(5);
      if (m.group(4) != null)
        to = defs.get((m.group(4).isEmpty() ? label : m.group(4)).toLowerCase(Locale.ROOT));
      if (to != null)
        m.appendReplacement(out, Matcher.quoteReplacement(mark(label, resolve("markdown", to))));
    }
    return m.appendTail(out).toString();
  }

  static final Pattern HTML =
      Pattern.compile(
          "(?is)<a\\b[^>]{0,4096}?\\bhref\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)'|([^\\s>]+))[^>]*>(.*?)</a\\s*>");

  String anchors(String s, String file) {
    Matcher ids =
        Pattern.compile(
                "(?is)<[a-z][^>]{0,2048}?\\s(?:id|name)\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)'|([^\\s>]+))[^>]*>")
            .matcher(s);
    StringBuffer result = new StringBuffer();
    while (ids.find()) {
      String name =
          ids.group(1) != null ? ids.group(1) : ids.group(2) != null ? ids.group(2) : ids.group(3);
      ids.appendReplacement(
          result, Matcher.quoteReplacement(ids.group() + destination(key(file, name))));
    }
    s = ids.appendTail(result).toString();
    result.setLength(0);
    Matcher m = HTML.matcher(s);
    while (m.find()) {
      String url = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
      m.appendReplacement(
          result,
          Matcher.quoteReplacement(mark(m.group(4), resolve(file, url.replace("&amp;", "&")))));
    }
    return m.appendTail(result).toString();
  }
}
