package io.alex.listok;

import static io.alex.listok.Main.M;
import static io.alex.listok.Main.W;

import android.app.AlertDialog;
import android.net.Uri;
import android.os.Environment;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Home screen and recent-document rows. The Activity owns navigation. */
final class HomeScreen {
  private final Main reader;
  private final ReadingHistory history;
  private LinearLayout entries;
  private boolean rememberExternal;

  HomeScreen(Main reader, ReadingHistory history) {
    this.reader = reader;
    this.history = history;
  }

  void attach() {
    reader.setTitle(reader.getString(R.string.app_name));
    reader.root.setBackgroundColor(reader.bg);
    LinearLayout header = reader.box(false);
    reader.pad(header, 20, 14);
    TextView brand = reader.label(reader.getString(R.string.app_name), 30, reader.ink, true);
    brand.setAccessibilityHeading(true);
    reader.flex(header, brand);
    reader.icon(
        header,
        "menu",
        reader.getString(R.string.menu),
        () -> {
          PopupMenu m = new PopupMenu(reader, header.getChildAt(1));
          m.getMenu()
              .add(reader.getString(R.string.settings))
              .setOnMenuItemClickListener(
                  x -> {
                    reader.settings();
                    return true;
                  });
          m.getMenu()
              .add(reader.getString(R.string.clear_history))
              .setOnMenuItemClickListener(
                  x -> {
                    new AlertDialog.Builder(reader)
                        .setTitle(reader.getString(R.string.confirm_clear))
                        .setMessage(reader.getString(R.string.files_safe))
                        .setNegativeButton(reader.getString(R.string.cancel), null)
                        .setPositiveButton(
                            reader.getString(R.string.clear),
                            (a, b) -> {
                              history.clear();
                              reader.home();
                            })
                        .show();
                    return true;
                  });
          m.getMenu()
              .add(reader.getString(R.string.about))
              .setOnMenuItemClickListener(
                  x -> {
                    reader.about();
                    return true;
                  });
          m.getMenu()
              .add(R.string.exit_app)
              .setOnMenuItemClickListener(x -> {
                reader.exitApp();
                return true;
              });
          m.show();
        });
    reader.root.addView(header, M, W);
    ScrollView sc = new ScrollView(reader);
    entries = reader.box(true);
    reader.pad(entries, 18, 4);
    sc.addView(entries);
    reader.fill(reader.root, sc);
    LinearLayout footer = reader.box(true);
    reader.pad(footer, 20, 16);
    footer.addView(reader.button(reader.getString(R.string.open), reader::picker), M, W);
    reader.root.addView(footer, M, W);
    render();
  }

  void refreshStorageIndicators() {
    if (rememberExternal != Environment.isExternalStorageManager()) render();
  }

  void render() {
    rememberExternal = Environment.isExternalStorageManager();
    entries.removeAllViews();
    JSONArray h = history.entries();
    if (h.length() == 0) {
      LinearLayout empty = reader.box(true);
      empty.setGravity(Gravity.CENTER);
      reader.pad(empty, 20, 48);
      ImageView logo = new ImageView(reader);
      logo.setImageDrawable(reader.getApplicationInfo().loadIcon(reader.getPackageManager()));
      logo.setBackground(reader.round(reader.accent, 22));
      logo.setClipToOutline(true);
      empty.addView(logo, reader.dp(80), reader.dp(80));
      TextView t = reader.label(reader.getString(R.string.first), 23, reader.ink, true);
      reader.pad(t, 0, 16);
      t.setGravity(17);
      empty.addView(t);
      t = reader.label(reader.getString(R.string.welcome), 16, reader.muted, false);
      t.setGravity(17);
      t.setLineSpacing(0, 1.16f);
      empty.addView(t);
      entries.addView(empty, M, W);
      return;
    }
    TextView t = reader.label(reader.getString(R.string.recent), 18, reader.muted, true);
    reader.pad(t, 4, 10);
    t.setAccessibilityHeading(true);
    entries.addView(t);
    for (int i = 0; i < h.length(); i++) {
      JSONObject j = h.optJSONObject(i);
      String s = j.optString("uri"),
          name = j.optString("name"),
          type = j.optString("type").toUpperCase(Locale.ROOT);
      LinearLayout row = reader.box(false);
      row.setBackground(reader.round(reader.card, 20));
      reader.pad(row, 4, 4);
      LinearLayout open = reader.box(false);
      reader.action(open, 0, 16, () -> reader.open(Uri.parse(s), 0, null, true));
      reader.pad(open, 10, 12);
      TextView tag = reader.label(type, 12, reader.accent, true);
      tag.setBackground(reader.round(reader.tint, 12));
      tag.setGravity(17);
      tag.setMaxLines(1);
      tag.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, 2);
      open.addView(tag, reader.dp(54), reader.dp(52));
      LinearLayout info = reader.box(true);
      reader.pad(info, 12, 0);
      TextView title = reader.label(name, 17, reader.ink, true);
      title.setMaxLines(2);
      title.setEllipsize(TextUtils.TruncateAt.END);
      info.addView(title);
      String detail =
          ((j.optBoolean("providerOnly") || !rememberExternal) ? reader.getString(R.string.temporary) : "")
              + reader.getString(R.string.page_short)
              + j.optInt("page")
              + reader.getString(R.string.of)
              + j.optInt("pages");
      TextView desc = reader.label(detail, 14, reader.muted, false);
      desc.setPadding(0, reader.dp(4), 0, 0);
      info.addView(desc);
      info.setImportantForAccessibility(4);
      tag.setImportantForAccessibility(2);
      open.setContentDescription(name + ", " + detail);
      reader.flex(open, info);
      reader.flex(row, open);
      reader.icon(
          row,
          "menu",
          reader.getString(R.string.actions) + name,
          () -> {
            PopupMenu menu = new PopupMenu(reader, row.getChildAt(1));
            menu.getMenu()
                .add(reader.getString(R.string.remove))
                .setOnMenuItemClickListener(
                    x -> {
                      history.remove(s);
                      reader.home();
                      return true;
                    });
            menu.show();
          });
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(M, W);
      p.bottomMargin = reader.dp(10);
      entries.addView(row, p);
    }
  }

}
