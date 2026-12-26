package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.EditorFxOptions
import com.example.audio.StudioAudioStats
import com.example.util.Formatters
import kotlin.math.roundToInt

/**
 * Broadcast-style loudness and diagnostics strip computed directly from decoded PCM windows.
 */
@Composable
fun StudioLoudnessMeterStrip(
    stats: StudioAudioStats,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (stats.hasClippingRisk) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("studio_loudness_meter"),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetricCell(label = "Peak", value = "${String.format("%.1f", stats.peakDbfs)} dB")
                MetricCell(label = "RMS", value = "${String.format("%.1f", stats.rmsDbfs)} dB")
                MetricCell(label = "LUFS", value = "${String.format("%.1f", stats.estimatedLufs)}")
                MetricCell(label = "নীরবতা", value = "${stats.silencePercent}%")
            }
            if (stats.hasClippingRisk) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "অডিওতে ক্লিপিং ঝুঁকি আছে — প্রো লিমিটার চালু করুন",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

/**
 * Precision transport bar inside Editor: -5s, +5s, A-B Loop markers, Clear Loop, and Speed cycle.
 */
@Composable
fun StudioTransportControls(
    playheadMs: Long,
    loopStartMs: Long?,
    loopEndMs: Long?,
    speed: Float,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onClearLoop: () -> Unit,
    onCycleSpeed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onSkipBack,
                modifier = Modifier
                    .weight(1f)
                    .testTag("editor_skip_back_5s"),
            ) {
                Icon(Icons.Rounded.FastRewind, null, Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("-৫ সে.")
            }
            OutlinedButton(
                onClick = onSkipForward,
                modifier = Modifier
                    .weight(1f)
                    .testTag("editor_skip_fwd_5s"),
            ) {
                Icon(Icons.Rounded.FastForward, null, Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("+৫ সে.")
            }
            FilterChip(
                selected = speed != 1.0f,
                onClick = onCycleSpeed,
                leadingIcon = { Icon(Icons.Rounded.Speed, null, Modifier.size(15.dp)) },
                label = { Text("${speed}x") },
                modifier = Modifier.testTag("editor_preview_speed_chip"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = loopStartMs != null,
                onClick = onSetLoopA,
                leadingIcon = { Icon(Icons.Rounded.Loop, null, Modifier.size(15.dp)) },
                label = {
                    Text(
                        if (loopStartMs != null) "A: ${Formatters.formatDuration(loopStartMs)}"
                        else "A সেট করুন",
                        maxLines = 1,
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("editor_loop_a_chip"),
            )
            FilterChip(
                selected = loopEndMs != null,
                onClick = onSetLoopB,
                label = {
                    Text(
                        if (loopEndMs != null) "B: ${Formatters.formatDuration(loopEndMs)}"
                        else "B সেট করুন",
                        maxLines = 1,
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("editor_loop_b_chip"),
            )
            if (loopStartMs != null || loopEndMs != null) {
                IconButton(
                    onClick = onClearLoop,
                    modifier = Modifier.testTag("editor_loop_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "লুপ বন্ধ করুন",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (loopStartMs != null && loopEndMs != null && loopEndMs > loopStartMs + 200L) {
            Text(
                text = "লুপ সক্রিয়: ${Formatters.formatDuration(loopStartMs)} – ${Formatters.formatDuration(loopEndMs)} (প্লেহেড: ${Formatters.formatDuration(playheadMs)})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

/**
 * Pro Broadcast Mastering (80Hz HPF, Vocal Compressor, Limiter) +
 * Background Music Overlay with Auto-Ducking.
 */
@Composable
fun ProMasteringAndBgmCard(
    fxOptions: EditorFxOptions,
    onApplyBroadcastPreset: () -> Unit,
    onHighPassChange: (Boolean) -> Unit,
    onCompressorChange: (Boolean) -> Unit,
    onCompressorAmountChange: (Float) -> Unit,
    onLimiterChange: (Boolean) -> Unit,
    onPickBgm: () -> Unit,
    onClearBgm: () -> Unit,
    onBgmVolumeChange: (Float) -> Unit,
    onBgmAutoDuckChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Card 1: Broadcast Dynamics Mastering
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (fxOptions.hasProDynamics) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "প্রো ডায়নামিক্স ও ক্লিয়ারিটি",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "80Hz লো-কাট, কম্প্রেসর ও লিমিটার",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = onApplyBroadcastPreset,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        modifier = Modifier.testTag("pro_broadcast_preset_button"),
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("পডকাস্ট প্রো")
                    }
                }

                ToggleRow(
                    title = "লো-কাট ফিল্টার (80 Hz HPF)",
                    subtitle = "বাতাস, ফ্যান ও মাইকের ভারী গর্জন কমাবে",
                    checked = fxOptions.highPass80Hz,
                    onCheckedChange = onHighPassChange,
                    testTag = "pro_hpf_switch",
                )
                ToggleRow(
                    title = "ভোকাল কম্প্রেসর",
                    subtitle = "নিচু ও উঁচু কণ্ঠের ভলিউম ব্যালেন্স করবে",
                    checked = fxOptions.compressorEnabled,
                    onCheckedChange = onCompressorChange,
                    testTag = "pro_compressor_switch",
                )
                AnimatedVisibility(visible = fxOptions.compressorEnabled) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "কম্প্রেশন মাত্রা",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "${(fxOptions.compressorAmount * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        Slider(
                            value = fxOptions.compressorAmount,
                            onValueChange = onCompressorAmountChange,
                            valueRange = 0.1f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.secondary,
                                activeTrackColor = MaterialTheme.colorScheme.secondary,
                            ),
                            modifier = Modifier.testTag("pro_compressor_slider"),
                        )
                    }
                }
                ToggleRow(
                    title = "ব্রডকাস্ট লিমিটার (-0.5 dBFS)",
                    subtitle = "অতিরিক্ত শব্দে অডিও ফাটা (Clipping) রোধ করবে",
                    checked = fxOptions.broadcastLimiter,
                    onCheckedChange = onLimiterChange,
                    testTag = "pro_limiter_switch",
                )
            }
        }

        // Card 2: Background Music Overlay + Auto-Ducking
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (fxOptions.hasBgm) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "ব্যাকগ্রাউন্ড মিউজিক মিক্সার (BGM)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (fxOptions.hasBgm) fxOptions.bgmTitle.ifBlank { "মিউজিক যুক্ত হয়েছে" }
                                else "কথার নিচে হালকা মিউজিক ও অটো-ডাকিং",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (fxOptions.hasBgm) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (fxOptions.hasBgm) {
                        IconButton(
                            onClick = onClearBgm,
                            modifier = Modifier.testTag("pro_bgm_clear_button"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "মিউজিক সরান")
                        }
                    }
                }

                OutlinedButton(
                    onClick = onPickBgm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pro_bgm_pick_button"),
                ) {
                    Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (fxOptions.hasBgm) "অন্য মিউজিক বেছে নিন" else "মিউজিক ফাইল যোগ করুন")
                }

                AnimatedVisibility(visible = fxOptions.hasBgm) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "মিউজিক ভলিউম",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "${(fxOptions.bgmVolume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        Slider(
                            value = fxOptions.bgmVolume,
                            onValueChange = onBgmVolumeChange,
                            valueRange = 0.05f..0.60f,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.secondary,
                                activeTrackColor = MaterialTheme.colorScheme.secondary,
                            ),
                            modifier = Modifier.testTag("pro_bgm_volume_slider"),
                        )
                        ToggleRow(
                            title = "অটো-ডাকিং (Auto-Duck)",
                            subtitle = "কথা বললে মিউজিক স্বয়ংক্রিয়ভাবে কমে যাবে",
                            checked = fxOptions.bgmAutoDuck,
                            onCheckedChange = onBgmAutoDuckChange,
                            testTag = "pro_bgm_autoduck_switch",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
