package io.alex.listok;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.pdf.PdfRenderer;
import android.graphics.pdf.content.PdfPageTextContent;
import android.graphics.pdf.models.selection.PageSelection;
import android.graphics.pdf.models.selection.SelectionBoundary;
import android.view.*;
import java.util.*;
import java.util.function.Supplier;

/** Native page-coordinate selection and the Android floating text action menu. */
final class PdfSelection {
  private static final int SHARE = 2;

  private PdfSelection() {}

  static final class Range {
    final String text;
    final List<RectF> bounds;
    final Point startPoint, endPoint;
    final boolean startRtl, endRtl;

    Range(String text, List<RectF> bounds, Point s, Point e, boolean sr, boolean er) {
      this.text = text;
      this.bounds = Collections.unmodifiableList(bounds);
      startPoint = s;
      endPoint = e;
      startRtl = sr;
      endRtl = er;
    }
  }

  private static Point clamp(PdfRenderer.Page p, Point q) {
    return new Point(
        Math.max(0, Math.min(p.getWidth() - 1, q.x)),
        Math.max(0, Math.min(p.getHeight() - 1, q.y)));
  }

  private static Range nativeRange(PdfRenderer.Page p, SelectionBoundary a, SelectionBoundary b) {
    PageSelection result = p.selectContent(a, b);
    if (result == null || result.getStart() == null || result.getStop() == null) return null;
    SelectionBoundary start = result.getStart(), end = result.getStop();
    StringBuilder text = new StringBuilder();
    List<RectF> bounds = new ArrayList<>();
    for (PdfPageTextContent part : result.getSelectedTextContents()) {
      if (part.getText() != null) text.append(part.getText());
      for (RectF box : part.getBounds())
        if (!box.isEmpty()
            && Float.isFinite(box.left)
            && Float.isFinite(box.right)
            && Float.isFinite(box.top)
            && Float.isFinite(box.bottom)) bounds.add(new RectF(box));
    }
    if (text.length() == 0 || text.toString().trim().isEmpty() || bounds.isEmpty()) return null;
    return new Range(
        text.toString(),
        bounds,
        marker(start.getPoint(), bounds.get(0), !start.getIsRtl()),
        marker(end.getPoint(), bounds.get(bounds.size() - 1), end.getIsRtl()),
        start.getIsRtl(),
        end.getIsRtl());
  }

  private static Point marker(Point nativePoint, RectF line, boolean start) {
    int x = nativePoint == null ? Math.round(start ? line.left : line.right) : nativePoint.x;
    return new Point(x, Math.round(line.bottom));
  }

  static Range initial(PdfRenderer.Page p, Point point) {
    Point hit = clamp(p, point);
    SelectionBoundary boundary = new SelectionBoundary(hit);
    Range range = nativeRange(p, boundary, boundary);
    if (hit(range, hit)) return range;
    for (int d : new int[] {1, 2, 4}) {
      range =
          nativeRange(
              p,
              new SelectionBoundary(clamp(p, new Point(hit.x - d, hit.y))),
              new SelectionBoundary(clamp(p, new Point(hit.x + d, hit.y))));
      if (hit(range, hit)) return range;
    }
    return null;
  }

  private static boolean hit(Range range, Point hit) {
    if (range == null) return false;
    for (RectF box : range.bounds)
      if (hit.x >= box.left && hit.x <= box.right && hit.y >= box.top && hit.y <= box.bottom)
        return true;
    return false;
  }

  static Range move(PdfRenderer.Page p, Range range, boolean moveStart, Point point) {
    SelectionBoundary moving = new SelectionBoundary(clamp(p, point));
    Point fixedPoint = moveStart ? range.endPoint : range.startPoint;
    SelectionBoundary fixed = new SelectionBoundary(clamp(p, fixedPoint));
    Range changed = nativeRange(p, moveStart ? moving : fixed, moveStart ? fixed : moving);
    // Keep the fixed edge stationary and do not swap fingers through a collapsed range.
    if (changed == null) return range;
    Point fixedAfter = moveStart ? changed.endPoint : changed.startPoint;
    return Math.abs(fixedAfter.x - fixedPoint.x) <= 3 && Math.abs(fixedAfter.y - fixedPoint.y) <= 3
        ? changed
        : range;
  }

  private static float[] position(Range range, Matrix transform, boolean start) {
    Point p = start ? range.startPoint : range.endPoint;
    float[] xy = {p.x, p.y};
    transform.mapPoints(xy);
    return xy;
  }

  private static float dp(View view, float n) {
    return view.getResources().getDisplayMetrics().density * n;
  }

