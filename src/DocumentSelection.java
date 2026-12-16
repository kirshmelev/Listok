package io.alex.listok;

import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.graphics.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.text.BreakIterator;
import java.util.*;

/** One selection over a native, virtualized reader, not over an individual TextView. */
final class DocumentSelection {
  private static final int SHARE = 2, MAX_TRANSFER = 200_000;
  private final Main reader;
  private DocumentRange range;
  private ActionMode menu;
  private int edge = -1;
  private float dragX, dragY;
  private boolean scrollQueued;

  DocumentSelection(Main reader) {
    this.reader = reader;
  }

  static final class Piece {
    final int local, source, length;

    Piece(int local, int source, int length) {
      this.local = local;
      this.source = source;
      this.length = length;
    }
  }

  private static final class Binding {
    final int block;
    final List<Piece> pieces;
    float x, y;
    long pressedAt;

    Binding(int block, List<Piece> pieces) {
      this.block = block;
      this.pieces = pieces;
    }

    DocumentRange.Point point(int offset) {
      Piece best = pieces.get(0);
      for (Piece piece : pieces) {
        if (offset >= piece.local) best = piece;
        if (offset <= piece.local + piece.length) break;
      }
      return new DocumentRange.Point(block,
          best.source + Math.max(0, Math.min(best.length, offset - best.local)));
    }

    int local(DocumentRange.Point point) {
      if (point.block != block) return -1;
      for (Piece p : pieces)
        if (point.offset >= p.source && point.offset <= p.source + p.length)
          return p.local + point.offset - p.source;
      if (point.offset == Integer.MAX_VALUE) {
        Piece last = pieces.get(pieces.size() - 1);
        return last.local + last.length;
      }
      return -1;
    }
  }

  void bind(TextView text, int block, int source, int length) {
    if (length > 0) bind(text, block, List.of(new Piece(0, source, length)));
    else if (text.getTag(R.id.document_selection_binding) != null) {
      text.setTag(R.id.document_selection_binding, null);
      text.setOnTouchListener(null);
      text.setOnLongClickListener(null);
      View.AccessibilityDelegate previous = text.getAccessibilityDelegate();
      if (previous instanceof TextActions)
        text.setAccessibilityDelegate(((TextActions) previous).previous);
    }
  }

