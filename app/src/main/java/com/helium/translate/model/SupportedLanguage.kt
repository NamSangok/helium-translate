package com.helium.translate.model

import java.util.Locale

enum class SupportedLanguage(
    val isoCode: String,
    val bcp47Tag: String,
    val nativeName: String,
    val englishName: String,
    val koreanName: String,
    val flag: String,
    val locale: Locale,
    val supportsPronunciationHint: Boolean,
) {
    KOREAN(
        isoCode = "ko",
        bcp47Tag = "ko-KR",
        nativeName = "한국어",
        englishName = "Korean",
        koreanName = "한국어",
        flag = "🇰🇷",
        locale = Locale.KOREA,
        supportsPronunciationHint = true,
    ),
    ENGLISH(
        isoCode = "en",
        bcp47Tag = "en-US",
        nativeName = "English",
        englishName = "English",
        koreanName = "영어",
        flag = "🇺🇸",
        locale = Locale.US,
        supportsPronunciationHint = false,
    ),
    SPANISH(
        isoCode = "es",
        bcp47Tag = "es-ES",
        nativeName = "Español",
        englishName = "Spanish",
        koreanName = "스페인어",
        flag = "🇪🇸",
        locale = Locale("es", "ES"),
        supportsPronunciationHint = false,
    ),
    JAPANESE(
        isoCode = "ja",
        bcp47Tag = "ja-JP",
        nativeName = "日本語",
        englishName = "Japanese",
        koreanName = "일본어",
        flag = "🇯🇵",
        locale = Locale.JAPAN,
        supportsPronunciationHint = true,
    ),
    CHINESE(
        isoCode = "zh",
        bcp47Tag = "zh-CN",
        nativeName = "中文",
        englishName = "Simplified Chinese",
        koreanName = "중국어",
        flag = "🇨🇳",
        locale = Locale.SIMPLIFIED_CHINESE,
        supportsPronunciationHint = true,
    );

    companion object {
        fun fromIsoCode(code: String): SupportedLanguage =
            entries.firstOrNull { it.isoCode.equals(code, ignoreCase = true) } ?: ENGLISH
    }
}
