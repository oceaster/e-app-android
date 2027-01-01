package company.easter.android;

import static org.junit.Assert.*;
import org.junit.Test;

public class RoadTest {
 @Test public void onlyATailnetAddressIsTaken() {
  assertTrue(Road.tailnet("https://cy.tail1.ts.net"));
  for (String bad : new String[] {"", "http://cy.tail1.ts.net", "https://ts.net", "https://evil.example", "https://cy.tail1.ts.net.evil.example",
    "https://a@cy.tail1.ts.net", "https://cy.tail1.ts.net/x", "https://cy.tail1.ts.net:8443"}) assertFalse(bad, Road.tailnet(bad));
 }
}
