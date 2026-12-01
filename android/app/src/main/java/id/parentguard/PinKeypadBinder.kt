package id.parentguard

import android.app.Activity
import android.view.View
import android.widget.LinearLayout

/**
 * Menghubungkan keypad 3x4 dan indikator titik PIN pada layar PIN dan Setup.
 */
object PinKeypadBinder {

    private val digitButtonIds = listOf(
        R.id.key0 to '0',
        R.id.key1 to '1',
        R.id.key2 to '2',
        R.id.key3 to '3',
        R.id.key4 to '4',
        R.id.key5 to '5',
        R.id.key6 to '6',
        R.id.key7 to '7',
        R.id.key8 to '8',
        R.id.key9 to '9'
    )

    fun bind(
        activity: Activity,
        onDigit: (Char) -> Unit,
        onBackspace: () -> Unit,
        onSubmit: () -> Unit
    ) {
        for ((viewId, digit) in digitButtonIds) {
            activity.findViewById<View>(viewId).setOnClickListener {
                onDigit(digit)
            }
        }
        activity.findViewById<View>(R.id.keyBackspace).setOnClickListener {
            onBackspace()
        }
        activity.findViewById<View>(R.id.keySubmit).setOnClickListener {
            onSubmit()
        }
    }

    fun setKeypadEnabled(activity: Activity, enabled: Boolean) {
        val container = activity.findViewById<View>(R.id.keypadContainer)
        container.alpha = if (enabled) 1.0f else 0.35f
        for ((viewId, _) in digitButtonIds) {
            activity.findViewById<View>(viewId).isEnabled = enabled
        }
        activity.findViewById<View>(R.id.keyBackspace).isEnabled = enabled
        activity.findViewById<View>(R.id.keySubmit).isEnabled = enabled
    }

    fun renderDots(container: LinearLayout, totalDots: Int, filledDots: Int) {
        val density = container.resources.displayMetrics.density
        val dotSize = (14 * density).toInt()
        val gap = (12 * density).toInt()

        if (container.childCount != totalDots) {
            container.removeAllViews()
            for (i in 0 until totalDots) {
                val dot = View(container.context).apply {
                    layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                        if (i > 0) marginStart = gap
                    }
                }
                container.addView(dot)
            }
        }

        for (i in 0 until totalDots) {
            val dot = container.getChildAt(i)
            dot.setBackgroundResource(
                if (i < filledDots) R.drawable.bg_pin_dot_filled else R.drawable.bg_pin_dot_empty
            )
        }
    }
}
