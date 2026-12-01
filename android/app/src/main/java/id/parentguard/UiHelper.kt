package id.parentguard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Utilitas UI untuk:
 * - A2: Edge-to-edge & penanganan WindowInsets (systemBars + displayCutout) di semua layar
 * - A3: Pengaturan tema Terang / Gelap / Ikuti sistem (disimpan di SharedPreferences biasa)
 */
object UiHelper {
    const val PREFS_UI = "pg_ui_prefs"
    const val KEY_THEME_MODE = "theme_mode"

    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"

    fun getThemeMode(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_THEME_MODE, THEME_SYSTEM) ?: THEME_SYSTEM
        return if (raw in setOf(THEME_SYSTEM, THEME_LIGHT, THEME_DARK)) raw else THEME_SYSTEM
    }

    fun setThemeMode(context: Context, mode: String) {
        val normalized = if (mode in setOf(THEME_SYSTEM, THEME_LIGHT, THEME_DARK)) mode else THEME_SYSTEM
        context.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, normalized)
            .apply()
        AppCompatDelegate.setDefaultNightMode(toNightMode(normalized))
    }

    fun applySavedTheme(context: Context) {
        val mode = getThemeMode(context)
        AppCompatDelegate.setDefaultNightMode(toNightMode(mode))
    }

    fun toNightMode(mode: String): Int {
        return when (mode) {
            THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    }

    fun isDarkTheme(context: Context): Boolean {
        val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightFlags == Configuration.UI_MODE_NIGHT_YES
    }

    @Suppress("DEPRECATION")
    fun applyEdgeToEdgeAndInsets(activity: AppCompatActivity) {
        val window = activity.window ?: return
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val isLightBars = !isDarkTheme(activity)
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = isLightBars
        insetsController.isAppearanceLightNavigationBars = isLightBars

        val targetView: View = activity.findViewById<View>(R.id.rootContent)
            ?: activity.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)
            ?: return

        val initialLeft = (targetView.getTag(R.id.rootContent) as? IntArray)?.get(0) ?: targetView.paddingLeft
        val initialTop = (targetView.getTag(R.id.rootContent) as? IntArray)?.get(1) ?: targetView.paddingTop
        val initialRight = (targetView.getTag(R.id.rootContent) as? IntArray)?.get(2) ?: targetView.paddingRight
        val initialBottom = (targetView.getTag(R.id.rootContent) as? IntArray)?.get(3) ?: targetView.paddingBottom

        if (targetView.getTag(R.id.rootContent) == null) {
            targetView.setTag(R.id.rootContent, intArrayOf(initialLeft, initialTop, initialRight, initialBottom))
        }

        ViewCompat.setOnApplyWindowInsetsListener(targetView) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            view.setPadding(
                initialLeft + insets.left,
                initialTop + insets.top,
                initialRight + insets.right,
                initialBottom + insets.bottom
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(targetView)
    }
}
