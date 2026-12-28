package company.easter.android;

import android.content.*;
import android.content.pm.PackageInstaller;
import android.util.Log;
import android.widget.Toast;

/** Android's answer to an install. A confirmation is shown at once if e-app is in front, else at its next start. */
public final class UpdateReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
  int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
  if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
   Intent confirm=intent.getParcelableExtra(Intent.EXTRA_INTENT);
   Updater.wantsConfirmation(context,true);
   if(confirm!=null&&Updater.foreground){confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{context.startActivity(confirm);Updater.questionShown(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1));}catch(Exception ignored){}}
   Log.i(Updater.TAG,"Android asked to confirm the update.");
  }else if(status==PackageInstaller.STATUS_SUCCESS){
   Updater.clean(context,null);
  }else{
   MainActivity.updateFailed();
   if(Updater.foreground&&status!=PackageInstaller.STATUS_FAILURE_ABORTED)Toast.makeText(context,status==PackageInstaller.STATUS_FAILURE_BLOCKED?"This phone blocked the e-app update. Allow installs from e-app in your phone's security settings.":"The e-app update could not be installed. Try again.",Toast.LENGTH_LONG).show();
   Log.w(Updater.TAG,"Update install failed: "+status+" "+intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
  }
 }
}
