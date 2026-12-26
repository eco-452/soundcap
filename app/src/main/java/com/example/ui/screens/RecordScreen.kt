package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.CaptureSnapshot
import com.example.audio.CaptureSource
import com.example.audio.ConversionState
import com.example.audio.RecordingPhase
import com.example.data.preferences.AudioSettings
import com.example.ui.PickedLocalFile
import com.example.ui.components.LiveWaveformCanvas
import com.example.ui.components.PulsingRecordButton
import com.example.ui.components.StudioPillBadge
import com.example.util.Formatters

@Composable
fun RecordScreen(
    snapshot: CaptureSnapshot,
    settings: AudioSettings,
    selectedSource: CaptureSource,
    pickedLocalFile: PickedLocalFile?,
    conversionState: ConversionState,
    isPlayingPickedLocal: Boolean,
    onSelectSource: (CaptureSource) -> Unit,
    onPrimaryRecordClick: () -> Unit,
    onPauseResumeClick: () -> Unit,
    onPickLocalFile: () -> Unit,
    onTogglePlayPickedLocal: () -> Unit,
    onConvertPickedLocal: () -> Unit,
    onClearPickedLocal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenEditorForSaved: (Long) -> Unit,
    onOpenLibrary: () -> Unit,
    onDismissBanner: () -> Unit,
    onToggleBlockSystemSounds: (Boolean) -> Unit,
    onToggleNoiseCancel: (Boolean) -> Unit,
    onNoiseCancelStrengthChange: (Float) -> Unit,
    onToggleEcho: (Boolean) -> Unit,
    onEchoMixChange: (Float) -> Unit,
    onEchoDelayChange: (Int) -> Unit,
    onToggleReverb: (Boolean) -> Unit,
    onReverbMixChange: (Float) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit,
    onVoiceBoostChange: (Float) -> Unit,
    onApplyPreset: (com.example.audio.StudioEffectPreset) -> Unit,
    sleepTimerMinutes: Int = 0,
    onSelectSleepTimer: (Int) -> Unit = {},
    onAddLiveMarker: () -> Unit = {},
    onToggleVox: (Boolean) -> Unit = {},
    onVoxThresholdChange: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isRecording = snapshot.phase == RecordingPhase.RECORDING || snapshot.phase == RecordingPhase.PAUSED
    val isPaused = snapshot.phase == RecordingPhase.PAUSED
    val isEncoding = snapshot.phase == RecordingPhase.ENCODING

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_studio_wave_1798224775471)
    } else null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Subtle atmospheric hero waveform art at the top
        AsyncImage(
            model = R.drawable.img_studio_wave_1798224775471,
            contentDescription = null,
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .alpha(if (isRecording) 0.55f else 0.30f),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                            MaterialTheme.colorScheme.background,
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            // Top studio brand header + quality chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "সাউন্ডক্যাপ",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "যেকোনো অডিও রেকর্ড ও MP3 স্টুডিও",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioPillBadge(
                        text = "MP3",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f),
                    )
                    StudioPillBadge(text = "${settings.bitrateKbps} kbps")
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Main Timer & Live Signal Console Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 2.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isRecording) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Status pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isEncoding -> MaterialTheme.colorScheme.tertiary
                                        isPaused -> MaterialTheme.colorScheme.tertiary
                                        isRecording -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.secondary
                                    },
                                ),
                        )
                        Text(
                            text = when {
                                isEncoding -> "MP3 তৈরি হচ্ছে..."
                                isPaused -> "বিরতিতে আছে"
                                isRecording -> "রেকর্ডিং চলছে"
                                else -> "রেকর্ডের জন্য প্রস্তুত"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        StudioPillBadge(
                            text = if (settings.channels == 2) "STEREO" else "MONO",
                        )
                        StudioPillBadge(
                            text = "${settings.sampleRateHz / 1000.0}kHz",
                        )
                        if (snapshot.voxEnabled && isRecording) {
                            StudioPillBadge(
                                text = if (snapshot.voxListening) "VOX: শুনছে" else "VOX: সক্রিয়",
                                containerColor = if (snapshot.voxListening) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                contentColor = if (snapshot.voxListening) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Big tabular mono timer
                    Text(
                        text = Formatters.formatDurationWithTenths(snapshot.elapsedMs),
                        style = MaterialTheme.typography.displayLarge,
                        color = if (isRecording) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("recording_timer"),
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = if (isRecording) {
                            "আনুমানিক সাইজ: ${Formatters.formatFileSize(snapshot.estimatedBytes)} • ${snapshot.source.labelBn}"
                        } else {
                            "সোর্স: ${selectedSource.labelBn}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (snapshot.remainingTimerMs > 0L) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("sleep_timer_countdown_badge"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "অটো-স্টপ: ${Formatters.formatDuration(snapshot.remainingTimerMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Real-time Waveform Visualizer
                    LiveWaveformCanvas(
                        amplitudes = if (snapshot.amplitudeHistory.isNotEmpty()) {
                            snapshot.amplitudeHistory
                        } else {
                            List(40) { 0.04f }
                        },
                        isRecording = isRecording,
                        isPaused = isPaused,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp),
                    )

                    if (isEncoding) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp)),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            // Helpful Silent DRM Warning Banner
            AnimatedVisibility(
                visible = snapshot.internalAudioSilentWarning && isRecording,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "কোনো শব্দ পাওয়া যাচ্ছে না। মিডিয়া প্লে করুন; অথবা অ্যাপটি অভ্যন্তরীণ ক্যাপচার ব্লক করলে মাইক্রোফোন মোড ব্যবহার করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }

            // Error / Last Saved Banner
            AnimatedVisibility(
                visible = snapshot.errorMessageBn != null || (snapshot.statusMessageBn.isNotBlank() && !isRecording && !isEncoding),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                val isError = snapshot.errorMessageBn != null
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isError) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isError) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f),
                    ),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isError) Icons.Rounded.Info else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (isError) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = snapshot.errorMessageBn ?: snapshot.statusMessageBn,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isError) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                if (!isError && snapshot.lastSavedTitle != null) {
                                    Text(
                                        text = "${snapshot.lastSavedTitle}.mp3",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(onClick = onDismissBanner) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "বন্ধ করুন",
                                    tint = if (isError) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (!isError && snapshot.lastSavedId != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { onOpenEditorForSaved(snapshot.lastSavedId) },
                                    modifier = Modifier.testTag("saved_banner_edit_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCut,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("ট্রিম ও এডিট")
                                }
                                TextButton(onClick = onOpenLibrary) {
                                    Text("লাইব্রেরিতে দেখুন")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Primary Tactile Record / Pause / Stop Control Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isRecording) {
                    Surface(
                        onClick = onPauseResumeClick,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("pause_resume_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (isPaused) "পুনরায় চালু করুন" else "বিরতি দিন",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(24.dp))
                }

                PulsingRecordButton(
                    isRecording = isRecording,
                    isPaused = isPaused,
                    onClick = {
                        if (!isEncoding) onPrimaryRecordClick()
                    },
                )

                if (isRecording) {
                    Spacer(modifier = Modifier.width(24.dp))
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable(onClick = onPrimaryRecordClick)
                            .testTag("stop_save_side_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "থামান ও সেভ",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when {
                    isRecording -> "থামাতে ও MP3 সেভ করতে লাল বাটনে ট্যাপ করুন"
                    else -> "অডিও রেকর্ড শুরু করতে ট্যাপ করুন"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            AnimatedVisibility(visible = isRecording) {
                FilledTonalButton(
                    onClick = onAddLiveMarker,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .testTag("add_live_marker_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (snapshot.markerCount > 0) "মার্কার যোগ করুন (${snapshot.markerCount})"
                        else "মার্কার / বুকমার্ক যোগ করুন",
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Sleep Timer / Auto-Stop Selector Row
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = if (sleepTimerMinutes > 0) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (sleepTimerMinutes > 0) {
                                "অটো-স্টপ টাইমার ($sleepTimerMinutes মিনিট)"
                            } else {
                                "স্লিপ টাইমার / অটো-স্টপ"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val presets = listOf(0 to "বন্ধ", 5 to "৫ মি.", 10 to "১০ মি.", 15 to "১৫ মি.", 30 to "৩০ মি.", 60 to "৬০ মি.")
                        presets.forEach { (mins, label) ->
                            FilterChip(
                                selected = sleepTimerMinutes == mins,
                                onClick = { onSelectSleepTimer(mins) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("sleep_timer_chip_$mins"),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // VOX / Voice-Activated Auto-Record Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (settings.voxEnabled) MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = if (settings.voxEnabled) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "ভয়েস-অ্যাক্টিভেটেড রেকর্ড (VOX)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "শব্দ থাকলেই রেকর্ড হবে, নীরব হলে অটো-বিরতি",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = settings.voxEnabled,
                            onCheckedChange = onToggleVox,
                            enabled = !isRecording && !isEncoding,
                            modifier = Modifier.testTag("vox_enabled_switch"),
                        )
                    }
                    AnimatedVisibility(visible = settings.voxEnabled) {
                        Column(modifier = Modifier.padding(top = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "শব্দ শনাক্তের মাত্রা (Threshold)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${settings.voxThresholdDb.toInt()} dB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Slider(
                                value = settings.voxThresholdDb,
                                onValueChange = onVoxThresholdChange,
                                valueRange = -46f..-18f,
                                enabled = !isRecording && !isEncoding,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.secondary,
                                    activeTrackColor = MaterialTheme.colorScheme.secondary,
                                ),
                                modifier = Modifier.testTag("vox_threshold_slider"),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Source Selector Section
            Text(
                text = "অডিও সোর্স নির্বাচন করুন",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CaptureSource.entries.forEach { source ->
                    SourceSelectorCard(
                        source = source,
                        selected = selectedSource == source,
                        enabled = !isRecording && !isEncoding,
                        icon = when (source) {
                            CaptureSource.INTERNAL -> Icons.Rounded.GraphicEq
                            CaptureSource.MY_VOICE -> Icons.Rounded.RecordVoiceOver
                            CaptureSource.MIXED -> Icons.Rounded.Tune
                            CaptureSource.MICROPHONE -> Icons.Rounded.Mic
                        },
                        onClick = { onSelectSource(source) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Live Studio FX, System-Sound Block, Noise Cancellation, Echo & Reverb Panel
            com.example.ui.components.StudioFxPanel(
                settings = settings,
                hardwareNsActive = snapshot.hardwareNsActive,
                isRecording = isRecording,
                onToggleBlockSystemSounds = onToggleBlockSystemSounds,
                onToggleNoiseCancel = onToggleNoiseCancel,
                onNoiseCancelStrengthChange = onNoiseCancelStrengthChange,
                onToggleEcho = onToggleEcho,
                onEchoMixChange = onEchoMixChange,
                onEchoDelayChange = onEchoDelayChange,
                onToggleReverb = onToggleReverb,
                onReverbMixChange = onReverbMixChange,
                onReverbRoomSizeChange = onReverbRoomSizeChange,
                onVoiceBoostChange = onVoiceBoostChange,
                onApplyPreset = onApplyPreset,
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Quick Actions: Local File to MP3 + Built-in Website Audio Recorder
            Text(
                text = "দ্রুত টুলস",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickActionCard(
                    title = "লোকাল ফাইল → MP3",
                    subtitle = "ফোনের যেকোনো অডিও/ভিডিও",
                    icon = Icons.Rounded.AudioFile,
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = onPickLocalFile,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pick_local_file_card"),
                )
                QuickActionCard(
                    title = "ওয়েবসাইট রেকর্ড",
                    subtitle = "ব্রাউজারে চালিয়ে রেকর্ড",
                    icon = Icons.Rounded.Language,
                    accent = MaterialTheme.colorScheme.tertiary,
                    onClick = onOpenBrowser,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_web_recorder_card"),
                )
            }

            // Picked Local File Player & Instant MP3 Converter Card
            AnimatedVisibility(
                visible = pickedLocalFile != null || conversionState.isConverting,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pickedLocalFile?.displayName ?: conversionState.sourceTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (conversionState.isConverting) {
                                        conversionState.statusMessageBn
                                    } else {
                                        "সরাসরি MP3 তে কনভার্ট করুন বা প্লে করে রেকর্ড করুন"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!conversionState.isConverting) {
                                IconButton(onClick = onClearPickedLocal) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "সরান",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        if (conversionState.isConverting) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { conversionState.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp)),
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        } else {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onTogglePlayPickedLocal,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("play_picked_local_button"),
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingPickedLocal) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isPlayingPickedLocal) "বিরতি" else "প্লে করুন")
                                }
                                Button(
                                    onClick = onConvertPickedLocal,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("convert_local_mp3_button"),
                                ) {
                                    Text("MP3 সেভ করুন")
                                }
                            }
                        }
                    }
                }
            }

            if (conversionState.isConverting) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${(conversionState.progress * 100).toInt()}% সম্পন্ন",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SourceSelectorCard(
    source: CaptureSource,
    selected: Boolean,
    enabled: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("source_card_${source.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = source.labelBn,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StudioPillBadge(
                        text = source.badge,
                        containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = source.subtitleBn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}
