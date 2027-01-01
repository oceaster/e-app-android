package company.easter.android;

import android.content.Context;
import android.webkit.CookieManager;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Iterator;
import java.util.Locale;
import org.json.JSONObject;

/**
 * WHICH OF A SERVER'S TWO ADDRESSES THIS APP USES (the desktop's desktop/road.cjs).
 *
 * Every server always has its public address, which is what it is called everywhere here: its row, its
 * rings, its saved answers. One that joined a Tailscale network has an address there too, used while this
 * phone is on the same network. It is asked, not guessed: off that network its name does not resolve, and
 * its certificate is checked like any other. The accounts service names it, as the server reported it.
 */
final class Road {
 static final int FIRST_MS = 1500, EVERY_MS = 30000, QUIET_MS = 60000;
 private static final String STORE = "roads";

 private Road() {}

 static boolean tailnet(String address) { return address.matches("https://[a-z0-9-]+(\\.[a-z0-9-]+)+\\.ts\\.net"); }

 /** The list the setup page holds: public address to tailnet address. It replaces what was kept. */
 static void keep(Context context, JSONObject rows) {
  android.content.SharedPreferences.Editor editor = context.getSharedPreferences(STORE, 0).edit().clear();
  for (Iterator<String> names = rows.keys(); names.hasNext();) {
   String home = names.next(), there = rows.optString(home);
   if (tailnet(there) && !there.equals(home)) editor.putString(home, there);
  }
  editor.apply();
 }

 /** The server's address on its Tailscale network, or "". */
 static String of(Context context, String home) { return context.getSharedPreferences(STORE, 0).getString(home, ""); }

 /** Whether an e-server answers there in time. A request's own timeouts do not cover a name that never resolves. */
 static boolean answers(String address, int ms) {
  final boolean[] ok = {false};
  Thread asking = new Thread(() -> ok[0] = healthy(address, ms), "road");
  asking.setDaemon(true);
  asking.start();
  try { asking.join(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
  return !asking.isAlive() && ok[0];
 }

 private static boolean healthy(String address, int ms) {
  HttpURLConnection c = null;
  try {
   c = (HttpURLConnection) new URL(address + "/healthz").openConnection();
   c.setInstanceFollowRedirects(false); c.setConnectTimeout(ms); c.setReadTimeout(ms);
   c.setRequestProperty("X-Easter-Desktop", "e-server/1");
   if (c.getResponseCode() != 200) return false;
   byte[] b = new byte[64];
   int length = c.getInputStream().read(b);
   return length > 0 && new String(b, 0, length, "UTF-8").trim().toLowerCase(Locale.ROOT).startsWith("ok");
  } catch (Exception e) { return false; } finally { if (c != null) c.disconnect(); }
 }

 /** The server's session is one, whichever address it came over: a PIN given on either counts on both. */
 static void share(String other, String cookie) {
  if (!other.isEmpty() && cookie != null && cookie.startsWith("sec_session=")) CookieManager.getInstance().setCookie(other, cookie);
 }

 /** Runs in the open page: whether loading it again would lose something. A frame it cannot read may hold anything. */
 static final String LOSES = "(function(){function busy(d){"
  + "if([].some.call(d.querySelectorAll('textarea,input:not([type]),input[type=text],input[type=search],input[type=password],[contenteditable=true],[contenteditable=\"\"]'),"
  + "function(e){return e.isContentEditable?e.textContent.trim():(e.value!==e.defaultValue||e===d.activeElement)&&e.value.trim();}))return true;"
  + "if([].some.call(d.querySelectorAll('video,audio'),function(e){return !e.paused;}))return true;"
  + "return [].some.call(d.querySelectorAll('iframe'),function(f){if(!f.src||f.src==='about:blank')return false;try{return !f.contentDocument||busy(f.contentDocument);}catch(e){return true;}});}"
  + "try{if(busy(document))return 'busy';var f=[].find.call(document.querySelectorAll('iframe'),function(e){return !e.hidden&&e.getClientRects().length;});"
  + "return 'free:'+((f&&new URL(f.src).searchParams.get('route'))||'');}catch(e){return 'busy';}})()";
}
