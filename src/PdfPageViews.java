package io.alex.listok;

import static io.alex.listok.Main.M;
import static io.alex.listok.Main.W;

import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Builds the accessible native representation of a rendered or text-mode PDF page. */
final class PdfPageViews {
  private final Main reader;

  PdfPageViews(Main reader) {
    this.reader = reader;
  }

  void render(ReaderDocument d, int n, String text, PdfPageStructure sem, ViewGroup parent, int w, int h) {
    boolean overlay = w > 0;
    parent.removeAllViews();
    HashMap<Integer, ViewGroup> grids = new HashMap<>();
    HashMap<Long, LinearLayout> tableRows = new HashMap<>();
    int total = sem.page.parts.size();
    View previous = null;
    for (int index = 0; index < total; index++) {
      PdfTags.Part p = sem.page.parts.get(index);
      PdfTags.Role r = p.role;
      boolean image = p.image(), header = p.heading(), cell = r != null && r.table >= 0;
      String part =
          image
              ? (reader.getString(R.string.image)
                  + (r.alt == null || r.alt.trim().isEmpty() ? "" : ". " + r.alt))
              : text.substring(p.start, p.end).trim();
      if (part.isEmpty() && !cell) continue;
      boolean active = reader.hit == n && reader.which >= p.start && reader.which < p.end;
      TextView t =
          reader.label(
              "",
              (header ? 23 : 18) * d.zoom,
              overlay ? Color.TRANSPARENT : reader.readingInk,
              header || cell && r.kind.equals("/TH"));
      t.setImportantForAccessibility(1);
      t.setAccessibilityHeading(header);
      if (header) t.setTag(R.string.contents, p.start);
      List<DocumentSelection.Piece> selection = new ArrayList<>();
      if (image) {
        t.setContentDescription(part);
        if (!overlay) t.setText(part);
        t.setAccessibilityDelegate(
            new View.AccessibilityDelegate() {
              public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName("android.widget.ImageView");
                info.setText(null);
              }
            });
      } else {
        int offset = p.start;
        while (offset < p.end && text.charAt(offset) <= 32) offset++;
        if (!overlay && !header && !cell) {
          SpannableStringBuilder block = new SpannableStringBuilder();
          List<Refs.Link> links = new ArrayList<>();
          int last = index;
          for (int k = index; k < total; k++) {
            PdfTags.Part q = sem.page.parts.get(k);
            if (q.image() || q.heading() || q.role != null && q.role.table >= 0) break;
            int a = q.start, b = q.end;
            while (a < b && text.charAt(a) <= 32) a++;
            while (b > a && text.charAt(b - 1) <= 32) b--;
            if (a == b) continue;
            if (k != index && block.length() + b - a > 1250) break;
            if (block.length() > 0) block.append("\n\n");
            int base = block.length();
            block.append(reader.paintText(text.substring(a, b), n, a, null, true));
            selection.add(new DocumentSelection.Piece(base, a, b - a));
            for (Refs.Link l : sem.urls.links) {
              int begin = Math.max(l.start, a), end = Math.min(l.end, b);
              if (begin < end) links.add(new Refs.Link(base + begin - a, base + end - a, l.target));
            }
            if (reader.hit == n && reader.which >= a && reader.which < b) active = true;
            last = k;
          }
          index = last;
          reader.bindText(t, block, links, 0, false);
        } else {
          reader.pdfText(t, overlay ? part : reader.paintText(part, n, offset, null, true), sem, offset, overlay);
          if (!overlay && !part.isEmpty())
            selection.add(new DocumentSelection.Piece(0, offset, part.length()));
        }
      }
      if (active) t.setTag("match");
      t.setId(View.generateViewId());
      if (previous != null) t.setAccessibilityTraversalAfter(previous.getId());
      previous = t;
      ViewGroup dest = parent;
      if (cell) {
        ViewGroup grid = grids.get(r.table);
        if (grid == null) {
          if (overlay) {
            grid = new FrameLayout(reader);
            parent.addView(grid, M, M);
          } else {
            HorizontalScrollView sc = new HorizontalScrollView(reader);
            sc.setImportantForAccessibility(2);
            grid = reader.box(true);
            sc.addView(grid);
            sc.setFillViewport(true);
            parent.addView(sc, M, W);
          }
          DocumentAccessibility.tableInfo(grid, r.rows, r.cols);
          grids.put(r.table, grid);
        }
        DocumentAccessibility.cellInfo(t, r.row, r.col, r.span, r.kind.equals("/TH"));
        if (overlay) dest = grid;
        else {
          long key = ((long) r.table << 32) | r.row;
          LinearLayout tr = tableRows.get(key);
          if (tr == null) {
            tr = reader.box(false);
            tr.setImportantForAccessibility(2);
            grid.addView(tr, M, W);
            tableRows.put(key, tr);
          }
          dest = tr;
        }
      }
      if (!overlay) reader.documentSelection.bind(t, n, selection);
      if (overlay) {
        RectF rect = sem.bounds.get(index);
        boolean exact = rect != null && !rect.isEmpty();
        int x = exact ? (int) (w * rect.left) : 0,
            y = exact ? (int) (h * rect.top) : h * index / total;
        x = Math.max(0, Math.min(w - 1, x));
        y = Math.max(0, Math.min(h - 1, y));
        int width = exact ? (int) Math.ceil(rect.width() * w) + 3 : w,
            height = exact ? (int) Math.ceil(rect.height() * h) + 3 : Math.max(1, h / total);
        if (!cell && !image && part.indexOf('\n') >= 0) {
          width = w - x;
          int end = h;
          for (int z = index + 1; z < total; z++)
            if (sem.bounds.get(z) != null) {
              end = (int) (sem.bounds.get(z).top * h);
              break;
            }
          height = Math.max(height, end - y);
        }
        width = Math.min(w - x, Math.max(1, width));
        height = Math.min(h - y, Math.max(1, height));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
        lp.leftMargin = x;
        lp.topMargin = y;
        int longest = 1;
        String[] lines = part.split("\n");
        for (String l : lines) longest = Math.max(longest, l.length());
        t.setTextSize(
            0,
            Math.max(
                1, Math.min(height * .68f / Math.max(1, lines.length), width / (float) longest)));
        t.setIncludeFontPadding(false);
        dest.addView(t, lp);
      } else {
        t.setLineSpacing(0, 1.18f);
        reader.pad(t, cell ? 10 : 0, 9);
        if (cell) {
          t.setBackground(reader.round(reader.readingBg, 0));
          GradientDrawable border = reader.round(0, 0);
          border.setStroke(1, reader.readingInk);
          t.setForeground(border);
          dest.addView(t, new LinearLayout.LayoutParams(reader.dp(140 * d.zoom) * r.span, M));
        } else dest.addView(t, M, W);
      }
    }
    if (overlay)
      for (ViewGroup grid : grids.values()) {
        Rect area = new Rect();
        for (int i = 0; i < grid.getChildCount(); i++) {
          FrameLayout.LayoutParams lp =
              (FrameLayout.LayoutParams) grid.getChildAt(i).getLayoutParams();
          area.union(
              lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height);
        }
        if (area.isEmpty()) continue;
        FrameLayout.LayoutParams outer = new FrameLayout.LayoutParams(area.width(), area.height());
        outer.topMargin = area.top;
        outer.leftMargin = area.left;
        grid.setLayoutParams(outer);
        for (int i = 0; i < grid.getChildCount(); i++) {
          FrameLayout.LayoutParams lp =
              (FrameLayout.LayoutParams) grid.getChildAt(i).getLayoutParams();
          lp.leftMargin -= area.left;
          lp.topMargin -= area.top;
        }
      }
  }

}