  static void draw(Canvas canvas, View view, Range range, Matrix pageToView, int color) {
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setColor(color);
    paint.setAlpha(96);
    for (RectF box : range.bounds) {
      RectF rect = new RectF(box);
      pageToView.mapRect(rect);
      canvas.drawRect(rect, paint);
    }
    for (boolean start : new boolean[] {true, false}) {
      float[] xy = position(range, pageToView, start);
      boolean leftHandle = start ? !range.startRtl : range.endRtl;
      int attr =
          leftHandle ? android.R.attr.textSelectHandleLeft : android.R.attr.textSelectHandleRight;
      android.content.res.TypedArray styles =
          view.getContext().obtainStyledAttributes(new int[] {attr});
      Drawable handle;
      try {
        handle = styles.getDrawable(0);
      } finally {
        styles.recycle();
      }
      if (handle != null && handle.getIntrinsicWidth() > 0 && handle.getIntrinsicHeight() > 0) {
        int w = handle.getIntrinsicWidth(), h = handle.getIntrinsicHeight();
        int left = Math.round(xy[0]) - (leftHandle ? 3 * w / 4 : w / 4);
        int top = Math.round(xy[1]);
        handle.setBounds(left, top, left + w, top + h);
        handle.draw(canvas);
      } else {
        paint.setAlpha(255);
        canvas.drawCircle(xy[0], xy[1] + dp(view, 8), dp(view, 8), paint);
      }
    }
  }

  static int handleHit(View view, Range range, Matrix pageToView, float x, float y) {
    float[] a = position(range, pageToView, true), b = position(range, pageToView, false);
    float mid = dp(view, 10), radius = dp(view, 24);
    double da = Math.hypot(x - a[0], y - a[1] - mid);
    double db = Math.hypot(x - b[0], y - b[1] - mid);
    return Math.min(da, db) > radius ? -1 : da <= db ? 0 : 1;
  }

  static ActionMode menu(
      View anchor,
      Supplier<Range> current,
      Supplier<Rect> contentRect,
      Runnable dismiss,
      CharSequence share) {
    Context c = anchor.getContext();
    return anchor.startActionMode(
        new ActionMode.Callback2() {
          final Map<Integer, Intent> external = new HashMap<>();

          @Override
          public boolean onCreateActionMode(ActionMode mode, Menu m) {
            m.add(0, android.R.id.copy, 0, android.R.string.copy)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            m.add(0, SHARE, 1, share).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
            if (!(c instanceof android.app.Activity)) return true;
            PackageManager pm = c.getPackageManager();
            int id = 100;
            Set<ComponentName> seen = new HashSet<>();
            for (ResolveInfo r : pm.queryIntentActivities(processText(), 0)) {
              ActivityInfo info = r.activityInfo;
              if (info == null) continue;
              if (!c.getPackageName().equals(info.packageName)
                  && (!info.exported
                      || (info.permission != null
                          && c.checkSelfPermission(info.permission)
                              != PackageManager.PERMISSION_GRANTED))) continue;
              ComponentName component = new ComponentName(info.packageName, info.name);
              if (!seen.add(component)) continue;
              external.put(id, processText().setComponent(component));
              m.add(0, id, id, r.loadLabel(pm)).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
              id++;
            }
            return true;
          }

          @Override
          public boolean onPrepareActionMode(ActionMode mode, Menu m) {
            return false;
          }

          @Override
          public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
            Range range = current.get();
            if (range == null) return false;
            int id = item.getItemId();
            if (id == android.R.id.copy) {
              ClipboardManager clipboard = c.getSystemService(ClipboardManager.class);
              if (clipboard != null)
                clipboard.setPrimaryClip(ClipData.newPlainText("", range.text));
            } else if (id == SHARE) {
              Intent send =
                  new Intent(Intent.ACTION_SEND)
                      .setType("text/plain")
                      .putExtra(Intent.EXTRA_TEXT, range.text);
              launch(c, Intent.createChooser(send, share));
            } else if (external.containsKey(id)) {
              launch(
                  c, new Intent(external.get(id)).putExtra(Intent.EXTRA_PROCESS_TEXT, range.text));
            } else return false;
            mode.finish();
            return true;
          }

          @Override
          public void onDestroyActionMode(ActionMode mode) {
            dismiss.run();
          }

          @Override
          public void onGetContentRect(ActionMode mode, View view, Rect out) {
            Rect rect = contentRect.get();
            if (rect == null || rect.isEmpty()) super.onGetContentRect(mode, view, out);
            else out.set(rect);
          }
        },
        ActionMode.TYPE_FLOATING);
  }

  private static Intent processText() {
    return new Intent(Intent.ACTION_PROCESS_TEXT)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true);
  }

  private static void launch(Context c, Intent i) {
    try {
      c.startActivity(i);
    } catch (ActivityNotFoundException | SecurityException ignored) {
    }
  }
}
