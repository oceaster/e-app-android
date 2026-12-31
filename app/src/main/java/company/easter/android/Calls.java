package company.easter.android;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.telecom.*;
import android.webkit.CookieManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/**
 * THE PHONE RINGS LIKE A PHONE (Owen, 2026-12-22: "Actually ring the phone like a real phone call").
 *
 * A woken call (Push) is handed to Android's own calling system as a self-managed call, so the
 * system treats it as a call: Bluetooth headsets and cars can answer it, a regular phone call is
 * handled beside it, and Do Not Disturb treats it as a call. Android then asks this app to show
 * its ringing UI: a call-style notification whose full-screen screen is {@link IncomingCall},
 * ringing with the phone's own ringtone, on loop, until it is answered, declined or over.
 *
 * The push names nobody (e-cloud api/phone_push.py), so the caller's name and picture are asked
 * of the person's own e-server with this phone's own sign-in to it, never sent through Google.
 *
 * It stops when the server says (Push "call-end"): a call nobody answered on any device leaves a
 * "Missed call" notice; one answered or declined anywhere only goes quiet (Owen, same day).
 */
final class Calls {
 static final String EXTRA_ORIGIN = Push.EXTRA_ORIGIN, EXTRA_CALL = Push.EXTRA_CALL,
  EXTRA_NAME = "call_name", EXTRA_KIND = "call_kind", EXTRA_ANSWER = "call_answer";
 static final int MISSED = 7302;
 static final String PREFS = "calls";

 /** The one call ringing (or held as a phone call) here, if any. */
 static volatile Ringing current;

 /** Whether a call is ringing or held here now. One whose end never arrived stops counting after 4h. */
 static boolean busy() {
  Ringing ringing = current;
  return ringing != null && System.currentTimeMillis() - ringing.since < 4 * 3600_000L;
 }

 static final class Ringing {
  final String origin, id; volatile String name = "", kind = "audio"; volatile Bitmap face;
  final long since = System.currentTimeMillis();
  volatile CallService.Call connection; volatile boolean answered;
  Ringing(String origin, String id) { this.origin = origin; this.id = id; }
 }

