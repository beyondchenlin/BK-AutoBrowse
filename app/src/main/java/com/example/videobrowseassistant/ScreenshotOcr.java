package com.example.videobrowseassistant;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.util.concurrent.atomic.AtomicBoolean;

/** On-device Chinese OCR for a screenshot the user explicitly requested. Never uploads the image. */
final class ScreenshotOcr {
    interface Callback {
        void onResult(String text, String error);
    }

    private ScreenshotOcr() {
    }

    static void recognize(byte[] jpeg, Callback callback) {
        if (callback == null) {
            return;
        }
        if (jpeg == null || jpeg.length == 0 || jpeg.length > PageProbeState.MAX_SCREENSHOT_BYTES) {
            callback.onResult("", "截图数据无效。");
            return;
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bitmap == null) {
            callback.onResult("", "无法解码截图。");
            return;
        }
        TextRecognizer recognizer = TextRecognition.getClient(
                new ChineseTextRecognizerOptions.Builder().build());
        AtomicBoolean delivered = new AtomicBoolean(false);
        try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener(result -> {
                        String text = InteractionSession.normalize(result.getText(),
                                InteractionSession.MAX_CONTEXT_CHARS);
                        if (delivered.compareAndSet(false, true)) {
                            callback.onResult(text, text.length() < 8 ? "未识别到足够的页面文字。" : "");
                        }
                    })
                    .addOnFailureListener(error -> {
                        if (delivered.compareAndSet(false, true)) {
                            callback.onResult("", "本地文字识别失败。");
                        }
                    })
                    .addOnCompleteListener(task -> {
                        recognizer.close();
                        bitmap.recycle();
                    });
        } catch (RuntimeException unavailable) {
            recognizer.close();
            bitmap.recycle();
            if (delivered.compareAndSet(false, true)) {
                callback.onResult("", "本地文字识别暂不可用。");
            }
        }
    }
}
