package company.easter.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "Decline" on the incoming-call notification: stop ringing here. The caller hears no answer. */
public final class PushDismiss extends BroadcastReceiver {
 @Override public void onReceive(Context context, Intent intent) { Push.silence(context); }
}
