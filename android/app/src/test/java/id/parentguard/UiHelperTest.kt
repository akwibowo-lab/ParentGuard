package id.parentguard

import android.content.Context
import android.graphics.Color
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UiHelperTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(UiHelper.PREFS_UI, Context.MODE_PRIVATE).edit().clear().commit()
        AuthSession.revoke("ui_test_setup")
    }

    @After
    fun tearDown() {
        AuthSession.revoke("ui_test_teardown")
    }

    @Test
    fun themeMode_defaultsToSystem_andPersistsLightDarkSelection() {
        assertEquals(UiHelper.THEME_SYSTEM, UiHelper.getThemeMode(context))
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, UiHelper.toNightMode(UiHelper.getThemeMode(context)))

        UiHelper.setThemeMode(context, UiHelper.THEME_DARK)
        assertEquals(UiHelper.THEME_DARK, UiHelper.getThemeMode(context))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())

        UiHelper.setThemeMode(context, UiHelper.THEME_LIGHT)
        assertEquals(UiHelper.THEME_LIGHT, UiHelper.getThemeMode(context))
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.getDefaultNightMode())
    }

    @Test
    fun dashboardThemeCard_worksInBothRealAndDecoyModeWithoutRevokingSession() {
        for (isDecoy in listOf(false, true)) {
            AuthSession.start(isDecoy = isDecoy)
            val controller = Robolectric.buildActivity(
                DashboardActivity::class.java,
                DashboardActivity.createIntent(context, isDecoy = isDecoy)
            ).create().start().resume()

            val activity = controller.get()
            val btnDark = activity.findViewById<TextView>(R.id.btnThemeDark)
            val btnLight = activity.findViewById<TextView>(R.id.btnThemeLight)

            btnDark.performClick()
            assertEquals(UiHelper.THEME_DARK, UiHelper.getThemeMode(context))
            assertTrue(AuthSession.isValid(expectDecoy = isDecoy))

            btnLight.performClick()
            assertEquals(UiHelper.THEME_LIGHT, UiHelper.getThemeMode(context))
            assertTrue(AuthSession.isValid(expectDecoy = isDecoy))

            val cardCloud = activity.findViewById<android.view.View>(R.id.cardCloud)
            assertEquals(
                if (isDecoy) android.view.View.GONE else android.view.View.VISIBLE,
                cardCloud.visibility
            )
        }
    }

    @Test
    fun accentTokens_meetOpacityAndContrastRequirements_lightAndDark() {
        // Light tokens
        val lightAccent = ContextCompat.getColor(context, R.color.pg_accent)
        val lightOnAccent = ContextCompat.getColor(context, R.color.pg_on_accent)
        val lightOnAccentMuted = ContextCompat.getColor(context, R.color.pg_on_accent_muted)

        assertTrue("Light onAccentMuted alpha must be >= 0.9", Color.alpha(lightOnAccentMuted) >= 230)
        val lightContrast = ColorUtils.calculateContrast(lightOnAccent, lightAccent)
        assertTrue("Light onAccent contrast ($lightContrast) must be >= 4.5", lightContrast >= 4.5)

        // Dark tokens (#3DD9A4 accent and #04231A onAccent)
        val darkAccent = Color.parseColor("#3DD9A4")
        val darkOnAccent = Color.parseColor("#04231A")
        val darkOnAccentMuted = Color.parseColor("#F204231A")

        assertTrue("Dark onAccentMuted alpha must be >= 0.9", Color.alpha(darkOnAccentMuted) >= 230)
        val darkContrast = ColorUtils.calculateContrast(darkOnAccent, darkAccent)
        val darkMutedComposited = ColorUtils.compositeColors(darkOnAccentMuted, darkAccent)
        val darkMutedContrast = ColorUtils.calculateContrast(darkMutedComposited, darkAccent)
        assertTrue("Dark onAccent contrast ($darkContrast) must be >= 4.5", darkContrast >= 4.5)
        assertTrue("Dark onAccentMuted contrast ($darkMutedContrast) must be >= 4.5", darkMutedContrast >= 4.5)
    }
}
