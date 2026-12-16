package dev.rideguard.detection.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import dev.rideguard.core.calculator.OfferCalculator
import dev.rideguard.core.model.DriverGoals
import dev.rideguard.core.model.DestinationAlerts
import dev.rideguard.core.model.OfferTextFields
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.settings.RideGuardSettings
import dev.rideguard.core.settings.RideGuardSettingsStore
import dev.rideguard.overlay.OfferOverlayController
import java.time.LocalDateTime

class OfferAccessibilityService : AccessibilityService() {
    private val registry = PlatformParserRegistry()
    private lateinit var settingsStore: RideGuardSettingsStore
    private lateinit var overlay: OfferOverlayController
    private lateinit var currentSettings: RideGuardSettings
    private var visualReader: DidiVisualReader? = null
    private var visualOffer = false
    private val eventHandler = Handler(Looper.getMainLooper())
    private val pendingPackages = mutableSetOf<String>()
    private var scanScheduled = false
    private var receiverRegistered = false
    private var lastSignature: String? = null
    private var lastShownAtMs: Long = 0L
    private var lastScanAtMs: Long = 0L
    private var lastDiagnosticAtMs: Long = 0L
    private var watchedPackageName: String? = null
    private var windowWatchScheduled = false
    private var missingWindowChecks = 0
    private val settingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == QuickAvoidZoneBroadcast.RESULT_ACTION) {
                overlay.resolveQuickAdd(
                    intent.getStringExtra(QuickAvoidZoneBroadcast.ZONE_EXTRA).orEmpty(),
                    intent.getBooleanExtra(QuickAvoidZoneBroadcast.SAVED_EXTRA, false),
                )
                return
            }
            intent?.let(DetectorSettingsBroadcast::read)?.let {
                currentSettings = it
                configureVisualReader()
                lastSignature = null
                if (it.goalsFor(LocalDateTime.now()) == null) hideCurrentOffer()
            }
        }
    }

    override fun onServiceConnected() {
        settingsStore = RideGuardSettingsStore(this)
        currentSettings = settingsStore.load()
        overlay = OfferOverlayController(this)
        configureVisualReader()
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                settingsReceiver,
                IntentFilter().apply {
                    addAction(DetectorSettingsBroadcast.ACTION)
                    addAction(QuickAvoidZoneBroadcast.RESULT_ACTION)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    private fun configureVisualReader() {
        if (Build.VERSION.SDK_INT < 30) return
        visualReader?.close()
        visualReader = null
        if (visualOffer) hideCurrentOffer()
        if (!currentSettings.didiOcr) return
        visualReader = DidiVisualReader(this,
            overlayBounds = overlay::screenBounds,
            enabled = { currentSettings.goalsFor(LocalDateTime.now()) != null && (visualOffer || !overlay.isShowing()) },
            onResult = { offer ->
                val goals = currentSettings.goalsFor(LocalDateTime.now())
                if (offer != null && goals != null) {
                    showOffer(offer, goals, fromOcr = true)
                } else if (visualOffer) hideCurrentOffer()
            },
        ).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        val parser = registry.forPackage(packageName) ?: return
        val goals = currentSettings.goalsFor(LocalDateTime.now())
        if (goals == null) {
            hideCurrentOffer()
            return
        }
        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            val text = runCatching { NotificationOfferTextReader.read(event) }.getOrNull() ?: return
            val offer = parser.parse(text) ?: run {
                debugRejected("notification/$packageName", text)
                return
            }
            showOffer(offer, goals)
            return
        }
        pendingPackages.add(packageName)
        if (scanScheduled) return
        scanScheduled = true
        val elapsed = SystemClock.elapsedRealtime() - lastScanAtMs
        val delay = maxOf(UI_SETTLE_DELAY_MS, MIN_SCAN_INTERVAL_MS - elapsed)
        eventHandler.postDelayed({ scanVisibleWindows() }, delay)
    }

    private fun scanVisibleWindows() {
        scanScheduled = false
        // Coalesce bursts without losing an offer when another driver app updates its map.
        val packages = pendingPackages.toSet()
        pendingPackages.clear()
        lastScanAtMs = SystemClock.elapsedRealtime()
        val goals = currentSettings.goalsFor(LocalDateTime.now()) ?: run {
            hideCurrentOffer()
            return
        }

        var watchedWindowActive = false
        val visited = mutableSetOf<String>()
        val visibleWindows = windows
        for (window in visibleWindows.take(MAX_WINDOWS_TO_INSPECT)) {
            val root = window.root ?: continue
            val name = root.packageName?.toString()
            if (name == null || name !in packages) {
                recycleRoot(root)
                continue
            }
            visited.add(name)
            if (name == watchedPackageName && window.isActive) watchedWindowActive = true
            if (tryShowWindow(root, name, goals)) return
        }
        // Some Android builds expose the active root but return no interactive windows.
        if (visited.size < packages.size) {
            rootInActiveWindow?.let { root ->
                val name = root.packageName?.toString()
                if (name != null && name in packages && name !in visited) {
                    if (name == watchedPackageName) watchedWindowActive = true
                    if (tryShowWindow(root, name, goals)) return
                } else recycleRoot(root)
            }
        }
        if (watchedWindowActive) hideCurrentOffer()
    }

    private fun tryShowWindow(root: AccessibilityNodeInfo, name: String, goals: DriverGoals): Boolean {
        val text = runCatching { AccessibilityTextReader.read(root) }.getOrNull()
        recycleRoot(root)
        val offer = text?.let { registry.forPackage(name)?.parse(it) }
        if (offer == null) {
            debugRejected("window/$name", text)
            return false
        }
        showOffer(offer, goals, name)
        return true
    }

    private fun showOffer(offer: RawOffer, goals: DriverGoals, windowPackageName: String? = null, fromOcr: Boolean = false) {
        val signature = listOf(
            offer.platform,
            offer.fareArs,
            offer.payment,
            offer.pickupMinutes,
            offer.pickupKm,
            offer.tripMinutes,
            offer.tripKm,
            offer.destination?.zone,
            offer.destination?.street,
        ).joinToString("|")
        val now = SystemClock.elapsedRealtime()
        if (signature == lastSignature && now - lastShownAtMs < DUPLICATE_WINDOW_MS) {
            if (windowPackageName != null && overlay.isShowing()) {
                visualOffer = false
                startWindowWatch(windowPackageName)
            }
            return
        }

        val evaluation = runCatching {
            OfferCalculator.evaluate(offer, goals, currentSettings.dropoffSeconds, currentSettings.cashSeconds)
        }.getOrNull() ?: return

        val alert = DestinationAlerts.find(
            offer.destination,
            currentSettings.avoidedZones,
            currentSettings.avoidedStreets,
        )
        val quickZone = offer.destination?.takeIf { it.zoneConfirmed }?.zone
            ?.takeIf { !DestinationAlerts.isZoneAvoided(it, currentSettings.avoidedZones) }
        val result = runCatching {
            overlay.show(evaluation, alert, quickZone, currentSettings.rateUnitStyle) { zone ->
                sendBroadcast(QuickAvoidZoneBroadcast.request(this, zone))
            }
        }
        if (result.isSuccess) {
            visualOffer = fromOcr
            lastSignature = signature
            lastShownAtMs = now
            watchedPackageName = null
            if (windowPackageName != null) startWindowWatch(windowPackageName)
        } else {
            hideCurrentOffer()
        }
        if (isDebugBuild) {
            if (result.isSuccess) Log.d(LOG_TAG, "shown platform=${offer.platform} source=${if (fromOcr) "ocr" else if (windowPackageName == null) "notification" else "window"}")
            else Log.d(LOG_TAG, "overlay failed", result.exceptionOrNull())
        }
    }

    private fun startWindowWatch(packageName: String) {
        watchedPackageName = packageName
        missingWindowChecks = 0
        scheduleWindowWatch()
    }

    private fun scheduleWindowWatch() {
        if (windowWatchScheduled) return
        windowWatchScheduled = true
        eventHandler.postDelayed({
            windowWatchScheduled = false
            val packageName = watchedPackageName ?: return@postDelayed
            if (!overlay.isShowing()) {
                watchedPackageName = null
                return@postDelayed
            }
            if (hasVisibleOffer(packageName)) {
                missingWindowChecks = 0
            } else if (++missingWindowChecks >= MISSING_WINDOW_LIMIT) {
                hideCurrentOffer()
                return@postDelayed
            }
            scheduleWindowWatch()
        }, WINDOW_WATCH_INTERVAL_MS)
    }

    private fun hasVisibleOffer(packageName: String): Boolean {
        val parser = registry.forPackage(packageName) ?: return false
        for (window in windows.take(MAX_WINDOWS_TO_INSPECT)) {
            val root = window.root ?: continue
            val isPlatformWindow = root.packageName?.toString() == packageName
            val text = if (isPlatformWindow) runCatching { AccessibilityTextReader.read(root) }.getOrNull() else null
            recycleRoot(root)
            if (text != null && parser.parse(text) != null) return true
        }
        return false
    }

    private fun hideCurrentOffer() {
        visualOffer = false
        lastSignature = null
        watchedPackageName = null
        missingWindowChecks = 0
        if (::overlay.isInitialized) overlay.hide()
    }

    private fun debugRejected(source: String, text: String?) {
        if (!isDebugBuild || text.isNullOrBlank()) return
        if (!text.contains("ARS", true) && !text.contains("Viaje", true) &&
            !text.contains('$') && !text.contains("min", true)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastDiagnosticAtMs < DIAGNOSTIC_INTERVAL_MS) return
        lastDiagnosticAtMs = now
        Log.d(
            LOG_TAG,
            "unparsed source=$source chars=${text.length} " +
                "fare=${OfferTextFields.fareArs(text) != null} " +
                "pickup=${OfferTextFields.leg(text, listOf("A", "Recogida", "Retiro")) != null} " +
                "trip=${OfferTextFields.leg(text, listOf("Viaje", "Trayecto")) != null} " +
                "legs=${OfferTextFields.legsInOrder(text).size}",
        )
    }

    private val isDebugBuild: Boolean
        get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    @Suppress("DEPRECATION")
    private fun recycleRoot(root: AccessibilityNodeInfo) {
        root.recycle()
    }

    override fun onInterrupt() {
        hideCurrentOffer()
    }

    override fun onDestroy() {
        visualReader?.close()
        eventHandler.removeCallbacksAndMessages(null)
        hideCurrentOffer()
        if (receiverRegistered) runCatching { unregisterReceiver(settingsReceiver) }
        super.onDestroy()
    }

    private companion object {
        const val DUPLICATE_WINDOW_MS = 30_000L
        const val MIN_SCAN_INTERVAL_MS = 750L
        const val UI_SETTLE_DELAY_MS = 350L
        const val MAX_WINDOWS_TO_INSPECT = 8
        const val DIAGNOSTIC_INTERVAL_MS = 3_000L
        const val WINDOW_WATCH_INTERVAL_MS = 1_500L
        const val MISSING_WINDOW_LIMIT = 2
        const val LOG_TAG = "RideGuardDetector"
    }
}
