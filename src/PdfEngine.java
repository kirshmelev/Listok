package io.alex.listok;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.pdf.*;
import android.graphics.pdf.content.*;
import android.graphics.pdf.models.PageMatchBounds;
import android.graphics.pdf.models.selection.*;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.ext.SdkExtensions;
import java.io.IOException;
import java.util.List;

/** Selects the platform PDF API available on this device. */
final class PdfEngine implements AutoCloseable {
  private final Backend backend;

  static boolean supportsTextFeatures() {
    return Build.VERSION.SDK_INT >= 35
        || SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13;
  }

  PdfEngine(ParcelFileDescriptor fd) throws IOException {
    if (Build.VERSION.SDK_INT >= 35) backend = new NativeBackend(fd, true);
    else if (supportsTextFeatures()) backend = new ExtensionBackend(fd);
    else backend = new NativeBackend(fd, false);
  }

  int getPageCount() {
    return backend.getPageCount();
  }

  Page openPage(int index) {
    return backend.openPage(index);
  }

  @Override
  public void close() {
    backend.close();
  }

  private interface Backend {
    int getPageCount();

    Page openPage(int index);

    void close();
  }

  abstract static class Page implements AutoCloseable {
    static final int RENDER_MODE_FOR_DISPLAY = PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY;

    abstract int getIndex();

    abstract int getWidth();

    abstract int getHeight();

    abstract void render(Bitmap bitmap, Rect clip, Matrix matrix, int mode);

    List<PdfPageTextContent> getTextContents() {
      return List.of();
    }

    List<PdfPageImageContent> getImageContents() {
      return List.of();
    }

    List<PdfPageLinkContent> getLinkContents() {
      return List.of();
    }

    List<PdfPageGotoLinkContent> getGotoLinks() {
      return List.of();
    }

    List<PageMatchBounds> searchText(String text) {
      return List.of();
    }

    PageSelection selectContent(SelectionBoundary start, SelectionBoundary stop) {
      return null;
    }

    @Override
    public abstract void close();
  }

  private static final class NativeBackend implements Backend {
    private final PdfRenderer renderer;
    private final boolean full;

    NativeBackend(ParcelFileDescriptor fd, boolean full) throws IOException {
      renderer = new PdfRenderer(fd);
      this.full = full;
    }

    public int getPageCount() {
      return renderer.getPageCount();
    }

    public Page openPage(int index) {
      PdfRenderer.Page page = renderer.openPage(index);
      return full ? new NativeTextPage(page) : new NativePage(page);
    }

    public void close() {
      renderer.close();
    }
  }

  private static class NativePage extends Page {
    final PdfRenderer.Page page;

    NativePage(PdfRenderer.Page page) {
      this.page = page;
    }

    int getIndex() {
      return page.getIndex();
    }

    int getWidth() {
      return page.getWidth();
    }

    int getHeight() {
      return page.getHeight();
    }

    void render(Bitmap bitmap, Rect clip, Matrix matrix, int mode) {
      page.render(bitmap, clip, matrix, mode);
    }

    public void close() {
      page.close();
    }
  }

  private static final class ExtensionBackend implements Backend {
    private final PdfRendererPreV renderer;

    ExtensionBackend(ParcelFileDescriptor fd) throws IOException {
      renderer = new PdfRendererPreV(fd);
    }

    public int getPageCount() {
      return renderer.getPageCount();
    }

    public Page openPage(int index) {
      return new ExtensionPage(renderer.openPage(index));
    }

    public void close() {
      renderer.close();
    }
  }

  private static final class NativeTextPage extends NativePage {
    NativeTextPage(PdfRenderer.Page page) {
      super(page);
    }

    @Override
    List<PdfPageTextContent> getTextContents() {
      return page.getTextContents();
    }

    @Override
    List<PdfPageImageContent> getImageContents() {
      return page.getImageContents();
    }

    @Override
    List<PdfPageLinkContent> getLinkContents() {
      return page.getLinkContents();
    }

    @Override
    List<PdfPageGotoLinkContent> getGotoLinks() {
      return page.getGotoLinks();
    }

    @Override
    List<PageMatchBounds> searchText(String text) {
      return page.searchText(text);
    }

    @Override
    PageSelection selectContent(SelectionBoundary start, SelectionBoundary stop) {
      return page.selectContent(start, stop);
    }
  }

  private static final class ExtensionPage extends Page {
    private final PdfRendererPreV.Page page;

    ExtensionPage(PdfRendererPreV.Page page) {
      this.page = page;
    }

    int getIndex() {
      return page.getIndex();
    }

    int getWidth() {
      return page.getWidth();
    }

    int getHeight() {
      return page.getHeight();
    }

    void render(Bitmap bitmap, Rect clip, Matrix matrix, int mode) {
      page.render(bitmap, clip, matrix, new RenderParams.Builder(mode).build());
    }

    public void close() {
      page.close();
    }

    @Override
    List<PdfPageTextContent> getTextContents() {
      return page.getTextContents();
    }

    @Override
    List<PdfPageImageContent> getImageContents() {
      return page.getImageContents();
    }

    @Override
    List<PdfPageLinkContent> getLinkContents() {
      return page.getLinkContents();
    }

    @Override
    List<PdfPageGotoLinkContent> getGotoLinks() {
      return page.getGotoLinks();
    }

    @Override
    List<PageMatchBounds> searchText(String text) {
      return page.searchText(text);
    }

    @Override
    PageSelection selectContent(SelectionBoundary start, SelectionBoundary stop) {
      return page.selectContent(start, stop);
    }
  }
}
