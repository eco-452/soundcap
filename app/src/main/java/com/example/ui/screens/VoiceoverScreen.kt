package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Face3
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.PlaybackState
import com.example.audio.VoiceoverCatalog
import com.example.audio.VoiceoverEngineMode
import com.example.audio.VoiceoverLanguage
import com.example.audio.VoiceoverModelTier
import com.example.audio.VoiceoverScriptMode
import com.example.audio.VoiceoverStyle
import com.example.audio.VoiceoverVoice
import com.example.data.local.RecordingEntity
import com.example.ui.VoiceoverUiState
import com.example.ui.components.StudioPillBadge
import com.example.util.Formatters

private const val SAMPLE_NEWS_SCRIPT =
    "শুভ সন্ধ্যা। আজকের প্রধান খবরে স্বাগতম। প্রযুক্তির দ্রুত অগ্রগতির ফলে এখন বাংলা লেখা থেকেই সরাসরি স্টুডিও মানের ভয়েসওভার তৈরি করা সম্ভব হচ্ছে।"
private const val SAMPLE_STORY_SCRIPT =
    "বৃষ্টি থেমে গেছে। জানালার কাঁচ বেয়ে গড়িয়ে পড়া ফোঁটাগুলোর দিকে তাকিয়ে অরণ্য ভাবছিল—একটি ছোট্ট শুরুও কত বড় স্বপ্নকে ছুঁয়ে ফেলতে পারে।"
private const val SAMPLE_PODCAST_SCRIPT =
    "বক্তা ১: স্বাগতম আমাদের আজকের বাংলা পডকাস্টে! কেমন আছেন?\nবক্তা ২: দারুণ আছি! আজ আমরা কথা বলব কীভাবে পরিষ্কার বাংলা ভয়েসওভার তৈরি করা যায়।"

