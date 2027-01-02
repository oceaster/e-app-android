package company.easter.android;

import static org.junit.Assert.*;
import android.webkit.WebView;
import org.junit.Test;

public class LongPressTest {
 @Test public void aLinkOrAnImageIsCopiedAndEverythingElseStaysChromiumsGesture() {
  // The two a desktop right-click copies the address of.
  assertEquals("Copy link", LongPress.action(WebView.HitTestResult.SRC_ANCHOR_TYPE));
  assertEquals("Copy link", LongPress.action(WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE));
  assertEquals("Copy image address", LongPress.action(WebView.HitTestResult.IMAGE_TYPE));
  // A field, a paragraph, a named anchor with no address and an empty patch of page keep
  // Chromium's own select/copy/paste, which is the phone's right-click in the chat box.
  assertNull(LongPress.action(WebView.HitTestResult.EDIT_TEXT_TYPE));
  assertNull(LongPress.action(WebView.HitTestResult.ANCHOR_TYPE));
  assertNull(LongPress.action(WebView.HitTestResult.UNKNOWN_TYPE));
 }
}
