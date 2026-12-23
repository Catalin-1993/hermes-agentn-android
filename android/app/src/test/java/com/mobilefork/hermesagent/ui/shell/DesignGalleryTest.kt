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
                    if (modelClass == com.mobilefork.hermesagent.ui.diagnostics.DiagnosticsExportViewModel::class.java) {
                        com.mobilefork.hermesagent.ui.diagnostics.DiagnosticsExportViewModel(app, androidx.lifecycle.SavedStateHandle()) as T
                    } else plain.create(modelClass, extras)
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

    @Test fun a3Plus() {
        open(); tap("HermesChatMoreInputActionsButton"); shot("05-plus-mic"); tap("HermesChatQuickMore"); shot("06-plus")
        scroll(500); shot("07-plus-jos")
        if (tap("HermesChatPermissionsRow")) shot("08-plus-permisiuni")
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
        (org.robolectric.Shadows.shadowOf(web(view.rootView)!!).getJavascriptInterface("HermesTeach") as com.mobilefork.hermesagent.ui.teach.TeachBridge)
            .event("""{"type":"click","selector":"#export","text":"Export"}""")
        settle(); tap("HermesTeachFinish"); shot("18-teach-when")
        tap("HermesTeachOnSchedule"); shot("18-teach-routine")
    }

    @Test fun c1Settings() {
        open(); settings(); shot("20-setari"); scroll(500); shot("21-setari-jos")
        tap("HermesSettingsPage_Overview"); shot("22-personalizare"); scroll(600); shot("23-personalizare-jos"); back()
        tap("HermesSettingsMemory"); shot("24-memorie"); scroll(600); shot("25-memorie-jos"); back()
        tap("HermesSettingsPage_Theme"); shot("26-aspect"); scroll(700); shot("27-aspect-jos"); back()
        tap("HermesSettingsPage_Privacy"); shot("28-confidentialitate"); scroll(600); shot("29-confidentialitate-jos")
    }

    @Test fun c2Models() {
        open(); settings("HermesSettingsPage_Models"); shot("30-modele")
        tap("HermesModelsTab1"); shot("31-modele-local")
        tap("HermesModelsTab2"); shot("32-modele-voce")
        tap("HermesModelsTab3"); shot("33-modele-avansat"); back()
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
        tap("AgentChangeAvatar"); shot("66-avatar"); sheetAway(); sheetAway()
        tap("HermesHistoryNewChat"); tap("HermesNewGroupItem"); shot("67-grup"); sheetAway()
        settings("HermesSettingsPage_Tools"); tap("HermesMarketApp-openrouter"); shot("68-cont"); scroll(900); shot("69-cont-jos")
    }

    /** Leaves the sheet in front, as the phone's back key does. */
    private fun sheetAway() {
        compose.runOnUiThread { org.robolectric.shadows.ShadowDialog.getLatestDialog()?.let { (it as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() } }
        settle(12)
    }
}
