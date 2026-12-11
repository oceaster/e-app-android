package company.easter.android;

import android.app.job.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.util.Log;

/** The background half of {@link Updater}: look for a release and install it while e-app is not in front. */
public final class UpdateJob extends JobService {
 @Override public boolean onStartJob(JobParameters params){
  new Thread(()->{
   Updater.check(getApplicationContext(),0,true);
   jobFinished(params,false);
  },"e-app-update").start();
  return true;
 }
 @Override public boolean onStopJob(JobParameters params){return true;}
}
