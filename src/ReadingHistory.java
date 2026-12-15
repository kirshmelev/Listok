package io.alex.listok;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Local recent documents, positions and persisted grants; no reader UI dependencies. */
final class ReadingHistory {
  static final int LIMIT = 256;
  private final Context context;
  private final SharedPreferences prefs;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService checks = Executors.newSingleThreadExecutor();
  // UI owns writes; the worker exits when its snapshot has been invalidated.
  private volatile int generation;

  ReadingHistory(Context context, SharedPreferences prefs) {
    this.context = context;
    this.prefs = prefs;
  }

  void invalidate() {
    generation++;
  }

  void close() {
    invalidate();
    checks.shutdownNow();
  }

  void clear() {
    JSONArray h = entries();
    for (int k = 0; k < h.length(); k++) release(h.optJSONObject(k).optString("uri"));
    save(new JSONArray());
  }

  JSONArray entries() {
    try {
      return new JSONArray(prefs.getString("history", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  private void save(JSONArray h) {
    prefs.edit().putString("history", h.toString()).apply();
  }

  private void release(String s) {
    try {
      context.getContentResolver().releasePersistableUriPermission(Uri.parse(s), 1);
    } catch (Exception ignored) {
    }
  }

  void remove(String s) {
    JSONArray a = entries();
    for (int i = a.length() - 1; i >= 0; i--)
      if (a.optJSONObject(i).optString("uri").equals(s)) a.remove(i);
    save(a);
    release(s);
  }

  void remember(ReaderDocument d, int row, int top, int page) {
    try {
      JSONObject j =
          new JSONObject()
              .put("uri", d.uri.toString())
              .put("name", d.name)
              .put("type", d.ext)
              .put("mime", d.mime)
              .put("bytes", d.bytes)
              .put("temporary", !d.remember)
              .put("sharedPath", d.sharedPath)
              .put("row", row)
              .put("grouped", true)
              .put("top", top)
              .put("zoom", d.zoom)
              .put("otherZoom", d.otherZoom)
              .put("simple", d.simple)
              .put("page", page)
              .put("pages", d.pages);
      JSONArray a = entries(), next = new JSONArray().put(j);
      for (int i = 0; i < a.length(); i++) {
        JSONObject old = a.getJSONObject(i);
        String s = old.getString("uri");
        if (!s.equals(d.uri.toString())) {
          if (next.length() < LIMIT) next.put(old);
          else release(s);
        }
      }
      save(next);
    } catch (Exception ignored) {
    }
  }

  void restore(ReaderDocument d, Bundle saved, boolean fromHistory) {
    JSONArray h = entries();
    for (int i = 0; i < h.length(); i++) {
      JSONObject j = h.optJSONObject(i);
      if (j.optString("uri").equals(d.uri.toString())) {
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
  }

  void checkAvailability(Runnable onChanged) {
    int token = ++generation;
    JSONArray h = entries();
    if (h.length() == 0) return;
    checks.execute(
        () -> {
          ArrayList<String> gone = new ArrayList<>();
          boolean changed = false;
          Set<Uri> grants = new HashSet<>();
          for (UriPermission p : context.getContentResolver().getPersistedUriPermissions())
            if (p.isReadPermission()) grants.add(p.getUri());
          for (int k = h.length() - 1; k >= 0; k--) {
            if (generation != token) return;
            JSONObject j = h.optJSONObject(k);
            if (j == null) continue;
            String s = j.optString("uri");
            Uri uri = Uri.parse(s);
            boolean direct = SharedFiles.readable(context, j.optString("sharedPath"));
            try {
              if (!direct)
                try (AssetFileDescriptor fd = context.getContentResolver().openAssetFileDescriptor(uri, "r")) {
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
          if (changed) ui.post(
              () -> {
                if (token == generation) {
                  save(h);
                  for (String s : gone) release(s);
                  onChanged.run();
                }
              });
        });
  }

}
