package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.audio.AnalyzedAudio
import com.example.audio.TimeRangeMs
import com.example.util.Formatters
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class DragTarget {
    NONE,
    TRIM_START,
    TRIM_END,
    SELECT_NEW,
    PLAYHEAD,
}

/**
 * Interactive zoomable audio waveform editor (1x -> 32x zoom via pinch or buttons).
 * Visualizes:
 * - Decoded real PCM peak waveform bars in teal
 * - Speech probability strip along the bottom so users instantly spot vocals vs music/silence
 * - Coral-red hatched cut regions (auto-detected silence, music gaps, or manual micro-cuts)
 * - Draggable Trim Start / End brackets
 * - Drag-to-select micro-range highlight in amber for surgical cutting
 * - Crisp adaptive time ruler & live playhead
 */
@Composable
fun ZoomableWaveformEditor(
    analyzed: AnalyzedAudio,
    zoomLevel: Float,
    trimStartMs: Long,
    trimEndMs: Long,
    selectionStartMs: Long?,
    selectionEndMs: Long?,
    cutRegions: List<TimeRangeMs>,
    playheadMs: Long,
    onZoomChange: (Float) -> Unit,
    onTrimChange: (Long, Long) -> Unit,
    onTrimCommit: () -> Unit,
    onSelectionChange: (Long, Long) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val waveColor = MaterialTheme.colorScheme.secondary
    val cutColor = MaterialTheme.colorScheme.primary
    val selectColor = MaterialTheme.colorScheme.tertiary
    val rulerColor = MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val playheadColor = MaterialTheme.colorScheme.onSurface
    val speechBarColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
    val musicBarColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = rulerColor)

    val latestZoom by rememberUpdatedState(zoomLevel)
    val latestDuration by rememberUpdatedState(analyzed.durationMs.coerceAtLeast(1L))
    val latestTrimStart by rememberUpdatedState(trimStartMs)
    val latestTrimEnd by rememberUpdatedState(trimEndMs)

    var dragTarget by remember { mutableStateOf(DragTarget.NONE) }
    var dragAnchorMs by remember { mutableStateOf(0L) }
    var lastCanvasWidthPx by remember { mutableFloatStateOf(1f) }

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bgColor)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (abs(zoom - 1f) > 0.01f) {
                            onZoomChange((latestZoom * zoom).coerceIn(1f, 32f))
                        }
                    }
                },
        ) {
            val baseWidthDp = maxWidth
            val contentWidthDp = baseWidthDp * zoomLevel.coerceIn(1f, 32f)
            val contentWidthPx = with(density) { contentWidthDp.toPx() }.coerceAtLeast(1f)
            lastCanvasWidthPx = contentWidthPx

            val scrollModifier = if (zoomLevel > 1.05f) {
                Modifier.horizontalScroll(scrollState)
            } else {
                Modifier
            }

            Box(
                modifier = scrollModifier
                    .height(210.dp)
                    .width(contentWidthDp),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(analyzed.durationMs, zoomLevel) {
                            detectTapGestures { offset ->
                                val ms = ((offset.x / lastCanvasWidthPx) * latestDuration)
                                    .toLong()
                                    .coerceIn(0L, latestDuration)
                                onSeek(ms)
                            }
                        }
                        .pointerInput(analyzed.durationMs, zoomLevel) {
                            detectHorizontalDragGestures(
                                onDragStart = { startOffset ->
                                    val totalPx = lastCanvasWidthPx
                                    val hitTolerancePx = with(density) { 26.dp.toPx() }
                                    val trimStartX = (latestTrimStart.toFloat() / latestDuration) * totalPx
                                    val trimEndX = (latestTrimEnd.toFloat() / latestDuration) * totalPx
                                    val clickMs = ((startOffset.x / totalPx) * latestDuration)
                                        .toLong()
                                        .coerceIn(0L, latestDuration)

                                    dragTarget = when {
                                        abs(startOffset.x - trimStartX) <= hitTolerancePx -> DragTarget.TRIM_START
                                        abs(startOffset.x - trimEndX) <= hitTolerancePx -> DragTarget.TRIM_END
                                        else -> {
                                            dragAnchorMs = clickMs
                                            DragTarget.SELECT_NEW
                                        }
                                    }
                                    if (dragTarget == DragTarget.TRIM_START || dragTarget == DragTarget.TRIM_END) {
                                        onTrimCommit()
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    val ms = ((change.position.x / lastCanvasWidthPx) * latestDuration)
                                        .toLong()
                                        .coerceIn(0L, latestDuration)
                                    when (dragTarget) {
                                        DragTarget.TRIM_START -> {
                                            change.consume()
                                            onTrimChange(min(ms, latestTrimEnd - 100L), latestTrimEnd)
                                        }
                                        DragTarget.TRIM_END -> {
                                            change.consume()
                                            onTrimChange(latestTrimStart, max(ms, latestTrimStart + 100L))
                                        }
                                        DragTarget.SELECT_NEW -> {
                                            change.consume()
                                            onSelectionChange(dragAnchorMs, ms)
                                        }
                                        else -> Unit
                                    }
                                },
                                onDragEnd = { dragTarget = DragTarget.NONE },
                                onDragCancel = { dragTarget = DragTarget.NONE },
                            )
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    val rulerH = 26.dp.toPx()
                    val speechStripH = 14.dp.toPx()
                    val waveTop = rulerH + 6.dp.toPx()
                    val waveBottom = h - speechStripH - 8.dp.toPx()
                    val waveH = (waveBottom - waveTop).coerceAtLeast(10f)
                    val waveMidY = waveTop + waveH / 2f
                    val durMs = analyzed.durationMs.coerceAtLeast(1L).toFloat()

                    // 1. Time Ruler
                    drawLine(
                        color = borderColor,
                        start = Offset(0f, rulerH),
                        end = Offset(w, rulerH),
                        strokeWidth = 1.dp.toPx(),
                    )
                    val minTickSpacingPx = 88.dp.toPx()
                    val maxTicks = (w / minTickSpacingPx).toInt().coerceAtLeast(2)
                    val roughStepMs = durMs / maxTicks
                    val tickStepMs = pickNiceTickStepMs(roughStepMs.toLong())
                    var tickMs = 0L
                    while (tickMs <= analyzed.durationMs) {
                        val tx = (tickMs / durMs) * w
                        drawLine(
                            color = rulerColor.copy(alpha = 0.45f),
                            start = Offset(tx, rulerH - 8.dp.toPx()),
                            end = Offset(tx, rulerH),
                            strokeWidth = 1.dp.toPx(),
                        )
                        val label = if (tickStepMs < 1000L) {
                            Formatters.formatDurationWithTenths(tickMs)
                        } else {
                            Formatters.formatDuration(tickMs)
                        }
                        val measured = textMeasurer.measure(label, labelStyle)
                        val textX = tx.coerceIn(2f, (w - measured.size.width - 2f).coerceAtLeast(2f))
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(textX, 4.dp.toPx()),
                        )
                        tickMs += tickStepMs
                    }

                    // 2. Center reference hairline
                    drawLine(
                        color = borderColor.copy(alpha = 0.45f),
                        start = Offset(0f, waveMidY),
                        end = Offset(w, waveMidY),
                        strokeWidth = 0.8.dp.toPx(),
                    )

                    // 3. Draw real PCM waveform bars + speech/music probability strip
                    val barStepPx = 3.2.dp.toPx()
                    val barW = 2.dp.toPx()
                    val numBars = (w / barStepPx).toInt().coerceAtLeast(1)
                    val totalWindows = analyzed.peaks.size

                    if (totalWindows > 0) {
                        for (b in 0 until numBars) {
                            val startFrac = b.toFloat() / numBars.toFloat()
                            val endFrac = (b + 1).toFloat() / numBars.toFloat()
                            val i0 = (startFrac * totalWindows).toInt().coerceIn(0, totalWindows - 1)
                            val i1 = (endFrac * totalWindows).toInt().coerceIn(i0, totalWindows - 1)

                            var maxPeak = 0f
                            var avgSpeech = 0f
                            val span = (i1 - i0 + 1).coerceAtLeast(1)
                            for (i in i0..i1) {
                                if (analyzed.peaks[i] > maxPeak) maxPeak = analyzed.peaks[i]
                                avgSpeech += analyzed.speechScore[i]
                            }
                            avgSpeech /= span

                            val x = b * barStepPx
                            val barMs = (startFrac * durMs).toLong()
                            val outsideTrim = barMs < trimStartMs || barMs > trimEndMs
                            val inCut = cutRegions.any { barMs >= it.startMs && barMs < it.endMs }
                            val inSelection = selectionStartMs != null &&
                                selectionEndMs != null &&
                                barMs in selectionStartMs..selectionEndMs

                            val barHeight = (maxPeak * waveH * 0.94f).coerceAtLeast(2.dp.toPx())
                            val color = when {
                                outsideTrim || inCut -> cutColor.copy(alpha = 0.35f)
                                inSelection -> selectColor
                                else -> waveColor.copy(alpha = 0.9f)
                            }
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(x, waveMidY - barHeight / 2f),
                                size = Size(barW, barHeight),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                            )

                            // Speech probability micro-bar at bottom strip
                            val sColor = when {
                                outsideTrim || inCut -> cutColor.copy(alpha = 0.18f)
                                avgSpeech >= 0.38f -> speechBarColor
                                else -> musicBarColor
                            }
                            val sH = (avgSpeech * speechStripH).coerceAtLeast(2.dp.toPx())
                            drawRect(
                                color = sColor,
                                topLeft = Offset(x, h - sH - 2.dp.toPx()),
                                size = Size(barW, sH),
                            )
                        }
                    }

                    // 4. Shaded Excluded Trim Regions (left & right)
                    val trimStartX = (trimStartMs / durMs) * w
                    val trimEndX = (trimEndMs / durMs) * w
                    if (trimStartX > 0f) {
                        drawRect(
                            color = cutColor.copy(alpha = 0.22f),
                            topLeft = Offset(0f, waveTop),
                            size = Size(trimStartX, waveH),
                        )
                    }
                    if (trimEndX < w) {
                        drawRect(
                            color = cutColor.copy(alpha = 0.22f),
                            topLeft = Offset(trimEndX, waveTop),
                            size = Size(w - trimEndX, waveH),
                        )
                    }

                    // 5. Marked Cut Regions (silence / music-gap / manual cuts)
                    for (cut in cutRegions) {
                        val cx0 = (cut.startMs / durMs) * w
                        val cx1 = (cut.endMs / durMs) * w
                        val cw = (cx1 - cx0).coerceAtLeast(2f)
                        drawRect(
                            color = cutColor.copy(alpha = 0.26f),
                            topLeft = Offset(cx0, waveTop),
                            size = Size(cw, waveH),
                        )
                        drawRect(
                            color = cutColor.copy(alpha = 0.7f),
                            topLeft = Offset(cx0, waveTop),
                            size = Size(cw, waveH),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                        // Subtle diagonal hatch for unmistakable "will be cut" visual cue
                        val step = 10.dp.toPx()
                        var hx = cx0
                        while (hx < cx1) {
                            val hxEnd = min(hx + step, cx1)
                            drawLine(
                                color = cutColor.copy(alpha = 0.32f),
                                start = Offset(hx, waveTop),
                                end = Offset(hxEnd, waveTop + waveH.coerceAtMost(step * 4f)),
                                strokeWidth = 1.dp.toPx(),
                            )
                            hx += step
                        }
                    }

                    // 6. Active Amber Selection Range (ready to Cut or Keep)
                    if (selectionStartMs != null && selectionEndMs != null && selectionEndMs > selectionStartMs) {
                        val sx0 = (selectionStartMs / durMs) * w
                        val sx1 = (selectionEndMs / durMs) * w
                        drawRect(
                            color = selectColor.copy(alpha = 0.22f),
                            topLeft = Offset(sx0, waveTop),
                            size = Size((sx1 - sx0).coerceAtLeast(2f), waveH),
                        )
                        drawRect(
                            color = selectColor,
                            topLeft = Offset(sx0, waveTop),
                            size = Size((sx1 - sx0).coerceAtLeast(2f), waveH),
                            style = Stroke(width = 1.8.dp.toPx()),
                        )
                    }

                    // 7. Trim Bracket Handles (Start & End)
                    val handleW = 10.dp.toPx()
                    drawRoundRect(
                        color = waveColor,
                        topLeft = Offset(trimStartX.coerceIn(0f, w - handleW), waveTop),
                        size = Size(handleW, waveH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                    drawRoundRect(
                        color = waveColor,
                        topLeft = Offset((trimEndX - handleW).coerceIn(0f, w - handleW), waveTop),
                        size = Size(handleW, waveH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )

                    // 8. Live Playhead Line
                    val px = ((playheadMs / durMs) * w).coerceIn(0f, w)
                    drawLine(
                        color = playheadColor,
                        start = Offset(px, rulerH),
                        end = Offset(px, h),
                        strokeWidth = 2.dp.toPx(),
                    )
                    drawCircle(
                        color = playheadColor,
                        radius = 5.dp.toPx(),
                        center = Offset(px, rulerH),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(color = MaterialTheme.colorScheme.secondary, label = "কথা/ভোকাল")
            Spacer(modifier = Modifier.width(12.dp))
            LegendDot(color = MaterialTheme.colorScheme.tertiary, label = "মিউজিক/সিলেকশন")
            Spacer(modifier = Modifier.width(12.dp))
            LegendDot(color = MaterialTheme.colorScheme.primary, label = "বাদ যাবে")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(8.dp)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun pickNiceTickStepMs(roughMs: Long): Long = when {
    roughMs <= 150L -> 100L
    roughMs <= 300L -> 250L
    roughMs <= 700L -> 500L
    roughMs <= 1500L -> 1000L
    roughMs <= 3000L -> 2000L
    roughMs <= 7000L -> 5000L
    roughMs <= 15000L -> 10000L
    roughMs <= 30000L -> 20000L
    roughMs <= 60000L -> 30000L
    else -> 60000L
}
