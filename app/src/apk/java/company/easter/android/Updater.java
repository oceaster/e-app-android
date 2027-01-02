package company.easter.android;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * SELF-UPDATE, AS SOON AS A RELEASE EXISTS. Owen, 2026-12-11: e-app is "just user sessions and a web
 * frame and some fluff ... the real session and data is on the server", so it should "attempt to
 * update as soon as possible whenever a new update is released, and quite aggressively", and
 * people rarely exit a phone app, they only leave it.
 *
 * So the app looks for a release when it starts, every time it comes back to the front, every five
 * minutes while it is in front, and every fifteen minutes (the platform's floor) from a background
 * job. A release is downloaded and verified at once. It is installed while the app is NOT in front
 * (left, or in the background job), because an install ends the app's process and Android will not
 * reopen it; the next open is then a fresh start of the new version, and Auto Join reconnects.
 * The one thing that still waits is live work: a file being chosen or saved, a sign-in that
 * went out to the browser, or a call ringing or in progress (in the page, or held by Android's
 * calling system).
 *
 * What is installed is proved first: the release's SHA256SUMS line, the same package, a higher
 * version code, and the SAME signing certificate as the installed app.
 *
 * Android asks the person once, the first time, to allow installs from e-app, and asks to confirm
 * the first update (the app that installed e-app was the browser). Every update after that is
 * installed by e-app itself, and Android 12 and later let it do that without asking.
 */
final class Updater {
 static final String TAG="EasterUpdate";
 static final String FEED="https://github.com/oceaster/e-app-android/releases/";
 static final String ASSET="Easter-e-app-Android.apk";
 static final long MAX_BYTES=64L*1024*1024;
 static final int JOB=4101,JOB_NOW=4102;
 static final String STATUS="company.easter.android.UPDATE_STATUS";

 /** Set by the activity: whether it is in front. */
 static volatile boolean foreground=false;
 /** Live work an install must not cut. Leaving e-app to choose a file or to sign in through the
  *  browser also puts it in the background, which is exactly when an install would run. */
 static volatile boolean choosingFile=false;
 static volatile long signingInUntil=0;
 /** A call in the page (call.js says so) or one ringing or held by Android's calling system (Calls). */
 static volatile boolean pageCall=false;
 /** A film or a song of the app's own Media is playing. */
 static volatile boolean libraryPlaying=false;
 static boolean liveWork(){return choosingFile||System.currentTimeMillis()<signingInUntil||pageCall||libraryPlaying||Fetches.busy()||Calls.busy();}
 /** Android wants the person to confirm this install (the first update, which e-app did not
  *  install itself). Kept across restarts: the next time e-app is in front it installs at once,
  *  so Android's confirmation appears while the person is there to answer it. */
 static boolean wantsConfirmation(Context context){
  // Held for the version that was asked about only: once an update lands, the new version owes nothing.
  return context.getSharedPreferences("update",0).getLong("confirm",-1)==installedCode(context);
 }
 static void wantsConfirmation(Context context,boolean value){
  context.getSharedPreferences("update",0).edit().putLong("confirm",value?installedCode(context):-1).apply();
 }
 static long installedCode(Context context){try{return context.getPackageManager().getPackageInfo(context.getPackageName(),0).getLongVersionCode();}catch(Exception e){return -2;}}
 static volatile long lastCheck=0;
 /** Whether a verified newer release is waiting on this device. */
 static volatile boolean ready=false;
 private static final Object lock=new Object();
 private static boolean running=false;

 /** Look for a release now, unless a look finished within `minimumGapMs`. Runs on the caller's thread. */
 static void check(Context context,long minimumGapMs,boolean install){
  synchronized(lock){if(running||SystemClock.elapsedRealtime()-lastCheck<minimumGapMs)return;running=true;}
  try{
   Log.i(TAG,"Looking for an update.");
   File apk=prepare(context);
   ready=apk!=null;
   if(apk!=null&&install)install(context,apk);
  }catch(Exception error){Log.w(TAG,"Update check failed ("+error.getClass().getSimpleName()+": "+error.getMessage()+")");}
  finally{synchronized(lock){running=false;lastCheck=SystemClock.elapsedRealtime();}}
 }

 /** The verified APK of a newer release, downloading it if needed, or null when this is the latest. */
 static File prepare(Context context)throws Exception{
  Feed feed=Feed.of(context);
  String tag=feed.latestTag();
  if(tag==null||compare(tag.replaceFirst("^v",""),installedName(context))<=0){clean(context,null);wantsConfirmation(context,false);return null;}
  File dir=new File(context.getCacheDir(),"update");dir.mkdirs();
  File apk=new File(dir,tag+".apk");
  if(apk.isFile()&&verified(context,apk))return apk;
  clean(context,null);dir.mkdirs();
  String sums=new String(feed.read(tag,"SHA256SUMS",4096),"UTF-8");
  String expected=null;
  for(String line:sums.split("\n")){String[] part=line.trim().split("\\s+\\*?");if(part.length==2&&part[1].equals(ASSET))expected=part[0].toLowerCase(Locale.ROOT);}
  if(expected==null||!expected.matches("[0-9a-f]{64}"))throw new IOException("The release has no checksum for its APK.");
  File part=new File(dir,tag+".part");
  MessageDigest digest=MessageDigest.getInstance("SHA-256");
  try(InputStream in=feed.open(tag,ASSET);OutputStream out=new FileOutputStream(part)){
   byte[] buffer=new byte[65536];long total=0;int n;
   while((n=in.read(buffer))!=-1){total+=n;if(total>MAX_BYTES)throw new IOException("The release APK is too large.");digest.update(buffer,0,n);out.write(buffer,0,n);}
  }
  if(!hex(digest.digest()).equals(expected)){part.delete();throw new IOException("The release APK does not match its checksum.");}
  if(!part.renameTo(apk))throw new IOException("The release APK could not be kept.");
  if(!verified(context,apk)){apk.delete();throw new IOException("The release APK is not a newer e-app signed by Easter Company.");}
  Log.i(TAG,"Update "+tag+" downloaded and verified.");
  return apk;
 }

 /** Same package, a higher version code, and exactly the installed app's signing certificates. */
 static boolean verified(Context context,File apk){
  try{
   PackageManager pm=context.getPackageManager();
   PackageInfo archive=pm.getPackageArchiveInfo(apk.getPath(),PackageManager.GET_SIGNING_CERTIFICATES);
   PackageInfo installed=pm.getPackageInfo(context.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
   if(archive==null||archive.signingInfo==null||installed.signingInfo==null)return false;
   if(!context.getPackageName().equals(archive.packageName))return false;
   if(archive.getLongVersionCode()<=installed.getLongVersionCode())return false;
   return certificates(archive.signingInfo).equals(certificates(installed.signingInfo));
  }catch(Exception error){return false;}
 }
 private static Set<String> certificates(SigningInfo info)throws Exception{
  Signature[] signers=info.hasMultipleSigners()?info.getApkContentsSigners():info.getSigningCertificateHistory();
  if(!info.hasMultipleSigners()&&signers!=null&&signers.length>0)signers=new Signature[]{signers[signers.length-1]};
  Set<String> out=new HashSet<>();
  for(Signature s:signers)out.add(hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())));
  return out;
 }

 /** Hand the APK to Android, if nothing live would be cut and the app may install. */
 static void install(Context context,File apk)throws Exception{install(context,apk,false);}
 /** The person asked for it, so it does not wait until e-app is left. */
 static void installNow(Context context)throws Exception{File apk=prepare(context);ready=apk!=null;if(apk!=null)install(context,apk,true);}
 private static void install(Context context,File apk,boolean asked)throws Exception{
  // Not while e-app is in front (an install ends its process), except to show a confirmation Android
  // asked for. Android 14's commitSessionAfterInstallConstraintsAreMet was tried and dropped: on an
  // API 34 emulator a session committed with "not in foreground" was still not installed three
  // minutes after the app was left (measured 2026-12-11), while a plain commit from the job is.
  boolean asking=foreground&&wantsConfirmation(context);
  if(!asked&&(liveWork()||(foreground&&!asking))){Log.i(TAG,"Update ready; waiting until e-app is not in use.");return;}
  if(!context.getPackageManager().canRequestPackageInstalls()){Log.i(TAG,"Update ready; installs from e-app are not allowed yet.");return;}
  PackageInstaller installer=context.getPackageManager().getPackageInstaller();
  // ANDROID IS STILL ASKING ABOUT THE LAST ONE. Its question, and Google's check of the file, cover
  // e-app; answering returns here, and starting over threw the answer away: "Session was abandoned",
  // again and again (Owen's phone, 2026-12-28).
  if(!asked&&waiting(installer)){Log.i(TAG,"Update already handed to Android; waiting for its answer.");return;}
  for(PackageInstaller.SessionInfo own:installer.getMySessions())try{installer.abandonSession(own.getSessionId());}catch(Exception ignored){}
  PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
  params.setAppPackageName(context.getPackageName());
  params.setSize(apk.length());
  if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
  if(Build.VERSION.SDK_INT>=33)params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE);
  int id=installer.createSession(params);
  try(PackageInstaller.Session session=installer.openSession(id)){
   try(InputStream in=new FileInputStream(apk);OutputStream out=session.openWrite("base.apk",0,apk.length())){
    byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);session.fsync(out);
   }
   Intent status=new Intent(STATUS).setClass(context,UpdateReceiver.class);
   PendingIntent sender=PendingIntent.getBroadcast(context,id,status,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
   session.commit(sender.getIntentSender());
   Log.i(TAG,"Update handed to Android ("+apk.getName()+").");
  }
 }

 private static final long ANSWER_MS=3*60*1000L;
 private static volatile int shown=-1;
 private static volatile long shownAt=0;
 /** Android's question about this update is on the screen now. One raised while e-app was away is not. */
 static void questionShown(int session){shown=session;shownAt=SystemClock.elapsedRealtime();}
 /** Whether that question is still to be answered. One nobody answers is given up. */
 private static boolean waiting(PackageInstaller installer){
  return shown!=-1&&SystemClock.elapsedRealtime()-shownAt<ANSWER_MS&&installer.getSessionInfo(shown)!=null;
 }

 /** Delete downloads other than `keep`. */
 static void clean(Context context,File keep){
  File dir=new File(context.getCacheDir(),"update");File[] files=dir.listFiles();
  if(files!=null)for(File f:files)if(keep==null||!f.equals(keep))f.delete();
 }

 /** The background job: every fifteen minutes with a network, and once whenever the app is left. */
 static void schedule(Context context){
  // An updater that fails to schedule must never stop e-app from opening.
  try{scheduleJob(context);}catch(Exception error){Log.w(TAG,"Update job not scheduled ("+error.getClass().getSimpleName()+")");}
 }
 private static void scheduleJob(Context context){
  JobScheduler jobs=context.getSystemService(JobScheduler.class);
  ComponentName service=new ComponentName(context,UpdateJob.class);
  if(jobs.getPendingJob(JOB)==null)jobs.schedule(new JobInfo.Builder(JOB,service).setPeriodic(15*60*1000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
 }
 static void soon(Context context){
  try{soonJob(context);}catch(Exception error){Log.w(TAG,"Update job not scheduled ("+error.getClass().getSimpleName()+")");}
 }
 private static void soonJob(Context context){
  context.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(JOB_NOW,new ComponentName(context,UpdateJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(60*1000L).build());
 }

 static String installedName(Context context)throws Exception{return context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;}
 static int compare(String a,String b){
  String[] x=a.split("[.-]"),y=b.split("[.-]");
  for(int i=0;i<3;i++){int p=i<x.length?num(x[i]):0,q=i<y.length?num(y[i]):0;if(p!=q)return Integer.compare(p,q);}
  return 0;
 }
 private static int num(String s){try{return Integer.parseInt(s);}catch(Exception e){return 0;}}
 static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b));return s.toString();}

 /** Where releases come from: GitHub, or (debuggable builds only) a folder, for testing two builds. */
 abstract static class Feed {
  abstract String latestTag()throws Exception;
  abstract InputStream open(String tag,String name)throws Exception;
  byte[] read(String tag,String name,int limit)throws Exception{
   try(InputStream in=open(tag,name)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("Too large.");out.write(b,0,n);}return out.toByteArray();}
  }
  static Feed of(Context context){
   if((context.getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0){
    File override=new File(context.getFilesDir(),"update-feed");
    if(override.isDirectory())return new Folder(override);
   }
   return new GitHub();
  }
 }
 /** GitHub's own redirect names the latest release, the same address desktop e-app asks. */
 static final class GitHub extends Feed {
  String latestTag()throws Exception{
   HttpURLConnection c=(HttpURLConnection)new URL(FEED+"latest").openConnection();
   c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setRequestMethod("HEAD");
   try{
    int status=c.getResponseCode();String to=c.getHeaderField("Location");String prefix=FEED+"tag/";
    if(status/100!=3||to==null||!to.startsWith(prefix))throw new IOException("The release feed did not name a release.");
    String tag=to.substring(prefix.length());
    if(!tag.matches("v\\d+\\.\\d+\\.\\d+"))throw new IOException("The release feed named an unexpected release.");
    return tag;
   }finally{c.disconnect();}
  }
  InputStream open(String tag,String name)throws Exception{
   // A pinned release, not `latest`, so a release published mid-download cannot change the file.
   URL url=new URL(FEED+"download/"+tag+"/"+name);
   for(int hop=0;hop<5;hop++){
    HttpURLConnection c=(HttpURLConnection)url.openConnection();
    c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);
    int status=c.getResponseCode();
    if(status/100==3){URL next=new URL(url,c.getHeaderField("Location"));c.disconnect();if(!"https".equals(next.getProtocol()))throw new IOException("Insecure redirect.");url=next;continue;}
    if(status!=200){c.disconnect();throw new IOException("Release download answered "+status+".");}
    return c.getInputStream();
   }
   throw new IOException("Too many redirects.");
  }
 }
 static final class Folder extends Feed {
  final File root;Folder(File root){this.root=root;}
  String latestTag()throws Exception{try(BufferedReader r=new BufferedReader(new FileReader(new File(root,"latest")))){return r.readLine().trim();}}
  InputStream open(String tag,String name)throws Exception{return new FileInputStream(new File(new File(root,tag),name));}
 }
}
