package io.alex.listok;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

public class ContentsCheck {
  static void check(Book book, String... expected) {
    List<String> got = new ArrayList<>();
    for (Book.Row row : book.rows) if (row.head) got.add(row.text.trim());
    if (!got.equals(Arrays.asList(expected)))
      throw new AssertionError(got + " expected " + Arrays.toString(expected));
  }

  static void sample(String name, String... expected) throws Exception {
    Book b = new Book();
    b.load(new File("samples", name), name.substring(name.lastIndexOf('.') + 1));
    check(b, expected);
  }

  static void inline(String ext, String text, String... expected) throws Exception {
    Path path = Files.createTempFile("listok", "." + ext);
    try {
      Files.writeString(path, text);
      Book b = new Book();
      b.load(path.toFile(), ext);
      check(b, expected);
    } finally {
      Files.delete(path);
    }
  }

  public static void main(String[] args) throws Exception {
    for (String ext : List.of("doc", "rtf", "html", "xhtml", "odt", "fb2"))
      sample("contents/Title." + ext, "Start");
    sample("North.fb2", "Глава 1. Маяк", "Глава 2. Утро");
    sample("Novel.fb2.zip", "Глава 1. Маяк", "Глава 2. Утро");
    sample("Ocean.epub", "Ocean");
    sample("A1.docx", "Расписание");
    sample("Book.txt");
    sample("Wind.docx");
    sample("Index.md", "Заголовок");
    inline("md", "Main\n====\n\n## Next\n#hashtag", "Main", "Next");
    inline("html", "<html><body><h1>One</h1><p>Body</p><h2>Two</h2></body></html>", "One", "Two");
    inline("html", "<br><h2>Broken</h2><p>Text", "Broken");
    inline("xhtml", "<html><body><h3>Chapter</h3></body></html>", "Chapter");
    inline(
        "rtf",
        "{\\r"
            + "tf1{\\stylesheet{\\s2 Heading 2;}}\\pard\\s2 Title\\par\\pard"
            + " Text\\par\\outlinelevel1 Chapter\\par}",
        "Title",
        "Chapter");
    Book odt = new Book();
    odt.rich(
        "<body xmlns:text='urn:text'><text:h>First</text:h><text:p>Body</text:p></body>".getBytes(),
        "content.xml",
        null,
        "odt");
    odt.prepare();
    check(odt, "First");
    ByteBuffer doc = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN);
    doc.putInt(258, 0)
        .putInt(262, 12)
        .put(1023, (byte) 1)
        .putInt(516, 320)
        .put(520, (byte) 120)
        .put(752, (byte) 3)
        .putShort(753, (short) 2);
    if (!Legacy.headingEnds(
            doc.array(),
            ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(8, 1).array())
        .get(320)) throw new AssertionError("DOC PAPX");
    PdfTags tags = PdfTags.index(Files.readAllBytes(Path.of("samples/A0-tags.pdf")), 4);
    if (!tags.headingPages.equals(List.of(0))
        || tags.bookmarks.size() != 1
        || tags.bookmarks.get(0).row != 3) throw new AssertionError("PDF index");
    String text = "Summer timetable\nLater trains";
    PdfTags.Page page = tags.decode(0, text);
    if (page.parts.stream().filter(p -> p.heading()).count() != 2)
      throw new AssertionError("PDF headings");
    if (PdfTags.index(Files.readAllBytes(Path.of("samples/Field.pdf")), 3) != null)
      throw new AssertionError("Plain PDF");
    System.out.println("Contents OK");
  }
}
