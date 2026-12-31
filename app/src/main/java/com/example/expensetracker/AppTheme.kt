package com.example.expensetracker

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import kotlin.math.roundToInt

internal data class AppThemePalette(
    val id: String,
    val name: String,
    val primary: Int,
    val primaryMid: Int,
    val primaryLight: Int,
    val primaryBorder: Int,
    val primaryOnDarkMuted: Int,
    val primaryOnDarkSubtle: Int,
    val sharedBar: Int,
    val canvas: Int,
    val surfaceMuted: Int,
    val line: Int,
    val ink: Int,
    val muted: Int,
    val subtle: Int,
    val surface: Int = Color.WHITE,
    val isDark: Boolean = false,
    val dangerText: Int = Color.rgb(176, 49, 57),
    val dangerBg: Int = Color.rgb(253, 242, 242),
    val dangerBorder: Int = Color.rgb(240, 208, 210),
    val amberText: Int = Color.rgb(156, 98, 22),
    val amberBg: Int = Color.rgb(252, 243, 224),
    val amberBorder: Int = Color.rgb(239, 217, 173),
    val tagText: Int = Color.rgb(138, 90, 43),
    val tagBg: Int = Color.rgb(244, 236, 226),
    val primaryText: Int = primary
) {
    val signature: String
        get() = "$id:$primary:$isDark"
}

internal object AppTheme {
    private const val PREFS_NAME = "expense_tracker_prefs"
    private const val KEY_THEME_ID = "app_theme_id"
    private const val KEY_CUSTOM_HUE = "app_theme_custom_hue"
    private const val KEY_DARK_MODE = "app_theme_dark_mode"
    private const val CUSTOM_ID = "custom"
    private const val ICON_CHECK = "M5,13L9.5,17.5L19,7"
    private const val ICON_PALETTE = "M12,3A9,9 0 0,0 12,21A2,2 0 0,0 14,19C14,18.2 13.7,17.5 13.3,17C13,16.6 13.3,16 13.8,16H16A5,5 0 0,0 21,11C21,6.5 17,3 12,3ZM7.5,11A1,1 0 1,1 7.51,11M10,7.5A1,1 0 1,1 10.01,7.5M14.5,7.5A1,1 0 1,1 14.51,7.5M17,11A1,1 0 1,1 17.01,11"

