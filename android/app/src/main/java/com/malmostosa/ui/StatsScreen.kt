package com.malmostosa.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.AppViewModel
import com.malmostosa.Loaded
import com.malmostosa.core.RedFlags
import com.malmostosa.core.Stats
import com.malmostosa.core.Verdicts
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private val nf = NumberFormat.getIntegerInstance(Locale.ITALY)
private fun n(x: Number) = nf.format(x)
private fun pct(p: Double?) = if (p == null) "—" else "${(p * 100).roundToInt()}%"
private fun minutes(m: Long?) = when { m == null -> "—"; m < 1 -> "<1 min"; m < 60 -> "$m min"; m < 1440 -> "${(m / 60.0).roundToInt()} h"; else -> "${(m / 1440.0).roundToInt()} g" }
private val MESI = "gen feb mar apr mag giu lug ago set ott nov dic".split(" ")
private fun monthShort(ym: String) = "${MESI[ym.substring(5).toInt() - 1]} ${ym.substring(2, 4)}"
private val GIORNI = listOf("Lun", "Mar", "Mer", "Gio", "Ven", "Sab", "Dom")

@Composable
fun StatsScreen(vm: AppViewModel, l: Loaded, onOpenContact: () -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val only by vm.onlyMarked.collectAsState()
    val marked by vm.markedAnalytics.collectAsState()
    val labels by vm.labels.collectAsState()
    var whoOpen by rememberSaveable { mutableStateOf(false) }
    val countedN = remember(l, labels) { l.data.chats.count { vm.counted(l, it.id) } }
    val shown = if (only) marked else l.analytics
    val links by vm.links.collectAsState()
    val chosen by vm.manualLinks.collectAsState()
    var linkingId by rememberSaveable { mutableStateOf<String?>(null) }
    linkingId?.let { id ->
        l.data.chats.firstOrNull { it.id == id }?.let { ch ->
            LinkPicker(l.data, ch, links[id], onPick = { vm.setLink(id, it); linkingId = null }, onBack = { linkingId = null })
            return
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.s4)) {
        if (l.demo) { DemoBanner(); Gap(Space.s4) }
        val a = shown ?: l.analytics
        Box(Modifier.fillMaxWidth()) {
            ScreenTitle("Le tue chat", when {
                shown == null -> "Calcolo…"
                a.rangeFrom == null -> if (only) "Nessuna chat segnata: scegline qualcuna da \"Scegli chi conta\"." else "Nessuna chat privata nell'export."
                else -> "${if (only) "Solo le chat segnate" else "Chat private"}, da ${a.rangeFrom} a ${a.rangeTo}"
            })
            // she sits on the line above the numbers, arms crossed, judging
            Mascot(Mood.GRUMPY, Modifier.align(Alignment.BottomEnd).width(84.dp).offset(y = 44.dp).rotate(-5f), strokeWidth = 13f)
        }
        Facts(a)
        Gap(Space.s4)
        val period by vm.period.collectAsState()
        ScopeBar(only, countedN, whoOpen, period, onScope = vm::setOnlyMarked, onWho = { whoOpen = !whoOpen }, onPeriod = vm::setPeriod)
        Gap(Space.s4)
        if (whoOpen) {
            Panel("Chi conta nelle analytics", note = "Sono accese le chat che sembrano con ${pf.t("una ragazza", "un ragazzo")}, stimate da come scrivete (\"sono ${pf.t("stanca", "stanco")}\", \"sei ${pf.t("seria", "serio")}\") o dal nome. Spegni ${pf.t("amiche", "amici")} e parenti, accendi chi manca.") {
                WhoList(vm, l, labels)
            }
            Gap(Space.s4)
        }
        Panel("Messaggi al mese", legend = true) { MonthlyChart(a.monthly) }
        Gap(Space.s4)
        Panel("Quando scrivi", note = "I tuoi messaggi per giorno e ora") { Heatmap(a.heatmap) }
        Gap(Space.s4)
        Panel("Quando ti rispondono prima", note = "Quanto ci mettono a risponderti quando riapri tu una chat, per giorno e ora del tuo messaggio. Più intenso = più veloce") { SpeedGrid(a.replySpeed) }
        Gap(Space.s4)
        val girlsFunnel by vm.girlsFunnel.collectAsState()
        Panel("Dalla chat all'appuntamento", note = "Le chat che contano (${pf.girls} e quelle segnate da te) e quante passano ogni passo, fino a quelle andate bene. La percentuale è su quelle rimaste al passo prima.") {
            GirlsFunnelChart(girlsFunnel)
        }
        Gap(Space.s4)
        Panel("Chi ti cerca", note = "Risposte alle tue storie e reazioni ai tuoi messaggi negli ultimi 12 mesi, cose che fanno senza che tu chieda. Un like dopo cui nessuno scrive per 6 ore chiude il discorso: non conta come interesse, lo vedi a parte. In cima chi ne ha fatti di più negli ultimi 3 mesi.") {
            InterestList(a.interest, a.interestCount)
        }
        Gap(Space.s4)
        Panel("Con chi parli di più", legend = true, legendThem = "Loro") { TopContacts(a.topContacts) }
        Gap(Space.s4)
        Panel("Lasciate in sospeso", note = "L'ultimo messaggio è tuo e nessuno ha risposto") {
            if (a.pending.isEmpty()) Text("Nessuna chat lasciata a metà.", style = Type.small.copy(color = c.ink2))
            a.pending.forEachIndexed { i, p ->
                if (i > 0) Hairline()
                Row(Modifier.padding(vertical = Space.s3), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.name); HGap(Space.s3)
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = Type.label.copy(color = c.ink))
                        Text("Il tuo ultimo messaggio: ${p.since}", style = Type.small.copy(color = c.ink2))
                    }
                    LineButton("Rispondi") { vm.focusContact.value = p.id; onOpenContact() }
                }
            }
            if (a.pendingCount > a.pending.size) Text("e altre ${a.pendingCount - a.pending.size}", style = Type.small.copy(color = c.ink2))
        }
        Gap(Space.s4)
        val verdicts by vm.verdicts.collectAsState()
        Panel(pf.myTitle, note = "Il tuo lato di ogni chat, con la stessa formula ${pf.t("delle ragazze", "dei ragazzi")}: quanto scrivi, quanto porti avanti la conversazione, chi chiude, monosillabi, risposte alle sue storie. Stesse soglie: ${pf.myLabel("preciosa")}, ${pf.myLabel("misteriosa")} o ${pf.myLabel("malmostosa")}.") {
            MalamentePanel(verdicts.orEmpty()) { vm.focusContact.value = it; onOpenContact() }
        }
        Gap(Space.s4)
        Panel("Red flag", note = redFlagNote(pf)) {
            RedFlagList(a.redFlags) { vm.focusContact.value = it; onOpenContact() }
        }
        Gap(Space.s4)
        // chats that count but aren't tied to an Instagram account yet ("" = you said: none of these)
        val unlinked = remember(l, labels, links, chosen) {
            l.data.chats.filter { vm.counted(l, it.id) && it.id !in links && it.id !in chosen }.sortedByDescending { it.messages.size }
        }
        Panel("Chat senza profilo", note = "Chat che contano, ma l'export non dice a quale account Instagram corrispondono. Collegale per vedere chi ti segue, chi hai perso e cosa fa fuori dalla chat.") {
            UnlinkedList(l, unlinked) { linkingId = it }
        }
        Gap(Space.s7)
    }
}

