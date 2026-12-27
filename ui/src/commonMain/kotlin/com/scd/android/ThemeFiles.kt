package com.scd.android

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
data class ThemeEffectsPack(
    val mode: String = "auto",
    val custom: Boolean = false,
    val blur: Boolean = true,
    val blurStrength: Float = 1f,
    val orbs: Int = 3,
    val drift: Boolean = true,
    val stars: Boolean = true,
    val twinkle: Boolean = true,
    val glow: Boolean = true,
    val sheen: Boolean = true,
    val pulse: Boolean = true,
    val idle: Boolean = true,
    val dockSpin: Boolean = false,
    val profileRingSpin: Boolean = true,
    val reflection: Boolean = true,
    val motion: Boolean = true,
    val ambientLoops: Boolean = true,
)

@Serializable
data class ThemeFile(
    val version: Int = 1,
    val name: String = "",
    val accent: Int = AccentPalette.DEFAULT,
    val accent2: Int = 0,
    val backgroundColor1: Int = 0,
    val backgroundColor2: Int = 0,
    val textColor: Int = 0,
    val headerAlpha: Float = 1f,
    val footerAlpha: Float = 1f,
    val backgroundBlur: Boolean = true,
    val backgroundBlurRadius: Float = 28f,
    val backgroundDim: Float = 0.6f,
    val playerBackgroundImage: Boolean = true,
    val playerBackgroundBlurRadius: Float = -1f,
    val playerBackgroundDim: Float = -1f,
    val image: String? = null,
    val font: String? = null,
    val fontName: String? = null,
    val fontData: String? = null,
    val themeMode: String? = null,
    val desktopThemePreset: String? = null,
    val trackHighlightColor: String? = null,
    val effects: ThemeEffectsPack? = null,
)

@OptIn(ExperimentalEncodingApi::class)
object ThemeFiles {
    const val CURRENT_VERSION = 2
    const val FILE_NAME = "scd-theme.json"
    private const val FONT_CUSTOM = "custom"
    private const val FONT_SYSTEM = "system"
    private const val MAX_BYTES = 40 * 1024 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    internal fun encodeFile(file: ThemeFile): String = json.encodeToString(ThemeFile.serializer(), file)

    internal fun decodeFile(text: String): ThemeFile? =
        runCatching { json.decodeFromString(ThemeFile.serializer(), text) }.getOrNull()

    internal fun presetEffects(mode: String, blurSupported: Boolean): ThemeEffectsPack = when (mode) {
        "max" -> ThemeEffectsPack(
            mode = "max",
            custom = false,
            blur = blurSupported,
            blurStrength = 1f,
            orbs = 3,
            drift = true,
            stars = true,
            twinkle = true,
            glow = true,
            sheen = true,
            pulse = true,
            idle = true,
            dockSpin = false,
            profileRingSpin = true,
            reflection = true,
            motion = true,
            ambientLoops = true,
        )
        "balance" -> ThemeEffectsPack(
            mode = "balance",
            custom = false,
            blur = false,
            blurStrength = 0.5f,
            orbs = 2,
            drift = true,
            stars = true,
            twinkle = false,
            glow = true,
            sheen = true,
            pulse = false,
            idle = true,
            dockSpin = false,
            profileRingSpin = true,
            reflection = true,
            motion = true,
            ambientLoops = true,
        )
        "light" -> ThemeEffectsPack(
            mode = "light",
            custom = false,
            blur = false,
            blurStrength = 0.5f,
            orbs = 2,
            drift = false,
            stars = true,
            twinkle = false,
            glow = true,
            sheen = true,
            pulse = false,
            idle = false,
            dockSpin = false,
            profileRingSpin = false,
            reflection = true,
            motion = true,
            ambientLoops = false,
        )
        "off" -> ThemeEffectsPack(
            mode = "off",
            custom = false,
            blur = false,
            blurStrength = 0.25f,
            orbs = 0,
            drift = false,
            stars = false,
            twinkle = false,
            glow = false,
            sheen = false,
            pulse = false,
            idle = false,
            dockSpin = false,
            profileRingSpin = false,
            reflection = false,
            motion = false,
            ambientLoops = false,
        )
        else -> ThemeEffectsPack(
            mode = mode.takeIf { it == "auto" } ?: "auto",
            custom = false,
            blur = Prefs.fxBlur && blurSupported,
            blurStrength = Prefs.fxBlurStrength,
            orbs = Prefs.fxOrbs,
            drift = Prefs.fxDrift,
            stars = Prefs.fxStars,
            twinkle = Prefs.fxTwinkle,
            glow = Prefs.fxGlow,
            sheen = Prefs.fxSheen,
            pulse = Prefs.fxPulse,
            idle = Prefs.fxIdle,
            dockSpin = Prefs.fxDockSpin,
            profileRingSpin = Prefs.fxProfileRingSpin,
            reflection = Prefs.fxReflection,
            motion = Prefs.fxMotion,
            ambientLoops = Prefs.fxAmbientLoops,
        )
    }

