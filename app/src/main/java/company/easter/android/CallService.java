package company.easter.android;

import android.telecom.*;

/**
 * e-app's place in Android's calling system: a self-managed ConnectionService (Calls). Android
 * creates one {@link Call} per ringing e-app call and asks it to show its ringing UI; a headset,
 * car or watch answering or declining arrives here exactly like the on-screen buttons.
 */
public final class CallService extends ConnectionService {
 @Override public Connection onCreateIncomingConnection(PhoneAccountHandle account, ConnectionRequest request) {
  String id = request.getExtras() == null ? null : request.getExtras().getString(Calls.EXTRA_CALL);
  Calls.Ringing ringing = Calls.current;
  if (ringing == null || id == null || !id.equals(ringing.id)) {
   return Connection.createFailedConnection(new DisconnectCause(DisconnectCause.CANCELED));
  }
  Call call = new Call(this, ringing);
  ringing.connection = call;
  return call;
 }

 @Override public void onCreateIncomingConnectionFailed(PhoneAccountHandle account, ConnectionRequest request) {
  // Android would not take it (for example, a regular call is on and cannot be held): ring anyway.
  Calls.Ringing ringing = Calls.current;
  if (ringing != null) Calls.showRinging(this, ringing);
 }

 static final class Call extends Connection {
  final CallService service; final Calls.Ringing ringing;

  Call(CallService service, Calls.Ringing ringing) {
   this.service = service; this.ringing = ringing;
   setConnectionProperties(PROPERTY_SELF_MANAGED);
   setAudioModeIsVoip(true);
   setAddress(android.net.Uri.fromParts("easter", ringing.id, null), android.telecom.TelecomManager.PRESENTATION_ALLOWED);
   setCallerDisplayName(ringing.name.isEmpty() ? "e-app call" : ringing.name, android.telecom.TelecomManager.PRESENTATION_ALLOWED);
   if ("video".equals(ringing.kind)) setVideoState(VideoProfile.STATE_BIDIRECTIONAL);
   setRinging();
  }

  @Override public void onShowIncomingCallUi() { Calls.showRinging(service, ringing); }
  @Override public void onAnswer() { Calls.answer(service, ringing.id); }
  @Override public void onAnswer(int videoState) { Calls.answer(service, ringing.id); }
  @Override public void onReject() { Calls.decline(service, ringing.id); }
  @Override public void onDisconnect() {
   // Hanging up from a headset or the system: the call page ends it on the server.
   if (Calls.current == ringing) Calls.decline(service, ringing.id); else finish(DisconnectCause.LOCAL);
  }
  @Override public void onAbort() { finish(DisconnectCause.CANCELED); }

  void finish(int cause) {
   if (getState() == STATE_DISCONNECTED) return;
   setDisconnected(new DisconnectCause(cause));
   destroy();
  }
 }
}
