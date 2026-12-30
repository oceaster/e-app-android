package company.easter.android;

import android.content.Context;

/** What the shared code tells the updater, kept for its other readers. There is no updater here. */
final class Updater {
 static volatile boolean foreground=false;
 static volatile boolean choosingFile=false;
 static volatile long signingInUntil=0;
 static volatile boolean pageCall=false;
 static final boolean ready=false;
 static void schedule(Context context){}
 static String installedName(Context context)throws Exception{return context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;}
}
