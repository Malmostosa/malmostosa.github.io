package com.malmostosa.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------- mascot ----------------

enum class Mood { GRUMPY, THINKING, SMILE, PRECIOSA, MALAMENTE }

private object MascotGeometry {
    private fun parse(ds: List<String>) = ds.map { PathParser().parsePathString(it).toPath() }
    val fill = parse(MascotPaths.fill)
    val body = parse(MascotPaths.body)
    val grumpy = parse(MascotPaths.grumpy)
    val smile = parse(MascotPaths.smile)
    val preciosaFill = parse(MascotPaths.preciosaFill)
    val preciosaBody = parse(MascotPaths.preciosaBody)
    val preciosa = parse(MascotPaths.preciosa)
    val malamenteFill = parse(MascotPaths.malamenteFill)
    val malamenteBody = parse(MascotPaths.malamenteBody)
    val malamente = parse(MascotPaths.malamente)
    val boyMystery = parse(MascotPaths.boyMystery)
    val boyPrecioso = parse(MascotPaths.boyPrecioso)
    private fun lengths(ps: List<Path>) = ps.map { p -> PathMeasure().apply { setPath(p, false) }.length }
    val bodyLengths = lengths(body)
    val malamenteLengths = lengths(malamenteBody)
}

/**
 * The embroidered girl with crossed arms, as a line drawing. A filled silhouette in [knock]
 * sits under the lines so she covers what she leans on, like a sticker.
 * While THINKING her lines redraw themselves; SMILE swaps in the happy face.
 */
@Composable
fun Mascot(mood: Mood, modifier: Modifier = Modifier, knock: Color = LocalMalm.current.bg, strokeWidth: Float = 10f) {
    val c = LocalMalm.current
    val p = LocalProfile.current
    // MALAMENTE is the owner judged, the other moods are the people they write to: each is drawn as a boy or a girl.
    val boy = if (mood == Mood.MALAMENTE) p.me == com.malmostosa.core.Sex.M else p.them == com.malmostosa.core.Sex.M
    val face = if (mood == Mood.MALAMENTE) Mood.GRUMPY else mood
    val phase by rememberInfiniteTransition(label = "redraw").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "phase",
    )
    Canvas(modifier.aspectRatio(MascotPaths.WIDTH / MascotPaths.HEIGHT)) {
        val s = size.width / MascotPaths.WIDTH
        scale(s, s, pivot = Offset.Zero) {
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val g = MascotGeometry
            if (!boy && face == Mood.PRECIOSA) {
                // the girl who passed the test: open pose holding a heart, winking
                g.preciosaFill.forEach { drawPath(it, knock) }
                (g.preciosaBody + g.preciosa).forEach { drawPath(it, c.pinkInk, style = stroke) }
                return@scale
            }
            // the boy: curly, at his phone; the heart on the screen is whole unless he is malamente
            val fill = if (boy) g.malamenteFill else g.fill
            val body = if (boy) g.malamenteBody else g.body
            val lengths = if (boy) g.malamenteLengths else g.bodyLengths
            val faceLines = when {
                boy && face == Mood.PRECIOSA -> g.boyPrecioso
                boy && (face == Mood.SMILE || face == Mood.THINKING) -> g.boyMystery
                boy -> g.malamente
                face == Mood.SMILE -> g.smile
                else -> g.grumpy
            }
            fill.forEach { drawPath(it, knock) }
            body.forEachIndexed { i, p ->
                if (face == Mood.THINKING) {
                    // dash grows and shrinks along each line: the drawing "draws itself"
                    val len = lengths[i]
                    val t = if (phase < 0.5f) phase * 2 else (1 - phase) * 2
                    val on = len * (0.35f + 0.65f * (1 - t))
                    drawPath(p, c.pinkInk, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(on.coerceAtLeast(1f), (len - on).coerceAtLeast(1f)), 0f)))
                } else drawPath(p, c.pinkInk, style = stroke)
            }
            faceLines.forEach { drawPath(it, c.pinkInk, style = stroke) }
        }
    }
}

// ---------------- wordmark: rhinestone lettering ----------------

