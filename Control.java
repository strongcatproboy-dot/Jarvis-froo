package com.jarvis.app;
import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.*;
public class Control extends AccessibilityService {
  static Control self;
  @Override protected void onServiceConnected() { self = this; }
  @Override public void onDestroy() { self = null; super.onDestroy(); }
  @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
  @Override public void onInterrupt() {}
  boolean run(String c) {
    switch (c) {
      case "back": return performGlobalAction(GLOBAL_ACTION_BACK);
      case "home": return performGlobalAction(GLOBAL_ACTION_HOME);
      case "recents": return performGlobalAction(GLOBAL_ACTION_RECENTS);
      case "notifications": return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
      case "quick_settings": return performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
      case "lock": return android.os.Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
      case "screenshot": return android.os.Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
      case "scroll_down": return scroll(getRootInActiveWindow(), AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
      case "scroll_up": return scroll(getRootInActiveWindow(), AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
      default: return false;
    }
  }
  boolean scroll(AccessibilityNodeInfo n, int a) {
    if (n == null) return false;
    if (n.isScrollable() && n.performAction(a)) return true;
    for (int i = 0; i < n.getChildCount(); i++) if (scroll(n.getChild(i), a)) return true;
    return false;
  }
  boolean tap(String label) {
    AccessibilityNodeInfo root = getRootInActiveWindow();
    if (root == null) return false;
    for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(label))
      for (AccessibilityNodeInfo p = n; p != null; p = p.getParent())
        if (p.isClickable()) return p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    return false;
  }
}
