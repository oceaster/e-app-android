package company.easter.android;

import android.net.Uri;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;

/** The desktop application's registered public client, PKCE and loopback callback. */
final class MicrosoftSignIn {
 static final String CLIENT="c3fc8a5e-4540-4691-aecc-14ebbb17b94e";
 static final String AUTH="https://login.microsoftonline.com/consumers/oauth2/v2.0";
 volatile ServerSocket callback;
 void cancel(){try{if(callback!=null)callback.close();}catch(Exception ignored){}}
 static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return Base64.encodeToString(b,11);}
 static String form(Map<String,String> values)throws Exception{StringJoiner join=new StringJoiner("&");for(Map.Entry<String,String> e:values.entrySet())join.add(URLEncoder.encode(e.getKey(),"UTF-8")+"="+URLEncoder.encode(e.getValue(),"UTF-8"));return join.toString();}
 static Map<String,String> fields(String... args){Map<String,String> m=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)m.put(args[i],args[i+1]);return m;}
 JSONObject send(String url,String body,boolean json)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(29000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type",json?"application/json":"application/x-www-form-urlencoded");
  try{try(OutputStream out=c.getOutputStream()){out.write(body.getBytes("UTF-8"));}if(c.getResponseCode()!=200)throw new IOException("Microsoft sign-in was refused.");ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>1048576)throw new IOException();bytes.write(b,0,n);}}return new JSONObject(bytes.toString("UTF-8"));}finally{c.disconnect();}
 }
 JSONObject signIn(MainActivity app,int generation)throws Exception{
  String verifier=random(),state=random();callback=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));callback.setSoTimeout(180000);
  String redirect="http://localhost:"+callback.getLocalPort()+"/callback";
  String challenge=Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII")),11);
  String authorize=AUTH+"/authorize?"+form(fields("client_id",CLIENT,"response_type","code","redirect_uri",redirect,"scope","XboxLive.signin offline_access","state",state,"code_challenge",challenge,"code_challenge_method","S256","prompt","select_account"));
  app.runOnUiThread(()->app.external(authorize));String code=null;long deadline=System.currentTimeMillis()+180000;
  try{for(int rejected=0;rejected<8&&System.currentTimeMillis()<deadline;rejected++){
   callback.setSoTimeout((int)Math.max(1,deadline-System.currentTimeMillis()));
   try(Socket socket=callback.accept()){socket.setSoTimeout(5000);BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),"US-ASCII"));String line=reader.readLine();if(line==null||line.length()>8192)continue;String[] parts=line.split(" ");if(parts.length<2)continue;Uri uri=Uri.parse("http://localhost"+parts[1]);boolean valid=parts[0].equals("GET")&&"/callback".equals(uri.getPath())&&MessageDigest.isEqual(state.getBytes("US-ASCII"),uri.getQueryParameter("state")==null?new byte[0]:uri.getQueryParameter("state").getBytes("US-ASCII"));
    String text=valid?"Sign-in received. Return to e-app.":"This callback was not accepted.";byte[] body=text.getBytes("UTF-8");OutputStream out=socket.getOutputStream();out.write(("HTTP/1.1 "+(valid?"200 OK":"400 Bad Request")+"\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));out.write(body);out.flush();if(valid){code=uri.getQueryParameter("code");break;}
   }
  }}finally{cancel();callback=null;}
  if(code==null||code.length()>8192)throw new IOException("Microsoft sign-in was cancelled.");
  JSONObject msa=send(AUTH+"/token",form(fields("grant_type","authorization_code","client_id",CLIENT,"code",code,"redirect_uri",redirect,"code_verifier",verifier,"scope","XboxLive.signin offline_access")),false);
  String refresh=msa.optString("refresh_token"),access=msa.getString("access_token");
  // Ask for the Xbox resource explicitly, as the desktop client does when a token cannot prove its audience.
  if(!refresh.isEmpty()){JSONObject scoped=send(AUTH+"/token",form(fields("grant_type","refresh_token","client_id",CLIENT,"refresh_token",refresh,"scope","XboxLive.signin offline_access")),false);access=scoped.getString("access_token");refresh=scoped.optString("refresh_token",refresh);}
  JSONObject xbox=send("https://user.auth.xboxlive.com/user/authenticate",new JSONObject().put("Properties",new JSONObject().put("AuthMethod","RPS").put("SiteName","user.auth.xboxlive.com").put("RpsTicket","d="+access)).put("RelyingParty","http://auth.xboxlive.com").put("TokenType","JWT").toString(),true);
  JSONObject body=new JSONObject().put("xboxUserToken",xbox.getString("Token")).put("client","e-app-android/0.1.0");
  if(!refresh.isEmpty())try{JSONObject graph=send(AUTH+"/token",form(fields("grant_type","refresh_token","client_id",CLIENT,"refresh_token",refresh,"scope","https://graph.microsoft.com/User.Read offline_access")),false);body.put("microsoftAccessToken",graph.getString("access_token"));}catch(Exception ignored){}
  if(generation!=app.authGeneration)throw new IOException("Sign-in cancelled.");
  JSONObject answer=app.requestAt(MainActivity.API+"/v2/accounts/microsoft","POST",body.toString(),false,generation);if(answer.getInt("status")!=200&&answer.getInt("status")!=201)throw new IOException("Company sign-in was refused.");return new JSONObject(answer.getString("body"));
 }
}
