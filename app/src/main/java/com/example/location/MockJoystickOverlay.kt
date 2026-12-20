package com.example.location

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Ultra-lightweight floating Joystick overlay rendered with plain Android Views + Canvas
 * (no Compose runtime overhead, suitable for 4GB RAM devices).
 *
 * Always checks [Settings.canDrawOverlays] before attaching to avoid crashes.
 */
internal class MockJoystickOverlay(
    private val context: Context,
    private val initialSpeedMode: MockMovementMode,
    private val onVectorChanged: (eastFraction: Float, northFraction: Float) -> Unit,
    private val onSpeedSelected: (MockMovementMode) -> Unit,
    private val onClosed: () -> Unit
) {
    private var windowManager: WindowManager? = null
    private var rootContainer: FrameLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var collapsedDot: FrameLayout? = null
    private var joystickView: JoystickPadView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val speedChipViews = LinkedHashMap<MockMovementMode, TextView>()
    private var selectedSpeed: MockMovementMode = if (initialSpeedMode == MockMovementMode.STATIONARY) {
        MockMovementMode.WALK
    } else {
        initialSpeedMode
    }
    private var isCollapsed = false
    private var configCallbacksRegistered = false

    private val componentCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            val root = rootContainer ?: return
            root.post { clampWindowPosition() }
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    val isAttached: Boolean
        get() = rootContainer != null

    fun show(): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            return false
        }
        if (rootContainer != null) {
            setCollapsed(false)
            return true
        }
        return try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
            windowManager = wm

            val root = FrameLayout(context)
            val expanded = buildExpandedPanel()
            val collapsed = buildCollapsedDot()
            collapsed.visibility = View.GONE

            root.addView(
                expanded,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
            root.addView(
                collapsed,
                FrameLayout.LayoutParams(dp(44), dp(44))
            )

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                x = dp(18)
                y = dp(140)
            }

            wm.addView(root, lp)
            rootContainer = root
            expandedPanel = expanded
            collapsedDot = collapsed
            layoutParams = lp
            isCollapsed = false
            updateSpeedChipStyles()
            registerConfigCallbacks()
            root.post { clampWindowPosition() }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to attach joystick overlay", t)
            detach()
            false
        }
    }

    fun updateSpeedSelection(mode: MockMovementMode) {
        selectedSpeed = if (mode == MockMovementMode.STATIONARY) MockMovementMode.WALK else mode
        updateSpeedChipStyles()
    }

    fun detach() {
        unregisterConfigCallbacks()
        joystickView?.resetKnob()
        onVectorChanged(0f, 0f)
        val view = rootContainer
        val wm = windowManager
        if (view != null && wm != null && view.isAttachedToWindow) {
            runCatching { wm.removeView(view) }
        }
        rootContainer = null
        expandedPanel = null
        collapsedDot = null
        joystickView = null
        layoutParams = null
        windowManager = null
        speedChipViews.clear()
    }

    private fun registerConfigCallbacks() {
        if (configCallbacksRegistered) return
        runCatching {
            context.applicationContext.registerComponentCallbacks(componentCallbacks)
            configCallbacksRegistered = true
        }
    }

    private fun unregisterConfigCallbacks() {
        if (!configCallbacksRegistered) return
        runCatching {
            context.applicationContext.unregisterComponentCallbacks(componentCallbacks)
        }
        configCallbacksRegistered = false
    }

    private fun setCollapsed(collapsed: Boolean) {
        isCollapsed = collapsed
        if (collapsed) {
            onVectorChanged(0f, 0f)
            joystickView?.resetKnob()
            expandedPanel?.visibility = View.GONE
            collapsedDot?.visibility = View.VISIBLE
        } else {
            collapsedDot?.visibility = View.GONE
            expandedPanel?.visibility = View.VISIBLE
        }
        rootContainer?.post { clampWindowPosition() }
    }

    private fun getUsableScreenBounds(): ScreenBounds {
        val wm = windowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val metrics = runCatching { wm.currentWindowMetrics }.getOrNull()
            if (metrics != null) {
                val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                return ScreenBounds(
                    width = metrics.bounds.width(),
                    height = metrics.bounds.height(),
                    padStart = insets.left,
                    padEnd = insets.right,
                    padTop = insets.top,
                    padBottom = insets.bottom
                )
            }
        }
        val dm = context.resources.displayMetrics
        return ScreenBounds(
            width = dm.widthPixels,
            height = dm.heightPixels,
            padStart = 0,
            padEnd = 0,
            padTop = dp(24),
            padBottom = dp(16)
        )
    }

    private fun clampWindowPosition() {
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        val root = rootContainer ?: return
        val bounds = getUsableScreenBounds()
        val fallbackSize = if (isCollapsed) dp(44) else dp(156)
        val viewW = if (root.width > 0) root.width else root.measuredWidth.takeIf { it > 0 } ?: fallbackSize
        val viewH = if (root.height > 0) root.height else root.measuredHeight.takeIf { it > 0 } ?: fallbackSize

        val clampedX = clampOffset(
            value = lp.x,
            viewSize = viewW,
            screenSize = bounds.width,
            minMargin = bounds.padStart,
            maxMargin = bounds.padEnd
        )
        val clampedY = clampOffset(
            value = lp.y,
            viewSize = viewH,
            screenSize = bounds.height,
            minMargin = bounds.padBottom,
            maxMargin = bounds.padTop
        )
        if (clampedX != lp.x || clampedY != lp.y) {
            lp.x = clampedX
            lp.y = clampedY
            if (root.isAttachedToWindow) {
                runCatching { wm.updateViewLayout(root, lp) }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildExpandedPanel(): LinearLayout {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(COLOR_SURFACE)
                setStroke(dp(1), COLOR_BORDER)
            }
            val pad = dp(8)
            setPadding(pad, dp(6), pad, pad)
        }

        // Compact header bar (drag handle + collapse + close)
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(30)
            )
        }

        val dragLabel = TextView(context).apply {
            text = "GPS"
            setTextColor(COLOR_MUTED_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            gravity = Gravity.CENTER_VERTICAL
        }

        val collapseBtn = makeHeaderActionButton("–") { setCollapsed(true) }
        val closeBtn = makeHeaderActionButton("×") {
            detach()
            onClosed()
        }

        header.addView(dragLabel)
        header.addView(collapseBtn)
        header.addView(closeBtn)
        attachWindowDragListener(header)
        container.addView(header)

        // Compact speed level pills (1.4 / 10 / 17 m/s)
        val speedRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(2)
                bottomMargin = dp(6)
            }
        }
        val speeds = listOf(
            MockMovementMode.WALK to "1.4",
            MockMovementMode.BIKE to "10",
            MockMovementMode.DRIVE to "17"
        )
        speeds.forEachIndexed { idx, (mode, label) ->
            val chip = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                minWidth = dp(34)
                setPadding(dp(6), dp(4), dp(6), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) leftMargin = dp(4)
                }
                setOnClickListener {
                    selectedSpeed = mode
                    updateSpeedChipStyles()
                    onSpeedSelected(mode)
                }
            }
            speedChipViews[mode] = chip
            speedRow.addView(chip)
        }
        container.addView(speedRow)

        // Canvas joystick pad
        val padView = JoystickPadView(context) { eastFrac, northFrac ->
            onVectorChanged(eastFrac, northFrac)
        }
        joystickView = padView
        container.addView(
            padView,
            LinearLayout.LayoutParams(dp(96), dp(96))
        )

        return container
    }

    private fun makeHeaderActionButton(symbol: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = symbol
            setTextColor(COLOR_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                leftMargin = dp(2)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(COLOR_CHIP_IDLE)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun buildCollapsedDot(): FrameLayout {
        val dot = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(COLOR_SURFACE)
                setStroke(dp(2), COLOR_ACCENT)
            }
        }
        val label = TextView(context).apply {
            text = "⊕"
            setTextColor(COLOR_ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            gravity = Gravity.CENTER
        }
        dot.addView(
            label,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        attachWindowDragListener(dot, onTap = { setCollapsed(false) })
        return dot
    }

    private fun updateSpeedChipStyles() {
        for ((mode, tv) in speedChipViews) {
            val active = mode == selectedSpeed
            tv.setTextColor(if (active) COLOR_ACCENT_ON else COLOR_MUTED_TEXT)
            tv.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8).toFloat()
                setColor(if (active) COLOR_ACCENT else COLOR_CHIP_IDLE)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachWindowDragListener(target: View, onTap: (() -> Unit)? = null) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        target.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            val wm = windowManager ?: return@setOnTouchListener false
            val root = rootContainer ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && hypot(dx, dy) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        val bounds = getUsableScreenBounds()
                        val fallbackSize = if (isCollapsed) dp(44) else dp(156)
                        val viewW = if (root.width > 0) root.width else fallbackSize
                        val viewH = if (root.height > 0) root.height else fallbackSize
                        // Gravity is BOTTOM | START so y increases upward
                        lp.x = clampOffset(
                            value = startX + dx.roundToInt(),
                            viewSize = viewW,
                            screenSize = bounds.width,
                            minMargin = bounds.padStart,
                            maxMargin = bounds.padEnd
                        )
                        lp.y = clampOffset(
                            value = startY - dy.roundToInt(),
                            viewSize = viewH,
                            screenSize = bounds.height,
                            minMargin = bounds.padBottom,
                            maxMargin = bounds.padTop
                        )
                        if (root.isAttachedToWindow) {
                            runCatching { wm.updateViewLayout(root, lp) }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        onTap?.invoke()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).roundToInt()
    }

    private class JoystickPadView(
        context: Context,
        private val onDirectionChanged: (eastFraction: Float, northFraction: Float) -> Unit
    ) : View(context) {
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A3A38")
            style = Paint.Style.FILL
        }
        private val ringStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44FFFFFF")
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            style = Paint.Style.FILL
        }
        private var knobDx = 0f
        private var knobDy = 0f

        fun resetKnob() {
            knobDx = 0f
            knobDy = 0f
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val outerR = (minOf(width, height) / 2f) - 4f
            val knobR = outerR * 0.36f
            canvas.drawCircle(cx, cy, outerR, ringPaint)
            canvas.drawCircle(cx, cy, outerR, ringStrokePaint)
            canvas.drawLine(cx - outerR * 0.6f, cy, cx + outerR * 0.6f, cy, crossPaint)
            canvas.drawLine(cx, cy - outerR * 0.6f, cx, cy + outerR * 0.6f, crossPaint)
            canvas.drawCircle(cx + knobDx, cy + knobDy, knobR, knobPaint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val cx = width / 2f
            val cy = height / 2f
            val maxTravel = ((minOf(width, height) / 2f) * 0.62f).coerceAtLeast(1f)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val dx = event.x - cx
                    val dy = event.y - cy
                    val dist = hypot(dx, dy)
                    val clamped = dist.coerceAtMost(maxTravel)
                    if (dist > 0.001f) {
                        val angle = atan2(dy, dx)
                        knobDx = (kotlin.math.cos(angle) * clamped)
                        knobDy = (kotlin.math.sin(angle) * clamped)
                    } else {
                        knobDx = 0f
                        knobDy = 0f
                    }
                    // Screen right = +East, screen up (-dy) = +North
                    val eastFrac = (knobDx / maxTravel).coerceIn(-1f, 1f)
                    val northFrac = (-knobDy / maxTravel).coerceIn(-1f, 1f)
                    onDirectionChanged(eastFrac, northFrac)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    resetKnob()
                    onDirectionChanged(0f, 0f)
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDetachedFromWindow() {
            resetKnob()
            onDirectionChanged(0f, 0f)
            super.onDetachedFromWindow()
        }
    }

    private data class ScreenBounds(
        val width: Int,
        val height: Int,
        val padStart: Int,
        val padEnd: Int,
        val padTop: Int,
        val padBottom: Int
    )

    companion object {
        private const val TAG = "MockJoystickOverlay"
        private const val COLOR_SURFACE = 0xE6161B1A.toInt()
        private const val COLOR_BORDER = 0x553BD1B4
        private const val COLOR_ACCENT = 0xFF3BD1B4.toInt()
        private const val COLOR_ACCENT_ON = 0xFF081412.toInt()
        private const val COLOR_CHIP_IDLE = 0xFF252D2C.toInt()
        private const val COLOR_TEXT = 0xFFF0F4F3.toInt()
        private const val COLOR_MUTED_TEXT = 0xFFB3C1BE.toInt()

        internal fun clampOffset(
            value: Int,
            viewSize: Int,
            screenSize: Int,
            minMargin: Int = 0,
            maxMargin: Int = 0
        ): Int {
            val safeMin = minMargin.coerceAtLeast(0)
            val maxAllowed = (screenSize - maxMargin.coerceAtLeast(0) - viewSize.coerceAtLeast(0))
                .coerceAtLeast(safeMin)
            return value.coerceIn(safeMin, maxAllowed)
        }
    }
}
