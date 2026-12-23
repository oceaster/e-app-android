package company.easter.android;

import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import org.json.JSONObject;

/**
 * Ringing this phone while the app is closed (Owen, 2026-12-22).
 *
 * The phone keeps its Firebase push address in e-cloud under the person's Company account
 * (PUT /v2/accounts/phones). When somebody calls them and no app of theirs is open, their
 * e-server asks e-cloud to ring, and Firebase delivers a data-only message here. It names the
 * server and the call and nothing else, so this shows "Incoming call" full screen; answering
 * opens that server, where the call is still ringing.
 *
 * Only once the address is kept does the app say EasterPush/1 to its servers (ready()), which is
 * what lets a server show this person as reachable on mobile.
 */
public final class Push extends FirebaseMessagingService {
 static final String CHANNEL = "calls", EXTRA_ORIGIN = "call_origin", EXTRA_CALL = "call_id";
 static final int NOTIFICATION = 7301;
 static final String PREFS = "push";

 static boolean ready(Context context) {
  return context.getSharedPreferences(PREFS, 0).getBoolean("kept", false);
 }

 /** Keep this phone's push address under the signed-in Company session. Off the main thread. */
 static void keep(Context context, String api, String session) {
  if (session == null || session.isEmpty()) return;
  final Context app = context.getApplicationContext();
  try {
   FirebaseMessaging.getInstance().getToken().addOnSuccessListener(address -> new Thread(() -> {
    boolean kept = send(api, session, "PUT", address, app.getSharedPreferences("device", 0).getString("id", ""));
    app.getSharedPreferences(PREFS, 0).edit().putBoolean("kept", kept).putString("address", kept ? address : "").apply();
   }, "push-keep").start());
  } catch (Exception e) {
   android.util.Log.w("EasterAndroid", "Push registration unavailable: " + e.getClass().getSimpleName());
  }
 }

 /** Signing out: this phone must stop ringing for that account. */
 static void forget(Context context, String api, String session) {
  final Context app = context.getApplicationContext();
  final String address = app.getSharedPreferences(PREFS, 0).getString("address", "");
  app.getSharedPreferences(PREFS, 0).edit().clear().apply();
  if (address.isEmpty() || session == null || session.isEmpty()) return;
  new Thread(() -> send(api, session, "DELETE", address, ""), "push-forget").start();
 }

 static boolean send(String api, String session, String method, String address, String device) {
  try {
   HttpURLConnection c = (HttpURLConnection) new URL(api + "/v2/accounts/phones").openConnection();
   c.setInstanceFollowRedirects(false); c.setConnectTimeout(10000); c.setReadTimeout(10000);
   c.setRequestMethod(method); c.setDoOutput(true);
   c.setRequestProperty("Authorization", "Bearer " + session);
   c.setRequestProperty("Content-Type", "application/json");
   try {
    c.getOutputStream().write(new JSONObject().put("token", address).put("device", device).toString().getBytes("UTF-8"));
    int status = c.getResponseCode();
    return status >= 200 && status < 300;
   } finally { c.disconnect(); }
  } catch (Exception e) {
   android.util.Log.w("EasterAndroid", "Push address request failed: " + e.getClass().getSimpleName());
   return false;
  }
 }

 @Override public void onNewToken(String address) {
  // A new address replaces the old one; MainActivity keeps it on its next start with the session.
  getSharedPreferences(PREFS, 0).edit().putBoolean("kept", false).putBoolean("renew", true).apply();
 }

 @Override public void onMessageReceived(RemoteMessage message) {
  Map<String, String> data = message.getData();
  String type = data.get("type");
  String origin = data.get("origin"), call = data.get("call");
  if (origin == null || call == null || !origin.startsWith("https://")) return;
  // Only a server this phone has opened may ring it (the same rule MainActivity.answer keeps).
  try { origin = MainActivity.server(origin); } catch (Exception e) { return; }
  if (!getSharedPreferences(PREFS, 0).getBoolean("seen:" + origin, false)) return;
  if ("call".equals(type)) Calls.incoming(this, origin, call);
  else if ("call-end".equals(type)) Calls.ended(this, call, String.valueOf(data.get("reason")));
 }

 static void channel(Context context) {
  NotificationManager manager = context.getSystemService(NotificationManager.class);
  if (manager.getNotificationChannel(CHANNEL) != null) return;
  NotificationChannel calls = new NotificationChannel(CHANNEL, "Calls", NotificationManager.IMPORTANCE_HIGH);
  calls.setDescription("Incoming audio and video calls");
  calls.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
   new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
  calls.enableVibration(true);
  calls.setVibrationPattern(new long[]{0, 800, 600, 800, 600, 800});
  calls.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
  manager.createNotificationChannel(calls);
 }

 static void ring(Context context, String origin, String call) {
  channel(context);
  Intent open = new Intent(context, MainActivity.class)
   .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
   .putExtra(EXTRA_ORIGIN, origin).putExtra(EXTRA_CALL, call);
  PendingIntent answer = PendingIntent.getActivity(context, 1, open,
   PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  Intent dismiss = new Intent(context, PushDismiss.class);
  PendingIntent later = PendingIntent.getBroadcast(context, 2, dismiss, PendingIntent.FLAG_IMMUTABLE);
  String host = Uri(origin);
  Notification.Builder note = new Notification.Builder(context, CHANNEL)
   .setSmallIcon(R.drawable.app_icon)
   .setContentTitle("Incoming call")
   .setContentText("Open e-app to answer" + (host.isEmpty() ? "" : " on " + host))
   .setCategory(Notification.CATEGORY_CALL)
   .setVisibility(Notification.VISIBILITY_PUBLIC)
   .setOngoing(true).setAutoCancel(true)
   .setTimeoutAfter(30000)
   .setContentIntent(answer)
   .setFullScreenIntent(answer, true)
   .addAction(new Notification.Action.Builder(null, "Decline", later).build())
   .addAction(new Notification.Action.Builder(null, "Answer", answer).build());
  try {
   context.getSystemService(NotificationManager.class).notify(NOTIFICATION, note.build());
  } catch (SecurityException e) {
   android.util.Log.w("EasterAndroid", "Notifications are not allowed; the call could not ring.");
  }
 }

 static String Uri(String origin) {
  try { return new URL(origin).getHost(); } catch (Exception e) { return ""; }
 }

 static void silence(Context context) {
  context.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
 }
}
