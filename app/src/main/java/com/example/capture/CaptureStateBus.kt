package com.example.capture

import android.graphics.Bitmap
import com.example.core.AssistantMode
import com.example.core.CaptureStatus
import com.example.core.DetectionStats
import com.example.core.FrameAnalysisSnapshot
import com.example.core.GameObjectClass
import com.example.core.VisionConfig
import com.example.core.VisionEngineType
import com.example.ocr.NpcOcrConfig
import com.example.ocr.NpcOcrSnapshot
import com.example.ocr.NpcTargetEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.ArrayDeque

/**
 * Process-local reactive bridge between [ScreenCaptureService] and the Compose UI layer.
 */
object CaptureStateBus {

    private val _status = MutableStateFlow(CaptureStatus.IDLE)
    val status: StateFlow<CaptureStatus> = _status.asStateFlow()

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _maskPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val maskPreviewBitmap: StateFlow<Bitmap?> = _maskPreviewBitmap.asStateFlow()

    private val _displayOrientation = MutableStateFlow("PORTRAIT")
    val displayOrientation: StateFlow<String> = _displayOrientation.asStateFlow()

    private val _snapshot = MutableStateFlow(FrameAnalysisSnapshot())
    val snapshot: StateFlow<FrameAnalysisSnapshot> = _snapshot.asStateFlow()

    private val _stats = MutableStateFlow(DetectionStats())
    val stats: StateFlow<DetectionStats> = _stats.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _liveConfig = MutableStateFlow(VisionConfig())
    val liveConfig: StateFlow<VisionConfig> = _liveConfig.asStateFlow()

    private val _liveMode = MutableStateFlow(AssistantMode.ASSISTED)
    val liveMode: StateFlow<AssistantMode> = _liveMode.asStateFlow()

    private val _manualPinnedTrackId = MutableStateFlow<Int?>(null)
    val manualPinnedTrackId: StateFlow<Int?> = _manualPinnedTrackId.asStateFlow()

    private val _learnedCount = MutableStateFlow(0)
    val learnedCount: StateFlow<Int> = _learnedCount.asStateFlow()

    private val _suppressedCount = MutableStateFlow(0)
    val suppressedCount: StateFlow<Int> = _suppressedCount.asStateFlow()

    private val _npcTargets = MutableStateFlow<List<NpcTargetEntry>>(emptyList())
    val npcTargets: StateFlow<List<NpcTargetEntry>> = _npcTargets.asStateFlow()

    private val _npcOcrConfig = MutableStateFlow(NpcOcrConfig())
    val npcOcrConfig: StateFlow<NpcOcrConfig> = _npcOcrConfig.asStateFlow()

    private val _npcOcrSnapshot = MutableStateFlow(NpcOcrSnapshot())
    val npcOcrSnapshot: StateFlow<NpcOcrSnapshot> = _npcOcrSnapshot.asStateFlow()

    private val frameTimestamps = ArrayDeque<Long>(30)
    private var totalProcMs = 0.0
    private var frameCounter = 0L

    fun updateStatus(newStatus: CaptureStatus, error: String? = null) {
        _status.value = newStatus
        if (error != null) {
            _lastError.value = error
        } else if (newStatus != CaptureStatus.ERROR) {
            _lastError.value = null
        }
    }

    fun clearError() {
        _lastError.value = null
        if (_status.value == CaptureStatus.ERROR) {
            _status.value = CaptureStatus.IDLE
        }
    }

    fun updateConfig(config: VisionConfig) {
        _liveConfig.value = config
    }

    fun updateMode(mode: AssistantMode) {
        _liveMode.value = mode
        if (mode == AssistantMode.ASSISTED) {
            _manualPinnedTrackId.value = null
        }
    }

    fun setManualPinnedTrack(trackId: Int?) {
        _manualPinnedTrackId.value = trackId
    }

    fun updateLearningCounts(positive: Int, suppressed: Int) {
        _learnedCount.value = positive
        _suppressedCount.value = suppressed
        _stats.update {
            it.copy(
                learnedPrototypeCount = positive,
                suppressedPrototypeCount = suppressed,
            )
        }
    }

    fun updateEngineType(engineType: VisionEngineType) {
        _stats.update { it.copy(engineType = engineType) }
    }

    fun updateNpcTargets(targets: List<NpcTargetEntry>) {
        _npcTargets.value = targets
    }

    fun updateNpcOcrConfig(config: NpcOcrConfig) {
        _npcOcrConfig.value = config
    }

    fun publishNpcOcrSnapshot(snapshot: NpcOcrSnapshot) {
        _npcOcrSnapshot.value = snapshot
    }

