package company.easter.android;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.webkit.*;
import android.webkit.CookieManager;
import android.widget.*;
import android.view.*;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import java.net.*;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import java.nio.ByteBuffer;

/** The setup view alone has native IPC. Remote documents never get a Java interface. */
public final class MainActivity extends Activity {
 static final String HOME="https://app.easter.local/", API="https://jyjshd22z3.execute-api.us-east-2.amazonaws.com";
 final ExecutorService network=Executors.newFixedThreadPool(4);
 WebView setup,remote; LinearLayout root; String token=""; volatile String origin=""; JSONObject saved;
 ValueCallback<Uri[]> files; PermissionRequest media; boolean mediaPermissionPending;
 View fullscreen; WebChromeClient.CustomViewCallback fullscreenClosed;
 final Map<String,WebSocketClient> sockets=new ConcurrentHashMap<>();
 final MicrosoftSignIn microsoft=new MicrosoftSignIn();
 JSONObject publicAccount;
 volatile int authGeneration=0;
 /** True once per app start, so a recreated activity or a left server never auto-joins again. */
 volatile boolean freshLaunch=false;
 static boolean started=false;
 String deviceId;
 final Handler clock=new Handler(Looper.getMainLooper());long lastActivitySignal;String downloadUrl;
 /** Whether the remote view shows the connection error page, and the address that failed. */
 volatile boolean showingError=false;
 // The server behind the open page has gone to sleep: the gateway answers 421 for it. The page says
 // so (assets/asleep-screen.js, the desktop's own) and only the person wakes it.
 volatile boolean asleep=false,waking=false,lostPage=false;volatile long wakingSince=0;volatile int answers=0;volatile String failedUrl="";
 /** A changed network (Wi-Fi back, Tailscale switched on) retries a page that could not be reached. */
 final ConnectivityManager.NetworkCallback retryOnNetwork=new ConnectivityManager.NetworkCallback(){
  @Override public void onAvailable(Network network){retrySoon();}
  @Override public void onCapabilitiesChanged(Network network,NetworkCapabilities caps){retrySoon();}
 };
 void retrySoon(){
  clock.removeCallbacks(retryError);
  clock.postDelayed(retryError,1500);
 }
 final Runnable retryError=()->{if(showingError&&remote!=null&&!failedUrl.isEmpty())remote.loadUrl(failedUrl,Collections.singletonMap("X-Easter-Desktop","e-server/1"));};
 // HEALTH AND DIAGNOSTICS (android-controller.mjs sends it): the last crash of this app, written by
 // the default handler as the process dies and handed to the controller on the next launch. Only
 // the exception's type, message and top frames, never a page or a token.
 static boolean crashHandlerInstalled=false;
 void installCrashHandler(){
  if(crashHandlerInstalled)return;crashHandlerInstalled=true;
  final Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
  final File file=new File(getFilesDir(),"crash.json");
  String version;try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){version="";}
  final String appVersion=version;
  Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
   try{JSONArray frames=new JSONArray();StackTraceElement[] trace=error.getStackTrace();for(int i=0;i<Math.min(20,trace.length);i++)frames.put(trace[i].toString());
    JSONObject crash=new JSONObject().put("kind","crash").put("type",error.getClass().getSimpleName()).put("message",String.valueOf(error.getMessage()).substring(0,Math.min(500,String.valueOf(error.getMessage()).length())))
     .put("frames",frames).put("version",appVersion).put("os","Android "+Build.VERSION.RELEASE).put("arch",Build.SUPPORTED_ABIS.length>0?Build.SUPPORTED_ABIS[0]:"");
    try(FileOutputStream out=new FileOutputStream(file)){out.write(crash.toString().getBytes("UTF-8"));}}catch(Throwable ignored){}
   if(previous!=null)previous.uncaughtException(thread,error);
  });
 }
 Object takeCrash(){
  File file=new File(getFilesDir(),"crash.json");if(!file.exists())return JSONObject.NULL;
  try(FileInputStream in=new FileInputStream(file)){byte[] bytes=new byte[(int)Math.min(file.length(),65536)];int read=in.read(bytes);return new JSONObject(new String(bytes,0,Math.max(read,0),"UTF-8"));}
  catch(Exception e){return JSONObject.NULL;}finally{file.delete();}
 }
 @Override public void onCreate(Bundle state){super.onCreate(state);installCrashHandler();freshLaunch=(state==null||!started)&&getIntent().getData()==null;started=true;getWindow().setStatusBarColor(0xff111113);getWindow().setNavigationBarColor(0xff111113);
  root=new LinearLayout(this);root.setOrientation(1);setContentView(root);
  setup=web();setup.addJavascriptInterface(new Bridge(),"AndroidHost");root.addView(setup,new LinearLayout.LayoutParams(-1,0,1));
  setup.setWebViewClient(new WebViewClient(){
   @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
    if(!r.getUrl().toString().startsWith(HOME))return empty();
    try{String path=r.getUrl().getPath().substring(1);if(path.isEmpty())path="shell.html";
     if(path.contains(".."))return empty();String mime=path.endsWith(".mjs")||path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":path.endsWith(".svg")?"image/svg+xml":path.endsWith(".png")?"image/png":"text/html";
     return new WebResourceResponse(mime,"UTF-8",getAssets().open(path));
    }catch(Exception e){return empty();}
   }
   @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return !r.getUrl().toString().startsWith(HOME);}
  });
  deviceId=getSharedPreferences("device",0).getString("id","");if(deviceId.isEmpty()){deviceId=UUID.randomUUID().toString();getSharedPreferences("device",0).edit().putString("id",deviceId).apply();}
  restore();setup.loadUrl(HOME+"shell.html");handle(getIntent());keepPush();Updater.schedule(this);try{getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(retryOnNetwork);}catch(Exception ignored){}
 }
 WebResourceResponse empty(){return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
 WebView web(){WebView w=new WebView(this);w.setBackgroundColor(0xff111113);WebSettings s=w.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setMediaPlaybackRequiresUserGesture(false);s.setUserAgentString(s.getUserAgentString()+" EasterAndroid/0.1.0");
  w.setWebChromeClient(new WebChromeClient(){
   @Override public boolean onJsConfirm(WebView view,String url,String message,JsResult result){new AlertDialog.Builder(MainActivity.this).setMessage(message).setPositiveButton("Continue",(d,n)->result.confirm()).setNegativeButton("Cancel",(d,n)->result.cancel()).setOnCancelListener(d->result.cancel()).show();return true;}
   @Override public boolean onJsPrompt(WebView view,String url,String message,String defaultValue,JsPromptResult result){
    String requester=httpsOrigin(url);
    if(view!=remote||!remoteOrigin(requester,origin)||!message.equals("easter-android"))return false;
    try{JSONObject p=new JSONObject(defaultValue);String action=p.getString("action");String id=p.optString("id");
     if(!action.startsWith("socket-")&&!requester.equals(origin)){result.cancel();return true;}
     if(action.equals("device")){result.confirm(deviceId);return true;}
     if(action.equals("asleep")){result.confirm("true");if(p.optString("choice").equals("back"))home();else wakeOpenPage();return true;}
     // The sub-app this client last had open, one record whatever server it is on (chrome-host.js).
     if(action.equals("lastApp")){
      android.content.SharedPreferences kept=getSharedPreferences("window",0);String route=p.optString("save");
      if(route.matches("[a-z]{1,24}"))kept.edit().putString("lastApp",route).apply();
      result.confirm(route.isEmpty()?kept.getString("lastApp",""):route);return true;}
     // The name the person gave this phone (Settings > About > Device name), and whether it is a
     // phone or a tablet, so their other devices can say which one has the music (Media's devices list).
     if(action.equals("deviceName")){
      String name=null;
      try{name=android.provider.Settings.Global.getString(getContentResolver(),"device_name");}catch(Exception ignored){}
      if(name==null||name.trim().isEmpty())try{name=android.provider.Settings.Secure.getString(getContentResolver(),"bluetooth_name");}catch(Exception ignored){}
      if(name==null||name.trim().isEmpty())name=Build.MODEL;
      boolean tablet=getResources().getConfiguration().smallestScreenWidthDp>=600;
      result.confirm(new JSONObject().put("name",name.trim()).put("type",tablet?"tablet":"phone").toString());return true;}
     if(action.equals("pinProvider")){
      String target=p.getString("url");
      if(!"https".equals(Uri.parse(target).getScheme())){result.cancel();return true;}
      Updater.signingInUntil=System.currentTimeMillis()+600000;
      external(target);result.confirm("true");return true;
     }
     // A call ringing or live in the page: the updater must not restart the app under it.
     if(action.equals("inCall")){Updater.pageCall=p.optBoolean("active");result.confirm("ok");return true;}
     if(action.equals("callsListening")){listening=p.optBoolean("active");result.confirm("ok");return true;}
     // Whether the phone already lets e-app use the camera and microphone, asked without opening either.
     if(action.equals("mediaPermission")){
      // Asked at connect, as the camera used to be, but through Android's own question: it opens no device.
      if(p.optBoolean("ask")){ArrayList<String> missing=new ArrayList<>();
       for(String permission:new String[]{android.Manifest.permission.CAMERA,android.Manifest.permission.RECORD_AUDIO})
        if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED)missing.add(permission);
       if(!missing.isEmpty()&&!mediaPermissionPending){mediaPermissionPending=true;requestPermissions(missing.toArray(new String[0]),43);}}
      result.confirm(new JSONObject()
      .put("camera",checkSelfPermission(android.Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)
      .put("microphone",checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED).toString());return true;}
     if(action.equals("home")){home();result.confirm("true");return true;}
     if(action.equals("signOut")){home();setup.evaluateJavascript("window.eServerSetup.signOut()",null);result.confirm("true");return true;}
     if(action.equals("socket-open")){openSocket(id,p.getString("url"),p.optJSONArray("protocols"),requester);}
     else if(action.equals("socket-send")){WebSocketClient socket=sockets.get(socketKey(requester,id));if(socket==null||!socket.isOpen())throw new Exception();if(p.optBoolean("binary"))socket.send(Base64.decode(p.getString("data"),2));else socket.send(p.getString("data"));}
     else if(action.equals("socket-close")){WebSocketClient socket=sockets.remove(socketKey(requester,id));if(socket!=null)socket.close(p.optInt("code",1000),p.optString("reason",""));}
     result.confirm("true");
    }catch(Exception e){result.confirm("false");}return true;
   }
   @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){if(files!=null)files.onReceiveValue(null);files=callback;Updater.choosingFile=true;try{startActivityForResult(params.createIntent(),41);}catch(Exception e){files.onReceiveValue(null);files=null;}return true;}
   @Override public void onPermissionRequest(PermissionRequest request){runOnUiThread(()->{
    if(w!=remote||!mayRecord(request)){request.deny();return;}
    ArrayList<String> missing=new ArrayList<>();
    for(String resource:request.getResources()){
     String permission=mediaPermission(resource);
     if(permission!=null&&checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED)missing.add(permission);
    }
    if(missing.isEmpty()||mediaPermissionPending){
     answerMedia(request);
     return;
    }
    media=request;
    mediaPermissionPending=true;
    requestPermissions(missing.toArray(new String[0]),42);
   });}
   // A video's full-screen button: Android hands over the picture and the app shows it.
   @Override public void onShowCustomView(View view,CustomViewCallback callback){
    if(w!=remote||fullscreen!=null){callback.onCustomViewHidden();return;}
    fullscreen=view;fullscreenClosed=callback;view.setBackgroundColor(0xff000000);
    addContentView(view,new FrameLayout.LayoutParams(-1,-1));root.setVisibility(View.INVISIBLE);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
   }
   @Override public void onHideCustomView(){leaveFullscreen();}
   @Override public void onPermissionRequestCanceled(PermissionRequest request){
    if(media==request)media=null;
   }
  });return w;
 }
 @Override public void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);Updater.choosingFile=false;if(request==41&&files!=null){files.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data));files=null;}if(request==43&&result==RESULT_OK&&data!=null&&downloadUrl!=null){final Uri destination=data.getData();final String source=downloadUrl;downloadUrl=null;network.execute(()->download(source,destination));}}
 void leaveFullscreen(){
  if(fullscreen==null)return;
  View view=fullscreen;WebChromeClient.CustomViewCallback closed=fullscreenClosed;fullscreen=null;fullscreenClosed=null;
  ((ViewGroup)view.getParent()).removeView(view);root.setVisibility(View.VISIBLE);
  getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
  closed.onCustomViewHidden();
 }
 /** The server's own pages may use the camera and microphone; the Harness frame only records voice messages. */
 boolean mayRecord(PermissionRequest request){
  String from=request.getOrigin().toString();
  if(sameOrigin(from,origin))return true;
  if(!sameOrigin(from,harnessOrigin(origin)))return false;
  for(String resource:request.getResources())if(!PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource))return false;
  return true;
 }
 static String mediaPermission(String resource){
  if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource))return android.Manifest.permission.CAMERA;
  if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource))return android.Manifest.permission.RECORD_AUDIO;
  return null;
 }
 void answerMedia(PermissionRequest request){
  ArrayList<String> granted=new ArrayList<>();
  for(String resource:request.getResources()){
   String permission=mediaPermission(resource);
   if(permission!=null&&checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED)granted.add(resource);
  }
  if(granted.isEmpty())request.deny();
  else request.grant(granted.toArray(new String[0]));
 }
 @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){
  super.onRequestPermissionsResult(request,names,results);
  if(request==43){mediaPermissionPending=false;if(remote!=null)remote.evaluateJavascript("window.dispatchEvent(new Event('eapp-media-permission'))",null);return;}
  if(request!=42)return;
  PermissionRequest pending=media;
  media=null;
  mediaPermissionPending=false;
  if(pending!=null)answerMedia(pending);
 }
 static String server(String input)throws Exception{URI u=new URI(input.trim());if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||!(u.getPath().isEmpty()||u.getPath().equals("/")))throw new Exception("Enter the full HTTPS origin of your e-server.");return "https://"+u.getRawAuthority();}
 static String httpsOrigin(String url){
  try{return server(new URI(url).resolve("/").toString());}catch(Exception e){return "";}
 }
 static boolean sameOrigin(String url,String expected){return !expected.isEmpty()&&httpsOrigin(url).equals(expected);}
 // The desktop client hosts the Harness on the selected server's companion TLS port.
 static String harnessOrigin(String address){
  try{return "https://"+new URI(address).getHost()+":8443";}catch(Exception e){return "";}
 }
 static boolean remoteOrigin(String candidate,String address){
  return !candidate.isEmpty()&&!address.isEmpty()&&(candidate.equals(address)||candidate.equals(harnessOrigin(address)));
 }
 void external(String url){try{Uri u=Uri.parse(url);if("https".equals(u.getScheme())&&u.getUserInfo()==null)startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception e){Toast.makeText(this,"No browser could open this link.",Toast.LENGTH_LONG).show();}}
 // PAYMENTS STAY IN THE APP (Owen, 2026-12-28): the payment company's own page, under a bar with a
 // Close button. It has no Java interface, and the setup view cannot read it, so the card never
 // reaches the app. It closes by itself when the service sends the person back to its own site.
 LinearLayout paying;WebView payPage;CompletableFuture<String> payAnswer;
 /** What an address means, as desktop/payment.cjs reads it: `done`, `cancelled`, or "" to carry on. */
 static String payOutcome(String value){
  Uri u=Uri.parse(value);String host=u.getHost();
  if(!"https".equals(u.getScheme())||host==null||!host.matches("(launcher\\.|www\\.)?easter\\.company"))return "";
  String path=u.getPath()==null?"":u.getPath(),part=u.getFragment()==null?"":u.getFragment();
  return part.startsWith("instance-ready/")||path.matches("/payment-method/saved/?")?"done":"cancelled";
 }
 void showPayment(String url,CompletableFuture<String> answer){
  endPayment("closed");Uri u=Uri.parse(url);
  if(!"https".equals(u.getScheme())||u.getUserInfo()!=null){answer.completeExceptionally(new Exception("address"));return;}
  payAnswer=answer;paying=new LinearLayout(this);paying.setOrientation(LinearLayout.VERTICAL);
  LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackgroundColor(0xff111113);
  int gap=(int)(16*getResources().getDisplayMetrics().density);bar.setPadding(gap,0,0,0);
  TextView title=new TextView(this);title.setText("Payment");title.setTextColor(0xffeeeeee);title.setTextSize(17);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  Button close=new Button(this,null,android.R.attr.borderlessButtonStyle);close.setText("Close");close.setAllCaps(false);close.setTextColor(0xffe4c486);close.setOnClickListener(v->endPayment("closed"));bar.addView(close);
  payPage=new WebView(this);WebSettings s=payPage.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  CookieManager.getInstance().setAcceptThirdPartyCookies(payPage,true); // a bank's own check runs in a frame
  payPage.setWebViewClient(new WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){
    if(!r.isForMainFrame())return false;
    String next=r.getUrl().toString(),said=payOutcome(next);
    if(!said.isEmpty()){endPayment(said);return true;}
    return !"https".equals(r.getUrl().getScheme());
   }
   // A redirect or a script can arrive without the question above.
   @Override public void onPageStarted(WebView w,String next,android.graphics.Bitmap icon){String said=payOutcome(next);if(!said.isEmpty())endPayment(said);}
   @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame()&&w==payPage)endPayment("failed");}
  });
  paying.addView(bar,new LinearLayout.LayoutParams(-1,-2));paying.addView(payPage,new LinearLayout.LayoutParams(-1,0,1));
  setup.setVisibility(View.GONE);root.addView(paying,new LinearLayout.LayoutParams(-1,0,1));payPage.loadUrl(url);
 }
 void endPayment(String said){
  if(paying==null)return;
  LinearLayout old=paying;WebView page=payPage;CompletableFuture<String> answer=payAnswer;paying=null;payPage=null;payAnswer=null;
  root.removeView(old);if(remote==null)setup.setVisibility(View.VISIBLE);
  // Not inside the page's own callback, which is where this is usually called from.
  clock.post(page::destroy);answer.complete(said);
 }
 // Between choosing a server and its first page there is something to look at, and it says what.
 View opening;
 void showOpening(){
  hideOpening();
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setGravity(Gravity.CENTER);box.setBackgroundColor(0xff111113);
  box.addView(new ProgressBar(this));
  TextView words=new TextView(this);words.setText("Opening your e-server…");words.setTextColor(0xffeeeeee);words.setTextSize(16);words.setPadding(0,36,0,0);words.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  box.addView(words,new LinearLayout.LayoutParams(-2,-2));
  opening=box;addContentView(box,new FrameLayout.LayoutParams(-1,-1));
 }
 void hideOpening(){if(opening!=null){((ViewGroup)opening.getParent()).removeView(opening);opening=null;}}
 void connect(String address)throws Exception{String checked=server(address);getSharedPreferences("push",0).edit().putBoolean("seen:"+checked,true).apply();if(token.isEmpty())throw new Exception("Sign in before choosing an e-server.");runOnUiThread(()->{home();origin=checked;setup.setVisibility(View.GONE);remote=web();CookieManager.getInstance().setAcceptThirdPartyCookies(remote,false);root.addView(remote,new LinearLayout.LayoutParams(-1,0,1));showOpening();
  remote.setOverScrollMode(View.OVER_SCROLL_NEVER);
  remote.setDownloadListener((url,agent,disposition,mime,length)->{if(!sameOrigin(url,origin)){external(url);return;}downloadUrl=url;Updater.choosingFile=true;Intent choose=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime==null?"application/octet-stream":mime).putExtra(Intent.EXTRA_TITLE,URLUtil.guessFileName(url,disposition,mime));startActivityForResult(choose,43);});
  remote.setWebViewClient(new WebViewClient(){
   String attemptedPin="";
   boolean inChrome=false, binding=false;
   @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){return intercept(r,checked);}
   @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){
    String url=r.getUrl().toString();
    // The connection error page's three links are the app's, never the page's (ConnectionError).
    if(sameOrigin(url,checked)){
     String path=r.getUrl().getPath();
     if(ConnectionError.RETRY_PATH.equals(path)){w.loadUrl(failedUrl.isEmpty()?checked:failedUrl,Collections.singletonMap("X-Easter-Desktop","e-server/1"));return true;}
     if(ConnectionError.SERVERS_PATH.equals(path)){home();return true;}
     if(ConnectionError.TAILSCALE_PATH.equals(path)){Intent open=getPackageManager().getLaunchIntentForPackage(ConnectionError.TAILSCALE_PACKAGE);if(open!=null)try{startActivity(open);}catch(Exception ignored){}return true;}
     return false;
    }
    if(r.isForMainFrame()){external(url);return true;}
    return !sameOrigin(url,harnessOrigin(checked));
   }
   @Override public void onPageCommitVisible(WebView view,String url){if(view==remote)hideOpening();}
   @Override public void onPageFinished(WebView view,String url){
    if(view==remote)hideOpening();
    // A new page holds no call: a call it had ended with the old page (call.js says so again if not).
    if(view==remote){Updater.pageCall=false;listening=false;loaded=checked;}
    if(view==remote&&asleep)asleepScreen(waking?"waking":"asleep");
    if(view!=remote||!url.equals(view.getUrl())||!sameOrigin(url,checked))return;
    String path=Uri.parse(url).getPath();
    String pin=pinSession(checked);
    if(publicAccount!=null)view.evaluateJavascript("window.__eappAccount="+publicAccount+";window.dispatchEvent(new CustomEvent('e-app:account',{detail:window.__eappAccount}));",null);
    if("/desktop/chrome/".equals(path)){
     if(!inChrome)view.clearHistory();
     inChrome=true;
     return;
    }
    inChrome=false;
    if("/desktop/auth/company".equals(path)){
     if(!binding){
      binding=true;
      bind(view,checked,()->binding=false);
     }
     return;
    }
    // The server can already have a binding for the current PIN session, so its
    // landing page does not always go through Company handoff.
    if(!pin.isEmpty()&&!pin.equals(attemptedPin)){
     attemptedPin=pin;
     view.loadUrl(checked+chromePath(checked));
    }
   }
   @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){if(w==remote&&r.isForMainFrame())Toast.makeText(MainActivity.this,"The e-server could not be reached. Check your connection or VPN.",Toast.LENGTH_LONG).show();}
  });remote.loadUrl(checked,Collections.singletonMap("X-Easter-Desktop","e-server/1"));});}
 static String pinSession(String address){
  String cookies=CookieManager.getInstance().getCookie(address);
  if(cookies!=null)for(String pair:cookies.split(";")){
   String cookie=pair.trim();
   if(cookie.startsWith("sec_session="))return cookie.substring("sec_session=".length());
  }
  return "";
 }
 static String chromePath(String address){return "/desktop/chrome/?origin="+Uri.encode(address);}
 void bind(WebView view,String address,Runnable finished){
  network.execute(()->{
   boolean ok=false;
   try{
    JSONObject answer=request(address+"/desktop/auth/company","POST",new JSONObject().put("next",chromePath(address)).toString(),true);
    ok=new JSONObject(answer.getString("body")).optBoolean("ok");
   }catch(Exception ignored){}
   final boolean authorized=ok;
   runOnUiThread(()->{
    finished.run();
    if(view!=remote||!address.equals(origin))return;
    if(authorized)view.loadUrl(address+chromePath(address));
    else Toast.makeText(this,"Sign in to this e-server to continue.",Toast.LENGTH_LONG).show();
   });
  });
 }
 WebResourceResponse intercept(WebResourceRequest request,String address){
  String url=request.getUrl().toString();
  if(!request.getMethod().equals("GET")||!remoteOrigin(httpsOrigin(url),address))return null;
  if(request.isForMainFrame()&&!sameOrigin(url,address))return empty();
  try{
   if(url.equals(address+"/__eapp_pin_recovery")&&address.equals(origin)){
    JSONObject reply=request(address+"/auth/pin-reset","POST","{\"step\":\"begin\"}",true);
    String challenge=reply.optInt("status")==200?new JSONObject(reply.getString("body")).optString("challenge"):"";
    return new WebResourceResponse("text/plain","UTF-8",200,"OK",Collections.singletonMap("Cache-Control","no-store"),new ByteArrayInputStream(challenge.getBytes("UTF-8")));
   }
   if(request.getUrl().getPath().equals("/__eapp_android_native.js"))return new WebResourceResponse("application/javascript","UTF-8",getAssets().open("android-remote.js"));
   if(request.getUrl().getPath().equals("/__eapp_android_chrome.css")&&sameOrigin(url,address))
    return new WebResourceResponse("text/css","UTF-8",getAssets().open("android-chrome.css"));
   HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(29000);
   for(Map.Entry<String,String> h:request.getRequestHeaders().entrySet())if(!h.getKey().equalsIgnoreCase("Accept-Encoding")&&!h.getKey().equalsIgnoreCase("If-None-Match")&&!h.getKey().equalsIgnoreCase("If-Modified-Since"))c.setRequestProperty(h.getKey(),h.getValue());
   c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("X-Easter-Desktop","e-server/1");String cookies=CookieManager.getInstance().getCookie(url);if(cookies!=null)c.setRequestProperty("Cookie",cookies);
   int status=c.getResponseCode();if(sameOrigin(url,address)&&address.equals(origin)){if(status==421){
     String accept=String.valueOf(request.getRequestHeaders().get("Accept"));
     if(request.isForMainFrame()||accept.startsWith("text/html"))lostPage=true;
     answers=0;if(!asleep){asleep=true;asleepScreen("asleep");}
    // Its own answer is sooner than the cloud's word that it is up; not one from before it went (desktop asleep.cjs).
    }else if(status<400&&asleep){answers++;if(!waking||(answers>1&&SystemClock.elapsedRealtime()-wakingSince>8000))awake(address,true);}}
   // A server that is restarting: its address answers, with no page to show.
   if(request.isForMainFrame()&&status>=502&&status<=504&&c.getContentLengthLong()==0){c.disconnect();throw new IOException("restarting");}
   if(request.isForMainFrame())showingError=false;Map<String,String> headers=new HashMap<>();for(Map.Entry<String,List<String>> h:c.getHeaderFields().entrySet()){if(h.getKey()==null)continue;if(h.getKey().equalsIgnoreCase("Set-Cookie")){for(String cookie:h.getValue())CookieManager.getInstance().setCookie(url,cookie);}else if(!h.getKey().equalsIgnoreCase("Content-Length")&&!h.getKey().equalsIgnoreCase("Content-Encoding"))headers.put(h.getKey(),String.join(", ",h.getValue()));}
   if(status>=300&&status<400){String next=new URI(url).resolve(c.getHeaderField("Location")).toString();c.disconnect();if(request.isForMainFrame()?!sameOrigin(next,address):!remoteOrigin(httpsOrigin(next),address))return empty();String html="<meta http-equiv=\"refresh\" content=\"0;url="+android.text.TextUtils.htmlEncode(next)+"\">";return new WebResourceResponse("text/html","UTF-8",new ByteArrayInputStream(html.getBytes("UTF-8")));}
   String type=c.getContentType();if(type==null)type="application/octet-stream";type=type.split(";")[0];
   InputStream in=status>=400?c.getErrorStream():c.getInputStream();if(in==null)in=new ByteArrayInputStream(new byte[0]);
   if(type.equals("text/html")){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>8388608)throw new IOException();bytes.write(buffer,0,n);}in.close();c.disconnect();String html=bytes.toString("UTF-8");String nonce="";for(Map.Entry<String,String> h:headers.entrySet())if(h.getKey().equalsIgnoreCase("Content-Security-Policy")){java.util.regex.Matcher match=java.util.regex.Pattern.compile("'nonce-([^']+)'").matcher(h.getValue());if(match.find())nonce=" nonce=\""+android.text.TextUtils.htmlEncode(match.group(1))+"\"";}String script="<script src=\"/__eapp_android_native.js\" data-server-origin=\""+android.text.TextUtils.htmlEncode(address)+"\" data-harness-origin=\""+android.text.TextUtils.htmlEncode(harnessOrigin(address))+"\""+nonce+"></script>";int head=html.indexOf("<head>");html=head>=0?html.substring(0,head+6)+script+html.substring(head+6):script+html;if(request.isForMainFrame()&&"/desktop/chrome/".equals(request.getUrl().getPath())){
    String sheet="<link rel=\"stylesheet\" href=\"/__eapp_android_chrome.css\">";
    int headEnd=html.indexOf("</head>");
    if(headEnd>=0)html=html.substring(0,headEnd)+sheet+html.substring(headEnd);
   }
   in=new ByteArrayInputStream(html.getBytes("UTF-8"));}
   else {
    final HttpURLConnection connection=c;
    final long start=status==206?rangeStart(c.getHeaderField("Content-Range")):0;
    in=new FilterInputStream(in){
     // WebView skips to the start of a requested range by itself. The server has already done
     // that for a 206, so that first skip is counted and nothing is thrown away.
     long skipped=0;
     @Override public long skip(long n)throws IOException{if(skipped<start){long step=Math.min(n,start-skipped);skipped+=step;return step;}return super.skip(n);}
     // A part's own size would be read as the whole file's and refuse a later start.
     @Override public int available()throws IOException{return start>0?0:super.available();}
     @Override public void close()throws IOException{super.close();connection.disconnect();}
    };
   }
   return new WebResourceResponse(type,"UTF-8",status,"Response",headers,in);
  }catch(Exception e){
   // The page itself could not be fetched: show what went wrong, not a line of grey text.
   if(request.isForMainFrame()){failedUrl=url;showingError=true;WebResourceResponse page=ConnectionError.page(this,e,address);if(page!=null)return page;}
   return new WebResourceResponse("text/plain","UTF-8",502,"Unavailable",Collections.emptyMap(),new ByteArrayInputStream("The e-server could not be reached.".getBytes()));
  }
 }
 /** The first byte of `bytes 100-200/300`, or 0. */
 static long rangeStart(String range){
  try{return Long.parseLong(range.substring(range.indexOf(' ')+1,range.indexOf('-')).trim());}catch(Exception e){return 0;}
 }
 void download(String source,Uri destination){try{HttpURLConnection c=(HttpURLConnection)new URL(source).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("X-Easter-Desktop","e-server/1");String cookies=CookieManager.getInstance().getCookie(source);if(cookies!=null)c.setRequestProperty("Cookie",cookies);try{if(c.getResponseCode()!=200)throw new IOException();try(InputStream in=c.getInputStream();OutputStream out=getContentResolver().openOutputStream(destination)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}}finally{c.disconnect();}runOnUiThread(()->Toast.makeText(this,"File saved.",Toast.LENGTH_LONG).show());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,"The file could not be saved. Try again.",Toast.LENGTH_LONG).show());}}
 /** Draw the sleeping screen over the open page: "asleep", "waking", "failed", or "" to clear it. */
 void asleepScreen(String screen){runOnUiThread(()->{
  if(remote==null)return;
  try(InputStream in=getAssets().open("asleep-screen.js")){
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))>0)bytes.write(b,0,n);
   remote.evaluateJavascript(bytes.toString("UTF-8").trim()+"("+JSONObject.quote(screen)+").then(choice=>{if(choice)prompt('easter-android',JSON.stringify({action:'asleep',choice}));});0",null);
  }catch(IOException ignored){}
 });}
 void wakeOpenPage(){
  if(waking||remote==null||origin.isEmpty())return;
  waking=true;wakingSince=SystemClock.elapsedRealtime();answers=0;asleepScreen("waking");
  setup.evaluateJavascript("window.eServerSetup.wakeOpenPage("+JSONObject.quote(origin)+").catch(()=>{});0",null);
 }
 /** The wake is over, or somebody else woke it. The page they left is shown again. */
 void awake(String address,boolean ready){runOnUiThread(()->{
  if(remote==null||!address.equals(origin)||!asleep)return;
  waking=false;
  if(!ready){asleepScreen("failed");return;}
  asleep=false;asleepScreen("");
  if(lostPage){lostPage=false;remote.reload();}
  else remote.evaluateJavascript("window.dispatchEvent(new Event('easter:session-check'))",null);
 });}
 @Override public void onUserInteraction(){
  super.onUserInteraction();
  long now=SystemClock.elapsedRealtime();
  if(remote!=null&&now-lastActivitySignal>=1000){
   lastActivitySignal=now;
   remote.evaluateJavascript("window.dispatchEvent(new Event('easter:session-activity'))",null);
  }
 }
 static String socketKey(String requester,String id){return requester+"#"+id;}
 void socketEvent(WebView owner,String requester,String id,String kind,Object data){
  try{
   JSONObject event=new JSONObject().put("origin",requester).put("id",id).put("kind",kind).put("data",data);
   runOnUiThread(()->{if(remote==owner)owner.evaluateJavascript("window.__androidDispatch&&window.__androidDispatch("+event+")",null);});
  }catch(Exception ignored){}
 }
 void openSocket(String id,String address,JSONArray protocols,String requester)throws Exception{
  URI uri=new URI(address);if(!uri.getScheme().equals("wss")||!sameOrigin(address.replaceFirst("^wss:","https:"),requester)||sockets.size()>=16||id.length()>160)throw new Exception();
  WebView owner=remote;
  String key=socketKey(requester,id);
  if(sockets.containsKey(key))throw new Exception();
  Map<String,String> headers=new HashMap<>();headers.put("X-Easter-Desktop","e-server/1");headers.put("Origin",requester);if(Push.ready(this))headers.put("User-Agent","EasterAndroid/"+BuildConfigVersion()+" EasterPush/1");String cookies=CookieManager.getInstance().getCookie(address.replaceFirst("^wss:","https:"));if(cookies!=null)headers.put("Cookie",cookies);
  if(protocols!=null&&protocols.length()>0){List<String> names=new ArrayList<>();for(int i=0;i<protocols.length();i++){String name=protocols.getString(i);if(!name.matches("[a-zA-Z0-9_.-]{1,128}"))throw new Exception();names.add(name);}headers.put("Sec-WebSocket-Protocol",String.join(", ",names));}
  WebSocketClient socket=new WebSocketClient(uri,headers){
   @Override public void onOpen(ServerHandshake handshake){socketEvent(owner,requester,id,"open",handshake.getFieldValue("Sec-WebSocket-Protocol"));}
   @Override public void onMessage(String text){socketEvent(owner,requester,id,"message",text);}
   @Override public void onMessage(ByteBuffer bytes){byte[] b=new byte[bytes.remaining()];bytes.get(b);socketEvent(owner,requester,id,"binary",Base64.encodeToString(b,2));}
   @Override public void onClose(int code,String reason,boolean remoteClose){sockets.remove(key,this);try{socketEvent(owner,requester,id,"close",new JSONObject().put("code",code).put("reason",reason).put("wasClean",code==1000));}catch(Exception ignored){}}
   @Override public void onError(Exception error){socketEvent(owner,requester,id,"error",JSONObject.NULL);}
  };socket.setConnectionLostTimeout(30);sockets.put(key,socket);socket.connect();
 }
 void home(){asleep=waking=lostPage=false;endPayment("closed");loaded="";hideOpening();leaveFullscreen();media=null;for(WebSocketClient socket:sockets.values())socket.close();sockets.clear();if(remote!=null){root.removeView(remote);remote.destroy();remote=null;}origin="";setup.setVisibility(View.VISIBLE);}
 @Override public void onBackPressed(){
  if(updateModal!=null&&updateModal.shown())return;
  if(fullscreen!=null){leaveFullscreen();return;}
  if(paying!=null){if(payPage.canGoBack())payPage.goBack();else endPayment("closed");return;}
  WebView view=remote;
  if(view==null){setup.evaluateJavascript("window.eServerSetup.view('servers')",null);return;}
  String url=view.getUrl();
  if(url!=null&&sameOrigin(url,origin)&&"/desktop/chrome/".equals(Uri.parse(url).getPath())){
   view.evaluateJavascript("document.querySelector('#server-pin-lock[open]')?'handled':window.eServerMobileBack?window.eServerMobileBack():null",result->{
    if(remote!=view||"\"handled\"".equals(result))return;
    if("\"chooser\"".equals(result))home();
    else backInView(view);
   });
  }else backInView(view);
 }
 private void backInView(WebView view){if(view.canGoBack())view.goBack();else home();}
 // UPDATES (Updater.java): look whenever e-app comes to the front and every five minutes while it is
 // there; install once it is left. A confirmation Android asked for while e-app was away is shown now.
 final Runnable updatePoll=new Runnable(){public void run(){lookForUpdate(0);clock.postDelayed(this,5*60*1000);}};
 boolean installPermissionAsked=false;
 void lookForUpdate(long gap){
  final Context app=getApplicationContext();
  network.execute(()->{
   Updater.check(app,gap,true);
   tellSetup();
   showUpdate();
  });
 }
 // A READY UPDATE IS A WINDOW THAT CANNOT BE CLOSED (Owen, 2026-12-22), over every screen.
 UpdateModal updateModal;
 static volatile MainActivity shown;
 void showUpdate(){runOnUiThread(()->{
  if(!Updater.ready||isFinishing()||isDestroyed())return;
  if(updateModal==null){String installed;try{installed=Updater.installedName(this);}catch(Exception e){installed="";}
   updateModal=new UpdateModal(this,installed,()->network.execute(()->{
    try{
     if(!getPackageManager().canRequestPackageInstalls()){
      runOnUiThread(()->{updateModal.ready(null);try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}});
      return;
     }
     Updater.installNow(getApplicationContext());
     if(!Updater.ready)runOnUiThread(()->updateModal.ready("gone"));
    }catch(Exception error){runOnUiThread(()->updateModal.ready("failed"));}
   }));}
  updateModal.show();
 });}
 /** Android did not install it: the button comes back. */
 static void updateFailed(){MainActivity activity=shown;if(activity!=null)activity.runOnUiThread(()->{if(activity.updateModal!=null)activity.updateModal.ready("failed");});}
 JSONObject appState()throws Exception{return new JSONObject().put("version",Updater.installedName(this)).put("update",Updater.ready);}
 /** The setup page shows a waiting update; it is told after every look. */
 void tellSetup(){try{String js="window.__appState&&window.__appState("+appState()+")";runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())setup.evaluateJavascript(js,null);});}catch(Exception ignored){}}
 /** The person pressed the button: install now, or ask for what Android still needs first. */
 void applyUpdate()throws Exception{
  if(!getPackageManager().canRequestPackageInstalls()){runOnUiThread(()->{installPermissionAsked=false;askInstallPermission();});return;}
  Updater.installNow(getApplicationContext());
 }
 void askInstallPermission(){
  if(installPermissionAsked||isFinishing()||!Updater.foreground)return;
  installPermissionAsked=true;
  new AlertDialog.Builder(this).setTitle("Keep e-app up to date").setMessage("A new version of e-app is ready. Allow e-app to install its own updates, so it can keep itself current.")
   .setPositiveButton("Allow",(d,n)->{try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}})
   .setNegativeButton("Not now",null).show();
 }
 @Override protected void onStart(){
  super.onStart();Updater.foreground=true;shown=this;showUpdate();
  clock.removeCallbacks(updatePoll);
  lookForUpdate(Updater.wantsConfirmation(this)?0:15*1000);
  clock.postDelayed(updatePoll,5*60*1000);
 }
 @Override protected void onStop(){
  super.onStop();Updater.foreground=false;clock.removeCallbacks(updatePoll);
  // Left, not closed: this is when an update installs (UpdateJob), unless live work is under way.
  Updater.soon(getApplicationContext());
 }
 /** On screen, and the server its page last loaded: that page rings for itself (Calls.incoming). */
 static volatile boolean resumed=false;
 static volatile String loaded="";
 static volatile boolean listening=false;
 @Override protected void onPause(){super.onPause();resumed=false;if(remote!=null)remote.onPause();}
 @Override protected void onResume(){super.onResume();resumed=true;if(remote!=null){remote.onResume();remote.evaluateJavascript("window.dispatchEvent(new Event('easter:session-check'))",null);}}
 @Override protected void onDestroy(){endPayment("closed");clock.removeCallbacks(retryError);try{getSystemService(ConnectivityManager.class).unregisterNetworkCallback(retryOnNetwork);}catch(Exception ignored){}clock.removeCallbacks(updatePoll);microsoft.cancel();network.shutdownNow();for(WebSocketClient socket:sockets.values())socket.close();sockets.clear();if(remote!=null)remote.destroy();setup.destroy();super.onDestroy();}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handle(i);}
 // A woken call (Push): open the server it rings on, but only one this phone has opened before.
 void answer(Intent i){
  String call=i.getStringExtra(Push.EXTRA_ORIGIN);if(call==null)return;i.removeExtra(Push.EXTRA_ORIGIN);
  // ANSWERED on the phone's own call screen or notification (Calls): stop ringing, hold it as a
  // phone call, and have the page pick that one call up as soon as it rings there.
  String callId=i.getStringExtra(Calls.EXTRA_CALL);
  if(i.getBooleanExtra(Calls.EXTRA_ANSWER,false)&&callId!=null){i.removeExtra(Calls.EXTRA_ANSWER);Calls.answer(this,callId,false);pickUp(callId,0);}
  else Push.silence(this);
  try{String checked=server(call);
   if(!getSharedPreferences("push",0).getBoolean("seen:"+checked,false)){Toast.makeText(this,"A call came from a server this phone has not opened.",Toast.LENGTH_LONG).show();return;}
   if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
   if(checked.equals(origin)&&remote!=null)return;
   connect(checked);
  }catch(Exception e){Toast.makeText(this,e.getMessage()==null?"The call could not be opened.":e.getMessage(),Toast.LENGTH_LONG).show();}
 }
 /** Ask the call page to answer `id`, until it says it will (the page and its call script load first). */
 void pickUp(String id,int attempt){
  if(attempt>40)return;
  new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{
   if(remote==null){pickUp(id,attempt+1);return;}
   remote.evaluateJavascript("(function(){return !!(window.easterAnswerCall&&window.easterAnswerCall("+org.json.JSONObject.quote(id)+"));})()",
    value->{if(!"true".equals(value))pickUp(id,attempt+1);});
  },attempt==0?300:500);
 }
 void keepPush(){
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED&&!getSharedPreferences("push",0).getBoolean("asked",false)){
   getSharedPreferences("push",0).edit().putBoolean("asked",true).apply();requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},47);}
  if(!token.isEmpty())Push.keep(this,API,token);
  // Android 14 asks the person before an app that is not the phone app may take over a locked
  // screen for a call. Ask once, signed in, with the reason; without it a call still rings as a
  // heads-up notification.
  if(Build.VERSION.SDK_INT>=34&&!token.isEmpty()&&!getSystemService(NotificationManager.class).canUseFullScreenIntent()&&!getSharedPreferences("push",0).getBoolean("asked-full",false)){
   getSharedPreferences("push",0).edit().putBoolean("asked-full",true).apply();
   new AlertDialog.Builder(this).setTitle("Show calls on the lock screen?")
    .setMessage("Allow e-app to show incoming calls full screen, so a call can wake your phone even when e-app is closed.")
    .setPositiveButton("Open settings",(d,n)->{try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}})
    .setNegativeButton("Not now",null).show();
  }
 }
 String BuildConfigVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "0";}}
 void handle(Intent i){answer(i);if(i.getData()!=null&&"e-server".equals(i.getData().getScheme())){String address=i.getData().getQueryParameter("server");new AlertDialog.Builder(this).setTitle("Connect to e-server?").setMessage(address).setPositiveButton("Connect",(d,n)->{try{connect(address);}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).setNegativeButton("Cancel",null).show();}}
 javax.crypto.SecretKey key()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias("company-session")){KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder("company-session",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());g.generateKey();}return (javax.crypto.SecretKey)ks.getKey("company-session",null);}
 synchronized void persist()throws Exception{if(saved==null){getSharedPreferences("vault",0).edit().clear().apply();return;}Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());getSharedPreferences("vault",0).edit().putString("iv",Base64.encodeToString(c.getIV(),2)).putString("data",Base64.encodeToString(c.doFinal(saved.toString().getBytes("UTF-8")),2)).apply();}
 void restore(){try{android.content.SharedPreferences p=getSharedPreferences("vault",0);String data=p.getString("data","");if(data.isEmpty())return;Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),2)));saved=new JSONObject(new String(c.doFinal(Base64.decode(data,2)),"UTF-8"));token=saved.getJSONObject("session").getString("token");}catch(Exception e){saved=null;token="";}}
 void revoke(String previous){if(previous.isEmpty())return;network.execute(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(API+"/v2/accounts/logout").openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setRequestMethod("POST");c.setRequestProperty("Authorization","Bearer "+previous);try{c.getResponseCode();}finally{c.disconnect();}}catch(Exception ignored){android.util.Log.w("EasterAndroid","Company session revocation could not be confirmed.");}});}
 JSONObject sanitized(JSONObject value)throws Exception{JSONObject copy=new JSONObject(value.toString());if(copy.optJSONObject("session")!=null)copy.getJSONObject("session").put("token","android-session");return copy;}
 JSONObject request(String url,String method,String body,boolean handoff)throws Exception{
  return requestAt(url,method,body,handoff,authGeneration);
 }
 JSONObject requestAt(String url,String method,String body,boolean handoff,int generation)throws Exception{
  if(!url.startsWith(API+"/v2/accounts/")&&!handoff)throw new Exception("This account operation is unavailable.");
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(29000);c.setRequestMethod(method);c.setRequestProperty("Accept","application/json");if(!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
  if(handoff){c.setRequestProperty("Origin",origin);c.setRequestProperty("X-Easter-Desktop","e-server/1");c.setRequestProperty("X-Easter-Desktop-Request","1");String cookies=CookieManager.getInstance().getCookie(origin);if(cookies!=null)c.setRequestProperty("Cookie",cookies);}
  if(!body.isEmpty()){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream o=c.getOutputStream()){o.write(body.getBytes("UTF-8"));}}
  try{int status=c.getResponseCode();InputStream stream=status>=400?c.getErrorStream():c.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream();if(stream!=null)try(InputStream in=stream){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>2097152)throw new IOException();bytes.write(b,0,n);}}
   String raw=bytes.toString("UTF-8");if(handoff){for(Map.Entry<String,List<String>> h:c.getHeaderFields().entrySet())if("Set-Cookie".equalsIgnoreCase(h.getKey()))for(String cookie:h.getValue())CookieManager.getInstance().setCookie(origin,cookie);CookieManager.getInstance().flush();}
   if(status>=200&&status<300&&!raw.isEmpty()){try{JSONObject doc=new JSONObject(raw);if(doc.optJSONObject("session")!=null&&doc.getJSONObject("session").has("token")){synchronized(MainActivity.this){if(generation!=authGeneration)throw new IOException("Sign-in cancelled.");Updater.signingInUntil=0;saved=doc;token=doc.getJSONObject("session").getString("token");persist();Push.keep(MainActivity.this,API,token);raw=sanitized(doc).toString();}}}catch(JSONException ignored){}}
   return new JSONObject().put("status",status).put("body",raw);
  }finally{c.disconnect();}
 }
 final class Bridge {
  @JavascriptInterface public void call(String id,String operation,String payload){final int generation=authGeneration;network.execute(()->{Object value=null;String error=null;try{JSONObject p=new JSONObject(payload);switch(operation){
   case "fetch":value=requestAt(p.getString("url"),p.optString("method","GET"),p.optString("body",""),false,generation);break;
   case "restore":value=saved==null?JSONObject.NULL:sanitized(saved);break;
   case "freshLaunch":value=freshLaunch&&origin.isEmpty();freshLaunch=false;break;
   case "app":value=appState();break;
   case "applyUpdate":showUpdate();value=true;break;
   case "takeCrash":value=takeCrash();break;
   case "picture":{String png=ProfilePicture.load(p.getString("url"));value=png==null?JSONObject.NULL:png;break;}
   case "publicAccount":publicAccount=p.optJSONObject("account");value=true;break;
   case "microsoft":Updater.signingInUntil=System.currentTimeMillis()+600000;try{value=microsoft.signIn(MainActivity.this,generation);}finally{Updater.signingInUntil=0;}break;
   case "cancelMicrosoft":microsoft.cancel();value=true;break;
   case "clear":synchronized(MainActivity.this){String previous=token;authGeneration++;token="";saved=null;persist();Push.forget(MainActivity.this,API,previous);revoke(previous);}runOnUiThread(()->{home();CookieManager.getInstance().removeAllCookies(null);CookieManager.getInstance().flush();});value=true;break;
   case "cancelAccount":Updater.signingInUntil=0;synchronized(MainActivity.this){authGeneration++;}microsoft.cancel();value=true;break;
   case "probe":{String address=server(p.getString("origin"));HttpURLConnection c=(HttpURLConnection)new URL(address+"/healthz").openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setRequestProperty("X-Easter-Desktop","e-server/1");try{boolean ok=false;if(c.getResponseCode()==200)try(InputStream in=c.getInputStream()){byte[] b=new byte[64];int length=in.read(b);ok=length>0&&new String(b,0,length,"UTF-8").trim().toLowerCase(Locale.ROOT).startsWith("ok");}value=new JSONObject().put("ok",ok);}finally{c.disconnect();}break;}
   case "awake":awake(server(p.getString("origin")),p.optBoolean("ready"));value=true;break;
   case "connect":connect(p.getString("origin"));value=true;break;
   case "external":String url=p.getString("url");Updater.signingInUntil=System.currentTimeMillis()+600000;runOnUiThread(()->external(url));value=true;break;
   case "payment":{String page=p.getString("url");CompletableFuture<String> answer=new CompletableFuture<>();Updater.signingInUntil=System.currentTimeMillis()+1800000;
    try{runOnUiThread(()->showPayment(page,answer));value=answer.get(30,TimeUnit.MINUTES);if("failed".equals(value))throw new IOException();}
    catch(TimeoutException e){runOnUiThread(()->endPayment("closed"));value="closed";}finally{Updater.signingInUntil=0;}break;}
   default:throw new Exception("This operation is unavailable.");
  }}catch(Exception e){error="The request could not be completed. Check your connection and try again.";android.util.Log.w("EasterAndroid","Native operation failed: "+operation+" ("+e.getClass().getSimpleName()+")");}
   try{JSONObject result=new JSONObject().put("value",value==null?JSONObject.NULL:value).put("error",error==null?JSONObject.NULL:error);String js="window.__nativeReply("+JSONObject.quote(id)+","+result+")";runOnUiThread(()->setup.evaluateJavascript(js,null));}catch(Exception ignored){}
  });}
 }
}
