package com.malmostosa

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.util.Log
import com.malmostosa.core.ExportParser
import com.malmostosa.core.Merge
import java.io.File

/**
 * Debug builds only. Started over adb: imports the zips in files/probe the way the app does and logs native and
 * Java memory per step (tag ImportProbe), to find what grows on the phone.
 */
class ImportProbeActivity : Activity() {
    private fun mem() = "nativo ${Debug.getNativeHeapAllocatedSize() / 1_000_000} MB, java ${(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1_000_000} MB"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Thread {
            try {
                val dir = File(getExternalFilesDir(null), "probe")
                val b = ExportParser.Builder()
                Log.i("ImportProbe", "inizio: ${mem()}")
                for (z in dir.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedBy { it.name }) {
                    var n = 0
                    z.inputStream().use { input ->
                        ExportParser.readZip(input) { path, text ->
                            b.add(path, text); n++
                            if (n % 100 == 0 || text.length > 5_000_000) Log.i("ImportProbe", "${z.name} #$n ${path.substringAfterLast('/')} (${text.length / 1000} k): ${mem()}")
                        }
                    }
                    Log.i("ImportProbe", "fine ${z.name}: $n file, ${mem()}")
                }
                val d = Merge.merge(null, b.raw(), listOf("probe"), System.currentTimeMillis()).data
                Log.i("ImportProbe", "merge: ${d.chats.size} chat, ${mem()}")
            } catch (t: Throwable) {
                Log.e("ImportProbe", "errore", t)
            }
            Log.i("ImportProbe", "done")
            finish()
        }.start()
    }
}
