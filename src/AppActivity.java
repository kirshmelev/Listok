package io.alex.listok;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/** Shared system theme and external-app handoff for the two native screens. */
abstract class AppActivity extends Activity {
  boolean oled, night;

  @Override
  protected void onCreate(Bundle state) {
    oled = getSharedPreferences("local", MODE_PRIVATE).getInt("theme", 0) == 3;
    if (oled) setTheme(R.style.AppOled);
    super.onCreate(state);
    night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        == Configuration.UI_MODE_NIGHT_YES;
  }

  protected void attachBaseContext(Context base) {
    super.attachBaseContext(base);
    int mode = base.getSharedPreferences("local", 0).getInt("theme", 0);
    if (mode != 0) {
      Configuration c = new Configuration();
      c.uiMode = mode >= 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
      applyOverrideConfiguration(c);
    }
  }

  int dp(float n) {
    return Math.round(getResources().getDisplayMetrics().density * n);
  }

  int col(String s) {
    return Color.parseColor("#" + s);
  }

  int color(String day, String dark) {
    return col(night ? dark : day);
  }

  String versionName() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (Exception ignored) {
      return "2.5";
    }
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

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  void msg(String t, String s) {
    new AlertDialog.Builder(this)
        .setTitle(t)
        .setMessage(s)
        .setPositiveButton(getString(R.string.close), null)
        .show();
  }

}
