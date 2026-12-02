package dev.xacnio.kciktv.mobile.ui.theme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.card.MaterialCardView
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences

data class UiThemePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val bgTop: Int,
    val bgBottom: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val navBg: Int,
    val border: Int,
    val chatBg: Int,
    val defaultAccent: Int
)

data class AccentOption(
    val name: String,
    val color: Int
)

data class HomeLayoutOption(val id: String, val title: String, val subtitle: String, val icon: String)

object ModernUiThemeEngine {

    val THEME_PRESETS = listOf(
        UiThemePreset(
            id = "cyber_glass",
            title = "Cyber Glass",
            subtitle = "Azul espacial con tarjetas cristal y brillo neón",
            bgTop = Color.parseColor("#0A1020"),
            bgBottom = Color.parseColor("#0E172E"),
            surface = Color.parseColor("#141F3A"),
            surfaceElevated = Color.parseColor("#1B2A4D"),
            navBg = Color.parseColor("#E6111B33"),
            border = Color.parseColor("#3360A5FA"),
            chatBg = Color.parseColor("#0D1528"),
            defaultAccent = Color.parseColor("#53FC18")
        ),
        UiThemePreset(
            id = "midnight_aurora",
            title = "Midnight Aurora",
            subtitle = "Índigo profundo con reflejos violeta",
            bgTop = Color.parseColor("#0E091E"),
            bgBottom = Color.parseColor("#1B1038"),
            surface = Color.parseColor("#211442"),
            surfaceElevated = Color.parseColor("#2C1B57"),
            navBg = Color.parseColor("#E6180E30"),
            border = Color.parseColor("#40A855F7"),
            chatBg = Color.parseColor("#120B26"),
            defaultAccent = Color.parseColor("#A855F7")
        ),
        UiThemePreset(
            id = "crimson_studio",
            title = "Crimson Studio",
            subtitle = "Grafito vino oscuro con contraste cálido",
            bgTop = Color.parseColor("#16090E"),
            bgBottom = Color.parseColor("#261019"),
            surface = Color.parseColor("#2B141E"),
            surfaceElevated = Color.parseColor("#3A1B29"),
            navBg = Color.parseColor("#E6210E17"),
            border = Color.parseColor("#40F43F5E"),
            chatBg = Color.parseColor("#1A0B11"),
            defaultAccent = Color.parseColor("#FF2E54")
        ),
        UiThemePreset(
            id = "obsidian_gold",
            title = "Obsidian Gold",
            subtitle = "Obsidiana cálida estilo lujo con acento dorado",
            bgTop = Color.parseColor("#11100C"),
            bgBottom = Color.parseColor("#1E1B13"),
            surface = Color.parseColor("#242016"),
            surfaceElevated = Color.parseColor("#302B1E"),
            navBg = Color.parseColor("#E61A1710"),
            border = Color.parseColor("#40F59E0B"),
            chatBg = Color.parseColor("#14120D"),
            defaultAccent = Color.parseColor("#F59E0B")
        ),
        UiThemePreset(
            id = "amoled_pro",
            title = "AMOLED Pro",
            subtitle = "Negro puro con tarjetas elevadas y bordes definidos",
            bgTop = Color.parseColor("#000000"),
            bgBottom = Color.parseColor("#080A0F"),
            surface = Color.parseColor("#12151D"),
            surfaceElevated = Color.parseColor("#1A1E29"),
            navBg = Color.parseColor("#EB0D1017"),
            border = Color.parseColor("#33FFFFFF"),
            chatBg = Color.parseColor("#050608"),
            defaultAccent = Color.parseColor("#00F2FF")
        )
    )

    val ACCENT_OPTIONS = listOf(
        AccentOption("Kick Neon", Color.parseColor("#53FC18")),
        AccentOption("Cyber Cyan", Color.parseColor("#00F2FF")),
        AccentOption("Electric Violet", Color.parseColor("#A855F7")),
        AccentOption("Sunset Coral", Color.parseColor("#FF5E3A")),
        AccentOption("Royal Gold", Color.parseColor("#F59E0B")),
        AccentOption("Crimson Ruby", Color.parseColor("#FF2E54")),
        AccentOption("Ocean Blue", Color.parseColor("#3B82F6")),
        AccentOption("Neon Pink", Color.parseColor("#EC4899"))
    )

