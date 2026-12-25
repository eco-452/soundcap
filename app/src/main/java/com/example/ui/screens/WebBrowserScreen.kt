package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.audio.CaptureSnapshot
import com.example.audio.RecordingPhase
import com.example.util.Formatters

private data class QuickBookmark(
    val label: String,
    val subtitle: String,
    val url: String,
)

private val WEB_BOOKMARKS = listOf(
    QuickBookmark("Internet Archive", "ফ্রি অডিও ও পডকাস্ট", "https://archive.org/details/audio"),
    QuickBookmark("Freesound", "সাউন্ড ইফেক্ট ও ক্লিপ", "https://freesound.org"),
    QuickBookmark("SoundCloud", "গান ও অডিও ট্র্যাক", "https://m.soundcloud.com"),
    QuickBookmark("Google", "যেকোনো ওয়েবসাইট খুঁজুন", "https://www.google.com"),
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserScreen(
    snapshot: CaptureSnapshot,
    onStartWebRecord: (pageTitle: String) -> Unit,
    onStopRecord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var addressInput by remember { mutableStateOf("") }
    var activeUrl by remember { mutableStateOf<String?>(null) }
    var pageTitle by remember { mutableStateOf("WebAudio") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Renderer crash resilience state
    var rendererCrashed by remember { mutableStateOf(false) }
    var loadErrorMessage by remember { mutableStateOf<String?>(null) }
    var webViewInstanceKey by remember { mutableIntStateOf(0) }
    var useSoftwareLayer by remember { mutableStateOf(false) }

    val isRecording = snapshot.phase == RecordingPhase.RECORDING || snapshot.phase == RecordingPhase.PAUSED

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${trimmed.replace(" ", "+")}"
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val normalized = normalizeUrl(trimmed)
        addressInput = normalized
        loadErrorMessage = null
        if (rendererCrashed) {
            rendererCrashed = false
            useSoftwareLayer = true
            webViewInstanceKey++
            activeUrl = normalized
            return
        }
        val existing = webViewRef
        activeUrl = normalized
        if (existing != null) {
            existing.loadUrl(normalized)
        }
    }

    fun retrySafely() {
        val target = activeUrl ?: normalizeUrl(addressInput.ifBlank { "https://www.google.com" })
        rendererCrashed = false
        loadErrorMessage = null
        useSoftwareLayer = true
        webViewRef = null
        webViewInstanceKey++
        activeUrl = target
    }

    fun openExternally(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Address & Navigation Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = {
                            if (webViewRef?.canGoBack() == true) {
                                webViewRef?.goBack()
                            } else {
                                activeUrl = null
                                rendererCrashed = false
                                loadErrorMessage = null
                            }
                        },
                        enabled = activeUrl != null,
                        modifier = Modifier.testTag("web_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "পিছনে")
                    }
                    OutlinedTextField(
                        value = addressInput,
                        onValueChange = { addressInput = it },
                        placeholder = { Text("ওয়েবসাইটের লিংক লিখুন...") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { navigateTo(addressInput) }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.secondary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("web_url_input"),
                    )
                    IconButton(
                        onClick = { navigateTo(addressInput) },
                        modifier = Modifier.testTag("web_go_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "যান")
                    }
                    IconButton(
                        onClick = {
                            if (rendererCrashed) {
                                retrySafely()
                            } else {
                                webViewRef?.reload()
                            }
                        },
                        enabled = activeUrl != null,
                        modifier = Modifier.testTag("web_reload_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "রিলোড")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WEB_BOOKMARKS.forEach { bm ->
                        AssistChip(
                            onClick = { navigateTo(bm.url) },
                            label = { Text(bm.label, style = MaterialTheme.typography.bodySmall) },
                        )
                    }
                }
            }
        }

        if (pageProgress in 1..99 && activeUrl != null && !rendererCrashed) {
            LinearProgressIndicator(
                progress = { pageProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            when {
                // Lightweight native quick-start page (prevents unnecessary Chromium startup/crashes)
                activeUrl == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 20.dp)
                            .padding(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "যেকোনো ওয়েবসাইটের অডিও রেকর্ড করুন",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "উপরে ওয়েবসাইটের লিংক লিখুন অথবা নিচের যেকোনো সাইট চালু করে নিচের “রেকর্ড” বাটনে ট্যাপ করুন। চাইলে Chrome-এ চালিয়েও রেকর্ড করতে পারবেন।",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        WEB_BOOKMARKS.forEach { bm ->
                            Surface(
                                onClick = { navigateTo(bm.url) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Language,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bm.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = bm.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Graceful crash recovery state (never crashes the host app!)
                rendererCrashed -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .padding(bottom = 84.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "ওয়েব পেজটি সাময়িকভাবে বন্ধ হয়ে গেছে",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "ভারী পেজের কারণে ব্রাউজার রেন্ডারার রিস্টার্ট করতে হয়েছে। সেফ মোডে আবার লোড করুন অথবা বাইরের ব্রাউজারে খুলুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { retrySafely() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                ),
                            ) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("আবার লোড করুন")
                            }
                            OutlinedButton(
                                onClick = { activeUrl?.let { openExternally(it) } },
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ব্রাউজারে খুলুন")
                            }
                        }
                    }
                }

                // Active WebView with full crash isolation & proper lifecycle cleanup
                else -> {
                    val urlToLoad = activeUrl!!
                    key(webViewInstanceKey) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    // Software layer fallback after any GPU/renderer issue
                                    setLayerType(
                                        if (useSoftwareLayer) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_HARDWARE,
                                        null,
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                                    }
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = true
                                    settings.loadWithOverviewMode = true
                                    settings.useWideViewPort = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false

                                    webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            if (!url.isNullOrBlank() && url != "about:blank") {
                                                addressInput = url
                                            }
                                            pageTitle = view?.title
                                                ?.replace(Regex("[^a-zA-Z0-9_\\u0980-\\u09FF-]"), "_")
                                                ?.take(24)
                                                ?.ifBlank { "WebAudio" } ?: "WebAudio"
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?,
                                        ) {
                                            super.onReceivedError(view, request, error)
                                            if (request?.isForMainFrame == true) {
                                                loadErrorMessage = "পেজটি লোড করা যায়নি। ইন্টারনেট সংযোগ পরীক্ষা করুন।"
                                            }
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?,
                                        ): Boolean {
                                            // CRITICAL: Return true so Android does NOT kill the host app
                                            // when the Chromium renderer exits/crashes.
                                            runCatching {
                                                view?.stopLoading()
                                                view?.loadUrl("about:blank")
                                                view?.removeAllViews()
                                                view?.destroy()
                                            }
                                            webViewRef = null
                                            rendererCrashed = true
                                            pageProgress = 0
                                            return true
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            pageProgress = newProgress
                                        }
                                    }
                                    loadUrl(urlToLoad)
                                    webViewRef = this
                                }
                            },
                            onRelease = { wv ->
                                runCatching {
                                    wv.stopLoading()
                                    wv.onPause()
                                    wv.removeAllViews()
                                    wv.destroy()
                                }
                                if (webViewRef === wv) {
                                    webViewRef = null
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (loadErrorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = loadErrorMessage!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { activeUrl?.let { openExternally(it) } }) {
                                    Text("Chrome")
                                }
                            }
                        }
                    }
                }
            }

            // Floating sleek Web Audio Record Bar
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                shadowElevation = 8.dp,
                border = BorderStroke(
                    1.dp,
                    if (isRecording) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isRecording) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.secondary,
                                    ),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isRecording) {
                                    "রেকর্ড হচ্ছে • ${Formatters.formatDuration(snapshot.elapsedMs)}"
                                } else {
                                    "ওয়েব অডিও ক্যাপচার"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (isRecording) {
                                "${Formatters.formatFileSize(snapshot.estimatedBytes)} MP3"
                            } else {
                                "যেকোনো ওয়েবসাইটে অডিও চালিয়ে রেকর্ড চাপুন"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = {
                            if (isRecording) onStopRecord() else onStartWebRecord(pageTitle)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary,
                            contentColor = if (isRecording) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSecondary,
                        ),
                        modifier = Modifier.testTag("web_record_toggle_button"),
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isRecording) "থামান" else "রেকর্ড")
                    }
                }
            }
        }
    }
}
