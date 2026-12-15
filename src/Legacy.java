package io.alex.listok;

import static java.nio.charset.StandardCharsets.*;

import java.io.*;
import java.nio.charset.*;
import java.util.*;

class Legacy {
  final byte[] b;
  int sector;
  int[] fat, mini;
  byte[] pool;

  Legacy(byte[] data) {
    b = data;
  }

  static int w(byte[] a, int i) {
    return (a[i] & 255) | ((a[i + 1] & 255) << 8);
  }

  static int d(byte[] a, int i) {
    return w(a, i) | (w(a, i + 2) << 16);
  }

  byte[] chain(int id, int len, boolean small) throws IOException {
    if (len < 0 || len > Book.LIMIT) throw Book.big();
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    BitSet seen = new BitSet();
    while (id >= 0 && o.size() < len) {
      int[] f = small ? mini : fat;
      if (id >= f.length || seen.get(id)) throw Book.bad();
      seen.set(id);
      int n = small ? 64 : sector;
      o.write(small ? pool : b, (id + (small ? 0 : 1)) * n, Math.min(n, len - o.size()));
      id = f[id];
    }
    return o.toByteArray();
  }

  byte[] dir;

  byte[] stream(String name) throws IOException {
    for (int p = 0; p + 128 <= dir.length; p += 128) {
      int n = w(dir, p + 64);
      if (n < 2 || n > 64 || !name.equals(new String(dir, p, n - 2, UTF_16LE))) continue;
      int size = d(dir, p + 120);
      return chain(d(dir, p + 116), size, size < 4096 && !name.equals("Root Entry"));
    }
    throw Book.bad();
  }

  String doc(Refs refs) throws IOException {
    sector = 1 << w(b, 30);
    if (sector != 512 && sector != 4096) throw Book.bad();
    int blocks = d(b, 44);
    if (blocks < 1 || blocks > 1 + b.length / sector) throw Book.bad();
    fat = new int[b.length / sector + 1];
    int pos = 0, at = 76, left = 109, next = d(b, 68);
    for (int i = 0; i < blocks && pos < fat.length; i++) {
      if (left == 0) {
        at = (next + 1) * sector;
        next = d(b, at + sector - 4);
        left = sector / 4 - 1;
      }
      int s = d(b, at);
      left--;
      at += 4;
      if (s < 0 || s >= b.length / sector) throw Book.bad();
      for (int k = 0; k < sector && pos < fat.length; k += 4)
        fat[pos++] = d(b, (s + 1) * sector + k);
    }
    dir = chain(d(b, 48), b.length, false);
    pool = stream("Root Entry");
    byte[] table = chain(d(b, 60), b.length, false);
    mini = new int[table.length / 4];
    for (int i = 0; i < mini.length; i++) mini[i] = d(table, 4 * i);
    byte[] doc = stream("WordDocument");
    int flags = w(doc, 10);
    if ((flags & 0x100) != 0) throw new IOException("password");
    byte[] t = stream((flags & 512) == 0 ? "0Table" : "1Table");
    int p = d(doc, 418), limit = d(doc, 76);
    while (t[p] == 1) p += 3 + w(t, p + 1);
    if (t[p] != 2) throw Book.bad();
    int count = (d(t, p + 1) - 4) / 12;
    p += 5;
    if (count <= 0 || count > t.length / 12) throw Book.bad();
    StringBuilder out = new StringBuilder();
    BitSet headingEnds = headingEnds(doc, t), marks = new BitSet();
    for (int i = 0; i < count; i++) {
      int start = d(t, p + 4 * i);
      if (start >= limit) break;
      int n = Math.min(limit, d(t, p + 4 * i + 4)) - start;
      int fc = d(t, p + 4 * (count + 1) + 8 * i + 2);
      boolean compact = (fc & 0x40000000) != 0;
      if (n < 0 || n > 8000000 - out.length()) throw Book.big();
      int fileOffset = compact ? (fc & 0x3fffffff) / 2 : fc, width = compact ? 1 : 2;
      if (fileOffset >= 0 && fileOffset <= doc.length - n * width) {
        for (int endFc = headingEnds.nextSetBit(fileOffset + 1);
            endFc >= 0 && endFc <= fileOffset + n * width;
            endFc = headingEnds.nextSetBit(endFc + 1))
          marks.set(out.length() + (endFc - fileOffset) / width - 1);
      }
      out.append(
          new String(
              doc,
              compact ? (fc & 0x3fffffff) / 2 : fc,
              compact ? n : 2 * n,
              compact ? Charset.forName("windows-1252") : UTF_16LE));
    }
    String raw = withBookmarks(doc, t, out.toString(), refs);
    if (!marks.isEmpty()) {
      StringBuilder tagged = new StringBuilder();
      int start = 0;
      for (int i = 0; i < out.length(); i++)
        if (out.charAt(i) == '\r') {
          int j = raw.indexOf('\r', start);
          if (j < 0) break;
          if (marks.get(i)) tagged.append(refs.heading);
          tagged.append(raw, start, j + 1);
          start = j + 1;
        }
      raw = tagged.append(raw.substring(start)).toString();
    }
    return wordFields(raw, refs);
  }

