package com.usman.atmwatcher.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Build
import android.os.PowerManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.usman.atmwatcher.AtmWatcherApp
import com.usman.atmwatcher.MainActivity
import com.usman.atmwatcher.model.ExtractedNode
import com.usman.atmwatcher.model.ParsedScreen
import com.usman.atmwatcher.ocr.OcrFallbackExtractor
import com.usman.atmwatcher.parser.NodeTreeExtractor
import com.usman.atmwatcher.parser.ScreenParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Core AccessibilityService for ATM Watcher.
 *
 * Strict privacy & scope rules:
 *  - Reads UI elements ONLY when the active window belongs to the user-configured target package.
 *  - Ignores all other apps completely.
 *  - Never reads password fields, never auto-fills credentials, never calls any bank API.
 */
class AtmAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val isScanning = AtomicBoolean(false)
    private var pendingEventScanJob: Job? = null

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                val app = application as? AtmWatcherApp ?: return
                serviceScope.launch {
                    val settings = app.settingsRepository.getSettings()
                    val lastScan = app.monitoringCoordinator.runtimeStatus.value.lastScanTimestamp
                    val staleMs = settings.pollingIntervalSeconds.coerceAtLeast(30) * 1_000L
                    if (settings.autoRefreshAndCollect && System.currentTimeMillis() - lastScan >= staleMs) {
                        performScanInternal(
                            allowAutoLaunch = settings.autoLaunchTargetApp,
                            allowAutoCollect = true,
                            returnToWatcher = false
                        )
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        Log.i(TAG, "ATM Watcher AccessibilityService connected")

        runCatching {
            val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(unlockReceiver, filter)
            }
        }

        WatcherForegroundService.start(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        val app = application as? AtmWatcherApp ?: return
        pendingEventScanJob?.cancel()
        pendingEventScanJob = serviceScope.launch {
            val settings = app.settingsRepository.getSettings()
            if (!settings.isWatchingEnabled) return@launch
            val targetPkg = settings.targetPackageName
            if (targetPkg.isBlank() || pkg != targetPkg) {
                return@launch
            }
            delay(TRAILING_DEBOUNCE_MS)
            performScanInternal(
                allowAutoLaunch = false,
                allowAutoCollect = false,
                returnToWatcher = false
            )
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "ATM Watcher AccessibilityService interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _isConnected.value = false
        instanceRef = WeakReference(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _isConnected.value = false
        instanceRef = WeakReference(null)
        pendingEventScanJob?.cancel()
        runCatching { unregisterReceiver(unlockReceiver) }
        serviceScope.cancel()
        super.onDestroy()
    }

    fun triggerScan(
        allowAutoLaunch: Boolean,
        allowAutoCollect: Boolean = false,
        returnToWatcher: Boolean = false
    ) {
        serviceScope.launch {
            performScanInternal(
                allowAutoLaunch = allowAutoLaunch,
                allowAutoCollect = allowAutoCollect,
                returnToWatcher = returnToWatcher
            )
        }
    }

    private suspend fun performScanInternal(
        allowAutoLaunch: Boolean,
        allowAutoCollect: Boolean,
        returnToWatcher: Boolean
    ) {
        if (!isScanning.compareAndSet(false, true)) return
        var wakeLock: PowerManager.WakeLock? = null
        var wokeFromSleep = false
        try {
            val app = application as? AtmWatcherApp ?: return
            val settings = app.settingsRepository.getSettings()
            if (!settings.isWatchingEnabled) return
            val targetPkg = settings.targetPackageName
            if (targetPkg.isBlank()) return

            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val isScreenOff = pm != null && !pm.isInteractive
            val isSecureLock = km?.isKeyguardSecure == true

            if (isScreenOff) {
                if (!allowAutoCollect || !settings.wakeScreenOnCheck || isSecureLock) {
                    // Android cannot bypass a secure PIN/Fingerprint lock screen
                    return
                }
                @Suppress("DEPRECATION")
                wakeLock = pm?.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "ATMWatcher:SleepCheck"
                )?.apply { acquire(25_000L) }
                wokeFromSleep = true
                delay(1_200L)

                // If non-secure Swipe keyguard is showing, swipe up once to dismiss
                if (km?.isKeyguardLocked == true && !km.isKeyguardSecure) {
                    val metrics = resources.displayMetrics
                    performScrollUpGesture(metrics.widthPixels.toFloat(), metrics.heightPixels.toFloat())
                    delay(1_000L)
                }
            } else if (km?.isKeyguardLocked == true && isSecureLock) {
                return
            }

            if (!ensureTargetInForeground(targetPkg, allowAutoLaunch)) {
                return
            }

            val (firstParsed, firstNodes) = readAndProcessCurrentScreen(app, targetPkg, settings.ocrFallbackEnabled)
            if (firstParsed is ParsedScreen.LoginRequired) {
                return
            }

            if (allowAutoCollect) {
                runAutoCollectCycle(app, targetPkg, settings.ocrFallbackEnabled, firstParsed, firstNodes)
            }

            // Return to ATM Watcher if requested (unless we woke from sleep and are about to re-lock)
            if (!wokeFromSleep && returnToWatcher) {
                val backIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                }
                startActivity(backIntent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during screen scan", e)
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
            if (wokeFromSleep && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // Sleep-Between-Checks: turn screen back off immediately after collecting
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }
            isScanning.set(false)
        }
    }

    private fun findTargetRoot(targetPkg: String): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null) {
            if (active.packageName?.toString() == targetPkg) {
                return active
            }
            @Suppress("DEPRECATION")
            active.recycle()
        }

        val allWindows = windows ?: return null
        for (window in allWindows) {
            val root = window.root ?: continue
            if (root.packageName?.toString() == targetPkg) {
                return root
            }
            @Suppress("DEPRECATION")
            root.recycle()
        }
        return null
    }

    private suspend fun ensureTargetInForeground(
        targetPkg: String,
        canLaunch: Boolean
    ): Boolean {
        val existing = findTargetRoot(targetPkg)
        if (existing != null) {
            @Suppress("DEPRECATION")
            existing.recycle()
            return true
        }
        if (!canLaunch) return false

        val launchIntent = packageManager.getLaunchIntentForPackage(targetPkg) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
        delay(AUTO_LAUNCH_RENDER_WAIT_MS)

        val after = findTargetRoot(targetPkg) ?: return false
        @Suppress("DEPRECATION")
        after.recycle()
        return true
    }

    private suspend fun readAndProcessCurrentScreen(
        app: AtmWatcherApp,
        targetPkg: String,
        ocrEnabled: Boolean
    ): Pair<ParsedScreen, List<ExtractedNode>> {
        val root = findTargetRoot(targetPkg) ?: return ParsedScreen.Unknown to emptyList()

        val extractedNodes = try {
            NodeTreeExtractor.extract(root)
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }

        val keywords = app.settingsRepository.getSettings().sessionAttentionKeywords
        var parsed = ScreenParser.parse(extractedNodes, sessionKeywords = keywords)
        var rawLines = ScreenParser.extractReadableLines(extractedNodes)
        var activeNodes = extractedNodes
        var sourceLabel = "Accessibility"

        val needsDetailsOcr = parsed is ParsedScreen.AtmDetails &&
            parsed.details.cassettes.isEmpty() &&
            parsed.details.totalCashAvailable == null

        if ((extractedNodes.isEmpty() || parsed is ParsedScreen.Unknown || needsDetailsOcr) && ocrEnabled) {
            val bitmap = OcrFallbackExtractor.captureScreenshot(this)
            if (bitmap != null) {
                try {
                    val ocrNodes = OcrFallbackExtractor.extractNodesFromBitmap(bitmap)
                    val ocrParsed = ScreenParser.parse(ocrNodes, sessionKeywords = keywords)
                    if (ocrNodes.isNotEmpty()) {
                        rawLines = ScreenParser.extractReadableLines(ocrNodes)
                    }
                    if (ocrParsed !is ParsedScreen.Unknown) {
                        parsed = ocrParsed
                        activeNodes = ocrNodes
                        sourceLabel = "OCR Fallback"
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        }

        app.monitoringCoordinator.processParsedScreen(
            screen = parsed,
            sampledDeviceHealth = emptyMap(),
            sourceLabel = sourceLabel,
            rawLines = rawLines
        )

        return parsed to activeNodes
    }

    private suspend fun runAutoCollectCycle(
        app: AtmWatcherApp,
        targetPkg: String,
        ocrEnabled: Boolean,
        startScreen: ParsedScreen,
        startNodes: List<ExtractedNode>
    ) {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()

        val homeX = w * 0.93f
        val homeY = h * 0.078f

        var currentScreen = startScreen
        var currentNodes = startNodes

        if (currentScreen !is ParsedScreen.Dashboard) {
            performTapGesture(homeX, homeY)
            delay(NAV_WAIT_MS)
            if (!isTargetActive(targetPkg)) return
            val res = readAndProcessCurrentScreen(app, targetPkg, ocrEnabled)
            currentScreen = res.first
            currentNodes = res.second
            if (currentScreen is ParsedScreen.LoginRequired) return
        }

        if (currentScreen is ParsedScreen.Dashboard) {
            val atmListNode = currentNodes.firstOrNull { node ->
                val txt = node.text.ifBlank { node.contentDescription.orEmpty() }
                txt.contains("ATM LIST", ignoreCase = true) && !node.bounds.isEmpty
            }
            val listX = atmListNode?.bounds?.centerX?.toFloat() ?: (w * 0.83f)
            val listY = atmListNode?.bounds?.centerY?.toFloat() ?: (h * 0.905f)

            performTapGesture(listX, listY)
            delay(NAV_WAIT_MS)
            if (!isTargetActive(targetPkg)) return
            val (listScreen, listNodes) = readAndProcessCurrentScreen(app, targetPkg, ocrEnabled)
            if (listScreen is ParsedScreen.LoginRequired) return

            if (listScreen is ParsedScreen.AtmList) {
                val firstAtmId = listScreen.rows.firstOrNull()?.atmId
                val atmCardNode = listNodes.firstOrNull { node ->
                    val txt = node.text.ifBlank { node.contentDescription.orEmpty() }
                    val isSearchBox = txt.contains("Search", ignoreCase = true)
                    val matchesRowId = firstAtmId != null && txt.contains(firstAtmId, ignoreCase = true)
                    val matchesAtmCard = Regex("""ATM\s*ID\s*[:\-]\s*\S+""", RegexOption.IGNORE_CASE).containsMatchIn(txt)
                    !isSearchBox && (matchesRowId || matchesAtmCard) && !node.bounds.isEmpty
                }
                val cardX = atmCardNode?.bounds?.centerX?.toFloat() ?: (w * 0.50f)
                val cardY = atmCardNode?.bounds?.centerY?.toFloat() ?: (h * 0.41f)

                performTapGesture(cardX, cardY)
                delay(NAV_WAIT_MS)
                if (!isTargetActive(targetPkg)) return

                // Pass 1: Top of ATM Details (Display ID, Status, Cash Status Summary)
                val (detailsScreen, _) = readAndProcessCurrentScreen(app, targetPkg, ocrEnabled)
                if (detailsScreen is ParsedScreen.AtmDetails || detailsScreen is ParsedScreen.Unknown) {
                    // Pass 2: Scroll to Cassettes 1-2
                    performScrollUpGesture(w, h)
                    delay(SCROLL_WAIT_MS)
                    if (!isTargetActive(targetPkg)) return
                    readAndProcessCurrentScreen(app, targetPkg, ocrEnabled)

                    // Pass 3: Scroll to Cassettes 2-3
                    performScrollUpGesture(w, h)
                    delay(SCROLL_WAIT_MS)
                    if (!isTargetActive(targetPkg)) return
                    readAndProcessCurrentScreen(app, targetPkg, ocrEnabled)

                    // Pass 4: Scroll to Cassettes 3-4
                    performScrollUpGesture(w, h)
                    delay(SCROLL_WAIT_MS)
                    if (!isTargetActive(targetPkg)) return
                    readAndProcessCurrentScreen(app, targetPkg, ocrEnabled)
                }
            }

            if (isTargetActive(targetPkg)) {
                performTapGesture(homeX, homeY)
                delay(NAV_WAIT_MS)
                if (isTargetActive(targetPkg)) {
                    readAndProcessCurrentScreen(app, targetPkg, ocrEnabled)
                }
            }
        }
    }

    private fun isTargetActive(targetPkg: String): Boolean {
        val root = findTargetRoot(targetPkg) ?: return false
        @Suppress("DEPRECATION")
        root.recycle()
        return true
    }

    private fun performTapGesture(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x, y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun performScrollUpGesture(w: Float, h: Float) {
        val x = w * 0.5f
        val path = Path().apply {
            moveTo(x, h * 0.78f)
            lineTo(x, h * 0.24f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 380L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    companion object {
        private const val TAG = "AtmAccessibilityService"
        private const val TRAILING_DEBOUNCE_MS = 900L
        private const val AUTO_LAUNCH_RENDER_WAIT_MS = 3_500L
        private const val NAV_WAIT_MS = 2_500L
        private const val SCROLL_WAIT_MS = 1_400L

        @Volatile
        private var instanceRef: WeakReference<AtmAccessibilityService> = WeakReference(null)

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun triggerScanIfRunning(
            allowAutoLaunch: Boolean,
            allowAutoCollect: Boolean = false,
            returnToWatcher: Boolean = false
        ): Boolean {
            val service = instanceRef.get() ?: return false
            service.triggerScan(
                allowAutoLaunch = allowAutoLaunch,
                allowAutoCollect = allowAutoCollect,
                returnToWatcher = returnToWatcher
            )
            return true
        }
    }
}