private val PERIODS = listOf(1 to "1 anno", 3 to "3 anni", 5 to "5 anni", null to "Tutto")

@Composable
private fun ScopeBar(only: Boolean, countedN: Int, whoOpen: Boolean, period: Int?, onScope: (Boolean) -> Unit, onWho: () -> Unit, onPeriod: (Int?) -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(Space.s1), horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
            listOf(false to "Tutte le chat", true to "Solo segnate · $countedN").forEach { (v, label) ->
                val on = v == only
                Text(label, style = Type.label.copy(color = if (on) c.onPink else c.ink2), textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (on) c.pink else c.surface2)
                        .clickable(role = Role.RadioButton) { onScope(v) }.padding(vertical = Space.s3))
            }
        }
        // who counts, and over how long: the period also sets the steps of "Falla innamorarla" and the funnel
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalAlignment = Alignment.CenterVertically) {
            LineButton(if (whoOpen) "Chiudi" else "Scegli chi conta", active = whoOpen, onClick = onWho)
            HGap(Space.s2)
            PERIODS.forEach { (y, label) -> LineButton(label, active = y == period) { onPeriod(y) } }
        }
    }
}

private val GENDER = mapOf("f" to "ragazza", "m" to "ragazzo")
private val SOURCE = mapOf("messaggi" to "dai messaggi", "nome" to "dal nome")

@Composable
private fun WhoList(vm: AppViewModel, l: Loaded, labels: Map<String, Boolean>) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    // undecided chats first, the ones with most messages on top: those are the ones to check by hand
    val list = remember(l) { l.contacts.sortedWith(compareBy<Stats.Contact>({ l.gender[it.id]?.guess != null }, { -it.messages })) }
    val unsure = list.count { l.gender[it.id]?.guess == null && it.id !in labels }
    if (unsure > 0) { Text("${n(unsure)} da controllare, in cima.", style = Type.small.copy(color = c.ink2)); Gap(Space.s2) }
    list.forEachIndexed { i, ct ->
        if (i > 0) Hairline()
        val g = l.gender[ct.id]
        val manual = ct.id in labels
        val on = labels[ct.id] ?: (g?.guess == pf.genderKey)
        Row(Modifier.padding(vertical = Space.s2), verticalAlignment = Alignment.CenterVertically) {
            Avatar(ct.name, size = 36.dp); HGap(Space.s3)
            Column(Modifier.weight(1f)) {
                Text(ct.name, style = Type.label.copy(color = c.ink), maxLines = 1)
                aliasText(l.data.chats.firstOrNull { it.id == ct.id })?.let {
                    Text(it, style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                }
                Text((g?.guess?.let { "${GENDER[it]} ${SOURCE[g.source]}" } ?: "non so") + if (manual) " · a mano" else "",
                    style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
                if (manual) Text("torna alla stima", style = Type.small.copy(fontSize = 12.5.sp, color = c.pinkInk, fontWeight = FontWeight.Bold),
                    modifier = Modifier.clickable(role = Role.Button) { vm.setLabel(ct.id, null) }.padding(vertical = 2.dp))
            }
            Switch(
                checked = on, onCheckedChange = { vm.setLabel(ct.id, it) },
                modifier = Modifier.semantics { contentDescription = "Conta ${ct.name} nelle analytics" },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = c.onPink, checkedTrackColor = c.pink, checkedBorderColor = c.pink,
                    uncheckedThumbColor = c.ink2, uncheckedTrackColor = c.surface2, uncheckedBorderColor = c.line,
                ),
            )
        }
    }
}

