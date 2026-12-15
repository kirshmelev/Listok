package io.alex.listok;

import java.io.*;
import java.net.URI;
import java.util.*;
import javax.xml.parsers.*;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

// Offline reader. Only embedded resources from the same package are resolved.
final class Rich extends DefaultHandler {
  static class Grid {
    int cols, rows, scroll;
    ArrayList<Integer> widths = new ArrayList<>();
  }

  static class Cell {
    int at, len, col, span = 1, width, bg = -1;
    String image, alt;
  }

  static class Style {
    int bits, sz, color = -1, align, indent;
    boolean heading, br;

    Style copy() {
      Style x = new Style();
      x.mix(this);
      return x;
    }

    void mix(Style s) {
      if (s == null) return;
      bits |= s.bits;
      if (s.sz > 0) sz = s.sz;
      if (s.color >= 0) color = s.color;
      if (s.align != 0) align = s.align;
      if (s.indent != 0) indent = s.indent;
      heading |= s.heading;
      br |= s.br;
    }
  }

  static class Run {
    int a, b;
    Style s;

    Run(int x, int y, Style v) {
      a = x;
      b = y;
      s = v;
    }
  }

  static class Block {
    List<Block> tableRows;
    Grid grid;
    ArrayList<Cell> cells;
    int tr, align, indent;
    String image, alt;
    boolean header;
    List<Refs.Link> links = Collections.emptyList();
    ArrayList<Run> runs = new ArrayList<>();
  }

  final Book out;
  final Book.Zip zip;
  final String file;
  final boolean word;
  final Map<String, String> links = new HashMap<>(), parent = new HashMap<>();
  final Map<String, String> hyperlinkRels = new HashMap<>();
  String activeLink;
  int linkStart;
  StringBuilder instruction;
  boolean captureInstruction;

  void beginLink(String href) {
    endLink();
    activeLink = Refs.resolve(file, href);
    linkStart = text.length();
  }

  void captureLink() {
    if (activeLink != null && text.length() > linkStart) {
      if (b.links.isEmpty()) b.links = new ArrayList<>();
      Refs.put(b.links, linkStart, text.length(), activeLink);
    }
    linkStart = text.length();
  }

  void endLink() {
    captureLink();
    activeLink = null;
  }

  final Map<String, Style> styles = new HashMap<>();
  String phase = "", id = "", alt = "", binary, linkBase;
  StringBuilder base64;
  StringBuilder text = new StringBuilder();
  Block b = new Block();
  Grid grid;
  Cell cell;
  int depth, skip, tableDepth, titles, runStart, inline, level, explicitPages = 1;
  boolean readText, inRow, header, nextPage, hasContent, sectionEnd;
  Style style = new Style(), para = new Style(), run;
  ArrayDeque<Integer> stack = new ArrayDeque<>();

  Rich(Book o, Book.Zip z, String entry) {
    out = o;
    zip = z;
    file = entry;
    word = entry.equals("word/document.xml");
  }

  static String a(Attributes at, String name) {
    for (int i = 0; i < at.getLength(); i++)
      if (name.equals(at.getLocalName(i)) || name.equals(at.getQName(i))) return at.getValue(i);
    return "";
  }

  static int num(String s) {
    try {
      return Math.max(0, Math.min(50000, Integer.parseInt(s)));
    } catch (Exception e) {
      return 0;
    }
  }

  static int rgb(String s) {
    try {
      return s.matches("[A-Fa-f0-9]{6}") ? Integer.parseInt(s, 16) : -1;
    } catch (Exception e) {
      return -1;
    }
  }

  void parse(byte[] raw, String stage) throws Exception {
    phase = stage;
    depth = skip = 0;
    String s = Book.decode(raw);
    if (s.contains("<!ENTITY")) throw Book.bad();
    s =
        s.replaceFirst("(?is)<!DOCTYPE[^>]*>", "")
            .replace("&nbsp;", "&#160;")
            .replace("&mdash;", "—")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&amp;nbsp;", " ");
    SAXParserFactory f = SAXParserFactory.newInstance();
    f.setNamespaceAware(true);
    f.newSAXParser().parse(new InputSource(new StringReader(s)), this);
  }

  public InputSource resolveEntity(String pub, String sys) {
    return new InputSource(new StringReader(""));
  }

