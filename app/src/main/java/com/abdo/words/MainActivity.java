package com.abdo.words;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.speech.tts.*;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

public class MainActivity extends Activity {
  WebView web;
  TextToSpeech tts;
  ValueCallback<Uri[]> pick;
  Uri photo;
  int run;
  String pendingBackup = "";

  public void onCreate(Bundle b) {
    super.onCreate(b);
    web = new WebView(this);
    web.setFitsSystemWindows(true);
    setContentView(web);

    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setBuiltInZoomControls(true);
    s.setDisplayZoomControls(false);

    web.addJavascriptInterface(this, "A");

    web.setWebChromeClient(new WebChromeClient() {
      public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
        if (pick != null) pick.onReceiveValue(null);
        pick = cb;
        photo = getContentResolver().insert(
          MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new ContentValues()
        );
        Intent gallery = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
        Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
          .putExtra(MediaStore.EXTRA_OUTPUT, photo);
        startActivityForResult(
          Intent.createChooser(gallery, "صورة")
            .putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam}), 1
        );
        return true;
      }
    });

    tts = new TextToSpeech(this, x -> {});
    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
      public void onStart(String id) {
        try {
          String[] p = id.split(":");
          if (Integer.parseInt(p[0]) == run)
            js("onSay(" + p[1] + ")");
        } catch (Exception ignored) {}
      }
      public void onDone(String id) {}
      public void onError(String id) { js("onTtsError()"); }
    });

    web.loadUrl("file:///android_asset/index.html");
  }

  @JavascriptInterface
  public void saveBackup(String json) {
    if (json == null || json.length() > 20_000_000) {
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
        startActivityForResult(i, 41);
      });
    } catch (Exception e) {
      js("backupResult(false,'بيانات النسخة غير صالحة')");
    }
  }

  @JavascriptInterface
  public void loadBackup() {
    runOnUiThread(() -> {
      Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
      i.addCategory(Intent.CATEGORY_OPENABLE);
      i.setType("application/json");
      startActivityForResult(i, 42);
    });
  }

  protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);

    if (req == 41) {
      if (res == RESULT_OK && data != null) {
        try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
          if (out == null) throw new IOException("تعذر فتح الملف");
          out.write(pendingBackup.getBytes("UTF-8"));
          js("backupResult(true,'تم حفظ النسخة الاحتياطية')");
        } catch (Exception e) {
          js("backupResult(false,'تعذر حفظ الملف')");
        }
      } else {
        js("backupResult(false,'تم إلغاء الحفظ')");
      }
      pendingBackup = "";
      return;
    }

    if (req == 42) {
      if (res == RESULT_OK && data != null) {
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
          if (in == null) throw new IOException("تعذر فتح الملف");
          ByteArrayOutputStream out = new ByteArrayOutputStream();
          byte[] buffer = new byte[8192];
          int n;
          while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
          String json = new String(out.toByteArray(), "UTF-8");
          js("restoreBackup(" + JSONObject.quote(json) + ")");
        } catch (Exception e) {
          js("backupResult(false,'تعذر قراءة النسخة')");
        }
      }
      return;
    }

    if (req == 1) {
      if (pick == null) return;
      Uri u = res != RESULT_OK ? null :
        data != null && data.getData() != null ? data.getData() : photo;
      if (photo != null && !photo.equals(u))
        getContentResolver().delete(photo, null, null);
      pick.onReceiveValue(u == null ? null : new Uri[]{u});
      pick = null;
    }
  }

  void js(String code) {
    runOnUiThread(() -> web.evaluateJavascript(code, null));
  }

  @JavascriptInterface
  public String words() {
    try (InputStream in = getAssets().open("words.txt")) {
      return new Scanner(in, "UTF-8").useDelimiter("\\A").next();
    } catch (IOException e) { return ""; }
  }

  @JavascriptInterface
  public String key() {
    return "";
  }

  @JavascriptInterface
  public void stop() {
    run++;
    tts.stop();
  }

  @JavascriptInterface
  public void speak(String items, float rate) {
    stop();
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
    } catch (JSONException e) {
      js("onTtsError()");
    }
  }

  @JavascriptInterface
  public void ask(int id, String body, String key) {
    new Thread(() -> {
      String text;
      boolean ok = false;
      try {
        HttpURLConnection c = (HttpURLConnection)
          new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent")
            .openConnection();
        c.setConnectTimeout(30000);
        c.setReadTimeout(120000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("x-goog-api-key", key);
        try (OutputStream o = c.getOutputStream()) {
          o.write(body.getBytes("UTF-8"));
        }
        int code = c.getResponseCode();
        InputStream stream = code < 300 ? c.getInputStream() : c.getErrorStream();
        String res = new Scanner(stream, "UTF-8").useDelimiter("\\A").next();
        if (code >= 300) {
          text = code + ": " +
            new JSONObject(res).getJSONObject("error").getString("message");
        } else {
          JSONArray p = new JSONObject(res).getJSONArray("candidates")
            .getJSONObject(0).getJSONObject("content").getJSONArray("parts");
          StringBuilder sb = new StringBuilder();
          for (int i = 0; i < p.length(); i++)
            sb.append(p.getJSONObject(i).optString("text"));
          text = sb.toString();
          ok = true;
        }
      } catch (Exception e) {
        text = String.valueOf(e.getMessage());
      }
      js("onReply(" + id + "," + ok + "," + JSONObject.quote(text) + ")");
    }).start();
  }

  protected void onDestroy() {
    if (tts != null) tts.shutdown();
    super.onDestroy();
  }
}
