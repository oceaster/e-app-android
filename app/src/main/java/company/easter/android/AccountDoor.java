package company.easter.android;

/**
 * Where this account's sign-in may be sent: /v2/accounts/, and waking a server, which is the one
 * operation outside it. Without that one every wake was refused here before it was sent, and no
 * Android app could wake a server (found 2026-12-30).
 */
final class AccountDoor {
 static boolean open(String api,String url,String method){
  if(url.startsWith(api+"/v2/accounts/"))return true;
  return "POST".equals(method)&&url.startsWith(api+"/v2/instances/")
   &&url.substring(api.length()).matches("/v2/instances/[A-Za-z0-9_-]+/wake");
 }
}