  void load(byte[] raw) throws Exception {
    if (word) {
      if (zip.getEntry("word/_rels/document.xml.rels") != null)
        parse(zip.bytes("word/_rels/document.xml.rels"), "rels");
      if (zip.getEntry("word/styles.xml") != null) parse(zip.bytes("word/styles.xml"), "styles");
      if (zip.getEntry("docProps/app.xml") != null) {
        String p = Book.decode(zip.bytes("docProps/app.xml"));
        java.util.regex.Matcher m =
            java.util.regex.Pattern.compile("<(?:\\w+:)?Pages>\\s*(\\d+)").matcher(p);
        if (m.find()) out.reported = num(m.group(1));
      }
    }
    out.anchor(Refs.key(file, ""));
    parse(raw, "body");
    flush();
  }

  Style lookup(String key, int depth) {
    if (key == null || depth > 12) return new Style();
    Style x = lookup(parent.get(key), depth + 1);
    x.mix(styles.get(key));
    return x;
  }

  void prop(Style x, String n, String v, Attributes at) {
    boolean on = !v.matches("0|false|off|none");
    int flag =
        n.equals("b") ? 1 : n.equals("i") ? 2 : n.equals("u") ? 4 : n.equals("strike") ? 8 : 0;
    if (flag != 0) {
      if (on) x.bits |= flag;
      else x.bits &= ~flag;
    }
    if (n.equals("sz")) x.sz = num(v);
    if (n.equals("color")) x.color = rgb(v);
    if (n.equals("jc"))
      x.align = v.equals("center") ? 1 : v.matches("right|end") ? 2 : v.equals("both") ? 3 : 0;
    if (n.equals("ind")) x.indent = num(a(at, "left"));
    if (n.equals("outlineLvl") && num(v) < 9) x.heading = true;
    if (n.equals("pageBreakBefore")) x.br = on;
  }

  void emit(String value) throws SAXException {
    if (out.rows.size() > 100000 || (out.total += value.length()) > 8000000)
      throw new SAXException("size");
    captureLink();
    linkStart = 0;
    boolean head = b.image == null && (para.heading || titles > 0 || header) && !inRow;
    b.align = para.align;
    b.indent = para.indent;
    if (out.starts.isEmpty()
        || out.size + value.length() > 3100
        || head && out.size > 1600
        || nextPage) {
      out.starts.add(out.rows.size());
      out.size = 0;
    }
    Book.Row r = new Book.Row(value, head, out.starts.size() - 1);
    r.block = b;
    r.pageStart = nextPage;
    out.rows.add(r);
    out.size += Math.max(28, value.length()) + (b.image != null ? 600 : 0);
    hasContent = true;
    nextPage = false;
    b = new Block();
  }

  void flush() throws SAXException {
    if (inRow) return;
    finishRun();
    if (text.length() > 0 && !text.toString().trim().isEmpty()) emit(text.toString());
    text.setLength(0);
    runStart = 0;
  }

  void finishRun() {
    if (run != null && runStart < text.length()) b.runs.add(new Run(runStart, text.length(), run));
    runStart = text.length();
    run = null;
  }

  void page(boolean render) throws SAXException {
    if (!inRow) flush();
    if (hasContent) nextPage = true;
  }

  void picture(String src, String desc) throws SAXException {
    if (src.isEmpty()) return;
    String key = null;
    if (src.startsWith("#")) key = src;
    else if (zip != null) {
      try {
        URI ref = new URI(null, null, "/" + file, null).resolve(src.replace(" ", "%20"));
        if (ref.isAbsolute() || ref.getPath() == null || !ref.getPath().startsWith("/")) return;
        key = ref.getPath().substring(1);
        if (!out.images.containsKey(key)
            && zip.getEntry(key) != null
            && zip.getEntry(key).getSize() <= 8 * 1024 * 1024
            && out.imageBytes < 20 * 1024 * 1024) {
          byte[] data = zip.bytes(key);
          out.images.put(key, data);
          out.imageBytes += data.length;
        }
      } catch (Exception e) {
        return;
      }
    }
    if (key == null) return;
    if (cell != null) {
      cell.image = key;
      cell.alt = desc;
      return;
    }
    if (inRow) return;
    flush();
    b.image = key;
    b.alt = desc;
    emit(desc.isEmpty() ? "\ufffc" : desc);
  }

  boolean block(String n) {
    return n.matches("p|div|h[1-6]?|li|v|subtitle|title|section|blockquote|pre");
  }

