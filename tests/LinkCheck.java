package io.alex.listok;

import java.io.*;

public class LinkCheck {
  public static void main(String[] args) throws Exception {
    for (File f : new File("samples/links").listFiles()) {
      String name = f.getName(), ext = name.substring(name.lastIndexOf('.') + 1);
      if (ext.equals("pdf")) continue;
      Book b = new Book();
      b.load(f, ext);
      Book.Row r = b.rows.get(0);
      System.out.println(name + " " + r.text + " " + r.links.size() + " links");
      for (Refs.Link l : r.links) {
        System.out.println(r.text.substring(l.start, l.end) + " -> " + l.target);
        if (l.target.startsWith("@") && !b.anchors.containsKey(l.target))
          throw new Error("Missing destination " + b.anchors);
      }
      if (r.links.size() != (ext.equals("doc") ? 1 : 2)) throw new Error(name);
      if (!ext.equals("txt")
          && !r.text.substring(r.links.get(0).start, r.links.get(0).end).equals("help"))
        throw new Error("Caption");
    }
    for (String s :
        new String[] {
          "javascript:alert(1)",
          "intent:example",
          "content://private/file",
          "file:///local",
          "data:bad"
        }) if (Refs.external(s) != null) throw new Error(s);
  }
}