  void bind(TextView text, int block, List<Piece> pieces) {
    if (pieces.isEmpty()) return;
    Binding binding = new Binding(block, pieces);
    text.setTag(R.id.document_selection_binding, binding);
    text.setOnTouchListener((v, event) -> {
      if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
        binding.x = event.getX();
        binding.y = event.getY();
        binding.pressedAt = SystemClock.uptimeMillis();
      }
      return false;
    });
    text.setOnLongClickListener(v -> {
      if (!available() || text.getLayout() == null) return false;
      int offset = SystemClock.uptimeMillis() - binding.pressedAt < 1400
          ? text.getOffsetForPosition(binding.x, binding.y) : 0;
      selectWord(text, binding, offset);
      return true;
    });
    View.AccessibilityDelegate previous = text.getAccessibilityDelegate();
    if (previous instanceof TextActions) previous = ((TextActions) previous).previous;
    text.setAccessibilityDelegate(new TextActions(previous));
  }

  private final class TextActions extends View.AccessibilityDelegate {
    final View.AccessibilityDelegate previous;

    TextActions(View.AccessibilityDelegate previous) {
      this.previous = previous;
    }

    public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
      if (previous == null) super.onInitializeAccessibilityNodeInfo(view, info);
      else previous.onInitializeAccessibilityNodeInfo(view, info);
      if (available()) {
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.document_select_all, reader.getString(android.R.string.selectAll)));
        if (range != null) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.document_copy_selection, reader.getString(android.R.string.copy)));
      }
    }

    public boolean performAccessibilityAction(View view, int action, Bundle args) {
      if (available() && action == R.id.document_select_all) {
        selectAll();
        return true;
      }
      if (range != null && action == R.id.document_copy_selection) {
        transfer(android.R.id.copy, null);
        return true;
      }
      return previous == null ? super.performAccessibilityAction(view, action, args)
          : previous.performAccessibilityAction(view, action, args);
    }
  }

  private boolean available() {
    return reader.doc != null && reader.list != null && !reader.doc.paper();
  }

  boolean isActive() {
    return range != null;
  }

  private void selectWord(TextView view, Binding binding, int offset) {
    String value = view.getText().toString();
    if (value.isEmpty()) return;
    int at = Math.max(0, Math.min(value.length() - 1, offset));
    BreakIterator words = BreakIterator.getWordInstance();
    words.setText(value);
    int end = words.following(at);
    if (end == BreakIterator.DONE) end = value.length();
    int start = words.preceding(end);
    if (start == BreakIterator.DONE) start = at;
    boolean wasActive = range != null;
    range = new DocumentRange(binding.point(start), binding.point(end));
    refresh(true);
    if (!wasActive) notifyActionsChanged();
  }

  void selectAll() {
    if (!available()) return;
    boolean wasActive = range != null;
    range = DocumentRange.all(reader.doc.count());
    refresh(true);
    if (!wasActive && range != null) notifyActionsChanged();
    reader.say(reader.getString(R.string.document_all_selected));
  }

  private void refresh(boolean ensureMenu) {
    if (!available()) return;
    reader.list.invalidate();
    if (ensureMenu && range != null && menu == null) openMenu();
    if (menu != null) menu.invalidateContentRect();
  }

  private void notifyActionsChanged() {
    if (reader.list == null) return;
    AccessibilityEvent changed = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    reader.list.onInitializeAccessibilityEvent(changed);
    changed.setContentChangeTypes(AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE);
    reader.list.sendAccessibilityEventUnchecked(changed);
  }

  void stop() {
    boolean wasActive = range != null;
    ActionMode old = menu;
    menu = null;
    range = null;
    edge = -1;
    if (old != null) old.finish();
    if (reader.list != null) reader.list.invalidate();
    if (wasActive) notifyActionsChanged();
  }

  boolean keyboard(KeyEvent event) {
    if (!available() || reader.searching || !event.isCtrlPressed()) return false;
    if (event.getKeyCode() == KeyEvent.KEYCODE_A) {
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) selectAll();
      return true;
    }
    if (event.getKeyCode() == KeyEvent.KEYCODE_C && range != null) {
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
        transfer(android.R.id.copy, null);
      return true;
    }
    return false;
  }

  private void openMenu() {
    menu = reader.list.startActionMode(new ActionMode.Callback2() {
      final Map<Integer, Intent> external = new LinkedHashMap<>();

      public boolean onCreateActionMode(ActionMode mode, Menu items) {
        items.add(0, android.R.id.copy, 0, android.R.string.copy)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        items.add(0, android.R.id.selectAll, 1, android.R.string.selectAll)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        items.add(0, SHARE, 2, R.string.share).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        Intent process = new Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true);
        Set<ComponentName> seen = new HashSet<>();
        for (ResolveInfo resolved : reader.getPackageManager().queryIntentActivities(process, 0)) {
          ActivityInfo info = resolved.activityInfo;
          if (info == null || !info.exported || (info.permission != null
              && reader.checkSelfPermission(info.permission) != android.content.pm.PackageManager.PERMISSION_GRANTED))
            continue;
          ComponentName component = new ComponentName(info.packageName, info.name);
          if (!seen.add(component)) continue;
          int id = 100 + external.size();
          external.put(id, new Intent(process).setComponent(component));
          items.add(0, id, id, resolved.loadLabel(reader.getPackageManager()))
              .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        }
        return true;
      }

      public boolean onPrepareActionMode(ActionMode mode, Menu items) {
        return false;
      }

      public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.selectAll) selectAll();
        else if (id == android.R.id.copy || id == SHARE || external.containsKey(id))
          transfer(id, external.get(id));
        else return false;
        return true;
      }

      public void onDestroyActionMode(ActionMode mode) {
        if (menu == mode) {
          menu = null;
          stop();
        }
      }

      public void onGetContentRect(ActionMode mode, View view, Rect out) {
        if (range != null) {
          PointF marker = findMarker(range.focus);
          if (marker == null) marker = findMarker(range.anchor);
          if (marker != null) {
            int x = (int) marker.x, y = (int) marker.y;
            out.set(x - 1, y - reader.dp(28), x + 1, y + reader.dp(18));
            return;
          }
        }
        out.set(0, 0, view.getWidth(), reader.dp(36));
      }
    }, ActionMode.TYPE_FLOATING);
  }

  private void transfer(int action, Intent external) {
    if (!available() || range == null) return;
    ReaderDocument d = reader.doc;
    DocumentRange selected = range;
    reader.io.execute(d.work, () -> {
      String value = null;
      int error = R.string.read_failed;
      try {
        value = selected.copy(block -> {
          if (reader.doc != d) throw new InterruptedException();
          return d.pdf == null ? d.rows.get(block).text : d.extract(block);
        }, MAX_TRANSFER);
      } catch (DocumentRange.TextTooLarge tooLarge) {
        error = R.string.document_selection_too_large;
      } catch (Exception | OutOfMemoryError ignored) {
      }
      String result = value;
      int failure = error;
      reader.runOnUiThread(() -> {
        if (reader.doc != d || range != selected) return;
        if (result == null || result.isEmpty()) {
          reader.say(reader.getString(failure));
          reader.toast(reader.getString(failure));
          return;
        }
        try {
          if (action == android.R.id.copy) {
            ClipboardManager clipboard = reader.getSystemService(ClipboardManager.class);
            if (clipboard == null) return;
            clipboard.setPrimaryClip(ClipData.newPlainText("", result));
            reader.say(reader.getString(R.string.copied));
          } else if (action == SHARE) {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, result);
            reader.startActivity(Intent.createChooser(send, reader.getString(R.string.share)));
          } else if (external != null) {
            reader.startActivity(new Intent(external).putExtra(Intent.EXTRA_PROCESS_TEXT, result));
          }
          stop();
        } catch (RuntimeException unavailable) {
          reader.toast(reader.getString(R.string.read_failed));
        }
      });
    });
  }

  private interface VisibleText {
    void visit(TextView view, Binding binding, int x, int y, Rect visible);
  }

  private void visible(VisibleText visitor) {
    if (!available()) return;
    int[] origin = new int[2];
    reader.list.getLocationInWindow(origin);
    for (int i = 0; i < reader.list.getChildCount(); i++)
      visible(reader.list.getChildAt(i), origin, visitor);
  }

  private void visible(View view, int[] origin, VisibleText visitor) {
    if (view.getVisibility() != View.VISIBLE) return;
    if (view instanceof ViewGroup) {
      ViewGroup children = (ViewGroup) view;
      for (int i = 0; i < children.getChildCount(); i++) visible(children.getChildAt(i), origin, visitor);
    } else if (view instanceof TextView && view.getTag(R.id.document_selection_binding) instanceof Binding) {
      TextView text = (TextView) view;
      Rect clip = new Rect();
      if (text.getLayout() == null || !text.getLocalVisibleRect(clip)) return;
      int[] xy = new int[2];
      text.getLocationInWindow(xy);
      int x = xy[0] - origin[0], y = xy[1] - origin[1];
      clip.offset(x, y);
      visitor.visit(text, (Binding) view.getTag(R.id.document_selection_binding), x, y, clip);
    }
  }

  void draw(Canvas canvas) {
    if (range == null) return;
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setColor(reader.accent);
    paint.setAlpha(70);
    visible((view, bind, x, y, clip) -> {
      int max = view.getText().length();
      int a = range.startOffset(bind.block, Integer.MAX_VALUE);
      int b = range.endOffset(bind.block, Integer.MAX_VALUE);
      if (a >= b) return;
      Path path = new Path();
      Layout layout = view.getLayout();
      int saved = canvas.save();
      canvas.clipRect(clip);
      canvas.translate(x + view.getTotalPaddingLeft() - view.getScrollX(),
          y + view.getTotalPaddingTop() - view.getScrollY());
      for (Piece p : bind.pieces) {
        int from = Math.min(max, p.local + Math.min(p.length, Math.max(0, a - p.source)));
        int to = Math.min(max, p.local + Math.min(p.length, b - p.source));
        if (from >= to) continue;
        layout.getSelectionPath(from, to, path);
        canvas.drawPath(path, paint);
      }
      canvas.restoreToCount(saved);
    });
    paint.setAlpha(255);
    for (DocumentRange.Point point : List.of(range.anchor, range.focus)) {
      PointF marker = findMarker(point);
      if (marker != null) canvas.drawCircle(marker.x, marker.y + reader.dp(7), reader.dp(8), paint);
    }
  }

  private PointF findMarker(DocumentRange.Point point) {
    PointF[] result = {null};
    visible((view, bind, x, y, clip) -> {
      int i = bind.local(point);
      if (i < 0 || i > view.getText().length()) return;
      Layout layout = view.getLayout();
      float px = x + view.getTotalPaddingLeft() - view.getScrollX() + layout.getPrimaryHorizontal(i);
      float py = y + view.getTotalPaddingTop() - view.getScrollY()
          + layout.getLineBottom(layout.getLineForOffset(i));
      if (px >= clip.left && px <= clip.right && py >= clip.top && py <= clip.bottom)
        result[0] = new PointF(px, py);
    });
    return result[0];
  }

  private float distance(PointF marker, float x, float y) {
    return marker == null ? Float.MAX_VALUE
        : (float) Math.hypot(x - marker.x, y - marker.y - reader.dp(7));
  }

  boolean touch(MotionEvent event) {
    if (range == null || !available()) return false;
    float x = event.getX(), y = event.getY();
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN) {
      float a = distance(findMarker(range.anchor), x, y);
      float b = distance(findMarker(range.focus), x, y);
      if (Math.min(a, b) <= reader.dp(24)) {
        edge = a < b ? 0 : 1;
        if (menu != null) menu.hide(400);
        return true;
      }
      stop();
      return false;
    }
    if (edge < 0) return false;
    if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
      dragX = x;
      dragY = y;
      updateDrag();
      if (action == MotionEvent.ACTION_MOVE && !scrollQueued) {
        scrollQueued = true;
        reader.list.postOnAnimation(scrolling);
      }
    }
    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
        || action == MotionEvent.ACTION_POINTER_DOWN) edge = -1;
    return true;
  }

  private final Runnable scrolling = new Runnable() {
    public void run() {
      scrollQueued = false;
      if (!available() || range == null || edge < 0) return;
      int band = reader.dp(35), height = reader.list.getHeight();
      int dir = dragY < band ? -1 : dragY > height - band ? 1 : 0;
      if (dir == 0 || !reader.list.canScrollVertically(dir)) return;
      reader.list.scrollListBy(dir * reader.dp(12));
      updateDrag();
      scrollQueued = true;
      reader.list.postOnAnimation(this);
    }
  };

  private void updateDrag() {
    float[] distance = {Float.MAX_VALUE};
    DocumentRange.Point[] found = {null};
    visible((view, bind, x, y, clip) -> {
      float cx = Math.max(clip.left, Math.min(clip.right - 1, dragX));
      float cy = Math.max(clip.top, Math.min(clip.bottom - 1, dragY - reader.dp(7)));
      float dx = dragX - cx, dy = dragY - reader.dp(7) - cy;
      float score = dx * dx + dy * dy;
      if (score >= distance[0]) return;
      distance[0] = score;
      found[0] = bind.point(view.getOffsetForPosition(cx - x, cy - y));
    });
    if (found[0] == null) return;
    range = edge == 0 ? new DocumentRange(found[0], range.focus)
        : new DocumentRange(range.anchor, found[0]);
    refresh(false);
  }
}
