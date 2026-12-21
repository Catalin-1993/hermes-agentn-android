package com.mobilefork.hermesagent.ui.automations

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilefork.hermesagent.automations.FlowDoc
import com.mobilefork.hermesagent.automations.FlowEdge
import com.mobilefork.hermesagent.automations.FlowNode
import com.mobilefork.hermesagent.automations.FlowViewport
import com.mobilefork.hermesagent.automations.NodeKind
import com.mobilefork.hermesagent.automations.StepStatus
import com.mobilefork.hermesagent.automations.canConnect
import com.mobilefork.hermesagent.ui.i18n.LocalAutomationWords
import com.mobilefork.hermesagent.ui.theme.LocalHermesGlassTokens
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal const val CANVAS_MIN_ZOOM = 0.25f
internal const val CANVAS_MAX_ZOOM = 2f
private const val READABLE_ZOOM = 0.55f

/**
 * How the document stands on the screen. Brain on the Mac draws a flow from left to right; on a phone held
 * upright it runs from top to bottom, so its cards stay large enough to read. Only the drawing turns: the
 * document keeps the Mac's positions, and a step moved here is moved there as well.
 */
internal class FlowFrame(val upright: Boolean) {
    fun rectOf(node: FlowNode): Rect {
        val at = if (upright) Offset(node.y * ACROSS, node.x * DOWN) else Offset(node.x, node.y)
        // A shape is a frame around steps: turned, it still holds the same ones.
        val size = if (upright && node.kind == NodeKind.Shape) {
            Size(
                max(60f, (node.h - FlowNode.CARD_H) * ACROSS + FlowNode.CARD_W),
                max(40f, (node.w - FlowNode.CARD_W) * DOWN + FlowNode.CARD_H),
            )
        } else Size(node.width, node.height)
        return Rect(at, size)
    }

    /** A move of the finger, as a move in the document. */
    fun toDocument(dx: Float, dy: Float): Offset = if (upright) Offset(dy / DOWN, dx / ACROSS) else Offset(dx, dy)

    fun portOf(node: FlowNode, port: String): Offset {
        val r = rectOf(node)
        return if (upright) when (port) {
            "in" -> Offset(r.center.x, r.top)
            "yes" -> Offset(r.left + r.width * 0.27f, r.bottom)
            "no" -> Offset(r.left + r.width * 0.73f, r.bottom)
            else -> Offset(r.center.x, r.bottom)
        } else when (port) {
            "in" -> Offset(r.left, r.center.y)
            "yes" -> Offset(r.right, r.top + r.height * 0.3f)
            "no" -> Offset(r.right, r.top + r.height * 0.74f)
            else -> Offset(r.right, r.center.y)
        }
    }

    fun endsOf(doc: FlowDoc, edge: FlowEdge): Pair<Offset, Offset>? {
        val source = doc.node(edge.source) ?: return null
        val target = doc.node(edge.target) ?: return null
        return portOf(source, if (source.kind == NodeKind.Condition) edge.branch ?: "yes" else "out") to portOf(target, "in")
    }

    private companion object {
        /** A row of the document (136 to 160 apart) becomes a column a card wide; a column (340 to 360) a row a card tall. */
        const val ACROSS = 2.15f
        const val DOWN = 0.47f
    }
}

/** The view that shows the steps in the band between the top and the bottom controls, as large as stays readable. */
internal fun fitView(doc: FlowDoc, frame: FlowFrame, width: Float, height: Float, top: Float, bottom: Float): FlowViewport {
    val rects = doc.nodes.map(frame::rectOf)
    val minX = rects.minOf { it.left }
    val maxX = rects.maxOf { it.right }
    val minY = rects.minOf { it.top }
    val maxY = rects.maxOf { it.bottom }
    val band = max(1f, height - top - bottom)
    val whole = minOf(1f, (width - 40f) / (maxX - minX), (band - 24f) / (maxY - minY))
    val zoom = whole.coerceAtLeast(READABLE_ZOOM)
    // What cannot fit starts from its first step instead of its middle.
    fun place(from: Float, to: Float, start: Float, space: Float) =
        if ((to - from) * zoom <= space) start + space / 2 - (from + to) / 2 * zoom else start + 20f - from * zoom
    return FlowViewport(place(minX, maxX, 0f, width), place(minY, maxY, top, band), zoom)
}

