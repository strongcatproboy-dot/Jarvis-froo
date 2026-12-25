package com.jarvis.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.camera2.*;
import android.media.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.*;
import android.speech.*;
import android.speech.tts.*;
import android.view.KeyEvent;
import android.webkit.*;
import org.json.JSONObject;
import java.util.ArrayList;

public class MainActivity extends Activity {
  static final String HOME = "https://appassets.androidplatform.net/";
  WebView web; SpeechRecognizer rec; TextToSpeech tts; ValueCallback<Uri[]> picker;

  static MainActivity self;
  @JavascriptInterface public void wake() {
    runOnUiThread(() -> {
      if (Wake.self != null) { stopService(new Intent(this, Wake.class)); return; }
      if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(android.os.Build.VERSION.SDK_INT >= 33
            ? new String[]{android.Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"}
            : new String[]{android.Manifest.permission.RECORD_AUDIO}, 1);
      } else {
        if (rec != null) rec.cancel();
        startForegroundService(new Intent(this, Wake.class));
      }
    });
  }
  @JavascriptInterface public void access() { open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
  @JavascriptInterface public void tap(String label) {
    runOnUiThread(() -> {
      if (label.toLowerCase().matches(".*(pay|send|delete|buy|order|transfer|confirm).*")) js("status('Tap that one yourself')");
      else if (Control.self == null || !Control.self.tap(label)) js("status('Could not tap that')");
    });
  }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    self = this;
    web = new WebView(this);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setMediaPlaybackRequiresUserGesture(false);
    web.addJavascriptInterface(this, "J");
    web.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        if (!r.getUrl().toString().startsWith(HOME)) return null;
        try { return new WebResourceResponse("text/html", "utf-8", getAssets().open("www/index.html")); }
        catch (Exception e) { return null; }
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        if (r.getUrl().toString().startsWith(HOME)) return false;
        open(new Intent(Intent.ACTION_VIEW, r.getUrl()));
        return true;
      }
    });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
        if (picker != null) picker.onReceiveValue(null);
        picker = cb;
        try { startActivityForResult(p.createIntent(), 2); } catch (Exception e) { picker = null; return false; }
        return true;
      }
    });
    tts = new TextToSpeech(this, s -> {});
    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
      public void onStart(String id) {}
      public void onDone(String id) { js("nativeSpoken()"); runOnUiThread(() -> { if (Wake.self != null) Wake.self.resume(); }); }
      public void onError(String id) { js("nativeSpoken()"); }
    });
    setContentView(web);
    web.loadUrl(HOME + "index.html");
  }

  @Override protected void onActivityResult(int q, int res, Intent d) {
    if (q == 2 && picker != null) { picker.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, d)); picker = null; }
  }
  @Override protected void onDestroy() { self = null; stopService(new Intent(this, Wake.class)); if (rec != null) rec.destroy(); tts.shutdown(); super.onDestroy(); }

  void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }
  void open(Intent i) { try { startActivity(i); } catch (Exception e) { js("status('No app can do that')"); } }

  @JavascriptInterface public void say(String t) { runOnUiThread(() -> { if (Wake.self != null) Wake.self.pause(30000); tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "j"); }); }
  @JavascriptInterface public void hush() { tts.stop(); }

  @JavascriptInterface public void listen() {
    runOnUiThread(() -> {
      if (Wake.self != null) { Wake.self.wakeNow(); js("stopListen()"); return; }
      if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 1);
        js("stopListen();status('Allow the mic, then tap again')");
        return;
      }
      if (rec != null) rec.destroy();
      rec = SpeechRecognizer.createSpeechRecognizer(this);
      rec.setRecognitionListener(new RecognitionListener() {
        public void onResults(Bundle r) {
          ArrayList<String> m = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
          if (m != null && !m.isEmpty()) js("stopListen();ask(" + JSONObject.quote(m.get(0)) + ")");
        }
        public void onError(int e) { js("stopListen();status('Did not catch that')"); }
        public void onReadyForSpeech(Bundle p) {} public void onBeginningOfSpeech() {}
        public void onRmsChanged(float v) {} public void onBufferReceived(byte[] x) {}
        public void onEndOfSpeech() {} public void onPartialResults(Bundle p) {}
        public void onEvent(int t, Bundle p) {}
      });
      rec.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
          .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM));
    });
  }
  @JavascriptInterface public void stop() { runOnUiThread(() -> { if (rec != null) rec.cancel(); }); }

  @JavascriptInterface public String status() {
    boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    boolean dnd = getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted();
    return "Mic: " + (mic ? "on" : "off") + " · Silent mode: " + (dnd ? "on" : "off") + " · Wake word: " + (Wake.self != null ? "on" : "off") + " · Screen control: " + (Control.self != null ? "on" : "off");
  }

  @JavascriptInterface public void run(String cmd) {
    runOnUiThread(() -> {
      AudioManager a = getSystemService(AudioManager.class);
      try {
        switch (cmd) {
          case "torch_on": case "torch_off":
            CameraManager c = getSystemService(CameraManager.class);
            for (String id : c.getCameraIdList())
              if (Boolean.TRUE.equals(c.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                c.setTorchMode(id, cmd.equals("torch_on")); break;
              }
            break;
          case "volume_up": case "volume_down":
            a.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                cmd.equals("volume_up") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            break;
          case "silent":
            if (getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted())
              a.setRingerMode(AudioManager.RINGER_MODE_SILENT);
            else open(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
            break;
          case "play_pause":
            a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            break;
          default: if (Control.self == null || !Control.self.run(cmd)) js("status('Turn on screen control')"); break;
          case "open_camera": open(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); break;
        }
      } catch (Exception e) { js("status('That control failed')"); }
    });
  }

  // Prepare a YouTube search and comment. Posting remains a user action.
  @JavascriptInterface public void prepareYoutube(String channel, String comment) {
    if (channel == null || comment == null) return;
    String ch = channel.trim(), text = comment.trim();
    if (ch.isEmpty() || ch.length() > 100 || text.isEmpty() || text.length() > 500) return;
    runOnUiThread(() -> {
      if (isFinishing() || isDestroyed()) return;
      new AlertDialog.Builder(this).setTitle("Prepare YouTube comment")
        .setMessage("Search for: " + ch + " latest video\n\nCopy this comment?\n" + text + "\n\nVerify the channel and video, then paste and post it yourself.")
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Copy & search", (dialog, which) -> {
          android.content.ClipboardManager clip = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
          if (clip != null) clip.setPrimaryClip(ClipData.newPlainText("YouTube comment", text));
          open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(ch + " latest video"))));
        }).show();
    });
  }

  @JavascriptInterface public void app(String name) {
    PackageManager pm = getPackageManager();
    Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    String want = name.trim().toLowerCase(), found = null;
    for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
      String label = r.loadLabel(pm).toString().toLowerCase();
      if (label.equals(want)) { found = r.activityInfo.packageName; break; }
      if (found == null && !want.isEmpty() && label.contains(want)) found = r.activityInfo.packageName;
    }
    if (found == null) js("status('App not found')"); else open(pm.getLaunchIntentForPackage(found));
  }
}
