package company.easter.android;

import android.content.*;
import android.net.*;
import android.text.TextUtils;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.SSLException;

/**
 * THE PAGE SHOWN WHEN AN e-server CANNOT BE REACHED, in place of a line of grey text. Owen,
 * 2026-12-11: with Tailscale off on his phone, the server "just says on plain grey background,
 * white text some generic cannot connect error line". So it says what went wrong in words, and when
 * the server lives on a tailnet (a *.ts.net name or a 100.64.0.0/10 address) it says why that
 * matters. Its links are handled by the app, never given to the page (MainActivity).
 */
final class ConnectionError {
 static final String RETRY_PATH="/__eapp_android_retry",SERVERS_PATH="/__eapp_android_servers",TAILSCALE_PATH="/__eapp_android_tailscale";
 static final String TAILSCALE_PACKAGE="com.tailscale.ipn";

 static WebResourceResponse page(Context context,Exception failure,String address){
  String host=Uri.parse(address).getHost();if(host==null)host=address;
  boolean online=online(context),tailnet=onTailnet(host),vpn=vpnActive(context);
  String title,detail;
  if(!online){title="You're offline";detail="This device isn't connected to the internet, so it can't reach your e-server.";}
  else if(failure instanceof UnknownHostException){title="e-server not found";detail="The e-server's address could not be found.";}
  else if(failure instanceof SocketTimeoutException){title="e-server isn't answering";detail="Your e-server didn't answer in time. It may be offline or busy.";}
  else if(failure instanceof SSLException){title="Secure connection failed";detail="Your e-server's secure connection could not be verified.";}
  else{title="Can't reach your e-server";detail="Your e-server could not be reached. It may be offline, or this device can't see it right now.";}
  String hint="";
  if(online&&tailnet)hint=vpn
   ?"This e-server is on a Tailscale network (tailnet). Make sure Tailscale on this device is signed in to the same tailnet as the e-server."
   :"This e-server is on a Tailscale network (tailnet). This device can only reach it while Tailscale is on and connected to the same tailnet. Turn on Tailscale, then try again.";
  boolean tailscale=tailnet&&online&&installed(context,TAILSCALE_PACKAGE);
  String html;
  try(InputStream in=context.getAssets().open("connection-error.html")){
   ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
   html=out.toString("UTF-8");
  }catch(IOException e){html="<!DOCTYPE html><title>{{title}}</title><h1>{{title}}</h1><p>{{detail}}</p>";}
  html=html.replace("{{title}}",TextUtils.htmlEncode(title)).replace("{{detail}}",TextUtils.htmlEncode(detail))
   .replace("{{address}}",TextUtils.htmlEncode(host)).replace("{{hint}}",TextUtils.htmlEncode(hint))
   .replace("{{hint-hidden}}",hint.isEmpty()?"hidden":"").replace("{{tailscale-hidden}}",tailscale?"":"hidden")
   .replace("{{retry}}",RETRY_PATH);
  Map<String,String> headers=new HashMap<>();
  headers.put("Cache-Control","no-store");
  headers.put("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; img-src data:");
  try{return new WebResourceResponse("text/html","UTF-8",502,"Unavailable",headers,new ByteArrayInputStream(html.getBytes("UTF-8")));}
  catch(UnsupportedEncodingException e){return null;}
 }

 static boolean onTailnet(String host){
  String name=host.toLowerCase(Locale.ROOT);
  if(name.endsWith(".ts.net"))return true;
  String[] part=name.split("\\.");
  if(part.length!=4)return false;
  try{int a=Integer.parseInt(part[0]),b=Integer.parseInt(part[1]);return a==100&&b>=64&&b<=127;}catch(NumberFormatException e){return false;}
 }
 static boolean online(Context context){
  try{ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);NetworkCapabilities caps=cm.getNetworkCapabilities(cm.getActiveNetwork());
   return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);}catch(Exception e){return true;}
 }
 static boolean vpnActive(Context context){
  try{ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
   for(Network network:cm.getAllNetworks()){NetworkCapabilities caps=cm.getNetworkCapabilities(network);if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return true;}
  }catch(Exception ignored){}
  return false;
 }
 static boolean installed(Context context,String pkg){return context.getPackageManager().getLaunchIntentForPackage(pkg)!=null;}
}
