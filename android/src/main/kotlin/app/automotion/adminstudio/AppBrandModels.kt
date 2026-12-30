package app.automotion.adminstudio

import app.automotion.BuildConfig
import app.automotion.aiassistant.AutoMotionLinks
import app.automotion.ui.home.LiveBrandState
import org.json.JSONObject

object BrandValidationLimits {
    const val MIN_APP_NAME = 2
    const val MAX_APP_NAME = 32
    const val MAX_BRAND_CREDIT = 48
    const val MAX_VERSION_LABEL = 24
    const val MIN_ABOUT_HEADLINE = 8
    const val MAX_ABOUT_HEADLINE = 360
    const val MAX_ABOUT_SUBTEXT = 280
    const val MAX_URL = 260
    const val MAX_EMAIL = 120
    const val MIN_PRIVACY_TITLE = 2
    const val MAX_PRIVACY_TITLE = 32
    const val MIN_PACKAGE_NAME = 3
    const val MAX_PACKAGE_NAME = 64
    const val MIN_LAUNCHER_LABEL = 2
    const val MAX_LAUNCHER_LABEL = 24
    const val MIN_VERSION_CODE = 1
    const val MAX_VERSION_CODE = 999999
    const val MAX_LOGO_BASE64 = 180_000
}

data class AccentColorPreset(
    val name: String,
    val hex: String,
)

object BrandAccentPresets {
    val items = listOf(
        AccentColorPreset("Default", ""),
        AccentColorPreset("Orange", "#F97316"),
        AccentColorPreset("Indigo", "#6366F1"),
        AccentColorPreset("Cyan", "#06B6D4"),
        AccentColorPreset("Emerald", "#10B981"),
        AccentColorPreset("Rose", "#EC4899"),
        AccentColorPreset("Violet", "#8B5CF6"),
        AccentColorPreset("Amber", "#EAB308"),
    )
}

