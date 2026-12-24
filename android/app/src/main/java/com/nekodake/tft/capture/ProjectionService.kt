package com.nekodake.tft.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import com.nekodake.tft.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

class ProjectionService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private val pipeline by lazy { CaptureController.newPipeline?.invoke() }
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var copying: ImageReader? = null
    private var busy = false
    private var released = false
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() = finishCapture("系统已停止共享，请重新授权或手动录入")
        override fun onCapturedContentResize(width: Int, height: Int) = resize(width, height)
        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
            if (!released) CaptureController.setHidden(!isVisible)
        }
    }

    override fun onBind(intent: Intent?) = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> finishCapture("识别已停止，可手动录入")
            REFRESH -> if (projection != null) CaptureController.scanNow() else stopSelf()
            else -> if (!released && projection == null) {
                try {
                    check(CaptureController.starting && pipeline != null)
                    val consent = checkNotNull(intent?.getParcelableExtra<Intent>("consent"))
                    val notification = notification()
                    if (Build.VERSION.SDK_INT >= 29) {
                        startForeground(2019, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    } else startForeground(2019, notification)
                    val manager = checkNotNull(getSystemService(MediaProjectionManager::class.java))
                    val session = checkNotNull(manager.getMediaProjection(Activity.RESULT_OK, consent))
                    projection = session
                    session.registerCallback(callback, main)
                    val size = screenSize()
                    val source = newReader(size.x, size.y)
                    reader = source
                    display = checkNotNull(session.createVirtualDisplay(
                        "TFT", size.x, size.y, resources.configuration.densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, source.surface, null, main
                    ))
                    CaptureController.started(this)
                } catch (_: RuntimeException) {
                    finishCapture("无法启动共享，请重新授权或手动录入")
                }
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Point {
        val manager = checkNotNull(getSystemService(WindowManager::class.java))
        if (Build.VERSION.SDK_INT >= 30) {
            val bounds = manager.maximumWindowMetrics.bounds
            return Point(bounds.width(), bounds.height())
        }
        return Point().also { manager.defaultDisplay.getRealSize(it) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Build.VERSION.SDK_INT < 34 && display != null) {
            val size = screenSize()
            resize(size.x, size.y)
        }
    }

    private fun resize(width: Int, height: Int) {
        val screen = display ?: return
        val old = reader ?: return
        if (width <= 0 || height <= 0 || (old.width == width && old.height == height)) return
        CaptureController.update()
        try {
            screen.surface = null
            old.setOnImageAvailableListener(null, null)
            if (old !== copying) old.close()
            screen.resize(width, height, resources.configuration.densityDpi)
            val next = newReader(width, height)
            reader = next
            screen.surface = next.surface
        } catch (_: RuntimeException) {
            finishCapture("共享尺寸变化，请重新授权")
        }
    }

    private fun newReader(width: Int, height: Int): ImageReader =
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ source ->
                if (source === reader && !released) {
                    try {
                        if (busy) source.acquireNextImage()?.close()
                        else source.acquireLatestImage()?.let { image ->
                            try {
                                sample(source, image)
                            } finally {
                                if (copying !== source) image.close()
                            }
                        }
                    } catch (_: RuntimeException) {
                        finishCapture("无法读取共享画面，可手动录入")
                    } catch (_: OutOfMemoryError) {
                        finishCapture("画面过大，识别已停止")
                    }
                }
            }, main)
        }

    private fun sample(source: ImageReader, image: Image) {
        if (busy || image.width <= image.height) return
        val pipeline = this.pipeline ?: return
        val gate = CaptureController.gate
        val ticket = gate.take(SystemClock.elapsedRealtime(), pipeline.stage(), pipeline.revision()) ?: return
        val screen = screenSize()
        CaptureController.aligned = screen.x == image.width && screen.y == image.height
        busy = true
        copying = source
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var bitmap: Bitmap? = null
            try {
                try {
                    withContext(Dispatchers.Default) { bitmap = image.copyPixels() }
                } finally {
                    image.close()
                    copying = null
                    if (source !== reader) source.close()
                }
                if (!gate.accept(ticket, pipeline.revision())) return@launch
                val commit = withContext(Dispatchers.Default) { pipeline.scan(checkNotNull(bitmap)) }
                if (gate.accept(ticket, pipeline.revision())) commit()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                finishCapture("本机识别失败，请检查模型或手动录入")
            } catch (_: OutOfMemoryError) {
                finishCapture("画面过大，识别已停止")
            } catch (_: LinkageError) {
                finishCapture("当前设备不支持识别模型，可手动录入")
            } finally {
                bitmap?.recycle()
                busy = false
                if (released) pipeline.onClose()
            }
        }
    }

    private fun Image.copyPixels(): Bitmap {
        val plane = planes.single()
        check(plane.pixelStride == 4)
        val bytes = width * 4
        val input = plane.buffer
        val pixels = if (plane.rowStride == bytes) input else {
            // Some GPUs pad each row except the final row.
            ByteBuffer.allocateDirect(bytes * height).apply {
                val start = input.position()
                repeat(height) { row ->
                    val offset = start + row * plane.rowStride
                    input.limit(offset + bytes).position(offset)
                    put(input)
                }
                rewind()
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            copyPixelsFromBuffer(pixels)
        }
    }

    private fun finishCapture(message: String) {
        if (released) return
        released = true
        CaptureController.ended(message)
        scope.cancel()
        projection?.unregisterCallback(callback)
        display?.release()
        display = null
        reader?.let {
            it.setOnImageAvailableListener(null, null)
            if (it !== copying) it.close()
        }
        reader = null
        projection?.stop()
        projection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (!busy) pipeline?.onClose?.invoke()
    }

    override fun onDestroy() {
        finishCapture("识别已停止，可手动录入")
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "屏幕识别", NotificationManager.IMPORTANCE_LOW))
        fun action(name: String, title: String, icon: Int): Notification.Action {
            val intent = Intent(this, ProjectionService::class.java).setAction(name)
            val pending = PendingIntent.getService(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), title, pending).build()
        }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("对局助手 · 屏幕共享中")
            .setContentText("仅在本机识别，不保存画面")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(action(REFRESH, "重新识别", android.R.drawable.ic_popup_sync))
            .addAction(action(STOP, "停止共享", android.R.drawable.ic_menu_close_clear_cancel))
            .build()
    }

    private companion object {
        const val STOP = "com.nekodake.tft.capture.STOP"
        const val REFRESH = "com.nekodake.tft.capture.REFRESH"
    }
}
