package com.malmostosa

import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Bundle
import com.malmostosa.ocr.Ocr
import java.io.File

/**
 * Debug builds only. Started over adb (tools/shot_check.sh): runs ML Kit on every image in the app's files/shots folder and writes <image>.ocr.json next to it
 * (lines with boxes, plus timing). Push images with adb, run, pull the json back: the layout rules are then
 * checked on the PC (ShotCheck) against the export. Nothing here is committed with the images.
 */
class OcrDumpActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Thread { runCatching { dump() }.onFailure { android.util.Log.e("OcrDump", "failed", it) }; android.util.Log.i("OcrDump", "done"); finish() }.start()
    }

    private fun dump() {
        val ctx = this
        val dir = File(ctx.getExternalFilesDir(null), "shots")
        val images = dir.listFiles { f -> f.extension.lowercase() in setOf("png", "jpg", "jpeg") }.orEmpty().sortedBy { it.name }
        Ocr.lines(BitmapFactory.decodeFile(images.firstOrNull()?.path ?: return))   // warm-up: model load
        for (img in images) {
            val bmp = BitmapFactory.decodeFile(img.path)
            val t0 = System.nanoTime()
            val lines = Ocr.lines(bmp)
            val ms = (System.nanoTime() - t0) / 1_000_000
            fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
            val json = lines.joinToString(",\n", "{\"width\":${bmp.width},\"height\":${bmp.height},\"ms\":$ms,\"lines\":[\n", "]}") {
                "{\"text\":${q(it.text)},\"l\":${it.l},\"t\":${it.t},\"r\":${it.r},\"b\":${it.b}}"
            }
            File(dir, img.name + ".ocr.json").writeText(json)
        }
    }
}
