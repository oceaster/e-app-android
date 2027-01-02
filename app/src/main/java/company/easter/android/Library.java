package company.easter.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Base64;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** The phone's half of the app's own Media and Messages: every e-server's, in one place (Owen, 2026-12-31).
 *  The desktop's is desktop/library.cjs. Its pages are this app's files at an address of their own; they
 *  have no native interface. The setup page (android-library.mjs) asks for them, and only of the servers
 *  on this account. What is kept is encrypted, and goes with the sign-out. */
final class Library {
 static final String ORIGIN="https://library.easter.local/";
 static final Pattern PLAYED=Pattern.compile("/api/media/(download-stream|subtitles/\\d+)|/v1/browser/messages/(file|voice)/\\d+");
 static final Pattern PICTURE=Pattern.compile("/api/media/(art|covers)/[A-Za-z0-9]+/[A-Za-z0-9._-]+|/profiles/avatar/[\\w-]+");
 static final Pattern SHOWN=Pattern.compile("(image|audio|video)/[\\w.+-]+|text/(vtt|plain)|application/(pdf|ogg)");
 /** TV & Movies and Music. Images & Videos are never among them. */
 static final Pattern KEPT=Pattern.compile("instances/[^/]+/media/(movies|music)/.+");
 static final Pattern ASKED=Pattern.compile("/api/media(/[\\w/-]*)?|/v1/browser/messages/(threads|thread|read|send|react|delete|file|voice|save|expiry)|/auth(/session|/media)?|/desktop/auth/company");
 static final String POLICY="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' blob:; connect-src 'self' blob:; frame-src 'self'; form-action 'none'; base-uri 'none'";
 static final int ANSWER_LIMIT=24*1024*1024,FILE_LIMIT=33*1024*1024;
 final MainActivity app;
 final ExecutorService work=Executors.newFixedThreadPool(6),pictures=Executors.newFixedThreadPool(3);
 /** The servers of this account, by the number their files are played under. */
 volatile List<String> servers=Collections.emptyList();
 /** Counts sign-outs: work that began before one keeps nothing after it. */
 volatile int turn=0;
 final Fetches fetches;
 Library(MainActivity app){this.app=app;fetches=new Fetches(this);}

 Object call(String operation,JSONObject p)throws Exception{
  if(operation.startsWith("libraryFetch"))return fetches.call(operation,p);
  switch(operation){
   case "libraryServers":{
    List<String> next=new ArrayList<>(servers);JSONArray list=p.getJSONArray("servers");Set<String> now=new HashSet<>();
    for(int i=0;i<list.length();i++){String one=MainActivity.server(list.getString(i));now.add(one);if(!next.contains(one))next.add(one);}
    for(int i=0;i<next.size();i++)if(next.get(i)!=null&&!now.contains(next.get(i)))next.set(i,null);
    servers=next;
    // What was kept of a server this person has left goes with it.
    if(p.optBoolean("whole")){Set<String> names=new HashSet<>();for(String one:now)names.add(hash(one));File[] files=folder("servers").listFiles();if(files!=null)for(File file:files)if(!names.contains(file.getName().split("\\.")[0]))file.delete();}
    JSONObject slots=new JSONObject();for(int i=0;i<next.size();i++)if(next.get(i)!=null)slots.put(next.get(i),i);
    return slots;}
   case "libraryRead":{File file=new File(folder("servers"),hash(known(p.getString("server"))));if(!file.exists())return JSONObject.NULL;try{return new String(opened(bytes(file)),"UTF-8");}catch(Exception e){return JSONObject.NULL;}}
   case "libraryKeep":{int mine=turn;File file=new File(folder("servers"),hash(known(p.getString("server"))));byte[] sealed=sealed(p.getString("text").getBytes("UTF-8"));keep(file,sealed,mine);return true;}
   case "libraryPart":{File file=upload(p.getString("upload"));byte[] part=Base64.decode(p.getString("data"),Base64.NO_WRAP);if(file.length()+part.length>FILE_LIMIT)throw new IOException();try(FileOutputStream out=new FileOutputStream(file,true)){out.write(part);}return true;}
   case "librarySend":return send(p);
   case "libraryPictures":{String server=known(p.getString("server"));JSONArray list=p.getJSONArray("list");int mine=turn;
    for(int i=0;i<Math.min(list.length(),6000);i++){String where=list.getString(i);if(PICTURE.matcher(where).matches()&&!picture(where).exists())pictures.execute(()->{if(mine==turn&&!picture(where).exists())fetchPicture(server,where,mine);});}
    return true;}
   case "libraryPlaying":Updater.libraryPlaying=p.optBoolean("on");return true;
  }
  throw new Exception("This operation is unavailable.");
 }
 String known(String server)throws Exception{String one=MainActivity.server(server);if(!servers.contains(one))throw new Exception("This e-server is not on your account.");return one;}
 void end(){fetches.end();fetches.work.shutdownNow();work.shutdownNow();pictures.shutdownNow();}
 void wipe(){turn++;without.clear();fetches.end();servers=Collections.emptyList();Updater.libraryPlaying=false;remove(new File(app.getFilesDir(),"library"));File[] left=app.getCacheDir().listFiles();if(left!=null)for(File file:left)if(file.getName().startsWith("library-"))file.delete();app.getSharedPreferences("library",0).edit().clear().apply();}
 static void remove(File file){File[] inside=file.listFiles();if(inside!=null)for(File one:inside)remove(one);file.delete();}