  public void startElement(String u, String n, String q, Attributes at) throws SAXException {
    if (++depth > 128) throw new SAXException("depth");
    if (skip > 0) {
      skip++;
      return;
    }
    if (phase.equals("rels")) {
      if (n.equals("Relationship") && a(at, "Type").endsWith("/hyperlink"))
        hyperlinkRels.put(a(at, "Id"), a(at, "Target"));
      if (n.equals("Relationship") && !"External".equals(a(at, "TargetMode")))
        links.put(a(at, "Id"), a(at, "Target"));
      return;
    }
    String v = a(at, "val");
    if (phase.equals("styles")) {
      if (n.equals("style")) {
        id = a(at, "styleId");
        style = new Style();
        styles.put(id, style);
      }
      if (n.equals("basedOn")) parent.put(id, v);
      if (n.equals("name") && v.toLowerCase(Locale.ROOT).matches("(heading|title|заголовок).*"))
        style.heading = true;
      prop(style, n, v, at);
      return;
    }
    if (word && n.equals("instrText")) {
      if (instruction == null) instruction = new StringBuilder();
      captureInstruction = true;
      return;
    }
    if (n.matches("description|script|style|head|del|settings|automatic-styles|Fallback|delText")) {
      skip = 1;
      return;
    }
    if (n.equals("binary")) {
      binary = "#" + a(at, "id");
      base64 = new StringBuilder();
      return;
    }
    if (n.matches("tbl|table")) {
      if (++tableDepth == 1) {
        flush();
        grid = new Grid();
      }
      return;
    }
    if (tableDepth == 1 && n.equals("gridCol")) grid.widths.add(num(a(at, "w")));
    if (tableDepth == 1 && n.matches("tr|table-row")) {
      flush();
      inRow = true;
      b.grid = grid;
      b.cells = new ArrayList<>();
      b.tr = grid.rows++;
      level = 0;
      return;
    }
    if (inRow && tableDepth == 1 && n.matches("tc|td|th|table-cell|covered-table-cell")) {
      if (b.cells.size() >= 256) throw new SAXException("columns");
      if (!b.cells.isEmpty()) text.append('\t');
      cell = new Cell();
      cell.at = text.length();
      cell.col = level;
      cell.span =
          Math.max(
              1,
              Math.min(
                  32, num(a(at, n.equals("table-cell") ? "number-columns-spanned" : "colspan"))));
      b.cells.add(cell);
      if (n.equals("th")) b.header = true;
      return;
    }
    if (inRow && n.equals("tblHeader")) b.header = true;
    if (cell != null) {
      if (n.equals("gridSpan")) cell.span = Math.max(1, Math.min(32, num(v)));
      if (n.equals("shd")) cell.bg = rgb(a(at, "fill"));
      if (n.equals("tcW")) cell.width = num(a(at, "w"));
    }
    if (word) {
      if (n.equals("bookmarkStart")) out.anchor(Refs.key(file, a(at, "name")));
      if (n.equals("hyperlink")) {
        String dest = hyperlinkRels.get(a(at, "id")), anchor = a(at, "anchor");
        if (dest == null && !anchor.isEmpty()) dest = "#" + anchor;
        else if (dest != null && !anchor.isEmpty() && !dest.contains("#")) dest += "#" + anchor;
        beginLink(dest);
      }
      if (n.equals("fldSimple")) beginLink(Refs.field(a(at, "instr")));
      if (n.equals("fldChar")) {
        String kind = a(at, "fldCharType");
        if (kind.equals("begin")) instruction = new StringBuilder();
        if (kind.equals("separate") && instruction != null) {
          beginLink(Refs.field(instruction.toString()));
          instruction = null;
        }
        if (kind.equals("end")) {
          endLink();
          instruction = null;
        }
      }
      if (n.equals("sectPr")) sectionEnd = true;
      if (n.equals("type") && v.equals("continuous")) sectionEnd = false;
      if (n.equals("p")) {
        flush();
        para = lookup("Normal", 0);
        if (cell != null && text.length() > cell.at) text.append('\n');
      }
      if (n.equals("pStyle")) {
        para.mix(lookup(v, 0));
        para.heading |= v.toLowerCase(Locale.ROOT).matches("(heading|title|заголовок).*");
        if (para.br) page(false);
      }
      if (n.equals("r")) {
        run = para.copy();
        runStart = text.length();
      }
      if (n.equals("rStyle") && run != null) run.mix(lookup(v, 0));
      if (n.equals("t")) readText = true;
      if (n.equals("br") && "page".equals(a(at, "type"))
          || n.equals("lastRenderedPageBreak")
          || n.equals("pageBreakBefore") && !v.equals("0")) {
        page(n.equals("lastRenderedPageBreak"));
        return;
      }
      if (n.equals("tab")) text.append('\t');
      if (n.equals("br") || n.equals("cr")) text.append('\n');
      if (n.equals("numPr")) text.append("•  ");
      if (n.equals("drawing")) alt = "";
      if (n.equals("docPr")) {
        alt = a(at, "descr");
        if (alt.isEmpty()) alt = a(at, "title");
      }
      if (n.equals("blip") || n.equals("imagedata"))
        picture(links.getOrDefault(a(at, n.equals("blip") ? "embed" : "id"), ""), alt);
      prop(run == null ? para : run, n, v, at);
    } else {
      if (block(n)) {
        flush();
        para = new Style();
        header = n.matches("h[1-6]?|subtitle") || "heading".equals(a(at, "role"));
        if (n.equals("title")) titles++;
        if (n.equals("li")) text.append("•  ");
        if (n.equals("blockquote")) para.indent = 600;
      }
      String anchor = a(at, "id");
      if (anchor.isEmpty() && n.matches("a|bookmark|bookmark-start")) anchor = a(at, "name");
      if (!anchor.isEmpty()) out.anchor(Refs.key(file, anchor));
      if (n.equals("a")) beginLink(a(at, "href"));
      if (n.matches("image|img")) picture(a(at, n.equals("img") ? "src" : "href"), a(at, "alt"));
      if (n.matches("br|line-break")) text.append('\n');
      if (n.equals("soft-page-break")) page(true);
      if (n.equals("tab") || n.equals("s")) text.append(' ');
      if (n.matches("strong|b|emphasis|em|i|u|strike|s|a")) {
        finishRun();
        stack.push(inline);
        inline |=
            n.matches("strong|b") ? 1 : n.matches("emphasis|em|i") ? 2 : n.matches("u|a") ? 4 : 8;
        run = new Style();
        run.bits = inline;
      }
    }
  }