    val presets: List<AppThemePalette> = listOf(
        AppThemePalette(
            id = "forest",
            name = "Forest",
            primary = Color.rgb(30, 77, 59),
            primaryMid = Color.rgb(44, 106, 82),
            primaryLight = Color.rgb(226, 239, 232),
            primaryBorder = Color.rgb(203, 224, 211),
            primaryOnDarkMuted = Color.rgb(189, 217, 199),
            primaryOnDarkSubtle = Color.rgb(206, 229, 214),
            sharedBar = Color.rgb(145, 204, 174),
            canvas = Color.rgb(244, 247, 245),
            surfaceMuted = Color.rgb(235, 241, 237),
            line = Color.rgb(222, 230, 225),
            ink = Color.rgb(24, 38, 34),
            muted = Color.rgb(99, 117, 110),
            subtle = Color.rgb(138, 154, 148)
        ),
        AppThemePalette(
            id = "ocean",
            name = "Ocean",
            primary = Color.rgb(23, 77, 99),
            primaryMid = Color.rgb(38, 112, 138),
            primaryLight = Color.rgb(225, 238, 244),
            primaryBorder = Color.rgb(198, 220, 230),
            primaryOnDarkMuted = Color.rgb(187, 217, 228),
            primaryOnDarkSubtle = Color.rgb(205, 229, 238),
            sharedBar = Color.rgb(143, 201, 222),
            canvas = Color.rgb(243, 247, 249),
            surfaceMuted = Color.rgb(233, 240, 244),
            line = Color.rgb(218, 228, 234),
            ink = Color.rgb(22, 36, 43),
            muted = Color.rgb(95, 113, 122),
            subtle = Color.rgb(136, 152, 160)
        ),
        AppThemePalette(
            id = "indigo",
            name = "Indigo",
            primary = Color.rgb(44, 62, 110),
            primaryMid = Color.rgb(66, 88, 148),
            primaryLight = Color.rgb(230, 234, 245),
            primaryBorder = Color.rgb(204, 212, 232),
            primaryOnDarkMuted = Color.rgb(195, 205, 232),
            primaryOnDarkSubtle = Color.rgb(212, 220, 240),
            sharedBar = Color.rgb(162, 178, 224),
            canvas = Color.rgb(244, 245, 249),
            surfaceMuted = Color.rgb(234, 236, 244),
            line = Color.rgb(221, 225, 235),
            ink = Color.rgb(26, 30, 44),
            muted = Color.rgb(100, 107, 126),
            subtle = Color.rgb(140, 146, 164)
        ),
        AppThemePalette(
            id = "plum",
            name = "Plum",
            primary = Color.rgb(91, 45, 78),
            primaryMid = Color.rgb(125, 68, 107),
            primaryLight = Color.rgb(242, 231, 239),
            primaryBorder = Color.rgb(225, 204, 219),
            primaryOnDarkMuted = Color.rgb(226, 198, 217),
            primaryOnDarkSubtle = Color.rgb(237, 216, 230),
            sharedBar = Color.rgb(214, 161, 196),
            canvas = Color.rgb(248, 244, 246),
            surfaceMuted = Color.rgb(240, 234, 238),
            line = Color.rgb(230, 220, 227),
            ink = Color.rgb(42, 26, 37),
            muted = Color.rgb(120, 99, 113),
            subtle = Color.rgb(158, 138, 151)
        ),
        AppThemePalette(
            id = "terracotta",
            name = "Terracotta",
            primary = Color.rgb(135, 65, 38),
            primaryMid = Color.rgb(173, 92, 58),
            primaryLight = Color.rgb(247, 234, 227),
            primaryBorder = Color.rgb(232, 209, 197),
            primaryOnDarkMuted = Color.rgb(236, 208, 195),
            primaryOnDarkSubtle = Color.rgb(244, 224, 214),
            sharedBar = Color.rgb(232, 174, 146),
            canvas = Color.rgb(249, 245, 242),
            surfaceMuted = Color.rgb(242, 236, 232),
            line = Color.rgb(233, 223, 217),
            ink = Color.rgb(43, 30, 24),
            muted = Color.rgb(122, 103, 95),
            subtle = Color.rgb(160, 142, 134)
        ),
        AppThemePalette(
            id = "charcoal",
            name = "Charcoal",
            primary = Color.rgb(37, 45, 48),
            primaryMid = Color.rgb(60, 71, 76),
            primaryLight = Color.rgb(229, 232, 234),
            primaryBorder = Color.rgb(206, 211, 214),
            primaryOnDarkMuted = Color.rgb(196, 203, 206),
            primaryOnDarkSubtle = Color.rgb(214, 220, 222),
            sharedBar = Color.rgb(166, 178, 184),
            canvas = Color.rgb(245, 246, 246),
            surfaceMuted = Color.rgb(235, 237, 238),
            line = Color.rgb(223, 226, 228),
            ink = Color.rgb(26, 31, 33),
            muted = Color.rgb(101, 110, 114),
            subtle = Color.rgb(142, 150, 153)
        )
    )

    @Volatile
    private var cached: AppThemePalette = presets.first()

    @Volatile
    private var loaded: Boolean = false

    val current: AppThemePalette
        get() = cached

    fun load(context: Context): AppThemePalette {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedId = prefs.getString(KEY_THEME_ID, "forest") ?: "forest"
        val isDark = prefs.getBoolean(KEY_DARK_MODE, false)
        val base = if (savedId == CUSTOM_ID) {
            val hue = prefs.getFloat(KEY_CUSTOM_HUE, 156f).coerceIn(0f, 360f)
            buildCustomPalette(hue)
        } else {
            presets.firstOrNull { it.id == savedId } ?: presets.first()
        }
        val palette = if (isDark) applyDarkMode(base) else base
        val desiredNightMode = if (isDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        if (AppCompatDelegate.getDefaultNightMode() != desiredNightMode) {
            AppCompatDelegate.setDefaultNightMode(desiredNightMode)
        }
        cached = palette
        loaded = true
        return palette
    }

    fun palette(context: Context): AppThemePalette = if (loaded) cached else load(context)

    fun savedCustomHue(context: Context): Float {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_CUSTOM_HUE, 156f).coerceIn(0f, 360f)
    }

