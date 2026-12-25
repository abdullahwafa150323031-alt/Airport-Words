package com.abdo.words;
import android.content.Context;
import android.graphics.*;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.googlecode.tesseract.android.ResultIterator;
import java.io.*;
import java.nio.file.*;
import java.util.*;

class Ocr {
  static class W { String t; Rect r; W(String t, Rect r){this.t=t;this.r=r;} boolean ar(){return t.matches(".*[\\u0600-\\u06FF].*");} }

  /** Returns lines "english|arabic". Page layout: English on the left, Arabic on its right, one or two columns. */
  static String read(Context c, Bitmap bmp) throws IOException {
    File dir = new File(c.getFilesDir(), "tessdata"); dir.mkdirs();
    for (String n : new String[]{"ara.traineddata","eng.traineddata"}) {
      File f = new File(dir, n);
      if (!f.exists()) try (InputStream in = c.getAssets().open(n)) { Files.copy(in, f.toPath()); }
    }
    TessBaseAPI api = new TessBaseAPI();
    if (!api.init(c.getFilesDir().getAbsolutePath(), "ara+eng")) throw new IOException("OCR init");
    api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
    api.setImage(bmp); api.getUTF8Text();
    List<W> words = new ArrayList<>();
    ResultIterator it = api.getResultIterator();
    int level = TessBaseAPI.PageIteratorLevel.RIL_WORD;
    if (it != null) { it.begin(); do {
      String t = it.getUTF8Text(level);
      if (t != null && it.confidence(level) > 40 && t.matches(".*[A-Za-z\\u0621-\\u064A].*"))
        words.add(new W(t.trim(), it.getBoundingRect(level)));
    } while (it.next(level)); it.delete(); }
    api.recycle();
    words.sort(Comparator.comparingInt(w -> w.r.centerY()));
    List<List<W>> rows = new ArrayList<>();
    for (W w : words) {
      List<W> last = rows.isEmpty() ? null : rows.get(rows.size()-1);
      if (last != null && Math.abs(w.r.centerY() - last.get(0).r.centerY()) < last.get(0).r.height()*0.7) last.add(w);
      else rows.add(new ArrayList<>(Collections.singletonList(w)));
    }
    List<String> left = new ArrayList<>(), right = new ArrayList<>();
    for (List<W> row : rows) {
      row.sort(Comparator.comparingInt(w -> w.r.left));
      int i = 0;
      while (i < row.size()) {
        StringBuilder en = new StringBuilder(), ar = new StringBuilder();
        int x = row.get(i).r.left;
        while (i < row.size() && !row.get(i).ar()) en.append(row.get(i++).t).append(' ');
        while (i < row.size() && row.get(i).ar()) ar.insert(0, row.get(i++).t + " ");
        if (en.length() > 0 && ar.length() > 0)
          (x < bmp.getWidth()*0.4 ? left : right).add(en.toString().trim() + "|" + ar.toString().trim());
      }
    }
    left.addAll(right);
    return String.join("\n", left);
  }
}
