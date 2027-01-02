package company.easter.android;

import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Links this phone downloads by itself (Owen, 2027-01-02): one file each, kept in the library's folder until the
 *  setup page (android-downloads.mjs) has sent it to an e-server or put it among the phone's own downloads.
 *  Nobody's cookies go along, and only https is asked. */
final class Fetches {
 static final long LIMIT=100L*1024*1024*1024;
 static final class Fetch{volatile long bytes,total;volatile String name="",type="",state="running",error="";volatile boolean again,stop;volatile HttpURLConnection line;}
 final Library library;final MainActivity app;
 final ExecutorService work=Executors.newFixedThreadPool(3);
 static final Map<String,Fetch> running=new ConcurrentHashMap<>();
 Fetches(Library library){this.library=library;app=library.app;}
 /** The app is not replaced by an update in the middle of one. */
 static boolean busy(){for(Fetch one:running.values())if(one.state.equals("running"))return true;return false;}
 File file(String id)throws Exception{if(!id.matches("[a-f0-9-]{36}"))throw new Exception();return new File(library.folder("downloads"),id);}
 File tag(String id)throws Exception{return new File(file(id).getPath()+".tag");}

 Object call(String operation,JSONObject p)throws Exception{
  if(operation.equals("libraryFetchJobs")){
   File list=new File(library.folder("downloads"),"jobs");
   if(p.has("text")){library.keep(list,library.sealed(p.getString("text").getBytes("UTF-8")),library.turn);return true;}
   if(!list.exists())return JSONObject.NULL;
   try{return new String(library.opened(Library.bytes(list)),"UTF-8");}catch(Exception e){return JSONObject.NULL;}
  }
  String id=p.getString("id");File file=file(id);Fetch one=running.get(id);
  switch(operation){
   case "libraryFetchStart":{
    if(one!=null&&one.state.equals("running"))return true;
    Fetch next=new Fetch();String url=p.getString("url");int mine=library.turn;running.put(id,next);
    work.execute(()->{try{fetch(next,url,file,tag(id),mine);next.state="done";}catch(Refused e){next.error=e.getMessage();next.state="failed";}
     catch(Exception e){boolean full=file.getParentFile().getUsableSpace()<8*1024*1024;next.error=full?"This phone has no room left for it.":"";next.again=!full;next.state="failed";}});
    return true;}
   case "libraryFetchState":{
    JSONObject o=new JSONObject();if(one==null)return o.put("state",file.exists()?"stopped":"none").put("size",file.length());
    return o.put("state",one.state).put("bytes",one.bytes).put("total",one.total).put("name",one.name).put("type",one.type).put("error",one.error).put("again",one.again).put("size",file.length());}
   case "libraryFetchStop":stop(one);return true;
   case "libraryFetchDrop":stop(one);running.remove(id);file.delete();tag(id).delete();return true;
   case "libraryFetchKeep":return keep(file,p.getString("name"),p.optString("type"));
   case "libraryFetchSend":return send(file,p);
  }
  throw new Exception("This operation is unavailable.");
 }
 static void stop(Fetch one){if(one==null)return;one.stop=true;HttpURLConnection line=one.line;if(line!=null)new Thread(line::disconnect).start();}
 void end(){for(Fetch one:running.values())stop(one);running.clear();}

