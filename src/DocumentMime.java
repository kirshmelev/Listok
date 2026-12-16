package io.alex.listok;

import java.util.Locale;

/** Specific types for supported documents when the source reports a generic type. */
final class DocumentMime {
  private DocumentMime() {}

  static String forOpen(String source, String extension, boolean pdf) {
    if (pdf) return "application/pdf";
    String type = source == null ? "" : source.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    String known;
    switch (extension == null ? "" : extension.toLowerCase(Locale.ROOT)) {
      case "pdf": known = "application/pdf"; break;
      case "doc": known = "application/msword"; break;
      case "docx": known = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"; break;
      case "odt": known = "application/vnd.oasis.opendocument.text"; break;
      case "epub": known = "application/epub+zip"; break;
      case "fb2": known = "application/x-fictionbook+xml"; break;
      case "rtf": known = "application/rtf"; break;
      case "md": case "markdown": known = "text/markdown"; break;
      case "html": case "htm": known = "text/html"; break;
      case "xhtml": case "xhtm": known = "application/xhtml+xml"; break;
      case "txt": known = "text/plain"; break;
      case "zip": known = "application/zip"; break;
      case "xml": known = "application/xml"; break;
      default: known = "application/octet-stream";
    }
    if (!type.matches("[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+")
        || type.equals("application/octet-stream") || type.equals("binary/octet-stream")
        || type.equals("application/zip") || type.equals("application/x-zip-compressed")
        || type.equals("text/plain") || type.equals("application/xml") || type.equals("text/xml")) {
      return known.equals("application/octet-stream") && type.startsWith("text/") ? type : known;
    }
    return type;
  }
}
