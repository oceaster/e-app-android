package company.easter.android;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * The full-screen incoming call (Calls). It wakes and shows over the lock screen; Answer opens the
 * app on the call, Decline turns it down. One face, one name, two big buttons, nothing else.
 */
public final class IncomingCall extends Activity {
 static final List<WeakReference<IncomingCall>> open = new ArrayList<>();

 static void closeAll() {
  synchronized (open) {
   for (WeakReference<IncomingCall> ref : open) { IncomingCall screen = ref.get(); if (screen != null) screen.runOnUiThread(screen::finish); }
   open.clear();
  }
 }

 /** Who is calling became known while it rang: draw it. Whether any screen was there to draw on. */
 static boolean refreshAll(Calls.Ringing ringing) {
  boolean drawn = false;
  synchronized (open) {
   for (WeakReference<IncomingCall> ref : open) {
    IncomingCall screen = ref.get();
    if (screen == null || !ringing.id.equals(screen.id) || screen.isFinishing()) continue;
    screen.runOnUiThread(() -> { if (!screen.isFinishing()) screen.setContentView(screen.build(ringing)); });
    drawn = true;
   }
  }
  return drawn;
 }

 String id;

 @Override protected void onCreate(Bundle state) {
  super.onCreate(state);
  if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  getWindow().setStatusBarColor(0xff0b0d12); getWindow().setNavigationBarColor(0xff0b0d12);
  Calls.Ringing ringing = Calls.current;
  id = getIntent().getStringExtra(Calls.EXTRA_CALL);
  if (ringing == null || id == null || !id.equals(ringing.id)) { finish(); return; }
  synchronized (open) { open.add(new WeakReference<>(this)); }
  setContentView(build(ringing));
 }

