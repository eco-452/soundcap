package com.example.audio

enum class CaptureSource(
    val id: String,
    val labelBn: String,
    val subtitleBn: String,
    val badge: String,
) {
    INTERNAL(
        id = "internal",
        labelBn = "শুধু অ্যাপ ও ওয়েব অডিও",
        subtitleBn = "বাইরের বা মোবাইলের ক্লিক/নোটিফিকেশন শব্দ ছাড়াই পরিষ্কার অডিও",
        badge = "INTERNAL",
    ),
    MY_VOICE(
        id = "my_voice",
        labelBn = "আমার নিজের ভয়েস",
        subtitleBn = "নয়েস ক্যান্সেল, ইকো ও রিভার্বসহ স্টুডিও মানের ভয়েস রেকর্ড",
        badge = "VOICE",
    ),
    MIXED(
        id = "mixed",
        labelBn = "অ্যাপ + আমার ভয়েস",
        subtitleBn = "অডিওর সাথে আপনার ভয়েস (ইফেক্টসহ) একসাথে মিক্স করে রেকর্ড",
        badge = "MIX",
    ),
    MICROPHONE(
        id = "microphone",
        labelBn = "সাধারণ মাইক্রোফোন",
        subtitleBn = "চারপাশের বা স্পিকার থেকে আসা শব্দ (নয়েস ক্যান্সেলসহ)",
        badge = "MIC",
    );

    companion object {
        fun fromId(id: String): CaptureSource =
            entries.firstOrNull { it.id == id } ?: INTERNAL
    }
}

enum class RecordingPhase {
    IDLE,
    RECORDING,
    PAUSED,
    ENCODING,
    ERROR,
}

data class CaptureSnapshot(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val source: CaptureSource = CaptureSource.INTERNAL,
    val elapsedMs: Long = 0L,
    val amplitudeHistory: List<Float> = emptyList(),
    val currentLevel: Float = 0f,
    val estimatedBytes: Long = 0L,
    val bitrateKbps: Int = 192,
    val sampleRateHz: Int = 44100,
    val channels: Int = 2,
    val statusMessageBn: String = "",
    val errorMessageBn: String? = null,
    val lastSavedTitle: String? = null,
    val lastSavedId: Long? = null,
    val internalAudioSilentWarning: Boolean = false,
    val hardwareNsActive: Boolean = false,
    val remainingTimerMs: Long = 0L,
    val autoStopDurationMs: Long = 0L,
    val voxEnabled: Boolean = false,
    val voxListening: Boolean = false,
    val markerCount: Int = 0,
)

data class ConversionState(
    val isConverting: Boolean = false,
    val sourceTitle: String = "",
    val progress: Float = 0f,
    val statusMessageBn: String = "",
    val errorMessageBn: String? = null,
    val completedTitle: String? = null,
)
