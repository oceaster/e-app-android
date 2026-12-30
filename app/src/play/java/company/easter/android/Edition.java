package company.easter.android;

import android.net.Uri;

/**
 * THE GOOGLE PLAY EDITION SELLS NOTHING AND LEADS NOWHERE THAT DOES (Owen, 2026-12-29). Google Play's
 * payments policy forbids a button or link to any other way to pay. So nobody is shown billing, whoever
 * they are: `AGENT` is on every request, and both the setup page and the e-server hide it by that.
 */
final class Edition {
 static final String AGENT=" EasterStore/play";
 /** The last check, for a link on a page that does not know about this edition. */
 static boolean mayOpen(Uri address){
  String host=address.getHost()==null?"":address.getHost().toLowerCase(java.util.Locale.ROOT);
  if(host.equals("stripe.com")||host.endsWith(".stripe.com"))return false;
  if(host.equals("easter.company")||host.equals("www.easter.company"))return address.getPath()!=null&&address.getPath().startsWith("/legal/");
  return true;
 }
}
