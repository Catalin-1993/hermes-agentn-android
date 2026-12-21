package com.mobilefork.hermesagent.ui.automations

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CallMade
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.automations.Automations
import com.mobilefork.hermesagent.automations.FlowDoc
import com.mobilefork.hermesagent.automations.FlowNode
import com.mobilefork.hermesagent.automations.FlowStarterWords
import com.mobilefork.hermesagent.automations.FlowViewport
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.addNode
import com.mobilefork.hermesagent.automations.canConnect
import com.mobilefork.hermesagent.automations.connect
import com.mobilefork.hermesagent.automations.duplicateNode
import com.mobilefork.hermesagent.automations.exportFlow
import com.mobilefork.hermesagent.automations.flowProblems
import com.mobilefork.hermesagent.automations.newFlowId
import com.mobilefork.hermesagent.automations.newNode
import com.mobilefork.hermesagent.automations.patchConfig
import com.mobilefork.hermesagent.automations.removeNode
import com.mobilefork.hermesagent.automations.updateNode
import com.mobilefork.hermesagent.data.AgentStore
import com.mobilefork.hermesagent.ui.i18n.AutomationWords
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.shell.ShellPageMargin
import com.mobilefork.hermesagent.ui.shell.ShellRoundButton
import com.mobilefork.hermesagent.ui.shell.ShellSegmentedTabs
import com.mobilefork.hermesagent.ui.theme.DropdownMenu
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import com.mobilefork.hermesagent.ui.theme.hermesGlassSurface
import kotlinx.coroutines.delay

/**
 * The open document and its history. Every change is one undo, except typing, which is one for as long as the
 * same field is typed in ([edit] with record = false right after another).
 */
@Stable
internal class FlowEditor(doc: FlowDoc) {
    var doc by mutableStateOf(doc)
        private set
    private val past = mutableStateListOf<FlowDoc>()
    private val future = mutableStateListOf<FlowDoc>()
    private var typing = false
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun checkpoint() {
        past += doc
        if (past.size > 100) past.removeAt(0)
        future.clear()
        typing = false
    }

    fun edit(record: Boolean = true, change: (FlowDoc) -> FlowDoc) {
        val next = change(doc)
        if (next == doc) return
        if (record || !typing) checkpoint()
        typing = !record
        doc = next
    }

    /** Moves as part of a drag whose start was already a checkpoint. */
    fun move(change: (FlowDoc) -> FlowDoc) {
        doc = change(doc)
    }

    fun undo() {
        val last = past.removeLastOrNull() ?: return
        future += doc
        doc = last
        typing = false
    }

    fun redo() {
        val next = future.removeLastOrNull() ?: return
        past += doc
        doc = next
        typing = false
    }

    fun replace(next: FlowDoc) {
        checkpoint()
        doc = next
    }
}

private data class AddRequest(val after: String?, val branch: String?)

