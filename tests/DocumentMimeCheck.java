package io.alex.listok;

public final class DocumentMimeCheck {
  private static void expect(String mime, String provided, String ext, boolean pdf) {
    String actual = DocumentMime.forOpen(provided, ext, pdf);
    if (!mime.equals(actual)) throw new AssertionError(mime + " != " + actual);
  }

  public static void main(String[] args) {
    expect("application/pdf", "text/plain", "unknown", true);
    expect("application/msword", null, "doc", false);
    expect("application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/zip", "DOCX", false);
    expect("text/markdown", "text/plain; charset=UTF-8", "md", false);
    expect("application/x-fictionbook+xml", "text/xml", "fb2", false);
    expect("application/x-fb2", "APPLICATION/X-FB2", "fb2", false);
    expect("application/octet-stream", "*/*", null, false);
  }
}
