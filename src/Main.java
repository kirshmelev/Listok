package io.alex.listok;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.graphics.pdf.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.text.format.Formatter;
import android.text.style.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import io.alex.listok.ReaderPages.ContentRow;
import io.alex.listok.ReaderPages.Flow;
import io.alex.listok.ReaderPages.Sheet;
import io.alex.listok.ReaderPages.TableLine;
import java.io.*;
import java.util.*;

public class Main extends Activity {
  static final int M = -1, W = -2;
  static final int STORAGE_SETTINGS = 43;
  CheckBox storageHistory;
  boolean storageIntro, storageSettingsPending;
  final DocumentWork io = new DocumentWork();
  final PdfPageViews pdfPageViews = new PdfPageViews(this);
  final DocumentSelection documentSelection = new DocumentSelection(this);
  ReadingHistory readingHistory;
  DocumentLoader documents;
  SharedPreferences prefs;
  LinearLayout root, bar, bottom;
  TextView number, caption;
  ReaderList list;
  ReaderPages adapter;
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
      return "2.4";
    }
  }

  String formatName(ReaderDocument d) {
    if (d == null
        || d.ext == null
        || !d.ext.matches("pdf|docx?|epub|fb2|xml|zip|odt|x?html?|txt|md|markdown|rtf"))
      return getString(R.string.undefined_format);
    return d.ext.equals("zip") ? "FB2.ZIP" : d.ext.toUpperCase(Locale.ROOT);
  }

  void issue(ReaderDocument d, String stage, Throwable e) {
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

  volatile int rev;
  volatile ReaderDocument doc;

  void remember() {
    ReaderDocument d = doc;
    if (d == null || list == null) return;
    int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
    readingHistory.remember(d, position(), top, current() + 1);
  }

  void clear() {
    documentSelection.stop();
    if (indexing != null) {
      indexing.dismiss();
      indexing = null;
    }
    returnPoint = null;
    remember();
    rev++;
    readingHistory.invalidate();
    findSeq++;
    searching = false;
    field = null;
    ReaderDocument d = doc;
    doc = null;
    if (list != null) list.setAdapter(null);
    list = null;
    adapter = null;
    root.removeAllViews();
    bar = bottom = null;
    number = caption = null;
    if (d != null) io.retire(d.work, d::release);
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
    readingHistory = new ReadingHistory(this, prefs);
    documents = new DocumentLoader(this);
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
    readingHistory.close();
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

  void pdfText(TextView t, CharSequence s, PdfPageStructure sem, int offset, boolean original) {
    bindText(t, s, sem == null ? Collections.emptyList() : sem.urls.links, offset, original);
  }

  void extras(ReaderDocument d, int n, PdfPageStructure sem, ViewGroup parent, int w, int h) {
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
    if (documentSelection.isActive()) {
      documentSelection.stop();
      return;
    }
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

  HomeScreen homeView;

  void home() {
    clear();
    homeView = new HomeScreen(this, readingHistory);
    homeView.attach();
    checkHistory();
  }

  void checkHistory() {
    if (!storageIntro) readingHistory.checkAvailability(() -> {
      if (homeView != null) homeView.render();
    });
  }

  String bytes(long n) {
    return n < 0 ? "" : Formatter.formatFileSize(this, n);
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
    ReaderDocument d = new ReaderDocument();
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
    readingHistory.restore(d, saved, fromHistory);
    boolean explicitHistoryOpen = fromHistory && saved == null;
    String previousSharedPath = fromHistory ? null : readingHistory.knownSharedPath(u);
    io.execute(
        d.work,
        () -> {
          try {
            if (documents.load(d, flags, () -> doc == d)) {
              if (d.sharedPath == null && SharedFiles.readable(this, previousSharedPath)) {
                d.sharedPath = previousSharedPath;
                d.remember = true;
              }
              runOnUiThread(() -> {
                if (token == rev) {
                  readingHistory.confirmedReadable(u);
                  showDoc(d);
                }
              });
            }
          } catch (Exception | OutOfMemoryError ex) {
            boolean unavailable = ex instanceof DocumentLoader.SourceUnavailable;
            Throwable cause = unavailable ? ex.getCause() : ex;
            String reason =
                cause instanceof SecurityException
                    ? getString(R.string.need_access)
                    : cause instanceof FileNotFoundException
                        ? getString(R.string.unavailable)
                        : ex instanceof IOException && knownError(ex) != null
                            ? knownError(ex)
                            : getString(R.string.read_failed);
            runOnUiThread(
                () -> {
                  if (token == rev) {
                    if (explicitHistoryOpen && unavailable) readingHistory.remove(u.toString());
                    home();
                    issue(d, getString(R.string.opening), cause);
                    msg(getString(R.string.failed), reason);
                  }
                });
          }
        });
  }

  int pageHeight(int width, float ratio) {
    return Math.max(1, Math.min(2000000, Math.round(width * ratio)));
  }

  int position() {
    return Math.min(doc.count() - 1, Math.max(0, list.getFirstVisiblePosition()));
  }

  void showDoc(ReaderDocument d) {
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
    adapter = new ReaderPages(this, d);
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
      int footer = v instanceof Sheet ? Math.max(0, v.getHeight() - ((Sheet) v).height) : 0;
      if (v.getBottom() - footer / 2 > middle)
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

  boolean hasContents(ReaderDocument d) {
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

  void openContents(ReaderDocument d) {
    withContents(d, () -> showContents(d));
  }

  void withContents(ReaderDocument d, Runnable ready) {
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
        d.work,
        () -> {
          List<PdfTags.Entry> entries = new ArrayList<>();
          HashSet<String> seen = new HashSet<>();
          for (int page : d.tags.headingPages) {
            if (cancelled.get() || doc != d) return;
            try (PdfRenderer.Page pg = d.pdf.openPage(page)) {
              String text = d.extract(pg);
              for (PdfTags.Part part : PdfPageStructure.inspect(d, pg, text).page.parts) {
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

  void showContents(ReaderDocument d) {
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
          ReaderDocument d = doc;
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
    ReaderDocument d = doc;
    boolean same = hit >= 0 && term.equals(q);
    int start = same ? hit : position(),
        from = same ? (dir > 0 ? until : which - 1) : (dir > 0 ? 0 : Integer.MAX_VALUE);
    int seq = ++findSeq;
    seek(d, q, dir, start, from, 0, seq);
  }

  void seek(ReaderDocument d, String q, int dir, int start, int from, int step, int seq) {
    io.execute(
        d.work,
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
            if (d.pdf != null && k < n && seq == findSeq) {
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
    ReaderDocument d = doc;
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

    @Override
    protected void dispatchDraw(Canvas canvas) {
      super.dispatchDraw(canvas);
      if (list == this) documentSelection.draw(canvas);
    }

    public boolean dispatchTouchEvent(MotionEvent e) {
      if (list != this || doc == null) return super.dispatchTouchEvent(e);
      if (!doc.paper() && documentSelection.touch(e)) return true;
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

  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    return documentSelection.keyboard(event) || super.dispatchKeyEvent(event);
  }

  void toggleMode() {
    documentSelection.stop();
    ReaderDocument d = doc;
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
    list.setAdapter(adapter = new ReaderPages(this, d));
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
    ReaderDocument d = doc;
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

  View focusTarget(View v) {
    View match = v.findViewWithTag("match");
    if (match != null) return match;
    while (v instanceof ViewGroup && ((ViewGroup) v).getChildCount() > 0)
      v = ((ViewGroup) v).getChildAt(0);
    return v;
  }
}
