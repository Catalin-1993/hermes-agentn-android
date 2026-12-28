package com.mobilefork.hermesagent.ui.shell

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.mobilefork.hermesagent.automations.AppAutomationWorker
import com.mobilefork.hermesagent.automations.AutomationStore
import com.mobilefork.hermesagent.automations.AutomationWorker
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.FlowDoc
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.RunStatus
import com.mobilefork.hermesagent.automations.normalizeFlow
import com.mobilefork.hermesagent.data.AppSettingsStore
import com.mobilefork.hermesagent.data.ConversationStore
import com.mobilefork.hermesagent.ui.boot.BootUiState
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Automations in the whole app: from the side menu and from the agent's page, made, run and answered. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ro-w393dp-h852dp-xxhdpi")
class AutomationsPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var view: View
    private val app: Application = RuntimeEnvironment.getApplication()
    private val store get() = AutomationStore.get(app)
    private val notes = mutableListOf<String>()
    private var chatBarAnswer = ""
    private val asked = mutableListOf<Triple<String, String, List<String>>>()
    private var modelIsSlow = false
    private var modelWaits: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    private val shownRuns = mutableListOf<String>()

    @Before
    fun answerWithoutAModel() {
        // News of another test's runs would open over the page.
        com.mobilefork.hermesagent.island.Island.reset()
        Automations.workerFor = { _, _ ->
            object : AutomationWorker {
                override suspend fun agent(agentName: String, task: String, timeoutMinutes: Int, sessionId: String?, model: String) = "Azi ai două întâlniri și plouă după-amiază."
                override suspend fun shown(shownTask: String, agentName: String, task: String, timeoutMinutes: Int, sessionId: String?, model: String): String {
                    synchronized(shownRuns) { shownRuns += shownTask }
                    return "Trimis."
                }
                override suspend fun complete(system: String, prompt: String, model: String, images: List<String>): String {
                    synchronized(asked) { asked += Triple(system, prompt, images) }
                    if (modelIsSlow) kotlinx.coroutines.awaitCancellation()
                    modelWaits?.await()
                    return chatBarAnswer
                }
                override suspend fun media(kind: String, args: Map<String, Any?>) = "https://x/$kind"
                override fun notify(title: String, text: String, ownerId: String, routine: Boolean) { synchronized(notes) { notes += "$title|$text" } }
            }
        }
    }

    @After
    fun restoreTheModel() {
        com.mobilefork.hermesagent.island.Island.reset()
        Automations.workerFor = { context, words -> AppAutomationWorker(context, words) }
    }

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(200); compose.waitForIdle() }
    /** The page, or with [part] a sheet, which is a window of its own. */
    private fun shot(name: String, part: String? = null) {
        val dir = System.getenv("HERMES_SHOTS") ?: return
        val node = if (part == null) compose.onAllNodes(isRoot())[0] else compose.onNodeWithTag(part)
        val image = node.captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun open() {
        AppSettingsStore(app).update { it.copy(languageTag = "ro") }
        compose.mainClock.autoAdvance = false
        val owner = object : ViewModelStoreOwner, androidx.lifecycle.HasDefaultViewModelProviderFactory {
            override val viewModelStore = ViewModelStore()
            override val defaultViewModelProviderFactory: ViewModelProvider.Factory = ViewModelProvider.AndroidViewModelFactory(app)
        }
        compose.setContent {
            view = LocalView.current
            androidx.compose.runtime.CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                AppShellScreen(bootUiState = BootUiState(), onRetryHermes = {}, openOnboarding = false)
            }
        }
        settle()
        val d = view.resources.displayMetrics.density
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(view.rootView, WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (32 * d).toInt(), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (24 * d).toInt())).build())
        }
        settle()
    }

    private fun tap(tag: String) {
        compose.onAllNodesWithTag(tag).onFirst().performClick()
        settle()
    }

    /** A canvas card or dot: tapped as an accessibility service does, wherever the board has it. */
    private fun press(tag: String, index: Int = 0) {
        compose.onAllNodesWithTag(tag)[index].performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun fromTheMenu() {
        tap("HermesChatMenuButton")
        tap("nav_item_automations")
        compose.onNodeWithTag("HermesAutomationsPage").assertIsDisplayed()
    }

    private fun finishRuns() {
        runBlocking { withTimeout(10_000) { Automations.awaitIdle() } }
        settle()
    }

    @Test
    fun aRoutineIsMadeFromATemplateRunsAndItsResultReachesItsConversation() {
        open()
        tap("HermesChatMenuButton")
        shot("1-meniu")
        tap("nav_item_automations")
        shot("2-start")
        tap("HermesAutomationsStartRoutine")
        tap("HermesRoutineTemplate")
        shot("3-sabloane")
        press("HermesRoutineTemplate_morning-brief")
        shot("4-rutina-noua")
        press("HermesRoutineConversation_0")
        compose.onNodeWithTag("HermesRoutineBoard").performTouchInput { swipeUp() }
        settle()
        shot("5-rutina-jos")
        press("HermesRoutineCreate")

        val made = store.routines().single()
        assertEquals("0 8 * * *", made.schedule)
        assertTrue("it is scheduled", made.nextRunAt > System.currentTimeMillis())
        shot("6-rutina")
        tap("HermesRoutineRun")
        finishRuns()
        val ran = store.routine(made.id)!!
        assertEquals("succeeded", ran.lastStatus)
        assertEquals(listOf("Rezumatul de dimineață|Azi ai două întâlniri și plouă după-amiază."), notes)
        // The chat writes it, on a thread of its own.
        waitFor { ConversationStore(app).loadConversation(made.conversationId)?.messages?.size == 2 }
        val chat = ConversationStore(app).loadConversation(made.conversationId)
        assertEquals(listOf("user", "assistant"), chat!!.messages.map { it.role })
        press("HermesRoutineTab1")
        tap("HermesRunRow0")
        compose.onNodeWithTag("HermesRunStep_task").assertExists()
        compose.onNodeWithTag("HermesRoutineBoard").performTouchInput { swipeUp() }
        settle()
        shot("7-rutina-rulare")

        tap("HermesRoutinePause")
        assertEquals(0L, store.routine(made.id)!!.nextRunAt)
        tap("HermesShellBack")
        shot("8-lista")
        compose.onNodeWithTag("HermesAutomationRow_Rezumatul de dimineață").assertIsDisplayed()
    }

    @Test
    fun theAgentIsTaughtFromTheAutomationsPage() {
        open()
        tap("HermesChatMoreInputActionsButton")
        tap("HermesChatQuickMore")
        compose.onAllNodesWithTag("HermesChatAgentsRow").assertCountEquals(1)
        compose.onAllNodesWithTag("HermesChatTeachRow").assertCountEquals(0)
        closeSheet()
        fromTheMenu()
        tap("HermesAutomationsStartShow")
        compose.onNodeWithTag("HermesTeachBrowser").assertIsDisplayed()
        tap("HermesTeachClose")
        compose.onNodeWithTag("HermesAutomationsPage").assertIsDisplayed()
    }

    /** The page's own message box: the chat's stands under the page with the same names. */
    private fun box(tag: String) = compose.onNode(androidx.compose.ui.test.hasTestTag(tag) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("HermesAutomationsAssist")))
    private fun tapInBox(tag: String) { box(tag).performClick(); settle() }
    private fun waitFor(what: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!what() && System.currentTimeMillis() < deadline) { Thread.sleep(20); settle() }
        assertTrue(what())
    }

    @Test
    fun theMessageBoxIsTheChatsWithItsAttachMenuAndWhatIsAttachedReachesTheAgent() {
        val photo = File(app.filesDir, "bon.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        com.mobilefork.hermesagent.ui.brain.BrainDataStore.withLibrary(app) {
            it += com.example.data.model.LibraryItem(id = "nota", title = "Lista", fullContent = "lapte și pâine")
            it += com.example.data.model.LibraryItem(id = "bon", title = "Bon", filePath = photo.absolutePath, mimeType = "image/png")
        }
        chatBarAnswer = """{"action":"answer","reply":"La ce oră?"}"""
        open()
        fromTheMenu()
        box("HermesChatMicButton").assertIsDisplayed()
        compose.onNodeWithTag("HermesAutomationsAssist").assert(androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Descrie ce să automatizez…")))
        listOf("nota", "bon").forEach {
            tapInBox("HermesChatMoreInputActionsButton")
            tap("HermesChatQuickLibrary")
            tap("HermesChatLibraryPick-$it")
        }
        tapInBox("HermesChatMoreInputActionsButton")
        tap("HermesChatQuickMore")
        listOf("HermesChatCameraButton", "HermesChatModelRow", "HermesChatAgentsRow").forEach { compose.onNodeWithTag(it).assertExists() }
        press("HermesChatResearchSwitch")
        shot("33-atasare", "HermesChatContextSheet")
        closeSheet()
        box("HermesChatInput").performTextReplacement("adu-mi aminte de listă")
        settle()
        shot("34-bara")
        tapInBox("HermesChatSendButton")
        waitFor { compose.onAllNodes(androidx.compose.ui.test.hasText("La ce oră?")).fetchSemanticsNodes().isNotEmpty() }
        val (system, prompt, images) = asked.single()
        assertTrue("the note's text is in the message", "adu-mi aminte de listă" in prompt && "lapte și pâine" in prompt)
        assertEquals("the photo is shown to the model", listOf("data:image/png;base64,AQID"), images)
        assertTrue("research is asked for", "independent sources" in system)
    }

    @Test
    fun stoppingTheAgentGivesTheWordsBack() {
        modelIsSlow = true
        open()
        fromTheMenu()
        box("HermesChatInput").performTextReplacement("în fiecare zi la 8")
        settle()
        tapInBox("HermesChatSendButton")
        waitFor { asked.isNotEmpty() }
        tapInBox("HermesStopAgentButton")
        waitFor { box("HermesChatInput").fetchSemanticsNode().config[SemanticsProperties.EditableText].text == "în fiecare zi la 8" }
        box("HermesChatSendButton").assertIsDisplayed()
    }

    @Test
    fun whatIsSpokenAndCorrectedInTheChatBarIsWhatTheAgentGets() {
        chatBarAnswer = """{"action":"none","reply":"ok"}"""
        com.mobilefork.hermesagent.voice.listenThroughOneRecognizer(app)
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val service = android.content.ComponentName(app, "test.Recognition")
        shadowOf(app.packageManager).addServiceIfNotPresent(service)
        shadowOf(app.packageManager).addIntentFilterForService(service, android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE))
        open()
        fromTheMenu()
        tapInBox("HermesChatMicButton")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        fun words(text: String) = android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }
        val recognizer = shadowOf(org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        compose.runOnUiThread { recognizer.triggerOnPartialResults(words("vremea la ora opt")) }
        settle()
        box("HermesChatInput").performTextReplacement("vremea la ora nouă")
        tapInBox("HermesVoiceSend")
        // The last reading comes after the tap, and is still part of what is sent.
        compose.runOnUiThread { recognizer.triggerOnResults(words("Vremea la ora opt în fiecare zi")) }
        waitFor { synchronized(asked) { asked.isNotEmpty() } }
        assertTrue(asked.last().second, asked.last().second.contains("vremea la ora nouă în fiecare zi"))
        shot("automations-dictated")
    }

    private fun webView(root: android.view.View = view.rootView): android.webkit.WebView? = root as? android.webkit.WebView
        ?: (root as? android.view.ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { webView(group.getChildAt(it)) } }

    private fun recorder() = org.robolectric.Shadows.shadowOf(webView()!!).getJavascriptInterface("HermesTeach") as com.mobilefork.hermesagent.ui.teach.TeachBridge

    private fun showTheAgent() {
        open()
        fromTheMenu()
        tap("HermesAutomationsStartShow")
        assertEquals("it opens on Google", "https://www.google.com/", org.robolectric.Shadows.shadowOf(webView()!!).lastLoadedUrl)
        recorder().event("""{"type":"click","selector":"#early","label":"Early"}""")
        settle()
        compose.onAllNodesWithTag("HermesTeachStepCount").assertCountEquals(0)
        tap("HermesTeachRecord")
        compose.onNodeWithTag("HermesTeachRecordingDot").assertExists()
        recorder().event("""{"type":"input","selector":"#mail","label":"Către","value":"ana@example.com"}""")
        recorder().event("""{"type":"click","selector":"#send","label":"Trimite","kind":"button","submits":true}""")
        settle()
        shot("30-inregistrare")
        val answering = kotlinx.coroutines.CompletableDeferred<Unit>().also { modelWaits = it }
        tap("HermesTeachFinish")
        waitFor { compose.onAllNodesWithTag("HermesTeachPlanning").fetchSemanticsNodes().isNotEmpty() }
        answering.complete(Unit)
    }

    @Test
    fun whatIsShownInTheBrowserBecomesARoutineOnceItHasItsTime() {
        chatBarAnswer = """{"name":"Raport către Ana","goal":"Ana primește raportul.","steps":["Deschid pagina","Scriu adresa Anei","Apăs Trimite"],"changes":[],"result":"Că raportul a plecat."}"""
        showTheAgent()
        waitFor { compose.onAllNodesWithTag("HermesTeachPlanSteps").fetchSemanticsNodes().isNotEmpty() }
        val (_, prompt) = asked.single()
        assertTrue("the agent is given every step", "ana@example.com" in prompt && "Press \"Trimite\"" in prompt)
        assertFalse("what was done before Record is not in it", "Early" in prompt)
        shot("30-plan", "HermesTeachPlan")
        compose.onNodeWithTag("HermesTeachNote").performTextReplacement("doar luni")
        settle()
        compose.onNodeWithTag("HermesTeachPressAlone").assertExists()
        press("HermesTeachOnSchedule")
        compose.onAllNodesWithTag("HermesTeachBrowser").assertCountEquals(0)
        compose.onAllNodesWithTag("HermesRoutineBlank").assertCountEquals(0)
        shot("31-invatat")
        press("HermesRoutineCreate")
        val made = store.routines().single()
        assertEquals("Raport către Ana", made.name)
        assertTrue("Apăs Trimite" in made.task && "doar luni" in made.task)
        assertTrue("it is scheduled", made.nextRunAt > System.currentTimeMillis())
        val taught = com.mobilefork.hermesagent.teach.TaughtTasks.get(app, made.shownTask)!!
        assertTrue("it may press what was shown", taught.mayPress)
        assertEquals("the page it began on, then what was done", listOf("Open", "Type", "Click"), taught.steps.map { it.act.name })

        // It can be tried at once, and a run does the shown task.
        press("HermesRoutineTry")
        waitFor { store.routine(made.id)!!.runCount == 1 }
        assertEquals(listOf(made.shownTask), shownRuns.toList())
        compose.onAllNodesWithTag("HermesRoutineTry").assertCountEquals(0)

        tap("HermesShellBack")
        shot("32-lista")
        tap("HermesAutomationsNew")
        shot("33-nou", "HermesAutomationsNewSheet")
        tap("HermesAutomationsNewRoutine")
        // A new one does not start from the recording.
        compose.onAllNodesWithTag("HermesRoutineBlank").assertCountEquals(1)
    }

    @Test
    fun withoutAPlanFromTheModelTheTaskStillWorksWithItsSteps() {
        chatBarAnswer = "no"
        showTheAgent()
        waitFor { compose.onAllNodesWithTag("HermesTeachPlanAgain").fetchSemanticsNodes().isNotEmpty() }
        shot("30-plan-fara-model", "HermesTeachPlan")
        press("HermesTeachPressAlone")
        press("HermesTeachOnSchedule")
        press("HermesRoutineCreate")
        val made = store.routines().single()
        assertTrue("„ana@example.com”" in made.task)
        assertFalse(com.mobilefork.hermesagent.teach.TaughtTasks.get(app, made.shownTask)!!.mayPress)
    }

    @Test
    fun leavingARecordingAsksFirst() {
        chatBarAnswer = "no"
        open()
        fromTheMenu()
        tap("HermesAutomationsStartShow")
        tap("HermesTeachRecord")
        repeat(2) { recorder().event("""{"type":"click","selector":"#b$it","label":"B$it"}""") }
        settle()
        repeat(2) { tap("HermesTeachUndo") }
        tap("HermesTeachClose")
        // Nothing was done yet but opening the page.
        compose.onAllNodesWithTag("HermesTeachBrowser").assertCountEquals(0)
        tap("HermesAutomationsStartShow")
        tap("HermesTeachRecord")
        repeat(2) { recorder().event("""{"type":"click","selector":"#b$it","label":"B$it"}""") }
        settle()
        tap("HermesTeachClose")
        compose.onNodeWithTag("HermesTeachBrowser").assertExists()
        press("HermesTeachLeave")
        compose.onAllNodesWithTag("HermesTeachBrowser").assertCountEquals(0)
    }

    @Test
    fun aWorkflowIsBuiltOnTheCanvasThenWaitsForTheApprovalAndCarriesOn() {
        open()
        fromTheMenu()
        tap("HermesAutomationsStartWorkflow")
        shot("20-workflow-nou")
        press("HermesWorkflowNode_agent")
        shot("21-pas-agent", "HermesWorkflowPanel")
        compose.onNodeWithTag("HermesNodeTask").performTextReplacement("Rezumă știrile")
        settle()
        closeSheet()
        press("HermesWorkflowPort_out_agent")
        shot("22-adauga", "HermesWorkflowAddSheet")
        tap("HermesWorkflowAdd_approval")
        compose.onNodeWithTag("HermesNodeMessage").performTextReplacement("Trimit rezumatul?")
        settle()
        closeSheet()
        press("HermesWorkflowPort_out_approval")
        tap("HermesWorkflowAdd_output")
        closeSheet()
        tap("HermesWorkflowFit")
        shot("23-canvas")
        val id = store.workflows().single().id
        assertEquals(listOf(NodeKind.Agent, NodeKind.Approval, NodeKind.Output), store.workflow(id)!!.doc.steps.map { it.kind })
        assertEquals(3, store.workflow(id)!!.doc.edges.size)

        tap("HermesWorkflowUndo")
        assertEquals(2, store.workflow(id)!!.doc.steps.size)
        tap("HermesWorkflowRedo")

        tap("HermesWorkflowRun")
        finishRuns()
        assertEquals(RunStatus.waiting, store.lastRun(id)!!.status)
        shot("24-aprobare", "HermesWorkflowPanel")
        press("HermesRunApprove")
        finishRuns()
        assertEquals(RunStatus.succeeded, store.lastRun(id)!!.status)
        assertEquals("Workflow nou|Trimit rezumatul?", notes.last())
        closeSheet()
        shot("25-canvas-rulat")

        press("HermesWorkflowEdge")
        tap("HermesWorkflowDeleteLink")
        assertEquals(2, store.workflow(id)!!.doc.edges.size)
        tap("HermesWorkflowMore")
        tap("HermesWorkflowMenuVersions")
        shot("26-versiuni", "HermesWorkflowPanel")
        press("HermesVersionRestore1")
        tap("HermesVersionRestoreConfirm")
        assertEquals(1, store.workflow(id)!!.doc.steps.size)
    }

    private fun closeSheet() {
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).onFirst().performSemanticsAction(SemanticsActions.Dismiss)
        settle()
    }

    @Test
    fun theChatBarMakesAWorkflowWithACondition() {
        chatBarAnswer = """{"action":"create","reply":"Am făcut un workflow care verifică prețul.","workflow":{"name":"Preț laptop","nodes":[
            {"id":"n1","kind":"trigger","config":{"type":"schedule","schedule":{"mode":"daily","time":"09:00"}}},
            {"id":"n2","kind":"agent","title":"Caută prețul","config":{"task":"Caută prețul laptopului și scrie doar suma."}},
            {"id":"n3","kind":"condition","title":"Sub 4000?","config":{"rule":"output < 4000"}},
            {"id":"n4","kind":"output","title":"Anunță-mă","config":{"channel":"notification","message":"Acum e {{input}} lei."}},
            {"id":"n5","kind":"llm","title":"Notează","config":{"prompt":"Scrie o frază despre preț."}}],
            "edges":[{"source":"n1","target":"n2"},{"source":"n2","target":"n3"},{"source":"n3","target":"n4","branch":"yes"},{"source":"n3","target":"n5","branch":"no"}]}}"""
        open()
        fromTheMenu()
        box("HermesChatInput").performTextReplacement("anunță-mă când laptopul scade sub 4000")
        settle()
        tapInBox("HermesChatSendButton")
        val deadline = System.currentTimeMillis() + 10_000
        while (store.workflows().isEmpty() && System.currentTimeMillis() < deadline) { Thread.sleep(20); settle() }
        settle()
        val doc: FlowDoc = store.workflows().single().doc
        assertEquals("Preț laptop", doc.name)
        assertTrue("its schedule is set", store.workflows().single().nextRunAt > 0)
        shot("30-din-cuvinte")
        press("HermesWorkflowNode_condition")
        shot("31-conditie", "HermesWorkflowPanel")
        press("HermesWorkflowNode_trigger")
        shot("32-program", "HermesWorkflowPanel")
    }

    @Test
    fun theAgentsPageShowsItsOwnAutomations() {
        Automations.createWorkflow(app, normalizeFlow(mapOf("name" to "Raport", "nodes" to listOf(mapOf("id" to "a", "kind" to "agent", "config" to mapOf("task" to "x"))))))
        open()
        tap("HermesChatAgentPicture")
        tap("HermesAgentTab_Automations")
        shot("40-agent-rutine")
        tap("HermesAutomationsTab1")
        shot("41-agent-workflow")
        compose.onAllNodesWithTag("HermesAutomationRow_Raport").assertCountEquals(1)
        tap("HermesAutomationRow_Raport")
        compose.onNodeWithTag("HermesWorkflowCanvas").assertIsDisplayed()
        tap("HermesShellBack")
        tap("HermesShellBack")
        // Closing Automations returns to the agent's page it was opened from.
        compose.onNodeWithTag("HermesAgentPage").assertIsDisplayed()
        tap("HermesAutomationsTab0")
        tap("HermesAgentNewAutomation")
        compose.onNodeWithTag("HermesRoutineCreate").assertExists()
    }
}