/**
 * The workflow canvas: an endless dotted board with the steps on it. One finger moves the board, two zoom it;
 * a step is dragged by its card and opens its settings with a tap. A step's dot on the right adds or links the
 * next step. While a run is shown, each card carries its status and the links it took light up.
 */
@Composable
internal fun WorkflowCanvas(
    doc: FlowDoc,
    frame: FlowFrame,
    view: FlowViewport,
    onView: (FlowViewport) -> Unit,
    selected: String?,
    selectedEdge: String?,
    linkingFrom: Pair<String, String?>?,
    status: Map<String, StepStatus>,
    problems: Set<String>,
    agentLabel: (String) -> String,
    workflowName: (String) -> String,
    onTapNode: (FlowNode) -> Unit,
    onTapPort: (FlowNode, String?) -> Unit,
    onTapEdge: (FlowEdge) -> Unit,
    onTapBoard: () -> Unit,
    onMoveStart: () -> Unit,
    onMove: (String, Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val current by rememberUpdatedState(view)
    val change by rememberUpdatedState(onView)
    val tapBoard by rememberUpdatedState(onTapBoard)
    val gridColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.11f)
    val edgeColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.34f)
    val accent = MaterialTheme.colorScheme.primary
    val done = statusTone("succeeded")
    val failed = MaterialTheme.colorScheme.error
    Box(
        modifier = modifier
            .clipToBounds()
            .drawBehind {
                val step = 24f * density * view.zoom
                if (step < 7f) return@drawBehind
                val radius = max(1f, 1.1f * density * view.zoom)
                var x = ((view.x * density) % step + step) % step
                while (x < size.width) {
                    var y = ((view.y * density) % step + step) % step
                    while (y < size.height) {
                        drawCircle(gridColor, radius, Offset(x, y))
                        y += step
                    }
                    x += step
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val v = current
                    val next = (v.zoom * zoom).coerceIn(CANVAS_MIN_ZOOM, CANVAS_MAX_ZOOM)
                    val cx = centroid.x / density
                    val cy = centroid.y / density
                    val scale = next / v.zoom
                    change(FlowViewport(cx - (cx - v.x) * scale + pan.x / density, cy - (cy - v.y) * scale + pan.y / density, next))
                }
            }
            .pointerInput(Unit) { detectTapGestures { tapBoard() } }
            .testTag("HermesWorkflowCanvas"),
    ) {
        // Everything below stands in canvas units and is moved and scaled together; it may stand anywhere outside its box.
        Box(
            Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).graphicsLayer {
                translationX = view.x * density
                translationY = view.y * density
                scaleX = view.zoom
                scaleY = view.zoom
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) {
            doc.nodes.filter { it.kind.visual }.forEach { node ->
                VisualItem(node, frame, selected == node.id, onTapNode, onMoveStart, onMove)
            }
            Canvas(Modifier.size(1.dp)) {
                doc.edges.forEach { edge ->
                    val (from, to) = frame.endsOf(doc, edge) ?: return@forEach
                    val source = status[edge.source]
                    val target = status[edge.target]
                    val taken = source == StepStatus.succeeded && target != null && target != StepStatus.skipped && target != StepStatus.pending
                    val color = when {
                        selectedEdge == edge.id -> accent
                        taken && target == StepStatus.failed -> failed
                        taken -> done
                        else -> edgeColor
                    }
                    drawEdge(from, to, color, if (selectedEdge == edge.id) 2.6f else 2f, dashed = target == StepStatus.running && taken, upright = frame.upright)
                }
            }
            doc.edges.forEach { edge ->
                val (from, to) = frame.endsOf(doc, edge) ?: return@forEach
                val middle = Offset((from.x + to.x) / 2, (from.y + to.y) / 2)
                EdgeHandle(middle, selectedEdge == edge.id) { onTapEdge(edge) }
            }
            doc.nodes.filterNot { it.kind.visual }.forEach { node ->
                val linkable = linkingFrom != null && canConnect(doc, linkingFrom.first, node.id)
                StepCard(
                    node = node,
                    frame = frame,
                    selected = selected == node.id || linkable,
                    dimmed = linkingFrom != null && !linkable && linkingFrom.first != node.id || status[node.id] == StepStatus.skipped,
                    status = status[node.id],
                    problem = node.id in problems,
                    summary = LocalAutomationWords.current.summary(node, agentLabel, workflowName),
                    linking = linkingFrom?.takeIf { it.first == node.id }?.second ?: linkingFrom?.takeIf { it.first == node.id }?.let { "out" },
                    onTap = { onTapNode(node) },
                    onTapPort = { port -> onTapPort(node, port) },
                    onMoveStart = onMoveStart,
                    onMove = { dx, dy -> frame.toDocument(dx, dy).let { onMove(node.id, it.x, it.y) } },
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEdge(from: Offset, to: Offset, color: Color, width: Float, dashed: Boolean, upright: Boolean) {
    fun px(offset: Offset) = Offset(offset.x * density, offset.y * density)
    val a = px(from)
    val b = px(to)
    val bend = max(24f * density, abs(if (upright) b.y - a.y else b.x - a.x) * 0.45f)
    val path = Path().apply {
        moveTo(a.x, a.y)
        if (upright) cubicTo(a.x, a.y + bend, b.x, b.y - bend, b.x, b.y) else cubicTo(a.x + bend, a.y, b.x - bend, b.y, b.x, b.y)
    }
    drawPath(path, color, style = Stroke(width * density, cap = StrokeCap.Round, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f * density, 6f * density)) else null))
    // The arrow's head, pointing into the card.
    val head = Path().apply {
        moveTo(b.x, b.y)
        if (upright) {
            lineTo(b.x - 5.5f * density, b.y - 10f * density)
            lineTo(b.x + 5.5f * density, b.y - 10f * density)
        } else {
            lineTo(b.x - 10f * density, b.y - 5.5f * density)
            lineTo(b.x - 10f * density, b.y + 5.5f * density)
        }
        close()
    }
    drawPath(head, color)
}

@Composable
private fun EdgeHandle(at: Offset, selected: Boolean, onTap: () -> Unit) {
    val words = LocalAutomationWords.current
    val size = if (selected) 24f else 18f
    val tone = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    Box(
        Modifier
            .offset((at.x - size / 2).dp, (at.y - size / 2).dp)
            .size(size.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.5.dp, tone, CircleShape)
            .pointerInput(Unit) { detectTapGestures { onTap() } }
            .semantics { contentDescription = words.linkSelected; onClick { onTap(); true } }
            .testTag("HermesWorkflowEdge"),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Outlined.Close, contentDescription = null, tint = tone, modifier = Modifier.size(14.dp))
        else Box(Modifier.size(5.dp).clip(CircleShape).background(tone))
    }
}

/** A long drag moves a node; what it moves by is already in canvas units, because the node stands inside the scaled layer. */
private fun Modifier.nodeDrag(density: Float, onStart: () -> Unit, onMove: (Float, Float) -> Unit) = pointerInput(Unit) {
    detectDragGestures(onDragStart = { onStart() }) { change, amount ->
        change.consume()
        onMove(amount.x / density, amount.y / density)
    }
}

@Composable
private fun StepCard(
    node: FlowNode,
    frame: FlowFrame,
    selected: Boolean,
    dimmed: Boolean,
    status: StepStatus?,
    problem: Boolean,
    summary: String,
    linking: String?,
    onTap: () -> Unit,
    onTapPort: (String?) -> Unit,
    onMoveStart: () -> Unit,
    onMove: (Float, Float) -> Unit,
) {
    val words = LocalAutomationWords.current
    val density = LocalDensity.current.density
    val tone = kindTone(node.kind)
    val shape = RoundedCornerShape(16.dp)
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = LocalHermesGlassTokens.current.mutedText
    val border = when {
        selected -> MaterialTheme.colorScheme.primary
        status != null && status != StepStatus.pending -> statusTone(status.name).copy(alpha = 0.7f)
        else -> onSurface.copy(alpha = 0.12f)
    }
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onMoveStart)
    val move by rememberUpdatedState(onMove)
    val rect = frame.rectOf(node)
    Box(Modifier.offset(rect.left.dp, rect.top.dp).size(rect.width.dp, rect.height.dp).alpha(if (dimmed) 0.5f else 1f)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { shadowElevation = 5f * density; this.shape = shape; clip = false; ambientShadowColor = Color.Black.copy(alpha = 0.25f); spotShadowColor = Color.Black.copy(alpha = 0.25f) }
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(if (selected) 2.dp else 1.dp, border, shape)
                .nodeDrag(density, { start() }, { dx, dy -> move(dx, dy) })
                .pointerInput(Unit) { detectTapGestures { tap() } }
                .semantics { contentDescription = "${words.kind(node.kind)}: ${words.label(node)}"; onClick { tap(); true } }
                .padding(horizontal = 14.dp, vertical = 11.dp)
                .testTag("HermesWorkflowNode_${node.kind.key}"),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                KindTile(node.icon(), tone, 32.dp)
                Column(Modifier.weight(1f)) {
                    Text(words.kind(node.kind).uppercase(words.locale), fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.6.sp, fontWeight = FontWeight.SemiBold, color = muted, maxLines = 1)
                    Text(words.label(node), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (status != null && status != StepStatus.pending) StatusMark(status.name, 17.dp)
                else if (problem) Icon(Icons.Outlined.WarningAmber, contentDescription = words.problems, tint = Color(0xFFE0A526), modifier = Modifier.size(17.dp))
            }
            Text(summary, fontSize = 12.5.sp, lineHeight = 17.sp, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (node.kind != NodeKind.Trigger) PortDot(node, frame, "in", null, active = false, onTap = null)
        if (node.kind == NodeKind.Condition) {
            PortDot(node, frame, "yes", words.yes, active = linking == "yes") { onTapPort("yes") }
            PortDot(node, frame, "no", words.no, active = linking == "no") { onTapPort("no") }
        } else {
            PortDot(node, frame, "out", null, active = linking == "out") { onTapPort(null) }
        }
    }
}

/** A step's dot. The ones on the right take a finger: they add the next step or link to one. */
@Composable
private fun PortDot(node: FlowNode, frame: FlowFrame, port: String, label: String?, active: Boolean, onTap: (() -> Unit)?) {
    val words = LocalAutomationWords.current
    val at = frame.portOf(node, port) - frame.rectOf(node).topLeft
    val touch: Dp = if (onTap != null) 34.dp else 12.dp
    val tone = when (port) { "yes" -> statusTone("succeeded"); "no" -> MaterialTheme.colorScheme.error; else -> if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f) }
    val tapped by rememberUpdatedState(onTap)
    Box(
        Modifier
            .offset { IntOffset(((at.x.dp - touch / 2).toPx()).roundToInt(), ((at.y.dp - touch / 2).toPx()).roundToInt()) }
            .size(touch)
            .then(if (onTap != null) Modifier.pointerInput(Unit) { detectTapGestures { tapped?.invoke() } }.semantics { contentDescription = words.addSteps + (label?.let { " · $it" } ?: ""); onClick { tapped?.invoke(); true } }.testTag("HermesWorkflowPort_${port}_${node.kind.key}") else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val dot = if (onTap != null) 18.dp else 10.dp
        Box(
            Modifier.size(dot).clip(CircleShape).background(if (active) tone else MaterialTheme.colorScheme.surface).border(1.5.dp, tone, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (onTap != null) Icon(Icons.Outlined.Add, contentDescription = null, tint = if (active) MaterialTheme.colorScheme.surface else tone, modifier = Modifier.size(12.dp))
        }
        if (label != null) {
            Text(
                label, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold, color = tone,
                modifier = Modifier.wrapContentSize(unbounded = true).offset(x = 22.dp, y = if (frame.upright) 4.dp else (-13).dp).clip(RoundedCornerShape(50)).background(tone.copy(alpha = 0.13f)).padding(horizontal = 5.dp),
                softWrap = false,
            )
        }
    }
}

@Composable
private fun VisualItem(node: FlowNode, frame: FlowFrame, selected: Boolean, onTap: (FlowNode) -> Unit, onMoveStart: () -> Unit, onMove: (String, Float, Float) -> Unit) {
    val density = LocalDensity.current.density
    val words = LocalAutomationWords.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val tone = when (node.text("color")) {
        "yellow" -> Color(0xFFE0A526); "green" -> Color(0xFF2E9E62); "blue" -> Color(0xFF3F84F0); "purple" -> Color(0xFF9466EE)
        "red" -> Color(0xFFD9483B); "orange" -> Color(0xFFEE8A2E); else -> LocalHermesGlassTokens.current.mutedText
    }
    val tap by rememberUpdatedState(onTap)
    val rect = frame.rectOf(node)
    val outline = if (selected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier
    Box(
        Modifier
            .offset(rect.left.dp, rect.top.dp)
            .size(rect.width.dp, rect.height.dp)
            .then(outline)
            .nodeDrag(density, onMoveStart) { dx, dy -> frame.toDocument(dx, dy).let { onMove(node.id, it.x, it.y) } }
            .pointerInput(Unit) { detectTapGestures { tap(node) } }
            .testTag("HermesWorkflowNode_${node.kind.key}"),
    ) {
        when (node.kind) {
            NodeKind.Note -> Text(
                node.text("text").ifBlank { words.kind(node.kind) }, fontSize = 13.sp, lineHeight = 18.sp, color = onSurface,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(tone.copy(alpha = 0.2f)).padding(12.dp),
            )
            NodeKind.Text -> Text(node.text("text").ifBlank { words.kind(node.kind) }, fontSize = node.int("size").sp, lineHeight = (node.int("size") * 1.15f).sp, fontWeight = FontWeight.SemiBold, color = onSurface)
            else -> {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Stroke(1.5.dp.toPx(), pathEffect = if (node.text("color") == "default") PathEffect.dashPathEffect(floatArrayOf(18f, 14f)) else null)
                    val line = tone.copy(alpha = 0.6f)
                    val fill = tone.copy(alpha = 0.06f)
                    when (node.text("shape")) {
                        "ellipse" -> { drawOval(fill); drawOval(line, style = stroke) }
                        "diamond" -> {
                            val path = Path().apply { moveTo(size.width / 2, 0f); lineTo(size.width, size.height / 2); lineTo(size.width / 2, size.height); lineTo(0f, size.height / 2); close() }
                            drawPath(path, fill); drawPath(path, line, style = stroke)
                        }
                        else -> {
                            val corner = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx())
                            drawRoundRect(fill, cornerRadius = corner); drawRoundRect(line, cornerRadius = corner, style = stroke)
                        }
                    }
                }
                Text(node.text("label"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = LocalHermesGlassTokens.current.mutedText, modifier = Modifier.padding(12.dp))
            }
        }
    }
}
