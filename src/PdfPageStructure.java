package io.alex.listok;

import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.content.PdfPageImageContent;
import java.util.ArrayList;

/** Semantic tags, links and normalized on-page bounds cached for one PDF page. */
final class PdfPageStructure {
  final PdfTags.Page page;
  PdfLinks urls = new PdfLinks();
  final ArrayList<RectF> bounds = new ArrayList<>();

  PdfPageStructure(PdfTags.Page p) {
    page = p;
  }

  static PdfPageStructure inspect(ReaderDocument d, PdfRenderer.Page pg, String text) {
    int n = pg.getIndex();
    PdfPageStructure existing = d.structures.get(n);
    if (existing != null) return existing;
    PdfTags.Page result = null;
    try {
      if (d.tags != null) result = d.tags.decode(n, text);
    } catch (Exception | StackOverflowError ignored) {
    }
    if (result == null) result = new PdfTags.Page();
    boolean described = false;
    for (PdfTags.Part item : result.parts) if (item.image()) described = true;
    if (!described)
      try {
        for (PdfPageImageContent img : pg.getImageContents()) {
          if (result.parts.size() > 160) break;
          if (result.parts.isEmpty() && !text.isEmpty()) result.add(0, text.length(), null);
          PdfTags.Role r = new PdfTags.Role("/Figure");
          r.alt = img.getAltText();
          result.add(0, 0, r);
        }
      } catch (Exception ignored) {
      }
    PdfPageStructure sem = new PdfPageStructure(result);
    try {
      sem.urls = PdfLinks.read(pg, text, d.pages, d.tags);
    } catch (Exception ignored) {
    }
    int checks = 0;
    for (PdfTags.Part p : result.parts) {
      RectF rect = null;
      if (!p.image() && checks++ < 42 && text.length() < 40000) {
        String key = text.substring(p.start, p.end).trim().split("[\\r\\n]", 2)[0];
        if (key.length() > 64) key = key.substring(0, 64);
        if (!key.isEmpty())
          try {
            int best = Integer.MAX_VALUE;
            for (android.graphics.pdf.models.PageMatchBounds match : pg.searchText(key)) {
              int dist = Math.abs(match.getTextStartIndex() - p.start);
              if (dist >= best) continue;
              RectF r = new RectF();
              for (RectF part : match.getBounds()) r.union(part);
              if (!r.isEmpty()) {
                best = dist;
                rect =
                    new RectF(
                        r.left / pg.getWidth(),
                        r.top / pg.getHeight(),
                        r.right / pg.getWidth(),
                        r.bottom / pg.getHeight());
              }
              if (dist == 0) break;
            }
          } catch (Exception ignored) {
          }
      }
      sem.bounds.add(rect);
    }
    d.structures.put(n, sem);
    return sem;
  }
}
