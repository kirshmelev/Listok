package io.alex.listok;

/** A document-order selection independent of the Android views currently on screen. */
final class DocumentRange {
  static final class Point implements Comparable<Point> {
    final int block, offset;

    Point(int block, int offset) {
      if (block < 0 || offset < 0) throw new IllegalArgumentException("Negative text position");
      this.block = block;
      this.offset = offset;
    }

    public int compareTo(Point other) {
      int order = Integer.compare(block, other.block);
      return order == 0 ? Integer.compare(offset, other.offset) : order;
    }
  }

  interface TextSource {
    String block(int number) throws Exception;
  }

  final Point anchor, focus;

  DocumentRange(Point anchor, Point focus) {
    this.anchor = anchor;
    this.focus = focus;
  }

  static DocumentRange all(int blocks) {
    return blocks <= 0 ? null
        : new DocumentRange(new Point(0, 0), new Point(blocks - 1, Integer.MAX_VALUE));
  }

  Point start() {
    return anchor.compareTo(focus) <= 0 ? anchor : focus;
  }

  Point end() {
    return anchor.compareTo(focus) <= 0 ? focus : anchor;
  }

  /** Source offsets selected in a block, clamped to its actual length. */
  int startOffset(int block, int length) {
    Point start = start();
    if (block < start.block || block > end().block) return length;
    return block == start.block ? Math.min(start.offset, length) : 0;
  }

  int endOffset(int block, int length) {
    Point end = end();
    if (block < start().block || block > end.block) return 0;
    return block == end.block ? Math.min(end.offset, length) : length;
  }

  /** Reads the selected text in order, even when some blocks have no current view. */
  String copy(TextSource source, int maxChars) throws Exception {
    Point start = start(), end = end();
    StringBuilder value = new StringBuilder();
    for (int i = start.block; i <= end.block; i++) {
      if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
      String block = source.block(i);
      if (block == null || block.isEmpty()) continue;
      int from = startOffset(i, block.length());
      int to = endOffset(i, block.length());
      if (from >= to) continue;
      // Preserve whole Unicode code points when a caller hands us a UTF-16 midpoint.
      if (from > 0 && Character.isLowSurrogate(block.charAt(from))
          && Character.isHighSurrogate(block.charAt(from - 1))) from--;
      if (to < block.length() && Character.isHighSurrogate(block.charAt(to - 1))
          && Character.isLowSurrogate(block.charAt(to))) to++;
      int separatorLength = value.length() > 0 ? 2 : 0;
      if ((long) value.length() + separatorLength + to - from > maxChars)
        throw new TextTooLarge();
      if (separatorLength != 0) value.append("\n\n");
      value.append(block, from, to);
    }
    return value.toString();
  }

  static final class TextTooLarge extends Exception {}
}
