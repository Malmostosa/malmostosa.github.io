package com.malmostosa.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import com.malmostosa.R
import com.malmostosa.core.Profile
import com.malmostosa.core.Sex
import java.io.File

/**
 * The shareable recap of "Sei un Malamente?": a 1080x1920 story drawn on the phone (no network), saved in the app's
 * cache and handed to the share sheet, where the owner picks Instagram (story or post) or anything else.
 * Only the owner's own counts and label go in it: no names, no messages.
 */
object Recap {
    data class Data(val label: String, val mal: Int, val mis: Int, val pre: Int, val why: List<String>, val next: String?, val progress: Float)

    private const val W = 1080; private const val H = 1920

    fun share(ctx: Context, p: Profile, d: Data) {
        val bmp = draw(ctx, p, d)
        val dir = File(ctx.cacheDir, "recap").apply { mkdirs() }
        val file = File(dir, "malmostosa-recap.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Condividi il recap").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun draw(ctx: Context, p: Profile, d: Data): Bitmap {
        val pink = Color.parseColor("#FF2E88"); val ink = Color.parseColor("#F3EEF0"); val ink2 = Color.parseColor("#A79DA2")
        val bg = Color.parseColor("#090909")
        val paint = ResourcesCompat.getFont(ctx, R.font.rubik_wet_paint) ?: Typeface.DEFAULT_BOLD
        val brush = ResourcesCompat.getFont(ctx, R.font.nanum_brush_script) ?: Typeface.DEFAULT
        val text = Typeface.create(ResourcesCompat.getFont(ctx, R.font.montserrat) ?: Typeface.DEFAULT, 500, false)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(bg)

        fun tp(face: Typeface, size: Float, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; this.color = color }
        fun block(s: String, x: Float, y: Float, p: TextPaint, width: Int = W - 160): Float {
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.08f).build()
            cv.save(); cv.translate(x, y); l.draw(cv); cv.restore()
            return y + l.height
        }

        // the rhinestone wordmark, as on the app's header
        android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_strass)?.let { logo ->
            val lw = 620f; val lh = lw * logo.height / logo.width
            cv.drawBitmap(logo, null, android.graphics.RectF(80f, 110f, 80f + lw, 110f + lh), Paint(Paint.FILTER_BITMAP_FLAG))
            logo.recycle()
        }

        // the mascot: the owner's own figure, arms crossed (girl) or grumpy (boy)
        val boy = p.me == Sex.M
        val g = MascotPaths
        val (fill, lines) = if (boy) g.malamenteFill to (g.malamenteBody + g.malamente) else g.fill to (g.body + g.grumpy)
        val s = 500f / MascotPaths.HEIGHT
        val m = Matrix().apply { setScale(s, s); postTranslate(W - MascotPaths.WIDTH * s - 60f, 330f) }
        val knock = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg; style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pink; style = Paint.Style.STROKE; strokeWidth = 11f * s / 0.65f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fill.forEach { cv.drawPath(PathParser.createPathFromPathData(it).apply { transform(m) }, knock) }
        lines.forEach { cv.drawPath(PathParser.createPathFromPathData(it).apply { transform(m) }, stroke) }

        // the verdict
        block("Con ${p.t("le", "i")} ${p.girls}\nsono", 80f, 560f, tp(text, 62f, ink), 520)
        var y = block(p.myLabel(d.label).replaceFirstChar { it.uppercase() }, 76f, 820f, tp(paint, 150f, pink), W - 120)

        y += 20f
        val rows = listOf(p.myLabel("malmostosa") to d.mal, p.myLabel("misteriosa") to d.mis, p.myLabel("preciosa") to d.pre)
        val num = tp(paint, 96f, pink); val lab = tp(brush, 72f, ink)
        rows.forEach { (name, n) ->
            cv.drawText("$n", 80f, y + 90f, num)
            cv.drawText("chat da $name", 80f + num.measureText("$n") + 28f, y + 84f, lab)
            y += 104f
        }

        y += 10f
        if (d.why.isNotEmpty()) y = block("Quando sono ${p.myLabel("malmostosa")}: ${d.why.joinToString(", ") { it.replace("scrivi", "scrivo").replace("chiudi", "chiudo").replace("rispondi", "rispondo") }}.", 80f, y, tp(text, 44f, ink))

        // the bar to the next level
        y += 40f
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2629") }
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pink }
        cv.drawRoundRect(80f, y, W - 80f, y + 34f, 17f, 17f, track)
        cv.drawRoundRect(80f, y, 80f + (W - 160f) * d.progress.coerceIn(0.04f, 1f), y + 34f, 17f, 17f, bar)
        y = block(d.next?.let { "${Math.round(d.progress * 100)}% verso ${p.myLabel(it)}" } ?: "Livello massimo raggiunto", 80f, y + 54f, tp(text, 40f, ink2))

        block("Misurato sulle mie chat di Instagram, sul telefono, con Malmostosa.", 80f, H - 130f, tp(text, 34f, ink2))
        return bmp
    }
}
