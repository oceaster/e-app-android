package company.easter.android;

import android.graphics.*;
import android.util.Base64;
import java.io.*;
import java.net.*;

/** Fetches a sign-in provider's profile picture. The hosts are e-app desktop's own list (profile.cjs). */
final class ProfilePicture {
 static final int LIMIT=1024*1024, EDGE=256;
 private ProfilePicture(){}
 static boolean allowed(URL url){
  String host=url.getHost().toLowerCase(java.util.Locale.ROOT);
  return "https".equals(url.getProtocol())&&url.getUserInfo()==null&&url.getPort()==-1&&(
   host.equals("cdn.discordapp.com")&&url.getPath().matches("/avatars/[0-9]+/(a_)?[a-f0-9]{32}\\.png")
   ||host.equals("googleusercontent.com")||host.endsWith(".googleusercontent.com")
   ||host.equals("images-eds-ssl.xboxlive.com")||host.equals("images-eds.xboxlive.com")
   ||host.equals("avatars.steamstatic.com")||host.equals("avatars.akamai.steamstatic.com"));
 }
 /** A PNG data address at most 256 pixels on a side, or null. Sends no account credential. */
 static String load(String address)throws IOException{
  URL url=new URL(address);
  if(!allowed(url))return null;
  HttpURLConnection c=(HttpURLConnection)url.openConnection();
  c.setInstanceFollowRedirects(false);c.setConnectTimeout(4000);c.setReadTimeout(4000);c.setRequestProperty("Accept","image/*");
  try{
   if(c.getResponseCode()!=200)return null;
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>LIMIT)return null;bytes.write(b,0,n);}}
   byte[] data=bytes.toByteArray();
   BitmapFactory.Options size=new BitmapFactory.Options();size.inJustDecodeBounds=true;
   BitmapFactory.decodeByteArray(data,0,data.length,size);
   if(size.outWidth<1||size.outHeight<1||size.outWidth>4096||size.outHeight>4096)return null;
   Bitmap image=BitmapFactory.decodeByteArray(data,0,data.length);
   if(image==null)return null;
   float scale=Math.min(1f,(float)EDGE/Math.max(image.getWidth(),image.getHeight()));
   Bitmap small=Bitmap.createScaledBitmap(image,Math.max(1,Math.round(image.getWidth()*scale)),Math.max(1,Math.round(image.getHeight()*scale)),true);
   ByteArrayOutputStream png=new ByteArrayOutputStream();
   small.compress(Bitmap.CompressFormat.PNG,100,png);
   return "data:image/png;base64,"+Base64.encodeToString(png.toByteArray(),Base64.NO_WRAP);
  }finally{c.disconnect();}
 }
}