@Composable
private fun Facts(a: Stats.Analytics) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val items = listOf(
        n(a.messages) to "messaggi in ${a.contacts} chat. Il ${pct(if (a.messages > 0) a.sent.toDouble() / a.messages else null)} li hai scritti tu.",
        pct(a.startedByMe) to "delle conversazioni le inizi tu, dopo almeno 6 ore di silenzio.",
        minutes(a.replyMinutesMe) to "è il tuo tempo di risposta tipico. Gli altri ci mettono ${minutes(a.replyMinutesThem)}.",
        n(a.sharesSent) to "reel e post che hai mandato. Ne hai ricevuti ${n(a.sharesReceived)}.",
    )
    Column {
        Hairline()
        items.chunked(2).forEachIndexed { r, row ->
            if (r > 0) Hairline()
            Row(Modifier.fillMaxWidth()) {
                row.forEachIndexed { i, (num, text) ->
                    Column(Modifier.weight(1f).padding(start = if (i == 1) Space.s3 else 0.dp, end = Space.s3, top = Space.s4, bottom = Space.s4)) {
                        Text(num, style = Type.paint.copy(fontSize = 30.sp, color = c.pinkInk))
                        Gap(Space.s1)
                        Text(text, style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
                    }
                }
            }
        }
        Hairline()
    }
}

@Composable
private fun Panel(title: String, note: String? = null, legend: Boolean = false, legendThem: String = "Gli altri", content: @Composable () -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).border(1.dp, c.line, RoundedCornerShape(16.dp)).padding(Space.s4),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Type.h3.copy(color = c.ink), modifier = Modifier.weight(1f))
            if (legend) {
                LegendKey(c.seriesMe, "Tu"); HGap(Space.s3); LegendKey(c.seriesThem, legendThem)
            }
        }
        if (note != null) { Gap(2.dp); Text(note, style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2)) }
        Gap(Space.s4)
        content()
    }
}

@Composable
private fun LegendKey(color: androidx.compose.ui.graphics.Color, label: String) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(color))
        HGap(Space.s2)
        Text(label, style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
    }
}

private fun niceMax(v: Int): Int {
    if (v <= 0) return 1
    val p = 10.0.pow(floor(log10(v.toDouble())))
    return listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * p }.first { it >= v }.toInt()
}