data class AdminBrandProfile(
    val appName: String = AutoMotionLinks.BRAND_NAME,
    val brandCredit: String = AutoMotionLinks.BRAND_CREDIT,
    val versionLabelOverride: String = "",
    val aboutHeadline: String = "AutoMotion is a creative video and motion-graphics studio crafted with built-in AI assistance, custom display scaling, and offline-ready workspace controls.",
    val aboutSubtext: String = "AutoMotion can open scene XML files and .amproj packages and keeps your local projects safely on your device.",
    val youtubeUrl: String = AutoMotionLinks.YOUTUBE_URL,
    val telegramGroupUrl: String = AutoMotionLinks.TELEGRAM_GROUP_URL,
    val telegramDirectUrl: String = AutoMotionLinks.TELEGRAM_DIRECT_URL,
    val instagramUrl: String = AutoMotionLinks.INSTAGRAM_URL,
    val supportEmail: String = AutoMotionLinks.SUPPORT_EMAIL,
    val privacyTitle: String = "Privacy Policy",
    val accentColorHex: String = "",
    val customLogoBase64: String = "",
    val showTelegramGroup: Boolean = true,
    val showInstagram: Boolean = true,
    val showYouTube: Boolean = true,
    val showDirectContact: Boolean = true,
    val showSupportEmail: Boolean = true,
    val showBrandCredit: Boolean = true,
    val apkPackageNameDraft: String = BuildConfig.APPLICATION_ID,
    val apkLauncherLabelDraft: String = AutoMotionLinks.BRAND_NAME,
    val apkVersionCodeDraft: Int = BuildConfig.VERSION_CODE,
    val apkVersionNameDraft: String = BuildConfig.VERSION_NAME,
    val apkDownloadUrl: String = "",
    val apkForceUpdate: Boolean = false,
    val updatedAt: String = "",
) {
    fun toLiveBrandState(): LiveBrandState = LiveBrandState(
        appName = appName.ifBlank { AutoMotionLinks.BRAND_NAME },
        brandCredit = brandCredit,
        versionLabelOverride = versionLabelOverride,
        aboutHeadline = aboutHeadline,
        aboutSubtext = aboutSubtext,
        youtubeUrl = youtubeUrl,
        telegramGroupUrl = telegramGroupUrl,
        telegramDirectUrl = telegramDirectUrl,
        instagramUrl = instagramUrl,
        supportEmail = supportEmail,
        privacyTitle = privacyTitle.ifBlank { "Privacy Policy" },
        accentColorHex = accentColorHex,
        showTelegramGroup = showTelegramGroup,
        showInstagram = showInstagram,
        showYouTube = showYouTube,
        showDirectContact = showDirectContact,
        showSupportEmail = showSupportEmail,
        showBrandCredit = showBrandCredit,
    )

    fun toJson(includeLogo: Boolean = true): JSONObject = JSONObject().apply {
        put("appName", appName.trim())
        put("brandCredit", brandCredit.trim())
        put("versionLabelOverride", versionLabelOverride.trim())
        put("aboutHeadline", aboutHeadline.trim())
        put("aboutSubtext", aboutSubtext.trim())
        put("youtubeUrl", youtubeUrl.trim())
        put("telegramGroupUrl", telegramGroupUrl.trim())
        put("telegramDirectUrl", telegramDirectUrl.trim())
        put("instagramUrl", instagramUrl.trim())
        put("supportEmail", supportEmail.trim())
        put("privacyTitle", privacyTitle.trim())
        put("accentColorHex", accentColorHex.trim().uppercase())
        if (includeLogo) {
            put("customLogoBase64", customLogoBase64.trim())
        }
        put("showTelegramGroup", showTelegramGroup)
        put("showInstagram", showInstagram)
        put("showYouTube", showYouTube)
        put("showDirectContact", showDirectContact)
        put("showSupportEmail", showSupportEmail)
        put("showBrandCredit", showBrandCredit)
        put("apkPackageNameDraft", apkPackageNameDraft.trim())
        put("apkLauncherLabelDraft", apkLauncherLabelDraft.trim())
        put("apkVersionCodeDraft", apkVersionCodeDraft)
        put("apkVersionNameDraft", apkVersionNameDraft.trim())
        put("apkDownloadUrl", apkDownloadUrl.trim())
        put("apkForceUpdate", apkForceUpdate)
        put("updatedAt", updatedAt)
    }

    fun validate(): String? {
        val cleanAppName = appName.trim()
        if (cleanAppName.length !in BrandValidationLimits.MIN_APP_NAME..BrandValidationLimits.MAX_APP_NAME) {
            return "App Name must be ${BrandValidationLimits.MIN_APP_NAME}-${BrandValidationLimits.MAX_APP_NAME} characters."
        }
        if (brandCredit.trim().length > BrandValidationLimits.MAX_BRAND_CREDIT) {
            return "Brand Credit cannot exceed ${BrandValidationLimits.MAX_BRAND_CREDIT} characters."
        }
        if (versionLabelOverride.trim().length > BrandValidationLimits.MAX_VERSION_LABEL) {
            return "Display Version cannot exceed ${BrandValidationLimits.MAX_VERSION_LABEL} characters."
        }
        val cleanHeadline = aboutHeadline.trim()
        if (cleanHeadline.length !in BrandValidationLimits.MIN_ABOUT_HEADLINE..BrandValidationLimits.MAX_ABOUT_HEADLINE) {
            return "About Headline must be ${BrandValidationLimits.MIN_ABOUT_HEADLINE}-${BrandValidationLimits.MAX_ABOUT_HEADLINE} characters."
        }
        if (aboutSubtext.trim().length > BrandValidationLimits.MAX_ABOUT_SUBTEXT) {
            return "About Description cannot exceed ${BrandValidationLimits.MAX_ABOUT_SUBTEXT} characters."
        }
        if (privacyTitle.trim().length !in BrandValidationLimits.MIN_PRIVACY_TITLE..BrandValidationLimits.MAX_PRIVACY_TITLE) {
            return "Privacy label must be ${BrandValidationLimits.MIN_PRIVACY_TITLE}-${BrandValidationLimits.MAX_PRIVACY_TITLE} characters."
        }
        val urlFields = listOf(
            "YouTube URL" to youtubeUrl.trim(),
            "Telegram Community URL" to telegramGroupUrl.trim(),
            "Direct Telegram URL" to telegramDirectUrl.trim(),
            "Instagram URL" to instagramUrl.trim(),
            "APK Download URL" to apkDownloadUrl.trim(),
        )
        for ((label, u) in urlFields) {
            if (u.isNotEmpty()) {
                if (u.length > BrandValidationLimits.MAX_URL) {
                    return "$label exceeds ${BrandValidationLimits.MAX_URL} characters."
                }
                if (!u.startsWith("https://", ignoreCase = true) || u.any { it.isWhitespace() }) {
                    return "$label must be a valid https:// URL with no spaces."
                }
            }
        }
        val cleanEmail = supportEmail.trim()
        if (cleanEmail.isNotEmpty()) {
            if (cleanEmail.length > BrandValidationLimits.MAX_EMAIL || !EMAIL_REGEX.matches(cleanEmail)) {
                return "Support Email must be a valid email address."
            }
        }
        val cleanAccent = accentColorHex.trim()
        if (cleanAccent.isNotEmpty() && !HEX_COLOR_REGEX.matches(cleanAccent)) {
            return "Accent Color must be empty or a hex code like #F97316."
        }
        if (customLogoBase64.length > BrandValidationLimits.MAX_LOGO_BASE64) {
            return "Custom logo size exceeds limit. Pick a smaller image."
        }
        val cleanPkg = apkPackageNameDraft.trim()
        if (cleanPkg.length !in BrandValidationLimits.MIN_PACKAGE_NAME..BrandValidationLimits.MAX_PACKAGE_NAME || !PACKAGE_REGEX.matches(cleanPkg)) {
            return "Package Name must follow Android format like app.automotion or com.studio.editor."
        }
        val cleanLauncher = apkLauncherLabelDraft.trim()
        if (cleanLauncher.length !in BrandValidationLimits.MIN_LAUNCHER_LABEL..BrandValidationLimits.MAX_LAUNCHER_LABEL) {
            return "Launcher App Name must be ${BrandValidationLimits.MIN_LAUNCHER_LABEL}-${BrandValidationLimits.MAX_LAUNCHER_LABEL} characters."
        }
        if (apkVersionCodeDraft !in BrandValidationLimits.MIN_VERSION_CODE..BrandValidationLimits.MAX_VERSION_CODE) {
            return "APK Version Code must be between ${BrandValidationLimits.MIN_VERSION_CODE} and ${BrandValidationLimits.MAX_VERSION_CODE}."
        }
        val cleanVerName = apkVersionNameDraft.trim()
        if (cleanVerName.isEmpty() || cleanVerName.length > BrandValidationLimits.MAX_VERSION_LABEL) {
            return "APK Version Name must be 1-${BrandValidationLimits.MAX_VERSION_LABEL} characters."
        }
        return null
    }

    companion object {
        private val EMAIL_REGEX = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")
        private val HEX_COLOR_REGEX = Regex("""^#[0-9A-Fa-f]{6}$""")
        private val PACKAGE_REGEX = Regex("""^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$""")

        fun defaults(): AdminBrandProfile = AdminBrandProfile()

        fun fromJson(obj: JSONObject, fallback: AdminBrandProfile = defaults()): AdminBrandProfile {
            fun str(key: String, def: String): String =
                if (obj.has(key) && !obj.isNull(key)) obj.optString(key, def) else def

            fun flag(key: String, def: Boolean): Boolean =
                if (obj.has(key) && !obj.isNull(key)) obj.optBoolean(key, def) else def

            val code = if (obj.has("apkVersionCodeDraft") && !obj.isNull("apkVersionCodeDraft")) {
                obj.optInt("apkVersionCodeDraft", fallback.apkVersionCodeDraft)
            } else {
                fallback.apkVersionCodeDraft
            }
            return AdminBrandProfile(
                appName = str("appName", fallback.appName),
                brandCredit = str("brandCredit", fallback.brandCredit),
                versionLabelOverride = str("versionLabelOverride", fallback.versionLabelOverride),
                aboutHeadline = str("aboutHeadline", fallback.aboutHeadline),
                aboutSubtext = str("aboutSubtext", fallback.aboutSubtext),
                youtubeUrl = str("youtubeUrl", fallback.youtubeUrl),
                telegramGroupUrl = str("telegramGroupUrl", fallback.telegramGroupUrl),
                telegramDirectUrl = str("telegramDirectUrl", fallback.telegramDirectUrl),
                instagramUrl = str("instagramUrl", fallback.instagramUrl),
                supportEmail = str("supportEmail", fallback.supportEmail),
                privacyTitle = str("privacyTitle", fallback.privacyTitle),
                accentColorHex = str("accentColorHex", fallback.accentColorHex),
                customLogoBase64 = str("customLogoBase64", fallback.customLogoBase64),
                showTelegramGroup = flag("showTelegramGroup", fallback.showTelegramGroup),
                showInstagram = flag("showInstagram", fallback.showInstagram),
                showYouTube = flag("showYouTube", fallback.showYouTube),
                showDirectContact = flag("showDirectContact", fallback.showDirectContact),
                showSupportEmail = flag("showSupportEmail", fallback.showSupportEmail),
                showBrandCredit = flag("showBrandCredit", fallback.showBrandCredit),
                apkPackageNameDraft = str("apkPackageNameDraft", fallback.apkPackageNameDraft),
                apkLauncherLabelDraft = str("apkLauncherLabelDraft", fallback.apkLauncherLabelDraft),
                apkVersionCodeDraft = code.coerceIn(BrandValidationLimits.MIN_VERSION_CODE, BrandValidationLimits.MAX_VERSION_CODE),
                apkVersionNameDraft = str("apkVersionNameDraft", fallback.apkVersionNameDraft),
                apkDownloadUrl = str("apkDownloadUrl", fallback.apkDownloadUrl),
                apkForceUpdate = flag("apkForceUpdate", fallback.apkForceUpdate),
                updatedAt = str("updatedAt", fallback.updatedAt),
            )
        }
    }
}
