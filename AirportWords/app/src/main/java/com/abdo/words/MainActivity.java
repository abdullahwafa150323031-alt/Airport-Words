package com.abdo.words;
import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.speech.tts.*;
import android.widget.*;
import android.view.View;
import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.*;

public class MainActivity extends Activity {
  static final String END = "مع تحيات عبدالله سامي وفا، بتوفيق يا عبدو";
  TextToSpeech tts; boolean ready; ListView list; TextView status; SeekBar speed;
  final List<String[]> words = new ArrayList<>(); String raw; int pos, run, exportRun;
  File out; final List<File> parts = new ArrayList<>();

  public void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
    root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); root.setPadding(24,24,24,24); root.setFitsSystemWindows(true);
    status = new TextView(this); status.setText("ارفق صورة أو اضغط تشغيل"); root.addView(status);
    button(root, "📷 ارفق صورة الصفحة", () -> { Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("image/*"); startActivityForResult(i, 1); });
    button(root, "▶ تشغيل", () -> play(pos));
    button(root, "⏸ إيقاف مؤقت", this::stop);
    button(root, "✏️ تعديل الكلمات", () -> edit(raw));
    button(root, "💾 حفظ ملف صوت", this::export);
    TextView l = new TextView(this); l.setText("السرعة"); root.addView(l);
    speed = new SeekBar(this); speed.setMax(60); speed.setProgress(25); root.addView(speed);
    list = new ListView(this); list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
    list.setOnItemClickListener((a,v,i,id) -> play(i));
    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    setContentView(root);
    String saved = getPreferences(0).getString("w", null);
    if (saved == null) try (InputStream in = getAssets().open("words.txt")) { saved = new Scanner(in, "UTF-8").useDelimiter("\\A").next(); }
    catch (IOException e) { saved = ""; }
    load(saved);
    tts = new TextToSpeech(this, s -> ready = s == TextToSpeech.SUCCESS);
    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
      public void onStart(String id) { String[] p = id.split(":"); runOnUiThread(() -> {
        if (p[0].equals("p") && Integer.parseInt(p[1]) == run) {
          if (p[2].equals("beep")) new ToneGenerator(AudioManager.STREAM_MUSIC, 100).startTone(ToneGenerator.TONE_CDMA_HIGH_L, 500);
          else if (p[2].equals("end")) pos = 0;
          else { pos = Integer.parseInt(p[2]); list.setItemChecked(pos, true); list.smoothScrollToPosition(pos); }
        } }); }
      public void onDone(String id) { if (id.equals("x:" + exportRun + ":last")) runOnUiThread(MainActivity.this::merge); }
      public void onError(String id) { runOnUiThread(() -> status.setText("تعذّر النطق، ثبّت صوت عربي وإنجليزي من إعدادات تحويل النص إلى كلام")); }
    });
  }
  void button(LinearLayout root, String t, Runnable r) { Button b = new Button(this); b.setText(t); b.setOnClickListener(v -> r.run()); root.addView(b); }
  void load(String text) {
    raw = text; words.clear(); pos = 0; List<String> show = new ArrayList<>();
    for (String line : text.split("\n")) { String[] p = line.split("\\|"); if (p.length == 2) { words.add(p); show.add(p[1] + "\n" + p[0]); } }
    list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_activated_1, show));
  }
  void edit(String text) {
    EditText e = new EditText(this); e.setText(text);
    new AlertDialog.Builder(this).setTitle("كل سطر: English|العربي").setView(e)
      .setPositiveButton("حفظ", (d,w) -> { stop(); load(e.getText().toString()); getPreferences(0).edit().putString("w", raw).apply(); })
      .setNegativeButton("إلغاء", null).show();
  }
  void stop() { run++; if (tts != null) tts.stop(); }
  /** Arabic first, then English. */
  List<String[]> script(int from) {
    List<String[]> s = new ArrayList<>();
    for (int i = from; i < words.size(); i++) { s.add(new String[]{words.get(i)[1], "ar", "1", ""+i}); s.add(new String[]{words.get(i)[0], "en", "1", ""+i}); }
    s.add(new String[]{null, null, null, "beep"}); s.add(new String[]{END, "ar", "1.6", "end"});
    return s;
  }
  void voice(String[] x) { tts.setLanguage(new Locale(x[1])); tts.setPitch(Float.parseFloat(x[2])); tts.setSpeechRate(0.6f + speed.getProgress()/100f); }
  void play(int from) {
    if (!ready) return; stop();
    for (String[] x : script(from)) {
      String id = "p:" + run + ":" + x[3];
      if (x[0] == null) tts.playSilentUtterance(700, TextToSpeech.QUEUE_ADD, id);
      else { voice(x); tts.speak(x[0], TextToSpeech.QUEUE_ADD, null, id); tts.playSilentUtterance(300, TextToSpeech.QUEUE_ADD, "gap"); }
    }
  }
  void export() {
    if (!ready) return; stop(); parts.clear(); exportRun++; status.setText("جارٍ تجهيز الملف...");
    for (String[] x : script(0)) {
      if (x[0] == null) { parts.add(null); continue; }
      File f = new File(getCacheDir(), "s" + parts.size() + ".wav"); parts.add(f); voice(x);
      tts.synthesizeToFile(x[0], new Bundle(), f, "x:" + exportRun + (x[3].equals("end") ? ":last" : ":part"));
    }
  }
  static final int HZ = 24000;
  static void tone(OutputStream o, int ms, int freq) throws IOException {
    for (int i = 0; i < HZ*ms/1000; i++) { int v = freq == 0 ? 0 : (int)(8000*Math.sin(2*Math.PI*freq*i/HZ)); o.write(v & 255); o.write((v >> 8) & 255); }
  }
  /** Append one 16-bit WAV as 24 kHz mono. */
  static void append(OutputStream o, File f) throws IOException {
    ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(ByteOrder.LITTLE_ENDIAN);
    int ch = 1, rate = HZ, p = 12;
    while (p + 8 <= b.limit()) {
      int id = b.getInt(p), len = b.getInt(p+4);
      if (id == 0x20746d66) { ch = b.getShort(p+10); rate = b.getInt(p+12); }
      if (id == 0x61746164) {
        if (len <= 0 || len > b.limit()-p-8) len = b.limit()-p-8;
        int frames = len/(2*ch), n = (int)((long)frames*HZ/rate);
        for (int i = 0; i < n; i++) { short v = b.getShort(p+8 + (int)((long)i*rate/HZ)*2*ch); o.write(v & 255); o.write((v >> 8) & 255); }
        return;
      }
      p += 8 + len + (len & 1);
    }
  }
  void merge() {
    try {
      ByteArrayOutputStream pcm = new ByteArrayOutputStream();
      for (File f : parts) { if (f == null) tone(pcm, 500, 1500); else append(pcm, f); tone(pcm, 300, 0); }
      ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
      h.put("RIFF".getBytes()).putInt(36 + pcm.size()).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1)
       .putInt(HZ).putInt(HZ*2).putShort((short)2).putShort((short)16).put("data".getBytes()).putInt(pcm.size());
      out = new File(getCacheDir(), "words.wav");
      try (OutputStream o = new FileOutputStream(out)) { o.write(h.array()); pcm.writeTo(o); }
      Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT); i.setType("audio/wav"); i.putExtra(Intent.EXTRA_TITLE, "words.wav"); startActivityForResult(i, 2);
    } catch (IOException e) { status.setText("فشل الحفظ: " + e.getMessage()); }
  }
  protected void onActivityResult(int req, int res, Intent data) {
    if (res != RESULT_OK || data == null) return;
    Uri uri = data.getData();
    if (req == 2) {
      try (OutputStream o = getContentResolver().openOutputStream(uri)) { Files.copy(out.toPath(), o); status.setText("تم حفظ ملف الصوت"); }
      catch (IOException e) { status.setText("فشل الحفظ"); }
      return;
    }
    stop(); status.setText("جارٍ قراءة الصورة...");
    new Thread(() -> {
      try {
        Bitmap bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (d, info, src) -> {
          d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
          int w = info.getSize().getWidth(), h = info.getSize().getHeight(), m = Math.max(w, h);
          if (m > 2400) d.setTargetSize(w*2400/m, h*2400/m);
        }).copy(Bitmap.Config.ARGB_8888, false);
        String text = Ocr.read(this, bm);
        runOnUiThread(() -> { status.setText(text.isEmpty() ? "لم أجد كلمات، صوّر أوضح" : "راجع الكلمات ثم احفظ"); if (!text.isEmpty()) edit(text); });
      } catch (Exception e) { runOnUiThread(() -> status.setText("تعذّرت القراءة: " + e.getMessage())); }
    }).start();
  }
  protected void onDestroy() { if (tts != null) tts.shutdown(); super.onDestroy(); }
}
