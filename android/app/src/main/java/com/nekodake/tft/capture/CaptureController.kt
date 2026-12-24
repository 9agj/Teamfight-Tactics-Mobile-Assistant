package com.nekodake.tft.capture

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.nekodake.tft.vision.MobileLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val CHANNEL = "tft.projection"

data class CaptureStatus(val active: Boolean = false, val message: String = "未开启屏幕识别")

internal class Pipeline(
    val stage: () -> String,
    val revision: () -> Long,
    val onClose: () -> Unit,
    val scan: suspend (Bitmap) -> (() -> Unit),
)

/** Process-local state only. No consent intent or pixels survive a session. */
object CaptureController {
    private val state = MutableStateFlow(CaptureStatus())
    val status = state.asStateFlow()
    private val currentLayout = MutableStateFlow<MobileLayout?>(null)
    val layout = currentLayout.asStateFlow()
    private val scout = MutableStateFlow(false)
    val scouting = scout.asStateFlow()
    internal val gate = CaptureGate()
    internal var newPipeline: (() -> Pipeline)? = null
    internal var onActive: (Boolean) -> Unit = {}
    private var appVisible = false
    private var expanded = false
    private var hidden = false
    private var notifications = true
    internal var starting = false
        private set

    fun setAppVisible(value: Boolean) { appVisible = value; update() }
    fun setOverlayExpanded(value: Boolean) { expanded = value; update() }
    fun setScouting(value: Boolean) { scout.value = value; update() }
    internal fun setHidden(value: Boolean) { hidden = value; update() }
    fun scanNow() = gate.request()
    internal var aligned = false
    fun accept(result: com.nekodake.tft.vision.ScanResult): Boolean {
        if (!gate.active || hidden || expanded || appVisible || scout.value) return false
        val board = Board(result.phase?.value.orEmpty(), result.traits.filterValues { it.value > 0 }.keys,
            result.items.map { it.value }.toSet())
        val choices = result.augmentSlots.count { it != null }
        val empty = result.phase == null && result.level == null && result.gold == null &&
            result.shop.none { it.confidence > 0f } && result.units.isEmpty() && result.traits.isEmpty() &&
            result.items.isEmpty() && result.parts.isEmpty() && result.emblems.isEmpty() &&
            result.anvilSlots.isEmpty() && choices == 0
        val accepted = gate.observe(SystemClock.elapsedRealtime(), board, empty, if (result.anvilSlots.isEmpty()) choices else 3)
        report(result.warning ?: if (!accepted && !empty) "疑似观察同行，等待下一帧确认" else "正在本机识别")
        currentLayout.value = result.layout.takeIf { accepted && aligned }
        return accepted
    }

    internal fun started(context: Context) {
        starting = false
        val manager = context.getSystemService(NotificationManager::class.java)
        notifications = manager?.areNotificationsEnabled() == true &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        gate.start()
        onActive(true)
        update()
    }

    internal fun update() {
        val reason = when {
            scout.value -> "观察同行中，暂停识别"
            hidden -> "共享窗口不可见，暂停识别"
            appVisible || expanded -> "助手可见，暂停识别"
            else -> null
        }
        currentLayout.value = null
        gate.blocked(reason != null, SystemClock.elapsedRealtime())
        if (gate.active) report(reason ?: "正在本机识别")
    }

    private fun report(message: String) {
        val suffix = if (notifications) "" else " · 通知已关闭，可在应用内停止"
        state.value = CaptureStatus(true, message + suffix)
    }

    internal fun ended(message: String) {
        starting = false
        gate.stop()
        onActive(false)
        currentLayout.value = null
        hidden = false
        scout.value = false
        state.value = CaptureStatus(false, message)
    }

    fun stop(context: Context) {
        ended("识别已停止，可手动录入")
        context.stopService(Intent(context, ProjectionService::class.java))
    }

    internal fun consent(context: Context, code: Int, data: Intent?) {
        if (gate.active || starting) return
        if (!granted(code == Activity.RESULT_OK, data != null)) {
            ended("未授权屏幕共享，可手动录入或重新授权")
            return
        }
        starting = true
        state.value = CaptureStatus(false, "正在启动识别")
        try {
            checkNotNull(context.startForegroundService(
                Intent(context, ProjectionService::class.java).putExtra("consent", data)
            ))
        } catch (_: RuntimeException) {
            ended("启动受限，请在前台重试或手动录入")
        }
    }
}

@Composable
fun rememberCaptureLauncher(): () -> Unit {
    val context = LocalContext.current
    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        CaptureController.consent(context, it.resultCode, it.data)
    }
    val ask: () -> Unit = {
        try {
            val manager = checkNotNull(context.getSystemService(MediaProjectionManager::class.java))
            projection.launch(manager.createScreenCaptureIntent())
        } catch (_: RuntimeException) {
            CaptureController.ended("系统不支持屏幕共享，可手动录入")
        }
    }
    // Notification permission is optional; the system projection prompt is always required.
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ask() }
    return {
        if (!CaptureController.status.value.active && !CaptureController.starting) {
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                notification.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else ask()
        }
    }
}
