package io.alex.listok;

import android.content.ContentResolver;
import android.content.Context;
import android.content.UriPermission;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Opens and parses a document on the reader's serial I/O executor. */
final class DocumentLoader {
  private final Context context;

  DocumentLoader(Context context) {
    this.context = context;
  }

  // Several activities can briefly coexist. A sweep must leave their staging files alone.
  private static final Set<File> activeStaging = new HashSet<>();
  private static boolean cacheChecked;

  private static synchronized void cleanOrphanFiles(File cache, boolean force) {
    if (cacheChecked && !force) return;
    cacheChecked = true;
    File[] files = cache.listFiles((dir, name) -> name.matches("(?:listok-read-|read)-?[0-9]+\\.tmp"));
    if (files != null)
      for (File file : files)
        if (!activeStaging.contains(file) && file.isFile()) file.delete();
  }

  void cleanStagingOnExit() {
    cleanOrphanFiles(context.getCacheDir(), true);
  }

  private static synchronized File createStaging(File cache) throws IOException {
    File file = File.createTempFile("listok-read-", ".tmp", cache);
    activeStaging.add(file);
    return file;
  }

  private static synchronized void releaseStaging(File file) {
    activeStaging.remove(file);
    file.delete();
  }

  boolean load(ReaderDocument d, int flags, BooleanSupplier current) throws Exception {
    Uri u = d.uri;
    File tmp = null;
    ParcelFileDescriptor fd = null;
    boolean loaded = false;
    try {
      if (!current.getAsBoolean()) return false;
      File cache = context.getCacheDir();
      cleanOrphanFiles(cache, false);
      ContentResolver cr = context.getContentResolver();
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
      if (TextUtils.isEmpty(d.name)) d.name = context.getString(R.string.document);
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
      if (!current.getAsBoolean()) return false;
      AssetFileDescriptor asset;
      try {
        asset = SharedFiles.open(context, u, d.sharedPath);
      } catch (FileNotFoundException | SecurityException unavailable) {
        throw new SourceUnavailable(unavailable);
      }
      fd = asset.getParcelFileDescriptor();
      long sourceSize = fd.getStatSize();
      boolean wholeFile = SharedFiles.wholeFile(asset, sourceSize);
      d.streamed = sourceSize < 0 || !wholeFile;
      if (wholeFile && sourceSize >= 0) d.bytes = sourceSize;
      String path = wholeFile ? SharedFiles.fromDescriptor(context, fd) : null;
      if (path != null) d.sharedPath = path;
      if (!pdf || d.streamed) {
        // Read from the same descriptor; a temporary provider grant may be short-lived.
        InputStream source = asset.createInputStream();
        // AutoCloseInputStream now owns the descriptor.
        fd = null;
        int limit = pdf ? 192 * 1024 * 1024 : Book.LIMIT;
        try (InputStream in = source) {
          if (d.bytes > limit) throw Book.big();
          tmp = createStaging(cache);
          try (OutputStream out = new FileOutputStream(tmp)) {
            int n, sum = 0;
            byte[] b = new byte[65536];
            while ((n = in.read(b)) != -1) {
              if (!current.getAsBoolean()) return false;
              if ((sum += n) > limit) throw Book.big();
              out.write(b, 0, n);
            }
            d.bytes = sum;
          }
        }
        if (!current.getAsBoolean()) return false;
        if (pdf) fd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY);
        else {
          d.load(tmp, d.ext);
          if (!current.getAsBoolean()) return false;
          int restored = d.groupParagraphs(d.row);
          if (!d.groupedPosition) d.row = restored;
          d.pages = d.starts.size();
        }
      }
      if (!current.getAsBoolean()) return false;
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
                if (!current.getAsBoolean()) return false;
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
        if (!current.getAsBoolean()) return false;
        d.pdf = new PdfRenderer(fd);
        fd = null; // PdfRenderer owns the descriptor after a successful construction.
        d.pages = d.pdf.getPageCount();
        if (d.pages < 1 || d.pages > 100000) throw Book.bad();
        if (tagInput != null) d.tags = PdfTags.index(tagInput, d.pages, current);
        if (!current.getAsBoolean()) return false;
        d.ratios = new float[d.pages];
        for (int n = 0; n < Math.min(d.pages, 6); n++) {
          if (!current.getAsBoolean()) return false;
          try (PdfRenderer.Page pg = d.pdf.openPage(n)) {
            if (n == 0) Arrays.fill(d.ratios, ratio(pg));
            else d.ratios[n] = ratio(pg);
          }
        }
      }
      if (d.pdf == null) {
        d.simple = false;
        d.zoom = Math.max(.75f, Math.min(3, d.zoom));
      }
      if (!current.getAsBoolean()) return false;
      if ((flags & 64) != 0)
        try {
          cr.takePersistableUriPermission(u, 1);
        } catch (Exception ignored) {
        }
      for (UriPermission p : cr.getPersistedUriPermissions())
        if (p.getUri().equals(u) && p.isReadPermission()) d.remember = true;
      d.remember |= SharedFiles.readable(context, d.sharedPath);
      loaded = current.getAsBoolean();
      return loaded;
    } finally {
      if (fd != null) {
        try {
          fd.close();
        } catch (IOException ignored) {
        }
      }
      if (!loaded) d.release();
      if (tmp != null) releaseStaging(tmp);
    }
  }

  static final class SourceUnavailable extends IOException {
    SourceUnavailable(Exception cause) {
      super(cause);
    }
  }

  static float ratio(PdfRenderer.Page p) {
    return Math.max(1, p.getHeight()) / (float) Math.max(1, p.getWidth());
  }

}
