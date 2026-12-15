package io.alex.listok;

import java.io.*;

public class Check {
  public static void main(String[] args) throws Exception {
    StringBuilder doc = new StringBuilder("<w:document xmlns:w='urn:test'><w:body>");
    for (int n = 0; n < 6; n++)
      doc.append("<w:p><w:r><w:t>").append("ветер ".repeat(260)).append("</w:t></w:r></w:p>");
    doc.append("<w:p><w:r><w:br w:type='page'/><w:t>Chapter</w:t></w:r></w:p>");
    doc.append("<w:p><w:r><w:t>")
        .append("морской ".repeat(1200))
        .append("</w:t></w:r></w:p></w:body></w:document>");
    Book test = new Book();
    new Rich(test, null, "word/document.xml").parse(doc.toString().getBytes("UTF-8"), "body");
    test.prepare();
    if (test.starts.size() < 6 || !test.starts.contains(6))
      throw new Error("Missing calculated or manual break");
    System.out.println("Sparse breaks: " + test.starts);
    for (File f : new File("samples").listFiles()) {
      if (!f.isFile()) continue;
      String name = f.getName(), ext = name.substring(name.lastIndexOf('.') + 1);
      if (ext.equals("pdf")) continue;
      Book b = new Book();
      b.load(f, ext);
      String first = b.rows.get(0).text;
      System.out.println(
          name + " " + b.rows.size() + " " + first.substring(0, Math.min(first.length(), 30)));
      if (name.equals("A1.docx")
          && (b.rows.get(2).block.tableRows.size() != 3 || b.starts.size() != 2))
        throw new Error("table or page");
      if (ext.equals("fb2") && (!b.rows.get(0).head || b.rows.size() != 43)) throw new Error();
      if (ext.equals("epub") && !first.equals("Ocean")) throw new Error();
      if (ext.equals("rtf") && !first.equals("Привет")) throw new Error();
    }
  }
}
