package `is`.xyz.mpv

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

/**
 * Appearance options for the liquid glass user interface.
 *
 * Everything is stored in the app's own SharedPreferences, so no ViewModel or database is
 * involved and the settings screen can flip a switch while the launcher re-reads them in
 * onResume(). Two independent knobs are exposed:
 *
 * * [isLiquidStyle]  – translucent glass ("Liquid") vs. opaque panels ("Simple")
 * * [reduceTransparency] – accessibility helper; forces opaque panes at higher contrast
 *
 * A surface that should look translucent asks [surfaceDrawable] for its background, so callers
 * never hardcode a glass colour and the "Simple" / reduced-transparency modes stay in sync.
 */
object GlassAppearance {
    const val STYLE_LIQUID = "liquid"
    const val STYLE_SIMPLE = "simple"

    private const val KEY_STYLE = "glass_style"
    private const val KEY_REDUCE_TRANSPARENCY = "reduce_transparency"
    private const val KEY_GLASS_THEME = "glass_theme"

    /** true when the user chose the translucent "liquid" look. */
    fun isLiquidStyle(context: Context): Boolean =
        prefs(context).getString(KEY_STYLE, STYLE_LIQUID) != STYLE_SIMPLE

    /** true when the user asked for less transparency (accessibility / battery). */
    fun reduceTransparency(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REDUCE_TRANSPARENCY, false)

    /** true when the glass look is enabled at all for the launcher screen. */
    fun isGlassEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GLASS_THEME, true)

    /** True when translucent surfaces may be drawn. */
    fun useTranslucency(context: Context): Boolean =
        isLiquidStyle(context) && !reduceTransparency(context)

    /**
     * Resolves the background drawable a glass surface should use.
     *
     * @param round true for pills/circles, false for rounded rectangles
     */
    @DrawableRes
    fun surfaceDrawable(context: Context, round: Boolean = false): Int {
        if (!isGlassEnabled(context) || !useTranslucency(context))
            return R.drawable.lg_glass_opaque
        return if (round) R.drawable.lg_glass_surface_round else R.drawable.lg_glass_surface
    }

    /** Secondary (caption) colour for glass screens. */
    fun secondaryTintFor(context: Context): Int =
        ContextCompat.getColor(context, R.color.lg_text_secondary)

    /** Status bar icon appearance: light icons on the dark mesh, dark icons on the light one. */
    fun isSystemInDarkMode(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

    /**
     * Applies the current glass style to a window: transparent system bars and the matching
     * status/navigation bar icon colour.
     */
    fun applyToWindow(activity: Activity) {
        val dark = isSystemInDarkMode(activity)
        val controller = androidx.core.view.WindowCompat.getInsetsController(
            activity.window, activity.window.decorView
        )
        controller.isAppearanceLightStatusBars = !dark
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            controller.isAppearanceLightNavigationBars = !dark
    }

    /**
     * Registers [listener] to run whenever one of the glass preference keys changes.
     * The returned handle has to be kept alive by the caller (SharedPreferences only holds a
     * weak reference), so screens store it in a field and unregister it in onDestroy.
     */
    fun registerOnChange(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
    ) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterOnChange(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
    ) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }

    /**
     * Draws a glass background behind [view] according to the current preferences.
     * Used by screens whose rows and lists are created programmatically.
     */
    fun applyGlassBackground(view: View, round: Boolean = false) {
        val context = view.context
        val glassy = isGlassEnabled(context) && useTranslucency(context)
        view.setBackgroundResource(
            when {
                !glassy -> R.drawable.lg_mesh_flat
                round -> R.drawable.lg_glass_surface_round
                else -> R.drawable.lg_glass_surface
            }
        )
    }

    private fun prefs(context: Context) = Compat.getDefaultSharedPreferences(context)
}
