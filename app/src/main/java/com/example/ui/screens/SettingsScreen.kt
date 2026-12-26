package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.audio.CaptureSource
import com.example.audio.DebugTokenSaveResult
import com.example.audio.getOrCreateDebugAppCheckToken
import com.example.audio.hasGoogleServicesConfig
import com.example.audio.saveDebugAppCheckToken
import com.example.data.preferences.AudioSettings
import com.example.data.preferences.ThemePreference

@Composable
fun SettingsScreen(
    settings: AudioSettings,
    onBitrateChange: (Int) -> Unit,
    onSampleRateChange: (Int) -> Unit,
    onChannelsChange: (Int) -> Unit,
    onDefaultSourceChange: (CaptureSource) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onAutoExportChange: (Boolean) -> Unit,
    onSkipSilenceChange: (Boolean) -> Unit,
    onBlockSystemSoundsChange: (Boolean) -> Unit,
    onNoiseCancelChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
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
            Column {
                Text(
                    text = "স্টুডিও সেটিংস",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "MP3 কোয়ালিটি, অডিও সোর্স ও সেভ লোকেশন",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Bitrate Card
            SettingsSectionCard(title = "MP3 বিটরেট (কোয়ালিটি)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(128, 192, 256, 320).forEach { kbps ->
                        FilterChip(
                            selected = settings.bitrateKbps == kbps,
                            onClick = { onBitrateChange(kbps) },
                            label = { Text("${kbps}k") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("bitrate_$kbps"),
                        )
                    }
                }
                Text(
                    text = "বেশি বিটরেট মানে আরও পরিষ্কার শব্দ, তবে ফাইলের আকার কিছুটা বড় হবে। 192 kbps দৈনন্দিন ব্যবহারের জন্য সেরা।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Sample Rate & Channels Card
            SettingsSectionCard(title = "স্যাম্পল রেট ও চ্যানেল") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = settings.sampleRateHz == 44100,
                        onClick = { onSampleRateChange(44100) },
                        label = { Text("44.1 kHz (CD)") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = settings.sampleRateHz == 48000,
                        onClick = { onSampleRateChange(48000) },
                        label = { Text("48 kHz (HD)") },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = settings.channels == 2,
                        onClick = { onChannelsChange(2) },
                        label = { Text("স্টেরিও (২ চ্যানেল)") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = settings.channels == 1,
                        onClick = { onChannelsChange(1) },
                        label = { Text("মনো (১ চ্যানেল)") },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Default Capture Source
            SettingsSectionCard(title = "ডিফল্ট রেকর্ডিং সোর্স") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CaptureSource.entries.forEach { src ->
                        FilterChip(
                            selected = settings.defaultSource == src,
                            onClick = { onDefaultSourceChange(src) },
                            label = { Text(src.badge) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Automation Toggles
            SettingsSectionCard(title = "শব্দ ব্লক, নয়েস ও সেভ") {
                SettingsToggleRow(
                    title = "মোবাইলের ক্লিক ও নোটিফিকেশন শব্দ ব্লক",
                    subtitle = "টাচ সাউন্ড, রিংটোন ও অ্যালার্ম রেকর্ড থেকে বাদ রাখে।",
                    checked = settings.blockSystemSounds,
                    onCheckedChange = onBlockSystemSoundsChange,
                    testTag = "toggle_block_system_sounds",
                )
                SettingsToggleRow(
                    title = "নয়েস ক্যান্সেল মোড (ডিফল্ট)",
                    subtitle = "ভয়েস বা মাইক্রোফোন রেকর্ডের সময় বাইরের শব্দ কমায়।",
                    checked = settings.noiseCancelEnabled,
                    onCheckedChange = onNoiseCancelChange,
                    testTag = "toggle_noise_cancel",
                )
                SettingsToggleRow(
                    title = "Music/SoundCap ফোল্ডারে অটো-ডাউনলোড",
                    subtitle = "রেকর্ডিং শেষ হওয়ার সাথে সাথেই MP3 ফোনের মিউজিক ফোল্ডারে সেভ হবে।",
                    checked = settings.autoExportToMusic,
                    onCheckedChange = onAutoExportChange,
                    testTag = "toggle_auto_export",
                )
                SettingsToggleRow(
                    title = "রেকর্ডিংয়ের সময় নীরব অংশ স্কিপ করুন",
                    subtitle = "কোনো শব্দ না থাকলে সেই অংশ স্বয়ংক্রিয়ভাবে বাদ দেবে।",
                    checked = settings.skipSilence,
                    onCheckedChange = onSkipSilenceChange,
                    testTag = "toggle_skip_silence",
                )
            }

            // Theme Card
            SettingsSectionCard(title = "থিম") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ThemePreference.entries.forEach { pref ->
                        FilterChip(
                            selected = settings.themePreference == pref,
                            onClick = { onThemeChange(pref) },
                            label = { Text(pref.labelBn, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Helpful Compatibility Guide Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(14.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "ব্যবহারের তথ্য",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "• Android 10+ ডিভাইসে অভ্যন্তরীণ অডিও সরাসরি রেকর্ড হয়।\n• কিছু DRM-সুরক্ষিত অ্যাপ (যেমন স্ট্রিমিং মুভি) সিস্টেম থেকেই রেকর্ড ব্লক করে — তখন মাইক্রোফোন মোড ব্যবহার করুন।\n• সব MP3 ফাইল আপনার ফোনের Music/SoundCap ফোল্ডারে সম্পূর্ণ অফলাইনে সেভ থাকে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            if (BuildConfig.DEBUG) {
                DebugAppCheckTokenCard()
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun DebugAppCheckTokenCard() {
    val context = LocalContext.current
    val hasConfig = remember { hasGoogleServicesConfig(context) }
    var currentToken by remember { mutableStateOf(getOrCreateDebugAppCheckToken(context).orEmpty()) }
    var customInput by remember { mutableStateOf("") }
    var statusBn by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    SettingsSectionCard(title = "AI ডিবাগ টোকেন (App Check)") {
        Text(
            text = "ফোনের APK-তে AI চালু করতে এই টোকেনটি কপি করে Firebase Console → App Check → Manage debug tokens → Add debug token-এর Value ঘরে পেস্ট করে Save করুন।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!hasConfig || currentToken.isBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "এই APK বিল্ডে app/google-services.json ফাইলটি যুক্ত হয়নি (google_app_id পাওয়া যায়নি)। GitHub রিপোতে ফাইলটি ঠিক app/google-services.json নামে ও app/ ফোল্ডারের ভেতরে রেখে আবার APK বিল্ড করুন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp),
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = currentToken,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp),
                )
            }
            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", currentToken))
                    statusIsError = false
                    statusBn = "✓ টোকেন কপি হয়েছে! Firebase Console-এ পেস্ট করুন।"
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("app_check_copy_token"),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("ডিবাগ টোকেন কপি করুন")
            }
        }

        OutlinedTextField(
            value = customInput,
            onValueChange = {
                customInput = it
                statusBn = null
            },
            singleLine = true,
            enabled = hasConfig,
            label = { Text("অথবা Firebase-এ Generate করা টোকেন দিন") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("app_check_token_input"),
        )
        Button(
            onClick = {
                when (saveDebugAppCheckToken(context, customInput)) {
                    DebugTokenSaveResult.SAVED -> {
                        currentToken = customInput.trim()
                        customInput = ""
                        statusIsError = false
                        statusBn = "✓ সেভ হয়েছে! এখন অ্যাপটি পুরো বন্ধ করে আবার খুলুন।"
                    }
                    DebugTokenSaveResult.INVALID_UUID -> {
                        statusIsError = true
                        statusBn = "সঠিক UUID টোকেন দিন (যেমন: 00000000-0000-4000-...)।"
                    }
                    DebugTokenSaveResult.FIREBASE_NOT_CONFIGURED -> {
                        statusIsError = true
                        statusBn = "আগে app/google-services.json ঠিকমতো GitHub-এর app/ ফোল্ডারে রেখে নতুন APK বিল্ড করুন।"
                    }
                }
            },
            enabled = hasConfig && customInput.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("app_check_save_token"),
        ) {
            Text("টোকেন সেভ করুন")
        }
        statusBn?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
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
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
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
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                checkedTrackColor = MaterialTheme.colorScheme.secondary,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}
