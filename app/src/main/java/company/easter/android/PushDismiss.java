package company.easter.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "Decline" on the incoming-call notification: stop ringing and tell the server (Calls.decline). */
public final class PushDismiss extends BroadcastReceiver {
 @Override public void onReceive(Context context, Intent intent) {
  Calls.decline(context, intent.getStringExtra(Calls.EXTRA_CALL));
 }
}