 // ── what is kept, under a key that only this phone's keystore opens ──
 File folder(String name){File one=new File(new File(app.getFilesDir(),"library"),name);one.mkdirs();return one;}
 File picture(String where){return new File(folder("pictures"),hash(where));}
 File upload(String id)throws Exception{if(!id.matches("[a-z0-9-]{8,40}"))throw new Exception();return new File(app.getCacheDir(),"library-"+id);}
 static String hash(String value){
  try{StringBuilder text=new StringBuilder();byte[] sum=MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8"));for(int i=0;i<12;i++)text.append(String.format("%02x",sum[i]));return text.toString();}
  catch(Exception e){throw new IllegalStateException(e);}
 }
 static byte[] bytes(File file)throws IOException{try(InputStream in=new FileInputStream(file)){return all(in,ANSWER_LIMIT*2);}}
 static byte[] all(InputStream in,int limit)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("too large");out.write(b,0,n);}return out.toByteArray();}
 synchronized void keep(File file,byte[] data,int mine)throws IOException{
  if(mine!=turn)return;
  File next=new File(file.getPath()+"."+UUID.randomUUID());
  try(FileOutputStream out=new FileOutputStream(next)){out.write(data);}
  if(mine!=turn||!next.renameTo(file))next.delete();
 }
 /** The keystore is slow with megabytes, so it holds the key of a key. */
 synchronized SecretKeySpec dataKey()throws Exception{
  SharedPreferences held=app.getSharedPreferences("library",0);String data=held.getString("key","");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
  if(!data.isEmpty())try{c.init(Cipher.DECRYPT_MODE,app.key(),new GCMParameterSpec(128,Base64.decode(held.getString("iv",""),Base64.NO_WRAP)));return new SecretKeySpec(c.doFinal(Base64.decode(data,Base64.NO_WRAP)),"AES");}catch(java.security.GeneralSecurityException e){c=Cipher.getInstance("AES/GCM/NoPadding");}
  byte[] fresh=new byte[32];new SecureRandom().nextBytes(fresh);c.init(Cipher.ENCRYPT_MODE,app.key());
  held.edit().putString("key",Base64.encodeToString(c.doFinal(fresh),Base64.NO_WRAP)).putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).commit();
  return new SecretKeySpec(fresh,"AES");
 }
 byte[] sealed(byte[] text)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,dataKey());byte[] iv=c.getIV(),data=c.doFinal(text),out=new byte[12+data.length];System.arraycopy(iv,0,out,0,12);System.arraycopy(data,0,out,12,data.length);return out;}
 byte[] opened(byte[] data)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,dataKey(),new GCMParameterSpec(128,data,0,12));return c.doFinal(data,12,data.length-12);}

 // ── asking a server, with the cookies of its own window ──
 HttpURLConnection open(String server,String where,int wait)throws IOException{
  HttpURLConnection c=(HttpURLConnection)new URL(server+where).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(wait);
  c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("X-Easter-Desktop","e-server/1");c.setRequestProperty("X-Easter-Desktop-Request","1");
  String cookies=CookieManager.getInstance().getCookie(server);if(cookies!=null)c.setRequestProperty("Cookie",cookies);
  return c;
 }
 static void cookies(String server,HttpURLConnection c){for(Map.Entry<String,List<String>> h:c.getHeaderFields().entrySet())if("Set-Cookie".equalsIgnoreCase(h.getKey()))for(String cookie:h.getValue())CookieManager.getInstance().setCookie(server,cookie);}
 JSONObject send(JSONObject p)throws Exception{
  String server=known(p.getString("server")),where=p.getString("path"),method=p.optString("method","GET"),token=app.token;
  File upload=p.has("upload")?upload(p.getString("upload")):null;int mine=turn;
  try{
   for(int hop=0;;hop++){
    URI address=new URI(server+where);
    if(!MainActivity.sameOrigin(address.toString(),server)||!ASKED.matcher(address.getPath()).matches())throw new Exception("The library does not ask that.");
    HttpURLConnection c=open(server,where,upload==null?20000:120000);
    try{
     c.setRequestMethod(method);
     // The account's own session goes to these two doors alone.
     if(p.optBoolean("company")&&!token.isEmpty()&&(where.equals("/auth/media")||where.equals("/desktop/auth/company")))c.setRequestProperty("Authorization","Bearer "+token);
     if(!method.equals("GET"))c.setRequestProperty("Origin",server);
     if(!p.optString("type").isEmpty())c.setRequestProperty("Content-Type",p.getString("type"));
     if(upload!=null){c.setDoOutput(true);c.setFixedLengthStreamingMode(upload.length());try(InputStream in=new FileInputStream(upload);OutputStream out=c.getOutputStream()){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}}
     else if(p.has("body")){c.setDoOutput(true);try(OutputStream out=c.getOutputStream()){out.write(p.getString("body").getBytes("UTF-8"));}}
     else if(method.equals("POST")){c.setDoOutput(true);c.setFixedLengthStreamingMode(0);c.getOutputStream().close();}
     int status=c.getResponseCode();
     if(mine!=turn)throw new IOException("signed out");
     cookies(server,c);
     // A server without a PIN lets somebody in by sending them round once.
     if(status>=300&&status<400&&method.equals("GET")&&hop<4&&c.getHeaderField("Location")!=null){
      URI next=address.resolve(c.getHeaderField("Location"));
      if(MainActivity.sameOrigin(next.toString(),server)&&ASKED.matcher(next.getPath()).matches()){where=next.getRawPath()+(next.getRawQuery()==null?"":"?"+next.getRawQuery());continue;}
     }
     InputStream in=status>=400?c.getErrorStream():c.getInputStream();
     return new JSONObject().put("status",status).put("body",in==null?"":new String(all(in,ANSWER_LIMIT),"UTF-8"));
    }finally{c.disconnect();}
   }
  }finally{CookieManager.getInstance().flush();if(upload!=null)upload.delete();}
 }
 /** Until when a server is not asked for pictures again, or for one picture: it was away, or has none. A page shows dozens at
  *  once, and each waited for a server that does not answer. */
 final Map<String,Long> without=new ConcurrentHashMap<>();
 boolean askFor(String server,String where){
  long now=SystemClock.elapsedRealtime();Long all=without.get(server),one=without.get(server+where);
  return(all==null||now>all)&&(one==null||now>one);
 }
 /** Kept once for every server: posters, covers and faces. */
 boolean fetchPicture(String server,String where,int mine){
  try{
   HttpURLConnection c=open(server,where,20000);
   try{
    String type=String.valueOf(c.getContentType()).split(";")[0];
    if(c.getResponseCode()!=200||!type.startsWith("image/")){
     // Not found is about this picture; anything else (asleep, its PIN) about the server.
     int status=c.getResponseCode();boolean one=status==200||status==404;
     without.put(one?server+where:server,SystemClock.elapsedRealtime()+(one?600000:60000));return false;
    }
    byte[] data=all(c.getInputStream(),12*1024*1024),head=(type+"\n").getBytes("UTF-8"),out=new byte[head.length+data.length];
    System.arraycopy(head,0,out,0,head.length);System.arraycopy(data,0,out,head.length,data.length);
    keep(picture(where),out,mine);without.remove(server);return true;
   }finally{c.disconnect();}
  }catch(Exception e){without.put(server,SystemClock.elapsedRealtime()+60000);return false;}
 }

 // ── its pages, and what they play ──
 WebResourceResponse answer(WebResourceRequest request){
  try{
   if(!request.getMethod().equals("GET"))return app.empty();
   URI url=new URI(request.getUrl().toString());String where=url.getPath();
   if(where.startsWith("/at/")){int end=where.indexOf('/',4);return play(Integer.parseInt(where.substring(4,end)),where.substring(end),url.getRawQuery(),request);}
   if(PICTURE.matcher(where).matches()){
    File file=picture(where);
    for(String server:servers){if(file.exists())break;if(server!=null&&askFor(server,where)&&CookieManager.getInstance().getCookie(server)!=null)fetchPicture(server,where,turn);}
    if(!file.exists())return app.empty();
    byte[] data=bytes(file);int at=0;while(data[at]!=10)at++;
    Map<String,String> headers=new HashMap<>();headers.put("X-Content-Type-Options","nosniff");headers.put("Cache-Control","private, max-age=3600");
    return new WebResourceResponse(new String(data,0,at,"UTF-8"),null,200,"OK",headers,new ByteArrayInputStream(data,at+1,data.length-at-1));
   }
   if(where.contains("..")||where.contains("//"))return app.empty();
   String type=where.endsWith(".html")?"text/html":where.endsWith(".css")?"text/css":where.endsWith(".js")||where.endsWith(".mjs")?"text/javascript":where.endsWith(".svg")?"image/svg+xml":null;
   if(type==null)return app.empty();
   Map<String,String> headers=new HashMap<>();headers.put("Content-Security-Policy",POLICY);headers.put("X-Content-Type-Options","nosniff");headers.put("Cache-Control","no-cache");
   return new WebResourceResponse(type,"UTF-8",200,"OK",headers,app.getAssets().open(where.startsWith("/library/")?where.substring(1):"vendor/library"+where));
  }catch(Exception e){return app.empty();}
 }
 WebResourceResponse play(int slot,String where,String query,WebResourceRequest request)throws Exception{
  List<String> all=servers;String server=slot>=0&&slot<all.size()?all.get(slot):null;
  if(server==null||!PLAYED.matcher(where).matches())return app.empty();
  if(where.startsWith("/api/media/")){
   String key=null;boolean save=false;
   for(String pair:String.valueOf(query).split("&")){int at=pair.indexOf('=');String name=URLDecoder.decode(at<0?pair:pair.substring(0,at),"UTF-8");if(name.equals("key")){if(key!=null)return app.empty();key=URLDecoder.decode(pair.substring(at+1),"UTF-8");}save|=name.equals("save");}
   if(save||key==null||!KEPT.matcher(key).matches())return app.empty();
  }
  HttpURLConnection c=open(server,where+(query==null?"":"?"+query),29000);
  for(Map.Entry<String,String> h:request.getRequestHeaders().entrySet())if(h.getKey().equalsIgnoreCase("Range")||h.getKey().equalsIgnoreCase("If-Range"))c.setRequestProperty(h.getKey(),h.getValue());
  int status;try{status=c.getResponseCode();}catch(IOException e){c.disconnect();return failed(502);}
  // A WebView takes no answer in the three hundreds: a file is never somewhere else.
  if(status>=300&&status<400){c.disconnect();return failed(502);}
  String type=String.valueOf(c.getContentType()).split(";")[0].trim();
  Map<String,String> headers=new HashMap<>();headers.put("X-Content-Type-Options","nosniff");headers.put("Cache-Control","no-store");
  for(String name:new String[]{"Content-Range","Accept-Ranges","Content-Disposition"})if(c.getHeaderField(name)!=null)headers.put(name,c.getHeaderField(name));
  // Nothing a server sends may act as a page here.
  if(!type.equals("application/pdf"))headers.put("Content-Security-Policy","default-src 'none'; sandbox");
  InputStream in=status>=400?c.getErrorStream():c.getInputStream();if(in==null)in=new ByteArrayInputStream(new byte[0]);
  return new WebResourceResponse(SHOWN.matcher(type).matches()?type:"application/octet-stream",null,status,"Response",headers,MainActivity.part(in,c,status));
 }
 WebResourceResponse failed(int status){return new WebResourceResponse("text/plain","UTF-8",status,"Unavailable",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
}
