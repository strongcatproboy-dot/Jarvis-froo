package com.jarvis.app;
import android.app.*;
import android.content.*;
import android.os.*;
import android.speech.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.animation.ValueAnimator;
import android.provider.Settings;
import android.view.*;
import java.util.ArrayList;
import java.util.Locale;

public class Wake extends Service implements RecognitionListener {
  static Wake self;
  final Handler h = new Handler(Looper.getMainLooper());
  SpeechRecognizer rec;
  View orb;
  ValueAnimator anim;
  boolean busy, awake, listening, destroyed;
  final Runnable again = () -> hear();
  final Runnable rest = () -> { busy = false; awake = false; speed(2400); hear(); };
  final Runnable expire = () -> { awake = false; speed(2400); };
  @Override public IBinder onBind(Intent i) { return null; }
  @Override public void onCreate() {
    super.onCreate();
    getSystemService(NotificationManager.class).createNotificationChannel(
        new NotificationChannel("w", "Wake word", NotificationManager.IMPORTANCE_LOW));
    Notification n = new Notification.Builder(this, "w")
        .setContentTitle("JARVIS wake word enabled")
        .setContentText("Tap to open JARVIS and turn listening off.")
        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
        .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
    startForeground(1, n);
    self = this;
    if (Settings.canDrawOverlays(this)) {
      try {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(90);
        g.setColors(new int[]{Color.WHITE, Color.rgb(53,224,201), Color.argb(0,53,224,201)});
        orb = new View(this);
        orb.setBackground(g);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(170,170,
          WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
          PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.END; p.y = 120; p.alpha = 0.8f;
        getSystemService(WindowManager.class).addView(orb,p);
        anim = ValueAnimator.ofFloat(.65f,1f);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setDuration(2400);
        anim.addUpdateListener(a -> { float v=(float)a.getAnimatedValue(); orb.setScaleX(v); orb.setScaleY(v); });
        anim.start();
      } catch (Exception ignored) { orb = null; }
    }
    hear();
  }
  void speed(long ms) { if (anim != null) anim.setDuration(ms); }
  void hear() {
    if (destroyed || busy || listening) return;
    try {
      if (!SpeechRecognizer.isRecognitionAvailable(this)) { schedule(3000); return; }
      if (rec == null) {
        rec = SpeechRecognizer.createSpeechRecognizer(this);
        rec.setRecognitionListener(this);
      }
      Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
      listening = true;
      rec.startListening(i);
    } catch (Exception e) { listening = false; reset(); schedule(2000); }
  }
  void reset() {
    if (rec != null) { try { rec.destroy(); } catch (Exception ignored) {} rec = null; }
    listening = false;
  }
  void schedule(long ms) { h.removeCallbacks(again); if (!destroyed) h.postDelayed(again, ms); }
  void wakeNow() {
    awake = true; speed(500);
    h.removeCallbacks(expire); h.postDelayed(expire, 10000);
  }
  void pause(long ms) {
    busy = true; speed(250);
    h.removeCallbacks(again); h.removeCallbacks(rest);
    if (rec != null) { try { rec.cancel(); } catch (Exception ignored) {} }
    reset();
    h.postDelayed(rest, ms);
  }
  void resume() { h.removeCallbacks(rest); h.postDelayed(rest, 500); }
  public void onResults(Bundle b) {
    listening = false;
    if (busy || destroyed) return;
    ArrayList<String> m = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
    String t = m == null || m.isEmpty() ? "" : m.get(0);
    String lower = t.toLowerCase(Locale.ROOT);
    int i = lower.indexOf("jarvis");
    String cmd = i >= 0 ? t.substring(i + 6).trim().replaceFirst("^[,.:!? ]+", "") : awake ? t : "";
    if (!cmd.isEmpty() && MainActivity.self != null) {
      awake = false; h.removeCallbacks(expire);
      pause(8000);
      MainActivity.self.js("ask(" + org.json.JSONObject.quote(cmd) + ")");
      return;
    }
    if (i >= 0) wakeNow();
    schedule(350);
  }
  public void onError(int e) {
    listening = false;
    if (!busy && !destroyed) { reset(); schedule(e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 1800 : 900); }
  }
  public void onReadyForSpeech(Bundle b) {} public void onBeginningOfSpeech() {}
  public void onRmsChanged(float v) {} public void onBufferReceived(byte[] x) {}
  public void onEndOfSpeech() {} public void onPartialResults(Bundle b) {} public void onEvent(int t, Bundle b) {}
  @Override public void onDestroy() {
    destroyed = true; self = null; h.removeCallbacksAndMessages(null); reset();
    if (anim != null) anim.cancel();
    if (orb != null) { try { getSystemService(WindowManager.class).removeView(orb); } catch (Exception ignored) {} }
    super.onDestroy();
  }
}