    fun getPreset(prefs: AppPreferences): UiThemePreset {
        return THEME_PRESETS.firstOrNull { it.id == prefs.uiThemePreset } ?: THEME_PRESETS.first()
    }

    fun getCornerRadiusPx(context: Context, prefs: AppPreferences): Float {
        val dp = when (prefs.uiCornerRadius) {
            "sharp" -> 10f
            "soft" -> 16f
            else -> 22f
        }
        return dp * context.resources.displayMetrics.density
    }

    fun createAppBackgroundDrawable(prefs: AppPreferences): GradientDrawable {
        val preset = getPreset(prefs)
        val topColor = if (prefs.uiHeaderGlow) {
            ColorUtils.blendARGB(preset.bgTop, prefs.themeColor, 0.08f)
        } else {
            preset.bgTop
        }
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(topColor, preset.bgBottom, preset.bgTop)
        )
    }

    fun createHeaderDrawable(prefs: AppPreferences): GradientDrawable {
        val preset = getPreset(prefs)
        val accent = prefs.themeColor
        val start = if (prefs.uiHeaderGlow) {
            ColorUtils.blendARGB(preset.bgTop, accent, 0.16f)
        } else {
            preset.bgTop
        }
        val end = ColorUtils.blendARGB(preset.surface, preset.bgTop, 0.45f)
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(start, end)
        )
    }

    fun createBottomSheetDrawable(context: Context, prefs: AppPreferences): GradientDrawable {
        val preset = getPreset(prefs)
        val radius = (getCornerRadiusPx(context, prefs) + 4f * context.resources.displayMetrics.density)
        val strokeColor = if (prefs.uiCardStyle == "neon_border") {
            ColorUtils.setAlphaComponent(prefs.themeColor, 140)
        } else {
            preset.border
        }
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(preset.surfaceElevated, preset.surface)
        ).apply {
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            setStroke((1.2f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1), strokeColor)
        }
    }

    fun createCardDrawable(context: Context, prefs: AppPreferences, elevated: Boolean = false): GradientDrawable {
        val preset = getPreset(prefs)
        val density = context.resources.displayMetrics.density
        val radius = getCornerRadiusPx(context, prefs)
        val bgColor = if (elevated) preset.surfaceElevated else preset.surface
        val strokeColor = when (prefs.uiCardStyle) {
            "neon_border" -> ColorUtils.setAlphaComponent(prefs.themeColor, 150)
            "elevated" -> ColorUtils.setAlphaComponent(Color.WHITE, 28)
            else -> preset.border
        }
        val strokeW = when (prefs.uiCardStyle) {
            "neon_border" -> (1.5f * density).toInt().coerceAtLeast(1)
            "elevated" -> (1f * density).toInt().coerceAtLeast(1)
            else -> (1.2f * density).toInt().coerceAtLeast(1)
        }
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(bgColor, ColorUtils.blendARGB(bgColor, preset.bgTop, 0.35f))
        ).apply {
            cornerRadius = radius
            setStroke(strokeW, strokeColor)
        }
    }

    fun createNavDockDrawable(context: Context, prefs: AppPreferences): GradientDrawable {
        val preset = getPreset(prefs)
        val density = context.resources.displayMetrics.density
        val accent = prefs.themeColor
        val navStyle = prefs.uiNavStyle

        val cornerRadiusPx = when (navStyle) {
            "full_bar" -> 0f
            "pill_glow" -> 28f * density
            else -> getCornerRadiusPx(context, prefs).coerceAtLeast(18f * density)
        }
        val strokeColor = when (navStyle) {
            "pill_glow" -> ColorUtils.setAlphaComponent(accent, 180)
            "full_bar" -> ColorUtils.setAlphaComponent(accent, 70)
            else -> preset.border
        }
        val strokeWidthPx = when (navStyle) {
            "pill_glow" -> (1.6f * density).toInt().coerceAtLeast(1)
            else -> (1f * density).toInt().coerceAtLeast(1)
        }

        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                preset.navBg,
                ColorUtils.blendARGB(preset.navBg, preset.surfaceElevated, 0.45f)
            )
        ).apply {
            cornerRadius = cornerRadiusPx
            setStroke(strokeWidthPx, strokeColor)
        }
    }

    fun createActiveNavPillDrawable(context: Context, prefs: AppPreferences): GradientDrawable {
        val density = context.resources.displayMetrics.density
        val accent = prefs.themeColor
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setColor(ColorUtils.setAlphaComponent(accent, 42))
            setStroke((1f * density).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(accent, 120))
        }
    }

    fun createChatBubbleDrawable(context: Context, prefs: AppPreferences, isGlassCard: Boolean): GradientDrawable {
        val preset = getPreset(prefs)
        val density = context.resources.displayMetrics.density
        val bg = if (isGlassCard) {
            ColorUtils.setAlphaComponent(preset.surfaceElevated, 155)
        } else {
            ColorUtils.setAlphaComponent(preset.surface, 130)
        }
        val border = if (isGlassCard) {
            ColorUtils.setAlphaComponent(prefs.themeColor, 65)
        } else {
            ColorUtils.setAlphaComponent(Color.WHITE, 22)
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = if (isGlassCard) 12f * density else 10f * density
            setColor(bg)
            setStroke((1f * density).toInt().coerceAtLeast(1), border)
        }
    }

    fun styleBottomSheet(sheetView: View, prefs: AppPreferences) {
        sheetView.background = createBottomSheetDrawable(sheetView.context, prefs)
        styleCardHierarchy(sheetView, prefs)
    }

    fun applyToActivity(activity: MobilePlayerActivity) {
        val prefs = activity.prefs
        val binding = activity.binding
        val preset = getPreset(prefs)
        val accent = prefs.themeColor
        val density = activity.resources.displayMetrics.density

        try {
            activity.window.statusBarColor = if (prefs.uiHeaderGlow) {
                ColorUtils.blendARGB(preset.bgTop, accent, 0.10f)
            } else {
                preset.bgTop
            }
            activity.window.navigationBarColor = preset.bgBottom
        } catch (_: Exception) {}

        binding.root.background = createAppBackgroundDrawable(prefs)
        binding.homeScreenContainer.root.background = createAppBackgroundDrawable(prefs)
        binding.browseScreenContainer.root.background = createAppBackgroundDrawable(prefs)
        binding.followingScreenContainer.root.background = createAppBackgroundDrawable(prefs)
        binding.categoryDetailsContainer.root.background = createAppBackgroundDrawable(prefs)
        binding.channelProfileContainer.root.background = createAppBackgroundDrawable(prefs)
        binding.collectiblesContainer.root.background = createAppBackgroundDrawable(prefs)
        binding.dropsContainer.root.background = createAppBackgroundDrawable(prefs)

        binding.mobileHeader.background = createHeaderDrawable(prefs)
        binding.kickLogoP1.text = "K"
        binding.kickLogoP1.scaleX = 1f
        binding.kickLogoP2.text = "ICK"
        binding.kickLogoP1.setTextColor(accent)
        binding.kickLogoP2.setTextColor(accent)
        binding.mobileLoginBtn.backgroundTintList = ColorStateList.valueOf(accent)
        binding.mobileProfilePic.strokeWidth = 2f * density
        binding.mobileProfilePic.strokeColor = ColorStateList.valueOf(accent)

        if (prefs.uiHeaderGlow) {
            binding.headerDivider.background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    ColorUtils.setAlphaComponent(accent, 180),
                    ColorUtils.setAlphaComponent(accent, 50),
                    Color.TRANSPARENT
                )
            )
        } else {
            binding.headerDivider.setBackgroundColor(preset.border)
        }

        binding.bottomNavContainer.background = createNavDockDrawable(activity, prefs)
        val dockLp = binding.bottomNavContainer.layoutParams as? ViewGroup.MarginLayoutParams
        if (dockLp != null) {
            if (prefs.uiNavStyle == "full_bar") {
                dockLp.width = ViewGroup.LayoutParams.MATCH_PARENT
                dockLp.marginStart = 0
                dockLp.marginEnd = 0
                dockLp.bottomMargin = 0
            } else {
                dockLp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                val hMargin = (16 * density).toInt()
                dockLp.marginStart = hMargin
                dockLp.marginEnd = hMargin
                dockLp.bottomMargin = (12 * density).toInt()
            }
            binding.bottomNavContainer.layoutParams = dockLp
        }

        if (!prefs.chatOverlayEnabled) {
            binding.chatContainer.setBackgroundColor(preset.chatBg)
        }

        try {
            activity.chatUiManager.chatAdapter.setChatVisualStyle(prefs.uiChatStyle, prefs)
        } catch (_: Exception) {}

        styleCardHierarchy(binding.homeScreenContainer.root, prefs)
        styleCardHierarchy(binding.browseScreenContainer.root, prefs)
        styleCardHierarchy(binding.followingScreenContainer.root, prefs)
        applyHomeStructure(activity)

        activity.refreshModernNavVisuals()
    }

    val HOME_LAYOUT_OPTIONS = listOf(
        HomeLayoutOption("cinema_feed", "Feed Cine", "Tarjetas gigantes 16:9 a ancho completo (1 columna)", "🎬"),
        HomeLayoutOption("bento_grid", "Bento 2 Col", "Cuadrícula modular de 2 columnas + Stories arriba", "🧩"),
        HomeLayoutOption("showcase_carousel", "Carrusel Pro", "Tarjetas panorámicas deslizables estilo streaming", "✨"),
        HomeLayoutOption("compact_pro", "Directo Pro", "Sin banner gigante: directo a tus directos en vivo", "⚡")
    )

    fun styleHomeChannelCard(cardView: View, prefs: AppPreferences, layoutMode: String) {
        val context = cardView.context
        val density = context.resources.displayMetrics.density
        val preset = getPreset(prefs)

        cardView.background = createCardDrawable(context, prefs, elevated = false)
        cardView.elevation = if (prefs.uiCardStyle == "elevated") 10f * density else 4f * density
        cardView.clipToOutline = true

        val lp = cardView.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp != null) {
            when (layoutMode) {
                "cinema_feed", "compact_pro" -> {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.marginStart = 0
                    lp.marginEnd = 0
                    lp.bottomMargin = (14 * density).toInt()
                }
                "bento_grid" -> {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    val m = (5 * density).toInt()
                    lp.marginStart = m
                    lp.marginEnd = m
                    lp.bottomMargin = (10 * density).toInt()
                }
                else -> {
                    lp.width = (310 * density).toInt()
                    lp.marginStart = 0
                    lp.marginEnd = (14 * density).toInt()
                    lp.bottomMargin = (4 * density).toInt()
                }
            }
            cardView.layoutParams = lp
        }

        val thumb = cardView.findViewById<ImageView>(dev.xacnio.kciktv.R.id.channelThumbnail)
        if (thumb != null) {
            thumb.scaleType = ImageView.ScaleType.CENTER_CROP
            val thumbContainer = thumb.parent as? View
            val tLp = thumbContainer?.layoutParams
            if (tLp != null) {
                tLp.height = when (layoutMode) {
                    "cinema_feed" -> (205 * density).toInt()
                    "compact_pro" -> (175 * density).toInt()
                    "bento_grid" -> (112 * density).toInt()
                    else -> (172 * density).toInt()
                }
                thumbContainer.layoutParams = tLp
            }
        }

        val liveBadge = cardView.findViewById<TextView>(dev.xacnio.kciktv.R.id.liveBadge)
        if (liveBadge != null) {
            liveBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(Color.parseColor("#E6FF2E54"))
            }
            liveBadge.setTextColor(Color.WHITE)
        }

        val viewerCount = cardView.findViewById<TextView>(dev.xacnio.kciktv.R.id.viewerCount)
        val viewerPill = viewerCount?.parent as? View
        if (viewerPill != null) {
            viewerPill.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * density
                setColor(ColorUtils.setAlphaComponent(preset.bgTop, 200))
                setStroke((1f * density).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(prefs.themeColor, 120))
            }
        }
    }

    fun applyHomeStructure(activity: MobilePlayerActivity) {
        val prefs = activity.prefs
        val home = activity.binding.homeScreenContainer
        val content = home.homeContentContainer
        val heroRoot = home.homeFeaturedHero.root
        val stories = home.homeLiveStoriesSection
        val mode = prefs.uiHomeLayout

        try {
            if (mode == "compact_pro") {
                heroRoot.visibility = View.GONE
            } else {
                if (heroRoot.visibility == View.GONE) heroRoot.visibility = View.VISIBLE
                heroRoot.background = createCardDrawable(activity, prefs, elevated = true)
            }

            if (content.indexOfChild(stories) >= 0 && content.indexOfChild(heroRoot) >= 0) {
                if (mode == "bento_grid") {
                    if (content.indexOfChild(stories) > content.indexOfChild(heroRoot)) {
                        content.removeView(stories)
                        content.addView(stories, 0)
                    }
                } else {
                    if (content.indexOfChild(heroRoot) > content.indexOfChild(stories)) {
                        content.removeView(heroRoot)
                        content.addView(heroRoot, 0)
                    }
                }
            }
        } catch (_: Exception) {}

        try {
            activity.homeScreenManager.applyCurrentHomeLayout()
        } catch (_: Exception) {}
    }

    fun applyNavVisuals(
        context: Context,
        prefs: AppPreferences,
        indicators: List<LinearLayout>,
        icons: List<ImageView>,
        texts: List<TextView>,
        selectedIndex: Int
    ) {
        val accent = prefs.themeColor
        val inactive = Color.parseColor("#8A94A6")

        for (i in indicators.indices) {
            val isSelected = (i == selectedIndex)
            if (isSelected) {
                indicators[i].background = createActiveNavPillDrawable(context, prefs)
                icons[i].setColorFilter(accent)
                texts[i].setTextColor(accent)
                indicators[i].animate().scaleX(1.04f).scaleY(1.04f).setDuration(150).start()
            } else {
                indicators[i].background = null
                icons[i].setColorFilter(inactive)
                texts[i].setTextColor(inactive)
                indicators[i].animate().scaleX(1.0f).scaleY(1.0f).setDuration(150).start()
            }
        }
    }

    fun styleCardHierarchy(root: View, prefs: AppPreferences) {
        val preset = getPreset(prefs)
        val density = root.resources.displayMetrics.density
        val radiusPx = getCornerRadiusPx(root.context, prefs)
        val strokeColor = when (prefs.uiCardStyle) {
            "neon_border" -> ColorUtils.setAlphaComponent(prefs.themeColor, 145)
            "elevated" -> ColorUtils.setAlphaComponent(Color.WHITE, 26)
            else -> preset.border
        }
        val strokeWidthPx = when (prefs.uiCardStyle) {
            "neon_border" -> (1.5f * density).toInt().coerceAtLeast(1)
            "elevated" -> (1f * density).toInt().coerceAtLeast(1)
            else -> (1f * density).toInt().coerceAtLeast(1)
        }

        fun traverse(v: View) {
            if (v is MaterialCardView) {
                v.setCardBackgroundColor(preset.surface)
                v.radius = radiusPx
                v.strokeColor = strokeColor
                v.strokeWidth = strokeWidthPx
                v.cardElevation = if (prefs.uiCardStyle == "elevated") 8f * density else 3f * density
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    traverse(v.getChildAt(i))
                }
            }
        }
        traverse(root)
    }
}