    fun publishFrame(
        bitmap: Bitmap,
        snapshot: FrameAnalysisSnapshot,
        sourceWidth: Int,
        sourceHeight: Int,
        analysisWidth: Int,
        analysisHeight: Int,
        classCounts: Map<GameObjectClass, Int>,
        maskBitmap: Bitmap? = null,
    ) {
        val now = snapshot.timestampMs
        synchronized(frameTimestamps) {
            if (!snapshot.isFromPhoto) {
                frameTimestamps.addLast(now)
                while (frameTimestamps.isNotEmpty() && now - frameTimestamps.first() > 2000L) {
                    frameTimestamps.removeFirst()
                }
            }
            frameCounter += 1
            totalProcMs += snapshot.processingMs
            val fps = if (snapshot.isFromPhoto || frameTimestamps.size < 2) {
                0f
            } else {
                val spanSec = (frameTimestamps.last() - frameTimestamps.first()).coerceAtLeast(1L) / 1000f
                ((frameTimestamps.size - 1) / spanSec).coerceIn(0f, 120f)
            }

            _previewBitmap.value = bitmap
            if (maskBitmap != null) {
                _maskPreviewBitmap.value = maskBitmap
            }
            _displayOrientation.value = if (sourceWidth > sourceHeight) "LANDSCAPE" else "PORTRAIT"
            _snapshot.value = snapshot.copy(frameIndex = frameCounter)
            val totalNew = classCounts.values.sum()
            _stats.update { current ->
                current.copy(
                    framesProcessed = frameCounter,
                    totalDetections = current.totalDetections + totalNew,
                    playerShipDetections = current.playerShipDetections + (classCounts[GameObjectClass.PLAYER_SHIP] ?: 0),
                    whiteOrbsDetected = current.whiteOrbsDetected + (classCounts[GameObjectClass.WHITE_SPHERE] ?: 0),
                    graySpheresDetected = current.graySpheresDetected + (classCounts[GameObjectClass.GRAY_SPHERE] ?: 0),
                    enemiesDetected = current.enemiesDetected + (classCounts[GameObjectClass.ENEMY] ?: 0),
                    obstaclesDetected = current.obstaclesDetected + (classCounts[GameObjectClass.OBSTACLE] ?: 0),
                    uiElementsDetected = current.uiElementsDetected + (classCounts[GameObjectClass.UI_ELEMENT] ?: 0),
                    currentFps = fps,
                    lastProcessingMs = snapshot.processingMs,
                    avgProcessingMs = (totalProcMs / frameCounter).toFloat(),
                    activeTracks = snapshot.trackedObjects.size,
                    sourceWidth = sourceWidth,
                    sourceHeight = sourceHeight,
                    analysisWidth = analysisWidth,
                    analysisHeight = analysisHeight,
                    sessionStartedAtMs = if (current.sessionStartedAtMs == 0L) now else current.sessionStartedAtMs,
                    engineType = snapshot.engineType,
                    learnedPrototypeCount = _learnedCount.value,
                    suppressedPrototypeCount = _suppressedCount.value,
                )
            }
        }
    }

    fun publishSnapshotOnly(
        snapshot: FrameAnalysisSnapshot,
        sourceWidth: Int,
        sourceHeight: Int,
        analysisWidth: Int,
        analysisHeight: Int,
        maskBitmap: Bitmap? = null,
    ) {
        _snapshot.value = snapshot
        if (maskBitmap != null) {
            _maskPreviewBitmap.value = maskBitmap
        }
        _displayOrientation.value = if (sourceWidth > sourceHeight) "LANDSCAPE" else "PORTRAIT"
        _stats.update { current ->
            current.copy(
                lastProcessingMs = snapshot.processingMs,
                activeTracks = snapshot.trackedObjects.size,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                analysisWidth = analysisWidth,
                analysisHeight = analysisHeight,
                engineType = snapshot.engineType,
                learnedPrototypeCount = _learnedCount.value,
                suppressedPrototypeCount = _suppressedCount.value,
            )
        }
    }

    fun relabelTrackInSnapshot(trackId: Int, newClass: GameObjectClass) {
        _snapshot.update { current ->
            val updated = current.trackedObjects.map { obj ->
                if (obj.trackId == trackId) {
                    obj.copy(
                        objectClass = newClass,
                        source = com.example.core.ClassificationSource.LEARNED,
                        confidence = maxOf(obj.confidence, 0.88f),
                    )
                } else obj
            }
            current.copy(trackedObjects = updated)
        }
    }

    fun removeTrackInSnapshot(trackId: Int) {
        _snapshot.update { current ->
            val updated = current.trackedObjects.filterNot { it.trackId == trackId }
            val nextLock = if (current.lockedTarget?.trackId == trackId) null else current.lockedTarget
            current.copy(trackedObjects = updated, lockedTarget = nextLock)
        }
        if (_manualPinnedTrackId.value == trackId) {
            _manualPinnedTrackId.value = null
        }
    }

    fun clearPreview() {
        _previewBitmap.value = null
        _maskPreviewBitmap.value = null
        _snapshot.value = FrameAnalysisSnapshot(engineType = _stats.value.engineType)
        _npcOcrSnapshot.value = NpcOcrSnapshot()
        _manualPinnedTrackId.value = null
        _stats.update { it.copy(activeTracks = 0, currentFps = 0f) }
    }

    fun resetTelemetry() {
        synchronized(frameTimestamps) {
            frameTimestamps.clear()
            totalProcMs = 0.0
            frameCounter = 0L
        }
        _stats.value = DetectionStats(
            activeTracks = _snapshot.value.trackedObjects.size,
            sourceWidth = _stats.value.sourceWidth,
            sourceHeight = _stats.value.sourceHeight,
            analysisWidth = _stats.value.analysisWidth,
            analysisHeight = _stats.value.analysisHeight,
            engineType = _stats.value.engineType,
            learnedPrototypeCount = _learnedCount.value,
            suppressedPrototypeCount = _suppressedCount.value,
        )
    }
}