@Composable
private fun MonthlyChart(rows: List<Stats.Month>) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    if (rows.size < 2) { Text("Servono almeno due mesi di messaggi.", style = Type.small.copy(color = c.ink2)); return }
    val tm = rememberTextMeasurer()
    var sel by remember(rows) { mutableStateOf<Int?>(null) }
    val label = "Messaggi al mese da ${monthShort(rows.first().month)} a ${monthShort(rows.last().month)}"
    val axis = Type.tiny.copy(fontSize = 10.sp, color = c.ink2)
    val max = niceMax(rows.maxOf { maxOf(it.sent, it.received) })
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(200.dp).semantics { contentDescription = label }
                .pointerInput(rows) {
                    fun pick(x: Float) { val l = 40.dp.toPx(); val r = size.width - 36.dp.toPx(); sel = (((x - l) / (r - l)) * (rows.size - 1)).roundToInt().coerceIn(0, rows.size - 1) }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(rows) { detectDragGestures(onDragEnd = {}) { ch, _ -> val l = 40.dp.toPx(); val r = size.width - 36.dp.toPx(); sel = (((ch.position.x - l) / (r - l)) * (rows.size - 1)).roundToInt().coerceIn(0, rows.size - 1) } },
        ) {
            val l = 40.dp.toPx(); val r = size.width - 36.dp.toPx(); val t = 8.dp.toPx(); val b = size.height - 22.dp.toPx()
            fun x(i: Int) = l + i * (r - l) / (rows.size - 1)
            fun y(v: Int) = t + (b - t) * (1 - v.toFloat() / max)
            listOf(0, max / 2, max).forEach { v ->
                drawLine(c.line, Offset(l, y(v)), Offset(r, y(v)), 1f)
                val m = tm.measure(n(v), axis)
                drawText(m, topLeft = Offset(l - 6.dp.toPx() - m.size.width, y(v) - m.size.height / 2))
            }
            val step = ceil(rows.size / ((r - l) / 56.dp.toPx())).toInt().coerceAtLeast(1)
            rows.forEachIndexed { i, row ->
                if (i == rows.lastIndex || (i % step == 0 && rows.lastIndex - i >= step)) {
                    val m = tm.measure(monthShort(row.month), axis)
                    drawText(m, topLeft = Offset((x(i) - m.size.width / 2).coerceIn(0f, size.width - m.size.width), b + 6.dp.toPx()))
                }
            }
            fun line(sel: (Stats.Month) -> Int) = Path().apply { rows.forEachIndexed { i, row -> if (i == 0) moveTo(x(i), y(sel(row))) else lineTo(x(i), y(sel(row))) } }
            val me = line { it.sent }
            val area = Path().apply { addPath(me); lineTo(x(rows.lastIndex), y(0)); lineTo(x(0), y(0)); close() }
            drawPath(area, c.seriesMe.copy(alpha = 0.12f))
            drawPath(line { it.received }, c.seriesThem, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(me, c.seriesMe, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            // direct labels at the line ends, kept apart
            val last = rows.last()
            var yMe = y(last.sent); var yThem = y(last.received)
            if (kotlin.math.abs(yMe - yThem) < 14.dp.toPx()) { val mid = (yMe + yThem) / 2; val up = last.sent >= last.received; yMe = mid + if (up) -7.dp.toPx() else 7.dp.toPx(); yThem = mid + if (up) 7.dp.toPx() else -7.dp.toPx() }
            val lab = Type.tiny.copy(fontSize = 10.sp, color = c.ink, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            tm.measure("Tu", lab).let { drawText(it, topLeft = Offset(r + 6.dp.toPx(), yMe - it.size.height / 2)) }
            tm.measure("Altri", lab).let { drawText(it, topLeft = Offset(r + 6.dp.toPx(), yThem - it.size.height / 2)) }
            sel?.let { i ->
                drawLine(c.ink2, Offset(x(i), t), Offset(x(i), b), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                drawCircle(c.surface, 6.dp.toPx(), Offset(x(i), y(rows[i].received))); drawCircle(c.seriesThem, 4.5.dp.toPx(), Offset(x(i), y(rows[i].received)))
                drawCircle(c.surface, 6.dp.toPx(), Offset(x(i), y(rows[i].sent))); drawCircle(c.seriesMe, 4.5.dp.toPx(), Offset(x(i), y(rows[i].sent)))
            }
        }
        val s = sel
        Text(
            if (s == null) "Tocca il grafico per vedere i valori di un mese." else "${monthShort(rows[s].month)}: tu ${n(rows[s].sent)} · altri ${n(rows[s].received)}",
            style = Type.small.copy(color = if (s == null) c.ink2 else c.ink),
        )
    }
}

@Composable
private fun Heatmap(heat: List<IntArray>) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val tm = rememberTextMeasurer()
    val axis = Type.tiny.copy(fontSize = 10.sp, color = c.ink2)
    var sel by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val max = heat.maxOf { it.max() }.coerceAtLeast(1)
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = "Mappa dei tuoi messaggi per giorno della settimana e ora" }
                .pointerInput(heat) {
                    detectTapGestures { p ->
                        val lw = 30.dp.toPx(); val th = 16.dp.toPx()
                        val cw = (size.width - lw) / 24; val ch = (size.height - th) / 7
                        val h = ((p.x - lw) / cw).toInt(); val d = ((p.y - th) / ch).toInt()
                        sel = if (h in 0..23 && d in 0..6) d to h else null
                    }
                },
        ) {
            val lw = 30.dp.toPx(); val th = 16.dp.toPx()
            val cw = (size.width - lw) / 24; val ch = (size.height - th) / 7
            listOf(0, 6, 12, 18).forEach { h -> drawText(tm.measure("$h:00", axis), topLeft = Offset(lw + h * cw, 0f)) }
            GIORNI.forEachIndexed { d, g -> val m = tm.measure(g, axis); drawText(m, topLeft = Offset(0f, th + d * ch + (ch - m.size.height) / 2)) }
            heat.forEachIndexed { d, row ->
                row.forEachIndexed { h, v ->
                    val lv = if (v == 0) 0 else ceil(v.toDouble() / max * 5).toInt()  // 5 steps, one hue
                    val color = if (lv == 0) c.surface2 else c.pink.copy(alpha = listOf(0f, .18f, .36f, .56f, .78f, 1f)[lv])
                    drawRoundRect(color, Offset(lw + h * cw + 1f, th + d * ch + 1f), Size(cw - 2f, ch - 2f), CornerRadius(3.dp.toPx()))
                    if (sel == d to h) drawRoundRect(c.ink, Offset(lw + h * cw + 1f, th + d * ch + 1f), Size(cw - 2f, ch - 2f), CornerRadius(3.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        val s = sel
        Gap(Space.s2)
        Text(if (s == null) "Tocca un quadrato per il numero esatto." else "${GIORNI[s.first]} alle ${s.second}:00 · ${n(heat[s.first][s.second])} messaggi",
            style = Type.small.copy(color = if (s == null) c.ink2 else c.ink))
    }
}

@Composable
private fun SpeedGrid(rs: Stats.ReplySpeed) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val tm = rememberTextMeasurer()
    val axis = Type.tiny.copy(fontSize = 10.sp, color = c.ink2)
    val slots = rs.median.first().size
    fun range(k: Int) = "${k * Stats.SLOT_H}–${(k + 1) * Stats.SLOT_H}"
    val vals = rs.median.flatMap { it.filterNotNull() }
    val lo = vals.minOrNull() ?: 0L; val hi = vals.maxOrNull() ?: 0L
    fun alpha(v: Long) = if (hi == lo) 1f else 1f - (v - lo).toFloat() / (hi - lo) * 0.82f  // faster = stronger pink
    var sel by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(170.dp).semantics { contentDescription = "Tempo di risposta degli altri per giorno e fascia oraria del tuo messaggio" }
                .pointerInput(rs) {
                    detectTapGestures { p ->
                        val lw = 30.dp.toPx(); val th = 16.dp.toPx()
                        val cw = (size.width - lw) / slots; val ch = (size.height - th) / 7
                        val k = ((p.x - lw) / cw).toInt(); val d = ((p.y - th) / ch).toInt()
                        sel = if (p.x >= lw && k in 0 until slots && d in 0..6) d to k else null
                    }
                },
        ) {
            val lw = 30.dp.toPx(); val th = 16.dp.toPx()
            val cw = (size.width - lw) / slots; val ch = (size.height - th) / 7
            (0 until slots).forEach { k -> val m = tm.measure(range(k), axis); drawText(m, topLeft = Offset(lw + k * cw + (cw - m.size.width) / 2, 0f)) }
            GIORNI.forEachIndexed { d, g -> val m = tm.measure(g, axis); drawText(m, topLeft = Offset(0f, th + d * ch + (ch - m.size.height) / 2)) }
            rs.median.forEachIndexed { d, row ->
                row.forEachIndexed { k, v ->
                    val color = if (v == null) c.surface2 else c.pink.copy(alpha = alpha(v))
                    val o = Offset(lw + k * cw + 1.5f, th + d * ch + 1.5f); val sz = Size(cw - 3f, ch - 3f)
                    drawRoundRect(color, o, sz, CornerRadius(3.dp.toPx()))
                    if (sel == d to k) drawRoundRect(c.ink, o, sz, CornerRadius(3.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        Gap(Space.s2)
        val s = sel
        val text = when {
            s != null -> rs.median[s.first][s.second].let { v ->
                "${GIORNI[s.first]} ${range(s.second)} · " + if (v == null) "troppo poche risposte (${rs.n[s.first][s.second]})" else "rispondono in ${minutes(v)}, ${n(rs.n[s.first][s.second])} risposte"
            }
            rs.best.isEmpty() -> "Servono almeno ${Stats.MIN_REPLIES} risposte in una fascia per dire qualcosa."
            else -> "Ti rispondono più in fretta " + rs.best.joinToString(", ") { "${GIORNI[it.day].lowercase()} ${range(it.slot)} (${minutes(it.median)})" } + "."
        }
        Text(text, style = Type.small.copy(color = if (s == null) c.ink2 else c.ink))
    }
}

@Composable
private fun GirlsFunnelChart(steps: List<com.malmostosa.core.GirlsFunnel.Step>?) {
    val c = LocalMalm.current
    if (steps == null) { Text("Calcolo…", style = Type.small.copy(color = c.ink2)); return }
    val top = steps.firstOrNull()?.n ?: 0
    if (top == 0) { Text("Nessuna chat che conta in questo periodo.", style = Type.small.copy(color = c.ink2)); return }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        steps.forEachIndexed { i, st ->
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(st.label, style = Type.label.copy(color = c.ink), modifier = Modifier.weight(1f), maxLines = 1)
                    Text(n(st.n), style = Type.label.copy(color = c.ink))
                    if (i > 0) { HGap(Space.s2); Text(pct(if (steps[i - 1].n > 0) st.n.toDouble() / steps[i - 1].n else null), style = Type.tiny.copy(color = c.pinkInk)) }
                }
                Gap(Space.s1)
                // a funnel: each bar centred, as wide as its share of the first step
                Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.Center) {
                    val w = st.n.toFloat() / top
                    if (w > 0) Box(Modifier.fillMaxWidth(w).height(14.dp).clip(RoundedCornerShape(4.dp)).background(if (i == steps.lastIndex) c.pink else c.seriesMe))
                    else Box(Modifier.width(2.dp).height(14.dp).background(c.line))
                }
            }
        }
        Text("Proposta e sì li riconosce da parole come usciamo, ci vediamo, il tuo numero, e da un sì entro un giorno: è una stima.",
            style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
    }
}

private val TREND = mapOf("up" to "in crescita", "down" to "in calo", "flat" to "stabile")
private fun plural(k: Int, one: String, many: String) = "${n(k)} ${if (k == 1) one else many}"

@Composable
private fun InterestList(list: List<Stats.Interest>, total: Int) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    if (list.isEmpty()) { Text("Nessuna risposta alle tue storie né reazioni negli ultimi 12 mesi.", style = Type.small.copy(color = c.ink2)); return }
    val max = list.maxOf { it.monthly.max() }.coerceAtLeast(1)
    list.forEachIndexed { i, x ->
        if (i > 0) Hairline()
        Row(Modifier.padding(vertical = Space.s3), verticalAlignment = Alignment.CenterVertically) {
            Avatar(x.name, size = 36.dp); HGap(Space.s3)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(x.name, style = Type.label.copy(color = c.ink), maxLines = 1, modifier = Modifier.weight(1f))
                    Text(TREND[x.trend]!!, style = Type.tiny.copy(color = if (x.trend == "up") c.pinkInk else c.ink2, fontWeight = FontWeight.Bold))
                }
                Text("${plural(x.storyReplies, "risposta alle storie", "risposte alle storie")} · ${plural(x.reactions, "reazione", "reazioni")}" +
                    (if (x.closingLikes > 0) " · ${plural(x.closingLikes, "like che chiude", "like che chiudono")}" else ""),
                    style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
                Text("Da parte tua: ${plural(x.myStoryReplies, "risposta", "risposte")} · ${plural(x.myReactions, "reazione", "reazioni")}",
                    style = Type.tiny.copy(color = c.ink2))
                Gap(Space.s1)
                Canvas(Modifier.width(120.dp).height(18.dp).semantics { contentDescription = "Segnali per mese, ultimi 12 mesi: ${x.monthly.joinToString(", ")}" }) {
                    val w = size.width / x.monthly.size
                    x.monthly.forEachIndexed { k, v ->
                        val h = if (v == 0) 1.dp.toPx() else maxOf(2.dp.toPx(), v.toFloat() / max * size.height)
                        drawRoundRect(if (v == 0) c.line else c.seriesMe, Offset(k * w + 1f, size.height - h), Size(w - 3f, h), CornerRadius(1.dp.toPx()))
                    }
                }
            }
        }
    }
    Gap(Space.s2)
    Text((if (total > list.size) "Le prime ${list.size} di ${n(total)} persone con almeno un segnale. " else "") +
        "\"In crescita\" o \"in calo\": gli ultimi 3 mesi contro i 3 prima.", style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
}

@Composable
private fun TopContacts(list: List<Stats.TopContact>) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val max = list.maxOfOrNull { it.messages }?.coerceAtLeast(1) ?: 1
    var sel by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        list.forEach { t ->
            Column(Modifier.pointerInput(t.id) { detectTapGestures { sel = if (sel == t.id) null else t.id } }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.name, style = Type.label.copy(color = c.ink), maxLines = 1, modifier = Modifier.width(96.dp))
                    Box(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(t.messages.toFloat() / max).height(12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (t.mineShare > 0) Box(Modifier.weight(t.mineShare.toFloat().coerceAtLeast(0.01f)).height(12.dp).clip(RoundedCornerShape(4.dp, 2.dp, 2.dp, 4.dp)).background(c.seriesMe))
                            if (t.mineShare < 1) Box(Modifier.weight((1 - t.mineShare).toFloat().coerceAtLeast(0.01f)).height(12.dp).clip(RoundedCornerShape(2.dp, 4.dp, 4.dp, 2.dp)).background(c.seriesThem))
                        }
                    }
                    Text(n(t.messages), style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2), modifier = Modifier.width(52.dp).padding(start = Space.s2))
                }
                if (sel == t.id) Text("Scrivi tu il ${pct(t.mineShare)} dei messaggi · inizi tu il ${pct(t.startedByMe)} delle conversazioni",
                    style = Type.small.copy(fontSize = 12.5.sp, color = c.ink), modifier = Modifier.padding(start = 96.dp, top = Space.s1))
            }
        }
    }
}