 int dp(float value) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()); }

 View build(Calls.Ringing ringing) {
  FrameLayout root = new FrameLayout(this);
  GradientDrawable ground = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xff1a1d2b, 0xff0b0d12});
  root.setBackground(ground);

  LinearLayout who = new LinearLayout(this);
  who.setOrientation(LinearLayout.VERTICAL); who.setGravity(Gravity.CENTER_HORIZONTAL);
  FrameLayout.LayoutParams whoAt = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
  whoAt.topMargin = dp(120); root.addView(who, whoAt);

  TextView kind = text(("video".equals(ringing.kind) ? "Video" : "Audio") + " call · e-app", 15, 0xb3ffffff, false);
  who.addView(kind);

  FrameLayout face = new FrameLayout(this);
  LinearLayout.LayoutParams faceAt = new LinearLayout.LayoutParams(dp(132), dp(132));
  faceAt.topMargin = dp(28); faceAt.bottomMargin = dp(22); who.addView(face, faceAt);
  View pulse = new View(this);
  GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(0x335b6cff);
  pulse.setBackground(ring); face.addView(pulse, new FrameLayout.LayoutParams(-1, -1));
  AnimationSet beat = new AnimationSet(true);
  beat.addAnimation(new ScaleAnimation(1f, 1.35f, 1f, 1.35f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f));
  beat.addAnimation(new AlphaAnimation(1f, 0f));
  beat.setDuration(1600); for (Animation a : beat.getAnimations()) a.setRepeatCount(Animation.INFINITE);
  pulse.startAnimation(beat);
  if (ringing.face != null) {
   ImageView picture = new ImageView(this); picture.setImageBitmap(ringing.face); picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
   face.addView(picture, new FrameLayout.LayoutParams(-1, -1));
  } else {
   TextView letters = text(initials(ringing.name), 44, 0xffffffff, true);
   GradientDrawable tile = new GradientDrawable(); tile.setShape(GradientDrawable.OVAL); tile.setColor(0xff5b6cff);
   letters.setBackground(tile); letters.setGravity(Gravity.CENTER);
   face.addView(letters, new FrameLayout.LayoutParams(-1, -1));
  }
  TextView name = text(ringing.name.isEmpty() ? "Incoming call" : ringing.name, 30, 0xffffffff, true);
  name.setGravity(Gravity.CENTER); name.setPadding(dp(24), 0, dp(24), 0);
  who.addView(name);

  LinearLayout buttons = new LinearLayout(this);
  buttons.setOrientation(LinearLayout.HORIZONTAL); buttons.setGravity(Gravity.CENTER);
  FrameLayout.LayoutParams buttonsAt = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
  buttonsAt.bottomMargin = dp(84); root.addView(buttons, buttonsAt);
  buttons.addView(button("Decline", 0xffe5484d, 135, v -> { Calls.decline(this, id); finish(); }));
  View gap = new View(this); buttons.addView(gap, new LinearLayout.LayoutParams(dp(96), 1));
  buttons.addView(button("Answer", 0xff2fb26a, 0, v -> {
   Calls.answer(this, id);
   KeyguardManager keyguard = getSystemService(KeyguardManager.class);
   if (keyguard != null && keyguard.isKeyguardLocked()) keyguard.requestDismissKeyguard(this, null);
   finish();
  }));
  return root;
 }

 TextView text(String value, int sp, int color, boolean bold) {
  TextView view = new TextView(this);
  view.setText(value); view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); view.setTextColor(color);
  view.setGravity(Gravity.CENTER_HORIZONTAL);
  if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
  return view;
 }

 View button(String label, int color, float rotation, View.OnClickListener action) {
  LinearLayout column = new LinearLayout(this);
  column.setOrientation(LinearLayout.VERTICAL); column.setGravity(Gravity.CENTER_HORIZONTAL);
  ImageButton round = new ImageButton(this);
  GradientDrawable circle = new GradientDrawable(); circle.setShape(GradientDrawable.OVAL); circle.setColor(color);
  round.setBackground(circle); round.setImageBitmap(handset(dp(34))); round.setRotation(rotation);
  round.setContentDescription(label); round.setOnClickListener(action);
  column.addView(round, new LinearLayout.LayoutParams(dp(76), dp(76)));
  TextView caption = text(label, 15, 0xffffffff, false);
  LinearLayout.LayoutParams captionAt = new LinearLayout.LayoutParams(-2, -2); captionAt.topMargin = dp(10);
  column.addView(caption, captionAt);
  return column;
 }

 /** The phone handset, drawn: the same shape as the call screen's icon in the app. */
 Bitmap handset(int size) {
  Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
  Canvas canvas = new Canvas(out);
  float s = size / 16f;
  Path path = new Path();
  path.moveTo(5.5f * s, 2.5f * s); path.lineTo(7f * s, 5.6f * s); path.lineTo(5.7f * s, 6.7f * s);
  path.cubicTo(6.5f * s, 8.3f * s, 7.7f * s, 9.5f * s, 9.3f * s, 10.3f * s);
  path.lineTo(10.4f * s, 9f * s); path.lineTo(13.5f * s, 10.5f * s); path.lineTo(13.5f * s, 12.8f * s);
  path.cubicTo(13.5f * s, 13.5f * s, 12.9f * s, 14f * s, 12.2f * s, 14f * s);
  path.cubicTo(6.6f * s, 13.6f * s, 2.4f * s, 9.4f * s, 2.2f * s, 3.8f * s);
  path.cubicTo(2.2f * s, 3.1f * s, 2.7f * s, 2.5f * s, 3.4f * s, 2.5f * s);
  path.close();
  Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); paint.setColor(Color.WHITE);
  canvas.drawPath(path, paint);
  return out;
 }

 static String initials(String name) {
  String[] parts = name.trim().split("\\s+");
  if (name.trim().isEmpty()) return "?";
  String value = parts.length > 1 ? "" + parts[0].charAt(0) + parts[parts.length - 1].charAt(0) : parts[0].substring(0, Math.min(2, parts[0].length()));
  return value.toUpperCase();
 }

 @Override protected void onDestroy() {
  synchronized (open) { open.removeIf(ref -> ref.get() == null || ref.get() == this); }
  super.onDestroy();
 }

 @Override public void onBackPressed() { /* a ringing call is answered or declined, not backed out of */ }
}
