package com.congthiep.ignorepointer.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.congthiep.ignorepointer.R
import com.congthiep.ignorepointer.di.AppGraph
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.ZoneShape
import com.congthiep.ignorepointer.domain.model.ZoneStyle
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/** Sides of a zone moved by a resize handle. */
private data class Sides(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean)

private val HANDLES = listOf(
    Sides(true, true, false, false), Sides(false, true, false, false), Sides(false, true, true, false),
    Sides(true, false, false, false), Sides(false, false, true, false),
    Sides(true, false, false, true), Sides(false, false, false, true), Sides(false, false, true, true),
)

private sealed interface Drag {
    val id: String

    data class Move(override val id: String) : Drag
    data class Resize(override val id: String, val sides: Sides) : Drag
    data class Draw(override val id: String, val anchor: Offset) : Drag
}

/** Visual + shape settings applied to new zones ("brush") or to the selected zone. */
private data class Look(
    val shape: ZoneShape = ZoneShape.RECT,
    val style: ZoneStyle = ZoneStyle.TINT,
    val color: Int = BlockZone.DEFAULT_COLOR,
    val opacity: Float = BlockZone.DEFAULT_OPACITY,
) {
    fun applyTo(z: BlockZone) = z.copy(shape = shape, style = style, color = color, opacity = opacity)

    companion object {
        fun of(z: BlockZone) = Look(z.shape, z.style, z.color, z.opacity)
    }
}

private val PALETTE = listOf(
    0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFF212121, 0xFFFFFFFF,
).map { it.toInt() }

/** Each zone is one overlay window; this keeps low-end devices responsive. */
private const val MAX_ZONES = 20

/** Edges closer than this (fraction of the screen) snap to the screen border. */
private const val SNAP = 0.015f

/** Freshly drawn zones smaller than this in either direction are treated as an accidental swipe. */
private const val MIN_DRAWN = 0.03f

private val FROSTED = Color(0xFFE1E4E8)

@Composable
fun EditorScreen(graph: AppGraph, profileId: String, onDone: () -> Unit) {
    val settings = graph.collectSettings() ?: return
    val profile = settings.profiles.firstOrNull { it.id == profileId } ?: return
    EditorContent(graph, profileId, profile.zones, onDone)
}

