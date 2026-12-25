package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NoiseAware
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.StudioEffectPreset
import com.example.data.preferences.AudioSettings

@Composable
fun StudioFxPanel(
    settings: AudioSettings,
    hardwareNsActive: Boolean,
    isRecording: Boolean,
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
    onApplyPreset: (StudioEffectPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (settings.echoEnabled || settings.reverbEnabled || settings.noiseCancelEnabled) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header row (always visible, tappable to expand full FX sliders)
            Surface(
                onClick = { expanded = !expanded },
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_fx_header_toggle"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "নয়েস ক্যান্সেল, ইকো ও রিভার্ব",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isRecording) {
                                "রেকর্ডের মাঝেই লাইভ পরিবর্তন করুন"
                            } else {
                                "সিস্টেম শব্দ ব্লক ও ভয়েস স্টুডিও ইফেক্ট"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "সংকুচিত করুন" else "বিস্তারিত খুলুন",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick toggle chips row (instant one-tap access even when collapsed!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = settings.blockSystemSounds,
                    onClick = { onToggleBlockSystemSounds(!settings.blockSystemSounds) },
                    leadingIcon = {
                        Icon(Icons.Rounded.NotificationsOff, null, Modifier.size(16.dp))
                    },
                    label = { Text("ফোন শব্দ ব্লক") },
                    modifier = Modifier.testTag("chip_block_system_sounds"),
                )
                FilterChip(
                    selected = settings.noiseCancelEnabled,
                    onClick = { onToggleNoiseCancel(!settings.noiseCancelEnabled) },
                    leadingIcon = {
                        Icon(Icons.Rounded.NoiseAware, null, Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            if (hardwareNsActive && isRecording) "নয়েস ক্যান্সেল (HW)" else "নয়েস ক্যান্সেল",
                        )
                    },
                    modifier = Modifier.testTag("chip_noise_cancel"),
                )
                FilterChip(
                    selected = settings.echoEnabled,
                    onClick = { onToggleEcho(!settings.echoEnabled) },
                    leadingIcon = {
                        Icon(Icons.Rounded.SurroundSound, null, Modifier.size(16.dp))
                    },
                    label = { Text("ইকো") },
                    modifier = Modifier.testTag("chip_echo"),
                )
                FilterChip(
                    selected = settings.reverbEnabled,
                    onClick = { onToggleReverb(!settings.reverbEnabled) },
                    leadingIcon = {
                        Icon(Icons.Rounded.SpatialAudio, null, Modifier.size(16.dp))
                    },
                    label = { Text("রিভার্ব") },
                    modifier = Modifier.testTag("chip_reverb"),
                )
            }

            // Expandable Full Studio Mixer Controls
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // One-tap Studio Presets
                    Text(
                        text = "ভয়েস প্রিসেট",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StudioEffectPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.activePresetId == preset.id,
                                onClick = { onApplyPreset(preset) },
                                label = { Text(preset.labelBn) },
                                modifier = Modifier.testTag("fx_preset_${preset.id}"),
                            )
                        }
                    }

                    // System Sound Block Toggle Row
                    FxToggleHeader(
                        title = "মোবাইলের টাচ/নোটিফিকেশন শব্দ ব্লক",
                        subtitle = "ক্লিক, কীবোর্ড, অ্যালার্ম ও রিংটোন রেকর্ড থেকে বাদ রাখবে",
                        checked = settings.blockSystemSounds,
                        onCheckedChange = onToggleBlockSystemSounds,
                    )

                    // Noise Cancellation Section
                    FxToggleHeader(
                        title = "নয়েস ক্যান্সেল মোড",
                        subtitle = "ফ্যান, বাতাস ও বাইরের হিসহিসে শব্দ কমায়",
                        checked = settings.noiseCancelEnabled,
                        onCheckedChange = onToggleNoiseCancel,
                    )
                    if (settings.noiseCancelEnabled) {
                        FxSliderRow(
                            label = "শক্তি",
                            valueText = "${(settings.noiseCancelStrength * 100).toInt()}%",
                            value = settings.noiseCancelStrength,
                            valueRange = 0.1f..1f,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            onValueChange = onNoiseCancelStrengthChange,
                        )
                    }

                    // Voice Boost
                    FxSliderRow(
                        label = "ভয়েস বুস্ট",
                        valueText = "${String.format("%.1f", settings.voiceBoost)}x",
                        value = settings.voiceBoost,
                        valueRange = 0.6f..2.0f,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onValueChange = onVoiceBoostChange,
                    )

                    // Echo Controls
                    FxToggleHeader(
                        title = "ইকো মোড (Echo)",
                        subtitle = "গানে বা ভয়েসে প্রতিধ্বনি যুক্ত করে",
                        checked = settings.echoEnabled,
                        onCheckedChange = onToggleEcho,
                    )
                    if (settings.echoEnabled) {
                        FxSliderRow(
                            label = "ইকো পরিমাণ",
                            valueText = "${(settings.echoMix * 100).toInt()}%",
                            value = settings.echoMix,
                            valueRange = 0.05f..0.80f,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            onValueChange = onEchoMixChange,
                        )
                        FxSliderRow(
                            label = "ইকো ডিলে",
                            valueText = "${settings.echoDelayMs} ms",
                            value = settings.echoDelayMs.toFloat(),
                            valueRange = 140f..580f,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            onValueChange = { onEchoDelayChange(it.toInt()) },
                        )
                    }

                    // Reverb Controls
                    FxToggleHeader(
                        title = "রিভার্ব মোড (Reverb)",
                        subtitle = "স্টুডিও রুম বা হলের মতো গভীর সাউন্ড তৈরি করে",
                        checked = settings.reverbEnabled,
                        onCheckedChange = onToggleReverb,
                    )
                    if (settings.reverbEnabled) {
                        FxSliderRow(
                            label = "রিভার্ব পরিমাণ",
                            valueText = "${(settings.reverbMix * 100).toInt()}%",
                            value = settings.reverbMix,
                            valueRange = 0.05f..0.80f,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            onValueChange = onReverbMixChange,
                        )
                        val roomLabel = when {
                            settings.reverbRoomSize < 0.40f -> "ছোট রুম"
                            settings.reverbRoomSize < 0.68f -> "স্টুডিও"
                            else -> "বড় হল"
                        }
                        FxSliderRow(
                            label = "রুম সাইজ",
                            valueText = roomLabel,
                            value = settings.reverbRoomSize,
                            valueRange = 0.22f..0.90f,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            onValueChange = onReverbRoomSizeChange,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FxToggleHeader(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                checkedTrackColor = MaterialTheme.colorScheme.secondary,
            ),
        )
    }
}

@Composable
private fun FxSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: androidx.compose.ui.graphics.Color,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
            ),
            modifier = Modifier.height(28.dp),
        )
    }
}
