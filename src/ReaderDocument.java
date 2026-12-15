package io.alex.listok;

import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.content.PdfPageTextContent;
import android.net.Uri;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Per-document reader state. PDF decoder work is serialized by the reader. */
final class ReaderDocument extends Book {
  Uri uri;
  String name, mime, ext, sharedPath;
  long bytes = -1, modified;
  int pages;
  PdfRenderer pdf;
  float[] ratios;
  PdfTags tags;
  List<PdfTags.Entry> contents;
  final android.util.LruCache<Integer, PdfPageStructure> structures = new android.util.LruCache<>(64);
  int row, offset, preferred = -1;
  float zoom = 1, otherZoom = 1;
  boolean simple, groupedPosition;

  boolean paper() {
    return pdf != null && !simple;
  }

  final android.util.LruCache<String, Bitmap> pictures =
      new android.util.LruCache<String, Bitmap>(16 * 1024 * 1024) {
        protected int sizeOf(String k, Bitmap b) {
          return b.getByteCount();
        }
      };
  final android.util.LruCache<Integer, String> flowCache = new android.util.LruCache<>(32);
  final Set<Integer> requested = new HashSet<>();
  boolean remember;
  LinkedHashMap<Integer, String> text =
      new LinkedHashMap<Integer, String>(32, .75f, true) {
        protected boolean removeEldestEntry(Map.Entry<Integer, String> e) {
          return size() > 90;
        }
      };

  String extract(int n) throws Exception {
    String s = text.get(n);
    if (s != null) return s;
    try (PdfRenderer.Page pg = pdf.openPage(n)) {
      return extract(pg);
    }
  }

  String extract(PdfRenderer.Page pg) {
    StringBuilder b = new StringBuilder();
    for (PdfPageTextContent t : pg.getTextContents()) {
      if (b.length() > 250000) break;
      if (b.length() > 0) b.append('\n');
      b.append(t.getText());
    }
    String s = b.toString().replace("\r\n", "\n").replace('\r', '\n').trim();
    text.put(pg.getIndex(), s);
    return s;
  }

  int page(int r) {
    return pdf != null ? r : rows.get(r).page;
  }

  int first(int n) {
    return pdf != null ? n : starts.get(n);
  }

  int count() {
    return pdf != null ? pages : rows.size();
  }
}
