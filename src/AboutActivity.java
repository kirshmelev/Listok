package io.alex.listok;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Standalone information screen. Web and email actions are delegated to other apps. */
public final class AboutActivity extends AppActivity {
  private static final String SUPPORT = "support@kirshmelev.ru";
  private static final String GITHUB = "https://github.com/kirshmelev/Listok";
  private static final String LATEST_APK = GITHUB + "/releases/latest/download/Listok.apk";
  private static final String DONATE = "https://web.tribute.tg/d/WAR";
  private static final String AUTHOR = "https://kirshmelev.ru/";

  private int ink, surface, accent, tint, bg;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    setTitle(R.string.about);
    bg = oled ? Color.BLACK : color("F5F8F6", "101513");
    ink = color("132C26", "EDF5F0");
    surface = oled ? Color.BLACK : color("FFFFFF", "1B2421");
    accent = color("00695B", "86DFCA");
    tint = color("D5F3E9", "22473D");

    LinearLayout root = vertical();
    root.setBackgroundColor(bg);
    root.setOnApplyWindowInsetsListener((view, insets) -> {
      Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
      return insets;
    });

    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setPadding(dp(12), dp(6), dp(18), dp(6));
    Button back = control(R.string.back, surface, ink, this::finish);
    bar.addView(back, -2, -2);
    TextView title = label(getString(R.string.about), 20, true, ink);
    title.setPaddingRelative(dp(12), 0, 0, 0);
    title.setAccessibilityHeading(true);
    bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(bar, -1, -2);

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    LinearLayout page = vertical();
    page.setPadding(dp(20), dp(12), dp(20), dp(24));
    page.addView(label(getString(R.string.app_name), 32, true, ink), -1, -2);
    page.addView(label(getString(R.string.about_version, versionName()), 15, false,
        color("48615A", "B0C7BF")), -1, -2);
    TextView description = label(getString(R.string.about_text), 16, false, ink);
    description.setPadding(0, dp(12), 0, dp(14));
    page.addView(description, -1, -2);

    add(page, R.string.about_download, accent, night ? bg : Color.WHITE, () -> openExternal(LATEST_APK));
    add(page, R.string.about_github, tint, ink, () -> openExternal(GITHUB));
    add(page, R.string.about_donate, tint, ink, () -> openExternal(DONATE));
    add(page, R.string.author, surface, ink, () -> openExternal(AUTHOR));
    add(page, R.string.privacy, surface, ink,
        () -> msg(getString(R.string.privacy), getString(R.string.privacy_text)));
    add(page, R.string.feedback, surface, ink, this::feedback);

    scroll.addView(page, -1, -2);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    setContentView(root);
  }

  private LinearLayout vertical() {
    LinearLayout layout = new LinearLayout(this);
    layout.setOrientation(LinearLayout.VERTICAL);
    return layout;
  }

  private TextView label(CharSequence text, int size, boolean medium, int foreground) {
    TextView label = new TextView(this);
    label.setText(text);
    label.setTextSize(size);
    label.setTextColor(foreground);
    if (medium) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return label;
  }

  private Button control(int title, int background, int foreground, Runnable open) {
    Button button = new Button(this);
    button.setAllCaps(false);
    button.setText(title);
    button.setTextColor(foreground);
    button.setTextSize(15);
    button.setMinHeight(dp(48));
    button.setPadding(dp(14), dp(10), dp(14), dp(10));
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(background);
    shape.setCornerRadius(dp(14));
    int pressed = (foreground & 0x00ffffff) | 0x26000000;
    button.setBackgroundTintList(null);
    button.setBackground(new RippleDrawable(ColorStateList.valueOf(pressed), shape, null));
    int outlineWidth = !night && background != accent ? dp(1) : 0;
    shape.setStroke(outlineWidth, Main.LIGHT_CONTROL_OUTLINE);
    button.setOnFocusChangeListener(
        (v, focused) -> shape.setStroke(focused ? dp(2) : outlineWidth,
            focused ? foreground : Main.LIGHT_CONTROL_OUTLINE));
    button.setOnClickListener(v -> open.run());
    return button;
  }

  private void add(LinearLayout page, int title, int background, int foreground, Runnable open) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = dp(8);
    page.addView(control(title, background, foreground, open), p);
  }

  private void feedback() {
    SharedPreferences prefs = getSharedPreferences("local", MODE_PRIVATE);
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

}
