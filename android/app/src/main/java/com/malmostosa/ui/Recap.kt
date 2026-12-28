package com.malmostosa.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.malmostosa.R
import com.malmostosa.core.Profile
import com.malmostosa.core.Sex
import java.io.File
import java.time.LocalDate

/**
 * The shareable recap of "Sei un Malamente?": a 1080x1920 story drawn on the phone (no network), on a black or white
 * ground, previewed in the app, then handed to the share sheet. It points back to Malmostosa three ways: the wordmark,
 * a QR code to the site and the address in words; the link also goes to the clipboard, for Instagram's link sticker.
 * Only the owner's own counts and label go in it: no names, no messages.
 */
object Recap {
    const val SITE = "https://davide-santaniello-eng.github.io/Malmostosa/"
    private const val SITE_SHORT = "davide-santaniello-eng.github.io/Malmostosa"

    data class Data(val label: String, val mal: Int, val mis: Int, val pre: Int, val why: List<String>, val next: String?, val progress: Float)

    private const val W = 1080; private const val H = 1920

    private class Look(val bg: Int, val surface: Int, val ink: Int, val ink2: Int, val pink: Int, val band: Int, val onBand: Int, val track: Int)
    private val DARK = Look(Color.parseColor("#090909"), Color.parseColor("#1B181A"), Color.parseColor("#F3EEF0"), Color.parseColor("#A79DA2"),
        Color.parseColor("#FF2E88"), Color.parseColor("#E8106E"), Color.parseColor("#090909"), Color.parseColor("#2A2629"))
    private val LIGHT = Look(Color.parseColor("#F7F3F5"), Color.WHITE, Color.parseColor("#161214"), Color.parseColor("#675C62"),
        Color.parseColor("#C4095B"), Color.parseColor("#E8106E"), Color.parseColor("#090909"), Color.parseColor("#E4D9DF"))

