package io.alex.listok;

import static io.alex.listok.Main.M;
import static io.alex.listok.Main.W;

import android.graphics.drawable.GradientDrawable;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

/** Recycles document rows and owns their PDF rendering and selection views. */
final class ReaderPages extends BaseAdapter {
  private final Main reader;
  private final ReaderDocument d;

  ReaderPages(Main reader, ReaderDocument document) {
    this.reader = reader;
    this.d = document;
  }

  public int getCount() {
    return d.count();
  }

  public Object getItem(int i) {
    return i;
  }

  public long getItemId(int i) {
    return i;
  }

  public boolean isEnabled(int i) {
    return true;
  }

  public boolean areAllItemsEnabled() {
    return true;
  }

  public int getViewTypeCount() {
    return 5;
  }

  public int getItemViewType(int i) {
    if (d.pdf != null) return d.simple ? 1 : 2;
    Rich.Block b = d.rows.get(i).block;
    if (b == null || d.simple) return 0;
    return b.grid != null ? 3 : b.image != null ? 4 : 0;
  }

  public View getView(int i, View v, ViewGroup parent) {
    int type = getItemViewType(i);
    if (type == 1) {
      ContentRow box = v == null ? new ContentRow(new Flow()) : (ContentRow) v;
      ((Flow) box.content()).load(d, i);
      return box;
    }
    if (type == 3) {
      TableLine t = v == null ? new TableLine() : (TableLine) v;
      t.bind(d, i, parent.getWidth());
      return t;
    }
    if (type == 4) {
      Rich.Block b = d.rows.get(i).block;
      ContentRow box = v == null ? new ContentRow(new Picture()) : (ContentRow) v;
      ((Picture) box.content()).bind(d, b.image, b.alt, parent.getWidth());
      return box;
    }
    if (d.pdf != null) {
      Sheet sh = v == null ? new Sheet() : (Sheet) v;
      sh.bind(d, i, Math.max(1, parent.getWidth()));
      return sh;
    }
    Book.Row r = d.rows.get(i);
    ContentRow box =
        v == null ? new ContentRow(reader.label("", 18, reader.readingInk, false)) : (ContentRow) v;
    TextView t = (TextView) box.content();
    t.setImportantForAccessibility(1);
    t.setAccessibilityHeading(r.head);
    t.setTypeface(Typeface.create(r.head ? "sans-serif-medium" : "sans-serif", 0));
    t.setTextSize((r.head ? 24 : 18) * d.zoom);
    t.setLineSpacing(0, 1.22f);
    Rich.Block b = d.simple ? null : r.block;
    int align = b == null ? 0 : b.align;
    t.setGravity(
        align == 1 ? Gravity.CENTER_HORIZONTAL : align == 2 ? Gravity.END : Gravity.START);
    t.setJustificationMode(align == 3 ? 1 : 0);
    t.setPadding(
        reader.dp(20 + (b == null ? 0 : Math.min(50, b.indent / 20))),
        reader.dp(r.head ? 20 : 9),
        reader.dp(20),
        reader.dp(9));
    t.setTextColor(reader.readingInk);
    reader.bindText(t, reader.paintText(r.text, i, 0, b, d.simple), r.links, 0, false);
    reader.documentSelection.bind(t, i, 0, r.text.length());
    reader.bringMatch(t, i, 0);
    return box;
  }

  class Flow extends LinearLayout {
    int page = -1;

    Flow() {
      super(reader);
      setOrientation(VERTICAL);
      setImportantForAccessibility(2);
      reader.pad(this, 20, 20);
      setMinimumHeight(reader.dp(120));
    }

    void load(ReaderDocument d, int n) {
      page = n;
      String saved = d.text.get(n);
      PdfPageStructure savedStructure = d.structures.get(n);
      if (saved != null && savedStructure != null) {
        show(d, n, saved, savedStructure);
        return;
      }
      removeAllViews();
      addView(
          reader.label(reader.getString(R.string.page_prefix) + (n + 1) + "…", 18 * d.zoom, reader.readingInk, false));
      if (!d.requested.add(n)) return;
      reader.io.execute(
          d.work,
          () -> {
            if (reader.doc != d) return;
            String s = "";
            PdfPageStructure sem = null;
            try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
              s = d.extract(pg);
              sem = PdfPageStructure.inspect(d, pg, s);
            } catch (Exception | OutOfMemoryError ignored) {
            }
            String result = s;
            PdfPageStructure structure = sem;
            reader.runOnUiThread(
                () -> {
                  if (reader.doc != d) return;
                  d.requested.remove(n);
                  if (!d.simple) return;
                  for (int k = 0; k < reader.list.getChildCount(); k++) {
                    View v = reader.list.getChildAt(k);
                    if (v instanceof ContentRow) v = ((ContentRow) v).content();
                    if (v instanceof Flow && ((Flow) v).page == n) ((Flow) v).show(d, n, result, structure);
                  }
                });
          });
    }

