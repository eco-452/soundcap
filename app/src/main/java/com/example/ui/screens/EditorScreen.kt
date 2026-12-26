package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.EqPreset
import com.example.audio.PlaybackState
import com.example.audio.VoiceChangerPreset
import com.example.ui.EditorUiState
import com.example.ui.components.EditorFxSection
import com.example.ui.components.ProMasteringAndBgmCard
import com.example.ui.components.StudioLoudnessMeterStrip
import com.example.ui.components.StudioPillBadge
import com.example.ui.components.StudioTransportControls
import com.example.ui.components.ZoomableWaveformEditor
import com.example.util.Formatters

@Composable
fun EditorScreen(
    state: EditorUiState,
    playbackState: PlaybackState,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onTrimChange: (Long, Long) -> Unit,
    onTrimCommit: () -> Unit,
    onSelectionChange: (Long, Long) -> Unit,
    onClearSelection: () -> Unit,
    onCutSelected: () -> Unit,
    onKeepOnlySelected: () -> Unit,
    onRemoveCutAt: (Int) -> Unit,
    onClearAllCuts: () -> Unit,
    onSilenceThresholdChange: (Float) -> Unit,
    onMusicSensitivityChange: (Float) -> Unit,
    onAutoRemoveSilence: () -> Unit,
    onAutoRemoveMusicGaps: () -> Unit,
    onTogglePreview: () -> Unit,
    onSeek: (Long) -> Unit,
    onSave: (saveAsCopy: Boolean, title: String) -> Unit,
    onNormalizeChange: (Boolean) -> Unit = {},
    onFadeInChange: (Long) -> Unit = {},
    onFadeOutChange: (Long) -> Unit = {},
    onEqBandChange: (Int, Float) -> Unit = { _, _ -> },
    onApplyEqPreset: (EqPreset) -> Unit = {},
    onApplyVoiceChanger: (VoiceChangerPreset) -> Unit = {},
    onSpeedChange: (Float) -> Unit = {},
    onPitchChange: (Float) -> Unit = {},
    onResetFx: () -> Unit = {},
    onSplitAtPlayhead: (Long) -> Unit = {},
    onAddMarker: (Long) -> Unit = {},
    onDeleteMarker: (Int) -> Unit = {},
    onSplitByMarkers: () -> Unit = {},
    onApplyBroadcastPreset: () -> Unit = {},
    onHighPassChange: (Boolean) -> Unit = {},
    onCompressorChange: (Boolean) -> Unit = {},
    onCompressorAmountChange: (Float) -> Unit = {},
    onLimiterChange: (Boolean) -> Unit = {},
    onSetBgmTrack: (String, String) -> Unit = { _, _ -> },
    onClearBgmTrack: () -> Unit = {},
    onBgmVolumeChange: (Float) -> Unit = {},
    onBgmAutoDuckChange: (Boolean) -> Unit = {},
    onSetLoopStart: (Long) -> Unit = {},
    onSetLoopEnd: (Long) -> Unit = {},
    onClearLoop: () -> Unit = {},
    onSkipPreviewBy: (Long) -> Unit = {},
    onCyclePreviewSpeed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bgmPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val title = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()?.substringBeforeLast('.') ?: "ব্যাকগ্রাউন্ড মিউজিক"
            onSetBgmTrack(uri.toString(), title)
        }
    }
    var showSaveDialog by remember { mutableStateOf(false) }
    var saveAsCopy by remember { mutableStateOf(true) }
    var exportTitle by remember(state.recording?.title) {
        mutableStateOf(state.recording?.title?.let { "${it}_edited" } ?: "Edited_Audio")
    }

    val isPreviewPlaying = playbackState.activeKey == "edit:${state.recording?.id}" && playbackState.isPlaying
    val playheadMs = if (playbackState.activeKey == "edit:${state.recording?.id}") {
        playbackState.positionMs.toLong()
    } else state.trimStartMs

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
        ) {
            // Top Studio Editor Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "ফিরে যান",
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.recording?.title ?: "অডিও এডিটর",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "ট্রিম, জুম-কাট ও স্মার্ট ক্লিনার",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onUndo,
                        enabled = state.canUndo,
                        modifier = Modifier.testTag("editor_undo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = "আনডু",
                        )
                    }
                    IconButton(
                        onClick = onRedo,
                        enabled = state.canRedo,
                        modifier = Modifier.testTag("editor_redo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Redo,
                            contentDescription = "রিডু",
                        )
                    }
                    IconButton(
                        onClick = { showSaveDialog = true },
                        enabled = state.hasEdits && !state.isSaving,
                        modifier = Modifier.testTag("editor_save_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "MP3 সেভ করুন",
                            tint = if (state.hasEdits) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        )
                    }
                }
            }

            when {
                state.isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "ওয়েভফর্ম ও ভোকাল বিশ্লেষণ হচ্ছে...",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { state.loadProgress },
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .clip(RoundedCornerShape(8.dp)),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${(state.loadProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }

                state.errorBn != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = state.errorBn,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(onClick = onBack) { Text("ফিরে যান") }
                    }
                }

                state.analyzed != null -> {
                    val analyzed = state.analyzed
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        // Duration Summary Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StudioPillBadge(
                                text = "মূল: ${Formatters.formatDurationWithTenths(state.durationMs)}",
                            )
                            if (state.totalRemovedMs > 0L) {
                                StudioPillBadge(
                                    text = "বাদ: -${Formatters.formatDurationWithTenths(state.totalRemovedMs)}",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                )
                            }
                            StudioPillBadge(
                                text = "নতুন: ${Formatters.formatDurationWithTenths(state.remainingDurationMs)}",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Broadcast Loudness Diagnostics Strip (Peak, RMS, Est. LUFS, Silence %)
                        StudioLoudnessMeterStrip(stats = analyzed.stats)

                        Spacer(modifier = Modifier.height(10.dp))

                        // Zoom Toolbar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "জুম: ${String.format("%.1f", state.zoomLevel)}x (পিঞ্চ বা বাটন)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = onZoomOut,
                                    enabled = state.zoomLevel > 1.05f,
                                    modifier = Modifier.testTag("editor_zoom_out"),
                                ) {
                                    Icon(Icons.Rounded.ZoomOut, contentDescription = "জুম আউট")
                                }
                                IconButton(
                                    onClick = onResetZoom,
                                    modifier = Modifier.testTag("editor_zoom_reset"),
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = "ফিট করুন")
                                }
                                IconButton(
                                    onClick = onZoomIn,
                                    enabled = state.zoomLevel < 31.5f,
                                    modifier = Modifier.testTag("editor_zoom_in"),
                                ) {
                                    Icon(Icons.Rounded.ZoomIn, contentDescription = "জুম ইন")
                                }
                            }
                        }

                        // Interactive Zoomable Waveform Canvas
                        ZoomableWaveformEditor(
                            analyzed = analyzed,
                            zoomLevel = state.zoomLevel,
                            trimStartMs = state.trimStartMs,
                            trimEndMs = state.trimEndMs,
                            selectionStartMs = state.selectionStartMs,
                            selectionEndMs = state.selectionEndMs,
                            cutRegions = state.cutRegions,
                            playheadMs = playheadMs,
                            onZoomChange = onZoomChange,
                            onTrimChange = onTrimChange,
                            onTrimCommit = onTrimCommit,
                            onSelectionChange = onSelectionChange,
                            onSeek = onSeek,
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "টিপস: ওয়েভফর্মে আঙুল টেনে ক্ষুদ্র অংশ সিলেক্ট করুন, অথবা দুই আঙুলে জুম করে নিখুঁতভাবে কাটুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        // Active Selection Action Bar (Cut / Keep Only)
                        AnimatedVisibility(
                            visible = state.selectionStartMs != null && state.selectionEndMs != null,
                        ) {
                            val s = state.selectionStartMs ?: 0L
                            val e = state.selectionEndMs ?: 0L
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                                ),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "সিলেক্টেড: ${Formatters.formatDurationWithTenths(s)} – ${Formatters.formatDurationWithTenths(e)} (${Formatters.formatDurationWithTenths(e - s)})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                        IconButton(onClick = onClearSelection) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "সিলেকশন বাতিল",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onCutSelected,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("editor_cut_selection_button"),
                                        ) {
                                            Icon(Icons.Rounded.ContentCut, null, Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("এই অংশ বাদ দিন")
                                        }
                                        OutlinedButton(
                                            onClick = onKeepOnlySelected,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("editor_keep_selection_button"),
                                        ) {
                                            Icon(Icons.Rounded.Crop, null, Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("শুধু এটি রাখুন")
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Playback Preview Row (Skips excluded cuts live!)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        onClick = onTogglePreview,
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("editor_preview_play"),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPreviewPlaying) "বিরতি" else "প্রিভিউ প্লে",
                                                tint = MaterialTheme.colorScheme.onSecondary,
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "স্মার্ট প্রিভিউ",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "বাদ দেওয়া অংশ অটো-স্কিপ করে শোনাবে",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    text = Formatters.formatDurationWithTenths(playheadMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Precision Transport Controls (-5s / +5s / A-B Loop / Speed)
                        StudioTransportControls(
                            playheadMs = playheadMs,
                            loopStartMs = playbackState.loopStartMs,
                            loopEndMs = playbackState.loopEndMs,
                            speed = playbackState.speed,
                            onSkipBack = { onSkipPreviewBy(-5000L) },
                            onSkipForward = { onSkipPreviewBy(5000L) },
                            onSetLoopA = { onSetLoopStart(playheadMs) },
                            onSetLoopB = { onSetLoopEnd(playheadMs) },
                            onClearLoop = onClearLoop,
                            onCycleSpeed = onCyclePreviewSpeed,
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // ONE-CLICK SMART CLEANER SECTION
                        Text(
                            text = "১-ক্লিক স্মার্ট অটো-ক্লিনার",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // Card 1: One-Click Silence Removal
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "ফাঁকা ও নীরব অংশ বাদ দিন",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "থ্রেশহোল্ড: ${state.silenceThresholdDb.toInt()} dB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                                Slider(
                                    value = state.silenceThresholdDb,
                                    onValueChange = onSilenceThresholdChange,
                                    valueRange = -48f..-18f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.secondary,
                                        activeTrackColor = MaterialTheme.colorScheme.secondary,
                                    ),
                                )
                                Button(
                                    onClick = onAutoRemoveSilence,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("auto_remove_silence_button"),
                                ) {
                                    Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("১ ক্লিকে ফাঁকা অংশ বাদ দিন")
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Card 2: One-Click Non-Speech & Music Gap Removal (Between Vocals!)
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.MusicOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "কথা না বলা ও গানের মিউজিক অংশ বাদ",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val sensLabel = when {
                                            state.musicRemovalSensitivity < 0.35f -> "হালকা"
                                            state.musicRemovalSensitivity < 0.7f -> "মাঝারি"
                                            else -> "শক্তিশালী"
                                        }
                                        Text(
                                            text = "সংবেদনশীলতা: $sensLabel (${(state.musicRemovalSensitivity * 100).toInt()}%)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.tertiary,
                                        )
                                    }
                                }
                                Slider(
                                    value = state.musicRemovalSensitivity,
                                    onValueChange = onMusicSensitivityChange,
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.tertiary,
                                        activeTrackColor = MaterialTheme.colorScheme.tertiary,
                                    ),
                                )
                                Button(
                                    onClick = onAutoRemoveMusicGaps,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("auto_remove_music_button"),
                                ) {
                                    Icon(Icons.Rounded.MusicOff, null, Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("১ ক্লিকে কথা-বিহীন ও মিউজিক গ্যাপ বাদ")
                                }
                            }
                        }

                        // Cut Regions Chip List (Tap X to restore any individual segment!)
                        if (state.cutRegions.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "চিহ্নিত বাদ অংশ (${state.cutRegions.size} টি)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                TextButton(onClick = onClearAllCuts) {
                                    Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("সব বাতিল")
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.cutRegions.forEachIndexed { index, cut ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                        ),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(start = 10.dp),
                                        ) {
                                            Text(
                                                text = "${Formatters.formatDurationWithTenths(cut.startMs)}–${Formatters.formatDurationWithTenths(cut.endMs)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                            IconButton(
                                                onClick = { onRemoveCutAt(index) },
                                                modifier = Modifier.testTag("restore_cut_$index"),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "এই অংশ ফিরিয়ে আনুন",
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.lastDetectionSummaryBn != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "✓ ${state.lastDetectionSummaryBn}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Timestamp Markers Row (jump, add, delete, split by markers)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.BookmarkAdd,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "মার্কার / বুকমার্ক (${state.markers.size})",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = { onAddMarker(playheadMs) },
                                            modifier = Modifier.testTag("editor_add_marker_button"),
                                        ) {
                                            Text("+ যোগ করুন")
                                        }
                                        if (state.markers.isNotEmpty()) {
                                            TextButton(
                                                onClick = onSplitByMarkers,
                                                enabled = !state.isSplitting,
                                                modifier = Modifier.testTag("editor_split_by_markers_button"),
                                            ) {
                                                Icon(Icons.Rounded.CallSplit, null, Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("স্প্লিট")
                                            }
                                        }
                                    }
                                }
                                if (state.markers.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        state.markers.forEachIndexed { idx, marker ->
                                            Surface(
                                                onClick = { onSeek(marker.timestampMs) },
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                modifier = Modifier.testTag("editor_marker_chip_$idx"),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(start = 10.dp),
                                                ) {
                                                    Text(
                                                        text = "${Formatters.formatDuration(marker.timestampMs)} • ${marker.label}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        maxLines = 1,
                                                    )
                                                    IconButton(
                                                        onClick = { onDeleteMarker(idx) },
                                                        modifier = Modifier.testTag("editor_delete_marker_$idx"),
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Close,
                                                            contentDescription = "মার্কার মুছুন",
                                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.size(15.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "প্লেহেড যেখানে আছে সেখানে দ্রুত বুকমার্ক যোগ করুন।",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Split-at-Playhead + Normalize + Fade-In/Out + Voice Changer + 5-Band EQ + Speed/Pitch
                        EditorFxSection(
                            fxOptions = state.fxOptions,
                            eqPresetId = state.eqPresetId,
                            activeVoiceChangerId = state.activeVoiceChangerId,
                            playheadMs = playheadMs,
                            isSplitting = state.isSplitting,
                            onNormalizeChange = onNormalizeChange,
                            onFadeInChange = onFadeInChange,
                            onFadeOutChange = onFadeOutChange,
                            onEqBandChange = onEqBandChange,
                            onApplyEqPreset = onApplyEqPreset,
                            onApplyVoiceChanger = onApplyVoiceChanger,
                            onSpeedChange = onSpeedChange,
                            onPitchChange = onPitchChange,
                            onResetFx = onResetFx,
                            onSplitAtPlayhead = { onSplitAtPlayhead(playheadMs) },
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Pro Broadcast Dynamics (80Hz HPF, Compressor, Limiter) + BGM Auto-Ducking Mixer
                        ProMasteringAndBgmCard(
                            fxOptions = state.fxOptions,
                            onApplyBroadcastPreset = onApplyBroadcastPreset,
                            onHighPassChange = onHighPassChange,
                            onCompressorChange = onCompressorChange,
                            onCompressorAmountChange = onCompressorAmountChange,
                            onLimiterChange = onLimiterChange,
                            onPickBgm = { bgmPickerLauncher.launch(arrayOf("audio/*")) },
                            onClearBgm = onClearBgmTrack,
                            onBgmVolumeChange = onBgmVolumeChange,
                            onBgmAutoDuckChange = onBgmAutoDuckChange,
                        )

                        Spacer(modifier = Modifier.height(22.dp))

                        // Saving Progress or Final Export CTA
                        if (state.isSaving) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = "এডিটেড MP3 এক্সপোর্ট হচ্ছে... ${(state.saveProgress * 100).toInt()}%",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { state.saveProgress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp)),
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { showSaveDialog = true },
                                enabled = state.hasEdits,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("editor_export_cta"),
                            ) {
                                Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (state.hasEdits) {
                                        "এডিট সেভ ও MP3 ডাউনলোড করুন"
                                    } else {
                                        "প্রথমে কাটুন, ট্রিম বা ইফেক্ট যুক্ত করুন"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(28.dp))
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("এডিটেড MP3 সংরক্ষণ করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "বাদ দেওয়া হবে ${Formatters.formatDurationWithTenths(state.totalRemovedMs)} • নতুন দৈর্ঘ্য ${Formatters.formatDurationWithTenths(state.remainingDurationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    OutlinedTextField(
                        value = exportTitle,
                        onValueChange = { exportTitle = it },
                        singleLine = true,
                        label = { Text("ফাইলের নাম") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = saveAsCopy,
                            onClick = { saveAsCopy = true },
                        )
                        Text("নতুন MP3 কপি সেভ করুন (মূল ফাইল নিরাপদ)")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = !saveAsCopy,
                            onClick = { saveAsCopy = false },
                        )
                        Text("মূল ফাইলটি আপডেট করুন")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveDialog = false
                        onSave(saveAsCopy, exportTitle)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                ) {
                    Text("সেভ করুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("বাতিল") }
            },
        )
    }
}