@Composable
private fun RedFlagList(flags: List<RedFlags.Flag>, onOpen: (String) -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    if (flags.isEmpty()) { Text("Nessuna red flag nei suoi messaggi.", style = Type.small.copy(color = c.ink2)); return }
    val zone = java.time.ZoneId.systemDefault()
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = if (all) flags else flags.take(8)
    shown.forEachIndexed { i, f ->
        if (i > 0) Hairline()
        Row(Modifier.padding(vertical = Space.s3), verticalAlignment = Alignment.CenterVertically) {
            Avatar(f.name); HGap(Space.s3)
            Column(Modifier.weight(1f)) {
                Text(f.name, style = Type.label.copy(color = c.ink), maxLines = 1)
                Text("${RedFlags.titles(pf)[f.kind]} · ${if (f.count == 1) "una volta" else "${n(f.count)} volte"} · ultima: ${Stats.monthLabel(f.last, zone)}",
                    style = Type.small.copy(color = c.pinkInk))
                Text("\u201C${f.example}\u201D", style = Type.small.copy(color = c.ink2, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic), maxLines = 2)
            }
            HGap(Space.s2)
            LineButton("Apri") { onOpen(f.id) }
        }
    }
    if (flags.size > 8) { Gap(Space.s2); LineButton(if (all) "Mostra meno" else "Mostra tutte (${n(flags.size)})", onClick = { all = !all }) }
}

