package company.easter.android;

import static org.junit.Assert.*;
import org.junit.Test;

public class AccountDoorTest {
 static final String API="https://api.example";
 static boolean open(String path,String method){return AccountDoor.open(API,API+path,method);}

 @Test public void aSleepingServerCanBeWoken(){assertTrue(open("/v2/instances/cloud-staging-server/wake","POST"));}
 @Test public void accountOperationsAreSent(){assertTrue(open("/v2/accounts/instances","GET"));}
 @Test public void nothingElseGetsTheSignIn(){
  assertFalse(open("/v2/instances/a/wake","GET"));
  assertFalse(open("/v2/instances/a/ring","POST"));
  assertFalse(open("/v2/instances/a/../b/wake","POST"));
  assertFalse(open("/v2/instances/a/wake?x=1","POST"));
  assertFalse(AccountDoor.open(API,"https://api.example.evil/v2/accounts/","POST"));
 }
}
