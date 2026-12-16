package io.alex.listok;

import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.content.PdfPageTextContent;
import android.net.Uri;
import android.util.LruCache;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Per-document reader state. PDF decoder work is serialized by the reader. */
final class ReaderDocument extends Book {
  final DocumentWork.Scope work = new DocumentWork.Scope();
  Uri uri;
  String name, mime, ext, sharedPath;
  long bytes = -1, modified;
  int pages;
  PdfRenderer pdf;
  float[] ratios;
  PdfTags tags;
  List<PdfTags.Entry> contents;
  final LruCache<Integer, PdfPageStructure> structures = new LruCache<>(64);
  int row, offset, preferred = -1;
  float zoom = 1, otherZoom = 1;
  boolean simple, groupedPosition;

  boolean paper() {
    return pdf != null && !simple;
  }

  final LruCache<String, Bitmap> pictures =
      new LruCache<String, Bitmap>(16 * 1024 * 1024) {
        protected int sizeOf(String k, Bitmap b) {
          return b.getByteCount();
        }
      };
  final Set<Integer> requested = new HashSet<>();
  boolean remember, streamed;
  final LruCache<Integer, String> text = new LruCache<>(2 * 1024 * 1024) {
    protected int sizeOf(Integer page, String value) {
      return Math.max(24 * 1024, 64 + value.length() * 2);
    }
  };

  // Only on the serial document worker, after detaching the reader UI.
  void release() {
    PdfRenderer open = pdf;
    pdf = null;
    try {
      if (open != null) open.close();
    } catch (RuntimeException e) {
      android.util.Log.w("Listok", "Unable to close PDF renderer", e);
    } finally {
      text.evictAll();
      structures.evictAll();
      pictures.evictAll();
      images.clear();
      tags = null;
      contents = null;
    }
  }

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
