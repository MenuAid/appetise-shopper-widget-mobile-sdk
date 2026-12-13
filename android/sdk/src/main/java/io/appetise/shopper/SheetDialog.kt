package io.appetise.shopper

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.window.OnBackInvokedDispatcher
import android.webkit.WebView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * The native sheet: a full-height bottom sheet around the warm WebView, from platform views
 * only. The page keeps its own header; back goes to the page as a close request, and dragging the
 * grabber down closes the sheet unless the page says it can't be closed.
 */
internal class SheetDialog(
    activity: Activity,
    private val webView: WebView,
    sheetColour: Int,
    private val onBack: () -> Unit,
    private val onSwipeDismissed: () -> Unit,
) : Dialog(activity, R.style.Appetise_Sheet) {

    private lateinit var scrim: View
    private lateinit var sheet: FrameLayout
    private lateinit var cover: FrameLayout
    private var revealed = false
    private var leaving = false

    /** While a push is running the page says it can't be closed, so a drag springs back. The first `true` reveals. */
    var closable = false
        set(value) {
            field = value
            if (value) reveal()
        }

    var sheetColour: Int = sheetColour
        set(value) {
            field = value
            if (::cover.isInitialized) paint()
        }

    init {
        setOwnerActivity(activity)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setCancelable(false)

        val root = FrameLayout(context)
        // No overlapping rendering, so fading it skips an offscreen layer per frame.
        scrim = object : View(context) {
            override fun hasOverlappingRendering() = false
        }.apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
        }
        root.addView(scrim, matchParent())

        val radius = dp(12).toFloat()
        sheet = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            clipToOutline = true
        }
        (webView.parent as? ViewGroup)?.removeView(webView)
        sheet.addView(webView, matchParent().apply { topMargin = dp(HANDLE_HEIGHT) })

        cover = FrameLayout(context).apply {
            addView(ProgressBar(context), FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ))
        }
        if (revealed) cover.visibility = View.GONE
        sheet.addView(cover, matchParent())
        paint()

        val grabber = View(context).apply {
            background = GradientDrawable().apply {
                setColor(GRABBER_COLOR)
                cornerRadius = dp(3).toFloat()
            }
        }
        val handle = FrameLayout(context).apply {
            addView(grabber, FrameLayout.LayoutParams(dp(36), dp(5), Gravity.CENTER))
            setOnTouchListener(DragToClose())
        }
        sheet.addView(handle, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HANDLE_HEIGHT), Gravity.TOP))
        root.addView(sheet, matchParent())

        // Edge to edge: the sheet starts below the status bar and pads above the navigation bar and keyboard.
        // The hosted page relies on that bottom padding: on Android it adds no safe-area padding of its own.
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            (sheet.layoutParams as ViewGroup.MarginLayoutParams).topMargin = bars.top + dp(TOP_GAP)
            sheet.setPadding(bars.left, 0, bars.right, bars.bottom)
            sheet.requestLayout()
            insets
        }
        setContentView(root)

        window?.apply {
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(this, false)
        }

        // A close before this runs has started the slide out; sliding in would cancel its dismiss.
        root.post { if (!leaving) slideIn() }

        // With predictive back on (opted in, or targeting API 36 without opting out), back arrives
        // here. Otherwise, as in Expo and React Native apps, it arrives as a key: dispatchKeyEvent.
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
    }

    /** Taken before the WebView sees it, so a focused field can't swallow it. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) back()
        return true
    }

    /** The page decides what back does; once the sheet is leaving it has already let go of it. */
    private fun back() {
        if (!leaving) onBack()
    }

    private fun paint() {
        (sheet.background as GradientDrawable).setColor(sheetColour)
        cover.setBackgroundColor(sheetColour)
    }

    /** The widget has drawn: its first `closable` message arrives as the modal opens. */
    private fun reveal() {
        // Remembered, in case the page draws before this dialog has built its views.
        revealed = true
        if (::cover.isInitialized && cover.visibility != View.GONE) {
            cover.animate().alpha(0f).setDuration(150).withEndAction { cover.visibility = View.GONE }
        }
    }

    /** Slides out, then dismisses. Not animated when the activity or page is going, where a late dismiss would leak the window. */
    fun close(animated: Boolean) {
        if (leaving) return
        leaving = true
        if (animated && ::sheet.isInitialized && isShowing) {
            slideTo(sheet.height.toFloat(), OUT_MS) { dismiss() }
        } else {
            dismiss()
        }
    }

    override fun onStop() {
        super.onStop()
        (webView.parent as? ViewGroup)?.removeView(webView)
    }

    private fun slideIn() {
        sheet.translationY = sheet.height.toFloat()
        slideTo(0f, IN_MS)
    }

    private fun setOffset(y: Float) {
        sheet.translationY = y
        scrim.alpha = SCRIM_ALPHA * (1 - y / sheet.height.coerceAtLeast(1))
    }

    /** A new slide replaces the running one: `animate()` cancels it. */
    private fun slideTo(target: Float, durationMs: Long, then: () -> Unit = {}) {
        sheet.animate()
            .translationY(target)
            .setDuration(durationMs)
            .setInterpolator(EASE_OUT)
            .setUpdateListener { setOffset(sheet.translationY) }
            .withEndAction(then)
    }

    /** Uses raw screen coordinates: the handle moves with the sheet, so its own would drift. */
    private inner class DragToClose : View.OnTouchListener {
        private var startY = 0f
        private var tracker: VelocityTracker? = null

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            if (leaving) return false
            // The tracker reads the event's own coordinates, so shift them by the sheet's offset.
            val rawY = event.rawY
            val shift = sheet.translationY
            event.offsetLocation(0f, shift)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sheet.animate().cancel()
                    startY = rawY
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain().apply { addMovement(event) }
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(event)
                    val dy = (rawY - startY).coerceAtLeast(0f)
                    setOffset(if (closable) dy else dy * RESIST)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val velocity = tracker?.run { addMovement(event); computeCurrentVelocity(1000); yVelocity } ?: 0f
                    tracker?.recycle()
                    tracker = null
                    val far = sheet.translationY > sheet.height * CLOSE_FRACTION
                    val fast = velocity > dp(FLING_DP_PER_S)
                    if (event.actionMasked == MotionEvent.ACTION_UP && closable && (far || fast)) {
                        onSwipeDismissed()
                    } else {
                        slideTo(0f, IN_MS)
                    }
                }
            }
            event.offsetLocation(0f, -shift)
            return true
        }
    }

    private fun matchParent() =
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val HANDLE_HEIGHT = 20
        const val TOP_GAP = 10
        const val SCRIM_ALPHA = 0.4f
        const val RESIST = 0.15f
        const val CLOSE_FRACTION = 0.25f
        const val FLING_DP_PER_S = 1000
        const val IN_MS = 250L
        const val OUT_MS = 200L
        val GRABBER_COLOR = Color.rgb(0xC7, 0xC7, 0xCC)
        val EASE_OUT = DecelerateInterpolator()
    }
}
