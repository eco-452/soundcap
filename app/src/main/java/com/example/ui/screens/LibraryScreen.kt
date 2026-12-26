package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.AudioMarkerCodec
import com.example.audio.ExportAudioFormat
import com.example.audio.PlaybackState
import com.example.audio.RingtoneHelper
import com.example.audio.SystemToneType
import com.example.audio.TranscriptLanguage
import com.example.data.local.RecordingEntity
import com.example.ui.TranscriptDialogState
import com.example.ui.components.FolderPickerDialog
import com.example.ui.components.FormatConvertDialog
import com.example.ui.components.Id3TagDialog
import com.example.ui.components.MarkersDialog
import com.example.ui.components.StudioPillBadge
import com.example.ui.components.TranscriptDialog
import com.example.util.Formatters
import java.io.File

@Composable
fun LibraryScreen(
    recordings: List<RecordingEntity>,
    totalCount: Int,
    totalStorageBytes: Long,
    searchQuery: String,
    activeFilter: String?,
    playbackState: PlaybackState,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String?) -> Unit,
    onPlayToggle: (RecordingEntity) -> Unit,
    onEdit: (RecordingEntity) -> Unit,
    onDownloadToMusic: (RecordingEntity) -> Unit,
    onSaveAsCustom: (RecordingEntity) -> Unit,
    onShare: (RecordingEntity) -> Unit,
    onRename: (RecordingEntity, String) -> Unit,
    onDelete: (RecordingEntity) -> Unit,
    onImportLocalFile: () -> Unit,
    isMergeMode: Boolean = false,
    selectedForMergeIds: Set<Long> = emptySet(),
    toolBusyMessage: String? = null,
    toolProgress: Float = 0f,
    onToggleMergeMode: () -> Unit = {},
    onToggleMergeSelection: (Long) -> Unit = {},
    onMergeSelected: (String) -> Unit = {},
    onSplitEqualParts: (RecordingEntity, Int) -> Unit = { _, _ -> },
    onSaveId3Tags: (RecordingEntity, String, String, String, String, Uri?) -> Unit = { _, _, _, _, _, _ -> },
    onSetAsSystemTone: (RecordingEntity, SystemToneType) -> Unit = { _, _ -> },
    activeFolder: String? = null,
    availableFolders: List<String> = emptyList(),
    transcriptState: TranscriptDialogState = TranscriptDialogState(),
    onFolderFilterChange: (String?) -> Unit = {},
    onSetFolder: (RecordingEntity, String) -> Unit = { _, _ -> },
    onOpenTranscript: (RecordingEntity) -> Unit = {},
    onStartTranscribe: (RecordingEntity, TranscriptLanguage) -> Unit = { _, _ -> },
    onSummarize: (RecordingEntity, TranscriptLanguage) -> Unit = { _, _ -> },
    onGenerateChapters: (RecordingEntity, TranscriptLanguage) -> Unit = { _, _ -> },
    onDismissTranscript: () -> Unit = {},
    onCopyTranscriptToast: () -> Unit = {},
    onConvertFormat: (RecordingEntity, ExportAudioFormat) -> Unit = { _, _ -> },
    onAddMarker: (RecordingEntity, Long, String) -> Unit = { _, _, _ -> },
    onDeleteMarker: (RecordingEntity, Int) -> Unit = { _, _ -> },
    onSplitByMarkers: (RecordingEntity) -> Unit = {},
    onSeekPlayback: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var renameTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var id3Target by remember { mutableStateOf<RecordingEntity?>(null) }
    var splitTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var toneTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var formatTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var folderTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var markerTargetId by remember { mutableStateOf<Long?>(null) }
    var showMergeTitleDialog by remember { mutableStateOf(false) }
    var mergeTitleText by remember { mutableStateOf("Merged_Audio") }
    var showWriteSettingsDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .padding(horizontal = 18.dp),
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "MP3 লাইব্রেরি",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "$totalCount টি ফাইল • মোট ${Formatters.formatFileSize(totalStorageBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (totalCount >= 2) {
                        FilterChip(
                            selected = isMergeMode,
                            onClick = onToggleMergeMode,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isMergeMode) Icons.Rounded.Close else Icons.Rounded.Merge,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(if (isMergeMode) "বাতিল" else "মার্জ") },
                            modifier = Modifier.testTag("library_merge_mode_button"),
                        )
                    } else {
                        StudioPillBadge(
                            text = "Music/SoundCap",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = toolBusyMessage != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = toolBusyMessage ?: "",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { toolProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp)),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("রেকর্ডিং খুঁজুন...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "সার্চ মুছুন",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.secondary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input"),
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Source Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = activeFilter == null,
                    onClick = { onFilterChange(null) },
                    label = { Text("সবগুলো") },
                )
                FilterChip(
                    selected = activeFilter == "internal",
                    onClick = { onFilterChange("internal") },
                    label = { Text("অ্যাপ/ওয়েব") },
                )
                FilterChip(
                    selected = activeFilter == "my_voice",
                    onClick = { onFilterChange("my_voice") },
                    label = { Text("আমার ভয়েস") },
                )
                FilterChip(
                    selected = activeFilter == "local",
                    onClick = { onFilterChange("local") },
                    label = { Text("লোকাল ফাইল") },
                )
                FilterChip(
                    selected = activeFilter == "mixed",
                    onClick = { onFilterChange("mixed") },
                    label = { Text("অ্যাপ + মাইক") },
                )
                FilterChip(
                    selected = activeFilter == "microphone",
                    onClick = { onFilterChange("microphone") },
                    label = { Text("মাইক্রোফোন") },
                )
                FilterChip(
                    selected = activeFilter == "merged",
                    onClick = { onFilterChange("merged") },
                    label = { Text("মার্জড") },
                )
            }

            // Folder Filter Chips
            if (availableFolders.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = activeFolder == null,
                        onClick = { onFolderFilterChange(null) },
                        leadingIcon = { Icon(Icons.Rounded.Folder, null, Modifier.size(16.dp)) },
                        label = { Text("সব ফোল্ডার") },
                        modifier = Modifier.testTag("folder_filter_all"),
                    )
                    availableFolders.forEach { folder ->
                        FilterChip(
                            selected = activeFolder.equals(folder, ignoreCase = true),
                            onClick = { onFolderFilterChange(folder) },
                            label = { Text(folder) },
                            modifier = Modifier.testTag("folder_filter_$folder"),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (recordings.isEmpty()) {
                EmptyLibraryState(
                    isFiltered = searchQuery.isNotBlank() || activeFilter != null || activeFolder != null,
                    onImportLocal = onImportLocalFile,
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 112.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(recordings, key = { it.id }) { recording ->
                        val isActive = playbackState.activeKey == "rec:${recording.id}"
                        RecordingItemCard(
                            recording = recording,
                            isPlaying = isActive && playbackState.isPlaying,
                            isActive = isActive,
                            isMergeMode = isMergeMode,
                            isSelectedForMerge = recording.id in selectedForMergeIds,
                            onToggleMergeSelect = { onToggleMergeSelection(recording.id) },
                            onPlayToggle = { onPlayToggle(recording) },
                            onEdit = { onEdit(recording) },
                            onDownload = { onDownloadToMusic(recording) },
                            onSaveAs = { onSaveAsCustom(recording) },
                            onShare = { onShare(recording) },
                            onSplitClick = { splitTarget = recording },
                            onId3Click = { id3Target = recording },
                            onRingtoneClick = { toneTarget = recording },
                            onTranscriptClick = { onOpenTranscript(recording) },
                            onFormatConvertClick = { formatTarget = recording },
                            onFolderClick = { folderTarget = recording },
                            onMarkersClick = { markerTargetId = recording.id },
                            onRenameClick = {
                                renameTarget = recording
                                renameText = recording.title
                            },
                            onDeleteClick = { deleteTarget = recording },
                        )
                    }
                }
            }
        }

        // Sticky Merge Action Bar when in Merge Mode
        AnimatedVisibility(
            visible = isMergeMode,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${selectedForMergeIds.size}টি অডিও নির্বাচিত",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Button(
                        onClick = {
                            mergeTitleText = "Merged_${System.currentTimeMillis() % 1000}"
                            showMergeTitleDialog = true
                        },
                        enabled = selectedForMergeIds.size >= 2,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                        modifier = Modifier.testTag("library_merge_confirm_button"),
                    ) {
                        Icon(Icons.Rounded.Merge, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("একসাথে জোড়া দিন")
                    }
                }
            }
        }

        // Floating Action Button to import local file -> MP3
        if (!isMergeMode) {
            FloatingActionButton(
                onClick = onImportLocalFile,
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 18.dp)
                    .testTag("library_import_fab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "লোকাল ফাইল থেকে MP3 তৈরি করুন",
                )
            }
        }
    }

    // Rename Dialog
    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("ফাইলের নাম পরিবর্তন করুন") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("নতুন নাম") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        renameTarget?.let { onRename(it, renameText) }
                        renameTarget = null
                    },
                ) { Text("সেভ করুন") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("বাতিল") }
            },
        )
    }

    // Delete Confirmation Dialog
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("রেকর্ডিং মুছে ফেলবেন?") },
            text = {
                Text("“${deleteTarget?.title}” অ্যাপ লাইব্রেরি থেকে স্থায়ীভাবে মুছে যাবে।")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget?.let(onDelete)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) { Text("মুছে ফেলুন") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("বাতিল") }
            },
        )
    }
    // Merge Title Dialog
    if (showMergeTitleDialog) {
        AlertDialog(
            onDismissRequest = { showMergeTitleDialog = false },
            title = { Text("মার্জ করা MP3 এর নাম দিন") },
            text = {
                OutlinedTextField(
                    value = mergeTitleText,
                    onValueChange = { mergeTitleText = it },
                    singleLine = true,
                    label = { Text("ফাইলের নাম") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMergeTitleDialog = false
                        onMergeSelected(mergeTitleText)
                    },
                ) { Text("মার্জ শুরু করুন") }
            },
            dismissButton = {
                TextButton(onClick = { showMergeTitleDialog = false }) { Text("বাতিল") }
            },
        )
    }

    // Split Parts Dialog
    splitTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { splitTarget = null },
            title = { Text("অডিও ভাগ করুন (Split)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("“${target.title}” কয়টি সমান অংশে ভাগ করতে চান?")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 3, 4).forEach { parts ->
                            Button(
                                onClick = {
                                    splitTarget = null
                                    onSplitEqualParts(target, parts)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("$parts ভাগ")
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { splitTarget = null }) { Text("বাতিল") }
            },
        )
    }

    // ID3 Tag & Cover Art Dialog
    id3Target?.let { target ->
        Id3TagDialog(
            recording = target,
            onDismiss = { id3Target = null },
            onSave = { title, artist, album, year, coverUri ->
                id3Target = null
                onSaveId3Tags(target, title, artist, album, year, coverUri)
            },
        )
    }

    // Ringtone / Alarm / Notification Dialog
    toneTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { toneTarget = null },
            title = { Text("সিস্টেম টোন হিসেবে সেট করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("“${target.title}” কোথায় ব্যবহার করতে চান?")
                    SystemToneType.entries.forEach { toneType ->
                        Surface(
                            onClick = {
                                if (RingtoneHelper.canWriteSettings(context)) {
                                    toneTarget = null
                                    onSetAsSystemTone(target, toneType)
                                } else {
                                    showWriteSettingsDialog = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("set_tone_${toneType.name.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "${toneType.labelBn} হিসেবে সেট করুন",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { toneTarget = null }) { Text("বাতিল") }
            },
        )
    }

    // Write Settings Permission Explanation Dialog
    if (showWriteSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showWriteSettingsDialog = false },
            title = { Text("সেটিংস পরিবর্তনের অনুমতি") },
            text = {
                Text("রিংটোন বা অ্যালার্ম সেট করতে Android-এর “Modify system settings” অনুমতিটি চালু করা প্রয়োজন।")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showWriteSettingsDialog = false
                        runCatching { context.startActivity(RingtoneHelper.createWriteSettingsIntent(context)) }
                    },
                ) { Text("অনুমতি দিন") }
            },
            dismissButton = {
                TextButton(onClick = { showWriteSettingsDialog = false }) { Text("পরে করব") }
            },
        )
    }

    // AI Transcription, Summary, Chapters & SRT/VTT Export Dialog
    if (transcriptState.targetRecording != null) {
        TranscriptDialog(
            state = transcriptState,
            onStartTranscribe = onStartTranscribe,
            onSummarize = onSummarize,
            onGenerateChapters = onGenerateChapters,
            onDismiss = onDismissTranscript,
            onCopyToast = onCopyTranscriptToast,
        )
    }

    // Format Conversion Dialog (WAV / M4A / compressed MP3)
    formatTarget?.let { target ->
        FormatConvertDialog(
            recording = target,
            onSelectFormat = { fmt ->
                formatTarget = null
                onConvertFormat(target, fmt)
            },
            onDismiss = { formatTarget = null },
        )
    }

    // Folder Picker Dialog
    folderTarget?.let { target ->
        FolderPickerDialog(
            recording = target,
            existingFolders = availableFolders,
            onSaveFolder = { folder ->
                folderTarget = null
                onSetFolder(target, folder)
            },
            onDismiss = { folderTarget = null },
        )
    }

    // Timestamp Markers Dialog (lookup latest entity so newly added/deleted markers refresh live)
    markerTargetId?.let { id ->
        val latest = recordings.firstOrNull { it.id == id }
        if (latest == null) {
            markerTargetId = null
        } else {
            val posMs = if (playbackState.activeKey == "rec:${latest.id}") {
                playbackState.positionMs.toLong()
            } else 0L
            MarkersDialog(
                recording = latest,
                currentPlayPosMs = posMs,
                onJumpTo = { ts ->
                    if (playbackState.activeKey != "rec:${latest.id}") {
                        onPlayToggle(latest)
                    }
                    onSeekPlayback(ts.toInt())
                },
                onAddMarker = { ts, label -> onAddMarker(latest, ts, label) },
                onDeleteMarker = { idx -> onDeleteMarker(latest, idx) },
                onSplitByMarkers = {
                    markerTargetId = null
                    onSplitByMarkers(latest)
                },
                onDismiss = { markerTargetId = null },
            )
        }
    }
}

