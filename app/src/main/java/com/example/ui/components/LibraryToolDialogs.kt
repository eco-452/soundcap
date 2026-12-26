package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.audio.AudioMarker
import com.example.audio.AudioMarkerCodec
import com.example.audio.ExportAudioFormat
import com.example.audio.RecordingFolders
import com.example.audio.SubtitleExportFormat
import com.example.audio.SubtitleExporter
import com.example.audio.TranscriptLanguage
import com.example.data.local.RecordingEntity
import com.example.ui.TranscriptDialogState
import com.example.util.Formatters
import java.io.File

@Composable
fun TranscriptDialog(
    state: TranscriptDialogState,
    onStartTranscribe: (RecordingEntity, TranscriptLanguage) -> Unit,
    onSummarize: (RecordingEntity, TranscriptLanguage) -> Unit = { _, _ -> },
    onGenerateChapters: (RecordingEntity, TranscriptLanguage) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
    onCopyToast: () -> Unit,
) {
    val target = state.targetRecording ?: return
    val context = LocalContext.current
    var selectedLang by remember(target.id) { mutableStateOf(TranscriptLanguage.AUTO) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        title = {
            Text(
                text = "অডিও থেকে লেখা (AI)",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = target.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TranscriptLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = selectedLang == lang,
                            onClick = { selectedLang = lang },
                            enabled = !state.isLoading,
                            label = { Text(lang.labelBn) },
                            modifier = Modifier.testTag("transcript_lang_${lang.name.lowercase()}"),
                        )
                    }
                }

                if (state.isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "অডিও শুনে লেখা তৈরি হচ্ছে...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }

                if (state.errorBn != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.errorBn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                if (state.text.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp),
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText(target.title, state.text))
                                onCopyToast()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("transcript_copy_button"),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("কপি")
                        }
                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, target.title)
                                    putExtra(Intent.EXTRA_TEXT, state.text)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "ট্রান্সক্রিপ্ট শেয়ার করুন"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("transcript_share_button"),
                        ) {
                            Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("শেয়ার")
                        }
                    }
                }

                // Pro AI Summary & Auto-Chapter Markers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onSummarize(target, selectedLang) },
                        enabled = !state.isLoading && !state.isSummarizing && !state.isGeneratingChapters,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("transcript_summary_button"),
                    ) {
                        Text(
                            text = if (state.isSummarizing) "সারাংশ হচ্ছে..." else "AI সারাংশ",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = { onGenerateChapters(target, selectedLang) },
                        enabled = !state.isLoading && !state.isSummarizing && !state.isGeneratingChapters,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("transcript_chapters_button"),
                    ) {
                        Text(
                            text = if (state.isGeneratingChapters) "চ্যাপ্টার..." else "অটো-চ্যাপ্টার",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (state.chapterCountCreated > 0) {
                    Text(
                        text = "✓ ${state.chapterCountCreated}টি চ্যাপ্টার মার্কার রেকর্ডিংয়ে সেভ হয়েছে!",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                if (state.summaryText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "AI সারাংশ ও মূল পয়েন্ট",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = state.summaryText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                // Export as real .srt, .vtt, or .txt via FileProvider
                val markers = remember(target.markersJson) { AudioMarkerCodec.decode(target.markersJson) }
                if (state.text.isNotBlank() || state.summaryText.isNotBlank() || markers.isNotEmpty()) {
                    Text(
                        text = "সাবটাইটেল / নোটস এক্সপোর্ট",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SubtitleExportFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    shareSubtitleFile(
                                        context = context,
                                        recording = target,
                                        format = fmt,
                                        transcript = state.text,
                                        summary = state.summaryText,
                                    )
                                },
                                label = { Text(fmt.extension.uppercase()) },
                                modifier = Modifier.testTag("export_subtitle_${fmt.extension}"),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onStartTranscribe(target, selectedLang) },
                enabled = !state.isLoading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                modifier = Modifier.testTag("transcript_generate_button"),
            ) {
                Text(if (state.text.isBlank()) "লেখায় রূপান্তর করুন" else "আবার তৈরি করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বন্ধ করুন") }
        },
    )
}

@Composable
fun FormatConvertDialog(
    recording: RecordingEntity,
    onSelectFormat: (ExportAudioFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Transform,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        title = { Text("ফরম্যাট ও সাইজ কনভার্ট") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "“${recording.title}” কোন ফরম্যাটে Music/SoundCap ফোল্ডারে সেভ করবেন?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ExportAudioFormat.entries.forEach { fmt ->
                    Surface(
                        onClick = { onSelectFormat(fmt) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("format_convert_${fmt.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = fmt.labelBn,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = fmt.subtitleBn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StudioPillBadge(text = fmt.extension.uppercase())
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        },
    )
}

@Composable
fun FolderPickerDialog(
    recording: RecordingEntity,
    existingFolders: List<String>,
    onSaveFolder: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var folderInput by remember(recording.id) { mutableStateOf(recording.folderName) }
    val suggestions = remember(existingFolders) {
        (RecordingFolders.PRESETS + existingFolders.filter { it.isNotBlank() }).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        title = { Text("ফোল্ডার / ক্যাটাগরি") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "“${recording.title}” কোন ফোল্ডারে রাখতে চান?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = folderInput,
                    onValueChange = { folderInput = it },
                    singleLine = true,
                    label = { Text("ফোল্ডারের নাম (খালি রাখলে আনক্যাটাগরাইজড)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("folder_name_input"),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    suggestions.forEach { folder ->
                        FilterChip(
                            selected = folderInput.equals(folder, ignoreCase = true),
                            onClick = { folderInput = folder },
                            label = { Text(folder) },
                            modifier = Modifier.testTag("folder_chip_$folder"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveFolder(folderInput.trim()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                modifier = Modifier.testTag("folder_save_button"),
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
fun MarkersDialog(
    recording: RecordingEntity,
    currentPlayPosMs: Long,
    onJumpTo: (Long) -> Unit,
    onAddMarker: (Long, String) -> Unit,
    onDeleteMarker: (Int) -> Unit,
    onSplitByMarkers: () -> Unit,
    onDismiss: () -> Unit,
) {
    val markers = remember(recording.markersJson) { AudioMarkerCodec.decode(recording.markersJson) }
    var newLabel by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.BookmarkAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        title = { Text("টাইমস্ট্যাম্প মার্কার (${markers.size})") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newLabel,
                        onValueChange = { newLabel = it },
                        singleLine = true,
                        label = { Text("মার্কার নোট (${Formatters.formatDuration(currentPlayPosMs)})") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("marker_label_input"),
                    )
                    Button(
                        onClick = {
                            onAddMarker(
                                currentPlayPosMs.coerceIn(0L, recording.durationMs.coerceAtLeast(0L)),
                                newLabel.trim(),
                            )
                            newLabel = ""
                        },
                        modifier = Modifier.testTag("marker_add_confirm_button"),
                    ) {
                        Text("যোগ")
                    }
                }

                if (markers.isEmpty()) {
                    Text(
                        text = "কোনো মার্কার নেই। প্লে করার সময় বা রেকর্ডিং চলাকালীন মার্কার যোগ করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    markers.forEachIndexed { idx, marker: AudioMarker ->
                        Surface(
                            onClick = { onJumpTo(marker.timestampMs) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("marker_row_$idx"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "এখানে যান",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = Formatters.formatDuration(marker.timestampMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = marker.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onDeleteMarker(idx) },
                                    modifier = Modifier.testTag("marker_delete_$idx"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "মার্কার মুছুন",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onSplitByMarkers,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("split_by_markers_button"),
                    ) {
                        Icon(Icons.Rounded.CallSplit, null, Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("মার্কার অনুযায়ী স্প্লিট করুন")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বন্ধ করুন") }
        },
    )
}

private fun shareSubtitleFile(
    context: Context,
    recording: RecordingEntity,
    format: SubtitleExportFormat,
    transcript: String,
    summary: String,
) {
    runCatching {
        val markers = AudioMarkerCodec.decode(recording.markersJson)
        val safeBase = recording.title
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .take(36)
            .ifBlank { "SoundCap" }
        val fileName = "$safeBase.${format.extension}"
        val content = when (format) {
            SubtitleExportFormat.SRT -> {
                val cues = SubtitleExporter.buildCues(transcript, markers, recording.durationMs)
                SubtitleExporter.formatSrt(cues)
            }
            SubtitleExportFormat.VTT -> {
                val cues = SubtitleExporter.buildCues(transcript, markers, recording.durationMs)
                SubtitleExporter.formatVtt(cues)
            }
            SubtitleExportFormat.TXT -> {
                SubtitleExporter.formatNotesTxt(
                    title = recording.title,
                    durationMs = recording.durationMs,
                    markers = markers,
                    transcript = transcript,
                    summary = summary,
                )
            }
        }
        val dir = File(context.cacheDir, "temp").apply { mkdirs() }
        val outFile = File(dir, fileName)
        outFile.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "${format.labelBn} এক্সপোর্ট করুন"))
    }
}
