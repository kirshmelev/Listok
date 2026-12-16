package io.alex.listok;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.system.Os;
import android.system.OsConstants;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Read-only fallback for files actually received from another app in shared storage. */
final class SharedFiles {
  private SharedFiles() {}

  static boolean wholeFile(AssetFileDescriptor asset, long size) {
    return asset.getStartOffset() == 0
        && (asset.getDeclaredLength() < 0 || asset.getDeclaredLength() == size);
  }

  // Use the path of a successfully opened descriptor, not a path or a display name supplied
  // by an intent/provider. Cloud streams, pipes and app-private files get no fallback.
  static String fromDescriptor(Context context, ParcelFileDescriptor fd) {
    try {
      if (!OsConstants.S_ISREG(Os.fstat(fd.getFileDescriptor()).st_mode)) return null;
      String path = Os.readlink("/proc/self/fd/" + fd.getFd());
      if (!path.startsWith("/") || path.endsWith(" (deleted)")) return null;
      File file = sharedFile(context, path);
      return file == null ? null : file.getPath();
    } catch (Exception ignored) {
      return null;
    }
  }

  private static File sharedFile(Context context, String path) {
    if (path == null || path.isEmpty()) return null;
    StorageManager storage = context.getSystemService(StorageManager.class);
    if (storage == null) return null;
    try {
      File file = new File(path).getCanonicalFile();
      for (StorageVolume volume : storage.getStorageVolumes()) {
        File dir = volume.getDirectory();
        if (dir == null) continue;
        String root = dir.getCanonicalPath() + File.separator;
        String full = file.getPath();
        if (!full.startsWith(root)) continue;
        String relative = full.substring(root.length()).toLowerCase(java.util.Locale.ROOT);
        if (!relative.equals("android") && !relative.startsWith("android/")) return file;
      }
    } catch (IOException | SecurityException ignored) {
    }
    return null;
  }

  private static File available(Context context, String path) {
    if (!Environment.isExternalStorageManager()) return null;
    File file = sharedFile(context, path);
    return file != null && file.isFile() && file.canRead() ? file : null;
  }

  static boolean readable(Context context, String path) {
    return available(context, path) != null;
  }

  static AssetFileDescriptor open(Context context, Uri uri, String path)
      throws FileNotFoundException {
    try {
      AssetFileDescriptor asset =
          context.getContentResolver().openAssetFileDescriptor(uri, "r");
      if (asset == null) throw new FileNotFoundException();
      return asset;
    } catch (FileNotFoundException | SecurityException unavailable) {
      File file = available(context, path);
      if (file == null) throw unavailable;
      return new AssetFileDescriptor(
          ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
          0, AssetFileDescriptor.UNKNOWN_LENGTH);
    }
  }
}
