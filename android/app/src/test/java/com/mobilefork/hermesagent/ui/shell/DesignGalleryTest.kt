package com.mobilefork.hermesagent.ui.shell

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.mobilefork.hermesagent.approval.ChangeApprovalCenter
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.ConversationStore
import com.mobilefork.hermesagent.data.OnboardingAnswers
import com.mobilefork.hermesagent.data.OnboardingStore
import com.mobilefork.hermesagent.data.StoredConversationMessage
import com.mobilefork.hermesagent.device.HermesHyMemoryBridge
import com.mobilefork.hermesagent.goals.Goal
import com.mobilefork.hermesagent.goals.GoalCategory
import com.mobilefork.hermesagent.goals.GoalStep
import com.mobilefork.hermesagent.goals.GoalStore
import com.mobilefork.hermesagent.island.ChatTurnNews
import com.mobilefork.hermesagent.island.Island
import com.mobilefork.hermesagent.ui.agents.AgentTask
import com.mobilefork.hermesagent.ui.boot.BootUiState
import com.mobilefork.hermesagent.ui.brain.BrainAgentTools
import com.mobilefork.hermesagent.ui.brain.BrainDataStore
import java.io.File
import java.time.LocalDate
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Photographs every page with sample content, light or dark. Runs only when asked for pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class DesignGalleryTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: View
    private val models = ViewModelStore()
    private val app get() = RuntimeEnvironment.getApplication() as Application
    private val dir = System.getenv("HERMES_GALLERY")
    private val dark = System.getenv("HERMES_GALLERY_DARK") == "1"
    private val language = System.getenv("HERMES_GALLERY_LANG") ?: "en"

    @Before fun before() {
        assumeTrue(dir != null)
        Island.reset()
        seed()
    }

    @After fun after() {
        if (dir == null) return
        compose.runOnUiThread { models.clear() }
        ChangeApprovalCenter.pending.value.forEach { ChangeApprovalCenter.reject(it.id) }
        Island.reset()
    }

    private fun seed() {
        AppSettingsStore(app).update {
            (if (dark) it.copy(themeBackgroundHex = "#000000", themeSurfaceHex = "#17171A", themeSurfaceVariantHex = "#2A2A2E")
            else it.copy(themeBackgroundHex = "#FFFFFF", themeSurfaceHex = "#FFFFFF", themeSurfaceVariantHex = "#EBEBED")).copy(languageTag = language)
        }
        OnboardingStore(app).finish(OnboardingAnswers(userName = "Cătălin"), "")
        val chats = ConversationStore(app)
        listOf(
            "Zboruri spre Lisabona" to "Cel mai ieftin zbor direct pleacă joi dimineață.",
            "Rezumatul săptămânii" to "Ai trei întâlniri și două termene.",
            "Rețetă de papanași" to "Ai nevoie de brânză de vaci, ouă și griș.",
            "Buget pentru renovare" to "Totalul estimat este 18.400 lei.",
        ).forEach { (title, reply) ->
            val made = chats.createNewConversation(title)
            val now = System.currentTimeMillis()
            chats.upsertMessages(
                made.sessionId,
                listOf(
                    StoredConversationMessage("u-$title", "user", "Ajută-mă cu: $title", now - 60_000),
                    StoredConversationMessage("a-$title", "assistant", "$reply\n\n- Am comparat trei variante\n- Am păstrat prețurile de azi\n\nVrei să salvez concluziile în librărie?", now - 30_000),
                ),
            )
        }
        // The newest one has what a real answer has: a heading, a table, a list, and a second question.
        chats.listConversationSummaries().first { it.title == "Buget pentru renovare" }.let { newest ->
            val now = System.currentTimeMillis()
            chats.upsertMessages(
                newest.sessionId,
                listOf(
                    StoredConversationMessage("u2", "user", "Împarte bugetul pe camere, te rog", now - 20_000),
                    StoredConversationMessage(
                        "a2", "assistant",
                        "## Costul pe camere\n\nTotalul estimat este **18.400 lei**, cu 10% rezervă.\n\n" +
                            "| Cameră | Materiale | Manoperă |\n|---|---|---|\n| Baie | 4.200 | 3.100 |\n| Bucătărie | 5.600 | 2.400 |\n| Hol | 1.300 | 1.800 |\n\n" +
                            "Aș începe cu baia:\n\n- are cele mai multe lucrări ascunse\n- instalatorul e liber din 12 ianuarie\n\nVrei să pun termenele în calendar?",
                        now - 10_000,
                    ),
                    StoredConversationMessage("u3", "user", "Fă-mi și un script care adună totalul", now - 8_000),
                    StoredConversationMessage(
                        "a3", "assistant",
                        "Scriptul citește `buget.csv` și adună coloana de preț. Am pornit de la [ghidul Python](https://docs.python.org/3/library/csv.html).\n\n" +
                            "```python\nimport csv\n\nwith open(\"buget.csv\") as f:\n    total = sum(float(r[\"pret\"]) for r in csv.DictReader(f))\n\nprint(f\"Total: {total:.0f} lei\")\n```\n\n" +
                            "### Cum îl folosești\n1. Salvează fișierul lângă buget\n2. Rulează `python total.py`",
                        now - 5_000,
                    ),
                ),
            )
        }
        // As real ones are: written over some days, not all at once.
        val hour = 3_600_000L
        val ages = mapOf("Rețetă de papanași" to 3 * hour, "Rezumatul săptămânii" to 27 * hour, "Zboruri spre Lisabona" to 122 * hour)
        val read = ConversationStore::class.java.getDeclaredMethod("readConversations").apply { isAccessible = true }
        val write = ConversationStore::class.java.getDeclaredMethod("writeConversations", List::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        write(chats, (read(chats) as List<com.mobilefork.hermesagent.data.StoredConversation>).map { it.copy(updatedAtEpochMs = it.updatedAtEpochMs - (ages[it.title] ?: 0L)) })
        BrainDataStore.withLibrary(app) { it.clear() }
        BrainDataStore.withCalendar(app) { it.clear() }
        val brain = BrainAgentTools(app)
        listOf("Idei pentru vacanță", "Contract chirie", "Listă de cumpărături", "Notițe de la ședință").forEachIndexed { i, title ->
            brain.library(JSONObject().put("action", "create").put("title", title).put("content", "# $title\n\nPrimul paragraf al notei, cu detalii.\n\n- un punct\n- alt punct").put("tags", JSONArray(listOf(if (i % 2 == 0) "personal" else "muncă"))))
        }
        val today = LocalDate.now()
        listOf(Triple("Ședință cu echipa", "09:30", "10:15"), Triple("Dentist", "13:00", "13:45"), Triple("Alergare în parc", "18:30", "19:15")).forEach { (title, start, end) ->
            brain.calendar(JSONObject().put("action", "create").put("title", title).put("date", today.toString()).put("start_time", start).put("end_time", end).put("location", "București"))
        }
        fun event(vararg what: Pair<String, Any>) = brain.calendar(JSONObject(mapOf("action" to "create", *what)))
        event("title" to "Standup", "date" to today.minusDays(20).toString(), "start_time" to "09:00", "end_time" to "09:15", "repeat" to "weekdays")
        event("title" to "Sală", "date" to today.minusDays(28).plusDays(1).toString(), "start_time" to "18:00", "repeat" to "weekly")
        event("title" to "Lisabona", "date" to today.plusDays(4).toString(), "end_date" to today.plusDays(7).toString(), "category" to "Personal")
        event("title" to "Predare ofertă", "date" to today.plusDays(2).toString(), "start_time" to "13:15", "end_time" to "14:30", "category" to "Urgent", "description" to "Trimite și anexa cu prețuri.")
        event("title" to "Apel furnizor", "date" to today.plusDays(2).toString(), "start_time" to "13:45", "end_time" to "14:45")
        listOf(
            "Preferă răspunsuri scurte, în română.", "Locuiește în București și lucrează de acasă marțea și joia.",
            "Fiica lui se numește Ana și împlinește 7 ani pe 14 martie.", "Folosește Kotlin și Jetpack Compose pentru aplicația Hermes.",
            "Este alergic la arahide.",
        ).forEach { HermesHyMemoryBridge.performActionJson(app, "retain", JSONObject().put("text", it)) }
        repeat(3) { HermesHyMemoryBridge.performActionJson(app, "recall", JSONObject().put("query", "răspunsuri scurte română")) }
        GoalStore.load(app)
        if (GoalStore.goals.value.isEmpty()) {
            GoalStore.add(app, Goal("", GoalCategory.Health, "Alerg 5 km fără pauză", "De trei ori pe săptămână.", today.plusDays(40).toString(), listOf(GoalStep("Cumpăr pantofi", true), GoalStep("Alerg 1 km", true), GoalStep("Alerg 3 km"), GoalStep("Alerg 5 km"))))
            GoalStore.add(app, Goal("", GoalCategory.Finance, "Strâng un fond de urgență", "", today.plusDays(120).toString(), listOf(GoalStep("Deschid un cont separat", true), GoalStep("Pun deoparte 10% lunar"))))
        }
    }

    private fun settle(times: Int = 8) = repeat(times) { Thread.sleep(8); compose.mainClock.advanceTimeBy(150); compose.waitForIdle() }

    private fun until(what: () -> Boolean) {
        repeat(100) { if (what()) return; Thread.sleep(20) }
        error("it did not happen in time")
    }

    private fun open() {
        val owner = object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
            override val viewModelStore = models
            // One page keeps its state across a restart; the rest take only the application.
            private val plain = ViewModelProvider.AndroidViewModelFactory(app)
            override val defaultViewModelProviderFactory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>, extras: androidx.lifecycle.viewmodel.CreationExtras): T =
                    when (modelClass) {
                        com.mobilefork.hermesagent.ui.diagnostics.DiagnosticsExportViewModel::class.java ->
                            com.mobilefork.hermesagent.ui.diagnostics.DiagnosticsExportViewModel(app, androidx.lifecycle.SavedStateHandle()) as T
                        // The token is kept in the phone's own key store, which a test does not have.
                        com.mobilefork.hermesagent.ui.settings.LocalModelDownloadsViewModel::class.java ->
                            com.mobilefork.hermesagent.ui.settings.LocalModelDownloadsViewModel(app, huggingFaceTokenLoader = { "" }) as T
                        else -> plain.create(modelClass, extras)
                    }
            }
            override val defaultViewModelCreationExtras = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app) }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides owner,
                LocalWindowInfo provides object : WindowInfo { override val isWindowFocused = true },
            ) { AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false) }
        }
        settle()
        insets()
    }

    private fun insets(keyboard: Int = 0) {
        val d = view.resources.displayMetrics.density
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view.rootView,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (36 * d).toInt(), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (24 * d).toInt()))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (keyboard * d).toInt())).build(),
            )
        }
        settle()
    }

    /** The page, then every sheet or dialog over it. */
    private fun shot(name: String) {
        fun save(node: androidx.compose.ui.test.SemanticsNodeInteraction, file: String) = runCatching {
            val image = node.captureToImage().asAndroidBitmap()
            File(dir!!, "$file.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }.onFailure { println("GALLERY no picture of $file: ${it.message?.take(120)}") }
        save(compose.onAllNodes(isRoot())[0], name)
        val dialogs = compose.onAllNodes(SemanticsMatcher("sheet, dialog or menu") { SemanticsProperties.IsDialog in it.config || SemanticsProperties.IsPopup in it.config })
        repeat(dialogs.fetchSemanticsNodes().size) { save(dialogs[it], "$name~$it") }
    }

    private fun has(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun tap(tag: String): Boolean {
        if (!has(tag)) { println("GALLERY no $tag"); return false }
        runCatching { compose.onAllNodesWithTag(tag).onFirst().performSemanticsAction(SemanticsActions.OnClick) }
            .recoverCatching { compose.onAllNodesWithTag(tag).onFirst().performClick() }
            .onFailure { println("GALLERY cannot tap $tag: ${it.message?.take(120)}") }
        settle()
        return true
    }

    /** Scrolls the page on screen by [dp], as a finger would. */
    private fun scroll(dp: Int) {
        val lists = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
        val nodes = lists.fetchSemanticsNodes()
        val tall = nodes.indices.maxByOrNull { nodes[it].size.height } ?: return
        compose.runOnUiThread { nodes[tall].config[SemanticsActions.ScrollBy].action?.invoke(0f, dp * view.resources.displayMetrics.density) }
        settle()
    }

    private fun back() = tap("HermesShellBack")

    private fun drawer() = tap("HermesChatMenuButton")

    private fun settings(page: String? = null) {
        drawer(); tap("drawer_settings_icon")
        if (page != null) tap(page)
    }

    @Test fun a1Chat() {
        open(); shot("01-chat")
        drawer(); shot("02-meniu")
        tap("toggle_expand_library"); shot("03-meniu-librarie")
        tap("toggle_expand_library"); tap("drawer_search_btn"); shot("03-meniu-cauta")
        compose.onAllNodesWithTag("drawer_search_input").onFirst().performTextInput("re"); settle(); shot("03-meniu-cauta-re")
    }

    @Test fun a2ChatOpen() {
        open(); drawer()
        val id = ConversationStore(app).listConversationSummaries().first().sessionId
        tap("drawer_conversation_$id"); shot("04-chat-deschis")
        scroll(-430); shot("04-chat-mijloc")
        tap("HermesChatPageActions"); shot("05-chat-actiuni")
    }

    /** The icons come from the websites themselves, so this one needs the network. */
    @Test fun a4Sources() {
        val made = ConversationStore(app).createNewConversation("Cel mai bun telefon")
        val now = System.currentTimeMillis()
        fun page(id: Int, url: String, title: String) = StoredConversationMessage("p$id", "tool_result", "brain_browser\n" + JSONObject().put("url", url).put("title", title).put("text", "x".repeat(9_000)).toString().take(8_192), now - 50_000 + id)
        ConversationStore(app).upsertMessages(made.sessionId, listOf(
            StoredConversationMessage("q", "user", "Ce telefon are cea mai bună baterie?", now - 60_000),
            page(1, "https://duckduckgo.com/?q=best+battery+phone", "best battery phone at DuckDuckGo"),
            page(2, "https://www.gsmarena.com/battery-test.php3", "Battery life tests"),
            page(3, "https://www.theverge.com/phones", "The best phones you can buy"),
            page(4, "https://en.wikipedia.org/wiki/Smartphone", "Smartphone"),
            page(5, "https://www.rtings.com/phone", "Phone reviews"),
            page(6, "https://github.com/topics/battery", "Battery topics"),
            StoredConversationMessage("r", "assistant", "Cea mai mare autonomie o are, în testele recente, modelul cu baterie de 6.000 mAh: aproape 17 ore de folosire, potrivit [GSMArena](https://www.gsmarena.com/battery-test.php3). [The Verge](https://www.theverge.com/phones) îl recomandă și ei pentru autonomie.", now),
        ))
        open(); drawer(); tap("drawer_conversation_${made.sessionId}")
        repeat(40) { Thread.sleep(400); settle(2) }
        shot("04-surse-buline"); tap("HermesReplySourceDots"); repeat(20) { Thread.sleep(300); settle(2) }; shot("04-surse-toate")
    }

    @Test fun a3Plus() {
        open(); tap("HermesChatMoreInputActionsButton"); shot("05-plus-mic"); tap("HermesChatQuickMore"); shot("06-plus")
        scroll(500); shot("07-plus-jos")
        tap("HermesChatContextBack")
        if (tap("HermesChatModelRow")) shot("09-plus-model")
        tap("HermesChatContextBack")
        if (tap("HermesChatAgentsRow")) shot("10-plus-agenti")
        tap("HermesChatContextBack")
        if (tap("HermesChatAttachLibraryButton")) shot("10-plus-librarie")
        tap("HermesChatContextBack")
        if (tap("HermesChatQuickActionsRow")) shot("10-plus-rapide")
    }

    @Test fun b1Tabs() {
        open()
        listOf("History" to "11-conversatii", "Kanban" to "12-goals", "Hub" to "13-shortcuts", "Library" to "14-librarie").forEach { (tab, name) ->
            if (tap("HermesNav$tab")) shot(name)
        }
    }

    @Test fun b2Drawer() {
        open()
        drawer(); tap("nav_item_workspaces"); shot("16-proiecte"); back()
        drawer(); tap("nav_item_calendar"); shot("17-calendar"); back()
        drawer(); tap("nav_item_automations"); shot("18-automatizari")
        tap("HermesAutomationsStartRoutine"); shot("19-automatizari-nou"); back()
        listOf("shop.test" to "0 9 * * 1", "Morning briefing" to "0 8 * * *", "Weekly review" to "0 17 * * 5").forEach { (name, time) ->
            com.mobilefork.hermesagent.automations.Automations.saveRoutine(app, com.mobilefork.hermesagent.automations.Routine(id = "", name = name, task = name, schedule = time))
        }
        settle(); shot("18-automatizari-lista")
        tap("HermesAutomationsNew"); shot("18-automatizari-new")
        tap("HermesAutomationsNewShow"); shot("18-teach-browser")
        tap("HermesTeachRecord")
        fun web(v: android.view.View): android.webkit.WebView? = v as? android.webkit.WebView
            ?: (v as? android.view.ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { web(group.getChildAt(it)) } }
        (org.robolectric.Shadows.shadowOf(web(view.rootView)!!).getJavascriptInterface("HermesTeach") as com.mobilefork.hermesagent.ui.teach.TeachBridge).run {
            event("""{"type":"input","selector":"#to","label":"To","value":"ana@example.com"}""")
            event("""{"type":"click","selector":"#send","label":"Send","kind":"button","submits":true}""")
        }
        settle(); shot("18-teach-recording")
        tap("HermesTeachFinish"); settle(); settle(); shot("18-teach-plan")
        tap("HermesTeachOnSchedule"); shot("18-teach-routine")
    }

    @Test fun b3Calendar() {
        val today = LocalDate.now()
        com.mobilefork.hermesagent.calendar.CalendarWeather.keepForTest((0L..15L).associate { today.plusDays(it) to com.mobilefork.hermesagent.calendar.DayWeather(if (it % 3 == 0L) 3 else 1, 7, -1, 5.takeIf { _ -> it == 0L }) })
        open(); drawer(); tap("nav_item_calendar"); shot("17-cal-luna")
        tap("HermesCalendarEvent"); shot("17-cal-eveniment"); sheetAway()
        tap("HermesCalendarView1"); shot("17-cal-saptamana")
        tap("HermesCalendarView2"); tap("HermesCalendarNext"); tap("HermesCalendarNext"); shot("17-cal-zi")
        tap("HermesCalendarView3"); shot("17-cal-agenda")
        tap("HermesCalendarAdd"); shot("17-cal-nou")
        compose.onAllNodesWithTag("HermesEventTitle").onFirst().performTextInput("Dentist tomorrow at 15:00"); settle(); shot("17-cal-nou-scris")
        tap("HermesEventStartDay"); shot("17-cal-alege-zi"); sheetAway(); tap("HermesEventStartClock"); shot("17-cal-alege-ora"); sheetAway()
        tap("HermesEventRepeat"); shot("17-cal-repetare"); sheetAway()
        tap("HermesCalendarMore"); shot("17-cal-optiuni"); sheetAway()
        tap("HermesAskAgent"); shot("17-cal-intreaba"); sheetAway()
        tap("HermesCalendarSearchOpen"); compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("s"); settle(); shot("17-cal-cauta")
    }

    /** A library as it is after some months: pages in pages, a cover, files of every kind, and something in the trash. */
    private fun fullLibrary(): String {
        val imports = File(app.filesDir, "library_imports").apply { mkdirs() }
        fun picture(name: String, vararg colors: Int) = File(imports, name).also { file ->
            val image = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(image).drawPaint(android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 600f, 600f, colors, null, android.graphics.Shader.TileMode.CLAMP) })
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val trip = com.mobilefork.hermesagent.library.newPage(
            "Vacanță în Lisabona",
            "Plecăm **joi dimineață**, zborul e la 7:40. Tot ce am strâns e aici, inclusiv [harta](https://maps.google.com).\n\n## De făcut\n\n- [x] Cumpăr biletele\n- [ ] Rezerv hotelul până vineri la 18:00\n- [ ] Schimb bani\n    - [ ] întreb la bancă\n\n" +
                "## Buget\n\n| Ce | Cât | Plătit |\n| --- | --- | --- |\n| Zbor | 820 lei | da |\n| Hotel | 1.900 lei | nu |\n\n> 💡 Muzeele sunt gratuite în prima duminică din lună.\n\n> Lisabona nu se vizitează, se trăiește.\n\n1. Alfama\n2. Belém\n\n" +
                "```chart\n{\"type\":\"bar\",\"title\":\"Cheltuieli\",\"labels\":[\"Zbor\",\"Hotel\",\"Mâncare\"],\"series\":[{\"name\":\"lei\",\"data\":[820,1900,700]}]}\n```\n\n```kotlin\nval zile = 4\n```",
            now = now - hour,
        ).copy(id = "p-trip", coverGradientIndex = 2, iconEmoji = "icon:Travel", tags = listOf("personal", "călătorii"), isFavorite = true)
        val pages = listOf(
            trip,
            com.mobilefork.hermesagent.library.newPage("Restaurante", "- Time Out Market\n- Cervejaria Ramiro", "p-trip", now - 30 * hour).copy(id = "p-food", iconEmoji = "🍝"),
            com.mobilefork.hermesagent.library.newPage("Ce pun în bagaj", "- [ ] Pașaport\n- [ ] Încărcător", "p-trip", now - 50 * hour),
            com.mobilefork.hermesagent.library.newPage("Renovare apartament", "Începem cu baia.", now = now - 80 * hour).copy(iconEmoji = "icon:Home", tags = listOf("casă"), isFavorite = true),
        )
        val csv = File(imports, "buget.csv").apply { writeText("Lună,Venit,Cheltuieli\nIanuarie,8200,5100\nFebruarie,8200,4700\nMartie,8900,6020\n") }
        val text = File(imports, "Contract chirie.txt").apply { writeText("CONTRACT DE ÎNCHIRIERE\n\nÎncheiat astăzi între proprietar și chiriaș.\n\n1. Durata este de 12 luni.\n2. Chiria se plătește până pe 5 ale lunii.") }
        fun file(file: File, title: String, category: String, mime: String, at: Long) = com.example.data.model.LibraryItem(
            id = "f-" + file.name, title = title, category = category, dateAdded = at, lastModified = at, filePath = file.path, originalFileName = file.name,
            fileExtension = file.extension, mimeType = mime, fileSize = file.length(), iconEmoji = "",
        )
        val files = listOf(
            file(csv, "Buget 2026", "Documente", "text/csv", now - 5 * hour), file(text, "Contract chirie semnat", "Documente", "text/plain", now - 60 * hour),
            file(picture("apus.png", 0xFFFF7E5F.toInt(), 0xFFFEB47B.toInt()), "Apus", "Imagini", "image/png", now - 2 * hour),
            file(picture("mare.png", 0xFF2193B0.toInt(), 0xFF6DD5ED.toInt()), "Mare", "Imagini", "image/png", now - 3 * hour),
            file(picture("padure.png", 0xFF134E5E.toInt(), 0xFF71B280.toInt()), "Pădure", "Imagini", "image/png", now - 4 * hour),
            file(picture("noapte.png", 0xFF0F2027.toInt(), 0xFF2C5364.toInt()), "Noapte", "Imagini", "image/png", now - 6 * hour),
        )
        BrainDataStore.withLibrary(app) { it.addAll(0, pages + files) }
        BrainDataStore.withLibrary(app) { list -> list.removeAll { it.title == "Listă de cumpărături" } }
        BrainDataStore.withCalendar(app) { events -> val at = events.indexOfFirst { it.title == "Lisabona" }; events[at] = events[at].copy(pageId = "p-trip") }
        return trip.id
    }

    private fun openTitled(title: String) {
        runCatching { compose.onAllNodes(androidx.compose.ui.test.hasText(title)).onFirst().performClick() }.onFailure { println("GALLERY no $title") }
        settle(14)
    }

    @Test fun b4Library() {
        fullLibrary(); open(); drawer(); tap("nav_item_biblioteca"); settle(12); shot("14-lib-note")
        tap("HermesLibraryFold"); scroll(300); shot("14-lib-note-deschis")
        tap("HermesLibraryRowMenu"); shot("14-lib-meniu"); sheetAway()
        openTitled("Vacanță în Lisabona"); shot("14-lib-pagina"); scroll(620); shot("14-lib-pagina-jos")
        tap("HermesPageMenu"); shot("14-lib-pagina-meniu"); tap("HermesLibraryLook"); shot("14-lib-aspect"); tap("HermesLibraryLookTab1"); shot("14-lib-iconite"); sheetAway()
        tap("HermesAskAgent"); shot("14-lib-intreaba"); sheetAway()
    }

    @Test fun b5LibraryWriting() {
        fullLibrary(); open(); drawer(); tap("nav_item_biblioteca"); settle(12)
        tap("HermesLibraryAdd"); settle(12); shot("15-lib-noua")
        compose.onAllNodesWithTag("HermesPageTitle").onFirst().performTextInput("Ședință buget"); settle()
        tap("HermesPageStart_Meeting notes"); shot("15-lib-noua-sablon")
        tap("HermesPageBack"); settle(12)
        openTitled("Vacanță în Lisabona")
        compose.onAllNodesWithTag("HermesPageLine")[2].performClick(); insets(keyboard = 320); shot("15-lib-scriu")
        tap("HermesPageAdd"); insets(); shot("15-lib-adaug"); sheetAway()
        compose.onAllNodesWithTag("HermesPageLine")[2].performClick(); settle(); tap("HermesPageLineMenu"); shot("15-lib-rand"); tap("HermesPageLineEvent"); shot("15-lib-eveniment"); sheetAway()
    }

    @Test fun b6LibraryFiles() {
        fullLibrary(); open(); drawer(); tap("nav_item_biblioteca"); settle(12)
        tap("HermesLibraryShelf1"); settle(12); shot("16-lib-documente"); tap("HermesLibraryAdd"); shot("16-lib-adaug-fisier"); tap("HermesLibraryFromLink"); shot("16-lib-link"); sheetAway()
        openTitled("Buget 2026"); shot("16-lib-tabel"); tap("HermesPageBack"); settle(12)
        openTitled("Contract chirie semnat"); shot("16-lib-text"); tap("HermesPageBack"); settle(12)
        tap("HermesLibraryShelf2"); settle(12); shot("16-lib-imagini"); tap("HermesLibraryImage"); settle(12); shot("16-lib-imagine"); tap("HermesPageBack"); settle(12)
        tap("HermesLibraryShelf4"); settle(12); shot("16-lib-cos"); tap("HermesLibraryTrashed"); shot("16-lib-cos-foaie"); sheetAway()
        tap("HermesLibraryShelf0"); settle(12); tap("HermesLibraryMore"); shot("16-lib-optiuni"); sheetAway()
        tap("HermesLibrarySearchOpen"); compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("hotel"); settle(16); shot("16-lib-cauta")
    }

    @Test fun c1Settings() {
        open(); settings(); shot("20-setari"); scroll(500); shot("21-setari-jos")
        tap("HermesSettingsPage_Overview"); shot("22-personalizare"); scroll(600); shot("23-personalizare-jos"); back()
        tap("HermesSettingsMemory"); shot("24-memorie"); scroll(600); shot("25-memorie-jos"); back()
        tap("HermesSettingsPage_Theme"); shot("26-aspect"); scroll(700); shot("27-aspect-jos"); back()
        tap("HermesSettingsPage_Privacy"); shot("28-confidentialitate"); scroll(600); shot("29-confidentialitate-jos")
    }

    @Test fun c2Models() {
        open(); settings("HermesSettingsPage_Models"); shot("30-modele"); scroll(600); shot("30-modele-jos")
        tap("HermesProviderRow-anthropic"); shot("30-furnizor"); sheetAway()
        tap("HermesProviderOthersToggle"); shot("30-furnizori"); tap("HermesProviderRow-custom"); shot("30-server"); sheetAway()
        tap("HermesFreeService-openrouter"); shot("30-gratuit"); sheetAway(); tap("HermesFreeService-gemini"); shot("30-gemini"); sheetAway()
        tap("HermesModelsTab1"); shot("31-modele-local"); scroll(600); shot("31-modele-local-jos")
        tap("RecommendedLocalModelCard-qwen35-08b-q4km-gguf"); shot("31-model"); tap("HermesLocalModelDetails"); shot("31-model-detalii"); sheetAway()
        tap("ModelDownloadOptions"); shot("31-optiuni"); sheetAway()
    }

    @Test fun c3Voice() {
        open(); settings("HermesSettingsPage_Models"); tap("HermesModelsTab2"); shot("32-modele-voce"); scroll(600); shot("32-modele-voce-jos")
        tap("HermesVoiceModel_piper-ro-mihai"); shot("32-voce"); sheetAway(); tap("HermesVoiceProvider1"); shot("32-eleven"); sheetAway()
        tap("HermesLocalSpeechCard"); shot("32-auz"); sheetAway(); tap("HermesSpeechDetectors"); shot("32-detectoare"); sheetAway()
        tap("HermesSpokenLanguage"); shot("32-limba"); sheetAway()
    }

    @Test fun c4Advanced() {
        open(); settings("HermesSettingsPage_Models"); tap("HermesModelsTab3"); shot("33-modele-avansat")
        tap("ModelSettings-generation"); shot("33-raspunsuri"); tap("HermesFineTuning"); scroll(900); shot("33-raspunsuri-jos"); sheetAway()
        tap("ModelSettings-runtime"); shot("33-motor"); sheetAway(); tap("ModelSettings-advanced"); shot("33-expert"); sheetAway()
        tap("ModelSettings-computer"); shot("33-calculator"); sheetAway(); tap("ModelSettings-sharing"); shot("33-partajare"); sheetAway()
        tap("ModelSettings-report"); shot("33-raport"); sheetAway(); back()
        tap("HermesSettingsPage_Tools"); shot("34-marketplace")
    }

    @Test fun d1Device() {
        open(); settings("HermesSettingsSystem"); shot("40-dispozitiv"); scroll(700); shot("41-dispozitiv-jos")
        listOf("Linux", "Connectivity", "Files", "Controls", "Automations").forEachIndexed { i, page ->
            if (tap("HermesDevicePage_$page")) { shot("4${2 + i}-dispozitiv-$page"); scroll(700); shot("4${2 + i}-dispozitiv-$page-jos") }
        }
    }

    @Test fun e1Island() {
        open()
        Island.chatWorks(ChatTurnNews("other", "Zboruri spre Lisabona", "main", "Caută pe web", System.currentTimeMillis() - 12_000, AgentTask.Searching))
        until { Island.cards.value.isNotEmpty() }
        settle(); shot("50-gandeste")
        thread {
            ChangeApprovalCenter.request(
                """{"tool":"brain_library","kind":"create","title":"Add to Library","target":"Zboruri spre Lisabona","fields":{"action":"create","title":"Zboruri spre Lisabona","content":"Cel mai ieftin zbor direct: joi, 7:20, 89 €.\n\nVariante:\n- TAP, 7:20, 89 €\n- Wizz, 12:40, 104 €","tags":"vacanță, zboruri"},"editable":["title","content","tags"]}""",
                60_000,
            )
        }
        until { ChangeApprovalCenter.pending.value.isNotEmpty() }
        settle(12); shot("51-confirmare")
    }

    @Test fun f1Sheets() {
        val agents = com.mobilefork.hermesagent.data.AgentStore(app)
        listOf("Mara" to "Cercetare", "Radu" to "Programare").forEach { (name, title) ->
            agents.save(com.mobilefork.hermesagent.data.AgentProfile(id = name.lowercase(), name = name, title = title, description = "Ajută cu $title."))
        }
        open()
        compose.onAllNodesWithTag("HermesNavHermes").onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        settle(); shot("60-bara"); scroll(900); shot("61-bara-jos"); tap("HermesDockDone")
        tap("HermesNavHub"); tap("HermesShortcutsAdd"); shot("62-scurtatura"); sheetAway()
        tap("HermesNavHistory"); tap("HermesHistoryNewChat"); shot("63-nou"); tap("HermesNewAgentItem"); shot("64-agent"); scroll(900); shot("65-agent-jos")
        tap("AgentChangeAvatar"); shot("66-avatar"); sheetAway(); sheetAway(); sheetAway()
        tap("HermesHistoryNewChat"); tap("HermesNewGroupItem"); shot("67-grup"); sheetAway()
        settings("HermesSettingsPage_Tools"); tap("HermesMarketApp-openrouter"); shot("68-cont"); scroll(900); shot("69-cont-jos")
    }

    /** The small pages where one thing is written down: a goal, an idea, a name. */
    @Test fun f2Forms() {
        open()
        tap("HermesNavKanban"); tap("HermesKanbanNewButton"); shot("70-obiectiv"); sheetAway()
        compose.onAllNodes(SemanticsMatcher("a goal") { node -> SemanticsProperties.TestTag in node.config && node.config[SemanticsProperties.TestTag].startsWith("HermesGoal_") }).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        settle(); shot("71-obiectiv-deschis"); sheetAway()
        tap("HermesNavHub"); openTitled("Ideas"); shot("72-idei"); tap("HermesIdeasNewButton"); shot("72-idee"); sheetAway()
    }

    /** Leaves the sheet in front, as the phone's back key does. */
    /** Clicks the first thing whose tag starts with [start]. */
    private fun tapFirst(start: String) {
        val found = compose.onAllNodes(SemanticsMatcher("starts with $start") { node -> SemanticsProperties.TestTag in node.config && node.config[SemanticsProperties.TestTag].startsWith(start) })
        if (found.fetchSemanticsNodes().isEmpty()) return println("GALLERY no $start…")
        runCatching { found.onFirst().performSemanticsAction(SemanticsActions.OnClick) }.onFailure { println("GALLERY cannot tap $start") }
        settle()
    }

    @Test fun f3Small() {
        open()
        tap("HermesNavHistory"); tapFirst("HermesHistoryActions-"); shot("73-meniu"); tap("ConversationRename"); shot("73-redenumire"); sheetAway()
        tapFirst("HermesHistoryActions-"); tap("ConversationDelete"); shot("73-sterge"); sheetAway()
        drawer(); tap("nav_item_workspaces"); shot("74-proiecte"); tapFirst("workspace_item_"); tap("btn_add_task_overview"); shot("74-sarcina"); sheetAway()
        tap("delete_workspace_button"); shot("74-sterge"); sheetAway()
    }

    @Test fun f4Automations() {
        open(); drawer(); tap("nav_item_automations"); tap("HermesAutomationsNew"); shot("75-noua"); tap("HermesAutomationsNewRoutine"); tap("HermesAutomationsRoutine"); shot("75-rutina")
        tap("HermesRoutineTime"); shot("75-ora"); sheetAway()
    }

    private fun sheetAway() {
        compose.runOnUiThread { org.robolectric.shadows.ShadowDialog.getLatestDialog()?.let { (it as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() } }
        settle(12)
    }
}