/** One open workflow: its bar, its canvas and, in a sheet, a step's settings, the runs and the versions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkflowEditor(workflowId: String, memory: AssistMemory, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val store = remember { Automations.store(context) }
    val record = remember(workflowId) { store.workflow(workflowId) }
    val revision by store.revision.collectAsState()
    if (record == null || remember(revision) { store.workflow(workflowId) } == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val editor = remember(workflowId) { FlowEditor(record.doc) }
    val doc = editor.doc
    val problems = remember(doc) { flowProblems(doc) }
    val agents = remember { AgentStore(context).list() }
    val names = remember(revision) { store.workflows().associate { it.id to it.doc.name } }
    var saved by remember { mutableStateOf(record.doc) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedEdge by remember { mutableStateOf<String?>(null) }
    var linking by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var adding by remember { mutableStateOf<AddRequest?>(null) }
    var panel by rememberSaveable { mutableStateOf<Int?>(null) }
    var openRun by rememberSaveable { mutableStateOf<String?>(null) }
    var overlay by rememberSaveable { mutableStateOf(true) }
    // The board opens framed for this screen; the document keeps the view the Mac left it with.
    var view by remember(workflowId) { mutableStateOf<FlowViewport?>(null) }
    var upright by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }

    LaunchedEffect(doc) {
        if (doc == saved) return@LaunchedEffect
        delay(500)
        Automations.saveWorkflow(context, workflowId, doc)
        saved = doc
    }
    DisposableEffect(workflowId) {
        onDispose {
            // What was typed right before leaving is kept too.
            if (editor.doc != saved && store.workflow(workflowId) != null) Automations.saveWorkflow(context, workflowId, editor.doc)
        }
    }

    val askToNotify = rememberNotificationAsk()
    fun run(mode: String, nodeId: String? = null) {
        askToNotify()
        Automations.saveWorkflow(context, workflowId, editor.doc)
        saved = editor.doc
        runCatching { Automations.runWorkflow(context, workflowId, mode, nodeId) }
            .onSuccess {
                selected = null
                openRun = it
                overlay = true
                panel = 1
            }
            .onFailure { Toast.makeText(context, it.message ?: words.assistFailed, Toast.LENGTH_LONG).show() }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(exportFlow(editor.doc).toByteArray()) } }
            .onSuccess { Toast.makeText(context, words.exported, Toast.LENGTH_LONG).show() }
            .onFailure { Toast.makeText(context, it.message ?: it.javaClass.simpleName, Toast.LENGTH_LONG).show() }
    }
    val status = remember(revision, openRun, overlay) {
        if (!overlay || openRun == null) emptyMap() else store.run(openRun!!)?.steps?.associate { it.nodeId to it.status }.orEmpty()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth.value
        val height = maxHeight.value
        val top = 76f
        val bottom = 160f
        val frame = remember(width < height) { FlowFrame(upright = width < height) }
        fun framed(shown: FlowDoc) = fitView(shown, frame, width, height, top, bottom)
        val board = view?.takeIf { upright == frame.upright } ?: framed(doc)
        LaunchedEffect(frame) {
            view = framed(doc)
            upright = frame.upright
        }
        // A step just added, or picked from a problem, slides into sight.
        LaunchedEffect(selected) {
            val rect = doc.node(selected)?.let(frame::rectOf) ?: return@LaunchedEffect
            val x = rect.left * board.zoom + board.x
            val y = rect.top * board.zoom + board.y
            val seen = x >= 8f && x + rect.width * board.zoom <= width - 8f && y >= top && y + rect.height * board.zoom <= height * 0.45f
            if (!seen) view = board.copy(x = width / 2 - rect.center.x * board.zoom, y = top + 24f - rect.top * board.zoom)
        }
        WorkflowCanvas(
            doc = doc, frame = frame, view = board, onView = { view = it },
            selected = selected, selectedEdge = selectedEdge, linkingFrom = linking, status = status,
            problems = problems.mapTo(mutableSetOf()) { it.nodeId },
            agentLabel = { name -> name.ifBlank { words.mainAgent } },
            workflowName = { id -> names[id] ?: words.chosenWorkflow },
            onTapNode = { node ->
                val from = linking
                selectedEdge = null
                when {
                    from == null -> { selected = node.id; panel = 0 }
                    canConnect(doc, from.first, node.id) -> { editor.edit { it.connect(from.first, node.id, from.second) }; linking = null }
                    else -> linking = null
                }
            },
            onTapPort = { node, port -> if (linking != null) linking = null else adding = AddRequest(node.id, port) },
            onTapEdge = { edge -> if (selectedEdge == edge.id) { editor.edit { d -> d.copy(edges = d.edges.filterNot { it.id == edge.id }) }; selectedEdge = null } else selectedEdge = edge.id },
            onTapBoard = { linking = null; selectedEdge = null; selected = null },
            onMoveStart = editor::checkpoint,
            onMove = { id, dx, dy -> editor.move { d -> d.updateNode(id) { it.copy(x = it.x + dx, y = it.y + dy) } } },
            modifier = Modifier.fillMaxSize(),
        )
        EditorBar(
            name = doc.name, saving = doc != saved, onBack = onBack, onRename = { renaming = true },
            onRun = { run("all") }, onSettings = { selected = null; panel = 0 },
            menu = {
                Box {
                    BarButton(Icons.Outlined.MoreHoriz, words.more, "HermesWorkflowMore") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(16.dp)) {
                        DropdownMenuItem(text = { Text(words.runs) }, onClick = { menu = false; selected = null; panel = 1 }, modifier = Modifier.testTag("HermesWorkflowMenuRuns"))
                        DropdownMenuItem(text = { Text(words.versions) }, onClick = { menu = false; selected = null; panel = 2 }, modifier = Modifier.testTag("HermesWorkflowMenuVersions"))
                        DropdownMenuItem(text = { Text(words.duplicateWorkflow) }, onClick = {
                            menu = false
                            Automations.duplicateWorkflow(context, workflowId, "(2)")?.let { onOpen(AutomationTarget.workflow(it.id)) }
                        })
                        DropdownMenuItem(text = { Text(words.export) }, onClick = {
                            menu = false
                            exporter.launch(doc.name.replace(Regex("[\\\\/:*?\"<>|]+"), "-").ifBlank { "workflow" } + ".workflow.json")
                        })
                        DropdownMenuItem(text = { Text(words.deleteWorkflow, color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; confirmDelete = true }, modifier = Modifier.testTag("HermesWorkflowMenuDelete"))
                    }
                }
            },
        )
        val banner = when {
            linking != null -> words.linkPick
            selectedEdge != null -> words.linkSelected
            else -> null
        }
        if (banner != null) {
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 66.dp).hermesGlassSurface(RoundedCornerShape(50), shadowRadius = 10.dp).padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(banner, style = MaterialTheme.typography.labelLarge)
                if (linking != null) TextButton(onClick = { linking = null }) { Text(words.cancel) }
                else TextButton(onClick = {
                    editor.edit { d -> d.copy(edges = d.edges.filterNot { it.id == selectedEdge }) }
                    selectedEdge = null
                }, modifier = Modifier.testTag("HermesWorkflowDeleteLink")) { Text(words.deleteLink, color = MaterialTheme.colorScheme.error) }
            }
        }
        // The board's own controls, clear of the chat bar; they make room for what the bar has to say.
        val barSpeaks = memory.busy || memory.reply != null
        if (!barSpeaks) Column(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = ShellPageMargin, bottom = 82.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End,
        ) {
            Row(Modifier.hermesGlassSurface(RoundedCornerShape(50), shadowRadius = 10.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallTool(Icons.Outlined.Undo, words.undo, "HermesWorkflowUndo", editor.canUndo) { editor.undo() }
                SmallTool(Icons.Outlined.Redo, words.redo, "HermesWorkflowRedo", editor.canRedo) { editor.redo() }
                SmallTool(Icons.Outlined.Remove, words.zoomOut, "HermesWorkflowZoomOut") { view = zoomAt(board, 0.8f, width, height) }
                SmallTool(Icons.Outlined.FitScreen, words.fit, "HermesWorkflowFit") { view = framed(doc) }
                SmallTool(Icons.Outlined.Add, words.zoomIn, "HermesWorkflowZoomIn") { view = zoomAt(board, 1.25f, width, height) }
            }
        }
        if (!barSpeaks) Row(
            Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = ShellPageMargin, bottom = 82.dp)
                .clip(RoundedCornerShape(50)).clickable { adding = AddRequest(selected?.takeIf { id -> doc.node(id)?.kind?.visual == false } ?: lastStep(doc), null) }
                .hermesGlassSurface(RoundedCornerShape(50), shadowRadius = 10.dp).padding(horizontal = 14.dp, vertical = 11.dp).testTag("HermesWorkflowAdd"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            Text(words.add, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        AssistBar(
            memory = memory, current = doc, routine = null, onOpen = onOpen, modifier = Modifier.fillMaxSize(),
            onUpdatedWorkflow = { next -> editor.replace(next); selected = null; view = framed(next) },
        )
    }

    adding?.let { request ->
        AddStepSheet(
            after = doc.node(request.after)?.let(words::label), canLink = request.after != null && doc.steps.any { canConnect(doc, request.after, it.id) },
            onDismiss = { adding = null },
            onLink = { linking = request.after!! to request.branch; adding = null },
            onPick = { kind ->
                adding = null
                val id = newFlowId("n")
                // Without a step to follow, it stands near the top left of what is in sight.
                val seen = view ?: FlowViewport()
                val at = FlowFrame(upright).toDocument((40f - seen.x) / seen.zoom, (120f - seen.y) / seen.zoom)
                val node = newNode(kind, at.x, at.y, FlowStarterWords(words.answerLabel, words.textTitle), id)
                editor.edit { it.addNode(node, request.after.takeIf { kind.visual.not() }, request.branch) }
                selected = id
                panel = 0
            },
        )
    }
    if (panel != null) {
        ModalBottomSheet(
            onDismissRequest = { panel = null; selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.78f).dp).imePadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 40.dp).testTag("HermesWorkflowPanel"),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                val node = selected?.let(doc::node)
                if (node != null) {
                    NodeInspector(
                        workflowId = workflowId, node = node, problems = problems, agents = agents,
                        onPatch = { patch, recordStep -> editor.edit(recordStep) { it.patchConfig(node.id, patch) } },
                        onTitle = { title -> editor.edit(false) { d -> d.updateNode(node.id) { it.copy(title = title.take(120)) } } },
                        onRun = { mode -> run(mode, node.id) },
                        onDuplicate = { val id = newFlowId("n"); editor.edit { it.duplicateNode(node.id, id) }; selected = id },
                        onDelete = { editor.edit { it.removeNode(node.id) }; selected = null; panel = null },
                    )
                } else {
                    ShellSegmentedTabs(listOf(words.settings, words.runs, words.versions), panel ?: 0, { panel = it }, testTagPrefix = "HermesWorkflowTab")
                    when (panel) {
                        1 -> {
                            if (openRun != null) SwitchRow(words.showOnCanvas, "", overlay, { overlay = it }, "HermesWorkflowOverlay")
                            RunsPanel(ownerId = workflowId, routine = false, onOpenRun = { openRun = it }, openRun = openRun, onRun = { run("all") })
                        }
                        2 -> VersionsPanel(workflowId, onRestored = { restored -> editor.replace(restored); saved = restored })
                        else -> WorkflowInspector(doc, problems, onEdit = { next, step -> editor.edit(step) { next } }, onPickNode = { selected = it })
                    }
                }
            }
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(doc.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(words.rename) },
            text = { FormInput(name, { name = it.take(120) }, "HermesWorkflowRenameInput") },
            confirmButton = { TextButton(onClick = { editor.edit { it.copy(name = name.trim().ifEmpty { it.name }) }; renaming = false }) { Text(words.save) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(words.cancel) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(words.confirmDelete(doc.name)) },
            text = { Text(words.confirmDeleteHint) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; Automations.deleteWorkflow(context, workflowId) }, modifier = Modifier.testTag("HermesWorkflowDeleteConfirm")) { Text(words.delete, color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(words.cancel) } },
        )
    }
}

/** The step a new one goes after when none is selected: the end of the flow, so Add builds a line. */
private fun lastStep(doc: FlowDoc): String? =
    doc.nodes.filter { n -> !n.kind.visual && n.kind != NodeKind.Condition && doc.edges.none { it.source == n.id } }.maxByOrNull { it.x }?.id