 static final class Refused extends Exception{Refused(String words){super(words);}}
 void fetch(Fetch one,String link,File file,File tag,int mine)throws Exception{
  URL url=new URL(link);HttpURLConnection c=null;
  long had=file.exists()&&tag.exists()?file.length():0;String held=had>0?new String(Library.bytes(tag),"UTF-8"):"";
  try{
   int status;
   for(int hop=0;;hop++){
    if(!url.getProtocol().equals("https"))throw new Refused("Only secure links, which begin with https, can be downloaded on this phone.");
    if(url.getUserInfo()!=null||hop>8)throw new Refused("The source could not give that file.");
    c=(HttpURLConnection)url.openConnection();one.line=c;if(one.stop)throw new IOException();
    c.setInstanceFollowRedirects(false);c.setConnectTimeout(20000);c.setReadTimeout(60000);c.setRequestProperty("Accept-Encoding","identity");
    if(had>0){c.setRequestProperty("Range","bytes="+had+"-");c.setRequestProperty("If-Range",held);}
    status=c.getResponseCode();
    if(status<300||status>=400||c.getHeaderField("Location")==null)break;
    url=new URL(url,c.getHeaderField("Location"));c.disconnect();
   }
   if(status>=500||status==429||status==408)throw new IOException();
   if(status==416&&had>0){file.delete();throw new IOException();}
   if(status!=200&&status!=206)throw new Refused(status==404||status==410?"There is nothing at that link.":status==401||status==403?"The source refused this phone.":"The source could not give that file.");
   one.type=String.valueOf(c.getContentType()).split(";")[0].trim().toLowerCase(Locale.ROOT);
   if(one.type.equals("text/html")||one.type.equals("application/xhtml+xml"))throw new Refused("That link opens a page, not a file.");
   one.name=name(c.getHeaderField("Content-Disposition"),url.getPath());
   boolean more=status==206;long length=c.getContentLengthLong();one.bytes=more?had:0;one.total=length>0?one.bytes+length:0;
   if(one.total>LIMIT)throw new Refused("That file is too large.");
   String fresh=c.getHeaderField("ETag");if(fresh==null||fresh.startsWith("W/"))fresh=c.getHeaderField("Last-Modified");
   if(fresh==null)tag.delete();else try(FileOutputStream out=new FileOutputStream(tag)){out.write(fresh.getBytes("UTF-8"));}
   try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(file,more)){
    byte[] b=new byte[65536];int n;
    while((n=in.read(b))!=-1){if(one.stop||mine!=library.turn)throw new IOException("stopped");out.write(b,0,n);one.bytes+=n;if(one.bytes>LIMIT)throw new Refused("That file is too large.");}
   }
   if(one.total>0&&one.bytes<one.total)throw new IOException("cut off");
   tag.delete();
  }finally{if(c!=null)c.disconnect();if(mine!=library.turn){file.delete();tag.delete();}}
 }
 /** What the source calls it; android-downloads.mjs makes it safe and checks its kind. */
 static String name(String said,String path)throws Exception{
  if(said!=null)for(String part:said.split(";")){
   String one=part.trim(),low=one.toLowerCase(Locale.ROOT);
   if(low.startsWith("filename*=utf-8''"))return decoded(one.substring(17));
   if(low.startsWith("filename="))return latin(one.substring(9).trim().replaceAll("^\"|\"$",""));
  }
  return decoded(path.substring(path.lastIndexOf('/')+1));
 }
 static String decoded(String text){try{return URLDecoder.decode(text.replace("+","%2B"),"UTF-8");}catch(Exception e){return text;}}
 static String latin(String text){String wide=new String(text.getBytes(StandardCharsets.ISO_8859_1),StandardCharsets.UTF_8);return wide.indexOf('\uFFFD')<0&&text.chars().allMatch(c->c<256)?wide:text;}

 /** Into the phone's own Downloads, where the Files app shows it. Android gives it another name if there is one already. */
 Object keep(File file,String name,String type)throws Exception{
  if(Build.VERSION.SDK_INT<29)throw new Exception("This version of Android does not let the app keep files. Choose a server.");
  ContentValues about=new ContentValues();about.put(MediaStore.MediaColumns.DISPLAY_NAME,name);if(type.matches("(audio|video|image)/[\\w.+-]+"))about.put(MediaStore.MediaColumns.MIME_TYPE,type);
  about.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS);about.put(MediaStore.MediaColumns.IS_PENDING,1);
  Uri to=app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,about);if(to==null)throw new IOException();
  try(InputStream in=new FileInputStream(file);OutputStream out=app.getContentResolver().openOutputStream(to)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
  catch(Exception e){app.getContentResolver().delete(to,null,null);throw new Exception("This phone has no room left for it.");}
  about.clear();about.put(MediaStore.MediaColumns.IS_PENDING,0);app.getContentResolver().update(to,about,null,null);
  return true;
 }
 /** One part of it, straight from the file to the e-server. */
 Object send(File file,JSONObject p)throws Exception{
  String server=library.known(p.getString("server")),where=p.getString("path");long from=p.getLong("from");int size=p.getInt("size"),mine=library.turn;
  if(!where.matches("/api/media/uploads/[\\w-]+\\?partNumber=\\d+")||from<0||size<1||size>Library.FILE_LIMIT||from+size>file.length())throw new Exception("This part is not in the file.");
  HttpURLConnection c=library.open(server,where,120000);
  try{
   c.setRequestMethod("PUT");c.setDoOutput(true);c.setFixedLengthStreamingMode(size);c.setRequestProperty("Origin",server);c.setRequestProperty("Content-Type","application/octet-stream");
   try(RandomAccessFile in=new RandomAccessFile(file,"r");OutputStream out=c.getOutputStream()){
    in.seek(from);byte[] b=new byte[65536];int left=size,n;
    while(left>0&&(n=in.read(b,0,Math.min(b.length,left)))>0){if(mine!=library.turn)throw new IOException("signed out");out.write(b,0,n);left-=n;}
   }
   int status=c.getResponseCode();Library.cookies(server,c);InputStream in=status>=400?c.getErrorStream():c.getInputStream();
   return new JSONObject().put("status",status).put("body",in==null?"":new String(Library.all(in,65536),"UTF-8"));
  }finally{c.disconnect();}
 }
}