    fun export(): ByteArray {
        val image = Prefs.backgroundImage?.let { Fs.readAtomic(it) }?.let { Base64.encode(it) }
        val font = ThemeFonts.currentBytes()?.let { Base64.encode(it) }
        val fx = if (Prefs.fxCustom) {
            ThemeEffectsPack(
                mode = Prefs.effects,
                custom = true,
                blur = Prefs.fxBlur && BlurSupport.available,
                blurStrength = Prefs.fxBlurStrength,
                orbs = Prefs.fxOrbs,
                drift = Prefs.fxDrift,
                stars = Prefs.fxStars,
                twinkle = Prefs.fxTwinkle,
                glow = Prefs.fxGlow,
                sheen = Prefs.fxSheen,
                pulse = Prefs.fxPulse,
                idle = Prefs.fxIdle,
                dockSpin = Prefs.fxDockSpin,
                profileRingSpin = Prefs.fxProfileRingSpin,
                reflection = Prefs.fxReflection,
                motion = Prefs.fxMotion,
                ambientLoops = Prefs.fxAmbientLoops,
            )
        } else {
            presetEffects(Prefs.effects, BlurSupport.available)
        }
        val file = ThemeFile(
            version = CURRENT_VERSION,
            name = "SoundCloud theme",
            accent = Prefs.accent,
            accent2 = Prefs.accent2,
            backgroundColor1 = Prefs.bgColor1,
            backgroundColor2 = Prefs.bgColor2,
            textColor = Prefs.textColor,
            headerAlpha = Prefs.headerAlpha,
            footerAlpha = Prefs.footerAlpha,
            backgroundBlur = Prefs.backgroundBlur,
            backgroundBlurRadius = Prefs.backgroundBlurRadius,
            backgroundDim = Prefs.backgroundDim,
            playerBackgroundImage = Prefs.playerBackgroundImage,
            playerBackgroundBlurRadius = Prefs.playerBackgroundBlurRadius,
            playerBackgroundDim = Prefs.playerBackgroundDim,
            image = image,
            font = if (font != null) FONT_CUSTOM else FONT_SYSTEM,
            fontName = Prefs.themeFontName.takeIf { font != null },
            fontData = font,
            themeMode = Prefs.theme,
            desktopThemePreset = Prefs.desktopThemePreset.takeIf { it.isNotEmpty() },
            trackHighlightColor = Prefs.trackHighlightColor,
            effects = fx,
        )
        return encodeFile(file).encodeToByteArray()
    }

    private fun opaque(color: Int): Int = color or 0xFF000000.toInt()

    private fun hex(value: JsonElement?): Int? {
        val raw = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (!raw.matches(Regex("^#[0-9a-fA-F]{6}$"))) return null
        return opaque(raw.substring(1).toInt(16))
    }