@Composable
private fun MalamentePanel(verdicts: List<Verdicts.Verdict>, onOpen: (String) -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val judged = verdicts.filter { it.meLabel != null }
    if (judged.isEmpty()) { Text("Ancora troppo pochi messaggi per giudicarti.", style = Type.small.copy(color = c.ink2)); return }
    val count = judged.groupingBy { it.meLabel!! }.eachCount()
    val mal = count["malmostosa"] ?: 0; val mis = count["misteriosa"] ?: 0; val pre = count["preciosa"] ?: 0
    val overall = com.malmostosa.core.MyLevel.overall(mal, mis, pre)
    val bad = judged.filter { it.meLabel == "malmostosa" }
    // the most common reason across the chats where you are malamente
    val why = bad.flatMap { it.meReasons }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(2).map { it.key }
    val next = com.malmostosa.core.MyLevel.next(mal, mis, pre)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Mascot(Mood.MALAMENTE, Modifier.width(96.dp), knock = c.surface)
        HGap(Space.s4)
        Column(Modifier.weight(1f)) {
            Text("Con ${pf.t("le", "i")} ${pf.girls} sei", style = Type.small.copy(color = c.ink2))
            Text(pf.myLabel(overall).replaceFirstChar { it.uppercase() }, style = Type.title.copy(color = c.pinkInk))
            Text("${pf.myLabel("malmostosa").replaceFirstChar { it.uppercase() }} con ${n(mal)}, ${pf.myLabel("misteriosa")} con ${n(mis)}, ${pf.myLabel("preciosa")} con ${n(pre)}.", style = Type.small.copy(color = c.ink))
            if (why.isNotEmpty()) Text("Quando sei ${pf.myLabel("malmostosa")}: ${why.joinToString(", ")}.", style = Type.small.copy(color = c.ink2))
        }
    }
    // the label you get, and how far you are from the top: malamente (or malmostosa) is the goal here
    val good = judged.filter { it.meLabel != "malmostosa" }.flatMap { it.meReasons }.groupingBy { it }.eachCount()
        .entries.sortedByDescending { it.value }.take(2).map { it.key }
    val top = pf.myLabel("malmostosa")
    Gap(Space.s4)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("La tua etichetta", style = Type.small.copy(color = c.ink2), modifier = Modifier.weight(1f))
        Text(pf.myLabel(overall).replaceFirstChar { it.uppercase() }, style = Type.label.copy(color = c.onPink),
            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.pink).padding(horizontal = Space.s3, vertical = Space.s1))
    }
    Gap(Space.s3)
    Row(verticalAlignment = Alignment.Bottom) {
        Text("Quanto sei ${top}", style = Type.label.copy(color = c.ink), modifier = Modifier.weight(1f))
        Text("${Math.round(next.progress * 100)}%", style = Type.label.copy(color = c.pinkInk))
    }
    Gap(Space.s2)
    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(c.surface2)) {
        Box(Modifier.fillMaxWidth(next.progress.coerceIn(0.03f, 1f)).height(12.dp).clip(RoundedCornerShape(6.dp)).background(c.pink))
    }
    Gap(Space.s2)
    Text(next.label?.let { "Prossima tappa: ${pf.myLabel(it)}. Ti ${if (next.chats == 1) "manca una chat" else "mancano ${n(next.chats)} chat"} da trattare peggio." }
        ?: "Sei ${top} a tutti gli effetti. Missione compiuta.", style = Type.small.copy(color = c.ink2))
    tips(overall, good, pf).forEach { Gap(Space.s1); Text("· $it", style = Type.small.copy(color = c.pinkInk)) }
    Gap(Space.s3)
    var recapOpen by rememberSaveable { mutableStateOf(false) }
    LineButton("Crea il recap") { recapOpen = true }
    if (recapOpen) RecapPreview(Recap.Data(overall, mal, mis, pre, why, next.label, next.progress)) { recapOpen = false }
    if (bad.isEmpty()) return
    Gap(Space.s3)
    Text(pf.i("Con chi sei malmostosa", "${pf.t("Le", "Li")} tratti malamente"), style = Type.label.copy(color = c.ink))
    // the ones that hurt first: she invests and you don't
    val order = mapOf("preciosa" to 0, "misteriosa" to 1, "malmostosa" to 2)
    val list = bad.sortedWith(compareBy<Verdicts.Verdict>({ order[it.label] }, { -it.last }))
    var all by rememberSaveable { mutableStateOf(false) }
    (if (all) list else list.take(6)).forEachIndexed { i, v ->
        if (i > 0) Hairline()
        Row(Modifier.padding(vertical = Space.s3), verticalAlignment = Alignment.CenterVertically) {
            Avatar(v.name); HGap(Space.s3)
            Column(Modifier.weight(1f)) {
                Text(v.name, style = Type.label.copy(color = c.ink), maxLines = 1)
                Text("${pf.lei} è ${pf.label(v.label)}" + (if (v.label == "preciosa") ": ci mette del suo, tu no" else ""),
                    style = Type.small.copy(color = if (v.label == "preciosa") c.pinkInk else c.ink2))
                if (v.meReasons.isNotEmpty()) Text(v.meReasons.joinToString(" · ").replaceFirstChar { it.uppercase() }, style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
            }
            HGap(Space.s2)
            LineButton("Apri") { onOpen(v.id) }
        }
    }
    if (list.size > 6) { Gap(Space.s2); LineButton(if (all) "Mostra meno" else "Mostra ${pf.t("tutte", "tutti")} (${n(list.size)})", onClick = { all = !all }) }
}

