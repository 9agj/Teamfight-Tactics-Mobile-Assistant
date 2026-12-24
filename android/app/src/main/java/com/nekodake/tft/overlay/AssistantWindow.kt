package com.nekodake.tft.overlay

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import androidx.core.view.doOnAttach
import android.view.WindowManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.savedstate.*
import com.nekodake.tft.OverlayContent
import com.nekodake.tft.capture.CaptureController
import com.nekodake.tft.overlayTargets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TOGGLE = "com.nekodake.tft.overlay.TOGGLE"
private const val STOP = "com.nekodake.tft.overlay.STOP"
private const val CHANNEL = "assistant-overlay"
private val running = MutableStateFlow(false)

object AssistantWindow {
    val active = running.asStateFlow()
    val excluded = excludedRegions.asStateFlow()

    fun start(context: Context) = launch(context, null)
    fun toggle(context: Context) = launch(context, TOGGLE)
    fun stop(context: Context) = context.stopService(Intent(context, AssistantService::class.java))

    private fun launch(context: Context, action: String?): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        return try {
            context.startForegroundService(Intent(context, AssistantService::class.java).setAction(action)) != null
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }
}

class AssistantService : Service(), SavedStateRegistryOwner, ViewModelStoreOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val registry = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = registry.savedStateRegistry
    override val viewModelStore = ViewModelStore()
    private val ops by lazy { getSystemService(APP_OPS_SERVICE) as AppOpsManager }
    private val watcher = AppOpsManager.OnOpChangedListener { _, _ ->
        if (!Settings.canDrawOverlays(this)) stopSelf()
    }
    private val prefs by lazy { getSharedPreferences(CHANNEL, MODE_PRIVATE) }
    private var panel by mutableStateOf(PanelState())
    private var opacity by mutableFloatStateOf(1f)
    private var windows: OverlayWindows? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        registry.performAttach()
        registry.performRestore(null)
        lifecycle.currentState = Lifecycle.State.CREATED
        val notifications = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "悬浮助手", NotificationManager.IMPORTANCE_LOW))
        fun command(action: String) = PendingIntent.getService(this, 0,
            Intent(this, AssistantService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("TFT 悬浮助手")
            .setOngoing(true).setContentIntent(command(TOGGLE))
            .addAction(Notification.Action.Builder(null, "展开 / 收起", command(TOGGLE)).build())
            .addAction(Notification.Action.Builder(null, "关闭", command(STOP)).build()).build()
        try {
            startForeground(4821, notification)
            ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, watcher)
        } catch (_: SecurityException) {
            stopSelf()
            return
        } catch (_: IllegalStateException) {
            stopSelf()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val context = if (Build.VERSION.SDK_INT >= 30) {
            val display = (getSystemService(DISPLAY_SERVICE) as android.hardware.display.DisplayManager)
                .getDisplay(android.view.Display.DEFAULT_DISPLAY) ?: return stopSelf()
            createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else this
        opacity = prefs.getFloat("opacity", 1f).coerceIn(.5f, 1f)
        val root = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@AssistantService)
            setViewTreeSavedStateRegistryOwner(this@AssistantService)
            setViewTreeViewModelStoreOwner(this@AssistantService)
        }
        val host = OverlayWindows(context, root) { stopSelf() }
        windows = host
        root.setContent {
            val targets = overlayTargets()
            val layout by CaptureController.layout.collectAsStateWithLifecycle()
            val scouting by CaptureController.scouting.collectAsStateWithLifecycle()
            LaunchedEffect(layout, targets, scouting) {
                host.observe(if (scouting) null else layout, targets)
            }
            AssistantPanel(panel, targets, opacity, ::change, { value ->
                opacity = value
                prefs.edit().putFloat("opacity", value).apply()
                host.update(panel.expanded, value)
            }, host::move, host::focus, { stopSelf() }, scouting, {
                CaptureController.setScouting(!scouting)
                change(panel.toggle())
            }) { OverlayContent(it) }
        }
        lifecycle.currentState = Lifecycle.State.RESUMED
        root.doOnAttach {
            running.value = true
            (application as com.nekodake.tft.TftApplication).store.setOverlayEnabled(true)
        }
        host.update(panel.expanded, opacity)
    }

    private fun change(next: PanelState) {
        if (panel.expanded != next.expanded) {
            if (next.expanded) CaptureController.setOverlayExpanded(true)
            windows?.update(next.expanded, opacity)
            if (!next.expanded) CaptureController.setOverlayExpanded(false)
        }
        panel = next
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> stopSelf()
            TOGGLE -> if (windows != null) change(panel.toggle())
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        windows?.resize()
    }

    override fun onDestroy() {
        running.value = false
        (application as com.nekodake.tft.TftApplication).store.setOverlayEnabled(false)
        ops.stopWatchingMode(watcher)
        lifecycle.currentState = Lifecycle.State.DESTROYED
        windows?.close()
        windows = null
        viewModelStore.clear()
        CaptureController.setOverlayExpanded(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
