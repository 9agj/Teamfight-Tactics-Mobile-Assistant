package com.nekodake.tft.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.input.InputManager
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as Params
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import com.nekodake.tft.vision.MobileLayout
import com.nekodake.tft.vision.Region
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.ceil
import kotlin.math.roundToInt

internal val excludedRegions = MutableStateFlow<List<Region>>(emptyList())

internal class OverlayWindows(
    private val context: Context,
    private val root: ComposeView,
    private val onFailure: () -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val panel = params()
    private val marks = ShopMarks(context)
    private val marksParams = params().apply {
        flags = flags or Params.FLAG_NOT_TOUCHABLE
        // Android 12+ checks window alpha, not the actual pixels painted by the view.
        alpha = if (Build.VERSION.SDK_INT >= 31) {
            minOf(.75f, context.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: 0f)
        } else .75f
    }
    private var expanded = false
    private var attached = false
    private var highlighting = false
    private var closed = false
    private var layout: MobileLayout? = null
    private var panelAvoid = defaultAvoid
    private var targets = OverlayTargets(emptyList(), emptySet(), null)
    private var capsulePosition: Offset? = null
    private var panelPosition: Offset? = null
    private var screen = measure()

    private fun params() = Params(1, 1, Params.TYPE_APPLICATION_OVERLAY,
        Params.FLAG_NOT_FOCUSABLE or Params.FLAG_NOT_TOUCH_MODAL or Params.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        softInputMode = Params.SOFT_INPUT_ADJUST_RESIZE
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = Params.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = Params.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private data class Screen(val width: Int, val height: Int, val safe: BoxPx) {
        fun pixels(region: Region) = BoxPx((region.left * width).toInt(), (region.top * height).toInt(),
            ceil(region.right * width).toInt(), ceil(region.bottom * height).toInt())
    }

    @Suppress("DEPRECATION")
    private fun measure(): Screen {
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = wm.currentWindowMetrics
            val w = metrics.bounds.width()
            val h = metrics.bounds.height()
            val edges = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return Screen(w, h, BoxPx(edges.left, edges.top, w - edges.right, h - edges.bottom))
        }
        val size = Point().also { wm.defaultDisplay.getRealSize(it) }
        val margin = dp(24)
        return Screen(size.x, size.y, BoxPx(margin, margin, size.x - margin, size.y - margin))
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun observe(frame: MobileLayout?, current: OverlayTargets) {
        layout = frame
        targets = current
        if (!expanded) {
            panelAvoid = frame?.avoid ?: defaultAvoid
            render()
        }
    }

    fun update(open: Boolean, opacity: Float) {
        if (!open) focus(false)
        if (open) layout = null
        expanded = open
        panel.alpha = opacity
        render()
    }

    fun resize() {
        screen = measure()
        capsulePosition = null
        panelPosition = null
        panelAvoid = defaultAvoid
        layout = null
        render()
    }

    fun focus(acquire: Boolean) {
        val focused = panel.flags and Params.FLAG_NOT_FOCUSABLE == 0
        if (!attached || closed || focused == acquire || (acquire && !expanded)) return
        if (!acquire) {
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(root.windowToken, 0)
        }
        panel.flags = if (acquire) panel.flags and Params.FLAG_NOT_FOCUSABLE.inv()
            else panel.flags or Params.FLAG_NOT_FOCUSABLE
        guarded { wm.updateViewLayout(root, panel) }
    }

    fun move(delta: Offset) {
        val current = Offset(panel.x.toFloat(), panel.y.toFloat())
        if (delta == Offset.Zero) {
            if (expanded) panelPosition = current else capsulePosition = current
            return
        }
        if (expanded) panelPosition = (panelPosition ?: current) + delta else {
            // Keep the finger's desired position separate from the snapped window origin.
            capsulePosition = (capsulePosition ?: current) + delta
        }
        render()
    }

    private fun render() = guarded {
        val safe = screen.safe
        val frame = layout
        val box = if (expanded) {
            val position = panelPosition ?: Offset(safe.left.toFloat(), safe.top.toFloat())
            expandedDock(safe, position.x.roundToInt(), position.y.roundToInt(),
                panelAvoid.map(screen::pixels), context.resources.displayMetrics.density)
        } else {
            val position = capsulePosition ?: Offset(screen.width * .16f, safe.top.toFloat())
            val avoid = frame?.avoid ?: defaultAvoid
            dock(safe, dp(64), dp(44), position.x.roundToInt(), position.y.roundToInt(), avoid.map(screen::pixels))
        }
        val slots = frame?.shopSlots.orEmpty()
        val selected = if (expanded || screen.width <= screen.height) emptyList()
            else targets.markedSlots(slots.size).map { screen.pixels(slots[it]) }
        drawHints(selected)
        if (box == null) {
            root.visibility = View.INVISIBLE
            panel.flags = panel.flags or Params.FLAG_NOT_TOUCHABLE
            excludedRegions.value = emptyList()
        } else {
            panel.flags = panel.flags and Params.FLAG_NOT_TOUCHABLE.inv()
            panel.place(box)
            root.visibility = View.VISIBLE
            excludedRegions.value = listOf(Region(box.left.toFloat() / screen.width, box.top.toFloat() / screen.height,
                box.right.toFloat() / screen.width, box.bottom.toFloat() / screen.height))
        }
        if (attached) wm.updateViewLayout(root, panel) else {
            wm.addView(root, panel)
            attached = true
        }
    }

    private fun Params.place(box: BoxPx) {
        x = box.left
        y = box.top
        width = box.width
        height = box.height
    }

    private fun drawHints(boxes: List<BoxPx>) {
        if (boxes == marks.boxes) return
        marks.boxes = boxes
        if (boxes.isEmpty()) {
            if (highlighting) wm.removeViewImmediate(marks)
            highlighting = false
            return
        }
        marksParams.place(BoxPx(boxes.minOf { it.left }, boxes.minOf { it.top },
            boxes.maxOf { it.right }, boxes.maxOf { it.bottom }))
        if (highlighting) wm.updateViewLayout(marks, marksParams) else {
            wm.addView(marks, marksParams)
            highlighting = true
        }
        marks.invalidate()
    }

    private inline fun guarded(action: () -> Unit) {
        if (closed) return
        try {
            action()
        } catch (_: WindowManager.BadTokenException) {
            onFailure()
        } catch (_: WindowManager.InvalidDisplayException) {
            onFailure()
        } catch (_: SecurityException) {
            onFailure()
        } catch (_: IllegalArgumentException) {
            onFailure()
        }
    }

    fun close() {
        if (closed) return
        closed = true
        root.disposeComposition()
        if (highlighting) remove(marks)
        if (attached) remove(root)
        excludedRegions.value = emptyList()
    }

    private fun remove(view: View) {
        try { wm.removeViewImmediate(view) } catch (_: IllegalArgumentException) {
            // WindowManager may already have detached the view on permission revocation.
            return
        }
    }

    private companion object {
        val defaultAvoid = (MobileLayout(true).avoid + MobileLayout(false).avoid).distinct()
    }
}

private class ShopMarks(context: Context) : View(context) {
    var boxes = emptyList<BoxPx>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xffffd34e.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (boxes.isEmpty()) return
        val left = boxes.minOf { it.left }
        val top = boxes.minOf { it.top }
        val inset = paint.strokeWidth / 2
        for (box in boxes) canvas.drawRoundRect(box.left - left + inset, box.top - top + inset,
            box.right - left - inset, box.bottom - top - inset, inset * 3, inset * 3, paint)
    }
}