@Composable
private fun RecordingItemCard(
    recording: RecordingEntity,
    isPlaying: Boolean,
    isActive: Boolean,
    isMergeMode: Boolean,
    isSelectedForMerge: Boolean,
    onToggleMergeSelect: () -> Unit,
    onPlayToggle: () -> Unit,
    onEdit: () -> Unit,
    onDownload: () -> Unit,
    onSaveAs: () -> Unit,
    onShare: () -> Unit,
    onSplitClick: () -> Unit,
    onId3Click: () -> Unit,
    onRingtoneClick: () -> Unit,
    onTranscriptClick: () -> Unit,
    onFormatConvertClick: () -> Unit,
    onFolderClick: () -> Unit,
    onMarkersClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val coverFile = remember(recording.coverArtPath) {
        recording.coverArtPath?.let { File(it).takeIf { f -> f.exists() } }
    }

    Surface(
        onClick = { if (isMergeMode) onToggleMergeSelect() else onPlayToggle() },
        shape = RoundedCornerShape(18.dp),
        color = if (isActive || isSelectedForMerge) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (isActive) 1.4.dp else 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recording_card_${recording.id}"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isMergeMode) {
                    Checkbox(
                        checked = isSelectedForMerge,
                        onCheckedChange = { onToggleMergeSelect() },
                        modifier = Modifier.testTag("merge_checkbox_${recording.id}"),
                    )
                }

                // Cover Art or Play/Pause Circle Button (48dp touch target)
                Surface(
                    onClick = if (isMergeMode) onToggleMergeSelect else onPlayToggle,
                    shape = if (coverFile != null) RoundedCornerShape(12.dp) else CircleShape,
                    color = if (isPlaying) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("play_recording_${recording.id}"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (coverFile != null) {
                            AsyncImage(
                                model = coverFile,
                                contentDescription = recording.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "বিরতি" else "প্লে করুন",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "বিরতি" else "প্লে করুন",
                                tint = if (isPlaying) {
                                    MaterialTheme.colorScheme.onSecondary
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (recording.artist.isNotBlank()) {
                        Text(
                            text = if (recording.album.isNotBlank()) "${recording.artist} • ${recording.album}"
                            else recording.artist,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = Formatters.formatDuration(recording.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = Formatters.formatFileSize(recording.fileSizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${recording.bitrateKbps}k",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${Formatters.sourceLabelBn(recording.sourceType)} • ${Formatters.formatDateTime(recording.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (recording.isExported) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "ডাউনলোড সম্পন্ন",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    val markerCount = remember(recording.markersJson) {
                        AudioMarkerCodec.decode(recording.markersJson).size
                    }
                    if (recording.folderName.isNotBlank() || markerCount > 0 || recording.transcript.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (recording.folderName.isNotBlank()) {
                                StudioPillBadge(text = recording.folderName)
                            }
                            if (markerCount > 0) {
                                StudioPillBadge(
                                    text = "$markerCount মার্কার",
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (recording.transcript.isNotBlank()) {
                                StudioPillBadge(
                                    text = "টেক্সট আছে",
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("recording_menu_${recording.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "আরও অপশন",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("ট্রিম ও এডিট") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCut, null) },
                            onClick = { menuExpanded = false; onEdit() },
                        )
                        DropdownMenuItem(
                            text = { Text("টেক্সটে রূপান্তর (AI)") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                            onClick = { menuExpanded = false; onTranscriptClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("ফরম্যাট কনভার্ট (WAV/M4A)") },
                            leadingIcon = { Icon(Icons.Rounded.Transform, null) },
                            onClick = { menuExpanded = false; onFormatConvertClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("ফোল্ডারে রাখুন") },
                            leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                            onClick = { menuExpanded = false; onFolderClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("টাইমস্ট্যাম্প মার্কার") },
                            leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, null) },
                            onClick = { menuExpanded = false; onMarkersClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("ভাগ করুন (Split)") },
                            leadingIcon = { Icon(Icons.Rounded.CallSplit, null) },
                            onClick = { menuExpanded = false; onSplitClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("ট্যাগ ও কভার আর্ট (ID3)") },
                            leadingIcon = { Icon(Icons.Rounded.Album, null) },
                            onClick = { menuExpanded = false; onId3Click() },
                        )
                        DropdownMenuItem(
                            text = { Text("রিংটোন / অ্যালার্ম সেট") },
                            leadingIcon = { Icon(Icons.Rounded.MusicNote, null) },
                            onClick = { menuExpanded = false; onRingtoneClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("Music ফোল্ডারে ডাউনলোড") },
                            leadingIcon = { Icon(Icons.Rounded.Download, null) },
                            onClick = { menuExpanded = false; onDownload() },
                        )
                        DropdownMenuItem(
                            text = { Text("অন্য ফোল্ডারে সেভ") },
                            leadingIcon = { Icon(Icons.Rounded.FolderCopy, null) },
                            onClick = { menuExpanded = false; onSaveAs() },
                        )
                        DropdownMenuItem(
                            text = { Text("শেয়ার করুন") },
                            leadingIcon = { Icon(Icons.Rounded.Share, null) },
                            onClick = { menuExpanded = false; onShare() },
                        )
                        DropdownMenuItem(
                            text = { Text("নাম পরিবর্তন") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                            onClick = { menuExpanded = false; onRenameClick() },
                        )
                        DropdownMenuItem(
                            text = { Text("মুছে ফেলুন", color = MaterialTheme.colorScheme.primary) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            onClick = { menuExpanded = false; onDeleteClick() },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick Action Row directly on the card: Edit/Trim + Download MP3 + Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    onClick = onEdit,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_recording_${recording.id}"),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCut,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "ট্রিম ও এডিট",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
                Surface(
                    onClick = onDownload,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("download_recording_${recording.id}"),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (recording.isExported) "আবার সেভ" else "MP3 ডাউনলোড",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    isFiltered: Boolean,
    onImportLocal: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_recordings_1798224770086)
    } else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = R.drawable.img_empty_recordings_1798224770086,
            contentDescription = "কোনো রেকর্ডিং নেই",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(22.dp)),
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = if (isFiltered) "কোনো মিল পাওয়া যায়নি" else "এখনো কোনো MP3 সেভ নেই",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isFiltered) {
                "অন্য নাম লিখে খুঁজুন বা ফিল্টার পরিবর্তন করুন।"
            } else {
                "রেকর্ড ট্যাব থেকে যেকোনো অ্যাপ বা ওয়েবসাইটের অডিও ক্যাপচার করুন, অথবা ফোনের লোকাল ফাইল MP3 তে কনভার্ট করুন।"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!isFiltered) {
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onImportLocal,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("লোকাল ফাইল থেকে MP3 বানান")
            }
        }
    }
}
