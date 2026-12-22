package company.easter.android;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/**
 * THE UPDATE, WHEN ONE IS READY (Owen, 2026-12-22): a window over the whole app that cannot be
 * closed, so the person updates. Its button answers at once: the button gives way to a spinner and
 * "Installing…" while the install runs off the main thread. Drawn in the launcher's dark theme
 * (vendor/launcher/theme/theme.css): the panel, the ink, the muted text and the gold action.
 */
final class UpdateModal {
 private static final int SCRIM=0xd9071419, PANEL=0xff11252d, LINE=0x24ffffff, INK=0xffedf1e9,
  MUTED=0xffa8b9b4, GOLD=0xffe4c486, ON_GOLD=0xff14262e;
 interface Install { void run(); }

 private final Activity activity;
 private final FrameLayout scrim;
 private final Button button;
 private final LinearLayout working;
 private final TextView status;

 UpdateModal(Activity activity,String installed,Install install){
  this.activity=activity;
  scrim=new FrameLayout(activity);
  scrim.setBackgroundColor(SCRIM);
  scrim.setClickable(true);scrim.setFocusable(true);   // nothing behind it can be touched
  scrim.setAlpha(0f);

  LinearLayout card=new LinearLayout(activity);
  card.setOrientation(LinearLayout.VERTICAL);
  card.setGravity(Gravity.CENTER_HORIZONTAL);
  int pad=dp(28);card.setPadding(pad,dp(32),pad,dp(28));
  GradientDrawable panel=new GradientDrawable();
  panel.setColor(PANEL);panel.setCornerRadius(dp(22));panel.setStroke(dp(1),LINE);
  card.setBackground(panel);card.setElevation(dp(18));

  ImageView icon=new ImageView(activity);
  icon.setImageDrawable(activity.getApplicationInfo().loadIcon(activity.getPackageManager()));
  card.addView(icon,new LinearLayout.LayoutParams(dp(68),dp(68)));

  TextView title=text("A new e-app is ready",24,INK);
  title.setTypeface(Typeface.create(Typeface.SERIF,Typeface.NORMAL));
  card.addView(title,spaced(dp(20)));

  TextView body=text("Update now to keep using e-app. It takes a moment, and you will be right back where you were.",15,MUTED);
  body.setLineSpacing(dp(3),1f);
  card.addView(body,spaced(dp(10)));

  TextView version=text("Installed: "+installed,13,MUTED);
  version.setAlpha(0.75f);
  card.addView(version,spaced(dp(14)));

  button=new Button(activity);
  button.setText("Update now");button.setAllCaps(false);
  button.setTextColor(ON_GOLD);button.setTextSize(16);
  button.setTypeface(Typeface.DEFAULT_BOLD);
  GradientDrawable gold=new GradientDrawable();
  gold.setColor(GOLD);gold.setCornerRadius(dp(14));
  button.setBackground(gold);button.setStateListAnimator(null);
  button.setMinHeight(dp(52));
  LinearLayout.LayoutParams wide=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(52));
  wide.topMargin=dp(24);
  card.addView(button,wide);

  working=new LinearLayout(activity);
  working.setOrientation(LinearLayout.VERTICAL);
  working.setGravity(Gravity.CENTER_HORIZONTAL);
  working.setVisibility(View.GONE);
  ProgressBar spinner=new ProgressBar(activity);
  spinner.setIndeterminate(true);
  spinner.setIndeterminateTintList(ColorStateList.valueOf(GOLD));
  working.addView(spinner,new LinearLayout.LayoutParams(dp(40),dp(40)));
  status=text("Installing…",16,INK);
  working.addView(status,spaced(dp(14)));
  TextView hint=text("Android may ask you to confirm.",13,MUTED);
  working.addView(hint,spaced(dp(6)));
  LinearLayout.LayoutParams workingSpace=spaced(dp(24));
  card.addView(working,workingSpace);

  FrameLayout.LayoutParams centered=new FrameLayout.LayoutParams(Math.min(dp(380),activity.getResources().getDisplayMetrics().widthPixels-dp(40)),
   ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.CENTER);
  scrim.addView(card,centered);

  button.setOnClickListener(v->{installing();install.run();});
 }

 boolean shown(){return scrim.getParent()!=null;}

 void show(){
  if(shown())return;
  activity.addContentView(scrim,new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
  View card=scrim.getChildAt(0);
  card.setTranslationY(dp(24));card.setScaleX(0.96f);card.setScaleY(0.96f);
  scrim.animate().alpha(1f).setDuration(220).start();
  card.animate().translationY(0).scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new DecelerateInterpolator(2f)).start();
 }

 /** The press, answered before anything slow happens. */
 void installing(){
  button.setVisibility(View.GONE);
  working.setAlpha(0f);working.setVisibility(View.VISIBLE);
  working.animate().alpha(1f).setDuration(180).start();
  status.setText("Installing…");
 }

 /** The install did not go ahead: the button comes back with one plain sentence. */
 void ready(String why){
  working.setVisibility(View.GONE);
  button.setVisibility(View.VISIBLE);
  if(why!=null&&!why.isEmpty())button.setText("Try again");
 }

 private TextView text(String value,int sp,int color){
  TextView view=new TextView(activity);
  view.setText(value);view.setTextSize(sp);view.setTextColor(color);
  view.setGravity(Gravity.CENTER);
  return view;
 }
 private LinearLayout.LayoutParams spaced(int top){
  LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
  params.topMargin=top;return params;
 }
 private int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
}