    /** Saves the picture, copies the site's link and opens the share sheet (Instagram: story, then the link sticker). */
    fun share(ctx: Context, bmp: Bitmap) {
        val dir = File(ctx.cacheDir, "recap").apply { mkdirs() }
        val file = File(dir, "malmostosa-recap.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Malmostosa", SITE))
        Toast.makeText(ctx, "Link copiato: nella storia incollalo con lo sticker Link", Toast.LENGTH_LONG).show()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "Misurati anche tu con Malmostosa: $SITE")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Condividi il recap").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * The recap's two phrases for the level reached: the line under the bar and the question in the band to whoever
     * sees the story. The top (malamente or malmostosa) is the goal, so the tone goes from apologetic to proud.
     */
    internal fun lines(p: Profile, d: Data): Pair<String, String> {
        val boy = p.me == Sex.M
        return when (d.label) {
            "malmostosa" -> (if (boy) "♪ \u201CBello e impossibile\u201D." else "♪ \u201CBella stronza\u201D, una vera spezzacuori.") to
                "Riesci a fare peggio di me?"
            "misteriosa" -> (if (boy) "Gli occhi, chico. Non mentono mai." else "Metà angelo, metà visualizzato.") to
                "E tu quanto sei ${if (boy) "malamente" else "malmostosa"}?"
            else -> (if (boy) "♪ \u201CSarà perché ti amo\u201D: e manco vi siete visti." else "Wifey material: non prenderla per sottona.") to
                "Scommetti che sei più ${p.myLabel("malmostosa")} di me?"
        }
    }

    /** "scrivi poco" said by the owner about themself: "scrivo poco". */
    internal fun firstPerson(reason: String) = reason
        .replace("scrivi", "scrivo").replace("chiudi tu", "chiudo io").replace("rispondi", "rispondo")

    fun draw(ctx: Context, p: Profile, d: Data, light: Boolean = false): Bitmap {
        val k = if (light) LIGHT else DARK
        val paint = ResourcesCompat.getFont(ctx, R.font.rubik_wet_paint) ?: Typeface.DEFAULT_BOLD
        val brush = ResourcesCompat.getFont(ctx, R.font.nanum_brush_script) ?: Typeface.DEFAULT
        val base = ResourcesCompat.getFont(ctx, R.font.montserrat) ?: Typeface.DEFAULT
        // Montserrat is a variable font: its weight is set on the paint, not by Typeface.create
        val text = base; val bold = base
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(k.bg)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)

        fun tp(face: Typeface, size: Float, color: Int, weight: Int = 500) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face; textSize = size; this.color = color
            if (face === base) fontVariationSettings = "'wght' $weight"
        }
        fun block(s: String, x: Float, y: Float, p: TextPaint, width: Int = W - 160): Float {
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.05f).build()
            cv.save(); cv.translate(x, y); l.draw(cv); cv.restore()
            return y + l.height
        }

        // the rhinestone wordmark, always on its own dark ground (as in the app's header)
        BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_strass)?.let { logo ->
            val lw = 520f; val lh = lw * logo.height / logo.width
            if (light) { fill.color = Color.parseColor("#090909"); cv.drawRoundRect(RectF(60f, 84f, 100f + lw, 124f + lh), 28f, 28f, fill) }
            cv.drawBitmap(logo, null, RectF(80f, 104f, 80f + lw, 104f + lh), Paint(Paint.FILTER_BITMAP_FLAG))
            logo.recycle()
        }
        block("IL MIO MALMOSTOMETRO · ${LocalDate.now().year}", 80f, 270f, tp(bold, 34f, k.pink, 700).apply { letterSpacing = 0.12f })

        // the owner's own mascot, big, on the right
        val boy = p.me == Sex.M
        val g = MascotPaths
        // the face follows the level, as in the app: malamente in shades, misterioso, precioso; she sulks, smiles or glows
        val (shape, lines) = when {
            boy && d.label == "malmostosa" -> g.malamenteFill to (g.malamenteBody + g.malamente)
            boy && d.label == "misteriosa" -> g.malamenteFill to (g.malamenteBody + g.boyMystery)
            boy -> g.malamenteFill to (g.malamenteBody + g.boyPrecioso)
            d.label == "malmostosa" -> g.fill to (g.body + g.grumpy)
            d.label == "misteriosa" -> g.fill to (g.body + g.smile)
            else -> g.preciosaFill to (g.preciosaBody + g.preciosa)
        }
        val s = 460f / MascotPaths.HEIGHT
        val m = Matrix().apply { setScale(s, s); postTranslate(W - MascotPaths.WIDTH * s - 40f, 330f) }
        val knock = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.bg; style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.pink; style = Paint.Style.STROKE; strokeWidth = 12f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        shape.forEach { cv.drawPath(PathParser.createPathFromPathData(it).apply { transform(m) }, knock) }
        lines.forEach { cv.drawPath(PathParser.createPathFromPathData(it).apply { transform(m) }, stroke) }

        // the verdict and how far to the top
        block("Con ${p.t("le", "i")} ${p.girls}:", 80f, 420f, tp(text, 66f, k.ink), 470)
        // the label on one line: the size comes down until it fits ("Malamente" is wider than "Preciosa")
        val label = p.myLabel(d.label).replaceFirstChar { it.uppercase() }
        val big = tp(paint, 168f, k.pink)
        while (big.measureText(label) > W - 150f && big.textSize > 90f) big.textSize -= 4f
        var y = block(label, 74f, 790f + (168f - big.textSize) * 0.7f, big, W - 120)
        y = block("${p.myLabel("malmostosa")} al ${Math.round(d.progress * 100)}%", 80f, y - 10f, tp(brush, 88f, k.ink))
        y += 16f
        fill.color = k.track; cv.drawRoundRect(80f, y, W - 80f, y + 30f, 15f, 15f, fill)
        fill.color = k.pink; cv.drawRoundRect(80f, y, 80f + (W - 160f) * d.progress.coerceIn(0.04f, 1f), y + 30f, 15f, 15f, fill)
        y += 64f

        // the line under the bar, by level: ironic, in the first person
        val secret = lines(p, d).first
        y = block(secret, 80f, y, tp(text, 40f, k.ink)) + 40f

        // three cards: the chats per level
        val cw = (W - 160f - 2 * 24f) / 3
        listOf(d.mal to p.myLabel("malmostosa"), d.mis to p.myLabel("misteriosa"), d.pre to p.myLabel("preciosa")).forEachIndexed { i, (n, name) ->
            val x = 80f + i * (cw + 24f)
            fill.color = k.surface; cv.drawRoundRect(x, y, x + cw, y + 190f, 28f, 28f, fill)
            cv.drawText("$n", x + 30f, y + 104f, tp(paint, 92f, k.pink))
            cv.drawText("chat da", x + 30f, y + 140f, tp(text, 28f, k.ink2))
            cv.drawText(name, x + 30f, y + 172f, tp(bold, 28f, k.ink, 700))
        }

        // the way back to Malmostosa: a band with the QR code to the site and the address in words
        val top = H - 350f
        fill.color = k.band; cv.drawRoundRect(60f, top, W - 60f, H - 70f, 40f, 40f, fill)
        val q = 210f; val qx = 100f; val qy = top + 30f
        fill.color = Color.WHITE; cv.drawRoundRect(qx - 10f, qy - 10f, qx + q + 10f, qy + q + 10f, 18f, 18f, fill)
        val bits = QRCodeWriter().encode(SITE, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
        val cell = q / bits.width
        fill.color = Color.parseColor("#090909")
        for (yy in 0 until bits.height) for (xx in 0 until bits.width) if (bits[xx, yy]) cv.drawRect(qx + xx * cell, qy + yy * cell, qx + (xx + 1) * cell + 0.5f, qy + (yy + 1) * cell + 0.5f, fill)
        val tx = qx + q + 50f; val tw = (W - 100f - tx).toInt()
        var ty = block(lines(p, d).second, tx, top + 28f, tp(bold, 42f, k.onBand, 700), tw)
        ty = block("Inquadra il codice e scoprilo con Malmostosa.", tx, ty + 8f, tp(text, 28f, k.onBand), tw)
        block(SITE_SHORT, tx, ty + 12f, tp(bold, 22f, k.onBand, 700), tw)
        return bmp
    }
}
