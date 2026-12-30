package com.abdo.words;

import android.content.Context;
import android.graphics.Bitmap;
import com.googlecode.tesseract.android.TessBaseAPI;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class Ocr {
  private Ocr() {}

  static String read(Context context, Bitmap bitmap) throws IOException {
    File tessDir = new File(context.getFilesDir(), "tessdata");
    if (!tessDir.exists() && !tessDir.mkdirs())
      throw new IOException("Cannot create tessdata directory");

    for (String name : new String[]{"ara.traineddata", "eng.traineddata"}) {
      File target = new File(tessDir, name);
      if (!target.isFile() || target.length() == 0) {
        try (InputStream in = context.getAssets().open(name);
             FileOutputStream out = new FileOutputStream(target)) {
          byte[] buffer = new byte[16384];
          int count;
          while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        }
      }
    }

    TessBaseAPI api = new TessBaseAPI();
    boolean initialized = false;
    try {
      initialized = api.init(context.getFilesDir().getAbsolutePath(), "ara+eng");
      if (!initialized) throw new IOException("OCR initialization failed");
      api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
      api.setImage(bitmap);
      String text = api.getUTF8Text();
      return text == null ? "" : text.trim();
    } finally {
      if (initialized) api.end();
      api.recycle();
    }
  }
}