  public void endElement(String u, String n, String q) throws SAXException {
    depth--;
    if (skip > 0) {
      skip--;
      return;
    }
    if (!phase.equals("body")) return;
    if (n.equals("a") || n.equals("hyperlink") || n.equals("fldSimple")) endLink();
    if (word && n.equals("instrText")) captureInstruction = false;
    if (n.equals("binary") && base64 != null) {
      try {
        if (out.imageBytes < 20 * 1024 * 1024 && base64.length() < 11000000) {
          byte[] data = Base64.getMimeDecoder().decode(base64.toString());
          out.images.put(binary, data);
          out.imageBytes += data.length;
        }
      } catch (Exception ignored) {
      }
      base64 = null;
      return;
    }
    if (n.matches("tbl|table")) {
      if (--tableDepth == 0) grid = null;
      return;
    }
    if (tableDepth == 1 && cell != null && n.matches("tc|td|th|table-cell|covered-table-cell")) {
      cell.len = text.length() - cell.at;
      level += cell.span;
      grid.cols = Math.max(level, grid.cols);
      cell = null;
      return;
    }
    if (inRow && tableDepth == 1 && n.matches("tr|table-row")) {
      if (!b.cells.isEmpty()) emit(text.toString());
      text.setLength(0);
      inRow = false;
      para = new Style();
      return;
    }
    if (word) {
      if (n.equals("r")) finishRun();
      if (n.equals("t")) readText = false;
      if (n.equals("p")) {
        flush();
        para = new Style();
        if (sectionEnd) {
          nextPage = true;
          sectionEnd = false;
        }
      }
    } else {
      if (n.matches("strong|b|emphasis|em|i|u|strike|s|a") && !stack.isEmpty()) {
        finishRun();
        inline = stack.pop();
        if (inline != 0) {
          run = new Style();
          run.bits = inline;
        }
      }
      if (block(n)) {
        flush();
        header = false;
        if (n.equals("title")) titles--;
      }
    }
  }

  public void characters(char[] ch, int start, int len) {
    if (skip > 0 || !phase.equals("body")) return;
    if (base64 != null) {
      base64.append(ch, start, len);
      return;
    }
    if (word) {
      if (captureInstruction && instruction != null && instruction.length() < 4096)
        instruction.append(ch, start, len);
      if (readText) text.append(ch, start, len);
      return;
    }
    for (int i = start; i < start + len; i++) {
      char c = ch[i];
      if (Character.isWhitespace(c)) {
        if (text.length() > 0 && text.charAt(text.length() - 1) != ' ') text.append(' ');
      } else text.append(c);
    }
  }
}