/** The recap as it will be shared, black or white, before leaving the app. */
@Composable
private fun RecapPreview(d: Recap.Data, onClose: () -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var light by rememberSaveable { mutableStateOf(false) }
    val bmp = remember(light, d, pf) { Recap.draw(ctx, pf, d, light) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(c.bg).padding(Space.s4), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Il tuo recap", style = Type.h3.copy(color = c.ink), modifier = Modifier.weight(1f))
                LineButton("Chiudi", onClick = onClose)
            }
            Gap(Space.s3)
            Choice(listOf(false to "Sfondo nero", true to "Sfondo bianco"), light) { light = it }
            Gap(Space.s3)
            androidx.compose.foundation.Image(bmp.asImageBitmap(), contentDescription = "Anteprima del recap da condividere",
                modifier = Modifier.weight(1f).aspectRatio(9f / 16f).clip(RoundedCornerShape(16.dp)).border(1.dp, c.line, RoundedCornerShape(16.dp)))
            Gap(Space.s3)
            Text("Condividendo, il link a Malmostosa finisce negli appunti: nella storia incollalo con lo sticker Link.",
                style = Type.small.copy(color = c.ink2), textAlign = TextAlign.Center)
            Gap(Space.s3)
            PaintButton("Condividi") { Recap.share(ctx, bmp) }
        }
    }
}