@Composable
private fun EditorContent(
    graph: AppGraph,
    profileId: String,
    initial: List<BlockZone>,
    onDone: () -> Unit,
) {
    EditorWindowEffect(graph)

    val zones = remember { mutableStateListOf<BlockZone>().apply { addAll(initial) } }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var toolbarOnTop by remember { mutableStateOf(false) }
    var toolbarMinimized by remember { mutableStateOf(false) }
    var optionsOpen by remember { mutableStateOf(false) }
    var brush by remember { mutableStateOf(initial.lastOrNull()?.let(Look::of) ?: Look()) }
    val density = LocalDensity.current
    val handleHitPx = with(density) { 32.dp.toPx() }
    val handleDrawPx = with(density) { 9.dp.toPx() }
    val roundedPx = with(density) { 20.dp.toPx() }
    val textMeasurer = rememberTextMeasurer()
    val resources = LocalResources.current
    val blurAvailable = rememberBlurAvailable()

    val selected = zones.firstOrNull { it.id == selectedId }
    val currentLook = selected?.let(Look::of) ?: brush

    fun nextLabel(): String {
        val used = zones.map { it.label }.toSet()
        return generateSequence(1) { it + 1 }.map { resources.getString(R.string.zone_default_label, it) }.first { it !in used }
    }

    fun toFraction(p: Offset) = Offset(
        (p.x / canvasSize.width).coerceIn(0f, 1f).snapped(),
        (p.y / canvasSize.height).coerceIn(0f, 1f).snapped(),
    )

    fun updateLook(transform: (Look) -> Look) {
        val look = transform(currentLook)
        brush = look
        val index = zones.indexOfFirst { it.id == selectedId }
        if (index >= 0) {
            var z = look.applyTo(zones[index])
            if (z.shape == ZoneShape.CIRCLE) z = z.squared(canvasSize)
            zones[index] = z
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF1E1F22))
            .onSizeChanged { size ->
                canvasSize = size
                for (i in zones.indices) if (zones[i].shape == ZoneShape.CIRCLE) zones[i] = zones[i].squared(size)
            }
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    selectedId = zones.lastOrNull { it.containsPx(pos, canvasSize) }?.id
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pos ->
                        drag = hitTest(zones, selectedId, pos, canvasSize, handleHitPx) ?: if (zones.size >= MAX_ZONES) null else run {
                            val anchor = toFraction(pos)
                            val zone = brush.applyTo(
                                BlockZone(UUID.randomUUID().toString(), nextLabel(), anchor.x, anchor.y, anchor.x, anchor.y),
                            )
                            zones.add(zone)
                            Drag.Draw(zone.id, anchor)
                        }
                        selectedId = drag?.id
                    },
                    onDragEnd = {
                        val d = drag
                        if (d is Drag.Draw) {
                            val z = zones.firstOrNull { it.id == d.id }
                            if (z != null && (z.right - z.left < MIN_DRAWN || z.bottom - z.top < MIN_DRAWN)) {
                                zones.remove(z)
                                selectedId = null
                            }
                        }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                    onDrag = { change, amount ->
                        change.consume()
                        val d = drag ?: return@detectDragGestures
                        if (canvasSize.width == 0 || canvasSize.height == 0) return@detectDragGestures
                        val index = zones.indexOfFirst { it.id == d.id }
                        if (index < 0) return@detectDragGestures
                        val z = zones[index]
                        val p = toFraction(change.position)
                        val circle = z.shape == ZoneShape.CIRCLE
                        zones[index] = when (d) {
                            is Drag.Move -> z.moved(amount.x / canvasSize.width, amount.y / canvasSize.height)
                            is Drag.Resize -> if (circle) {
                                val anchor = Offset(if (d.sides.left) z.right else z.left, if (d.sides.top) z.bottom else z.top)
                                z.squareFrom(anchor, p, canvasSize, useX = d.sides.left || d.sides.right, useY = d.sides.top || d.sides.bottom)
                            } else {
                                z.resizedTo(d.sides, p)
                            }
                            is Drag.Draw -> if (circle) {
                                z.squareFrom(d.anchor, p, canvasSize, useX = true, useY = true)
                            } else {
                                z.copy(
                                    left = minOf(d.anchor.x, p.x),
                                    top = minOf(d.anchor.y, p.y),
                                    right = maxOf(d.anchor.x, p.x),
                                    bottom = maxOf(d.anchor.y, p.y),
                                )
                            }
                        }
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // 10% grid helps place zones precisely.
            for (i in 1..9) {
                val gx = size.width * i / 10f
                val gy = size.height * i / 10f
                val c = Color.White.copy(alpha = if (i == 5) 0.18f else 0.07f)
                drawLine(c, Offset(gx, 0f), Offset(gx, size.height))
                drawLine(c, Offset(0f, gy), Offset(size.width, gy))
            }
            zones.forEach { z ->
                val topLeft = Offset(z.left * size.width, z.top * size.height)
                val zoneSize = Size((z.right - z.left) * size.width, (z.bottom - z.top) * size.height)
                val isSelected = z.id == selectedId
                val zoneColor = Color(z.color)
                val alphaScale = if (z.enabled) 1f else 0.4f
                when (z.style) {
                    ZoneStyle.TINT -> drawZoneShape(z.shape, zoneColor.copy(alpha = z.opacity * alphaScale), topLeft, zoneSize, roundedPx)
                    ZoneStyle.BLUR -> {
                        drawZoneShape(z.shape, FROSTED.copy(alpha = 0.85f * alphaScale), topLeft, zoneSize, roundedPx)
                        drawZoneShape(z.shape, zoneColor.copy(alpha = z.opacity * 0.5f * alphaScale), topLeft, zoneSize, roundedPx)
                    }
                    ZoneStyle.INVISIBLE -> drawZoneShape(z.shape, Color.White.copy(alpha = 0.06f), topLeft, zoneSize, roundedPx)
                }
                drawZoneShape(
                    z.shape,
                    if (isSelected) Color.White else zoneColor.copy(alpha = 0.9f),
                    topLeft,
                    zoneSize,
                    roundedPx,
                    Stroke(
                        width = if (isSelected) 3.dp.toPx() else 1.5.dp.toPx(),
                        pathEffect = if (z.style == ZoneStyle.INVISIBLE) PathEffect.dashPathEffect(floatArrayOf(18f, 12f)) else null,
                    ),
                )
                val caption = "${z.label}  ${pct(z.right - z.left)}×${pct(z.bottom - z.top)}%"
                drawText(
                    textMeasurer,
                    caption,
                    topLeft + Offset(6.dp.toPx(), 4.dp.toPx()),
                    style = TextStyle(
                        color = if (z.style == ZoneStyle.BLUR) Color.Black else Color.White,
                        fontSize = 12.sp,
                    ),
                )
                if (isSelected) {
                    handlePoints(z, size.width, size.height).forEach { (_, p) ->
                        drawCircle(Color.White, handleDrawPx, p)
                        drawCircle(Color(0xFFE53935), handleDrawPx, p, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        }

        if (zones.isEmpty()) {
            Text(
                stringResource(R.string.editor_empty),
                Modifier.align(Alignment.Center).padding(32.dp),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
            )
        }

        val toolbarAlignment = if (toolbarOnTop) Alignment.TopCenter else Alignment.BottomCenter
        val toolbarModifier = Modifier
            .align(toolbarAlignment)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(8.dp)
        if (toolbarMinimized) {
            Surface(
                toolbarModifier,
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { toolbarMinimized = false }) { Text(stringResource(R.string.editor_show_tools)) }
                    TextButton(onClick = { toolbarOnTop = !toolbarOnTop }) { Text("⇅") }
                }
            }
        } else {
            Surface(
                toolbarModifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 4.dp,
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ZoneShape.entries.forEach { shape ->
                            val description = shapeLabel(shape)
                            OutlinedIconToggleButton(
                                checked = currentLook.shape == shape,
                                onCheckedChange = { updateLook { it.copy(shape = shape) } },
                                modifier = Modifier.semantics { contentDescription = description },
                            ) { ShapeIcon(shape) }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { optionsOpen = !optionsOpen }) {
                            Text(stringResource(if (optionsOpen) R.string.editor_less_options else R.string.editor_more_options))
                        }
                    }
                    if (optionsOpen) {
                        StyleOptions(
                            look = currentLook,
                            blurAvailable = blurAvailable,
                            onChange = ::updateLook,
                        )
                    }
                    Text(
                        when {
                            zones.size >= MAX_ZONES -> stringResource(R.string.editor_max_zones, MAX_ZONES)
                            selectedId == null -> stringResource(R.string.editor_hint_draw)
                            else -> stringResource(R.string.editor_hint_selected)
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selected != null) {
                            OutlinedButton(enabled = zones.size < MAX_ZONES, onClick = {
                                val copy = selected.copy(id = UUID.randomUUID().toString(), label = nextLabel()).moved(0.04f, 0.04f)
                                zones.add(copy)
                                selectedId = copy.id
                            }) { Text(stringResource(R.string.editor_duplicate)) }
                            OutlinedButton(onClick = {
                                zones.removeAll { it.id == selectedId }
                                selectedId = null
                            }) { Text(stringResource(R.string.editor_delete_zone)) }
                        } else {
                            OutlinedButton(enabled = zones.isNotEmpty(), onClick = { zones.clear() }) {
                                Text(stringResource(R.string.editor_clear_all))
                            }
                        }
                        TextButton(onClick = { toolbarOnTop = !toolbarOnTop }) {
                            Text(stringResource(if (toolbarOnTop) R.string.editor_toolbar_down else R.string.editor_toolbar_up))
                        }
                        TextButton(onClick = { toolbarMinimized = true }) { Text(stringResource(R.string.editor_hide_tools)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val result = zones.map { it.normalized() }
                            graph.updateSettings { s ->
                                val updated = s.updateProfile(profileId) { it.copy(zones = result) }
                                if (result.any { it.enabled }) updated.copy(masterEnabled = true, fullScreenActive = false) else updated
                            }
                            onDone()
                        }) { Text(stringResource(R.string.editor_save_enable)) }
                        TextButton(onClick = onDone) { Text(stringResource(R.string.action_cancel)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleOptions(look: Look, blurAvailable: Boolean, onChange: ((Look) -> Look) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ZoneStyle.entries.forEach { style ->
                FilterChip(
                    selected = look.style == style,
                    onClick = { onChange { it.copy(style = style) } },
                    label = { Text(styleLabel(style)) },
                )
            }
        }
        if (look.style == ZoneStyle.BLUR && !blurAvailable) {
            Text(stringResource(R.string.editor_blur_unsupported), style = MaterialTheme.typography.bodySmall)
        }
        if (look.style != ZoneStyle.INVISIBLE) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PALETTE.forEach { argb ->
                    val chosen = look.color == argb
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (chosen) 3.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                            .clickable { onChange { it.copy(color = argb) } },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.editor_opacity, pct(look.opacity)), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = look.opacity,
                    onValueChange = { v -> onChange { it.copy(opacity = v) } },
                    valueRange = 0.05f..1f,
                    modifier = Modifier.padding(start = 8.dp).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ShapeIcon(shape: ZoneShape) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(22.dp)) {
        val stroke = Stroke(2.dp.toPx())
        when (shape) {
            ZoneShape.RECT -> drawRect(color, Offset(0f, size.height * 0.15f), Size(size.width, size.height * 0.7f), style = stroke)
            ZoneShape.ROUNDED -> drawRoundRect(
                color,
                Offset(0f, size.height * 0.15f),
                Size(size.width, size.height * 0.7f),
                CornerRadius(6.dp.toPx()),
                style = stroke,
            )
            ZoneShape.OVAL -> drawOval(color, Offset(0f, size.height * 0.15f), Size(size.width, size.height * 0.7f), style = stroke)
            ZoneShape.CIRCLE -> drawCircle(color, size.minDimension / 2f, style = stroke)
        }
    }
}

@Composable
private fun shapeLabel(shape: ZoneShape) = stringResource(
    when (shape) {
        ZoneShape.RECT -> R.string.shape_rect
        ZoneShape.ROUNDED -> R.string.shape_rounded
        ZoneShape.OVAL -> R.string.shape_oval
        ZoneShape.CIRCLE -> R.string.shape_circle
    },
)

@Composable
private fun styleLabel(style: ZoneStyle) = stringResource(
    when (style) {
        ZoneStyle.TINT -> R.string.style_tint
        ZoneStyle.BLUR -> R.string.style_blur
        ZoneStyle.INVISIBLE -> R.string.style_invisible
    },
)

@Composable
private fun rememberBlurAvailable(): Boolean {
    val context = LocalContext.current
    return remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (context as? Activity)?.windowManager?.isCrossWindowBlurEnabled == true
    }
}

private fun DrawScope.drawZoneShape(
    shape: ZoneShape,
    color: Color,
    topLeft: Offset,
    size: Size,
    roundedPx: Float,
    style: Stroke? = null,
) {
    val drawStyle = style ?: androidx.compose.ui.graphics.drawscope.Fill
    when (shape) {
        ZoneShape.RECT -> drawRect(color, topLeft, size, style = drawStyle)
        ZoneShape.ROUNDED -> {
            val r = min(roundedPx, size.minDimension / 2f)
            drawRoundRect(color, topLeft, size, CornerRadius(r), style = drawStyle)
        }
        ZoneShape.OVAL, ZoneShape.CIRCLE -> drawOval(color, topLeft, size, style = drawStyle)
    }
}

/**
 * While editing (and on screen): suppress the live overlay so the canvas is touchable, lock the screen to the natural
 * orientation and hide system bars so the canvas maps 1:1 to the physical display used by the overlay.
 */
@Composable
private fun EditorWindowEffect(graph: AppGraph) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // The live overlay is suppressed only while the editor is actually on screen: leaving with Home/Recents must
    // not keep blocking disabled in other apps.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> graph.guardState.setEditing(true)
                Lifecycle.Event.ON_PAUSE -> graph.guardState.setEditing(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            graph.guardState.setEditing(false)
        }
    }
    DisposableEffect(Unit) {
        val activity = context as? Activity
        // Zones are stored in the natural orientation, so the canvas is always drawn in it.
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_NOSENSOR
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

private fun pct(f: Float) = (f * 100).roundToInt()

private fun Float.snapped(): Float = when {
    this < SNAP -> 0f
    this > 1f - SNAP -> 1f
    else -> this
}

private fun BlockZone.containsPx(p: Offset, size: IntSize): Boolean =
    p.x >= left * size.width && p.x <= right * size.width && p.y >= top * size.height && p.y <= bottom * size.height

private fun handlePoints(z: BlockZone, w: Float, h: Float): List<Pair<Sides, Offset>> = HANDLES.map { s ->
    val x = when {
        s.left -> z.left
        s.right -> z.right
        else -> (z.left + z.right) / 2
    }
    val y = when {
        s.top -> z.top
        s.bottom -> z.bottom
        else -> (z.top + z.bottom) / 2
    }
    s to Offset(x * w, y * h)
}

/** Handles of the selected zone win, then the topmost zone body; null means empty space (draw a new zone). */
private fun hitTest(zones: List<BlockZone>, selectedId: String?, pos: Offset, size: IntSize, radius: Float): Drag? {
    zones.firstOrNull { it.id == selectedId }?.let { z ->
        handlePoints(z, size.width.toFloat(), size.height.toFloat())
            .minByOrNull { (_, p) -> (p - pos).getDistance() }
            ?.takeIf { (_, p) -> (p - pos).getDistance() <= radius }
            ?.let { (sides, _) -> return Drag.Resize(z.id, sides) }
    }
    return zones.lastOrNull { it.containsPx(pos, size) }?.let { Drag.Move(it.id) }
}

private fun BlockZone.moved(dx: Float, dy: Float): BlockZone {
    val w = right - left
    val h = bottom - top
    var l = (left + dx).coerceIn(0f, 1f - w)
    var t = (top + dy).coerceIn(0f, 1f - h)
    if (abs(l) < SNAP) l = 0f
    if (abs(1f - (l + w)) < SNAP) l = 1f - w
    if (abs(t) < SNAP) t = 0f
    if (abs(1f - (t + h)) < SNAP) t = 1f - h
    return copy(left = l, top = t, right = l + w, bottom = t + h)
}

private fun BlockZone.resizedTo(sides: Sides, p: Offset): BlockZone {
    val min = BlockZone.MIN_SIZE
    return copy(
        left = if (sides.left) p.x.coerceAtMost(right - min) else left,
        right = if (sides.right) p.x.coerceAtLeast(left + min) else right,
        top = if (sides.top) p.y.coerceAtMost(bottom - min) else top,
        bottom = if (sides.bottom) p.y.coerceAtLeast(top + min) else bottom,
    )
}

/**
 * A pixel-square box from [anchor] towards [p] (fractions), kept inside the screen. [useX]/[useY] choose which
 * pointer axes drive the size (edge handles drive one axis).
 */
private fun BlockZone.squareFrom(anchor: Offset, p: Offset, canvas: IntSize, useX: Boolean, useY: Boolean): BlockZone {
    val w = canvas.width.toFloat()
    val h = canvas.height.toFloat()
    if (w == 0f || h == 0f) return this
    val dx = (p.x - anchor.x) * w
    val dy = (p.y - anchor.y) * h
    var side = max(if (useX) abs(dx) else 0f, if (useY) abs(dy) else 0f)
    val sx = if (useX && dx != 0f) sign(dx) else if (anchor.x * w + side <= w) 1f else -1f
    val sy = if (useY && dy != 0f) sign(dy) else if (anchor.y * h + side <= h) 1f else -1f
    val roomX = if (sx > 0) (1f - anchor.x) * w else anchor.x * w
    val roomY = if (sy > 0) (1f - anchor.y) * h else anchor.y * h
    side = min(side, min(roomX, roomY))
    val x2 = anchor.x + sx * side / w
    val y2 = anchor.y + sy * side / h
    return copy(left = min(anchor.x, x2), right = max(anchor.x, x2), top = min(anchor.y, y2), bottom = max(anchor.y, y2))
}

/** Same center, pixel-square with the smaller side; used when switching a zone to a circle. */
private fun BlockZone.squared(canvas: IntSize): BlockZone {
    val w = canvas.width.toFloat()
    val h = canvas.height.toFloat()
    if (w == 0f || h == 0f) return this
    val side = min((right - left) * w, (bottom - top) * h)
    val cx = (left + right) / 2
    val cy = (top + bottom) / 2
    return copy(left = cx - side / 2 / w, right = cx + side / 2 / w, top = cy - side / 2 / h, bottom = cy + side / 2 / h)
}
