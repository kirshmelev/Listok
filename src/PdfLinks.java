package io.alex.listok;

import android.graphics.*;
import android.graphics.pdf.*;
import android.graphics.pdf.content.*;
import android.graphics.pdf.models.PageMatchBounds;
import android.graphics.pdf.models.selection.*;
import java.util.*;

final class PdfLinks {
  static class Area {
    final RectF rect;
    final String target;
    boolean matched;

    Area(RectF b, String to) {
      rect = b;
      target = to;
    }
  }

  final ArrayList<Area> areas = new ArrayList<>();
  final ArrayList<Refs.Link> links = new ArrayList<>();
  final HashSet<String> extra = new LinkedHashSet<>();
  int searches;

  void addArea(PdfRenderer.Page pg, RectF box, String dest, boolean matched) {
    float w = pg.getWidth(), h = pg.getHeight();
    if (w <= 0 || h <= 0 || box.isEmpty()) return;
    Area area = new Area(new RectF(box.left / w, box.top / h, box.right / w, box.bottom / h), dest);
    area.matched = matched;
    areas.add(area);
  }

  int locate(PdfRenderer.Page pg, String s, String label, RectF box, int hint) {
    int i = s.indexOf(label);
    if (i < 0) return -1;
    if (s.indexOf(label, i + 1) < 0) return i;
    if (searches++ < 80) {
      for (PageMatchBounds match : pg.searchText(label))
        for (RectF r : match.getBounds())
          if (RectF.intersects(r, box) && s.startsWith(label, match.getTextStartIndex()))
            return match.getTextStartIndex();
    }
    return hint >= 0 && s.startsWith(label, hint) ? hint : -1;
  }

  boolean match(PdfRenderer.Page pg, String s, RectF box, String target) {
    if (s.length() == 0) return false;
    float mid = box.centerY(), dx = Math.min(1, box.width() * .1f);
    PageSelection sel =
        pg.selectContent(
            new SelectionBoundary(new Point(Math.round(box.left + dx), Math.round(mid))),
            new SelectionBoundary(new Point(Math.round(box.right - dx), Math.round(mid))));
    if (sel == null) return false;
    StringBuilder label = new StringBuilder();
    for (PdfPageTextContent part : sel.getSelectedTextContents()) label.append(part.getText());
    String v = label.toString().trim();
    if (v.isEmpty()) return false;
    int i = locate(pg, s, v, box, sel.getStart().getIndex());
    if (i < 0) return false;
    Refs.put(links, i, i + v.length(), target);
    return true;
  }

  void annotation(PdfRenderer.Page pg, String s, List<RectF> boxes, String dest) {
    if (dest == null || boxes.isEmpty()) return;
    boolean mapped = false;
    for (RectF r : boxes) {
      if (areas.size() >= 256) return;
      boolean ok = false;
      try {
        ok = match(pg, s, r, dest);
      } catch (Exception ignored) {
      }
      mapped |= ok;
      addArea(pg, r, dest, ok);
    }
    if (!mapped) extra.add(dest);
  }

  static PdfLinks read(PdfRenderer.Page pg, String s, int pages, PdfTags tags) {
    PdfLinks result = new PdfLinks();
    try {
      for (PdfPageLinkContent link : pg.getLinkContents())
        result.annotation(pg, s, link.getBounds(), Refs.external(link.getUri().toString()));
    } catch (Exception ignored) {
    }
    try {
      for (PdfPageGotoLinkContent link : pg.getGotoLinks()) {
        int page = link.getDestination().getPageNumber();
        if (page >= 0 && page < pages) result.annotation(pg, s, link.getBounds(), "#page=" + page);
      }
    } catch (Exception ignored) {
    }
    if (tags != null)
      try {
        tags.annotations(
            pg.getIndex(),
            (left, top, right, bottom, target) -> {
              if (!(right > left
                  && bottom > top
                  && left >= 0
                  && top >= 0
                  && right <= 1.01f
                  && bottom <= 1.01f)) return;
              RectF rect = new RectF(left, top, right, bottom);
              for (Area a : result.areas) if (RectF.intersects(a.rect, rect)) return;
              rect.left *= pg.getWidth();
              rect.right *= pg.getWidth();
              rect.top *= pg.getHeight();
              rect.bottom *= pg.getHeight();
              result.annotation(pg, s, Collections.singletonList(rect), target);
            });
      } catch (Exception ignored) {
      }
    int explicit = result.links.size();
    Refs.detect(s, result.links);
    for (Refs.Link l : result.links) {
      result.extra.remove(l.target);
      if (result.searches++ >= 60 || result.areas.size() >= 300) continue;
      boolean located = false;
      for (Area a : result.areas)
        if (a.target.equals(l.target) && a.matched) {
          located = true;
          break;
        }
      if (located && explicit > 0) continue;
      try {
        String key = s.substring(l.start, l.end);
        for (PageMatchBounds match : pg.searchText(key)) {
          if (Math.abs(match.getTextStartIndex() - l.start) > 2) continue;
          for (RectF b : match.getBounds())
            if (result.areas.size() < 300) result.addArea(pg, b, l.target, true);
        }
      } catch (Exception ignored) {
      }
    }
    return result;
  }
}