    fun import(bytes: ByteArray, name: String): Boolean = runCatching {
        if (bytes.size > MAX_BYTES) return@runCatching false
        if (ThemeFonts.extensionOf(bytes) != null) return@runCatching ThemeFonts.save(bytes, name)
        val text = bytes.decodeToString()
        val tree = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching false
        if ((tree["accent"] as? JsonPrimitive)?.isString == true) return@runCatching importDesktop(tree)
        val file = decodeFile(text) ?: return@runCatching false
        val image = file.image?.takeIf { it.isNotEmpty() }?.let { Base64.decode(it) }
        val fontBytes = file.fontData?.takeIf { it.isNotEmpty() }?.let { Base64.decode(it) }
        if (fontBytes != null && ThemeFonts.extensionOf(fontBytes) == null) return@runCatching false

        if (file.accent2 != 0) Prefs.changeAccentGradient(opaque(file.accent), opaque(file.accent2)) else Prefs.changeAccent(opaque(file.accent))
        Prefs.changeBackgroundColors(
            if (file.backgroundColor1 == 0) 0 else opaque(file.backgroundColor1),
            if (file.backgroundColor2 == 0) 0 else opaque(file.backgroundColor2),
        )
        file.desktopThemePreset?.takeIf { it.isNotEmpty() }?.let { Prefs.changeDesktopThemePreset(it) }
        file.themeMode?.takeIf { it in listOf("system", "dark", "light") }?.let { Prefs.setThemeMode(it) }
        file.trackHighlightColor?.takeIf { it in listOf("genre", "accent", "none") }?.let { Prefs.changeTrackHighlightColor(it) }
        Prefs.changeTextColor(if (file.textColor == 0) 0 else opaque(file.textColor))
        Prefs.changeHeaderAlpha(file.headerAlpha.coerceIn(0f, 1f))
        Prefs.changeFooterAlpha(file.footerAlpha.coerceIn(0f, 1f))
        Prefs.changeBackgroundBlur(file.backgroundBlur)
        Prefs.changeBackgroundBlurRadius(file.backgroundBlurRadius.coerceIn(0f, 60f))
        Prefs.changeBackgroundDim(file.backgroundDim.coerceIn(0f, 0.95f))
        Prefs.changePlayerBackgroundImage(file.playerBackgroundImage)
        Prefs.changePlayerBackgroundBlurRadius(file.playerBackgroundBlurRadius)
        Prefs.changePlayerBackgroundDim(file.playerBackgroundDim)
        file.effects?.let { fx ->
            Prefs.restoreFx(
                mode = fx.mode,
                custom = fx.custom,
                blur = fx.blur,
                blurStrength = fx.blurStrength,
                orbs = fx.orbs,
                drift = fx.drift,
                stars = fx.stars,
                twinkle = fx.twinkle,
                glow = fx.glow,
                sheen = fx.sheen,
                pulse = fx.pulse,
                idle = fx.idle,
                dockSpin = fx.dockSpin,
                profileRingSpin = fx.profileRingSpin,
                reflection = fx.reflection,
                motion = fx.motion,
                ambientLoops = fx.ambientLoops,
            )
        }
        if (image != null && image.isNotEmpty()) {
            val folder = Dirs.sub("background")
            val target = "$folder/bg_${nowMillis()}.jpg"
            Fs.writeAtomic(target, image)
            Fs.list(folder).filter { it != target }.forEach { Fs.delete(it) }
            Prefs.changeBackgroundImage(target)
        } else {
            Prefs.changeBackgroundImage(null)
        }
        when {
            fontBytes != null -> ThemeFonts.save(fontBytes, file.fontName ?: "Custom")
            file.font == FONT_SYSTEM -> ThemeFonts.clear()
        }
        true
    }.getOrDefault(false)

    private fun importDesktop(tree: JsonObject): Boolean {
        val accent = hex(tree["accent"]) ?: return false
        Prefs.changeAccent(accent)
        hex(tree["background"])?.let { Prefs.changeBackgroundColors(it, 0) }
        when ((tree["scheme"] as? JsonPrimitive)?.content) {
            "dark" -> Prefs.setThemeMode("dark")
            "white" -> Prefs.setThemeMode("light")
        }
        val font = (tree["font"] as? JsonPrimitive)?.content
        if (font == FONT_SYSTEM) {
            ThemeFonts.clear()
        } else if (font != null) {
            Logs.add("theme", "desktop font preset '$font' is not bundled, keeping current")
        }
        return true
    }
}