private fun zoomAt(view: FlowViewport, factor: Float, width: Float, height: Float): FlowViewport {
    val zoom = (view.zoom * factor).coerceIn(CANVAS_MIN_ZOOM, CANVAS_MAX_ZOOM)
    val scale = zoom / view.zoom
    return FlowViewport(width / 2 - (width / 2 - view.x) * scale, height / 2 - (height / 2 - view.y) * scale, zoom)
}

@Composable
private fun EditorBar(name: String, saving: Boolean, onBack: () -> Unit, onRename: () -> Unit, onRun: () -> Unit, onSettings: () -> Unit, menu: @Composable () -> Unit) {
    val words = LocalAutomationWords.current
    Row(Modifier.fillMaxWidth().padding(horizontal = ShellPageMargin, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShellRoundButton(R.drawable.ic_ui_back, words.back, onBack, testTag = "HermesShellBack")
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = words.rename, onClick = onRename).padding(horizontal = 6.dp, vertical = 2.dp).testTag("HermesWorkflowTitle")) {
            Text(name.ifBlank { words.untitled }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (saving) "…" else words.saved, style = MaterialTheme.typography.labelSmall, color = LocalHermesGlassTokens.current.mutedText)
        }
        BarButton(Icons.Outlined.Tune, words.settings, "HermesWorkflowSettings", onClick = onSettings)
        menu()
        Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onRun).testTag("HermesWorkflowRun"), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.PlayArrow, contentDescription = words.run, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(23.dp))
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, tag: String, size: Dp = 42.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).hermesGlassSurface(CircleShape, shadowRadius = 10.dp).clip(CircleShape).clickable(onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SmallTool(icon: ImageVector, label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(42.dp).testTag(tag)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.3f))
    }
}