    void show(ReaderDocument d, int n, String s, PdfPageStructure sem) {
      if (sem != null && !sem.page.parts.isEmpty()) {
        reader.pdfPageViews.render(d, n, s, sem, this, 0, 0);
        if (reader.pending == n && reader.hit == n)
          post(
              () -> {
                if (reader.doc == d && page == n) {
                  View v = reader.focusTarget(this);
                  v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), reader.dp(50)), true);
                }
              });
      } else {
        removeAllViews();
        TextView t = reader.label("", 18 * d.zoom, reader.readingInk, false);
        t.setImportantForAccessibility(1);
        t.setLineSpacing(0, 1.22f);
        reader.pdfText(
            t,
            reader.paintText(
                s.isEmpty()
                    ? reader.getString(R.string.page_prefix) + (n + 1) + reader.getString(R.string.no_text)
                    : s,
                n,
                0,
                null,
                true),
            sem,
            0,
            false);
        reader.documentSelection.bind(t, n, 0, s.length());
        addView(t, M, W);
        reader.bringMatch(t, n, 0);
      }
      reader.extras(d, n, sem, this, 0, 0);
      if (reader.pending == n)
        post(
            () -> {
              if (reader.doc == d && page == n && d.simple) reader.focusRow(n);
            });
    }
  }

  class Picture extends ImageView {
    String key;

    Picture() {
      super(reader);
      setAdjustViewBounds(true);
      setScaleType(ScaleType.FIT_CENTER);
      reader.pad(this, 6, 6);
    }

    void bind(ReaderDocument d, String id, String alt, int width) {
      setContentDescription(
          alt == null || alt.trim().isEmpty()
              ? reader.getString(R.string.image)
              : reader.getString(R.string.image_prefix) + alt);
      setImportantForAccessibility(1);
      setMaxHeight(
          Math.max(
              reader.dp(120), (int) (getResources().getDisplayMetrics().heightPixels * .82f * d.zoom)));
      setMinimumHeight(reader.dp(48));
      key = id;
      setImageDrawable(null);
      byte[] data = d.images.get(id);
      if (data == null) {
        missing();
        return;
      }
      Bitmap cached = d.pictures.get(id);
      if (cached != null) {
        setImageBitmap(cached);
        return;
      }
      reader.io.execute(
          d.work,
          () -> {
            if (reader.doc != d || !id.equals(key)) return;
            Bitmap image = d.pictures.get(id);
            if (image == null)
              try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                opts.inJustDecodeBounds = false;
                opts.inSampleSize = 1;
                while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 1900)
                  opts.inSampleSize *= 2;
                image = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                if (image != null) d.pictures.put(id, image);
              } catch (Exception | OutOfMemoryError ignored) {
              }
            Bitmap result = image;
            reader.runOnUiThread(
                () -> {
                  if (reader.doc == d && id.equals(key)) {
                    if (result == null) missing();
                    else setImageBitmap(result);
                  }
                });
          });
    }

    void missing() {
      setImageResource(android.R.drawable.ic_menu_gallery);
      setContentDescription(getContentDescription() + reader.getString(R.string.bad_image));
    }
  }

  class TableLine extends HorizontalScrollView {
    LinearLayout strip;
    Rich.Grid grid;
    View target;
    boolean syncing;

    TableLine() {
      super(reader);
      strip = reader.box(true);
      strip.setGravity(Gravity.TOP);
      strip.setBackgroundColor(reader.customPalette ? reader.readingInk : reader.line);
      strip.setImportantForAccessibility(1);
      strip.setAccessibilityDelegate(
          new View.AccessibilityDelegate() {
            public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo info) {
              super.onInitializeAccessibilityNodeInfo(v, info);
              info.setClassName("android.widget.TableLayout");
              info.setCollectionInfo(
                  new AccessibilityNodeInfo.CollectionInfo.Builder()
                      .setRowCount(strip.getChildCount())
                      .setColumnCount(grid.cols)
                      .build());
            }
          });
      addView(strip);
      setFillViewport(true);
      setFocusable(false);
      setImportantForAccessibility(2);
    }

    void shiftTo(int x) {
      syncing = true;
      scrollTo(x, 0);
      syncing = false;
    }

    protected void onScrollChanged(int x, int y, int ox, int oy) {
      super.onScrollChanged(x, y, ox, oy);
      if (syncing || grid == null || reader.list == null || getWidth() == 0) return;
      grid.scroll = x;
      for (int i = 0; i < reader.list.getChildCount(); i++) {
        View v = reader.list.getChildAt(i);
        if (v instanceof TableLine && v != this && ((TableLine) v).grid == grid)
          ((TableLine) v).shiftTo(x);
      }
    }

    void bind(ReaderDocument d, int row, int width) {
      Book.Row r = d.rows.get(row);
      Rich.Block first = r.block;
      grid = first.grid;
      strip.removeAllViews();
      target = null;
      int cols = Math.max(1, grid.cols), full = Math.max(width, cols * reader.dp(108 * d.zoom)), sum = 0;
      if (grid.widths.size() == cols) for (int w : grid.widths) sum += w;
      for (Rich.Block b : first.tableRows) {
        int rowIndex = strip.getChildCount();
        LinearLayout tr = reader.box(false);
        tr.setGravity(Gravity.TOP);
        tr.setImportantForAccessibility(2);
        strip.addView(tr, M, W);
        for (Rich.Cell c : b.cells) {
          int cellWidth = full * c.span / cols;
          if (sum > 0) {
            int units = 0;
            for (int k = c.col; k < Math.min(cols, c.col + c.span); k++)
              units += grid.widths.get(k);
            cellWidth = Math.max(reader.dp(76), Math.round(full * (units / (float) sum)));
          }
          int color = reader.customPalette ? reader.readingBg : b.header ? reader.tint : b.tr % 2 == 0 ? reader.bg : reader.card;
          if (!reader.customPalette && !reader.night && c.bg >= 0) {
            int imported = 0xff000000 | c.bg;
            if (reader.contrast(reader.readingInk, imported) >= 4.5
                && reader.contrast(Main.LIGHT_LINK, imported) >= 4.5)
              color = imported;
          }
          LinearLayout group = reader.box(true);
          group.setImportantForAccessibility(2);
          group.setBackgroundColor(color);
          reader.pad(group, 10, 9);
          int end = Math.min(r.text.length(), c.at + c.len);
          String value = r.text.substring(Math.min(end, c.at), end);
          TextView t = reader.label("", 16 * d.zoom, reader.readingInk, b.header);
          t.setImportantForAccessibility(1);
          reader.bindText(
              t,
              value.isEmpty() ? "—" : reader.paintText(value, row, c.at, b, false, color),
              r.links,
              c.at,
              false);
          t.setMinHeight(reader.dp(30));
          t.setGravity(Gravity.CENTER_VERTICAL);
          t.setAccessibilityHeading(b.header);
          t.setAccessibilityDelegate(
              new View.AccessibilityDelegate() {
                public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo info) {
                  super.onInitializeAccessibilityNodeInfo(v, info);
                  info.setCollectionItemInfo(
                      new AccessibilityNodeInfo.CollectionItemInfo.Builder()
                          .setRowIndex(rowIndex)
                          .setRowSpan(1)
                          .setColumnIndex(c.col)
                          .setColumnSpan(c.span)
                          .setHeading(b.header)
                          .build());
                }
              });
          reader.documentSelection.bind(t, row, c.at, value.length());
          if (c.image != null) {
            Picture pic = new Picture();
            pic.bind(d, c.image, c.alt, cellWidth);
            group.addView(pic, M, W);
          }
          group.addView(t, M, W);
          LinearLayout.LayoutParams lp =
              new LinearLayout.LayoutParams(Math.max(reader.dp(42), cellWidth - 1), M);
          lp.rightMargin = 1;
          lp.bottomMargin = 1;
          tr.addView(group, lp);
          if (target == null || reader.hit == row && reader.which >= c.at && reader.which < end) target = t;
        }
      }
      post(
          () -> {
            if (reader.doc == d && isAttachedToWindow()) {
              shiftTo(grid.scroll);
              if (reader.hit == row && target != null)
                target.requestRectangleOnScreen(new Rect(0, 0, target.getWidth(), reader.dp(44)), true);
            }
          });
    }
  }

  // Keep adapter item metadata away from semantic paragraph and image nodes.
  class ContentRow extends FrameLayout {
    ContentRow(View child) {
      super(reader);
      setImportantForAccessibility(2);
      addView(child, M, W);
    }

    View content() {
      return getChildAt(0);
    }
  }

  class Sheet extends FrameLayout {
    FrameLayout overlay;
    PdfLinks linkMap;
    TextView layer;
    ImageView image;
    TextView badge;
    int row = -1, width, height;
    float z;
    volatile int version;
    boolean done;
    int pdfWidth = 1, pdfHeight = 1;
    PdfSelection.Range range;
    ActionMode rangeMenu;
    int selectionVersion;
    boolean rangeBusy;
    Point queuedPoint;
    boolean queuedStart;

    Matrix pageMatrix() {
      Matrix m = new Matrix();
      m.setScale(width / (float) pdfWidth, height / (float) pdfHeight);
      m.postTranslate(image.getTranslationX(), 0);
      return m;
    }

    Point pdfPoint(float x, float y) {
      return new Point(
          Math.min(
              pdfWidth - 1,
              Math.max(0, Math.round((x - image.getTranslationX()) * pdfWidth / width))),
          Math.min(pdfHeight - 1, Math.max(0, Math.round(y * pdfHeight / height))));
    }

    Rect rangeRect() {
      RectF rect = new RectF();
      if (range == null) return new Rect();
      for (RectF bound : range.bounds) rect.union(bound);
      pageMatrix().mapRect(rect);
      Rect result = new Rect();
      rect.roundOut(result);
      return result;
    }

    void beginRange(float x, float y) {
      if (reader.list.selectedSheet != null) reader.list.selectedSheet.endRange();
      Main.ReaderList host = reader.list;
      host.selectedSheet = this;
      ReaderDocument d = reader.doc;
      Point point = pdfPoint(x, y);
      int n = row, token = ++selectionVersion;
      reader.io.execute(
          d.work,
          () -> {
            PdfSelection.Range found = null;
            if (reader.doc == d && d.pdf != null) {
              try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
                found = PdfSelection.initial(pg, point);
              } catch (Exception ignored) {
              }
            }
            PdfSelection.Range result = found;
            reader.runOnUiThread(
                () -> {
                  if (reader.doc != d
                      || reader.list != host
                      || token != selectionVersion
                      || host.selectedSheet != this
                      || row != n
                      || !isAttachedToWindow()) return;
                  if (result == null) {
                    endRange();
                    return;
                  }
                  range = result;
                  performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                  invalidate();
                  rangeMenu =
                      PdfSelection.menu(
                          this,
                          () -> range,
                          this::rangeRect,
                          this::clearRange,
                          reader.getString(R.string.share));
                });
          });
    }

    void updateRange(float x, float y, boolean start) {
      if (range == null) return;
      queuedPoint = pdfPoint(x, y - reader.dp(7));
      queuedStart = start;
      readRange();
    }

    void readRange() {
      if (rangeBusy || queuedPoint == null || range == null) return;
      Point point = queuedPoint;
      boolean start = queuedStart;
      queuedPoint = null;
      rangeBusy = true;
      ReaderDocument d = reader.doc;
      int n = row, token = selectionVersion;
      PdfSelection.Range before = range;
      reader.io.execute(
          d.work,
          () -> {
            PdfSelection.Range found = null;
            if (d == reader.doc && d.pdf != null) {
              try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
                found = PdfSelection.move(pg, before, start, point);
              } catch (Exception ignored) {
              }
            }
            PdfSelection.Range result = found;
            reader.runOnUiThread(
                () -> {
                  rangeBusy = false;
                  if (token != selectionVersion || row != n || reader.doc != d || range == null) return;
                  if (result != null) {
                    range = result;
                    invalidate();
                    if (rangeMenu != null) rangeMenu.invalidateContentRect();
                  }
                  readRange();
                });
          });
    }

    void endRange() {
      ActionMode menu = rangeMenu;
      clearRange();
      if (menu != null) menu.finish();
    }

    void clearRange() {
      rangeMenu = null;
      range = null;
      queuedPoint = null;
      selectionVersion++;
      if (reader.list != null && reader.list.selectedSheet == this) {
        reader.list.selectedSheet = null;
        reader.list.selectionHandle = -1;
      }
      invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
      super.dispatchDraw(canvas);
      if (range != null) PdfSelection.draw(canvas, this, range, pageMatrix(), reader.accent);
    }

    @Override
    protected void onDetachedFromWindow() {
      endRange();
      super.onDetachedFromWindow();
    }

    // Real PDF reader.hit testing uses the annotation rectangles, never approximate text bounds.
    public boolean onInterceptTouchEvent(MotionEvent event) {
      return true;
    }

    Sheet() {
      super(reader);
      setLayoutParams(new AbsListView.LayoutParams(M, W));
      setBackgroundColor(Color.TRANSPARENT);
      image = new ImageView(reader);
      image.setBackgroundColor(Color.WHITE);
      image.setImportantForAccessibility(2);
      image.setScaleType(ImageView.ScaleType.FIT_XY);
      addView(image);
      layer = reader.label("", 10, Color.TRANSPARENT, false);
      layer.setImportantForAccessibility(1);
      layer.setIncludeFontPadding(false);
      layer.setSingleLine(false);
      addView(layer);
      overlay = new FrameLayout(reader);
      overlay.setImportantForAccessibility(2);
      addView(overlay);
      badge = reader.label("", 12, reader.muted, true);
      GradientDrawable badgeShape = reader.round(reader.card, 9);
      if (!reader.night) badgeShape.setStroke(reader.dp(1), Main.LIGHT_CONTROL_OUTLINE);
      badge.setBackground(badgeShape);
      reader.pad(badge, 7, 3);
      badge.setImportantForAccessibility(2);
      FrameLayout.LayoutParams lp =
          new FrameLayout.LayoutParams(W, W, Gravity.RIGHT | Gravity.TOP);
      lp.setMargins(0, 0, reader.dp(9), reader.dp(6));
      addView(badge, lp);
    }

    void shift() {
      if (reader.list != null) {
        float side = Math.max(0, (reader.list.getWidth() - width) / 2f);
        float tx = side - Math.min(reader.list.pan, Math.max(0, width - reader.list.getWidth()));
        image.setTranslationX(tx);
        layer.setTranslationX(tx);
        overlay.setTranslationX(tx);
        badge.setTranslationX(-side);
      }
    }

    void resize(int h) {
      height = h;
      image.setLayoutParams(new FrameLayout.LayoutParams(width, h));
      layer.setLayoutParams(new FrameLayout.LayoutParams(width, h));
      overlay.setLayoutParams(new FrameLayout.LayoutParams(width, h));
      // The row wraps the measured badge below the page, including any larger or wrapped text.
      FrameLayout.LayoutParams footer = (FrameLayout.LayoutParams) badge.getLayoutParams();
      footer.topMargin = h + reader.dp(4);
      badge.setLayoutParams(footer);
      shift();
    }

    int lastHit = -1;
    String lastTerm = "";

    void bind(ReaderDocument d, int n, int w) {
      int wide = Math.round(w * d.zoom), sel = n == reader.hit ? reader.which : -1;
      if (row == n && wide == width && lastHit == sel && lastTerm.equals(reader.term)) {
        shift();
        return;
      }
      endRange();
      int token = ++version;
      int old = row;
      row = n;
      width = wide;
      lastHit = sel;
      lastTerm = reader.term;
      z = d.zoom;
      done = false;
      badge.setText("" + (n + 1));
      if (old != n) {
        image.setImageDrawable(null);
        linkMap = null;
        layer.setText("");
        overlay.removeAllViews();
        layer.setVisibility(VISIBLE);
      }
      resize(reader.pageHeight(wide, d.ratios[n]));
      if (w < 2) {
        row = -1;
        post(
            () -> {
              if (reader.doc == d) reader.adapter.notifyDataSetChanged();
            });
        return;
      }
      String query = sel >= 0 ? reader.term : "";
      reader.io.execute(
          d.work,
          () -> {
            if (reader.doc != d || token != version || !d.paper()) return;
            Bitmap unpublished = null;
            try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
              float ratio = DocumentLoader.ratio(pg);
              int pw = pg.getWidth(), ph = pg.getHeight();
              int high = reader.pageHeight(wide, ratio);
              float k =
                  Math.min(
                      Math.min(1f, 4096f / Math.max(wide, high)),
                      (float) Math.sqrt(4200000d / (wide * (double) high)));
              int bw = Math.max(1, (int) (wide * k)), bh = Math.max(1, (int) (high * k));
              Bitmap bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
              unpublished = bm;
              bm.eraseColor(Color.WHITE);
              pg.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
              if (reader.doc != d || token != version) return;
              String text;
              try {
                text = d.extract(pg);
              } catch (Exception ex) {
                text = "";
              }
              float scroll = 0, x = 0;
              if (!query.isEmpty()) {
                try {
                  Canvas cv = new Canvas(bm);
                  cv.scale(bw / (float) pg.getWidth(), bh / (float) pg.getHeight());
                  Paint paint = new Paint();
                  int best = Integer.MAX_VALUE;
                  for (android.graphics.pdf.models.PageMatchBounds match : pg.searchText(query)) {
                    int dist = Math.abs(match.getTextStartIndex() - sel);
                    paint.setColor(dist == 0 ? 0x99ffac19 : 0x66ffe361);
                    for (RectF bounds : match.getBounds()) {
                      cv.drawRect(bounds, paint);
                      if (dist < best) {
                        best = dist;
                        scroll = bounds.top / pg.getHeight();
                        x = bounds.left / pg.getWidth();
                      }
                    }
                  }
                } catch (Exception ignored) {
                }
              }
              PdfPageStructure sem = PdfPageStructure.inspect(d, pg, text);
              if (reader.doc != d || token != version) return;
              String result = text;
              float target = scroll, tx = x;
              reader.runOnUiThread(
                  () -> {
                    if (reader.doc != d || token != version) {
                      bm.recycle();
                      return;
                    }
                    d.ratios[n] = ratio;
                    if (height != high) resize(high);
                    image.setImageBitmap(bm);
                    pdfWidth = pw;
                    pdfHeight = ph;
                    done = true;
                    String value =
                        result.isEmpty()
                            ? reader.getString(R.string.page_prefix) + (n + 1) + reader.getString(R.string.scan)
                            : result;
                    String[] lines = value.split("\n");
                    int longest = 1;
                    for (String l : lines) longest = Math.max(longest, l.length());
                    float step = Math.min(3000, high / (float) Math.max(lines.length, 1));
                    layer.setTextSize(
                        0, Math.max(1, Math.min(step * .72f, wide / (float) longest)));
                    layer.setLineSpacing(
                        Math.max(0, step - layer.getLineHeight() + layer.getLineSpacingExtra()), 1);
                    linkMap = sem.urls;
                    reader.pdfText(layer, value, sem, 0, true);
                    reader.pdfPageViews.render(d, n, result, sem, overlay, wide, high);
                    layer.setVisibility(overlay.getChildCount() > 0 ? INVISIBLE : VISIBLE);
                    reader.extras(d, n, sem, overlay, wide, high);
                    if (result.isEmpty() && overlay.getChildCount() == 0)
                      badge.setText((n + 1) + reader.getString(R.string.no_text_badge));
                    if (reader.pending == n && sel >= 0 && d.paper()) {
                      reader.list.pan =
                          Math.max(0, Math.min(width - reader.list.getWidth(), tx * width - reader.dp(24)));
                      shift();
                      reader.list.setSelectionFromTop(n, Math.min(0, reader.dp(68) - (int) (target * high)));
                    }
                    post(
                        () -> {
                          if (reader.doc == d && token == version && d.paper()) reader.focusRow(n);
                        });
                  });
              unpublished = null;
            } catch (Exception | OutOfMemoryError e) {
              reader.runOnUiThread(
                  () -> {
                    if (reader.doc == d && version == token) {
                      reader.issue(d, reader.getString(R.string.rendering) + (n + 1), e);
                      badge.setText(reader.getString(R.string.page_error) + (n + 1));
                      layer.setText(reader.getString(R.string.render_failed) + (n + 1));
                    }
                  });
            } finally {
              if (unpublished != null) unpublished.recycle();
            }
          });
    }
  }
}
