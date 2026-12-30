package com.abdo.words;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.webkit.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class MainActivity extends Activity {
  private static final int REQ_IMAGE = 1;
  private static final int REQ_BACKUP_SAVE = 41;
  private static final int REQ_BACKUP_LOAD = 42;
  private static final int REQ_VOICE = 43;
  private static final String KEY_ALIAS = "faheem_local_gemini_key_v1";
  private WebView web;
  private TextToSpeech tts;
  private ValueCallback<Uri[]> pick;
  private Uri photo;
  private int run;
  private String pendingBackup = "";

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    web = new WebView(this);
    web.setFitsSystemWindows(true);
    setContentView(web);

    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setBuiltInZoomControls(true);
    s.setDisplayZoomControls(false);
    s.setAllowFileAccess(true);
    s.setAllowContentAccess(true);

    web.addJavascriptInterface(this, "A");
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
        if (pick != null) pick.onReceiveValue(null);
        pick = cb;
        try {
          photo = getContentResolver().insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new ContentValues()
          );
          Intent gallery = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
          Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, photo);
          startActivityForResult(
            Intent.createChooser(gallery, "اختيار صورة")
              .putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam}), REQ_IMAGE
          );
          return true;
        } catch (Exception e) {
          if (pick != null) pick.onReceiveValue(null);
          pick = null;
          return false;
        }
      }
    });

    tts = new TextToSpeech(this, status -> {
      if (status == TextToSpeech.SUCCESS) {
        try { tts.setLanguage(new Locale("ar", "EG")); } catch (Exception ignored) {}
      }
    });
    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
      @Override public void onStart(String id) {
        try {
          String[] p = id.split(":");
          if (p.length > 1 && Integer.parseInt(p[0]) == run) js("onSay(" + p[1] + ")");
        } catch (Exception ignored) {}
      }
      @Override public void onDone(String id) {}
      @Override public void onError(String id) { js("onTtsError()"); }
    });

    web.loadUrl("file:///android_asset/index.html");
  }

  @JavascriptInterface public String getKey() {
    try {
      android.content.SharedPreferences p = getSharedPreferences("faheem_secure", MODE_PRIVATE);
      String ivText = p.getString("key_iv", null);
      String dataText = p.getString("key_data", null);
      if (ivText == null || dataText == null) return "";
      byte[] iv = Base64.decode(ivText, Base64.NO_WRAP);
      byte[] encrypted = Base64.decode(dataText, Base64.NO_WRAP);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), new GCMParameterSpec(128, iv));
      return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    } catch (Exception e) { return ""; }
  }

  @JavascriptInterface public boolean setKey(String value) {
    if (value == null || value.trim().length() < 20) return false;
    try {
      byte[] iv;
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey());
      iv = cipher.getIV();
      byte[] encrypted = cipher.doFinal(value.trim().getBytes(StandardCharsets.UTF_8));
      return getSharedPreferences("faheem_secure", MODE_PRIVATE).edit()
        .putString("key_iv", Base64.encodeToString(iv, Base64.NO_WRAP))
        .putString("key_data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        .commit();
    } catch (Exception e) { return false; }
  }

  private SecretKey getOrCreateSecretKey() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(KEY_ALIAS)) return (SecretKey) ks.getKey(KEY_ALIAS, null);
    KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setRandomizedEncryptionRequired(true)
      .build());
    return generator.generateKey();
  }

  @JavascriptInterface public void listen() {
    runOnUiThread(() -> {
      try {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم يا فهّيم");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        startActivityForResult(i, REQ_VOICE);
      } catch (Exception e) {
        js("onVoiceResult('')");
      }
    });
  }

  @JavascriptInterface public void speakText(String text) {
    if (text == null || text.trim().isEmpty()) return;
    runOnUiThread(() -> {
      if (tts == null) return;
      try {
        tts.setLanguage(new Locale("ar", "EG"));
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "faheem-reply-" + System.currentTimeMillis());
      } catch (Exception ignored) {}
    });
  }

  @JavascriptInterface public void openPanel(String panel) {
    runOnUiThread(() -> {
      Intent i;
      switch (panel == null ? "" : panel) {
        case "wifi": i = new Intent(Settings.ACTION_WIFI_SETTINGS); break;
        case "sound": i = new Intent(Settings.ACTION_SOUND_SETTINGS); break;
        case "display": i = new Intent(Settings.ACTION_DISPLAY_SETTINGS); break;
        case "apps": i = new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS); break;
        case "app": i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
          Uri.parse("package:" + getPackageName())); break;
        case "notifications":
          i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()); break;
        default: return;
      }
      try { startActivity(i); } catch (Exception ignored) {}
    });
  }

  @JavascriptInterface public void ocr(String encoded) {
    if (encoded == null || encoded.length() > 15000000) {
      js("onOcrResult('')");
      return;
    }
    new Thread(() -> {
      Bitmap bmp = null;
      try {
        byte[] bytes = Base64.decode(encoded, Base64.DEFAULT);
        bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (bmp == null) throw new IOException("Invalid image");
        String result = Ocr.read(this, bmp);
        js("onOcrResult(" + JSONObject.quote(result) + ")");
      } catch (Exception e) {
        js("onOcrResult('')");
      } finally {
        if (bmp != null && !bmp.isRecycled()) bmp.recycle();
      }
    }).start();
  }

  @JavascriptInterface public void saveBackup(String json) {
    if (json == null || json.length() > 20000000) {
      js("backupResult(false,'حجم النسخة غير صالح')");
      return;
    }
    try {
      new JSONObject(json);
      pendingBackup = json;
      runOnUiThread(() -> {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "Faheem-Backup.json");
        startActivityForResult(i, REQ_BACKUP_SAVE);
      });
    } catch (Exception e) {
      js("backupResult(false,'بيانات النسخة غير صالحة')");
    }
  }

  @JavascriptInterface public void loadBackup() {
    runOnUiThread(() -> {
      Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
      i.addCategory(Intent.CATEGORY_OPENABLE);
      i.setType("application/json");
      startActivityForResult(i, REQ_BACKUP_LOAD);
    });
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);

    if (req == REQ_VOICE) {
      if (res == RESULT_OK && data != null) {
        ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        String spoken = results != null && !results.isEmpty() ? results.get(0) : "";
        js("onVoiceResult(" + JSONObject.quote(spoken) + ")");
      } else js("onVoiceResult('')");
      return;
    }

    if (req == REQ_BACKUP_SAVE) {
      if (res == RESULT_OK && data != null) {
        try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
          if (out == null) throw new IOException("تعذر فتح الملف");
          out.write(pendingBackup.getBytes(StandardCharsets.UTF_8));
          js("backupResult(true,'تم حفظ النسخة الاحتياطية')");
        } catch (Exception e) { js("backupResult(false,'تعذر حفظ الملف')"); }
      } else js("backupResult(false,'تم إلغاء الحفظ')");
      pendingBackup = "";
      return;
    }

    if (req == REQ_BACKUP_LOAD) {
      if (res == RESULT_OK && data != null) {
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
          if (in == null) throw new IOException("تعذر فتح الملف");
          ByteArrayOutputStream out = new ByteArrayOutputStream();
          byte[] buffer = new byte[8192];
          int n;
          while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
          String json = new String(out.toByteArray(), StandardCharsets.UTF_8);
          js("restoreBackup(" + JSONObject.quote(json) + ")");
        } catch (Exception e) { js("backupResult(false,'تعذر قراءة النسخة')"); }
      }
      return;
    }

    if (req == REQ_IMAGE) {
      if (pick == null) return;
      Uri u = res != RESULT_OK ? null :
        data != null && data.getData() != null ? data.getData() : photo;
      if (photo != null && !photo.equals(u)) getContentResolver().delete(photo, null, null);
      pick.onReceiveValue(u == null ? null : new Uri[]{u});
      pick = null;
    }
  }

  private void js(String code) {
    runOnUiThread(() -> { if (web != null) web.evaluateJavascript(code, null); });
  }

  @JavascriptInterface public String words() {
    try (InputStream in = getAssets().open("words.txt")) {
      return new Scanner(in, "UTF-8").useDelimiter("\\A").next();
    } catch (IOException e) { return ""; }
  }

  @JavascriptInterface public void stop() {
    run++;
    if (tts != null) tts.stop();
  }

  @JavascriptInterface public void speak(String items, float rate) {
    stop();
    if (tts == null) return;
    tts.setSpeechRate(rate);
    try {
      JSONArray a = new JSONArray(items);
      for (int i = 0; i < a.length(); i++) {
        JSONArray w = a.getJSONArray(i);
        for (int k = 1; k <= 2; k++) {
          tts.setLanguage(new Locale(k == 1 ? "ar" : "en"));
          tts.speak(w.getString(k), TextToSpeech.QUEUE_ADD, null,
            run + ":" + w.getInt(0) + ":" + k);
          tts.playSilentUtterance(350, TextToSpeech.QUEUE_ADD,
            run + ":" + w.getInt(0) + ":g");
        }
      }
    } catch (JSONException e) { js("onTtsError()"); }
  }

  @Override protected void onDestroy() {
    if (pick != null) pick.onReceiveValue(null);
    if (tts != null) tts.shutdown();
    if (web != null) web.destroy();
    super.onDestroy();
  }
}
