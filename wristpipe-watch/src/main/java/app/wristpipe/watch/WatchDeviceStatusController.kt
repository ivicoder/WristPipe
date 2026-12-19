package app.wristpipe.watch

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.wearable.Wearable
import app.wristpipe.WristPipeDiagnosticLog
import org.json.JSONObject

/** Owns phone connectivity and the Watch/Phone battery status request lifecycle. */
internal class WatchDeviceStatusController(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    val state = WatchDeviceStatusState()

    private var requestInFlight = false
    private var requestAttempts = 0
    private var requestGeneration = 0L
    private var requestTimeout: Runnable? = null
    private var lastRefreshAtMs = 0L
    private var closed = false

    fun refreshPhoneConnection(onJustConnected: () -> Unit) {
        Wearable.getNodeClient(appContext).connectedNodes
            .addOnSuccessListener { nodes ->
                if (closed) return@addOnSuccessListener
                val connected = nodes.isNotEmpty()
                val justConnected = connected && !state.phoneConnected
                state.phoneConnected = connected
                if (justConnected) onJustConnected()
            }
            .addOnFailureListener {
                if (!closed) state.phoneConnected = false
            }
    }

    fun refreshMenuBatteryStatus(
        listenerRegistered: Boolean,
        onPlayerPage: Boolean,
        menuVisible: Boolean,
        activityResumed: Boolean
    ) {
        val now = SystemClock.elapsedRealtime()
        if (requestInFlight || (lastRefreshAtMs != 0L && now - lastRefreshAtMs < REFRESH_MIN_INTERVAL_MS)) {
            state.watchBatteryPercent = readCurrentBatteryPercent()
            WristPipeDiagnosticLog.append(
                appContext, "BATTERY_REFRESH_SKIPPED",
                if (requestInFlight) "reason=in_flight" else "reason=throttled elapsedMs=${now - lastRefreshAtMs}"
            )
            return
        }
        lastRefreshAtMs = now
        state.watchBatteryPercent = readCurrentBatteryPercent()
        requestAttempts = 0
        requestPhoneBatteryStatus(listenerRegistered, onPlayerPage, menuVisible, activityResumed)
    }

    fun receiveBatteryResponse(data: ByteArray) {
        try {
            val response = JSONObject(String(data, Charsets.UTF_8))
            val level = response.optInt("level", -1).takeIf { it in 0..100 } ?: -1
            state.phoneBatteryPercent = level
            WristPipeDiagnosticLog.append(appContext, "BATTERY_RESPONSE_RECEIVED", "level=$level bytes=${data.size}")
            requestInFlight = false
            requestAttempts = 0
            requestGeneration++
            clearRequestTimeout()
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(appContext, "BATTERY_RESPONSE_PARSE_FAILED", error.javaClass.simpleName)
            state.phoneBatteryPercent = -1
            requestInFlight = false
            requestGeneration++
            clearRequestTimeout()
        }
    }

    private fun requestPhoneBatteryStatus(
        listenerRegistered: Boolean,
        onPlayerPage: Boolean,
        menuVisible: Boolean,
        activityResumed: Boolean
    ) {
        if (!listenerRegistered || requestInFlight || requestAttempts >= MAX_ATTEMPTS || closed) {
            WristPipeDiagnosticLog.append(
                appContext, "BATTERY_REQUEST_SKIPPED",
                "listener=$listenerRegistered inFlight=$requestInFlight attempts=$requestAttempts"
            )
            return
        }
        clearRequestTimeout()
        requestInFlight = true
        requestAttempts++
        val generation = ++requestGeneration
        WristPipeDiagnosticLog.append(appContext, "BATTERY_REQUEST_BEGIN", "attempt=$requestAttempts generation=$generation")

        val timeout = Runnable {
            if (requestGeneration != generation || !requestInFlight || closed) {
                WristPipeDiagnosticLog.append(
                    appContext, "BATTERY_TIMEOUT_IGNORED",
                    "generation=$generation current=$requestGeneration inFlight=$requestInFlight"
                )
                return@Runnable
            }
            requestTimeout = null
            requestInFlight = false
            requestGeneration++
            WristPipeDiagnosticLog.append(
                appContext, "BATTERY_RESPONSE_TIMEOUT",
                "attempts=$requestAttempts generation=$generation resumed=$activityResumed"
            )
            if (onPlayerPage && menuVisible && activityResumed && requestAttempts < MAX_ATTEMPTS) {
                requestPhoneBatteryStatus(listenerRegistered, onPlayerPage, menuVisible, activityResumed)
            }
        }
        requestTimeout = timeout
        mainHandler.postDelayed(timeout, RESPONSE_TIMEOUT_MS)

        Wearable.getNodeClient(appContext).connectedNodes
            .addOnSuccessListener { nodes ->
                if (requestGeneration != generation || !requestInFlight || closed) {
                    WristPipeDiagnosticLog.append(appContext, "BATTERY_NODE_RESULT_IGNORED", "generation=$generation current=$requestGeneration")
                    return@addOnSuccessListener
                }
                WristPipeDiagnosticLog.append(appContext, "BATTERY_NODES_RESULT", "count=${nodes.size}")
                if (nodes.isEmpty()) {
                    finishFailedRequest(generation)
                    WristPipeDiagnosticLog.append(appContext, "BATTERY_NO_NODES")
                    return@addOnSuccessListener
                }
                nodes.forEach { node ->
                    Wearable.getMessageClient(appContext).sendMessage(node.id, BATTERY_REQUEST_PATH, byteArrayOf(1))
                        .addOnSuccessListener {
                            WristPipeDiagnosticLog.append(appContext, "BATTERY_REQUEST_SENT", "node=${node.id}")
                        }
                        .addOnFailureListener { error ->
                            WristPipeDiagnosticLog.append(
                                appContext, "BATTERY_REQUEST_SEND_FAILED",
                                "node=${node.id} error=${error.javaClass.simpleName}"
                            )
                            if (requestGeneration == generation && requestInFlight) {
                                finishFailedRequest(generation)
                                if (requestAttempts < MAX_ATTEMPTS && onPlayerPage && menuVisible && !closed) {
                                    requestPhoneBatteryStatus(listenerRegistered, onPlayerPage, menuVisible, activityResumed)
                                }
                            }
                        }
                }
            }
            .addOnFailureListener { error ->
                if (requestGeneration == generation && requestInFlight) {
                    finishFailedRequest(generation)
                    WristPipeDiagnosticLog.append(appContext, "BATTERY_NODES_FAILED", error.javaClass.simpleName)
                } else {
                    WristPipeDiagnosticLog.append(appContext, "BATTERY_NODES_FAILURE_IGNORED", "generation=$generation current=$requestGeneration")
                }
            }
    }

    private fun finishFailedRequest(generation: Long) {
        if (requestGeneration != generation) return
        clearRequestTimeout()
        requestInFlight = false
        requestGeneration++
    }

    private fun readCurrentBatteryPercent(): Int {
        val battery = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return -1
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
    }

    private fun clearRequestTimeout() {
        requestTimeout?.let(mainHandler::removeCallbacks)
        requestTimeout = null
    }

    fun close() {
        closed = true
        requestGeneration++
        requestInFlight = false
        clearRequestTimeout()
    }

    companion object {
        private const val BATTERY_REQUEST_PATH = "/wristpipe/status/battery/request"
        private const val RESPONSE_TIMEOUT_MS = 6_000L
        private const val REFRESH_MIN_INTERVAL_MS = 5_000L
        private const val MAX_ATTEMPTS = 2
    }
}

internal class WatchDeviceStatusState {
    var phoneConnected by mutableStateOf(false)
    var watchBatteryPercent by mutableStateOf(-1)
    var phoneBatteryPercent by mutableStateOf(-1)
}
