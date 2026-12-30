package company.easter.android;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

/** The screen's half of {@link Updater}: look whenever e-app comes to the front and every five minutes
 *  while it is there; install once it is left. A confirmation Android asked for while e-app was away
 *  is shown now. */
final class Updates {
 private final MainActivity app;
 private UpdateModal modal;
 private final Runnable poll=new Runnable(){public void run(){look(0);app.clock.postDelayed(this,5*60*1000);}};
 Updates(MainActivity app){this.app=app;}

 private void look(long gap){
  final Context context=app.getApplicationContext();
  app.network.execute(()->{
   Updater.check(context,gap,true);
   app.tellSetup();
   show();
  });
 }
 /** A READY UPDATE IS A WINDOW THAT CANNOT BE CLOSED (Owen, 2026-12-22), over every screen. */
 void show(){app.runOnUiThread(()->{
  if(!Updater.ready||app.isFinishing()||app.isDestroyed())return;
  if(modal==null){String installed;try{installed=Updater.installedName(app);}catch(Exception e){installed="";}
   modal=new UpdateModal(app,installed,()->app.network.execute(()->{
    try{
     if(!app.getPackageManager().canRequestPackageInstalls()){
      app.runOnUiThread(()->{modal.ready(null);try{app.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+app.getPackageName())));}catch(Exception ignored){}});
      return;
     }
     Updater.installNow(app.getApplicationContext());
     if(!Updater.ready)app.runOnUiThread(()->modal.ready("gone"));
    }catch(Exception error){app.runOnUiThread(()->modal.ready("failed"));}
   }));}
  modal.show();
 });}
 /** Android did not install it: the button comes back. */
 static void failed(){MainActivity app=MainActivity.shown;if(app!=null)app.runOnUiThread(()->{UpdateModal modal=app.updates.modal;if(modal!=null)modal.ready("failed");});}
 void start(){show();end();look(Updater.wantsConfirmation(app)?0:15*1000);app.clock.postDelayed(poll,5*60*1000);}
 /** Left, not closed: this is when an update installs (UpdateJob), unless live work is under way. */
 void stop(){end();Updater.soon(app.getApplicationContext());}
 void end(){app.clock.removeCallbacks(poll);}
 /** The window is up: Back does not close it. */
 boolean shown(){return modal!=null&&modal.shown();}
}
