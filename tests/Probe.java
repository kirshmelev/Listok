package io.alex.probe;

import android.app.*;
import android.os.*;
import android.view.accessibility.*;

public class Probe extends Instrumentation {
  public void onCreate(Bundle b) {
    super.onCreate(b);
    activate = b != null && "yes".equals(b.getString("activateInternal"));
    start();
  }

  StringBuilder log = new StringBuilder();
  boolean tested, activate;

  void visit(AccessibilityNodeInfo n) {
    if (n == null) return;
    CharSequence cs = n.getText();
    if (cs instanceof android.text.Spanned) {
      android.text.Spanned sp = (android.text.Spanned) cs;
      for (android.text.style.ClickableSpan link :
          sp.getSpans(0, sp.length(), android.text.style.ClickableSpan.class)) {
        if (activate
            && link instanceof android.text.style.URLSpan
            && ((android.text.style.URLSpan) link).getURL().startsWith("#")) {
          activate = false;
          link.onClick(null);
          log.append("Activated internal link\n");
        }
        log.append(
            "LINK "
                + sp.subSequence(sp.getSpanStart(link), sp.getSpanEnd(link))
                + " "
                + link.getClass().getSimpleName()
                + " "
                + (link instanceof android.text.style.URLSpan
                    ? ((android.text.style.URLSpan) link).getURL()
                    : "")
                + " in "
                + sp.toString().substring(0, Math.min(50, sp.length()))
                + "\n");
      }
    }
    String t = String.valueOf(cs);
    if (n.getCollectionInfo() != null)
      log.append(
          "Grid "
              + n.getClassName()
              + " "
              + n.getCollectionInfo().getRowCount()
              + "x"
              + n.getCollectionInfo().getColumnCount()
              + "\n");
    if (n.getCollectionItemInfo() != null)
      log.append(
          "Cell "
              + n.getCollectionItemInfo().getRowIndex()
              + ","
              + n.getCollectionItemInfo().getColumnIndex()
              + " "
              + t.substring(0, Math.min(14, t.length()))
              + "\n");
    if (n.getClassName() != null && n.getClassName().toString().contains("ImageView"))
      log.append("Image " + n.getContentDescription() + "\n");
    if (n.isHeading()) log.append("heading " + t + "\n");
    if (!tested && t.length() > 45 && n.getMovementGranularities() != 0) {
      tested = true;
      log.append("mask=" + n.getMovementGranularities() + " " + t.substring(0, 20) + "\n");
      for (int g : new int[] {1, 2, 4}) {
        Bundle reset = new Bundle();
        reset.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0);
        reset.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 0);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, reset);
        Bundle b = new Bundle();
        b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT, g);
        boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY, b);
        log.append("next " + g + " = " + ok + "\n");
      }
    }
    for (int i = 0; i < n.getChildCount(); i++) visit(n.getChild(i));
  }

  public void onStart() {
    UiAutomation ui = getUiAutomation();
    SystemClock.sleep(300);
    visit(ui.getRootInActiveWindow());
    Bundle b = new Bundle();
    b.putString("result", log.toString());
    finish(0, b);
  }
}