/** Two offset dot grids read as set crystals, not an LED grid (same as the web wordmark). */
@Composable
private fun rhinestoneBrush(): ShaderBrush {
    val c = LocalMalm.current
    return remember(c) {
        val cell = 12
        val bmp = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun stone(x: Float, y: Float) {
            paint.color = c.pink.toArgb(); cv.drawCircle(x, y, 2.6f, paint)
            paint.color = c.pinkInk.toArgb(); cv.drawCircle(x - 0.4f, y - 0.4f, 1.8f, paint)
            paint.color = c.stoneHi.toArgb(); cv.drawCircle(x - 0.9f, y - 0.9f, 0.8f, paint)
        }
        stone(3f, 3f); stone(9f, 9f)
        ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

@Composable
fun Wordmark(modifier: Modifier = Modifier, size: Int = 34) {
    val c = LocalMalm.current
    Box(modifier) {
        Text("sei♥", style = TextStyle(fontFamily = Fonts.script, fontSize = (size * 0.66).sp, color = c.pinkInk),
            modifier = Modifier.rotate(-8f).padding(start = 2.dp))
        Text("MALMOSTOSA", modifier = Modifier.padding(top = (size * 0.62).dp),
            style = TextStyle(fontFamily = Fonts.paint, fontSize = size.sp, brush = rhinestoneBrush(), letterSpacing = (-0.3).sp))
    }
}

// ---------------- controls ----------------

/** The pink pill with paint dripping from its bottom edge. */
@Composable
fun PaintButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalMalm.current
    val fill = if (enabled) c.pink else c.pink.copy(alpha = 0.55f)
    Box {
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(fill)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = Space.s6, vertical = Space.s4),
        ) { Text(text, style = Type.label.copy(fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = c.onPink)) }
        // drips hang below the pill's bottom edge (a Canvas is not clipped to its bounds)
        Canvas(Modifier.matchParentSize()) {
            val maxLen = 20.dp.toPx()
            val r = 4.5.dp.toPx()
            listOf(0.2f to 0.45f, 0.34f to 0.85f, 0.5f to 0.3f, 0.66f to 1f, 0.8f to 0.55f).forEach { (x, l) ->
                val cx = size.width * x
                val len = maxLen * l
                drawRect(fill, topLeft = Offset(cx - r, size.height - 8f), size = androidx.compose.ui.geometry.Size(r * 2, len + 8f))
                drawCircle(fill, r, Offset(cx, size.height + len))
            }
        }
    }
}

@Composable
fun LineButton(text: String, modifier: Modifier = Modifier, active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalMalm.current
    Box(
        modifier.clip(RoundedCornerShape(50)).border(1.dp, if (active) c.pink else c.line, RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.s3, vertical = Space.s2),
    ) { Text(text, style = Type.label.copy(fontSize = 12.5.sp, color = if (active) c.pinkInk else c.ink)) }
}

/** "prima: @giulia.rx, Giulia R." when the chat had another username or name in an earlier export; null otherwise. */
fun aliasText(chat: com.malmostosa.core.Chat?): String? {
    chat ?: return null
    val old = chat.aliases.flatMap { a -> listOfNotNull(if (a.handle != chat.handle) "@${a.handle}" else null, if (a.name != chat.name) a.name else null) }.distinct()
    return if (old.isEmpty()) null else "prima: ${old.joinToString(", ")}"
}

@Composable
fun Avatar(name: String, size: Dp = 40.dp) {
    val c = LocalMalm.current
    // whole characters, not UTF-16 halves; stylised letters (𝓖) folded to plain ones
    val initials = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC).split(Regex("\\s+")).filter { it.isNotEmpty() }
        .take(2).joinToString("") { String(Character.toChars(it.codePointAt(0))).uppercase() }
    Box(
        Modifier.size(size).clip(CircleShape).background(c.pinkSoft).border(1.5.dp, c.pink, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(initials, style = Type.label.copy(fontSize = (size.value * 0.33).sp, color = c.pinkInk)) }
}

@Composable
fun SearchField(value: String, placeholder: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalMalm.current
    BasicTextField(
        value, onChange, singleLine = true,
        textStyle = Type.body.copy(color = c.ink), cursorBrush = SolidColor(c.pinkInk),
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(50)).padding(horizontal = Space.s4, vertical = Space.s3),
        decorationBox = { inner ->
            Box { if (value.isEmpty()) Text(placeholder, style = Type.body.copy(color = c.ink2)); inner() }
        },
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val c = LocalMalm.current
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(c.line, Offset.Zero, Offset(size.width, 0f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
    }
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun HGap(w: Dp) = Spacer(Modifier.width(w))