    fun isDarkMode(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_DARK_MODE, false)
    }

    fun saveSelection(context: Context, id: String, hue: Float, darkMode: Boolean): AppThemePalette {
        val clamped = hue.coerceIn(0f, 360f)
        val isCustom = id == CUSTOM_ID
        val base = if (isCustom) {
            buildCustomPalette(clamped)
        } else {
            presets.firstOrNull { it.id == id } ?: presets.first()
        }
        val chosen = if (darkMode) applyDarkMode(base) else base
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_THEME_ID, if (isCustom) CUSTOM_ID else base.id)
            if (isCustom) putFloat(KEY_CUSTOM_HUE, clamped)
            putBoolean(KEY_DARK_MODE, darkMode)
        }
        val desiredNightMode = if (darkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        if (AppCompatDelegate.getDefaultNightMode() != desiredNightMode) {
            AppCompatDelegate.setDefaultNightMode(desiredNightMode)
        }
        cached = chosen
        loaded = true
        return chosen
    }

    fun savePreset(context: Context, id: String): AppThemePalette =
        saveSelection(context, id, savedCustomHue(context), isDarkMode(context))

    fun saveCustomHue(context: Context, hue: Float): AppThemePalette =
        saveSelection(context, CUSTOM_ID, hue, isDarkMode(context))

    fun applyDarkMode(base: AppThemePalette): AppThemePalette {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(base.primary, hsl)
        val h = hsl[0]
        val satScale = hsl[1].coerceAtLeast(0.08f)
        val accentSat = (satScale * 1.05f).coerceIn(0.10f, 0.44f)
        val primary = ColorUtils.HSLToColor(floatArrayOf(h, accentSat, 0.36f))
        val primaryMid = ColorUtils.HSLToColor(floatArrayOf(h, (accentSat * 0.92f).coerceIn(0.08f, 0.40f), 0.27f))
        val primaryLight = ColorUtils.HSLToColor(floatArrayOf(h, (accentSat * 0.78f).coerceIn(0.08f, 0.32f), 0.20f))
        val primaryBorder = ColorUtils.HSLToColor(floatArrayOf(h, (accentSat * 0.90f).coerceIn(0.14f, 0.42f), 0.44f))
        val primaryText = ColorUtils.HSLToColor(floatArrayOf(h, (accentSat * 1.15f).coerceIn(0.16f, 0.56f), 0.77f))
        val primaryOnDarkMuted = ColorUtils.HSLToColor(floatArrayOf(h, 0.22f, 0.80f))
        val primaryOnDarkSubtle = ColorUtils.HSLToColor(floatArrayOf(h, 0.24f, 0.86f))
        val sharedBar = ColorUtils.HSLToColor(floatArrayOf(h, 0.36f, 0.66f))
        val bgSat = (satScale * 0.35f).coerceIn(0.05f, 0.14f)
        val canvas = ColorUtils.HSLToColor(floatArrayOf(h, bgSat, 0.08f))
        val surface = ColorUtils.HSLToColor(floatArrayOf(h, bgSat, 0.13f))
        val surfaceMuted = ColorUtils.HSLToColor(floatArrayOf(h, bgSat, 0.18f))
        val line = ColorUtils.HSLToColor(floatArrayOf(h, bgSat, 0.23f))
        return base.copy(
            primary = primary,
            primaryMid = primaryMid,
            primaryLight = primaryLight,
            primaryBorder = primaryBorder,
            primaryText = primaryText,
            primaryOnDarkMuted = primaryOnDarkMuted,
            primaryOnDarkSubtle = primaryOnDarkSubtle,
            sharedBar = sharedBar,
            canvas = canvas,
            surface = surface,
            surfaceMuted = surfaceMuted,
            line = line,
            ink = Color.rgb(236, 240, 238),
            muted = Color.rgb(166, 176, 172),
            subtle = Color.rgb(122, 134, 129),
            isDark = true,
            dangerText = Color.rgb(242, 139, 145),
            dangerBg = Color.rgb(56, 27, 31),
            dangerBorder = Color.rgb(96, 44, 51),
            amberText = Color.rgb(240, 192, 118),
            amberBg = Color.rgb(52, 40, 21),
            amberBorder = Color.rgb(90, 68, 34),
            tagText = Color.rgb(228, 184, 138),
            tagBg = Color.rgb(48, 39, 29)
        )
    }

    fun buildCustomPalette(hue: Float): AppThemePalette {
        val h = ((hue % 360f) + 360f) % 360f
        // Keep saturation moderate and lightness deep enough for crisp white foreground contrast.
        val primary = ColorUtils.HSLToColor(floatArrayOf(h, 0.44f, 0.23f))
        val primaryMid = ColorUtils.HSLToColor(floatArrayOf(h, 0.40f, 0.32f))
        val primaryLight = ColorUtils.HSLToColor(floatArrayOf(h, 0.26f, 0.91f))
        val primaryBorder = ColorUtils.HSLToColor(floatArrayOf(h, 0.22f, 0.83f))
        val primaryOnDarkMuted = ColorUtils.HSLToColor(floatArrayOf(h, 0.26f, 0.80f))
        val primaryOnDarkSubtle = ColorUtils.HSLToColor(floatArrayOf(h, 0.28f, 0.86f))
        val sharedBar = ColorUtils.HSLToColor(floatArrayOf(h, 0.36f, 0.70f))
        val canvas = ColorUtils.HSLToColor(floatArrayOf(h, 0.16f, 0.96f))
        val surfaceMuted = ColorUtils.HSLToColor(floatArrayOf(h, 0.14f, 0.92f))
        val line = ColorUtils.HSLToColor(floatArrayOf(h, 0.12f, 0.88f))
        val ink = ColorUtils.HSLToColor(floatArrayOf(h, 0.20f, 0.13f))
        val muted = ColorUtils.HSLToColor(floatArrayOf(h, 0.09f, 0.42f))
        val subtle = ColorUtils.HSLToColor(floatArrayOf(h, 0.07f, 0.57f))
        return AppThemePalette(
            id = CUSTOM_ID,
            name = "Custom",
            primary = primary,
            primaryMid = primaryMid,
            primaryLight = primaryLight,
            primaryBorder = primaryBorder,
            primaryOnDarkMuted = primaryOnDarkMuted,
            primaryOnDarkSubtle = primaryOnDarkSubtle,
            sharedBar = sharedBar,
            canvas = canvas,
            surfaceMuted = surfaceMuted,
            line = line,
            ink = ink,
            muted = muted,
            subtle = subtle,
            surface = Color.WHITE,
            isDark = false
        )
    }

    @Suppress("DEPRECATION")
    fun applySystemBars(activity: Activity, palette: AppThemePalette = load(activity)) {
        activity.window.statusBarColor = palette.canvas
        activity.window.navigationBarColor = palette.canvas
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !palette.isDark
            isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    /** If theme changed while this activity was paused, recreate cleanly to re-skin all views. */
    fun syncOrRecreate(activity: Activity, appliedSignature: String): Boolean {
        val latest = load(activity)
        if (appliedSignature != latest.signature) {
            activity.recreate()
            return true
        }
        return false
    }

    fun showPickerDialog(activity: Activity, onApplied: (AppThemePalette) -> Unit) {
        val dp = { value: Int -> (value * activity.resources.displayMetrics.density).toInt() }
        val active = load(activity)
        var selectedId = active.id
        var selectedHue = savedCustomHue(activity)
        var selectedDark = active.isDark
        var previewPalette = active

        fun rounded(color: Int, radiusDp: Int, stroke: Int? = null, strokePx: Int = dp(1)) =
            GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(radiusDp).toFloat()
                stroke?.let { setStroke(strokePx, it) }
            }

        fun makeText(value: String, size: Float, color: Int, bold: Boolean = false) =
            TextView(activity).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(typeface, Typeface.BOLD)
            }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(8))
        }

        // Dialog header
        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerIcon = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(9), dp(9), dp(9), dp(9))
        }
        headerRow.addView(headerIcon, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            marginEnd = dp(12)
        })
        val headerText = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val titleText = makeText("Theme", 19f, active.ink, true)
        val subtitleText = makeText("Choose appearance and color across the app.", 12.5f, active.muted)
        headerText.addView(titleText)
        headerText.addView(subtitleText)
        headerRow.addView(headerText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(headerRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) })

        // Live preview mini-card
        val previewShell = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val previewHero = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val previewHeroLeft = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val previewEyebrow = makeText("THIS MONTH", 9.5f, Color.WHITE, true).apply {
            letterSpacing = 0.08f
        }
        val previewAmount = makeText("₹12,480", 19f, Color.WHITE, true)
        previewHeroLeft.addView(previewEyebrow)
        previewHeroLeft.addView(previewAmount)
        previewHero.addView(previewHeroLeft, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val previewPill = makeText("Forest", 10.5f, Color.WHITE, true).apply {
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        previewHero.addView(previewPill)
        previewShell.addView(previewHero)

        val previewRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(9))
        }
        val previewBadge = makeText("GT", 11.5f, active.primary, true).apply {
            gravity = Gravity.CENTER
        }
        previewRow.addView(previewBadge, LinearLayout.LayoutParams(dp(30), dp(30)).apply {
            marginEnd = dp(10)
        })
        val previewRowTitle = makeText("Goa Trip", 12.5f, active.ink, true)
        previewRow.addView(previewRowTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val previewRowAmount = makeText("₹4,200", 12f, active.ink, true)
        previewRow.addView(previewRowAmount)
        previewShell.addView(previewRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        root.addView(previewShell, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) })

        // Appearance (Light / Dark) toggle
        val appearanceLabel = makeText("APPEARANCE", 10f, active.muted, true).apply {
            letterSpacing = 0.08f
        }
        root.addView(appearanceLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        val appearanceRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val lightModeBtn = makeText("Light", 13f, active.ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9))
            isClickable = true
            isFocusable = true
        }
        val darkModeBtn = makeText("Dark", 13f, active.ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9))
            isClickable = true
            isFocusable = true
        }
        appearanceRow.addView(lightModeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        appearanceRow.addView(darkModeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(appearanceRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) })

        // Presets label
        val presetsLabel = makeText("PRESETS", 10f, active.muted, true).apply {
            letterSpacing = 0.08f
        }
        root.addView(presetsLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        // 2 rows x 3 preset swatches
        val swatchViews = linkedMapOf<String, Triple<LinearLayout, ImageView, TextView>>()
        val customTitleLabel = makeText("CUSTOM COLOR", 10f, active.muted, true).apply {
            letterSpacing = 0.08f
        }
        val customBadge = makeText("Custom", 10.5f, active.primary, true).apply {
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        val customHueSeek = SeekBar(activity)
        var dialogRef: AlertDialog? = null

        fun refreshPreview() {
            val basePalette = if (selectedId == CUSTOM_ID) {
                buildCustomPalette(selectedHue)
            } else {
                presets.firstOrNull { it.id == selectedId } ?: presets.first()
            }
            previewPalette = if (selectedDark) applyDarkMode(basePalette) else basePalette
            dialogRef?.window?.setBackgroundDrawable(rounded(previewPalette.surface, 24))
            headerIcon.setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_PALETTE, previewPalette.primary))
            headerIcon.background = rounded(previewPalette.primaryLight, 12)
            titleText.setTextColor(previewPalette.ink)
            subtitleText.setTextColor(previewPalette.muted)
            appearanceLabel.setTextColor(previewPalette.muted)
            presetsLabel.setTextColor(previewPalette.muted)
            customTitleLabel.setTextColor(previewPalette.muted)

            lightModeBtn.background = if (!selectedDark) {
                rounded(previewPalette.primary, 11)
            } else {
                rounded(previewPalette.canvas, 11, previewPalette.line)
            }
            lightModeBtn.setTextColor(if (!selectedDark) Color.WHITE else previewPalette.ink)
            darkModeBtn.background = if (selectedDark) {
                rounded(previewPalette.primary, 11)
            } else {
                rounded(previewPalette.canvas, 11, previewPalette.line)
            }
            darkModeBtn.setTextColor(if (selectedDark) Color.WHITE else previewPalette.ink)

            previewShell.background = rounded(previewPalette.canvas, 16, previewPalette.line)
            previewHero.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(previewPalette.primary, previewPalette.primaryMid)
            ).apply { cornerRadius = dp(12).toFloat() }
            previewEyebrow.setTextColor(previewPalette.primaryOnDarkMuted)
            previewPill.text = previewPalette.name
            previewPill.background = rounded(if (selectedDark) previewPalette.surface else Color.WHITE, 12)
            previewPill.setTextColor(if (selectedDark) previewPalette.ink else previewPalette.primary)
            previewRow.background = rounded(previewPalette.surface, 11, previewPalette.line)
            previewBadge.background = rounded(previewPalette.primaryLight, 9)
            previewBadge.setTextColor(if (selectedDark) previewPalette.ink else previewPalette.primary)
            previewRowTitle.setTextColor(previewPalette.ink)
            previewRowAmount.setTextColor(previewPalette.ink)

            swatchViews.forEach { (id, views) ->
                val isSelected = id == selectedId
                val (tile, check, label) = views
                val basePreset = presets.first { it.id == id }
                val preset = if (selectedDark) applyDarkMode(basePreset) else basePreset
                tile.background = if (isSelected) {
                    rounded(preset.primaryLight, 14, preset.primary, dp(2))
                } else {
                    rounded(previewPalette.surface, 14, previewPalette.line, dp(1))
                }
                check.visibility = if (isSelected) View.VISIBLE else View.GONE
                label.setTextColor(if (isSelected && !selectedDark) preset.primary else previewPalette.ink)
                label.typeface = if (isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }

            val isCustom = selectedId == CUSTOM_ID
            customBadge.visibility = if (isCustom) View.VISIBLE else View.INVISIBLE
            customBadge.setTextColor(if (selectedDark) previewPalette.ink else previewPalette.primary)
            customBadge.background = rounded(previewPalette.primaryLight, 10)
            customHueSeek.thumbTintList = ColorStateList.valueOf(
                if (isCustom) previewPalette.primary else previewPalette.muted
            )
            dialogRef?.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(previewPalette.muted)
            dialogRef?.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(
                if (selectedDark) previewPalette.ink else previewPalette.primary
            )
        }

        lightModeBtn.setOnClickListener {
            if (selectedDark) {
                selectedDark = false
                refreshPreview()
            }
        }
        darkModeBtn.setOnClickListener {
            if (!selectedDark) {
                selectedDark = true
                refreshPreview()
            }
        }

        presets.chunked(3).forEachIndexed { rowIndex, rowItems ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            rowItems.forEachIndexed { colIndex, preset ->
                val tile = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(10), dp(8), dp(9))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        selectedId = preset.id
                        refreshPreview()
                    }
                }
                val swatchFrame = FrameLayout(activity)
                val circle = View(activity).apply {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(preset.primary, preset.primaryMid)
                    ).apply { shape = GradientDrawable.OVAL }
                }
                val check = ImageView(activity).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHECK, Color.WHITE))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    visibility = View.GONE
                }
                swatchFrame.addView(circle, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ))
                swatchFrame.addView(check, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ))
                tile.addView(swatchFrame, LinearLayout.LayoutParams(dp(34), dp(34)))
                val nameText = makeText(preset.name, 11.5f, active.ink).apply {
                    setPadding(0, dp(6), 0, 0)
                    maxLines = 1
                }
                tile.addView(nameText)
                swatchViews[preset.id] = Triple(tile, check, nameText)

                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (colIndex < rowItems.lastIndex) marginEnd = dp(8)
                }
                row.addView(tile, lp)
            }
            root.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = if (rowIndex == 0) dp(8) else dp(16)
            })
        }

        // Custom hue slider section
        val customHeader = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        customHeader.addView(customTitleLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        customHeader.addView(customBadge)
        root.addView(customHeader, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        val hueColors = IntArray(13) { i ->
            ColorUtils.HSLToColor(floatArrayOf(i * 30f, 0.48f, 0.34f))
        }
        val hueBarDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, hueColors).apply {
            cornerRadius = dp(8).toFloat()
        }
        val seekContainer = FrameLayout(activity).apply {
            setPadding(0, dp(2), 0, dp(2))
        }
        val trackView = View(activity).apply {
            background = hueBarDrawable
        }
        seekContainer.addView(trackView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(14),
            Gravity.CENTER_VERTICAL
        ).apply {
            leftMargin = dp(8)
            rightMargin = dp(8)
        })
        customHueSeek.apply {
            max = 360
            progress = selectedHue.roundToInt().coerceIn(0, 360)
            progressDrawable = transparentDrawable()
            splitTrack = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        selectedId = CUSTOM_ID
                        selectedHue = progress.toFloat()
                        refreshPreview()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    if (selectedId != CUSTOM_ID) {
                        selectedId = CUSTOM_ID
                        refreshPreview()
                    }
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        seekContainer.addView(customHueSeek, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(32),
            Gravity.CENTER_VERTICAL
        ))
        root.addView(seekContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        refreshPreview()

        val dialog = AlertDialog.Builder(activity)
            .setView(root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply", null)
            .create()
        dialogRef = dialog

        dialog.window?.setBackgroundDrawable(rounded(previewPalette.surface, 24))
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(previewPalette.muted)
            val applyBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            applyBtn?.setTextColor(if (previewPalette.isDark) previewPalette.ink else previewPalette.primary)
            applyBtn?.typeface = Typeface.DEFAULT_BOLD
            applyBtn?.setOnClickListener {
                val applied = saveSelection(activity, selectedId, selectedHue, selectedDark)
                dialog.dismiss()
                if (applied.signature != active.signature) {
                    onApplied(applied)
                }
            }
        }
        dialog.show()
    }

    private fun transparentDrawable(): Drawable = object : Drawable() {
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSPARENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSPARENT
    }
}
