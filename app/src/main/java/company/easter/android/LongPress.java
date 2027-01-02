package company.easter.android;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.webkit.WebView;

/**
 * A LONG PRESS IS THE PHONE'S RIGHT-CLICK, WHERE CHROMIUM DOES NOT ALREADY GIVE ONE.
 *
 * Owen, 2027-01-02: "for mobile a long press & hold should also work like a right click". On the
 * desktop the same report was Hannah's "I can't right click in the chat box": e-app had no
 * context menu at all (Electron builds none), so desktop/main.cjs's context-menu.cjs now offers
 * Cut/Copy/Paste on a field and Copy on a selection. A WebView is not Electron: Chromium in it
 * ALREADY selects text and offers Cut/Copy/Paste on a long press in a field, and Copy/Share on a
 * long press on a paragraph. Nothing in this app disables that (no long-click listener, no touch
 * interception anywhere in app/src/main), so a field in the chat box keeps exactly that gesture
 * and this class must not take it away.
 *
 * What Chromium does NOT offer is anything on a LINK or an IMAGE, which is the other half of a
 * right-click on a desktop. Those two are what this adds: the address is copied, which is the one
 * thing a right-click on a link is used for in a chat. Every other hit type answers null, the
 * listener returns false, and the gesture stays Chromium's own.
 *
 * No confirmation toast: Android 12L and later show their own when an app copies, and a second
 * one would be noise on the phones this app runs on (Android 9+).
 */
final class LongPress {
 private LongPress(){}

 /**
  * What a long press offers for one hit test.
  * @param type - the WebView's hit test type (WebView.HitTestResult constants).
  * @returns the clipboard label, or null when the gesture belongs to Chromium.
  */
 static String action(int type){
  if(type==WebView.HitTestResult.SRC_ANCHOR_TYPE||type==WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)return "Copy link";
  if(type==WebView.HitTestResult.IMAGE_TYPE)return "Copy image address";
  return null;
 }

 /**
  * Copy one address onto the clipboard, saying nothing when there is nothing to copy.
  * @param context - the app context.
  * @param label - the clipboard label, from {@link #action}.
  * @param address - the hit test's extra: an anchor's href or an image's address.
  */
 static void copy(Context context,String label,String address){
  if(label==null||address==null||address.isEmpty())return;
  ClipboardManager clipboard=(ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE);
  if(clipboard==null)return;
  clipboard.setPrimaryClip(ClipData.newPlainText(label,address));
 }
}
