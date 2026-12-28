package com.malmostosa.ocr

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.malmostosa.core.Shot

/** On-device OCR (ML Kit, model bundled in the APK). Call off the main thread. */
object Ocr {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    fun lines(bitmap: Bitmap): List<Shot.Line> {
        val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        return text.textBlocks.flatMap { b -> b.lines }.mapNotNull { l ->
            val r = l.boundingBox ?: return@mapNotNull null
            Shot.Line(l.text, r.left, r.top, r.right, r.bottom)
        }
    }

    fun pixels(bitmap: Bitmap) = Shot.Pixels { x, y ->
        if (x in 0 until bitmap.width && y in 0 until bitmap.height) bitmap.getPixel(x, y) else 0
    }
}
