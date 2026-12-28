package com.malmostosa

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.malmostosa.core.ExportData
import com.malmostosa.core.ExportParser
import com.malmostosa.core.Gender
import com.malmostosa.core.Merge
import com.malmostosa.core.Profile
import com.malmostosa.core.Sex
import com.malmostosa.core.Shot
import com.malmostosa.core.ShotImport
import com.malmostosa.core.Stats
import com.malmostosa.core.Store
import com.malmostosa.core.StyleProfile
import com.malmostosa.ocr.Ocr
import com.malmostosa.ui.Accent
import com.malmostosa.ui.ThemeChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId

/** Screenshots shared to the app: reading them, then a preview to confirm. */
sealed interface ShotState {
    data class Reading(val done: Int, val total: Int) : ShotState
    data class Preview(val plan: ShotImport.Plan, val pages: List<Shot.Page>) : ShotState
    data class Failed(val message: String) : ShotState
}

/** Everything the screens show, computed once per import. */
data class Loaded(
    val demo: Boolean,
    val data: ExportData,
    val contacts: List<Stats.Contact>,
    val lastTs: Map<String, Long>,
    val analytics: Stats.Analytics,
    val gender: Map<String, Gender.Guess>,
    val malmostose: List<Stats.Malmostosa>,
    val changes: Merge.FollowChanges?,   // between the last two follower snapshots
    val style: StyleProfile,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = app.getSharedPreferences("malmostosa", Context.MODE_PRIVATE)
    private val store = Store(File(app.filesDir, "data"))
    // the on-device model was dropped (replies come from Gemini): a file left by older versions is removed
    private val oldModel = File(app.filesDir, "model.litertlm")
    private val zone get() = ZoneId.systemDefault()

    val loaded = MutableStateFlow<Loaded?>(null)
    val importing = MutableStateFlow<String?>(null)        // progress text while importing
    val importError = MutableStateFlow<String?>(null)
    val theme = MutableStateFlow(ThemeChoice.valueOf(prefs.getString("theme", "DARK")!!))
    val accent = MutableStateFlow(runCatching { Accent.valueOf(prefs.getString("accent", Accent.FUCHSIA.name)!!) }.getOrDefault(Accent.FUCHSIA))
    val onboarded = MutableStateFlow(prefs.getBoolean("onboarded", false))
    /** Who uses the app and who they write to; before this setting existed the app was a boy reading girls. */
    val profile = MutableStateFlow(Profile(
        Sex.valueOf(prefs.getString("me", Sex.M.name)!!), Sex.valueOf(prefs.getString("them", Sex.F.name)!!)))
    /** Contact to open in Rispondi (from Analytics › Lasciate in sospeso). */
    val focusContact = MutableStateFlow<String?>(null)
    private val _shared = MutableStateFlow<String?>(null)
    val shared = _shared.asStateFlow()

    /** Chats set by hand: id -> counts in analytics. The rest follow the gender guess. */
    val labels = MutableStateFlow(
        (prefs.getStringSet("label_on", emptySet())!!.associateWith { true }) +
            (prefs.getStringSet("label_off", emptySet())!!.associateWith { false }),
    )
    val onlyMarked = MutableStateFlow(prefs.getBoolean("only_marked", false))
    /** Analytics on the counted chats only; null while computing or when the filter is off. */
    val markedAnalytics = MutableStateFlow<Stats.Analytics?>(null)
    private var markedJob: Job? = null


    init {
        viewModelScope.launch(Dispatchers.IO) {
            val real = runCatching { store.load() }.getOrNull()
            loaded.value = compute(real ?: demoData(), demo = real == null)
        }
        if (oldModel.exists()) oldModel.delete()
        viewModelScope.launch(Dispatchers.IO) { com.malmostosa.notify.InboxStore.load(app) }
        viewModelScope.launch { loaded.collect { refreshMarked() } }
    }

    fun counted(l: Loaded, id: String) = labels.value[id] ?: (l.gender[id]?.guess == profile.value.genderKey)

    /** Changing who you read changes which chats count, the words and the red flags: everything is recomputed. */
    fun setProfile(p: Profile) {
        if (p == profile.value) return
        profile.value = p
        prefs.edit().putString("me", p.me.name).putString("them", p.them.name).apply()
        val l = loaded.value ?: return
        viewModelScope.launch(Dispatchers.Default) { loaded.value = compute(l.data, l.demo) }
    }

    /** null = back to the automatic guess. */
    fun setLabel(id: String, counts: Boolean?) {
        labels.update { if (counts == null) it - id else it + (id to counts) }
        prefs.edit()
            .putStringSet("label_on", labels.value.filterValues { it }.keys)
            .putStringSet("label_off", labels.value.filterValues { !it }.keys)
            .apply()
        refreshMarked()
    }

    /** A screenshot-only chat became the export's chat: its link and label go with it (the export's own choice wins). */
    private fun moveChoices(moved: Map<String, String>) {
        fun <V> Map<String, V>.moved() = entries.associate { (k, v) -> (moved[k] ?: k) to v }.let { m -> m + filterKeys { it !in moved } }
        labels.value = labels.value.moved()
        manualLinks.value = manualLinks.value.moved()
        prefs.edit()
            .putStringSet("label_on", labels.value.filterValues { it }.keys)
            .putStringSet("label_off", labels.value.filterValues { !it }.keys)
            .putStringSet("links", manualLinks.value.map { (k, v) -> "$k\t$v" }.toSet())
            .apply()
    }

    fun setOnlyMarked(on: Boolean) {
        onlyMarked.value = on
        prefs.edit().putBoolean("only_marked", on).apply()
        refreshMarked()
    }

    /** chat id -> username chosen by hand or read from a screenshot ("" = none of these). Stays on this phone. */
    val manualLinks = MutableStateFlow(
        prefs.getStringSet("links", emptySet())!!.mapNotNull { e -> e.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap(),
    )
    /** chat id -> Instagram username: automatic matches plus the ones set by hand or by screenshots. */
    val links = MutableStateFlow<Map<String, String>>(emptyMap())

    private fun refreshLinks() {
        val l = loaded.value ?: return
        links.value = (com.malmostosa.core.Links.automatic(l.data, l.data.chats.map { it.id }) + manualLinks.value).filterValues { it.isNotEmpty() }
    }

    /** null = back to automatic; "" = this chat has none of the accounts. */
    fun setLink(id: String, username: String?) {
        manualLinks.update { if (username == null) it - id else it + (id to username) }
        prefs.edit().putStringSet("links", manualLinks.value.map { (k, v) -> "$k\t$v" }.toSet()).apply()
        refreshLinks()
    }

    /** Preciosa / misteriosa / malmostosa on the chats that count; recomputed when the data or the choices change. */
    val verdicts = MutableStateFlow<List<com.malmostosa.core.Verdicts.Verdict>?>(null)
    private var verdictJob: Job? = null
    /** "Falla innamorarla": the steps of falling for someone, with the owner's lines that worked. */
    val phases = MutableStateFlow<com.malmostosa.core.Phases.Result?>(null)
    /** From the chats that count to the ones that went well, step by step (Analytics). */
    val girlsFunnel = MutableStateFlow<List<com.malmostosa.core.GirlsFunnel.Step>?>(null)

    /** How many years back from the end of the export the analytics, the steps and the funnel count; null = all. */
    val period = MutableStateFlow(prefs.getInt("period", com.malmostosa.core.Phases.YEARS).takeIf { it > 0 })

    fun setPeriod(years: Int?) {
        if (years == period.value) return
        period.value = years
        prefs.edit().putInt("period", years ?: 0).apply()
        val l = loaded.value ?: return
        viewModelScope.launch(Dispatchers.Default) { loaded.value = compute(l.data, l.demo) }
    }

    private fun sinceOf(end: Long) = period.value?.let { end - it * 365L * 86_400_000L }

    /** Only the messages (and likes) inside the period; chats left empty drop out. */
    private fun windowed(d: ExportData, end: Long): ExportData {
        val since = sinceOf(end) ?: return d
        return d.copy(chats = d.chats.mapNotNull { c ->
            c.messages.filter { it.ts >= since }.takeIf { it.isNotEmpty() }?.let { ms -> c.copy(messages = ms, likes = c.likes.filter { it >= since }) }
        })
    }
    /** A sentence picked in "Falla innamorarla" to start from in Rispondi. */
    val draftRequest = MutableStateFlow<String?>(null)

    private fun refreshVerdicts() {
        verdictJob?.cancel()
        val l = loaded.value ?: return
        verdictJob = viewModelScope.launch(Dispatchers.Default) {
            val ids = l.data.chats.filter { counted(l, it.id) }.map { it.id }.toSet()
            val end = Stats.exportEnd(l.data, System.currentTimeMillis())
            val v = com.malmostosa.core.Verdicts.compute(l.data, ids, end, profile.value)
            verdicts.value = v
            phases.value = com.malmostosa.core.Phases.compute(l.data, ids, v, end, profile.value, period.value)
            girlsFunnel.value = com.malmostosa.core.GirlsFunnel.compute(l.data, ids, sinceOf(end), profile.value)
        }
    }

    private fun refreshMarked() {
        refreshVerdicts()
        refreshLinks()
        markedJob?.cancel()
        markedAnalytics.value = null
        val l = loaded.value ?: return
        if (!onlyMarked.value) return
        markedJob = viewModelScope.launch(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            val keep = l.data.chats.filter { counted(l, it.id) }
            val end = Stats.exportEnd(l.data, now)
            markedAnalytics.value = Stats.analytics(windowed(l.data.copy(chats = keep), end), zone, now, end, profile.value)
        }
    }

    private fun demoData(): ExportData = ExportParser.Builder().apply {
        ctx.assets.open("demo_export.zip").use { ExportParser.readZip(it, ::add) }
    }.build()

    private fun compute(d: ExportData, demo: Boolean): Loaded {
        val now = System.currentTimeMillis()
        val end = Stats.exportEnd(d, now)
        return Loaded(
            demo = demo, data = d,
            contacts = Stats.contacts(d, now, end),
            lastTs = d.chats.associate { c -> c.id to c.messages.last().ts },
            analytics = Stats.analytics(windowed(d, end), zone, now, end, profile.value),
            gender = d.chats.associate { it.id to Gender.guess(it) },
            malmostose = Stats.malmostose(d, now),
            changes = Merge.changes(d),
            style = StyleProfile.of(d),
        )
    }

    fun setAccent(a: Accent) { accent.value = a; prefs.edit().putString("accent", a.name).apply() }
    fun setTheme(t: ThemeChoice) { theme.value = t; prefs.edit().putString("theme", t.name).apply() }
    fun finishOnboarding() { onboarded.value = true; prefs.edit().putBoolean("onboarded", true).apply() }
    fun onShared(text: String) { _shared.value = text }
    /** DMs read from Instagram's notifications (see IgListener). */
    val inbox = com.malmostosa.notify.InboxStore.list
    fun clearInbox() = com.malmostosa.notify.InboxStore.clear(ctx)
    fun consumeShared() { _shared.value = null }

    // ---------------- import ----------------

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        importError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val b = ExportParser.Builder()
                var files = 0
                uris.forEachIndexed { i, uri ->
                    importing.value = "Leggo lo zip ${i + 1} di ${uris.size}…"
                    ctx.contentResolver.openInputStream(uri)!!.use { input ->
                        ExportParser.readZip(input) { path, text ->
                            b.add(path, text)
                            files++
                            if (files % 20 == 0) importing.value = "Zip ${i + 1} di ${uris.size}: $files file letti…"
                        }
                    }
                }
                importing.value = "Unisco allo storico…"
                // merged into what is already on the phone: a later export can cover just the last month
                val raw = b.raw()
                val names = uris.map { u -> nameAndSize(u) }
                val res = Merge.merge(store.load(), raw, names, System.currentTimeMillis())
                val d = res.data
                importing.value = "Calcolo le statistiche…"
                store.save(d)
                if (res.moved.isNotEmpty()) withContext(Dispatchers.Main) { moveChoices(res.moved) }
                loaded.value = compute(d, demo = false)
            } catch (e: Exception) {
                importError.value = e.message ?: "Import non riuscito"
            } finally {
                importing.value = null
            }
        }
    }

    private fun nameAndSize(uri: Uri): String =
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) "${it.getString(0)}:${it.getLong(1)}" else null
        } ?: uri.lastPathSegment.orEmpty()

    // ---------------- screenshots ----------------

    val shots = MutableStateFlow<ShotState?>(null)

    /** Reads shared screenshots on the phone (ML Kit, no network) and prepares a preview. Nothing is saved yet. */
    fun readShots(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val pages = uris.mapIndexed { i, uri ->
                    shots.value = ShotState.Reading(i, uris.size)
                    val bmp = ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) }
                        ?: error("Non riesco ad aprire l'immagine ${i + 1}")
                    try {
                        Shot.read(Ocr.lines(bmp), bmp.width, bmp.height, Ocr.pixels(bmp), shotDate(uri))
                    } finally { bmp.recycle() }
                }
                if (pages.none { !it.swiped && it.messages.isNotEmpty() }) error("Non ho trovato messaggi: è uno screenshot di una chat di Instagram?")
                val chats = loaded.value?.takeIf { !it.demo }?.data?.chats.orEmpty()
                shots.value = ShotState.Preview(ShotImport.plan(pages, chats), pages)
            } catch (e: Exception) {
                shots.value = ShotState.Failed(e.message ?: "Lettura non riuscita")
            }
        }
    }

    /** Same screenshots, another chat (picked by hand in the preview); null = a new chat. */
    fun reassignShots(chatId: String?) {
        val p = shots.value as? ShotState.Preview ?: return
        val chats = loaded.value?.takeIf { !it.demo }?.data?.chats.orEmpty()
        val chat = chatId?.let { id -> chats.firstOrNull { it.id == id } }
        shots.value = p.copy(plan = if (chat != null) ShotImport.plan(p.pages, chats, chat)
            else ShotImport.plan(p.pages, emptyList()).copy(chat = null))
    }

    fun applyShots() {
        val p = shots.value as? ShotState.Preview ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val base = store.load()
            if (base == null) { shots.value = ShotState.Failed("Importa prima il tuo export: gli screenshot si aggiungono alle chat che hai già."); return@launch }
            val d = ShotImport.apply(base, p.plan, zone, System.currentTimeMillis())
            store.save(d)
            // the screenshot's header names the account: that links this chat to it
            val handle = p.plan.handle
            val chatId = p.plan.chat?.id ?: d.chats.firstOrNull { it.id == "shot:$handle" }?.id
            if (handle != null && chatId != null) withContext(Dispatchers.Main) { setLink(chatId, com.malmostosa.core.Links.fromScreenshot(d, handle)) }
            loaded.value = compute(d, demo = false)
            shots.value = null
            // in Rispondi: this chat, and her last messages at the bottom of the screenshot in "Ti ha scritto"
            val hers = p.plan.items.map { it.msg }.takeLastWhile { !it.mine }.filter { it.kind == Shot.Kind.TEXT }.joinToString("\n") { it.text }
            withContext(Dispatchers.Main) { if (chatId != null) focusContact.value = chatId; if (hers.isNotBlank()) _shared.value = hers }
        }
    }

    fun closeShots() { shots.value = null }

    /** The day the screenshot was taken: from the gallery, else from the file name, else today. */
    private fun shotDate(uri: Uri): java.time.LocalDate {
        val ms = runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
            }
        }.getOrNull()
        if (ms != null && ms > 0) return java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val name = runCatching { nameAndSize(uri) }.getOrDefault("")
        Regex("(20\\d\\d)-?(\\d\\d)-?(\\d\\d)").find(name)?.destructured?.let { (y, m, d) ->
            runCatching { return java.time.LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }
        }
        return java.time.LocalDate.now(zone)
    }

    // ---------------- encrypted copy ----------------

    /** Progress or result of saving / restoring a copy, shown in Settings. */
    val backupState = MutableStateFlow<String?>(null)
    private val CHOICE_KEYS = listOf("label_on", "label_off", "links")

    fun saveBackup(uri: Uri, password: CharArray) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                backupState.value = "Cifro la copia…"
                val archive = store.rawBytes() ?: error("Non c'è niente da salvare: importa prima un export.")
                val choices = CHOICE_KEYS.associateWith { prefs.getStringSet(it, emptySet())!! }
                val bytes = com.malmostosa.core.Backup.seal(com.malmostosa.core.Backup.Content(archive, choices), password)
                ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
                backupState.value = "Copia salvata (${bytes.size / 1024} KB). Tieni a mente la password: senza non si apre."
            } catch (e: Exception) {
                backupState.value = e.message ?: "Copia non riuscita"
            } finally { password.fill(' ') }
        }
    }

    fun restoreBackup(uri: Uri, password: CharArray) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                backupState.value = "Apro la copia…"
                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                val c = com.malmostosa.core.Backup.open(bytes, password)
                val d = store.restoreBytes(c.archive)
                prefs.edit().apply { CHOICE_KEYS.forEach { k -> putStringSet(k, c.choices[k].orEmpty()) } }.apply()
                withContext(Dispatchers.Main) {
                    labels.value = (prefs.getStringSet("label_on", emptySet())!!.associateWith { true }) +
                        (prefs.getStringSet("label_off", emptySet())!!.associateWith { false })
                    manualLinks.value = prefs.getStringSet("links", emptySet())!!.mapNotNull { e -> e.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
                }
                loaded.value = compute(d, demo = false)
                backupState.value = "Copia ripristinata: ${d.chats.size} chat."
            } catch (e: Exception) {
                backupState.value = e.message ?: "Ripristino non riuscito"
            } finally { password.fill(' ') }
        }
    }

    // ---------------- privacy ----------------

    fun wipeAll() {
        store.wipe()
        com.malmostosa.notify.InboxStore.clear(ctx)
        labels.value = emptyMap()
        manualLinks.value = emptyMap()
        prefs.edit().remove("label_on").remove("label_off").remove("links").apply()
        viewModelScope.launch(Dispatchers.IO) { loaded.value = compute(demoData(), demo = true) }
    }

}
