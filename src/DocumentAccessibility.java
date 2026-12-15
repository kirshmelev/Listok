package io.alex.listok;

import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Standard Android collection metadata exposed to accessibility services. */
final class DocumentAccessibility {
  private DocumentAccessibility() {}

  static void tableInfo(View v, int rows, int cols) {
    v.setImportantForAccessibility(1);
    v.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(view, info);
            info.setClassName("android.widget.TableLayout");
            info.setCollectionInfo(
                new AccessibilityNodeInfo.CollectionInfo.Builder()
                    .setRowCount(rows)
                    .setColumnCount(cols)
                    .build());
          }
        });
  }

  static void cellInfo(View v, int row, int col, int span, boolean header) {
    v.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(view, info);
            info.setCollectionItemInfo(
                new AccessibilityNodeInfo.CollectionItemInfo.Builder()
                    .setRowIndex(row)
                    .setRowSpan(1)
                    .setColumnIndex(col)
                    .setColumnSpan(span)
                    .setHeading(header)
                    .build());
          }
        });
  }

}
