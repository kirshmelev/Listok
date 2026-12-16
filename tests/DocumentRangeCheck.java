package io.alex.listok;

import java.util.List;

public final class DocumentRangeCheck {
  public static void main(String[] args) throws Exception {
    List<String> document = List.of("First paragraph", "Heading", "A\tB\nC\tD", "", "End 🧪 here");
    DocumentRange between = new DocumentRange(
        new DocumentRange.Point(4, 3), new DocumentRange.Point(0, 6));
    if (!between.copy(document::get, 1000).equals("paragraph\n\nHeading\n\nA\tB\nC\tD\n\nEnd"))
      throw new AssertionError("Wrong boundary, order or table separators");
    if (!DocumentRange.all(document.size()).copy(document::get, 1000).endsWith("End 🧪 here"))
      throw new AssertionError("Select all omitted final block");
    if (DocumentRange.all(0) != null)
      throw new AssertionError("Empty document must not have a range");
    DocumentRange emoji = new DocumentRange(
        new DocumentRange.Point(4, 5), new DocumentRange.Point(4, 6));
    if (!emoji.copy(document::get, 1000).equals("🧪"))
      throw new AssertionError("Range split a Unicode code point");
    try {
      DocumentRange.all(document.size()).copy(document::get, 5);
      throw new AssertionError("Oversized copy was not rejected explicitly");
    } catch (DocumentRange.TextTooLarge expected) {
    }
    System.out.println("DocumentRange: reversed endpoints, tables, select all, Unicode and clipboard bound.");
  }
}