  // MS-DOC PlcBtePapx -> PapxFkp. Built-in paragraph styles 1..9 are Heading 1..9.
  static BitSet headingEnds(byte[] doc, byte[] table) {
    BitSet ends = new BitSet();
    try {
      int index = 154 + 13 * 8, base = d(doc, index), length = d(doc, index + 4);
      if (length < 12 || base < 0 || base > table.length - length || (length - 4) % 8 != 0)
        return ends;
      int count = (length - 4) / 8;
      BitSet seen = new BitSet();
      for (int i = 0; i < Math.min(count, 65536); i++) {
        int page = d(table, base + 4 * (count + 1 + i)) & 0x3fffff;
        if (page >= doc.length / 512 || seen.get(page)) continue;
        seen.set(page);
        int p = page * 512, n = doc[p + 511] & 255;
        if (n > 29) continue;
        for (int j = 0; j < n; j++) {
          int off = (doc[p + 4 * (n + 1) + 13 * j] & 255) * 2;
          if (off < 4 * (n + 1) + 13 * n || off > 507) continue;
          int style = w(doc, p + off + (doc[p + off] == 0 ? 2 : 1));
          int end = d(doc, p + 4 * (j + 1));
          if (style >= 1 && style <= 9 && end > 0 && end <= doc.length) ends.set(end);
        }
      }
    } catch (IndexOutOfBoundsException ignored) {
    }
    return ends;
  }

  static String withBookmarks(byte[] fib, byte[] table, String text, Refs refs) {
    try {
      int names = d(fib, 154 + 21 * 8), bk = d(fib, 154 + 22 * 8), len = d(fib, 154 + 22 * 8 + 4);
      if (len < 12 || w(table, names) != 65535) return text;
      int count = w(table, names + 2), extra = w(table, names + 4), p = names + 6;
      if (count > 10000 || len < 8 * count + 4) return text;
      StringBuilder result = new StringBuilder();
      int last = 0;
      for (int i = 0; i < count; i++) {
        int n = w(table, p);
        p += 2;
        if (n > 1024) return text;
        String name = new String(table, p, n * 2, UTF_16LE);
        p += n * 2 + extra;
        int cp = d(table, bk + 4 * i);
        if (cp < last || cp > text.length()) continue;
        result.append(text, last, cp).append(refs.destination(Refs.key("legacy", name)));
        last = cp;
      }
      return result.append(text, last, text.length()).toString();
    } catch (IndexOutOfBoundsException ignored) {
      return text;
    }
  }

  static String wordFields(String input, Refs refs) {
    java.util.regex.Matcher fields =
        java.util.regex.Pattern.compile("\\x13([^\\x13-\\x15]{1,8192})\\x14([^\\x13-\\x15]*)\\x15")
            .matcher(input);
    StringBuffer clean = new StringBuffer();
    while (fields.find()) {
      String target = Refs.resolve("legacy", Refs.field(fields.group(1)));
      fields.appendReplacement(
          clean, java.util.regex.Matcher.quoteReplacement(refs.mark(fields.group(2), target)));
    }
    return fields
        .appendTail(clean)
        .toString()
        .replaceAll("\\x13[^\\x14\\x15]*[\\x14\\x15]", "")
        .replaceAll("[\\x00-\\x06\\x08\\x0e-\\x1f]", "");
  }

