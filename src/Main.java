package io.alex.listok;

import android.app.*;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.graphics.pdf.*;
import android.graphics.pdf.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.text.format.Formatter;
import android.text.style.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class Main extends Activity {
  static final int M = -1, W = -2;
  static final int HISTORY_LIMIT = 256, STORAGE_SETTINGS = 43;
  CheckBox storageHistory;
  boolean storageIntro, storageSettingsPending;
  final ExecutorService io = Executors.newSingleThreadExecutor();
  final ExecutorService checks = Executors.newSingleThreadExecutor();
  SharedPreferences prefs;
  LinearLayout root, bar, bottom;
  TextView number, caption;
  ReaderList list;
  Pages adapter;
  EditText field;
  boolean oled, night, searching;
  int bg, card, ink, muted, accent, tint, onAccent, line;

  int dp(float n) {
    return Math.round(getResources().getDisplayMetrics().density * n);
  }

  int col(String s) {
    return Color.parseColor("#" + s);
  }

  int color(String day, String dark) {
    return col(night ? dark : day);
  }

  LinearLayout box(boolean vertical) {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(vertical ? 1 : 0);
    l.setGravity(vertical ? Gravity.START : Gravity.CENTER_VERTICAL);
    return l;
  }

  TextView label(String t, float size, int c, boolean bold) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextSize(size);
    v.setTextColor(c);
    if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return v;
  }

  void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  void flex(LinearLayout parent, View child) {
    parent.addView(child, new LinearLayout.LayoutParams(0, W, 1));
  }

  void fill(LinearLayout parent, View child) {
    parent.addView(child, new LinearLayout.LayoutParams(M, 0, 1));
  }

  GradientDrawable round(int c, int r) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(c);
    d.setCornerRadius(dp(r));
    return d;
  }

  void action(View v, int c, int r, Runnable run) {
    v.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(color("30006055", "40C8FFED")),
            round(c, r),
            round(Color.WHITE, r)));
    v.setFocusable(true);
    v.setOnClickListener(x -> run.run());
    v.setOnFocusChangeListener(
        (x, f) -> {
          GradientDrawable a = round(0, r);
          a.setStroke(dp(2), accent);
          x.setForeground(f ? a : null);
        });
    v.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          public void onInitializeAccessibilityNodeInfo(View x, AccessibilityNodeInfo n) {
            super.onInitializeAccessibilityNodeInfo(x, n);
            n.setClassName("android.widget.Button");
          }
        });
  }

  TextView button(String title, Runnable run) {
    TextView v = label(title, 16, onAccent, true);
    action(v, accent, 28, run);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(54));
    pad(v, 20, 12);
    return v;
  }

  class Glyph extends View {
    String key;
    Paint p = new Paint(1);

    Glyph(String k, String desc, Runnable run) {
      super(Main.this);
      key = k;
      setContentDescription(desc);
      action(this, 0, 24, run);
      setWillNotDraw(false);
    }

    protected void onMeasure(int x, int y) {
      setMeasuredDimension(dp(48), dp(48));
    }

    protected void onDraw(Canvas c) {
      c.scale(getWidth() / 24f, getHeight() / 24f);
      c.translate(6, 6);
      c.scale(.5f, .5f);
      p.setColor(ink);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(2);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
      if (key.equals("menu")) {
        p.setStyle(Paint.Style.FILL);
        for (int y = 5; y < 21; y += 7) c.drawCircle(12, y, 1.8f, p);
      } else if (key.equals("find")) {
        c.drawCircle(10, 10, 7, p);
        c.drawLine(15, 15, 21, 21, p);
      } else if (key.equals("close")) {
        c.drawLine(5, 5, 19, 19, p);
        c.drawLine(19, 5, 5, 19, p);
      } else if (key.equals("+") || key.equals("-")) {
        c.drawLine(4, 12, 20, 12, p);
        if (key.equals("+")) c.drawLine(12, 4, 12, 20, p);
      } else {
        if (key.equals("next")) c.rotate(180, 12, 12);
        if (key.equals("back")) {
          c.drawLine(4, 12, 20, 12, p);
          c.translate(-4, 0);
        }
        c.drawLine(15, 5, 8, 12, p);
        c.drawLine(8, 12, 15, 19, p);
      }
    }
  }

  void icon(LinearLayout l, String key, String title, Runnable r) {
    l.addView(new Glyph(key, title, r));
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  static final String SUPPORT = "support@kirshmelev.ru";

  String versionName() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (Exception ignored) {
      return "2.1.1";
    }
  }

  String formatName(Doc d) {
    if (d == null
        || d.ext == null
        || !d.ext.matches("pdf|docx?|epub|fb2|xml|zip|odt|x?html?|txt|md|markdown|rtf"))
      return getString(R.string.undefined_format);
    return d.ext.equals("zip") ? "FB2.ZIP" : d.ext.toUpperCase(Locale.ROOT);
  }

  void issue(Doc d, String stage, Throwable e) {
    String detail = stage + " · " + formatName(d);
    if (e != null) {
      detail += " · " + e.getClass().getSimpleName();
      for (StackTraceElement f : e.getStackTrace())
        if (f.getClassName().startsWith("io.alex.listok.")) {
          detail +=
              " · "
                  + f.getClassName().substring("io.alex.listok.".length())
                  + "."
                  + f.getMethodName()
                  + " ("
                  + f.getLineNumber()
                  + ")";
          break;
        }
    }
    prefs.edit().putString("error", detail).putString("errorVersion", versionName()).apply();
  }

  String knownError(Throwable e) {
    switch (String.valueOf(e.getMessage())) {
      case "bad_format":
        return getString(R.string.bad_format);
      case "too_large":
        return getString(R.string.too_large);
      case "no_content":
        return getString(R.string.no_content);
      case "password":
        return getString(R.string.password);
      default:
        return null;
    }
  }

  void about() {
    LinearLayout body = box(true);
    pad(body, 22, 12);
    body.addView(label(getString(R.string.about_text), 16, ink, false), M, W);
    aboutAction(
        body,
        R.string.privacy,
        () -> msg(getString(R.string.privacy), getString(R.string.privacy_text)));
    aboutAction(body, R.string.author, () -> openExternal("https://kirshmelev.ru/"));
    aboutAction(body, R.string.feedback, () -> feedback());
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.addView(body);
    new AlertDialog.Builder(this)
        .setTitle(getString(R.string.about_title) + versionName())
        .setView(scroll)
        .setPositiveButton(getString(R.string.close), null)
        .show();
  }

  void aboutAction(LinearLayout body, int title, Runnable run) {
    TextView control = label(getString(title), 14, onAccent, true);
    action(control, accent, 20, run);
    control.setOnFocusChangeListener(
        (v, focused) -> {
          GradientDrawable stroke = round(Color.TRANSPARENT, 20);
          stroke.setStroke(dp(2), ink);
          v.setForeground(focused ? stroke : null);
        });
    control.setGravity(Gravity.CENTER);
    control.setMinHeight(dp(48));
    pad(control, 16, 8);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(W, W);
    params.topMargin = dp(8);
    params.gravity = Gravity.START;
    body.addView(control, params);
  }

  void feedback() {
    String version = versionName();
    String subject =
        getString(R.string.subject_prefix) + version + getString(R.string.subject_suffix);
    String error = prefs.getString("error", "");
    String body =
        getString(R.string.template)
            + version
            + "\nAndroid "
            + Build.VERSION.RELEASE
            + " (API "
            + Build.VERSION.SDK_INT
            + ")"
            + getString(R.string.device)
            + Build.MANUFACTURER
            + " "
            + Build.MODEL
            + getString(R.string.font_scale)
            + Math.round(getResources().getConfiguration().fontScale * 100)
            + "%"
            + getString(R.string.theme_info)
            + (oled
                ? "AMOLED"
                : night ? getString(R.string.dark_info) : getString(R.string.light_info))
            + getString(R.string.last_format)
            + prefs.getString("lastFormat", getString(R.string.no_data))
            + getString(R.string.last_error)
            + (error.isEmpty()
                ? getString(R.string.no_error)
                : error + getString(R.string.version) + prefs.getString("errorVersion", ""))
            + "\n";
    Uri uri =
        Uri.parse(
            "mailto:" + SUPPORT + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body));
    Intent email =
        new Intent(Intent.ACTION_SENDTO, uri)
            .putExtra(Intent.EXTRA_EMAIL, new String[] {SUPPORT})
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body);
    try {
      startActivity(email);
    } catch (ActivityNotFoundException | SecurityException ex) {
      String template = SUPPORT + "\n" + subject + "\n\n" + body;
      new AlertDialog.Builder(this)
          .setTitle(getString(R.string.no_mail))
          .setMessage(template)
          .setPositiveButton(
              getString(R.string.copy),
              (a, b) -> {
                getSystemService(android.content.ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.feedback), template));
                toast(getString(R.string.copied));
              })
          .setNegativeButton(getString(R.string.close), null)
          .show();
    }
  }

  void msg(String t, String s) {
    new AlertDialog.Builder(this)
        .setTitle(t)
        .setMessage(s)
        .setPositiveButton(getString(R.string.close), null)
        .show();
  }

  void say(String t) {
    root.announceForAccessibility(t);
  }

  volatile int rev, historyRev;
  volatile Doc doc;

  static class Doc extends Book {
    Uri uri;
    String name, mime, ext, sharedPath;
    long bytes = -1, modified;
    int pages;
    PdfRenderer pdf;
    float[] ratios;
    PdfTags tags;
    List<PdfTags.Entry> contents;
    final android.util.LruCache<Integer, Semantic> structures = new android.util.LruCache<>(64);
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

  JSONArray history() {
    try {
      return new JSONArray(prefs.getString("history", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  void save(JSONArray h) {
    prefs.edit().putString("history", h.toString()).apply();
  }

  void release(String s) {
    try {
      getContentResolver().releasePersistableUriPermission(Uri.parse(s), 1);
    } catch (Exception ignored) {
    }
  }

  void forget(String s) {
    JSONArray a = history();
    for (int i = a.length() - 1; i >= 0; i--)
      if (a.optJSONObject(i).optString("uri").equals(s)) a.remove(i);
    save(a);
    release(s);
    home();
  }

  void remember() {
    Doc d = doc;
    if (d == null || list == null) return;
    try {
      int r = position();
      int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
      JSONObject j =
          new JSONObject()
              .put("uri", d.uri.toString())
              .put("name", d.name)
              .put("type", d.ext)
              .put("mime", d.mime)
              .put("bytes", d.bytes)
              .put("temporary", !d.remember)
              .put("sharedPath", d.sharedPath)
              .put("row", r)
              .put("grouped", true)
              .put("top", top)
              .put("zoom", d.zoom)
              .put("otherZoom", d.otherZoom)
              .put("simple", d.simple)
              .put("page", current() + 1)
              .put("pages", d.pages);
      JSONArray a = history(), next = new JSONArray().put(j);
      for (int i = 0; i < a.length(); i++) {
        JSONObject old = a.getJSONObject(i);
        String s = old.getString("uri");
        if (!s.equals(d.uri.toString())) {
          if (next.length() < HISTORY_LIMIT) next.put(old);
          else release(s);
        }
      }
      save(next);
    } catch (Exception ignored) {
    }
  }

  void clear() {
    if (indexing != null) {
      indexing.dismiss();
      indexing = null;
    }
    returnPoint = null;
    remember();
    rev++;
    historyRev++;
    findSeq++;
    searching = false;
    field = null;
    Doc d = doc;
    doc = null;
    if (d != null && d.pdf != null) io.execute(() -> d.pdf.close());
    list = null;
    adapter = null;
    root.removeAllViews();
    hit = -1;
    term = "";
    pending = -1;
  }

  int readingInk, readingBg;
  boolean customPalette;
  String[] colors, themes;

  void initLabels() {
    colors =
        new String[] {
          getString(R.string.theme_color),
          getString(R.string.black),
          getString(R.string.white),
          getString(R.string.yellow),
          getString(R.string.light_yellow),
          getString(R.string.ivory),
          getString(R.string.graphite),
          getString(R.string.navy),
          getString(R.string.light_gray)
        };
    themes =
        new String[] {
          getString(R.string.system), getString(R.string.light), getString(R.string.dark), "AMOLED"
        };
  }

  static final int[] swatches = {
    0,
    0xff000000,
    0xffffffff,
    0xffffdc28,
    0xfffff2a9,
    0xfffff9e6,
    0xff252729,
    0xff0a1e36,
    0xffdadee3
  };

  protected void attachBaseContext(Context base) {
    super.attachBaseContext(base);
    int mode = base.getSharedPreferences("local", 0).getInt("theme", 0);
    if (mode != 0) {
      Configuration c = new Configuration();
      c.uiMode = mode >= 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
      applyOverrideConfiguration(c);
    }
  }

  double contrast(int x, int y) {
    double a = Color.luminance(x) + .05, b = Color.luminance(y) + .05;
    return Math.max(a / b, b / a);
  }

  int[] palette(boolean dark, boolean black, int fg, int paper) {
    int x = fg == 0 ? (dark ? 0xffedf5f0 : 0xff132c26) : swatches[fg];
    int y = paper == 0 ? (black ? Color.BLACK : dark ? 0xff1b2421 : Color.WHITE) : swatches[paper];
    if (contrast(x, y) < 4.5) {
      if (paper == 0) y = Color.luminance(x) > .18 ? Color.BLACK : Color.WHITE;
      else if (fg == 0) x = Color.luminance(y) > .18 ? Color.BLACK : Color.WHITE;
    }
    return new int[] {x, y};
  }

  void settings() {
    int[] choice = {prefs.getInt("theme", 0), prefs.getInt("fg", 0), prefs.getInt("paper", 0)};
    String[] keys = {
      getString(R.string.theme), getString(R.string.text_color), getString(R.string.background)
    };
    LinearLayout body = box(true);
    pad(body, 20, 6);
    ScrollView sc = new ScrollView(this);
    sc.addView(body);
    TextView[] items = new TextView[3];
    for (int n = 0; n < 3; n++) {
      items[n] = label("", 16, ink, true);
      items[n].setMinHeight(dp(56));
      items[n].setGravity(Gravity.CENTER_VERTICAL);
      body.addView(items[n], M, W);
    }
    storageHistory = new CheckBox(this);
    storageHistory.setText(getString(R.string.storage_history));
    storageHistory.setTextColor(ink);
    storageHistory.setMinHeight(dp(48));
    storageHistory.setChecked(Environment.isExternalStorageManager());
    storageHistory.setOnClickListener(v -> {
      storageHistory.setChecked(Environment.isExternalStorageManager());
      launchStorageSettings();
    });
    body.addView(storageHistory, M, W);
    TextView sample = label(getString(R.string.sample), 19, ink, false);
    pad(sample, 16, 16);
    body.addView(sample, M, W);
    TextView note = label("", 14, muted, false);
    pad(note, 0, 10);
    note.setAccessibilityLiveRegion(1);
    body.addView(note, M, W);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings))
            .setView(sc)
            .setNegativeButton(getString(R.string.cancel), null)
            .setNeutralButton(getString(R.string.reset), null)
            .setPositiveButton(
                getString(R.string.apply),
                (a, v) -> {
                  prefs
                      .edit()
                      .putInt("theme", choice[0])
                      .putInt("fg", choice[1])
                      .putInt("paper", choice[2])
                      .apply();
                  remember();
                  recreate();
                })
            .create();
    Runnable update =
        () -> {
          for (int i = 0; i < 3; i++)
            items[i].setText(keys[i] + "  ·  " + (i == 0 ? themes : colors)[choice[i]]);
          boolean dark =
              choice[0] == 0
                  ? (getApplicationContext().getResources().getConfiguration().uiMode & 48) == 32
                  : choice[0] >= 2;
          int[] p = palette(dark, choice[0] == 3, choice[1], choice[2]);
          boolean ok = contrast(p[0], p[1]) >= 4.5;
          sample.setTextColor(p[0]);
          sample.setBackground(round(p[1], 14));
          note.setText(ok ? getString(R.string.color_note) : getString(R.string.contrast));
          dialog.getButton(-1).setEnabled(ok);
        };
    for (int n = 0; n < 3; n++) {
      int i = n;
      action(
          items[n],
          0,
          12,
          () ->
              new AlertDialog.Builder(this)
                  .setTitle(keys[i])
                  .setSingleChoiceItems(
                      i == 0 ? themes : colors,
                      choice[i],
                      (a, k) -> {
                        choice[i] = k;
                        a.dismiss();
                        update.run();
                      })
                  .setNegativeButton(getString(R.string.cancel), null)
                  .show());
      pad(items[n], 4, 8);
    }
    dialog.setOnDismissListener(d -> storageHistory = null);
    dialog.show();
    dialog
        .getButton(-3)
        .setOnClickListener(
            v -> {
              Arrays.fill(choice, 0);
              update.run();
            });
    update.run();
  }

  public void onCreate(Bundle b) {
    oled = getSharedPreferences("local", 0).getInt("theme", 0) == 3;
    if (oled) setTheme(R.style.AppOled);
    super.onCreate(b);
    initLabels();
    night = (getResources().getConfiguration().uiMode & 48) == 32;
    bg = oled ? Color.BLACK : color("F5F8F6", "101513");
    card = oled ? Color.BLACK : color("FFFFFF", "1B2421");
    ink = color("132C26", "EDF5F0");
    muted = color("48615A", "B0C7BF");
    accent = color("00695B", "86DFCA");
    tint = color("D5F3E9", "22473D");
    onAccent = night ? bg : Color.WHITE;
    line = color("DFE8E3", "31423B");
    prefs = getSharedPreferences("local", 0);
    storageIntro =
        !prefs.getBoolean("storage_prompt_seen", false) && !Environment.isExternalStorageManager();
    if (!storageIntro && Environment.isExternalStorageManager())
      prefs.edit().putBoolean("storage_prompt_seen", true).apply();
    int fg = prefs.getInt("fg", 0), paper = prefs.getInt("paper", 0);
    int[] palette = palette(night, oled, fg, paper);
    readingInk = palette[0];
    readingBg = palette[1];
    customPalette = fg != 0 || paper != 0;
    root = box(true);
    root.setBackgroundColor(bg);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          Insets s =
              i.getInsets(
                  WindowInsets.Type.systemBars()
                      | WindowInsets.Type.displayCutout()
                      | WindowInsets.Type.ime());
          v.setPadding(s.left, s.top, s.right, s.bottom);
          return i;
        });
    setContentView(root);
    getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back);
    if (b != null && b.getString("uri") != null) open(Uri.parse(b.getString("uri")), 0, b);
    else if (b == null && getIntent().getData() != null)
      open(getIntent().getData(), getIntent().getFlags(), null);
    else home();
  }

  public void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    if (i.getData() != null) open(i.getData(), i.getFlags(), null);
    else home();
  }

  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    if (doc != null && list != null) {
      b.putString("uri", doc.uri.toString());
      b.putInt("row", position());
      b.putFloat("zoom", doc.zoom);
      b.putFloat("otherZoom", doc.otherZoom);
      b.putBoolean("simple", doc.simple);
      b.putInt("top", list.getChildCount() > 0 ? list.getChildAt(0).getTop() : 0);
    }
  }

  protected void onPause() {
    remember();
    super.onPause();
  }

  protected void onResume() {
    super.onResume();
    if (storageHistory != null)
      storageHistory.setChecked(Environment.isExternalStorageManager());
    if (storageIntro && !storageSettingsPending) {
      // Keep old history intact until the first-run permission choice is finished.
      storageSettingsPending = true;
      new AlertDialog.Builder(this)
          .setTitle(R.string.storage_history)
          .setMessage(R.string.storage_prompt)
          .setNegativeButton(R.string.storage_skip, (d, n) -> finishStorageIntro())
          .setPositiveButton(R.string.settings, (d, n) -> launchStorageSettings())
          .setOnCancelListener(d -> finishStorageIntro())
          .show();
    }
    if (doc == null && homeView != null) checkHistory();
  }

  void launchStorageSettings() {
    prefs.edit().putBoolean("storage_prompt_seen", true).apply();
    try {
      startActivityForResult(
          new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
              .setData(Uri.fromParts("package", getPackageName(), null)),
          STORAGE_SETTINGS);
    } catch (ActivityNotFoundException | SecurityException ex) {
      finishStorageIntro();
      toast(getString(R.string.storage_settings_unavailable));
    }
  }

  void finishStorageIntro() {
    storageSettingsPending = false;
    storageIntro = false;
    prefs.edit().putBoolean("storage_prompt_seen", true).apply();
    if (storageHistory != null)
      storageHistory.setChecked(Environment.isExternalStorageManager());
    if (doc == null && homeView != null) checkHistory();
  }

  protected void onDestroy() {
    clear();
    checks.shutdownNow();
    io.shutdown();
    super.onDestroy();
  }

  int[] returnPoint;
  long returnDeadline;
  boolean arrived;

  void checkReturn() {
    if (returnPoint == null || list == null) return;
    int distance = Math.abs(current() - returnPoint[3]);
    if (distance <= 1) arrived = true;
    if ((arrived && distance > 2) || SystemClock.elapsedRealtime() > returnDeadline)
      returnPoint = null;
  }

  void follow(String target) {
    if (doc == null || list == null || target == null) return;
    if (target.startsWith("@") || target.startsWith("#page=")) {
      Integer row = null;
      if (target.startsWith("@")) {
        row = doc.anchors.get(target);
        int hash = target.indexOf('#');
        if (row == null && hash > 0 && target.substring(1, hash).endsWith("/" + doc.name))
          row = doc.anchors.get("@/index.html" + target.substring(hash));
      } else
        try {
          row = Integer.parseInt(target.substring(6));
        } catch (Exception ignored) {
        }
      if (row == null || row < 0 || row >= doc.count()) {
        issue(doc, getString(R.string.missing_target), null);
        toast(getString(R.string.no_target));
        return;
      }
      int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
      int[] origin = {position(), top, current(), doc.page(row)};
      if (searching) normalBar();
      move(row, 0);
      returnPoint = origin;
      arrived = false;
      returnDeadline = SystemClock.elapsedRealtime() + 60000;
      return;
    }
    openExternal(target);
  }

  void openExternal(String target) {
    String safe = Refs.external(target);
    if (safe == null) return;
    Uri uri = Uri.parse(safe);
    String scheme = uri.getScheme();
    Intent i;
    if ("mailto".equals(scheme)) i = new Intent(Intent.ACTION_SENDTO, uri);
    else if ("tel".equals(scheme)) i = new Intent(Intent.ACTION_DIAL, uri);
    else i = new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE);
    try {
      startActivity(i);
    } catch (ActivityNotFoundException | SecurityException e) {
      toast(getString(R.string.no_handler));
    }
  }

  class InlineLink extends URLSpan {
    final boolean transparent;
    final String destination;

    InlineLink(String target, boolean overlay) {
      super(target.startsWith("@") ? "#" + Uri.encode(target.substring(1)) : target);
      destination = target;
      transparent = overlay;
    }

    public void onClick(View v) {
      follow(destination);
    }

    public void updateDrawState(TextPaint p) {
      if (transparent) {
        p.setColor(Color.TRANSPARENT);
        p.setUnderlineText(false);
        return;
      }
      if (!customPalette) p.setColor(night ? 0xff94dcff : 0xff0055a0);
      p.setUnderlineText(true);
    }
  }

  void bindText(
      TextView view, CharSequence value, List<Refs.Link> links, int offset, boolean overlay) {
    SpannableString styled =
        value instanceof SpannableString ? (SpannableString) value : new SpannableString(value);
    InlineLink only = null;
    int count = 0;
    for (Refs.Link l : links) {
      int start = Math.max(0, l.start - offset), end = Math.min(value.length(), l.end - offset);
      if (end <= start
          || l.target.startsWith("@")
              && !doc.anchors.containsKey(l.target)
              && !l.target.contains("#")) continue;
      InlineLink url = new InlineLink(l.target, overlay);
      styled.setSpan(url, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      count++;
      if (value.subSequence(0, start).toString().trim().isEmpty()
          && value.subSequence(end, value.length()).toString().trim().isEmpty()) only = url;
    }
    view.setOnClickListener(null);
    view.setTextIsSelectable(!overlay);
    view.setMovementMethod(
        overlay
            ? null
            : count > 0 && only == null
                ? android.text.method.LinkMovementMethod.getInstance()
                : android.text.method.ArrowKeyMovementMethod.getInstance());
    view.setText(styled, TextView.BufferType.SPANNABLE);
    if (overlay) {
      view.setFocusable(false);
      view.setClickable(false);
      view.setLongClickable(false);
    }
    if (only != null) {
      InlineLink action = only;
      view.setOnClickListener(v -> action.onClick(v));
    }
  }

  void pdfText(TextView t, CharSequence s, Semantic sem, int offset, boolean original) {
    bindText(t, s, sem == null ? Collections.emptyList() : sem.urls.links, offset, original);
  }

  void extras(Doc d, int n, Semantic sem, ViewGroup parent, int w, int h) {
    if (sem == null) return;
    for (String dest : sem.urls.extra) {
      String label =
          dest.startsWith("#page=")
              ? getString(R.string.jump_page) + (1 + Integer.parseInt(dest.substring(6)))
              : dest;
      boolean overlay = w > 0;
      TextView t = label("", 16 * d.zoom, overlay ? Color.TRANSPARENT : readingInk, false);
      t.setImportantForAccessibility(1);
      bindText(
          t, label, Collections.singletonList(new Refs.Link(0, label.length(), dest)), 0, overlay);
      if (overlay) {
        for (PdfLinks.Area area : sem.urls.areas)
          if (area.target.equals(dest)) {
            RectF r = area.rect;
            FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(
                    Math.max(1, Math.round(r.width() * w)),
                    Math.max(1, Math.round(r.height() * h)));
            lp.leftMargin = (int) (r.left * w);
            lp.topMargin = (int) (r.top * h);
            parent.addView(t, lp);
            break;
          }
      } else {
        pad(t, 0, 9);
        parent.addView(t, M, W);
      }
    }
  }

  void back() {
    checkReturn();
    if (searching) normalBar();
    else if (list != null && returnPoint != null) {
      int[] prev = returnPoint;
      returnPoint = null;
      move(prev[0], prev[1]);
      doc.preferred = prev[2];
      updateNumber();
    } else if (homeView == null) home();
    else finish();
  }

  void picker() {
    Intent i =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .addFlags(65);
    try {
      startActivityForResult(i, 42);
    } catch (Exception e) {
      toast(getString(R.string.no_picker));
    }
  }

  protected void onActivityResult(int n, int result, Intent i) {
    super.onActivityResult(n, result, i);
    if (n == STORAGE_SETTINGS) {
      finishStorageIntro();
      return;
    }
    if (n == 42 && result == RESULT_OK && i != null && i.getData() != null)
      open(i.getData(), i.getFlags(), null);
  }

  LinearLayout homeView;

  void home() {
    clear();
    setTitle(getString(R.string.app_name));
    root.setBackgroundColor(bg);
    LinearLayout header = box(false);
    pad(header, 20, 14);
    TextView brand = label(getString(R.string.app_name), 30, ink, true);
    brand.setAccessibilityHeading(true);
    flex(header, brand);
    icon(
        header,
        "menu",
        getString(R.string.menu),
        () -> {
          PopupMenu m = new PopupMenu(this, header.getChildAt(1));
          m.getMenu()
              .add(getString(R.string.settings))
              .setOnMenuItemClickListener(
                  x -> {
                    settings();
                    return true;
                  });
          m.getMenu()
              .add(getString(R.string.clear_history))
              .setOnMenuItemClickListener(
                  x -> {
                    new AlertDialog.Builder(this)
                        .setTitle(getString(R.string.confirm_clear))
                        .setMessage(getString(R.string.files_safe))
                        .setNegativeButton(getString(R.string.cancel), null)
                        .setPositiveButton(
                            getString(R.string.clear),
                            (a, b) -> {
                              JSONArray h = history();
                              for (int k = 0; k < h.length(); k++)
                                release(h.optJSONObject(k).optString("uri"));
                              save(new JSONArray());
                              home();
                            })
                        .show();
                    return true;
                  });
          m.getMenu()
              .add(getString(R.string.about))
              .setOnMenuItemClickListener(
                  x -> {
                    about();
                    return true;
                  });
          m.show();
        });
    root.addView(header, M, W);
    ScrollView sc = new ScrollView(this);
    homeView = box(true);
    pad(homeView, 18, 4);
    sc.addView(homeView);
    fill(root, sc);
    LinearLayout footer = box(true);
    pad(footer, 20, 16);
    footer.addView(button(getString(R.string.open), this::picker), M, W);
    root.addView(footer, M, W);
    renderHome();
    checkHistory();
  }

  String bytes(long n) {
    return n < 0 ? "" : Formatter.formatFileSize(this, n);
  }

  void renderHome() {
    homeView.removeAllViews();
    JSONArray h = history();
    if (h.length() == 0) {
      LinearLayout empty = box(true);
      empty.setGravity(Gravity.CENTER);
      pad(empty, 20, 48);
      ImageView logo = new ImageView(this);
      logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
      logo.setBackground(round(accent, 22));
      logo.setClipToOutline(true);
      empty.addView(logo, dp(80), dp(80));
      TextView t = label(getString(R.string.first), 23, ink, true);
      pad(t, 0, 16);
      t.setGravity(17);
      empty.addView(t);
      t = label(getString(R.string.welcome), 16, muted, false);
      t.setGravity(17);
      t.setLineSpacing(0, 1.16f);
      empty.addView(t);
      homeView.addView(empty, M, W);
      return;
    }
    TextView t = label(getString(R.string.recent), 18, muted, true);
    pad(t, 4, 10);
    t.setAccessibilityHeading(true);
    homeView.addView(t);
    for (int i = 0; i < h.length(); i++) {
      JSONObject j = h.optJSONObject(i);
      String s = j.optString("uri"),
          name = j.optString("name"),
          type = j.optString("type").toUpperCase(Locale.ROOT);
      LinearLayout row = box(false);
      row.setBackground(round(card, 20));
      pad(row, 4, 4);
      LinearLayout open = box(false);
      action(open, 0, 16, () -> open(Uri.parse(s), 0, null, true));
      pad(open, 10, 12);
      TextView tag = label(type, 12, accent, true);
      tag.setBackground(round(tint, 12));
      tag.setGravity(17);
      tag.setMaxLines(1);
      tag.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, 2);
      open.addView(tag, dp(54), dp(52));
      LinearLayout info = box(true);
      pad(info, 12, 0);
      TextView title = label(name, 17, ink, true);
      title.setMaxLines(2);
      title.setEllipsize(TextUtils.TruncateAt.END);
      info.addView(title);
      String detail =
          (j.optBoolean("temporary") ? getString(R.string.temporary) : "")
              + getString(R.string.page_short)
              + j.optInt("page")
              + getString(R.string.of)
              + j.optInt("pages")
              + "   "
              + bytes(j.optLong("bytes"));
      TextView desc = label(detail, 14, muted, false);
      desc.setPadding(0, dp(4), 0, 0);
      info.addView(desc);
      info.setImportantForAccessibility(4);
      tag.setImportantForAccessibility(2);
      open.setContentDescription(name + ", " + detail);
      flex(open, info);
      flex(row, open);
      icon(
          row,
          "menu",
          getString(R.string.actions) + name,
          () -> {
            PopupMenu menu = new PopupMenu(this, row.getChildAt(1));
            menu.getMenu()
                .add(getString(R.string.remove))
                .setOnMenuItemClickListener(
                    x -> {
                      forget(s);
                      return true;
                    });
            menu.show();
          });
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(M, W);
      p.bottomMargin = dp(10);
      homeView.addView(row, p);
    }
  }

  void checkHistory() {
    if (storageIntro) return;
    int token = ++historyRev;
    JSONArray h = history();
    if (h.length() == 0) return;
    checks.execute(
        () -> {
          ArrayList<String> gone = new ArrayList<>();
          boolean changed = false;
          Set<Uri> grants = new HashSet<>();
          for (UriPermission p : getContentResolver().getPersistedUriPermissions())
            if (p.isReadPermission()) grants.add(p.getUri());
          for (int k = h.length() - 1; k >= 0; k--) {
            if (historyRev != token) return;
            JSONObject j = h.optJSONObject(k);
            if (j == null) continue;
            String s = j.optString("uri");
            Uri uri = Uri.parse(s);
            boolean direct = SharedFiles.readable(this, j.optString("sharedPath"));
            try {
              if (!direct)
                try (AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
                  if (fd == null) throw new FileNotFoundException();
                }
              boolean temporary = !direct && !grants.contains(uri);
              if (temporary != j.optBoolean("temporary")) {
                j.put("temporary", temporary);
                changed = true;
              }
            } catch (FileNotFoundException | SecurityException ex) {
              gone.add(s);
              h.remove(k);
              changed = true;
            } catch (Exception ignored) {
            }
          }
          if (changed) runOnUiThread(
              () -> {
                if (token == historyRev && homeView != null) {
                  save(h);
                  for (String s : gone) release(s);
                  renderHome();
                }
              });
        });
  }

  void open(Uri u, int flags, Bundle saved) {
    open(u, flags, saved, saved != null);
  }

  void open(Uri u, int flags, Bundle saved, boolean fromHistory) {
    if (!"content".equals(u.getScheme()) || u.getAuthority() == null) {
      toast(getString(R.string.open_system));
      if (homeView == null) home();
      return;
    }
    clear();
    homeView = null;
    int token = rev;
    Doc d = new Doc();
    d.uri = u;
    doc = d;
    LinearLayout loading = box(true);
    loading.setGravity(17);
    loading.addView(new ProgressBar(this));
    TextView t = label(getString(R.string.loading), 18, muted, false);
    pad(t, 8, 16);
    loading.addView(t);
    loading.addView(button(getString(R.string.cancel), this::home));
    fill(root, loading);
    JSONArray h = history();
    for (int i = 0; i < h.length(); i++) {
      JSONObject j = h.optJSONObject(i);
      if (j.optString("uri").equals(u.toString())) {
        if (fromHistory) {
          d.sharedPath = j.optString("sharedPath", null);
          d.name = j.optString("name", null);
          d.mime = j.optString("mime", null);
          d.ext = j.optString("type", null);
          d.bytes = j.optLong("bytes", -1);
        }
        d.row = j.optInt("row");
        d.groupedPosition = j.optBoolean("grouped");
        d.offset = j.optInt("top");
        d.zoom = (float) j.optDouble("zoom", 1);
        d.otherZoom = (float) j.optDouble("otherZoom", 1);
        d.simple = j.optBoolean("simple");
        d.preferred = j.optInt("page", 0) - 1;
      }
    }
    if (saved != null) {
      d.row = saved.getInt("row");
      d.groupedPosition = true;
      d.offset = saved.getInt("top");
      d.zoom = saved.getFloat("zoom", 1);
      d.otherZoom = saved.getFloat("otherZoom", 1);
      d.simple = saved.getBoolean("simple");
    }
    io.execute(
        () -> {
          File tmp = null;
          try {
            ContentResolver cr = getContentResolver();
            if (d.name == null) d.name = u.getLastPathSegment();
            try {
              String mime = cr.getType(u);
              if (mime != null) d.mime = mime;
            } catch (SecurityException ignored) {
            }
            try (Cursor c = cr.query(u, null, null, null, null)) {
              if (c != null && c.moveToFirst()) {
                int n = c.getColumnIndex("_display_name"),
                    s = c.getColumnIndex("_size"),
                    m = c.getColumnIndex("last_modified");
                if (n >= 0 && !c.isNull(n)) d.name = c.getString(n);
                if (s >= 0 && !c.isNull(s)) d.bytes = c.getLong(s);
                if (m >= 0) d.modified = c.getLong(m);
              }
            } catch (Exception ignored) {
            }
            if (TextUtils.isEmpty(d.name)) d.name = getString(R.string.document);
            String savedType = d.ext;
            d.ext = d.name.substring(d.name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            if (!d.ext.matches("pdf|fb2|epub|docx?|odt|txt|rtf|md|markdown|x?html?|zip|xml")) {
              String e = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(d.mime);
              if (d.mime != null && (d.mime.contains("fb2") || d.mime.contains("fictionbook")))
                e = "fb2";
              if (e == null && savedType != null && savedType.matches("pdf|fb2|epub|docx?|odt|txt|rtf|md|markdown|x?html?|zip|xml"))
                e = savedType;
              if (e == null || !e.matches("pdf|fb2|epub|docx?|odt|txt|rtf|md|markdown|x?html?|zip|xml"))
                throw Book.bad();
              d.ext = e;
            }
            boolean pdf = d.ext.equals("pdf") || "application/pdf".equals(d.mime);
            AssetFileDescriptor asset = SharedFiles.open(this, u, d.sharedPath);
            ParcelFileDescriptor fd = asset.getParcelFileDescriptor();
            long sourceSize = fd.getStatSize();
            boolean wholeFile = asset.getStartOffset() == 0
                && (asset.getDeclaredLength() < 0 || asset.getDeclaredLength() == sourceSize);
            String path = wholeFile ? SharedFiles.fromDescriptor(this, fd) : null;
            if (path != null) d.sharedPath = path;
            if (!pdf || sourceSize < 0 || !wholeFile) {
              // Read from the same descriptor; a temporary provider grant may be short-lived.
              InputStream source;
              try {
                source = asset.createInputStream();
              } catch (IOException | RuntimeException ex) {
                try {
                  asset.close();
                } catch (IOException closeError) {
                  ex.addSuppressed(closeError);
                }
                throw ex;
              }
              fd = null;
              int limit = pdf ? 192 * 1024 * 1024 : Book.LIMIT;
              try (InputStream in = source) {
                if (d.bytes > limit) throw Book.big();
                tmp = File.createTempFile("read", ".tmp", getCacheDir());
                try (OutputStream out = new FileOutputStream(tmp)) {
                  int n, sum = 0;
                  byte[] b = new byte[65536];
                  while ((n = in.read(b)) != -1) {
                    if (doc != d) return;
                    if ((sum += n) > limit) throw Book.big();
                    out.write(b, 0, n);
                  }
                  d.bytes = sum;
                }
              }
              if (pdf) fd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY);
              else {
                d.load(tmp, d.ext);
                int restored = d.groupParagraphs(d.row);
                if (!d.groupedPosition) d.row = restored;
                d.pages = d.starts.size();
              }
            }
            if (pdf) {
              byte[] tagInput = null;
              try {
                long length = fd.getStatSize();
                if (length > 0 && length <= PdfTags.LIMIT) {
                  byte[] probe = new byte[(int) Math.min(65536, length)];
                  android.system.Os.pread(fd.getFileDescriptor(), probe, 0, probe.length, 0);
                  String prefix = new String(probe, java.nio.charset.StandardCharsets.ISO_8859_1);
                  if (length <= 4194304
                      || prefix.contains("/StructTreeRoot")
                      || prefix.contains("/ObjStm")
                      || prefix.contains("/Marked")
                      || prefix.contains("/StructParents")
                      || prefix.contains("/Outlines")
                      || prefix.contains("/Annots")
                      || prefix.contains("/Linearized")) {
                    byte[] bytes = new byte[(int) length];
                    int pos = 0;
                    while (pos < bytes.length) {
                      int read =
                          android.system.Os.pread(
                              fd.getFileDescriptor(), bytes, pos, bytes.length - pos, pos);
                      if (read <= 0) break;
                      pos += read;
                    }
                    if (pos == bytes.length) tagInput = bytes;
                  }
                }
              } catch (Exception | OutOfMemoryError ignored) {
              }
              try {
                d.pdf = new PdfRenderer(fd);
              } catch (Exception e) {
                if (fd != null) fd.close();
                throw e;
              }
              d.pages = d.pdf.getPageCount();
              if (d.pages < 1 || d.pages > 100000) throw Book.bad();
              if (tagInput != null) d.tags = PdfTags.index(tagInput, d.pages);
              d.ratios = new float[d.pages];
              for (int n = 0; n < Math.min(d.pages, 6); n++)
                try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
                  if (n == 0) Arrays.fill(d.ratios, ratio(pg));
                  else d.ratios[n] = ratio(pg);
                }
            }
            if (d.pdf == null) {
              d.simple = false;
              d.zoom = Math.max(.75f, Math.min(3, d.zoom));
            }
            if (doc != d) {
              if (d.pdf != null) d.pdf.close();
              return;
            }
            if ((flags & 64) != 0)
              try {
                cr.takePersistableUriPermission(u, 1);
              } catch (Exception ignored) {
              }
            for (UriPermission p : cr.getPersistedUriPermissions())
              if (p.getUri().equals(u) && p.isReadPermission()) d.remember = true;
            d.remember |= SharedFiles.readable(this, d.sharedPath);
            runOnUiThread(
                () -> {
                  if (token == rev) showDoc(d);
                });
          } catch (Exception | OutOfMemoryError ex) {
            if (d.pdf != null)
              try {
                d.pdf.close();
              } catch (Exception ignored) {
              }
            d.pdf = null;
            String reason =
                ex instanceof SecurityException
                    ? getString(R.string.need_access)
                    : ex instanceof FileNotFoundException
                        ? getString(R.string.unavailable)
                        : ex instanceof IOException && knownError(ex) != null
                            ? knownError(ex)
                            : getString(R.string.read_failed);
            runOnUiThread(
                () -> {
                  if (token == rev) {
                    home();
                    issue(d, getString(R.string.opening), ex);
                    msg(getString(R.string.failed), reason);
                  }
                });
          } finally {
            if (tmp != null) tmp.delete();
          }
        });
  }

  float ratio(PdfRenderer.Page p) {
    return Math.max(1, p.getHeight()) / (float) Math.max(1, p.getWidth());
  }

  int pageHeight(int width, float ratio) {
    return Math.max(1, Math.min(2000000, Math.round(width * ratio)));
  }

  int position() {
    return Math.min(doc.count() - 1, Math.max(0, list.getFirstVisiblePosition()));
  }

  void showDoc(Doc d) {
    prefs.edit().putString("lastFormat", formatName(d)).apply();
    root.removeAllViews();
    setTitle(d.name);
    bar = box(false);
    pad(bar, 4, 4);
    root.addView(bar, M, W);
    list = new ReaderList();
    list.setDivider(null);
    list.setVerticalScrollBarEnabled(true);
    list.setSelector(new ColorDrawable(0));
    list.setCacheColorHint(0);
    list.setBackgroundColor(d.paper() ? oled ? Color.BLACK : color("D4DDD9", "090D0C") : readingBg);
    fill(root, list);
    adapter = new Pages(d);
    list.setAdapter(adapter);
    bottom = box(false);
    pad(bottom, 4, 4);
    root.addView(bottom, M, W);
    icon(bottom, "prev", getString(R.string.previous_page), () -> go(current() - 1));
    number = label("", 15, accent, true);
    number.setGravity(17);
    number.setMinHeight(dp(48));
    action(number, tint, 24, this::jump);
    flex(bottom, number);
    icon(bottom, "next", getString(R.string.next_page), () -> go(current() + 1));
    icon(bottom, "-", getString(R.string.zoom_out), () -> zoom(d.zoom / 1.2f));
    icon(bottom, "+", getString(R.string.zoom_in), () -> zoom(d.zoom * 1.2f));
    list.setOnScrollListener(
        new AbsListView.OnScrollListener() {
          public void onScroll(AbsListView v, int f, int c, int n) {
            if (doc == d && list != null) {
              updateNumber();
              checkReturn();
            }
          }

          public void onScrollStateChanged(AbsListView v, int s) {
            if (doc == d && s != 0) doc.preferred = -1;
            if (s == 0 && doc == d) remember();
          }
        });
    normalBar();
    list.setSelectionFromTop(Math.max(0, Math.min(d.row, d.count() - 1)), d.offset);
    updateNumber();
    list.post(
        () -> {
          if (doc == d) remember();
        });
  }

  int current() {
    if (doc.preferred >= 0 && doc.preferred < doc.pages) {
      int r = doc.first(doc.preferred) - position();
      if (r >= 0 && r < list.getChildCount()) return doc.preferred;
    }
    if (list.getChildCount() > 0
        && list.getLastVisiblePosition() == doc.count() - 1
        && !list.canScrollVertically(1)
        && list.canScrollVertically(-1)) return doc.pages - 1;
    int middle = list.getHeight() / 2;
    for (int i = 0; i < list.getChildCount(); i++) {
      View v = list.getChildAt(i);
      if (v.getBottom() - (doc.paper() ? dp(5) : 0) > middle)
        return doc.page(Math.min(doc.count() - 1, position() + i));
    }
    return doc.page(position());
  }

  void updateNumber() {
    int n = current() + 1;
    String s = (doc.pdf == null && !doc.mapped ? "≈ " : "") + n + " / " + doc.pages;
    if (!s.contentEquals(number.getText())) {
      number.setText(s);
      number.setContentDescription(
          (doc.pdf == null && !doc.mapped
                  ? getString(R.string.estimated_prefix)
                  : getString(R.string.page_prefix))
              + n
              + getString(R.string.of)
              + doc.pages
              + getString(R.string.jump_suffix));
    }
  }

  void normalBar() {
    searching = false;
    findSeq++;
    hit = -1;
    pending = -1;
    term = "";
    field = null;
    bar.removeAllViews();
    if (adapter != null) adapter.notifyDataSetChanged();
    icon(bar, "back", getString(R.string.back), this::back);
    caption = label(doc.name, 17, ink, true);
    caption.setSingleLine();
    caption.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    caption.setAccessibilityHeading(false);
    flex(bar, caption);
    if (doc.pdf != null) {
      TextView mode =
          label(
              doc.simple
                  ? (doc.pdf != null ? "PDF" : getString(R.string.view))
                  : getString(R.string.aa),
              17,
              accent,
              true);
      mode.setContentDescription(
          doc.simple
              ? (doc.pdf != null ? getString(R.string.show_pdf) : getString(R.string.show_layout))
              : getString(R.string.show_text));
      mode.setGravity(17);
      mode.setMinWidth(dp(50));
      mode.setMinHeight(dp(48));
      action(mode, tint, 18, this::toggleMode);
      pad(mode, 6, 0);
      bar.addView(mode);
    }
    icon(bar, "find", getString(R.string.search), this::searchBar);
    icon(bar, "menu", getString(R.string.document_menu), this::menu);
  }

  boolean hasContents(Doc d) {
    if (d.contents != null) return !d.contents.isEmpty();
    if (d.pdf != null)
      return d.tags != null && (!d.tags.bookmarks.isEmpty() || !d.tags.headingPages.isEmpty());
    d.contents = new ArrayList<>();
    for (int i = 0; i < d.rows.size(); i++) {
      Book.Row row = d.rows.get(i);
      if (row.head && !row.text.trim().isEmpty())
        d.contents.add(new PdfTags.Entry(row.text, i, -1));
    }
    return !d.contents.isEmpty();
  }

  AlertDialog indexing;

  void openContents(Doc d) {
    withContents(d, () -> showContents(d));
  }

  void withContents(Doc d, Runnable ready) {
    if (d.contents != null) {
      ready.run();
      return;
    }
    AlertDialog wait =
        new AlertDialog.Builder(this)
            .setTitle(R.string.contents)
            .setView(new ProgressBar(this))
            .setNegativeButton(R.string.cancel, (v, i) -> v.cancel())
            .show();
    indexing = wait;
    java.util.concurrent.atomic.AtomicBoolean cancelled =
        new java.util.concurrent.atomic.AtomicBoolean();
    wait.setOnDismissListener(v -> cancelled.set(true));
    io.execute(
        () -> {
          List<PdfTags.Entry> entries = new ArrayList<>();
          HashSet<String> seen = new HashSet<>();
          for (int page : d.tags.headingPages) {
            if (cancelled.get() || doc != d) return;
            try (PdfRenderer.Page pg = d.pdf.openPage(page)) {
              String text = d.extract(pg);
              for (PdfTags.Part part : inspect(d, pg, text).page.parts) {
                if (!part.heading()) continue;
                String title = text.substring(part.start, part.end).trim().replaceAll("\\s+", " ");
                if (title.isEmpty()) continue;
                entries.add(new PdfTags.Entry(title, page, part.start));
                seen.add(page + "|" + title);
                if (entries.size() >= 10000) break;
              }
            } catch (Exception ignored) {
            }
            if (entries.size() >= 10000) break;
          }
          for (PdfTags.Entry e : d.tags.bookmarks)
            if (seen.add(e.row + "|" + e.title)) entries.add(e);
          entries.sort(Comparator.comparingInt(e -> e.row));
          runOnUiThread(
              () -> {
                if (doc != d || !wait.isShowing()) return;
                wait.dismiss();
                indexing = null;
                d.contents = entries;
                list.post(
                    () -> {
                      if (doc == d) ready.run();
                    });
              });
        });
  }

  void jumpEntry(PdfTags.Entry e) {
    if (doc.paper()) list.pan = 0;
    move(e.row, 0);
    pendingHeading = e.offset;
  }

  void showContents(Doc d) {
    if (d.contents.isEmpty()) {
      emptyContents();
      return;
    }
    String[] titles = new String[d.contents.size()];
    for (int i = 0; i < titles.length; i++) titles[i] = d.contents.get(i).title;
    new AlertDialog.Builder(this)
        .setTitle(R.string.contents)
        .setItems(
            titles,
            (a, k) -> {
              if (doc != d) return;
              PdfTags.Entry e = d.contents.get(k);
              jumpEntry(e);
            })
        .show();
  }

  void emptyContents() {
    toast(getString(R.string.empty_contents));
  }

  void menu() {
    PopupMenu m = new PopupMenu(this, bar.getChildAt(bar.getChildCount() - 1));
    if (hasContents(doc))
      m.getMenu()
          .add(0, 5, 0, R.string.contents)
          .setOnMenuItemClickListener(
              x -> {
                openContents(doc);
                return true;
              });
    String[] names = {
      getString(R.string.properties),
      getString(R.string.share),
      getString(R.string.go_page),
      getString(R.string.zoom_label) + Math.round(doc.zoom * 100) + "%",
      getString(R.string.open_another)
    };
    for (int i = 0; i < names.length; i++) m.getMenu().add(0, i, i, names[i]);
    m.getMenu().add(0, 6, 9, getString(R.string.settings));
    m.getMenu().add(0, 7, 10, getString(R.string.about));
    m.setOnMenuItemClickListener(
        x -> {
          Doc d = doc;
          switch (x.getItemId()) {
            case 0:
              msg(
                  getString(R.string.properties),
                  d.name
                      + getString(R.string.format)
                      + d.ext.toUpperCase(Locale.ROOT)
                      + getString(R.string.size)
                      + (d.bytes < 0 ? getString(R.string.unknown) : bytes(d.bytes))
                      + "\n"
                      + (d.pdf == null && !d.mapped
                          ? getString(R.string.estimated_pages)
                          : getString(R.string.pages))
                      + "   "
                      + d.pages
                      + (d.reported > 0 && d.reported != d.pages
                          ? getString(R.string.word_pages) + d.reported
                          : "")
                      + (d.modified > 0
                          ? getString(R.string.modified)
                              + java.text.DateFormat.getDateTimeInstance()
                                  .format(new Date(d.modified))
                          : "")
                      + "\n\n"
                      + (d.remember
                          ? getString(R.string.saved)
                          : getString(R.string.temporary_access)));
              break;
            case 1:
              Intent i =
                  new Intent(Intent.ACTION_SEND)
                      .setType(d.mime == null ? "application/octet-stream" : d.mime)
                      .putExtra(Intent.EXTRA_STREAM, d.uri)
                      .addFlags(1);
              i.setClipData(ClipData.newRawUri(d.name, d.uri));
              try {
                startActivity(Intent.createChooser(i, getString(R.string.share)));
              } catch (Exception e) {
                toast(getString(R.string.share_hint));
              }
              break;
            case 2:
              jump();
              break;
            case 3:
              new AlertDialog.Builder(this)
                  .setTitle(getString(R.string.zoom))
                  .setItems(
                      !d.paper()
                          ? new String[] {"75%", "100%", "125%", "150%", "200%", "250%", "300%"}
                          : new String[] {
                            "80%",
                            "90%",
                            getString(R.string.fit),
                            "125%",
                            "150%",
                            "200%",
                            "250%",
                            "300%",
                            "400%"
                          },
                      (a, k) ->
                          zoom(
                              (!d.paper()
                                      ? new float[] {.75f, 1, 1.25f, 1.5f, 2, 2.5f, 3}
                                      : new float[] {.8f, .9f, 1, 1.25f, 1.5f, 2, 2.5f, 3, 4})
                                  [k]))
                  .show();
              break;
            case 7:
              about();
              break;
            case 6:
              settings();
              break;
            case 4:
              picker();
          }
          return true;
        });
    m.show();
  }

  void jump() {
    EditText e = new EditText(this);
    e.setInputType(2);
    e.setHint(getString(R.string.range) + doc.pages);
    e.setText("" + (current() + 1));
    e.selectAll();
    pad(e, 24, 12);
    AlertDialog a =
        new AlertDialog.Builder(this)
            .setTitle(
                doc.pdf == null && !doc.mapped
                    ? getString(R.string.estimated_page)
                    : getString(R.string.page))
            .setView(e)
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.go), null)
            .create();
    a.setOnShowListener(
        x ->
            a.getButton(-1)
                .setOnClickListener(
                    v -> {
                      try {
                        int n = Integer.parseInt(e.getText().toString());
                        if (n > 0 && n <= doc.pages) {
                          a.dismiss();
                          go(n - 1);
                          return;
                        }
                      } catch (Exception ignored) {
                      }
                      e.setError(e.getHint());
                    }));
    a.getWindow().setSoftInputMode(5);
    a.show();
    e.requestFocus();
  }

  int pending = -1, pendingHeading = -1;

  void go(int n) {
    if (n < 0 || n >= doc.pages) {
      say(n < 0 ? getString(R.string.start) : getString(R.string.end));
      return;
    }
    move(doc.first(n), 0);
  }

  void move(int row, int top) {
    doc.preferred = doc.page(row);
    pendingHeading = -1;
    pending = row;
    list.setSelectionFromTop(row, top);
    updateNumber();
    int seq = rev;
    list.post(
        () -> {
          if (rev == seq) focusRow(row);
        });
  }

  View headingView(View v, int offset) {
    if (Integer.valueOf(offset).equals(v.getTag(R.string.contents))) return v;
    if (v instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) v;
      for (int i = 0; i < group.getChildCount(); i++) {
        View result = headingView(group.getChildAt(i), offset);
        if (result != null) return result;
      }
    }
    return null;
  }

  void focusRow(int row) {
    if (row != pending || list == null) return;
    View child = list.getChildAt(row - list.getFirstVisiblePosition());
    if (child == null) return;
    if (child instanceof ContentRow) child = ((ContentRow) child).content();
    if (child instanceof TableLine && ((TableLine) child).target != null)
      child = ((TableLine) child).target;
    if (pendingHeading >= 0) {
      View target = headingView(child, pendingHeading);
      if (target == null) return;
      if (!target.isLaidOut()) {
        target.addOnLayoutChangeListener(
            new View.OnLayoutChangeListener() {
              public void onLayoutChange(
                  View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                v.post(
                    () -> {
                      if (v.isAttachedToWindow() && pendingHeading >= 0) focusRow(row);
                    });
              }
            });
        return;
      }
      pendingHeading = -1;
      pending = -1;
      if (child instanceof Sheet) {
        Sheet sheet = (Sheet) child;
        list.pan = Math.max(0, Math.min(sheet.width - list.getWidth(), target.getLeft() - dp(18)));
        for (int i = 0; i < list.getChildCount(); i++)
          if (list.getChildAt(i) instanceof Sheet) ((Sheet) list.getChildAt(i)).shift();
      }
      Rect rect = new Rect();
      target.getDrawingRect(rect);
      list.offsetDescendantRectToMyCoords(target, rect);
      list.scrollListBy(Math.max(0, rect.top - dp(24)));
      target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
      return;
    }
    if (child instanceof Flow) child = focusTarget(child);
    if (child instanceof Sheet) {
      Sheet sh = (Sheet) child;
      if (sh.layer.getText().length() == 0) return;
      child = sh.overlay.getChildCount() > 0 ? focusTarget(sh.overlay) : sh.layer;
    }
    pending = -1;
    child.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
  }

  int hit = -1, which, until;
  volatile int findSeq;
  String term = "";

  void searchBar() {
    searching = true;
    bar.removeAllViews();
    icon(bar, "close", getString(R.string.close_search), this::normalBar);
    field = new EditText(this);
    field.setSingleLine();
    field.setHint(getString(R.string.find));
    field.setImeOptions(3);
    field.setInputType(1 | 524288);
    field.setTextSize(17);
    field.setMinHeight(dp(48));
    flex(bar, field);
    field.setOnEditorActionListener(
        (v, a, e) -> {
          find(1);
          return true;
        });
    icon(bar, "prev", getString(R.string.previous_result), () -> find(-1));
    icon(bar, "next", getString(R.string.next_result), () -> find(1));
    field.requestFocus();
    EditText f = field;
    f.post(
        () ->
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .showSoftInput(f, 1));
  }

  void find(int dir) {
    String q = field.getText().toString().trim();
    if (q.isEmpty()) {
      field.setError(getString(R.string.enter_text));
      return;
    }
    getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(field.getWindowToken(), 0);
    Doc d = doc;
    boolean same = hit >= 0 && term.equals(q);
    int start = same ? hit : position(),
        from = same ? (dir > 0 ? until : which - 1) : (dir > 0 ? 0 : Integer.MAX_VALUE);
    int seq = ++findSeq;
    seek(d, q, dir, start, from, 0, seq);
  }

  void seek(Doc d, String q, int dir, int start, int from, int step, int seq) {
    io.execute(
        () -> {
          int n = d.count(), k = step;
          for (; k <= n && seq == findSeq; k++) {
            int r = (start + dir * k + n) % n;
            String s;
            try {
              s = d.pdf == null ? d.rows.get(r).text : d.extract(r);
            } catch (Exception e) {
              continue;
            }
            int p = k == 0 ? from : dir == 1 ? 0 : s.length();
            if (dir < 0) p = Math.min(s.length() - q.length(), p);
            for (; p >= 0 && p <= s.length() - q.length(); p += dir)
              if (s.regionMatches(true, p, q, 0, q.length())) {
                int index = p;
                runOnUiThread(
                    () -> {
                      if (seq != findSeq) return;
                      term = q;
                      hit = r;
                      which = index;
                      until = index + q.length();
                      adapter.notifyDataSetChanged();
                      move(r, 0);
                      String context =
                          s.substring(Math.max(0, index - 28), Math.min(s.length(), until + 45));
                      say(getString(R.string.page_prefix) + (d.page(r) + 1) + ". " + context);
                    });
                return;
              }
            if (d.pdf != null && k < n && seq == findSeq && !io.isShutdown()) {
              seek(d, q, dir, start, from, k + 1, seq);
              return;
            }
          }
          runOnUiThread(
              () -> {
                if (seq == findSeq) {
                  hit = -1;
                  adapter.notifyDataSetChanged();
                  toast(getString(R.string.not_found));
                }
              });
        });
  }

  void zoom(float factor) {
    Doc d = doc;
    int r = position();
    float z = Math.max(!d.paper() ? .75f : .80f, Math.min(!d.paper() ? 3 : 4, factor));
    View first = list.getChildAt(0);
    int off = first == null ? 0 : first.getTop();
    if (d.simple
        && d.pdf != null
        && d.preferred >= 0
        && d.preferred < d.count()
        && d.preferred != r) {
      r = d.preferred;
      off = 0;
    }
    float scale = z / d.zoom;
    d.zoom = z;
    list.pan =
        Math.max(
            0,
            Math.min(
                list.getWidth() * (z - 1),
                (list.pan + list.getWidth() / 2f) * scale - list.getWidth() / 2f));
    adapter.notifyDataSetChanged();
    list.setSelectionFromTop(r, Math.round(off * scale));
    say(getString(R.string.zoom_prefix) + Math.round(z * 100) + getString(R.string.percent));
  }

  class ReaderList extends ListView {
    public CharSequence getAccessibilityClassName() {
      return "android.widget.ScrollView";
    }

    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
      super.onInitializeAccessibilityNodeInfo(info);
      info.setClassName(getAccessibilityClassName());
      info.setCollectionInfo(null);
      boolean up = canScrollVertically(-1), down = canScrollVertically(1);
      info.setScrollable(up || down);
      if (up) {
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP);
      }
      if (down) {
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN);
      }
    }

    public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
      super.onInitializeAccessibilityEvent(event);
      event.setClassName(getAccessibilityClassName());
      if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
        event.setScrollable(true);
        event.setItemCount(getCount());
        event.setFromIndex(getFirstVisiblePosition());
        event.setToIndex(getLastVisiblePosition());
      }
    }

    float pan, desired;
    boolean pinch;
    Sheet selectedSheet;
    int selectionHandle = -1;
    ScaleGestureDetector sg;
    GestureDetector taps;

    ReaderList() {
      super(Main.this);
      setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
      sg =
          new ScaleGestureDetector(
              Main.this,
              new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                public boolean onScaleBegin(ScaleGestureDetector g) {
                  pinch = true;
                  desired = doc.zoom;
                  return true;
                }

                public boolean onScale(ScaleGestureDetector g) {
                  desired *= g.getScaleFactor();
                  if (Math.abs(desired - doc.zoom) > .12f) zoom(desired);
                  return true;
                }

                public void onScaleEnd(ScaleGestureDetector g) {
                  zoom(desired);
                }
              });
      sg.setQuickScaleEnabled(false);
      taps =
          new GestureDetector(
              Main.this,
              new GestureDetector.SimpleOnGestureListener() {
                public boolean onDown(MotionEvent e) {
                  return true;
                }

                public void onLongPress(MotionEvent e) {
                  if (list != ReaderList.this || doc == null || !doc.paper() || pinch) return;
                  for (int i = 0; i < getChildCount(); i++) {
                    if (!(getChildAt(i) instanceof Sheet)) continue;
                    Sheet sh = (Sheet) getChildAt(i);
                    float x = e.getX() - sh.getLeft(), y = e.getY() - sh.getTop();
                    if (sh.done
                        && y >= 0
                        && y < sh.height
                        && x >= sh.image.getTranslationX()
                        && x < sh.image.getTranslationX() + sh.width) {
                      sh.beginRange(x, y);
                      return;
                    }
                  }
                }

                public boolean onSingleTapConfirmed(MotionEvent e) {
                  if (list != ReaderList.this || doc == null || !doc.paper() || pinch) return false;
                  for (int i = 0; i < getChildCount(); i++) {
                    if (!(getChildAt(i) instanceof Sheet)) continue;
                    Sheet sh = (Sheet) getChildAt(i);
                    if (sh.linkMap == null || sh.width == 0 || sh.height == 0) continue;
                    float x = (e.getX() - sh.getLeft() - sh.image.getTranslationX()) / sh.width;
                    float y = (e.getY() - sh.getTop()) / sh.height;
                    for (PdfLinks.Area a : sh.linkMap.areas)
                      if (a.rect.contains(x, y)) {
                        follow(a.target);
                        return true;
                      }
                  }
                  return false;
                }

                public boolean onDoubleTap(MotionEvent e) {
                  zoom(doc.zoom > 1.05f ? 1 : 1.75f);
                  return true;
                }

                public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                  if (!pinch && doc.paper() && doc.zoom > 1) {
                    pan = Math.max(0, Math.min(getWidth() * (doc.zoom - 1), pan + dx));
                    for (int i = 0; i < getChildCount(); i++)
                      if (getChildAt(i) instanceof Sheet) ((Sheet) getChildAt(i)).shift();
                  }
                  return false;
                }
              });
    }

    public boolean dispatchTouchEvent(MotionEvent e) {
      if (list != this || doc == null) return super.dispatchTouchEvent(e);
      int kind = e.getActionMasked();
      if (selectedSheet != null) {
        Sheet sh = selectedSheet;
        float x = e.getX() - sh.getLeft(), y = e.getY() - sh.getTop();
        if (kind == MotionEvent.ACTION_DOWN && sh.range != null) {
          selectionHandle = PdfSelection.handleHit(sh, sh.range, sh.pageMatrix(), x, y);
          if (selectionHandle >= 0) return true;
          sh.endRange();
        } else if (selectionHandle >= 0) {
          if (kind == MotionEvent.ACTION_MOVE || kind == MotionEvent.ACTION_UP)
            sh.updateRange(x, y, selectionHandle == 0);
          if (kind == MotionEvent.ACTION_UP
              || kind == MotionEvent.ACTION_CANCEL
              || kind == MotionEvent.ACTION_POINTER_DOWN) selectionHandle = -1;
          return true;
        }
      }
      if (e.getActionMasked() == 0) {
        pinch = false;
        if (canScrollVertically(-1) || canScrollVertically(1)) doc.preferred = -1;
      }
      sg.onTouchEvent(e);
      if (!pinch) taps.onTouchEvent(e);
      if (pinch) {
        if (e.getActionMasked() == 5) {
          MotionEvent cancel = MotionEvent.obtain(e);
          cancel.setAction(3);
          super.dispatchTouchEvent(cancel);
          cancel.recycle();
        }
        return true;
      }
      return super.dispatchTouchEvent(e);
    }

    public boolean performAccessibilityAction(int action, Bundle args) {
      int dir =
          action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                  || action == android.R.id.accessibilityActionScrollDown
              ? 1
              : action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                      || action == android.R.id.accessibilityActionScrollUp
                  ? -1
                  : 0;
      if (doc != null && list == this && dir != 0) {
        if (!canScrollVertically(dir) || getChildCount() == 0) return false;
        doc.preferred = -1;
        int first = getFirstVisiblePosition(), y = getChildAt(0).getTop();
        int step = Math.max(1, getHeight() - dp(48)) * dir;
        scrollListBy(step);
        if (getChildCount() == 0) return false;
        int delta = first == getFirstVisiblePosition() ? y - getChildAt(0).getTop() : step;
        if (delta == 0) return false;
        // ListView suppresses scroll events when a tall child stays on screen.
        AccessibilityEvent scroll =
            AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_SCROLLED);
        onInitializeAccessibilityEvent(scroll);
        scroll.setScrollDeltaY(delta);
        sendAccessibilityEventUnchecked(scroll);
        return true;
      }
      return super.performAccessibilityAction(action, args);
    }

    protected void onSizeChanged(int w, int h, int old, int oh) {
      super.onSizeChanged(w, h, old, oh);
      if (w != old && old > 0)
        post(
            () -> {
              if (list == this) {
                pan = pan * w / old;
                adapter.notifyDataSetChanged();
              }
            });
    }
  }

  void toggleMode() {
    Doc d = doc;
    int first = position(), n = current(), r = d.pdf != null ? n : first;
    if (d.pdf == null && d.page(r) != n) r = d.first(n);
    d.preferred = n;
    int off =
        d.pdf != null || r != first || list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
    float old = d.zoom;
    d.zoom = d.otherZoom;
    d.otherZoom = old;
    d.simple = !d.simple;
    list.pan = 0;
    normalBar();
    list.setBackgroundColor(d.paper() ? oled ? Color.BLACK : color("D4DDD9", "090D0C") : readingBg);
    list.setAdapter(adapter = new Pages(d));
    list.setSelectionFromTop(r, off);
    String msg =
        d.simple
            ? getString(R.string.text_mode)
            : d.pdf != null ? getString(R.string.original) : getString(R.string.formatted);
    toast(msg);
    list.post(
        () -> {
          if (doc == d) {
            updateNumber();
            remember();
          }
        });
  }

  SpannableString paintText(String s, int row, int offset, Rich.Block b, boolean plain) {
    SpannableString span = new SpannableString(s);
    if (!plain && b != null) {
      for (Rich.Run r : b.runs) {
        int a = Math.max(0, r.a - offset), e = Math.min(s.length(), r.b - offset);
        if (a >= e) continue;
        int bits = r.s.bits;
        if ((bits & 3) != 0) span.setSpan(new StyleSpan(bits & 3), a, e, 33);
        if ((bits & 4) != 0) span.setSpan(new UnderlineSpan(), a, e, 33);
        if ((bits & 8) != 0) span.setSpan(new StrikethroughSpan(), a, e, 33);
        if (r.s.sz > 0)
          span.setSpan(new RelativeSizeSpan(Math.max(.8f, Math.min(2.4f, r.s.sz / 24f))), a, e, 33);
        if (!customPalette && r.s.color >= 0) {
          int c = 0xff000000 | r.s.color;
          if (contrast(c, readingBg) >= 4.5) span.setSpan(new ForegroundColorSpan(c), a, e, 33);
        }
      }
    }
    int a = Math.max(0, which - offset), e = Math.min(s.length(), until - offset);
    if (hit == row && e > a) {
      span.setSpan(new BackgroundColorSpan(col("FFE183")), a, e, 33);
      span.setSpan(new ForegroundColorSpan(Color.BLACK), a, e, 33);
    }
    return span;
  }

  void bringMatch(TextView t, int row, int start) {
    if (hit != row || pending != row || which < start || which >= start + t.length()) return;
    int idx = which - start;
    Doc d = doc;
    t.post(
        () -> {
          if (doc != d
              || hit != row
              || t.getLayout() == null
              || idx >= t.length()
              || !t.isAttachedToWindow()) return;
          int y = t.getLayout().getLineTop(t.getLayout().getLineForOffset(idx));
          if (y > list.getHeight() / 2) list.setSelectionFromTop(row, -y + dp(36));
        });
  }

  static class Semantic {
    final PdfTags.Page page;
    PdfLinks urls = new PdfLinks();
    final ArrayList<RectF> bounds = new ArrayList<>();

    Semantic(PdfTags.Page p) {
      page = p;
    }
  }

  static Semantic inspect(Doc d, PdfRenderer.Page pg, String text) {
    int n = pg.getIndex();
    Semantic existing = d.structures.get(n);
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
    Semantic sem = new Semantic(result);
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

  void tableInfo(View v, int rows, int cols) {
    v.setImportantForAccessibility(1);
    v.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(view, info);
            info.setClassName("android.widget.TableLayout");
            info.setCollectionInfo(
                new AccessibilityNodeInfo.CollectionInfo.Builder()
                    .setRowCount(rows)
                    .setColumnCount(cols)
                    .build());
          }
        });
  }

  void cellInfo(View v, int row, int col, int span, boolean header) {
    v.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(view, info);
            info.setCollectionItemInfo(
                new AccessibilityNodeInfo.CollectionItemInfo.Builder()
                    .setRowIndex(row)
                    .setRowSpan(1)
                    .setColumnIndex(col)
                    .setColumnSpan(span)
                    .setHeading(header)
                    .build());
          }
        });
  }

  void semanticViews(Doc d, int n, String text, Semantic sem, ViewGroup parent, int w, int h) {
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
              ? (getString(R.string.image)
                  + (r.alt == null || r.alt.trim().isEmpty() ? "" : ". " + r.alt))
              : text.substring(p.start, p.end).trim();
      if (part.isEmpty() && !cell) continue;
      boolean active = hit == n && which >= p.start && which < p.end;
      TextView t =
          label(
              "",
              (header ? 23 : 18) * d.zoom,
              overlay ? Color.TRANSPARENT : readingInk,
              header || cell && r.kind.equals("/TH"));
      t.setImportantForAccessibility(1);
      t.setAccessibilityHeading(header);
      if (header) t.setTag(R.string.contents, p.start);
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
            block.append(paintText(text.substring(a, b), n, a, null, true));
            for (Refs.Link l : sem.urls.links) {
              int begin = Math.max(l.start, a), end = Math.min(l.end, b);
              if (begin < end) links.add(new Refs.Link(base + begin - a, base + end - a, l.target));
            }
            if (hit == n && which >= a && which < b) active = true;
            last = k;
          }
          index = last;
          bindText(t, block, links, 0, false);
        } else
          pdfText(t, overlay ? part : paintText(part, n, offset, null, true), sem, offset, overlay);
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
            grid = new FrameLayout(this);
            parent.addView(grid, M, M);
          } else {
            HorizontalScrollView sc = new HorizontalScrollView(this);
            sc.setImportantForAccessibility(2);
            grid = box(true);
            sc.addView(grid);
            sc.setFillViewport(true);
            parent.addView(sc, M, W);
          }
          tableInfo(grid, r.rows, r.cols);
          grids.put(r.table, grid);
        }
        cellInfo(t, r.row, r.col, r.span, r.kind.equals("/TH"));
        if (overlay) dest = grid;
        else {
          long key = ((long) r.table << 32) | r.row;
          LinearLayout tr = tableRows.get(key);
          if (tr == null) {
            tr = box(false);
            tr.setImportantForAccessibility(2);
            grid.addView(tr, M, W);
            tableRows.put(key, tr);
          }
          dest = tr;
        }
      }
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
        pad(t, cell ? 10 : 0, 9);
        if (cell) {
          t.setBackground(round(readingBg, 0));
          GradientDrawable border = round(0, 0);
          border.setStroke(1, readingInk);
          t.setForeground(border);
          dest.addView(t, new LinearLayout.LayoutParams(dp(140 * d.zoom) * r.span, M));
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

  View focusTarget(View v) {
    View match = v.findViewWithTag("match");
    if (match != null) return match;
    while (v instanceof ViewGroup && ((ViewGroup) v).getChildCount() > 0)
      v = ((ViewGroup) v).getChildAt(0);
    return v;
  }

  class Flow extends LinearLayout {
    int page = -1;

    Flow() {
      super(Main.this);
      setOrientation(VERTICAL);
      setImportantForAccessibility(2);
      pad(this, 20, 20);
      setMinimumHeight(dp(120));
    }

    void load(Doc d, int n) {
      page = n;
      String saved = d.flowCache.get(n);
      if (saved != null && d.structures.get(n) != null) {
        show(d, n, saved);
        return;
      }
      removeAllViews();
      addView(
          label(getString(R.string.page_prefix) + (n + 1) + "…", 18 * d.zoom, readingInk, false));
      if (!d.requested.add(n)) return;
      io.execute(
          () -> {
            if (doc != d) return;
            String result = "";
            try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
              result = d.extract(pg);
              inspect(d, pg, result);
            } catch (Exception | OutOfMemoryError ignored) {
            }
            String s = result;
            runOnUiThread(
                () -> {
                  if (doc != d) return;
                  d.requested.remove(n);
                  d.flowCache.put(n, s);
                  if (!d.simple) return;
                  for (int k = 0; k < list.getChildCount(); k++) {
                    View v = list.getChildAt(k);
                    if (v instanceof ContentRow) v = ((ContentRow) v).content();
                    if (v instanceof Flow && ((Flow) v).page == n) ((Flow) v).show(d, n, s);
                  }
                });
          });
    }

    void show(Doc d, int n, String s) {
      Semantic sem = d.structures.get(n);
      if (sem != null && !sem.page.parts.isEmpty()) {
        semanticViews(d, n, s, sem, this, 0, 0);
        if (pending == n && hit == n)
          post(
              () -> {
                if (doc == d && page == n) {
                  View v = focusTarget(this);
                  v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), dp(50)), true);
                }
              });
      } else {
        removeAllViews();
        TextView t = label("", 18 * d.zoom, readingInk, false);
        t.setImportantForAccessibility(1);
        t.setLineSpacing(0, 1.22f);
        pdfText(
            t,
            paintText(
                s.isEmpty()
                    ? getString(R.string.page_prefix) + (n + 1) + getString(R.string.no_text)
                    : s,
                n,
                0,
                null,
                true),
            sem,
            0,
            false);
        addView(t, M, W);
        bringMatch(t, n, 0);
      }
      extras(d, n, sem, this, 0, 0);
      if (pending == n)
        post(
            () -> {
              if (doc == d && page == n && d.simple) focusRow(n);
            });
    }
  }

  class Picture extends ImageView {
    String key;

    Picture() {
      super(Main.this);
      setAdjustViewBounds(true);
      setScaleType(ScaleType.FIT_CENTER);
      pad(this, 6, 6);
    }

    void bind(Doc d, String id, String alt, int width) {
      setContentDescription(
          alt == null || alt.trim().isEmpty()
              ? getString(R.string.image)
              : getString(R.string.image_prefix) + alt);
      setImportantForAccessibility(1);
      setMaxHeight(
          Math.max(
              dp(120), (int) (getResources().getDisplayMetrics().heightPixels * .82f * d.zoom)));
      setMinimumHeight(dp(48));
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
      io.execute(
          () -> {
            if (doc != d || !id.equals(key)) return;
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
            runOnUiThread(
                () -> {
                  if (doc == d && id.equals(key)) {
                    if (result == null) missing();
                    else setImageBitmap(result);
                  }
                });
          });
    }

    void missing() {
      setImageResource(android.R.drawable.ic_menu_gallery);
      setContentDescription(getContentDescription() + getString(R.string.bad_image));
    }
  }

  class TableLine extends HorizontalScrollView {
    LinearLayout strip;
    Rich.Grid grid;
    View target;
    boolean syncing;

    TableLine() {
      super(Main.this);
      strip = box(true);
      strip.setGravity(Gravity.TOP);
      strip.setBackgroundColor(customPalette ? readingInk : line);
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
      if (syncing || grid == null || list == null || getWidth() == 0) return;
      grid.scroll = x;
      for (int i = 0; i < list.getChildCount(); i++) {
        View v = list.getChildAt(i);
        if (v instanceof TableLine && v != this && ((TableLine) v).grid == grid)
          ((TableLine) v).shiftTo(x);
      }
    }

    void bind(Doc d, int row, int width) {
      Book.Row r = d.rows.get(row);
      Rich.Block first = r.block;
      grid = first.grid;
      strip.removeAllViews();
      target = null;
      int cols = Math.max(1, grid.cols), full = Math.max(width, cols * dp(108 * d.zoom)), sum = 0;
      if (grid.widths.size() == cols) for (int w : grid.widths) sum += w;
      for (Rich.Block b : first.tableRows) {
        int rowIndex = strip.getChildCount();
        LinearLayout tr = box(false);
        tr.setGravity(Gravity.TOP);
        tr.setImportantForAccessibility(2);
        strip.addView(tr, M, W);
        for (Rich.Cell c : b.cells) {
          int cellWidth = full * c.span / cols;
          if (sum > 0) {
            int units = 0;
            for (int k = c.col; k < Math.min(cols, c.col + c.span); k++)
              units += grid.widths.get(k);
            cellWidth = Math.max(dp(76), Math.round(full * (units / (float) sum)));
          }
          int color = customPalette ? readingBg : b.header ? tint : b.tr % 2 == 0 ? bg : card;
          if (!customPalette && !night && c.bg >= 0 && Color.luminance(0xff000000 | c.bg) > .56f)
            color = 0xff000000 | c.bg;
          LinearLayout group = box(true);
          group.setImportantForAccessibility(2);
          group.setBackgroundColor(color);
          pad(group, 10, 9);
          int end = Math.min(r.text.length(), c.at + c.len);
          String value = r.text.substring(Math.min(end, c.at), end);
          TextView t = label("", 16 * d.zoom, readingInk, b.header);
          t.setImportantForAccessibility(1);
          bindText(
              t,
              value.isEmpty() ? "—" : paintText(value, row, c.at, b, false),
              r.links,
              c.at,
              false);
          t.setMinHeight(dp(30));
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
          if (c.image != null) {
            Picture pic = new Picture();
            pic.bind(d, c.image, c.alt, cellWidth);
            group.addView(pic, M, W);
          }
          group.addView(t, M, W);
          LinearLayout.LayoutParams lp =
              new LinearLayout.LayoutParams(Math.max(dp(42), cellWidth - 1), M);
          lp.rightMargin = 1;
          lp.bottomMargin = 1;
          tr.addView(group, lp);
          if (target == null || hit == row && which >= c.at && which < end) target = t;
        }
      }
      post(
          () -> {
            if (doc == d && isAttachedToWindow()) {
              shiftTo(grid.scroll);
              if (hit == row && target != null)
                target.requestRectangleOnScreen(new Rect(0, 0, target.getWidth(), dp(44)), true);
            }
          });
    }
  }

  // Keep adapter item metadata away from semantic paragraph and image nodes.
  class ContentRow extends FrameLayout {
    ContentRow(View child) {
      super(Main.this);
      setImportantForAccessibility(2);
      addView(child, M, W);
    }

    View content() {
      return getChildAt(0);
    }
  }

  class Pages extends BaseAdapter {
    Doc d;

    Pages(Doc x) {
      d = x;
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
          v == null ? new ContentRow(label("", 18, readingInk, false)) : (ContentRow) v;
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
          dp(20 + (b == null ? 0 : Math.min(50, b.indent / 20))),
          dp(r.head ? 20 : 9),
          dp(20),
          dp(9));
      t.setTextColor(readingInk);
      bindText(t, paintText(r.text, i, 0, b, d.simple), r.links, 0, false);
      bringMatch(t, i, 0);
      return box;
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
      if (list.selectedSheet != null) list.selectedSheet.endRange();
      ReaderList host = list;
      host.selectedSheet = this;
      Doc d = doc;
      Point point = pdfPoint(x, y);
      int n = row, token = ++selectionVersion;
      io.execute(
          () -> {
            PdfSelection.Range found = null;
            if (doc == d && d.pdf != null) {
              try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
                found = PdfSelection.initial(pg, point);
              } catch (Exception ignored) {
              }
            }
            PdfSelection.Range result = found;
            runOnUiThread(
                () -> {
                  if (doc != d
                      || list != host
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
                          getString(R.string.share));
                });
          });
    }

    void updateRange(float x, float y, boolean start) {
      if (range == null) return;
      queuedPoint = pdfPoint(x, y - dp(7));
      queuedStart = start;
      readRange();
    }

    void readRange() {
      if (rangeBusy || queuedPoint == null || range == null) return;
      Point point = queuedPoint;
      boolean start = queuedStart;
      queuedPoint = null;
      rangeBusy = true;
      Doc d = doc;
      int n = row, token = selectionVersion;
      PdfSelection.Range before = range;
      io.execute(
          () -> {
            PdfSelection.Range found = null;
            if (d == doc && d.pdf != null) {
              try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
                found = PdfSelection.move(pg, before, start, point);
              } catch (Exception ignored) {
              }
            }
            PdfSelection.Range result = found;
            runOnUiThread(
                () -> {
                  rangeBusy = false;
                  if (token != selectionVersion || row != n || doc != d || range == null) return;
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
      if (list != null && list.selectedSheet == this) {
        list.selectedSheet = null;
        list.selectionHandle = -1;
      }
      invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
      super.dispatchDraw(canvas);
      if (range != null) PdfSelection.draw(canvas, this, range, pageMatrix(), accent);
    }

    @Override
    protected void onDetachedFromWindow() {
      endRange();
      super.onDetachedFromWindow();
    }

    // Real PDF hit testing uses the annotation rectangles, never approximate text bounds.
    public boolean onInterceptTouchEvent(MotionEvent event) {
      return true;
    }

    Sheet() {
      super(Main.this);
      setBackgroundColor(Color.TRANSPARENT);
      image = new ImageView(Main.this);
      image.setBackgroundColor(Color.WHITE);
      image.setImportantForAccessibility(2);
      image.setScaleType(ImageView.ScaleType.FIT_XY);
      addView(image);
      layer = label("", 10, Color.TRANSPARENT, false);
      layer.setImportantForAccessibility(1);
      layer.setIncludeFontPadding(false);
      layer.setSingleLine(false);
      addView(layer);
      overlay = new FrameLayout(Main.this);
      overlay.setImportantForAccessibility(2);
      addView(overlay);
      badge = label("", 12, muted, true);
      badge.setBackground(round(card, 9));
      pad(badge, 7, 3);
      badge.setImportantForAccessibility(2);
      FrameLayout.LayoutParams lp =
          new FrameLayout.LayoutParams(W, W, Gravity.RIGHT | Gravity.BOTTOM);
      lp.setMargins(0, 0, dp(9), dp(12));
      addView(badge, lp);
    }

    void shift() {
      if (list != null) {
        float side = Math.max(0, (list.getWidth() - width) / 2f);
        float tx = side - Math.min(list.pan, Math.max(0, width - list.getWidth()));
        image.setTranslationX(tx);
        layer.setTranslationX(tx);
        overlay.setTranslationX(tx);
        badge.setTranslationX(-side);
      }
    }

    void resize(int h) {
      height = h;
      setLayoutParams(new AbsListView.LayoutParams(M, h + dp(10)));
      image.setLayoutParams(new FrameLayout.LayoutParams(width, h));
      layer.setLayoutParams(new FrameLayout.LayoutParams(width, h));
      overlay.setLayoutParams(new FrameLayout.LayoutParams(width, h));
      setPadding(0, 0, 0, dp(10));
      shift();
    }

    int lastHit = -1;
    String lastTerm = "";

    void bind(Doc d, int n, int w) {
      int wide = Math.round(w * d.zoom), sel = n == hit ? which : -1;
      if (row == n && wide == width && lastHit == sel && lastTerm.equals(term)) {
        shift();
        return;
      }
      endRange();
      int token = ++version;
      int old = row;
      row = n;
      width = wide;
      lastHit = sel;
      lastTerm = term;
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
      resize(pageHeight(wide, d.ratios[n]));
      if (w < 2) {
        row = -1;
        post(
            () -> {
              if (doc == d) adapter.notifyDataSetChanged();
            });
        return;
      }
      String query = sel >= 0 ? term : "";
      io.execute(
          () -> {
            if (doc != d || token != version || !d.paper()) return;
            try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
              float ratio = ratio(pg);
              int pw = pg.getWidth(), ph = pg.getHeight();
              int high = pageHeight(wide, ratio);
              float k =
                  Math.min(
                      Math.min(1f, 4096f / Math.max(wide, high)),
                      (float) Math.sqrt(4200000d / (wide * (double) high)));
              int bw = Math.max(1, (int) (wide * k)), bh = Math.max(1, (int) (high * k));
              Bitmap bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
              bm.eraseColor(Color.WHITE);
              pg.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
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
              Semantic sem = inspect(d, pg, text);
              String result = text;
              float target = scroll, tx = x;
              runOnUiThread(
                  () -> {
                    if (doc != d || token != version) return;
                    d.ratios[n] = ratio;
                    if (height != high) resize(high);
                    image.setImageBitmap(bm);
                    pdfWidth = pw;
                    pdfHeight = ph;
                    done = true;
                    String value =
                        result.isEmpty()
                            ? getString(R.string.page_prefix) + (n + 1) + getString(R.string.scan)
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
                    pdfText(layer, value, sem, 0, true);
                    semanticViews(d, n, result, sem, overlay, wide, high);
                    layer.setVisibility(overlay.getChildCount() > 0 ? INVISIBLE : VISIBLE);
                    extras(d, n, sem, overlay, wide, high);
                    if (result.isEmpty() && overlay.getChildCount() == 0)
                      badge.setText((n + 1) + getString(R.string.no_text_badge));
                    if (pending == n && sel >= 0 && d.paper()) {
                      list.pan =
                          Math.max(0, Math.min(width - list.getWidth(), tx * width - dp(24)));
                      shift();
                      list.setSelectionFromTop(n, Math.min(0, dp(68) - (int) (target * high)));
                    }
                    post(
                        () -> {
                          if (doc == d && token == version && d.paper()) focusRow(n);
                        });
                  });
            } catch (Exception | OutOfMemoryError e) {
              runOnUiThread(
                  () -> {
                    if (doc == d && version == token) {
                      issue(d, getString(R.string.rendering) + (n + 1), e);
                      badge.setText(getString(R.string.page_error) + (n + 1));
                      layer.setText(getString(R.string.render_failed) + (n + 1));
                    }
                  });
            }
          });
    }
  }
}