/** What can come next: the steps, linked right after the one the dot belongs to, and what only stands on the canvas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddStepSheet(after: String?, canLink: Boolean, onDismiss: () -> Unit, onLink: () -> Unit, onPick: (NodeKind) -> Unit) {
    val words = LocalAutomationWords.current
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 20.dp).testTag("HermesWorkflowAddSheet"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (after != null) Text(words.linkedAfter(after), style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            if (canLink) KindRow(Icons.Outlined.CallMade, MaterialTheme.colorScheme.primary, words.linkPickExisting, words.linkHint, "HermesWorkflowLinkExisting", onLink)
            AddLabel(words.addSteps)
            NodeKind.Steps.forEach { kind -> KindRow(kindIcon(kind), kindTone(kind), words.kind(kind), words.kindHint(kind), "HermesWorkflowAdd_${kind.key}") { onPick(kind) } }
            AddLabel(words.addVisual)
            NodeKind.Visuals.forEach { kind -> KindRow(kindIcon(kind), kindTone(kind), words.kind(kind), words.kindHint(kind), "HermesWorkflowAdd_${kind.key}") { onPick(kind) } }
        }
    }
}

@Composable
private fun AddLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.padding(start = 10.dp, top = 12.dp, bottom = 4.dp))
}

@Composable
private fun KindRow(icon: ImageVector, tone: androidx.compose.ui.graphics.Color, title: String, hint: String, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KindTile(icon, tone, 36.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = LocalHermesGlassTokens.current.mutedText)
        }
    }
}

/** Every kept version, newest first, with what it changed against the one before it, and a way back to it. */
@Composable
private fun VersionsPanel(workflowId: String, onRestored: (FlowDoc) -> Unit) {
    val words = LocalAutomationWords.current
    val context = LocalContext.current
    val store = remember { Automations.store(context) }
    val revision by store.revision.collectAsState()
    val versions = remember(revision) { store.versions(workflowId) }
    var restoring by remember { mutableStateOf<Int?>(null) }
    var shown by remember { mutableIntStateOf(-1) }
    val muted = LocalHermesGlassTokens.current.mutedText
    Text(words.versionsHint, style = MaterialTheme.typography.bodySmall, color = muted)
    versions.forEachIndexed { index, version ->
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f), modifier = Modifier.fillMaxWidth().testTag("HermesWorkflowVersion${version.version}")) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("v${version.version}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Text(ago(version.createdAt, words) + " · " + words.steps(version.doc.steps.size), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.weight(1f))
                    if (index == 0) Text(words.current, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(changesText(version.diff, words), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                if (shown == version.version) version.doc.nodes.filterNot { it.kind.visual }.forEach { node: FlowNode ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KindTile(node.icon(), kindTone(node.kind), 24.dp)
                        Text(words.label(node), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(if (shown == version.version) words.hideSteps else words.showSteps, { shown = if (shown == version.version) -1 else version.version }, "HermesVersionShow${version.version}")
                    if (index > 0) PillButton(words.restore, { restoring = version.version }, "HermesVersionRestore${version.version}")
                }
            }
        }
    }
    restoring?.let { version ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text(words.restoreTitle(version)) },
            text = { Text(words.restoreHint) },
            confirmButton = {
                TextButton(onClick = {
                    restoring = null
                    store.restoreVersion(workflowId, version)?.let {
                        onRestored(it.doc)
                        Automations.saveWorkflow(context, workflowId, it.doc)
                        Toast.makeText(context, words.restored(version), Toast.LENGTH_SHORT).show()
                    }
                }, modifier = Modifier.testTag("HermesVersionRestoreConfirm")) { Text(words.restore) }
            },
            dismissButton = { TextButton(onClick = { restoring = null }) { Text(words.cancel) } },
        )
    }
}

private fun changesText(diff: com.mobilefork.hermesagent.automations.FlowDiff, words: AutomationWords): String {
    if (diff.first) return words.firstVersion
    val parts = diff.added.map { "+ " + words.label(it) } + diff.removed.map { "− " + words.label(it) } + diff.changed.map { "~ " + words.label(it) } +
        listOfNotNull(
            words.linksAdded(diff.linksAdded).takeIf { diff.linksAdded > 0 }, words.linksRemoved(diff.linksRemoved).takeIf { diff.linksRemoved > 0 },
            words.renamed.takeIf { diff.renamed }, words.described.takeIf { diff.described },
        )
    return parts.joinToString(" · ").ifEmpty { words.noChange }
}