  static String rtf(byte[] b, Refs refs) throws IOException {
    String s = new String(b, ISO_8859_1);
    Charset cs = Charset.forName(s.contains("\\ansicpg1251") ? "windows-1251" : "windows-1252");
    StringBuilder o = new StringBuilder();
    Set<Integer> headingStyles = new HashSet<>();
    java.util.regex.Matcher styles =
        java.util.regex.Pattern.compile(
                "(?i)\\{\\\\s(\\d{1,5})\\b[^{};]{0,512}?(?:\\\\outlinelevel[0-8]\\b|heading\\s*[1-9]\\s*;)")
            .matcher(s);
    while (styles.find()) headingStyles.add(Integer.parseInt(styles.group(1)));
    boolean heading = false;
    String field = null;
    int fieldDepth = -1;
    int depth = 0, skip = 0, uc = 1, ignore = 0;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '{') {
        depth++;
        continue;
      }
      if (c == '}') {
        if (fieldDepth == depth) {
          o.append(refs.end());
          fieldDepth = -1;
        }
        if (skip == depth) skip = 0;
        depth--;
        continue;
      }
      if (c == '\r' || c == '\n') continue;
      if (c == '\\' && i + 1 < s.length()) {
        c = s.charAt(++i);
        if (c == '*') {
          skip = skip == 0 ? depth : skip;
          continue;
        }
        if (c == '\'') {
          c =
              new String(new byte[] {(byte) Integer.parseInt(s.substring(i + 1, i + 3), 16)}, cs)
                  .charAt(0);
          i += 2;
        } else if (Character.isLetter(c)) {
          int j = i;
          while (i < s.length() && Character.isLetter(s.charAt(i))) i++;
          String k = s.substring(j, i);
          j = i;
          if (i < s.length() && s.charAt(i) == '-') i++;
          while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
          int num = i == j ? 0 : Integer.parseInt(s.substring(j, i));
          if (i >= s.length() || s.charAt(i) != ' ') i--;
          if (k.equals("bkmkstart")) {
            int stop = s.indexOf('}', i + 1);
            if (stop > i + 1 && stop - i < 1024)
              o.append(refs.destination(Refs.key("legacy", s.substring(i + 1, stop).trim())));
            skip = depth;
            continue;
          }
          if (k.equals("fldinst")) {
            int stop = s.indexOf('}', i + 1);
            if (stop > i + 1 && stop - i <= 8192)
              field =
                  Refs.resolve(
                      "legacy",
                      Refs.field(
                          s.substring(i + 1, stop).replace("\\\\", "\\").replace("\\\"", "\"")));
            skip = depth;
            continue;
          }
          if (skip != 0) continue;
          if (k.equals("fldrslt") && field != null) {
            fieldDepth = depth;
            o.append(refs.begin(field));
            field = null;
            continue;
          }
          switch (k) {
            case "fonttbl":
            case "colortbl":
            case "stylesheet":
            case "info":
            case "pict":
            case "object":
            case "header":
            case "footer":
              skip = depth;
              break;
            case "pard":
              heading = false;
              break;
            case "outlinelevel":
              heading = num >= 0 && num <= 8;
              break;
            case "s":
              heading = headingStyles.contains(num);
              break;
            case "par":
              if (heading) o.append(refs.heading);
            case "line":
              o.append('\n');
              break;
            case "tab":
              o.append(' ');
              break;
            case "uc":
              uc = num;
              break;
            case "u":
              o.append((char) num);
              ignore = uc;
              break;
          }
          continue;
        }
      } else if (c >= 128) c = new String(new byte[] {(byte) c}, cs).charAt(0);
      if (ignore > 0) ignore--;
      else if (skip == 0) o.append(c);
    }
    if (heading) o.append(refs.heading);
    return o.toString();
  }
}
