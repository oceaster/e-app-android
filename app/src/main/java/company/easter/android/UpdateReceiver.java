package company.easter.android;

import android.content.*;
import android.content.pm.PackageInstaller;
import android.util.Log;

/** Android's answer to an install. A confirmation is shown at once if e-app is in front, else at its next start. */
public final class UpdateReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
  int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
  if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
   Intent confirm=intent.getParcelableExtra(Intent.EXTRA_INTENT);
   Updater.wantsConfirmation(context,true);
   if(confirm!=null&&Updater.foreground){confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{context.startActivity(confirm);}catch(Exception ignored){}}
   Log.i(Updater.TAG,"Android asked to confirm the update.");
  }else if(status==PackageInstaller.STATUS_SUCCESS){
   Updater.clean(context,null);
  }else Log.w(Updater.TAG,"Update install failed: "+status+" "+intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
 }
}