 // ── a call arrives ───────────────────────────────────────────────────────────────────────
 /** Push thread: learn who is calling (briefly), then ring through the calling system. */
 static void incoming(Context context, String origin, String id) {
  // The app is on screen with this server's page: that page is already ringing, with the same
  // buttons, so the phone does not ring a second time over it.
  if (MainActivity.resumed && MainActivity.listening && origin.equals(MainActivity.loaded)) return;
  Ringing ringing = new Ringing(origin, id);
  Ringing before = current;
  if (before != null && before.answered && before.connection != null) return;   // in a call: the server answers "busy"
  if (before != null) {                                // a stale ring never lingers in the phone's call list
   CallService.Call stale = before.connection;
   if (stale != null) stale.finish(DisconnectCause.CANCELED);
  }
  current = ringing;
  // NOTHING RINGS FOR EVER: if no end ever arrives (no network), stop after the server's own limit.
  new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
   if (current == ringing && !ringing.answered) ended(context, ringing.id, "missed");
  }, 70_000);
  boolean asked = lookUp(ringing);
  if (!ringThroughTelecom(context, ringing)) showRinging(context, ringing);
  if (!asked) nameLater(context, ringing);
 }

 /**
  * A phone the push has just woken may have no network for a moment, and then the caller had no
  * name (2026-12-30: UnknownHostException). It rings at once all the same; this keeps asking while
  * it rings and puts the name on the ringing screen when it comes. Android remembers a failed
  * address for two seconds, so asking sooner gets the same failure back. Push thread, ~20s allowed.
  */
 static void nameLater(Context context, Ringing ringing) {
  boolean asked = false;
  for (int left = 5; left > 0 && !asked; left--) {
   try { Thread.sleep(2100); } catch (InterruptedException e) { return; }
   if (current != ringing || ringing.answered) return;
   asked = lookUp(ringing);
  }
  if (ringing.name.isEmpty() || current != ringing || ringing.answered) return;
  CallService.Call connection = ringing.connection;
  if (connection != null) connection.setCallerDisplayName(ringing.name, TelecomManager.PRESENTATION_ALLOWED);
  // Any change to the notification touches its ringtone (marked "alert once", Android stopped it),
  // so it is left alone while the full screen can show the name instead.
  if (IncomingCall.refreshAll(ringing)) return;
  showRinging(context, ringing);
  if (current != ringing || ringing.answered) stopRinging(context);   // it ended meanwhile
 }

 /** GET {origin}/api/calls/{id} and the caller's face, with this phone's own cookies. ~3s at most.
  *  False when the server could not be reached, which is worth asking again; an answer is not. */
 static boolean lookUp(Ringing ringing) {
  try {
   JSONObject call = new JSONObject(new String(get(ringing.origin, "/api/calls/" + Uri.encode(ringing.id), 1500), "UTF-8"));
   ringing.name = call.optString("with", "");
   ringing.kind = "video".equals(call.optString("kind")) ? "video" : "audio";
   String face = call.optString("face", "");
   if (face.startsWith("/")) {
    byte[] picture = get(ringing.origin, face, 1500);
    Bitmap bitmap = BitmapFactory.decodeByteArray(picture, 0, picture.length);
    if (bitmap != null) ringing.face = round(bitmap);
   }
  } catch (Exception e) {
   android.util.Log.i("EasterAndroid", "Caller details unavailable: " + e.getClass().getSimpleName());
   return !(e instanceof java.io.IOException) || !ringing.name.isEmpty();
  }
  return true;
 }

 static byte[] get(String origin, String path, int timeout) throws Exception {
  HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
  c.setInstanceFollowRedirects(false); c.setConnectTimeout(timeout); c.setReadTimeout(timeout);
  String cookies = cookies(origin);
  if (!cookies.isEmpty()) c.setRequestProperty("Cookie", cookies);
  c.setRequestProperty("X-Easter-Desktop", "e-server/1");
  try {
   if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
   try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
    byte[] buffer = new byte[8192]; int n; int total = 0;
    while ((n = in.read(buffer)) > 0) { total += n; if (total > 2_000_000) throw new Exception("too large"); out.write(buffer, 0, n); }
    return out.toByteArray();
   }
  } finally { c.disconnect(); }
 }

 static String cookies(String origin) {
  try { String value = CookieManager.getInstance().getCookie(origin); return value == null ? "" : value; }
  catch (Exception e) { return ""; }
 }

 static Bitmap round(Bitmap source) {
  int size = Math.min(source.getWidth(), source.getHeight());
  Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
  Canvas canvas = new Canvas(out);
  Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  paint.setShader(new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
  canvas.translate(-(source.getWidth() - size) / 2f, -(source.getHeight() - size) / 2f);
  canvas.drawCircle(source.getWidth() / 2f, source.getHeight() / 2f, size / 2f, paint);
  return out;
 }

 // ── Android's calling system ─────────────────────────────────────────────────────────────
 static PhoneAccountHandle account(Context context) {
  return new PhoneAccountHandle(new ComponentName(context, CallService.class), "e-app");
 }

 static boolean ringThroughTelecom(Context context, Ringing ringing) {
  try {
   TelecomManager telecom = context.getSystemService(TelecomManager.class);
   PhoneAccountHandle handle = account(context);
   telecom.registerPhoneAccount(PhoneAccount.builder(handle, "e-app")
    .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED | PhoneAccount.CAPABILITY_VIDEO_CALLING)
    .setShortDescription("e-app calls").build());
   Bundle extras = new Bundle();
   extras.putString(EXTRA_CALL, ringing.id);
   extras.putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.fromParts("easter", ringing.id, null));
   if ("video".equals(ringing.kind)) extras.putInt(TelecomManager.EXTRA_INCOMING_VIDEO_STATE, VideoProfile.STATE_BIDIRECTIONAL);
   if (!telecom.isIncomingCallPermitted(handle)) return false;
   telecom.addNewIncomingCall(handle, extras);
   return true;
  } catch (Exception e) {
   android.util.Log.w("EasterAndroid", "The calling system refused the call; ringing directly: " + e.getClass().getSimpleName());
   return false;
  }
 }

 // ── ringing ──────────────────────────────────────────────────────────────────────────────
 static void showRinging(Context context, Ringing ringing) {
  Push.channel(context);
  PendingIntent full = PendingIntent.getActivity(context, 10, screen(context, ringing),
   PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  PendingIntent answer = PendingIntent.getActivity(context, 11, answerIntent(context, ringing),
   PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  PendingIntent decline = PendingIntent.getBroadcast(context, 12,
   new Intent(context, PushDismiss.class).putExtra(EXTRA_CALL, ringing.id),
   PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  String who = ringing.name.isEmpty() ? "Incoming call" : ringing.name;
  String what = ("video".equals(ringing.kind) ? "Video" : "Audio") + " call on e-app";
  Notification.Builder note = new Notification.Builder(context, Push.CHANNEL)
   .setSmallIcon(R.drawable.app_icon)
   .setContentTitle(who).setContentText(what)
   .setCategory(Notification.CATEGORY_CALL)
   .setVisibility(Notification.VISIBILITY_PUBLIC)
   .setOngoing(true)
   .setTimeoutAfter(60000)
   .setContentIntent(full)
   .setFullScreenIntent(full, true);
  if (ringing.face != null) note.setLargeIcon(ringing.face);
  if (Build.VERSION.SDK_INT >= 31) {
   Person.Builder person = new Person.Builder().setName(ringing.name.isEmpty() ? "Someone" : ringing.name).setImportant(true);
   if (ringing.face != null) person.setIcon(Icon.createWithBitmap(ringing.face));
   note.setStyle(Notification.CallStyle.forIncomingCall(person.build(), decline, answer).setIsVideo("video".equals(ringing.kind)));
  } else {
   note.addAction(new Notification.Action.Builder(null, "Decline", decline).build())
    .addAction(new Notification.Action.Builder(null, "Answer", answer).build());
  }
  Notification built = note.build();
  built.flags |= Notification.FLAG_INSISTENT;   // the ringtone loops until the call stops ringing
  try {
   context.getSystemService(NotificationManager.class).notify(Push.NOTIFICATION, built);
  } catch (SecurityException e) {
   android.util.Log.w("EasterAndroid", "Notifications are not allowed; the call could not ring.");
  }
 }

 static Intent screen(Context context, Ringing ringing) {
  return new Intent(context, IncomingCall.class)
   .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION | Intent.FLAG_ACTIVITY_SINGLE_TOP)
   .putExtra(EXTRA_ORIGIN, ringing.origin).putExtra(EXTRA_CALL, ringing.id);
 }

 static Intent answerIntent(Context context, Ringing ringing) {
  return new Intent(context, MainActivity.class)
   .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
   .putExtra(EXTRA_ORIGIN, ringing.origin).putExtra(EXTRA_CALL, ringing.id).putExtra(EXTRA_ANSWER, true);
 }

 // ── the person chooses ───────────────────────────────────────────────────────────────────
 /** Answer: stop ringing, hold it as a phone call, and open the app on that call. */
 static void answer(Context context, String id) { answer(context, id, true); }

 /** `open` is false when the app is already opening on it (the notification's own Answer). */
 static void answer(Context context, String id, boolean open) {
  Ringing ringing = current;
  if (ringing == null || !ringing.id.equals(id)) return;
  ringing.answered = true;
  stopRinging(context);
  CallService.Call connection = ringing.connection;
  if (connection != null) connection.setActive();
  if (open) context.startActivity(answerIntent(context, ringing));
 }

 /** Decline: stop ringing here and tell the server, which tells the caller. */
 static void decline(Context context, String id) {
  Ringing ringing = current;
  stopRinging(context);
  if (ringing == null || (id != null && !ringing.id.equals(id))) return;
  current = null;
  CallService.Call connection = ringing.connection;
  if (connection != null) connection.finish(DisconnectCause.REJECTED);
  new Thread(() -> post(ringing.origin, "/api/calls/" + Uri.encode(ringing.id) + "/hangup", context.getSharedPreferences("device", 0).getString("id", "")), "call-decline").start();
 }

 static void post(String origin, String path, String device) {
  try {
   HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
   c.setInstanceFollowRedirects(false); c.setConnectTimeout(8000); c.setReadTimeout(8000);
   c.setRequestMethod("POST"); c.setDoOutput(true);
   String cookies = cookies(origin);
   if (!cookies.isEmpty()) c.setRequestProperty("Cookie", cookies);
   c.setRequestProperty("Origin", origin);
   c.setRequestProperty("X-Easter-Desktop", "e-server/1");
   c.setRequestProperty("Content-Type", "application/json");
   try { c.getOutputStream().write(new JSONObject().put("device", device).toString().getBytes("UTF-8")); c.getResponseCode(); } finally { c.disconnect(); }
  } catch (Exception e) {
   android.util.Log.w("EasterAndroid", "Declining on the server failed: " + e.getClass().getSimpleName());
  }
 }

 // ── the server says it is over ───────────────────────────────────────────────────────────
 static void ended(Context context, String id, String reason) {
  Ringing ringing = current;
  if (ringing == null || !ringing.id.equals(id)) {
   if ("missed".equals(reason)) missed(context, null);
   return;
  }
  if ("answered".equals(reason) && ringing.answered) return;   // this phone answered it: keep the call
  stopRinging(context);
  current = null;
  CallService.Call connection = ringing.connection;
  if (connection != null) connection.finish("missed".equals(reason) ? DisconnectCause.MISSED
   : "declined".equals(reason) ? DisconnectCause.REJECTED
   : "answered".equals(reason) ? DisconnectCause.ANSWERED_ELSEWHERE : DisconnectCause.REMOTE);
  if ("missed".equals(reason)) missed(context, ringing);
 }

 static void stopRinging(Context context) {
  context.getSystemService(NotificationManager.class).cancel(Push.NOTIFICATION);
  IncomingCall.closeAll();
 }

 /** Nobody answered on any device: one quiet notice. Tapping it opens the server it came from. */
 static void missed(Context context, Ringing ringing) {
  Push.channel(context);
  NotificationManager manager = context.getSystemService(NotificationManager.class);
  if (manager.getNotificationChannel("missed") == null) {
   NotificationChannel channel = new NotificationChannel("missed", "Missed calls", NotificationManager.IMPORTANCE_DEFAULT);
   channel.setDescription("Calls nobody answered on any of your devices");
   manager.createNotificationChannel(channel);
  }
  Intent open = new Intent(context, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
  if (ringing != null) open.putExtra(EXTRA_ORIGIN, ringing.origin);
  Notification.Builder note = new Notification.Builder(context, "missed")
   .setSmallIcon(R.drawable.app_icon)
   .setContentTitle("Missed " + (ringing != null && "video".equals(ringing.kind) ? "video" : "audio") + " call")
   .setContentText(ringing == null || ringing.name.isEmpty() ? "Someone called you on e-app" : "from " + ringing.name)
   .setCategory(Notification.CATEGORY_MISSED_CALL)
   .setAutoCancel(true).setShowWhen(true)
   .setContentIntent(PendingIntent.getActivity(context, 13, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
  if (ringing != null && ringing.face != null) note.setLargeIcon(ringing.face);
  try { manager.notify(MISSED, note.build()); } catch (SecurityException ignored) {}
 }
}