/** Tips to become more malamente, from what you still do too well. Ironic on purpose: nobody should follow them. */
private fun tips(overall: String, good: List<String>, p: com.malmostosa.core.Profile): List<String> {
    val top = p.myLabel("malmostosa")
    val byHabit = good.mapNotNull { r ->
        when {
            r.startsWith("scrivi tanto") -> "Scrivi troppo. Un vero ${top} risponde «ok» e sparisce per tre giorni."
            r.startsWith("la conversazione la porti avanti tu") -> "Porti avanti tu la conversazione. Smetti di fare domande: che si arrangi."
            r.startsWith("lasci a") -> "Lasci a ${p.lei} l'ultima parola. Chiudi tu, possibilmente con un like."
            r.startsWith("rispondi con frasi vere") -> "Rispondi con frasi intere. Bastano «ahah» e un'emoji a caso."
            r.startsWith("rispondi alle sue storie") -> "Rispondi alle sue storie. Guardale e basta, è più ${top}."
            r.contains("mandi post e reel") -> "Mandi reel. Troppo interesse: rischi di sembrare simpatic${p.i("a", "o")}."
            else -> null
        }
    }
    val general = when (overall) {
        "preciosa" -> "Sei ${p.myLabel("preciosa")}: tutti ti vogliono bene. Inaccettabile."
        "misteriosa" -> "Sei a metà strada: ancora qualche visualizzato senza risposta e ci sei."
        else -> "Sei ${top} doc. Ricorda: è satira, rispondi a chi ti piace."
    }
    return (byHabit + general).take(3)
}

private fun redFlagNote(p: com.malmostosa.core.Profile): String {
    val bro = when {
        p.me == p.them -> null   // between two boys or two girls bro and sis are just how friends talk
        p.me == com.malmostosa.core.Sex.F -> "quando ti chiama bro, fra o sorella"
        else -> "quando ti chiama bro, zio o fra"
    }
    val parts = listOfNotNull(bro, "quando parla ${p.t("del suo ragazzo", "della sua ragazza")}", "quando ti tiene a distanza (\"solo amici\", \"non cerco niente\")")
    // the bro numbers were measured on a boy's chats with girls; elsewhere they are a reasonable list, not checked
    val tail = if (p == com.malmostosa.core.Profile.DEFAULT) " Nelle tue chat bro e fra compaiono più spesso in quelle andate bene: da soli non bastano, guarda il contesto."
        else " Da sole queste parole non bastano: guarda il contesto."
    return "Nei suoi messaggi: " + parts.joinToString(", ") + "." + tail
}

@Composable
private fun UnlinkedList(l: Loaded, chats: List<com.malmostosa.core.Chat>, onLink: (String) -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    var all by rememberSaveable { mutableStateOf(false) }
    if (chats.isEmpty()) { Text("${pf.t("Tutte collegate", "Tutti collegati")}.", style = Type.small.copy(color = c.ink2)); return }
    Text("${chats.size} da collegare", style = Type.label.copy(color = c.pinkInk))
    Gap(Space.s2)
    (if (all) chats else chats.take(8)).forEach { ch ->
        val guess = remember(l.data, ch.id) { com.malmostosa.core.Links.candidates(l.data, ch, 1).firstOrNull() }
        Row(Modifier.fillMaxWidth().padding(vertical = Space.s2), verticalAlignment = Alignment.CenterVertically) {
            Avatar(ch.name, 36.dp); HGap(Space.s3)
            Column(Modifier.weight(1f)) {
                Text(ch.name, style = Type.label.copy(color = c.ink), maxLines = 1)
                Text("${ch.messages.size} messaggi" + (guess?.let { " · forse @$it" } ?: ""), style = Type.tiny.copy(color = c.ink2))
            }
            LineButton("Collega") { onLink(ch.id) }
        }
    }
    if (chats.size > 8) LineButton(if (all) "Mostra meno" else "Mostra tutte (${chats.size})", modifier = Modifier.padding(top = Space.s2)) { all = !all }
}
