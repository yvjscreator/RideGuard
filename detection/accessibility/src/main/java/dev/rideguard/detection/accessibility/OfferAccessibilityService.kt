package dev.rideguard.detection.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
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
import dev.rideguard.core.model.RidePlatform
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
    private class Tracking(
        val signature: String,
        val shownAt: Long,
        var window: String?,
        var visual: Boolean,
        var misses: Int = 0,
    )

    private val offers = mutableMapOf<RidePlatform, Tracking>()
    private val visualOffer get() = offers[RidePlatform.DIDI]?.visual == true
    private val eventHandler = Handler(Looper.getMainLooper())
    private val pendingPackages = mutableSetOf<String>()
    private var scanScheduled = false
    private var receiverRegistered = false
    private var lastScanAtMs: Long = 0L
    private var lastDiagnosticAtMs: Long = 0L
    private var windowWatchScheduled = false
    private val settingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == DetectorSettingsBroadcast.CHECK_CONNECTION) {
                if (isOrderedBroadcast) resultCode = android.app.Activity.RESULT_OK
                return
            }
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
                if (it.goalsFor(LocalDateTime.now()) == null) hideAllOffers()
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
                    addAction(DetectorSettingsBroadcast.CHECK_CONNECTION)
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
        if (visualOffer) hideOffer(RidePlatform.DIDI)
        if (!currentSettings.didiOcr) return
        visualReader = DidiVisualReader(this,
            overlayBounds = overlay::screenBounds,
            enabled = { currentSettings.goalsFor(LocalDateTime.now()) != null && (visualOffer || !overlay.isShowing(RidePlatform.DIDI)) },
            onResult = { offer ->
                val goals = currentSettings.goalsFor(LocalDateTime.now())
                if (offer != null && goals != null) {
                    showOffer(offer, goals, fromOcr = true)
                } else if (visualOffer) hideOffer(RidePlatform.DIDI)
            },
        ).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        val parser = registry.forPackage(packageName) ?: return
        val goals = currentSettings.goalsFor(LocalDateTime.now())
        if (goals == null) {
            hideAllOffers()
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
            hideAllOffers()
            return
        }

        val active = mutableSetOf<String>()
        val matched = mutableSetOf<String>()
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
            if (window.isActive) active.add(name)
            if (name in matched) recycleRoot(root)
            else if (tryShowWindow(root, name, goals)) matched.add(name)
        }
        // Some Android builds expose the active root but return no interactive windows.
        if (visited.size < packages.size) {
            rootInActiveWindow?.let { root ->
                val name = root.packageName?.toString()
                if (name != null && name in packages && name !in visited) {
                    active.add(name)
                    if (tryShowWindow(root, name, goals)) matched.add(name)
                } else recycleRoot(root)
            }
        }
        for (name in active - matched) {
            val platform = registry.forPackage(name)?.platform ?: continue
            if (offers[platform]?.window == name) hideOffer(platform)
        }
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
        val previous = offers[offer.platform]
        if (previous?.signature == signature && now - previous.shownAt < DUPLICATE_WINDOW_MS) {
            if (windowPackageName != null && overlay.isShowing(offer.platform)) {
                previous.visual = false
                previous.window = windowPackageName
                previous.misses = 0
                scheduleWindowWatch()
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
            val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val light = currentSettings.themeMode.isLight(night == Configuration.UI_MODE_NIGHT_YES)
            overlay.show(evaluation, alert, quickZone, currentSettings.rateUnitStyle, currentSettings.cardSize, light) { zone ->
                sendBroadcast(QuickAvoidZoneBroadcast.request(this, zone))
            }
        }
        if (result.isSuccess) {
            offers[offer.platform] = Tracking(signature, now, windowPackageName, fromOcr)
            if (windowPackageName != null) scheduleWindowWatch()
        } else {
            hideOffer(offer.platform)
        }
        if (isDebugBuild) {
            if (result.isSuccess) Log.d(LOG_TAG, "shown platform=${offer.platform} source=${if (fromOcr) "ocr" else if (windowPackageName == null) "notification" else "window"}")
            else Log.d(LOG_TAG, "overlay failed", result.exceptionOrNull())
        }
    }

    private fun scheduleWindowWatch() {
        if (windowWatchScheduled) return
        windowWatchScheduled = true
        eventHandler.postDelayed({
            windowWatchScheduled = false
            val watching = offers.filter { (platform, state) ->
                state.window != null && overlay.isShowing(platform)
            }
            if (watching.isEmpty()) return@postDelayed
            val pending = watching.values.mapNotNull { it.window }.toMutableSet()
            val visible = mutableSetOf<String>()
            // A different app may temporarily cover a still-active request.
            // Leave hidden cards to their own timeout, and check visible windows once.
            for (window in windows.take(MAX_WINDOWS_TO_INSPECT)) {
                val root = window.root ?: continue
                val name = root.packageName?.toString()
                if (name != null && name in pending) {
                    visible.add(name)
                    val text = runCatching { AccessibilityTextReader.read(root) }.getOrNull()
                    if (text != null && registry.forPackage(name)?.parse(text) != null) pending.remove(name)
                }
                recycleRoot(root)
            }
            for ((platform, state) in watching) {
                val name = state.window ?: continue
                if (name !in pending || name !in visible) state.misses = 0
                else if (++state.misses >= MISSING_WINDOW_LIMIT) hideOffer(platform)
            }
            scheduleWindowWatch()
        }, WINDOW_WATCH_INTERVAL_MS)
    }

    private fun hideOffer(platform: RidePlatform) {
        offers.remove(platform)
        overlay.hide(platform)
    }

    private fun hideAllOffers() {
        offers.clear()
        if (::overlay.isInitialized) overlay.hideAll()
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
        hideAllOffers()
    }

    override fun onDestroy() {
        visualReader?.close()
        eventHandler.removeCallbacksAndMessages(null)
        hideAllOffers()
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
