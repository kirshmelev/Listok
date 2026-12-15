package io.alex.listok;

import java.io.*;
import java.net.URI;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

class Book {
  static final int LIMIT = 24 * 1024 * 1024;

  static IOException bad() {
    return new IOException("bad_format");
  }

  static IOException big() {
    return new IOException("too_large");
  }

  static byte[] read(InputStream is, int max) throws IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    byte[] b = new byte[32768];
    int n;
    while ((n = is.read(b)) != -1) {
      if (Thread.currentThread().isInterrupted() || o.size() + n > max) throw big();
      o.write(b, 0, n);
    }
    return o.toByteArray();
  }

  static String decode(byte[] b) {
    if (b.length > 1 && ((b[0] == -1 && b[1] == -2) || (b[0] == -2 && b[1] == -1)))
      return new String(b, StandardCharsets.UTF_16);
    String s = new String(b, StandardCharsets.UTF_8);
    if (s.indexOf('\ufffd') >= 0) s = new String(b, Charset.forName("windows-1251"));
    return s.replace("\ufeff", "");
  }

  static class Row {
    String text;
    List<Refs.Link> links = Collections.emptyList();
    final boolean head;
    int page;
    boolean pageStart;
    Rich.Block block;

    Row(String t, boolean h, int p) {
      text = t;
      head = h;
      page = p;
    }
  }

  final Refs refs = new Refs();
  final Map<String, Integer> anchors = new HashMap<>();
  final Map<String, Integer> originalAnchors = new HashMap<>();

  void anchor(String key) {
    if (originalAnchors.size() < 100000) originalAnchors.putIfAbsent(key, rows.size());
  }

  void readLinks(Row row) {
    Rich.Block block = row.block;
    ArrayList<Refs.Link> links = new ArrayList<>();
    if (block != null) links.addAll(block.links);
    if (row.text.contains(refs.prefix)) {
      if (block != null && block.cells != null) {
        StringBuilder line = new StringBuilder();
        for (Rich.Cell c : block.cells) {
          String raw = row.text.substring(c.at, c.at + c.len);
          if (line.length() > 0) line.append('\t');
          c.at = line.length();
          List<Refs.Link> parts = new ArrayList<>();
          String visible = refs.decode(raw, parts);
          c.len = visible.length();
          for (Refs.Link l : parts) Refs.put(links, c.at + l.start, c.at + l.end, l.target);
          line.append(visible);
        }
        row.text = line.toString();
      } else row.text = refs.decode(row.text, links);
    }
    if (row.text.indexOf('.') >= 0 || row.text.indexOf(':') >= 0) Refs.detect(row.text, links);
    if (!links.isEmpty()) row.links = links;
  }

  ArrayList<Row> rows = new ArrayList<>();
  ArrayList<Integer> starts = new ArrayList<>();
  int size, total, reported, imageBytes;
  boolean mapped;
  Map<String, byte[]> images = new HashMap<>();

  // Count content in every format. An explicit break only ends the current page.
  void paginate() {
    starts.clear();
    mapped = false;
    int used = 0;
    for (int i = 0; i < rows.size(); i++) {
      Row r = rows.get(i);
      Rich.Block b = r.block;
      int weight = Math.max(28, r.text.length() + 12);
      if (b != null && b.image != null) weight += 600;
      if (b != null && b.tableRows != null) weight = Math.max(weight, 80 * b.tableRows.size());
      if (i == 0 || r.pageStart || used + weight > 3100 || (r.head && used > 1600)) {
        starts.add(i);
        used = 0;
      }
      r.page = starts.size() - 1;
      used += weight;
    }
  }

  // Preserve page numbers and anchor targets while giving Android real paragraph
  // boundaries inside bounded text nodes. Headings, tables and pictures stay separate.
  int groupParagraphs(int savedRow) {
    ArrayList<Row> blocks = new ArrayList<>();
    Set<Integer> targets = new HashSet<>(anchors.values());
    int[] map = new int[rows.size()];
    for (int i = 0; i < rows.size(); ) {
      Row first = rows.get(i);
      int end = i + 1, length = first.text.length();
      while (end < rows.size() && end - i < 12 && !targets.contains(end)) {
        Row next = rows.get(end);
        if (next.page != first.page
            || next.pageStart
            || !paragraph(first)
            || !paragraph(next)
            || length + 2 + next.text.length() > 1250) break;
        length += 2 + next.text.length();
        end++;
      }
      Arrays.fill(map, i, end, blocks.size());
      if (end == i + 1) blocks.add(first);
      else {
        StringBuilder text = new StringBuilder(length);
        Row merged = new Row("", false, first.page);
        merged.pageStart = first.pageStart;
        merged.block = new Rich.Block();
        merged.links = new ArrayList<>();
        for (int k = i; k < end; k++) {
          Row item = rows.get(k);
          if (k > i) text.append("\n\n");
          int start = text.length();
          text.append(item.text);
          for (Refs.Link link : item.links)
            merged.links.add(new Refs.Link(start + link.start, start + link.end, link.target));
          if (item.block != null)
            for (Rich.Run run : item.block.runs)
              merged.block.runs.add(new Rich.Run(start + run.a, start + run.b, run.s));
        }
        merged.text = text.toString();
        blocks.add(merged);
      }
      i = end;
    }
    starts.replaceAll(row -> map[row]);
    anchors.replaceAll((key, row) -> map[row]);
    rows = blocks;
    return savedRow >= 0 && savedRow < map.length ? map[savedRow] : 0;
  }

  static boolean paragraph(Row row) {
    Rich.Block b = row.block;
    return !row.head
        && (b == null || b.grid == null && b.image == null && b.align == 0 && b.indent == 0);
  }

  // Keep regular tables under one accessibility parent. Bound very large grids.
  void prepare() {
    for (Row row : rows) readLinks(row);
    int[] newIndex = new int[rows.size() + 1];
    ArrayList<Row> result = new ArrayList<>(rows.size());
    for (int i = 0; i < rows.size(); ) {
      newIndex[i] = result.size();
      Row first = rows.get(i++);
      Rich.Block b = first.block;
      if (b == null || b.grid == null) {
        if (first.text.length() <= 3000 || b != null && b.image != null) {
          result.add(first);
          continue;
        }
        int offset = 0, runIndex = 0;
        while (offset < first.text.length()) {
          int end = Math.min(first.text.length(), offset + 2800);
          if (end < first.text.length()) {
            int space = first.text.lastIndexOf(' ', end);
            if (space > offset + 1800) end = space + 1;
            else if (Character.isHighSurrogate(first.text.charAt(end - 1))) end--;
          }
          Row chunk = new Row(first.text.substring(offset, end), first.head && offset == 0, 0);
          chunk.pageStart = offset == 0 && first.pageStart;
          if (b != null) {
            Rich.Block block = new Rich.Block();
            block.align = b.align;
            block.indent = b.indent;
            while (runIndex < b.runs.size() && b.runs.get(runIndex).b <= offset) runIndex++;
            for (int k = runIndex; k < b.runs.size(); k++) {
              Rich.Run run = b.runs.get(k);
              if (run.a >= end) break;
              block.runs.add(
                  new Rich.Run(Math.max(0, run.a - offset), Math.min(end, run.b) - offset, run.s));
            }
            chunk.block = block;
          }
          if (!first.links.isEmpty()) {
            chunk.links = new ArrayList<>();
            for (Refs.Link link : first.links)
              Refs.put(
                  chunk.links,
                  Math.max(0, link.start - offset),
                  Math.min(end, link.end) - offset,
                  link.target);
          }
          result.add(chunk);
          offset = end;
        }
        continue;
      }
      StringBuilder buf = new StringBuilder(first.text);
      List<Rich.Block> group = new ArrayList<>();
      group.add(b);
      List<Refs.Link> combined = new ArrayList<>(first.links);
      int cells = b.cells.size();
      while (i < rows.size()) {
        Row r = rows.get(i);
        Rich.Block part = r.block;
        if (r.pageStart
            || part == null
            || part.grid != b.grid
            || cells + part.cells.size() > 300
            || buf.length() + r.text.length() > 6000) break;
        newIndex[i] = result.size();
        i++;
        buf.append('\n');
        int base = buf.length();
        for (Refs.Link link : r.links)
          Refs.put(combined, base + link.start, base + link.end, link.target);
        for (Rich.Cell c : part.cells) c.at += base;
        for (Rich.Run run : part.runs) {
          run.a += base;
          run.b += base;
        }
        buf.append(r.text);
        group.add(part);
        cells += part.cells.size();
      }
      b.tableRows = group;
      Row merged = new Row(buf.toString(), false, 0);
      merged.block = b;
      merged.links = combined;
      merged.pageStart = first.pageStart;
      result.add(merged);
    }
    for (Map.Entry<String, Integer> a : originalAnchors.entrySet())
      if (a.getValue() < rows.size()) anchors.put(a.getKey(), newIndex[a.getValue()]);
    rows = result;
    paginate();
  }

  void rich(byte[] bytes, String entry, Zip z, String kind) throws Exception {
    int prev = rows.size(), p = starts.size(), s = size, t = total;
    try {
      new Rich(this, z, entry).load(bytes);
      if (rows.size() > prev) return;
    } catch (Exception ignored) {
    }
    rows.subList(prev, rows.size()).clear();
    starts.subList(p, starts.size()).clear();
    size = s;
    total = t;
    if (kind.equals("html")) plain(html(refs.anchors(decode(bytes), entry)), false);
    else xml(bytes, kind);
  }

  void oldWord(String input) throws IOException {
    Rich.Grid g = null;
    StringBuilder cells = new StringBuilder();
    boolean page = false;
    for (String l : input.replace("\f", "\n\f\n").split("[\r\n]")) {
      l = refs.indexBookmarks(l, this);
      if (l.equals("\f")) {
        page = true;
        continue;
      }
      int old = rows.size();
      if (l.indexOf(7) >= 0) {
        for (String line : l.split("\u0007\u0007")) {
          if (line.isEmpty()) continue;
          if (g == null) g = new Rich.Grid();
          String[] parts = line.split("\u0007", -1);
          if (parts.length > 128) {
            add(line.replace((char) 7, ' '), false);
            continue;
          }
          Rich.Block block = new Rich.Block();
          block.grid = g;
          block.tr = g.rows++;
          block.cells = new ArrayList<>();
          g.cols = Math.max(g.cols, parts.length);
          cells.setLength(0);
          for (String part : parts) {
            if (cells.length() > 0) cells.append('\t');
            Rich.Cell c = new Rich.Cell();
            c.at = cells.length();
            c.len = part.length();
            c.col = block.cells.size();
            block.cells.add(c);
            cells.append(part);
          }
          if (starts.isEmpty() || size > 3100) {
            starts.add(rows.size());
            size = 0;
          }
          if (rows.size() > 100000 || (total += cells.length()) > 8000000) throw big();
          Row r = new Row(cells.toString(), false, starts.size() - 1);
          r.block = block;
          rows.add(r);
          size += cells.length() + 24;
        }
      } else {
        if (!l.trim().isEmpty()) g = null;
        add(l, false);
      }
      if (page && rows.size() > old) {
        rows.get(old).pageStart = true;
        page = false;
      }
    }
  }

  void add(String t, boolean h) throws IOException {
    if (t.contains(refs.heading)) {
      h = true;
      t = t.replace(refs.heading, "");
    }
    t = t.trim();
    if (t.isEmpty()) return;
    if ((total += t.length()) > 8000000) throw big();
    boolean marked = t.contains(refs.prefix);
    for (int i = 0; i < t.length(); ) {
      if (rows.size() > 120000) throw big();
      int j = marked ? t.length() : Math.min(i + 1300, t.length());
      if (j < t.length()) {
        int k = t.lastIndexOf(' ', j);
        if (k > i + 800) j = k + 1;
        else if (Character.isHighSurrogate(t.charAt(j - 1))) j--;
      }
      if (starts.isEmpty() || size + j - i > 3100 || (h && size > 1600)) {
        starts.add(rows.size());
        size = 0;
      }
      rows.add(new Row(t.substring(i, j).trim(), h, starts.size() - 1));
      size += j - i + 12;
      i = j;
    }
  }

  void plain(String s, boolean md) throws IOException {
    if (md)
      s =
          refs.markdown(
              s.replaceAll("(?m)^([^\\r\\n\\s][^\\r\\n]*)\\R(?:=+|-+)[ \\t]*\\r?$", "# $1"));
    BufferedReader r = new BufferedReader(new StringReader(s));
    String l;
    Rich.Grid g = null;
    while ((l = r.readLine()) != null) {
      l = refs.indexBookmarks(l, this);
      if (md && l.trim().startsWith("|") && l.trim().endsWith("|") && l.trim().length() > 2) {
        String line = l.trim();
        if (line.matches("[|\\s:-]+")) continue;
        String[] cols = line.substring(1, line.length() - 1).split("\\|", -1);
        if (cols.length <= 64) {
          if (g == null) g = new Rich.Grid();
          Rich.Block block = new Rich.Block();
          block.grid = g;
          block.tr = g.rows++;
          block.header = block.tr == 0;
          block.cells = new ArrayList<>();
          g.cols = Math.max(g.cols, cols.length);
          StringBuilder text = new StringBuilder();
          for (String col : cols) {
            if (!block.cells.isEmpty()) text.append('\t');
            Rich.Cell c = new Rich.Cell();
            c.at = text.length();
            c.len = col.trim().length();
            c.col = block.cells.size();
            block.cells.add(c);
            text.append(col.trim());
          }
          if (starts.isEmpty() || size > 3100) {
            starts.add(rows.size());
            size = 0;
          }
          if (rows.size() > 100000 || (total += text.length()) > 8000000) throw big();
          Row row = new Row(text.toString(), false, starts.size() - 1);
          row.block = block;
          rows.add(row);
          size += text.length() + 24;
          continue;
        }
      }
      g = null;
      boolean h = md && l.matches(" {0,3}#{1,6}\\s+.*");
      if (h) {
        l = l.trim();
        String slug =
            l.replaceFirst("^#+\\s*", "")
                .trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N} _-]", "")
                .replace(' ', '-');
        anchor(Refs.key("markdown", slug));
      }
      add(h ? l.replaceFirst("^#{1,6}\\s*", "") : l, h);
    }
  }

  static class Zip extends ZipFile {
    int left = 48 * 1024 * 1024;

    Zip(File f) throws IOException {
      super(f);
      if (size() > 12000) throw big();
    }

    byte[] bytes(String name) throws IOException {
      ZipEntry e = getEntry(name);
      if (e == null) throw bad();
      try (InputStream in = getInputStream(e)) {
        byte[] b = read(in, Math.min(left, LIMIT));
        left -= b.length;
        return b;
      }
    }
  }

  static String attr(Attributes a, String k) {
    String s = a.getValue(k);
    return s == null ? "" : s;
  }

  class Markup extends DefaultHandler {
    String path;
    Map<String, String> refs = new HashMap<>();
    List<String> order = new ArrayList<>();
    final String mode;
    StringBuilder buf = new StringBuilder();
    int skip, depth, title;
    boolean head;

    Markup(String m) {
      mode = m;
    }

    boolean block(String n) {
      return "|p|div|h1|h2|h3|h4|h5|h6|h|li|tr|br|line-break|v|subtitle|title|section|blockquote|"
          .contains("|" + n + "|");
    }

    void flush() throws SAXException {
      try {
        if (buf.length() > 0)
          add(buf.toString().replaceAll("[ \\t\\r\\n]+", " "), head || title > 0);
      } catch (IOException e) {
        throw new SAXException(e);
      }
      buf.setLength(0);
    }

    public void startElement(String u, String n, String q, Attributes a) throws SAXException {
      if (++depth > 150) throw new SAXException("depth");
      if (n.isEmpty()) n = q;
      if (mode.equals("opf")) {
        if (n.equals("rootfile")) path = attr(a, "full-path");
        if (n.equals("item")) refs.put(attr(a, "id"), attr(a, "href"));
        if (n.equals("itemref")) order.add(attr(a, "idref"));
        return;
      }
      if (skip > 0
          || "|binary|description|script|style|head|del|instrText|settings|automatic-styles|"
              .contains("|" + n + "|")) {
        skip++;
        return;
      }
      if (block(n)) {
        flush();
        head = n.matches("h[1-6]?|subtitle");
      }
      if (n.equals("title")) title++;
      if (n.equals("pStyle")) {
        String v = a.getValue("w:val");
        head = v != null && v.toLowerCase(Locale.ROOT).matches("(heading|title|заголовок).*");
      }
      if (n.equals("tab") || n.equals("s") || n.equals("td")) buf.append(' ');
    }

    public void endElement(String u, String n, String q) throws SAXException {
      depth--;
      if (skip > 0) {
        skip--;
        return;
      }
      if (n.isEmpty()) n = q;
      if (block(n)) {
        flush();
        head = false;
      }
      if (n.equals("title")) title--;
    }

    public void characters(char[] b, int off, int len) {
      if (skip == 0 && !mode.equals("opf")) buf.append(b, off, len);
    }

    public InputSource resolveEntity(String pub, String sys) {
      return new InputSource(new StringReader(""));
    }
  }

  Markup xml(byte[] b, String mode) throws Exception {
    String s = decode(b);
    if (s.contains("<!ENTITY")) throw bad();
    s =
        s.replaceFirst("(?is)<!DOCTYPE[^>]*>", "")
            .replace("&nbsp;", "&#160;")
            .replace("&mdash;", "—")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»");
    SAXParserFactory f = SAXParserFactory.newInstance();
    f.setNamespaceAware(true);
    Markup m = new Markup(mode);
    f.newSAXParser().parse(new InputSource(new StringReader(s)), m);
    m.flush();
    return m;
  }

  void epub(Zip z) throws Exception {
    String path = xml(z.bytes("META-INF/container.xml"), "opf").path;
    if (path == null) throw bad();
    Markup op = xml(z.bytes(path), "opf");
    URI base = new URI(null, null, "/" + path, null);
    for (String id : op.order) {
      String href = op.refs.get(id);
      if (href == null) continue;
      String name = base.resolve(href.replace(" ", "%20")).getPath();
      if (name == null || !name.startsWith("/")) throw bad();
      byte[] b = z.bytes(name.substring(1));
      int prev = rows.size();
      try {
        rich(b, name, z, "epub");
      } catch (SAXException e) {
        if (rows.size() != prev) throw e;
        plain(html(refs.anchors(decode(b), name)), false);
      }
    }
  }

  String html(String s) {
    return s.replaceAll("(?is)<(script|style|head)\\b[^>]*>.*?</\\1>", "")
        .replaceAll("(?i)<h[1-6]\\b[^>]*>", "\n" + refs.heading)
        .replaceAll("(?i)</?(p|br|div|li|h[1-6]|tr)\\b[^>]*>", "\n")
        .replaceAll("<[^>]+>", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&");
  }

  void load(File file, String ext) throws Exception {
    int magic;
    try (DataInputStream d = new DataInputStream(new FileInputStream(file))) {
      magic = file.length() > 3 ? d.readInt() : 0;
    }
    if (magic == 0x504b0304) {
      try (Zip z = new Zip(file)) {
        if (z.getEntry("word/document.xml") != null)
          rich(z.bytes("word/document.xml"), "word/document.xml", z, "docx");
        else if (z.getEntry("META-INF/container.xml") != null) epub(z);
        else if (z.getEntry("content.xml") != null)
          rich(z.bytes("content.xml"), "content.xml", z, "odt");
        else {
          Enumeration<? extends ZipEntry> e = z.entries();
          while (e.hasMoreElements()) {
            String n = e.nextElement().getName();
            if (n.toLowerCase(Locale.ROOT).endsWith(".fb2")) {
              rich(z.bytes(n), n, z, "fb2");
              break;
            }
          }
        }
      }
    } else {
      byte[] b;
      try (InputStream in = new FileInputStream(file)) {
        b = read(in, LIMIT);
      }
      if (magic == 0xd0cf11e0) oldWord(new Legacy(b).doc(refs));
      else if (magic == 0x7b5c7274) plain(Legacy.rtf(b, refs), false);
      else if (ext.equals("fb2") || ext.equals("xml")) rich(b, "book.fb2", null, "fb2");
      else {
        String s = decode(b);
        if (s.indexOf('\0') >= 0) throw bad();
        if (ext.matches("x?html?|doc") || s.startsWith("<!DOCTYPE html")) {
          rich(b, "index.html", null, "html");
          prepare();
          if (rows.isEmpty()) throw bad();
          return;
        }
        plain(s, ext.matches("md|markdown"));
      }
    }
    prepare();
    if (rows.isEmpty()) throw new IOException("no_content");
  }
}
