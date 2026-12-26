package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.EditorFxOptions
import com.example.audio.EqPreset
import com.example.audio.FiveBandEqProcessor
import com.example.audio.VoiceChangerPreset
import com.example.util.Formatters
import kotlin.math.roundToInt

@Composable
fun EditorFxSection(
    fxOptions: EditorFxOptions,
    eqPresetId: String,
    activeVoiceChangerId: String = VoiceChangerPreset.NONE.id,
    playheadMs: Long,
    isSplitting: Boolean,
    onNormalizeChange: (Boolean) -> Unit,
    onFadeInChange: (Long) -> Unit,
    onFadeOutChange: (Long) -> Unit,
    onEqBandChange: (Int, Float) -> Unit,
    onApplyEqPreset: (EqPreset) -> Unit,
    onApplyVoiceChanger: (VoiceChangerPreset) -> Unit = {},
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onResetFx: () -> Unit,
    onSplitAtPlayhead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(true) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Split-at-playhead quick action bar
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallSplit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "অডিও ভাগ করুন (Split)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "প্লেহেড: ${Formatters.formatDurationWithTenths(playheadMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedButton(
                    onClick = onSplitAtPlayhead,
                    enabled = !isSplitting,
                    modifier = Modifier.testTag("editor_split_playhead_button"),
                ) {
                    Text(if (isSplitting) "ভাগ হচ্ছে..." else "২ ভাগ করুন")
                }
            }
        }

        // Expandable Studio Mastering Card (Normalize, Fade-In/Out, 5-Band EQ, Speed/Pitch)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (fxOptions.hasAnyEffect) MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Surface(
                    onClick = { expanded = !expanded },
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_fx_toggle_header"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Equalizer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "মাস্টারিং, ৫-ব্যান্ড EQ ও স্পিড",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (fxOptions.hasAnyEffect) "সক্রিয় ইফেক্ট MP3 সেভে যুক্ত হবে"
                                    else "নরমালাইজ, ফেড, ইকুয়ালাইজার ও পিচ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (fxOptions.hasAnyEffect) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "সংকুচিত করুন" else "প্রসারিত করুন",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // 1. Volume Normalization Toggle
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
                                    imageVector = Icons.Rounded.VolumeUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "ভলিউম নরমালাইজ",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "নিচু শব্দ নিরাপদে সমান ও জোরালো করবে",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = fxOptions.normalizeEnabled,
                                onCheckedChange = onNormalizeChange,
                                modifier = Modifier.testTag("editor_normalize_switch"),
                            )
                        }

                        // Fade-In & Fade-Out Sliders
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "ফেড-ইন (শুরুতে)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${String.format("%.1f", fxOptions.fadeInMs / 1000f)} সে.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Slider(
                                value = fxOptions.fadeInMs.toFloat(),
                                onValueChange = { onFadeInChange((it / 250f).roundToInt() * 250L) },
                                valueRange = 0f..5000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.secondary,
                                    activeTrackColor = MaterialTheme.colorScheme.secondary,
                                ),
                                modifier = Modifier.testTag("editor_fade_in_slider"),
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "ফেড-আউট (শেষে)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${String.format("%.1f", fxOptions.fadeOutMs / 1000f)} সে.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Slider(
                                value = fxOptions.fadeOutMs.toFloat(),
                                onValueChange = { onFadeOutChange((it / 250f).roundToInt() * 250L) },
                                valueRange = 0f..5000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.secondary,
                                    activeTrackColor = MaterialTheme.colorScheme.secondary,
                                ),
                                modifier = Modifier.testTag("editor_fade_out_slider"),
                            )
                        }

                        // Voice Changer 1-tap Presets
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "ভয়েস চেঞ্জার ও স্টুডিও ইফেক্ট",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VoiceChangerPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = activeVoiceChangerId == preset.id,
                                    onClick = { onApplyVoiceChanger(preset) },
                                    label = { Text(preset.labelBn) },
                                    modifier = Modifier.testTag("voice_changer_${preset.id}"),
                                )
                            }
                        }

                        // 2. 5-Band Equalizer Presets & Band Sliders
                        Text(
                            text = "৫-ব্যান্ড ইকুয়ালাইজার",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            EqPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = eqPresetId == preset.id,
                                    onClick = { onApplyEqPreset(preset) },
                                    label = { Text(preset.labelBn) },
                                    modifier = Modifier.testTag("eq_preset_${preset.id}"),
                                )
                            }
                        }

                        FiveBandEqProcessor.BAND_LABELS.forEachIndexed { idx, label ->
                            val db = fxOptions.eqBandsDb.getOrElse(idx) { 0f }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(52.dp),
                                )
                                Slider(
                                    value = db,
                                    onValueChange = { onEqBandChange(idx, (it * 2f).roundToInt() / 2f) },
                                    valueRange = -12f..12f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("eq_band_slider_$idx"),
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.tertiary,
                                        activeTrackColor = MaterialTheme.colorScheme.tertiary,
                                    ),
                                )
                                Text(
                                    text = if (db > 0f) "+${db.toInt()}" else "${db.toInt()} dB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.width(42.dp),
                                )
                            }
                        }

                        // 3. Speed & Pitch Sliders
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "গতি ও পিচ (Speed & Pitch)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "প্লেব্যাক গতি (Speed)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${String.format("%.2f", fxOptions.speedMultiplier)}x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Slider(
                                value = fxOptions.speedMultiplier,
                                onValueChange = { onSpeedChange((it * 20f).roundToInt() / 20f) },
                                valueRange = 0.5f..2.0f,
                                modifier = Modifier.testTag("editor_speed_slider"),
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "কণ্ঠের পিচ (Pitch)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val st = fxOptions.pitchSemitones.roundToInt()
                                Text(
                                    text = if (st > 0) "+$st সেমিটোন" else "$st সেমিটোন",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Slider(
                                value = fxOptions.pitchSemitones,
                                onValueChange = { onPitchChange(it.roundToInt().toFloat()) },
                                valueRange = -6f..6f,
                                modifier = Modifier.testTag("editor_pitch_slider"),
                            )
                        }

                        if (fxOptions.hasAnyEffect) {
                            TextButton(
                                onClick = onResetFx,
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .testTag("editor_reset_fx_button"),
                            ) {
                                Icon(Icons.Rounded.RestartAlt, null, Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("সব ইফেক্ট রিসেট করুন")
                            }
                        }
                    }
                }
            }
        }
    }
}