@Composable
fun VoiceoverScreen(
    state: VoiceoverUiState,
    playbackState: PlaybackState,
    onScriptChange: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onEngineModeChange: (VoiceoverEngineMode) -> Unit,
    onModelTierChange: (VoiceoverModelTier) -> Unit,
    onScriptModeChange: (VoiceoverScriptMode) -> Unit,
    onLanguageChange: (VoiceoverLanguage) -> Unit,
    onStyleChange: (VoiceoverStyle) -> Unit,
    onCustomStyleChange: (String) -> Unit,
    onPrimaryVoiceSelect: (VoiceoverVoice) -> Unit,
    onSecondaryVoiceSelect: (VoiceoverVoice) -> Unit,
    onSpeakerOneNameChange: (String) -> Unit,
    onSpeakerTwoNameChange: (String) -> Unit,
    onBitrateChange: (Int) -> Unit,
    onAutoExportChange: (Boolean) -> Unit,
    onBroadcastMasteringChange: (Boolean) -> Unit = {},
    onInsertVocalTag: (String) -> Unit = {},
    onSaveCustomVoice: (String, String, Boolean) -> Boolean = { _, _, _ -> false },
    onRemoveCustomVoice: (String) -> Unit = {},
    onOpenVoiceCloneStudio: () -> Unit = {},
    onGoRecordSample: () -> Unit = {},
    onApplySample: (String, String, VoiceoverStyle, VoiceoverScriptMode) -> Unit,
    onRefreshOfflineStatus: () -> Unit,
    onOpenOfflineDownloader: () -> Unit,
    onGenerateClick: () -> Unit,
    onPreviewToggle: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    onDownloadToMusic: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddCloneDialog by remember { mutableStateOf(false) }
    val allVoices = remember(state.customVoices) { state.customVoices + VoiceoverCatalog.VOICES }
    val isPlayingResult = state.lastGenerated != null &&
        playbackState.activeKey == "rec:${state.lastGenerated.id}" &&
        playbackState.isPlaying

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ভয়েসওভার স্টুডিও",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "বাংলা লেখা থেকে স্টুডিও মানের MP3 ভয়েস",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StudioPillBadge(
                    text = if (state.engineMode == VoiceoverEngineMode.STUDIO_AI) "PRO TTS" else "OFFLINE",
                )
            }

            // Engine Mode Selector Card
            VoiceoverCard(title = "ভয়েস ইঞ্জিন নির্বাচন") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VoiceoverEngineMode.entries.forEach { mode ->
                        val selected = state.engineMode == mode
                        Surface(
                            onClick = { onEngineModeChange(mode) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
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
                                .weight(1f)
                                .heightIn(min = 60.dp)
                                .testTag("voiceover_engine_${mode.name.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = mode.labelBn,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = mode.subtitleBn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (state.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VoiceoverModelTier.entries.forEach { tier ->
                            FilterChip(
                                selected = state.modelTier == tier,
                                onClick = { onModelTierChange(tier) },
                                label = {
                                    Text(
                                        text = "${tier.labelBn} (${tier.hintBn})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("voiceover_tier_${tier.name.lowercase()}"),
                            )
                        }
                    }
                    Text(
                        text = "কোনো বড় ফাইল ডাউনলোডের প্রয়োজন নেই—ক্লাউডের ভারী নিউরাল মডেল (${state.modelTier.modelName}) দিয়ে সরাসরি প্রাকৃতিক বাংলা ভয়েস তৈরি হয়।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (state.offlineStatus.hasBanglaVoice) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (state.offlineStatus.isChecking) {
                                    "বাংলা অফলাইন ভয়েস পরীক্ষা করা হচ্ছে..."
                                } else {
                                    state.offlineStatus.detailBn
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.offlineStatus.hasBanglaVoice) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onRefreshOfflineStatus,
                                modifier = Modifier.testTag("offline_tts_refresh_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "পুনরায় যাচাই করুন",
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenOfflineDownloader,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("offline_tts_download_button"),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("বাংলা অফলাইন ভয়েস প্যাক ডাউনলোড / সেটআপ")
                    }
                }
            }

            // Script Input Card
            VoiceoverCard(title = "স্ক্রিপ্ট লিখুন") {
                if (state.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VoiceoverScriptMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.scriptMode == mode,
                                onClick = { onScriptModeChange(mode) },
                                label = { Text(mode.labelBn, maxLines = 1) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("voiceover_script_mode_${mode.name.lowercase()}"),
                            )
                        }
                    }
                }

                // Sample Script Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            onApplySample("সংবাদ_ভয়েসওভার", SAMPLE_NEWS_SCRIPT, VoiceoverStyle.NEWS, VoiceoverScriptMode.SINGLE)
                        },
                        label = { Text("নমুনা: খবর") },
                        modifier = Modifier.testTag("sample_script_news"),
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            onApplySample("গল্প_ভয়েসওভার", SAMPLE_STORY_SCRIPT, VoiceoverStyle.STORY, VoiceoverScriptMode.SINGLE)
                        },
                        label = { Text("নমুনা: গল্প") },
                        modifier = Modifier.testTag("sample_script_story"),
                    )
                    if (state.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                onApplySample("বাংলা_পডকাস্ট", SAMPLE_PODCAST_SCRIPT, VoiceoverStyle.NATURAL, VoiceoverScriptMode.PODCAST)
                            },
                            label = { Text("নমুনা: পডকাস্ট") },
                            modifier = Modifier.testTag("sample_script_podcast"),
                        )
                    }
                }

                OutlinedTextField(
                    value = state.title,
                    onValueChange = onTitleChange,
                    singleLine = true,
                    label = { Text("অডিও ফাইলের নাম (ঐচ্ছিক)") },
                    placeholder = { Text("যেমন: ইউটিউব_ইন্ট্রো") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voiceover_title_input"),
                )

                OutlinedTextField(
                    value = state.script,
                    onValueChange = onScriptChange,
                    minLines = 5,
                    maxLines = 10,
                    label = {
                        Text(
                            if (state.scriptMode == VoiceoverScriptMode.PODCAST && state.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                                "সংলাপ লিখুন (${state.speakerOneName}: ... / ${state.speakerTwoName}: ...)"
                            } else {
                                "বাংলা বা ইংরেজি লেখা এখানে লিখুন বা পেস্ট করুন"
                            },
                        )
                    },
                    placeholder = { Text("এখানে আপনার লেখা লিখুন...") },
                    trailingIcon = {
                        if (state.script.isNotEmpty()) {
                            IconButton(
                                onClick = { onScriptChange("") },
                                modifier = Modifier.testTag("voiceover_clear_script"),
                            ) {
                                Icon(Icons.Rounded.Clear, contentDescription = "লেখা মুছুন")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voiceover_script_input"),
                )

                if (state.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                    Text(
                        text = "ভোকাল ইফেক্ট ট্যাগ যোগ করুন",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VoiceoverCatalog.VOCAL_TAGS.forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = { onInsertVocalTag(preset.tag) },
                                label = { Text("+ ${preset.labelBn}", maxLines = 1) },
                                modifier = Modifier.testTag("vocal_tag_${preset.tag.trim('<', '>').replace(' ', '_')}"),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "বড় লেখা স্বয়ংক্রিয়ভাবে ভাগ করে একসাথে MP3 করা হয়।",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${state.script.length} অক্ষর",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            // Language & Voice Selection
            VoiceoverCard(title = "ভাষা ও কণ্ঠ নির্বাচন") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VoiceoverLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = state.language == lang,
                            onClick = { onLanguageChange(lang) },
                            label = { Text(lang.labelBn, maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voiceover_lang_${lang.name.lowercase()}"),
                        )
                    }
                }

                if (state.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                    if (state.scriptMode == VoiceoverScriptMode.PODCAST) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.speakerOneName,
                                onValueChange = onSpeakerOneNameChange,
                                singleLine = true,
                                label = { Text("বক্তা ১ নাম") },
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.speakerTwoName,
                                onValueChange = onSpeakerTwoNameChange,
                                singleLine = true,
                                label = { Text("বক্তা ২ নাম") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = "${state.speakerOneName}-এর কণ্ঠ",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    VoicePickerStrip(
                        voices = allVoices,
                        selectedId = state.primaryVoice.id,
                        onSelect = onPrimaryVoiceSelect,
                        tagPrefix = "voice_primary",
                    )

                    if (state.scriptMode == VoiceoverScriptMode.PODCAST) {
                        Text(
                            text = "${state.speakerTwoName}-এর কণ্ঠ",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        VoicePickerStrip(
                            voices = allVoices,
                            selectedId = state.secondaryVoice.id,
                            onSelect = onSecondaryVoiceSelect,
                            tagPrefix = "voice_secondary",
                        )
                    }

                    // Personal Cloned Voice Manager
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "আমার ক্লোন ভয়েস (${state.customVoices.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                StudioPillBadge(text = "VOICE CLONE")
                            }
                            Text(
                                text = "১) পরিষ্কার ১৫–৩০ সেকেন্ডের ভয়েস রেকর্ড করুন।\n২) Google AI Studio-তে (gemini-3.8-flash-tts → Voice replication) ক্লোন করে voice_... বা voicekey_... ID কপি করুন।\n৩) নিচে যোগ করে নিজের কণ্ঠেই বাংলা MP3 ভয়েসওভার তৈরি করুন।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (state.customVoices.isNotEmpty()) {
                                state.customVoices.forEach { cv ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${cv.labelBn} (${cv.id.take(18)}${if (cv.id.length > 18) "..." else ""})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { onRemoveCustomVoice(cv.id) },
                                            modifier = Modifier.testTag("remove_custom_voice_${cv.id}"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "ক্লোন ভয়েস মুছুন",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onGoRecordSample,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("clone_record_sample_button"),
                                ) {
                                    Icon(Icons.Rounded.Mic, null, Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("স্যাম্পল রেকর্ড", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onOpenVoiceCloneStudio,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("clone_open_aistudio_button"),
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, null, Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("AI Studio", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                            Button(
                                onClick = { showAddCloneDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("clone_add_voice_button"),
                            ) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ক্লোন ভয়েস ID যোগ করুন")
                            }
                        }
                    }

                    Text(
                        text = "ভয়েসের ভঙ্গি (স্টাইল)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VoiceoverStyle.entries.forEach { st ->
                            FilterChip(
                                selected = state.style == st,
                                onClick = { onStyleChange(st) },
                                label = { Text(st.labelBn, maxLines = 1) },
                                modifier = Modifier.testTag("voiceover_style_${st.name.lowercase()}"),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.customStyleNote,
                        onValueChange = onCustomStyleChange,
                        singleLine = true,
                        label = { Text("অতিরিক্ত নির্দেশনা (ঐচ্ছিক, যেমন: slightly slower)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voiceover_custom_style"),
                    )
                }
            }

            // Output Quality & Save Options
            VoiceoverCard(title = "MP3 কোয়ালিটি ও মাস্টারিং") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(128, 192, 256, 320).forEach { kbps ->
                        FilterChip(
                            selected = state.bitrateKbps == kbps,
                            onClick = { onBitrateChange(kbps) },
                            label = { Text("${kbps}k") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voiceover_bitrate_$kbps"),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "প্রো ব্রডকাস্ট মাস্টারিং (ডিফল্ট চালু)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "80 Hz লো-কাট + ভোকাল কম্প্রেসর + -0.5 dBFS লিমিটার ও -1 dBFS নরম্যালাইজেশন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = state.applyBroadcastMastering,
                        onCheckedChange = onBroadcastMasteringChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                            checkedTrackColor = MaterialTheme.colorScheme.secondary,
                        ),
                        modifier = Modifier.testTag("voiceover_broadcast_mastering"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "তৈরি হলেই Music/SoundCap-এ সেভ",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "লাইব্রেরির পাশাপাশি ফোনের মিউজিক ফোল্ডারেও MP3 যাবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = state.autoExportToMusic,
                        onCheckedChange = onAutoExportChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                            checkedTrackColor = MaterialTheme.colorScheme.secondary,
                        ),
                        modifier = Modifier.testTag("voiceover_auto_export"),
                    )
                }
            }

            // Error Box
            if (state.errorBn != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.errorBn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            // Progress Bar
            AnimatedVisibility(visible = state.isGenerating) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = state.statusBn.ifBlank { "ভয়েসওভার তৈরি হচ্ছে..." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            // Primary Generate CTA
            Button(
                onClick = onGenerateClick,
                enabled = !state.isGenerating,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 15.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("voiceover_generate_button"),
            ) {
                Icon(
                    imageVector = if (state.engineMode == VoiceoverEngineMode.STUDIO_AI) {
                        Icons.Rounded.AutoAwesome
                    } else {
                        Icons.Rounded.RecordVoiceOver
                    },
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.isGenerating) "তৈরি হচ্ছে..." else "MP3 ভয়েসওভার তৈরি করুন",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            // Generated Audio Preview Card
            state.lastGenerated?.let { rec ->
                GeneratedVoiceoverResultCard(
                    recording = rec,
                    modelUsed = state.lastModelUsed,
                    isPlaying = isPlayingResult,
                    onPlayToggle = onPreviewToggle,
                    onOpenEditor = { onOpenEditor(rec.id) },
                    onDownload = onDownloadToMusic,
                    onShare = onShare,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showAddCloneDialog) {
        AddCustomVoiceDialog(
            onSave = { name, id, isFemale ->
                if (onSaveCustomVoice(name, id, isFemale)) {
                    showAddCloneDialog = false
                }
            },
            onDismiss = { showAddCloneDialog = false },
        )
    }
}

@Composable
private fun AddCustomVoiceDialog(
    onSave: (String, String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var voiceId by remember { mutableStateOf("") }
    var isFemale by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.RecordVoiceOver,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        title = { Text("ক্লোন ভয়েস ID যোগ করুন") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Google AI Studio-তে Voice replication বা Voice design থেকে পাওয়া ID (যেমন: voice_abc... বা voicekey_xyz...) দিন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("নাম (যেমন: আমার ভয়েস)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_voice_name_input"),
                )
                OutlinedTextField(
                    value = voiceId,
                    onValueChange = { voiceId = it },
                    singleLine = true,
                    label = { Text("Voice ID (voice_... / voicekey_...)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_voice_id_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !isFemale,
                        onClick = { isFemale = false },
                        label = { Text("পুরুষ") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = isFemale,
                        onClick = { isFemale = true },
                        label = { Text("নারী") },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, voiceId, isFemale) },
                enabled = name.isNotBlank() && voiceId.trim().length >= 4,
                modifier = Modifier.testTag("custom_voice_save_confirm"),
            ) {
                Text("সেভ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        },
    )
}

@Composable
private fun VoiceoverCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

@Composable
private fun VoicePickerStrip(
    voices: List<VoiceoverVoice>,
    selectedId: String,
    onSelect: (VoiceoverVoice) -> Unit,
    tagPrefix: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        voices.forEach { voice ->
            val selected = voice.id == selectedId
            Surface(
                onClick = { onSelect(voice) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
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
                    .heightIn(min = 56.dp)
                    .testTag("${tagPrefix}_${voice.id.lowercase()}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (voice.isFemale) Icons.Rounded.Face3 else Icons.Rounded.Face,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.onSecondary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = voice.labelBn,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            text = "${if (voice.isFemale) "নারী" else "পুরুষ"} • ${voice.toneBn}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneratedVoiceoverResultCard(
    recording: RecordingEntity,
    modelUsed: String,
    isPlaying: Boolean,
    onPlayToggle: () -> Unit,
    onOpenEditor: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voiceover_result_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${Formatters.formatDuration(recording.durationMs)} • ${Formatters.formatFileSize(recording.fileSizeBytes)} • ${recording.bitrateKbps} kbps MP3",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                    )
                }
                Surface(
                    onClick = onPlayToggle,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("voiceover_result_play"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "বিরতি" else "প্লে করুন",
                            tint = MaterialTheme.colorScheme.onSecondary,
                        )
                    }
                }
            }

            if (modelUsed.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "মডেল: $modelUsed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenEditor,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("voiceover_result_edit"),
                ) {
                    Icon(Icons.Rounded.ContentCut, null, Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("এডিট", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onDownload,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("voiceover_result_download"),
                ) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("সেভ", maxLines = 1)
                }
                TextButton(
                    onClick = onShare,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("voiceover_result_share"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "শেয়ার", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
