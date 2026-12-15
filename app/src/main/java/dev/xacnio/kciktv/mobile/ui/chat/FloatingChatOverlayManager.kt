package dev.xacnio.kciktv.mobile.ui.chat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import dev.xacnio.kciktv.mobile.MobilePlayerActivity

class FloatingChatOverlayManager(private val activity: MobilePlayerActivity) {

    private val binding get() = activity.binding
    private val prefs get() = activity.prefs
    private val handler = Handler(Looper.getMainLooper())
    private var borderView: OverlayBorderView? = null
    private var isAttached = false

    fun isOverlayAttached(): Boolean = isAttached

    fun hideClutterInNormalChat() {
        binding.quickEmoteBarContainer.visibility = View.GONE
        binding.chatInput.visibility = View.GONE
    }

    fun attach() {
        val rootW = binding.root.width
        val rootH = binding.root.height
        if (rootW <= 0 || rootH <= 0) {
            binding.root.post {
                if (prefs.chatOverlayEnabled) attach()
            }
            return
        }

        val density = activity.resources.displayMetrics.density
        val boxW = (rootW * prefs.chatOverlayWidthPercent).toInt().coerceIn((rootW * 0.15f).toInt(), (rootW * 0.90f).toInt())
        val boxH = (rootH * prefs.chatOverlayHeightPercent).toInt().coerceIn((rootH * 0.15f).toInt(), (rootH * 0.95f).toInt())
        val boxX = (rootW * prefs.chatOverlayXPercent).toInt().coerceIn(0, (rootW - boxW).coerceAtLeast(0))
        val boxY = (rootH * prefs.chatOverlayYPercent).toInt().coerceIn(0, (rootH - boxH).coerceAtLeast(0))

        val sideParams = binding.sideChatContainer.layoutParams as ConstraintLayout.LayoutParams
        sideParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
        sideParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
        sideParams.endToEnd = ConstraintLayout.LayoutParams.UNSET
        sideParams.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
        sideParams.width = boxW
        sideParams.height = boxH
        sideParams.marginStart = boxX
        sideParams.topMargin = boxY
        binding.sideChatContainer.layoutParams = sideParams
        binding.sideChatContainer.translationX = 0f
        binding.sideChatContainer.translationY = 0f
        binding.sideChatContainer.visibility = View.VISIBLE
        binding.sideChatContainer.elevation = 16f * density
        binding.sideChatContainer.setBackgroundColor(Color.TRANSPARENT)
        binding.sideChatContainer.bringToFront()

        binding.chatContainer.visibility = View.VISIBLE
        binding.chatContainer.setBackgroundColor(Color.TRANSPARENT)
        binding.chatListContainer.setBackgroundColor(Color.TRANSPARENT)
        binding.chatRecyclerView.setBackgroundColor(Color.TRANSPARENT)
        binding.chatInputRoot.visibility = View.GONE

        if (borderView == null) {
            val view = OverlayBorderView(activity)
            val lp = ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_PARENT,
                ConstraintLayout.LayoutParams.MATCH_PARENT
            )
            lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            lp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            view.layoutParams = lp
            view.elevation = 20f * density
            binding.chatContainer.addView(view)
            borderView = view
        }
        borderView?.showTemporarily()
        isAttached = true
    }

    fun detach() {
        handler.removeCallbacksAndMessages(null)
        borderView?.let { v ->
            v.cancelHide()
            if (v.parent == binding.chatContainer) {
                binding.chatContainer.removeView(v)
            }
        }
        borderView = null

        if (isAttached) {
            val rootW = binding.root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
            val sideParams = binding.sideChatContainer.layoutParams as ConstraintLayout.LayoutParams
            sideParams.startToStart = ConstraintLayout.LayoutParams.UNSET
            sideParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            sideParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            sideParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            sideParams.width = activity.fullscreenToggleManager.getSideChatWidth(rootW)
            sideParams.height = 0
            sideParams.marginStart = 0
            sideParams.topMargin = 0
            binding.sideChatContainer.layoutParams = sideParams
            binding.sideChatContainer.translationX = 0f
            binding.sideChatContainer.translationY = 0f
            binding.sideChatContainer.elevation = 0f
            binding.chatContainer.setBackgroundColor(Color.parseColor("#0f0f0f"))
            binding.chatInputRoot.visibility = View.VISIBLE
            hideClutterInNormalChat()
            isAttached = false
        }
    }

    private fun saveBounds() {
        val rootW = binding.root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val rootH = binding.root.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
        val p = binding.sideChatContainer.layoutParams as ConstraintLayout.LayoutParams
        if (rootW > 0 && rootH > 0) {
            prefs.chatOverlayXPercent = (p.marginStart.toFloat() / rootW).coerceIn(0f, 0.85f)
            prefs.chatOverlayYPercent = (p.topMargin.toFloat() / rootH).coerceIn(0f, 0.85f)
            prefs.chatOverlayWidthPercent = (p.width.toFloat() / rootW).coerceIn(0.15f, 0.90f)
            prefs.chatOverlayHeightPercent = (p.height.toFloat() / rootH).coerceIn(0.15f, 0.95f)
        }
    }

    private inner class OverlayBorderView(context: Context) : View(context) {
        private val density = context.resources.displayMetrics.density
        private val edgeSlop = 28f * density
        private val handleHalf = 5f * density
        private val settingsTapSize = 36f * density

        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4EE6B0")
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * density
        }
        private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val settingsBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CC1A1A1A")
            style = Paint.Style.FILL
        }
        private val settingsDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        private var showBorder = false
        private var mode = 0
        private var resizeEdges = 0
        private var startRawX = 0f
        private var startRawY = 0f
        private var startX = 0
        private var startY = 0
        private var startW = 0
        private var startH = 0

        private val hideRunnable = Runnable {
            showBorder = false
            invalidate()
        }

        fun showTemporarily() {
            showBorder = true
            invalidate()
            scheduleHide()
        }

        fun cancelHide() {
            handler.removeCallbacks(hideRunnable)
        }

        private fun scheduleHide() {
            handler.removeCallbacks(hideRunnable)
            handler.postDelayed(hideRunnable, 2200L)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!showBorder) return

            val w = width.toFloat()
            val h = height.toFloat()
            val inset = handleHalf
            canvas.drawRect(inset, inset, w - inset, h - inset, borderPaint)

            val xs = floatArrayOf(inset, w / 2f, w - inset)
            val ys = floatArrayOf(inset, h / 2f, h - inset)
            for (x in xs) {
                for (y in ys) {
                    if (x == w / 2f && y == h / 2f) continue
                    canvas.drawRect(x - handleHalf, y - handleHalf, x + handleHalf, y + handleHalf, handlePaint)
                }
            }

            val cx = w - 22f * density
            val cy = 22f * density
            canvas.drawCircle(cx, cy, 13f * density, settingsBgPaint)
            val dotR = 1.8f * density
            canvas.drawCircle(cx, cy - 5f * density, dotR, settingsDotPaint)
            canvas.drawCircle(cx, cy, dotR, settingsDotPaint)
            canvas.drawCircle(cx, cy + 5f * density, dotR, settingsDotPaint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val x = event.x
                    val y = event.y
                    val w = width.toFloat()
                    val h = height.toFloat()

                    if (!showBorder) {
                        showTemporarily()
                        return false
                    }

                    if (x >= w - settingsTapSize && y <= settingsTapSize) {
                        scheduleHide()
                        activity.showChatSettingsSheet()
                        return true
                    }

                    var edges = 0
                    if (x <= edgeSlop) edges = edges or 1
                    if (y <= edgeSlop) edges = edges or 2
                    if (x >= w - edgeSlop) edges = edges or 4
                    if (y >= h - edgeSlop) edges = edges or 8

                    val p = binding.sideChatContainer.layoutParams as ConstraintLayout.LayoutParams
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startX = p.marginStart
                    startY = p.topMargin
                    startW = p.width.takeIf { it > 0 } ?: width
                    startH = p.height.takeIf { it > 0 } ?: height

                    parent?.requestDisallowInterceptTouchEvent(true)
                    if (edges != 0) {
                        mode = 2
                        resizeEdges = edges
                        cancelHide()
                        invalidate()
                        return true
                    }

                    mode = 1
                    cancelHide()
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (mode == 0) return false
                    val dx = (event.rawX - startRawX).toInt()
                    val dy = (event.rawY - startRawY).toInt()
                    val rootW = binding.root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                    val rootH = binding.root.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
                    val minW = (rootW * 0.15f).toInt()
                    val maxW = (rootW * 0.90f).toInt()
                    val minH = (rootH * 0.15f).toInt()
                    val maxH = (rootH * 0.95f).toInt()

                    val p = binding.sideChatContainer.layoutParams as ConstraintLayout.LayoutParams
                    if (mode == 1) {
                        p.marginStart = (startX + dx).coerceIn(0, (rootW - p.width).coerceAtLeast(0))
                        p.topMargin = (startY + dy).coerceIn(0, (rootH - p.height).coerceAtLeast(0))
                    } else if (mode == 2) {
                        var newX = startX
                        var newY = startY
                        var newW = startW
                        var newH = startH

                        if ((resizeEdges and 1) != 0) {
                            val maxLeftW = (startX + startW).coerceAtMost(maxW).coerceAtLeast(minW)
                            val clampedW = (startW - dx).coerceIn(minW, maxLeftW)
                            newX = (startX + startW - clampedW).coerceAtLeast(0)
                            newW = clampedW
                        }
                        if ((resizeEdges and 4) != 0) {
                            val maxRightW = (rootW - newX).coerceAtMost(maxW).coerceAtLeast(minW)
                            newW = (startW + dx).coerceIn(minW, maxRightW)
                        }
                        if ((resizeEdges and 2) != 0) {
                            val maxTopH = (startY + startH).coerceAtMost(maxH).coerceAtLeast(minH)
                            val clampedH = (startH - dy).coerceIn(minH, maxTopH)
                            newY = (startY + startH - clampedH).coerceAtLeast(0)
                            newH = clampedH
                        }
                        if ((resizeEdges and 8) != 0) {
                            val maxBottomH = (rootH - newY).coerceAtMost(maxH).coerceAtLeast(minH)
                            newH = (startH + dy).coerceIn(minH, maxBottomH)
                        }

                        p.marginStart = newX
                        p.topMargin = newY
                        p.width = newW
                        p.height = newH
                    }
                    binding.sideChatContainer.layoutParams = p
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    if (mode != 0) {
                        mode = 0
                        resizeEdges = 0
                        saveBounds()
                        scheduleHide()
                        return true
                    }
                }
            }
            return false
        }
    }
}
