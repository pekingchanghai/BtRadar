package com.eric.btradar.util

import android.content.Context
import android.content.res.Configuration
import com.eric.btradar.R
import java.util.Locale

/**
 * 应用内语言设置。
 *  - 资源目录：values（英文，兜底）、values-b+zh+Hans、values-b+zh+Hant
 *  - "跟随系统" 时不做任何覆盖，交给系统语言（含 Android 13+ 的系统级应用语言设置）
 *  - 其他语言在 Activity.attachBaseContext 里包装 Context 生效
 */
object AppLocale {
    const val SYSTEM = "system"
    const val ZH_HANS = "zh-Hans"
    const val ZH_HANT = "zh-Hant"
    const val EN = "en"

    val options = listOf(SYSTEM, ZH_HANS, ZH_HANT, EN)

    private const val PREFS = "btradar"
    private const val KEY_LANGUAGE = "language"

    fun savedTag(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM

    fun setTag(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANGUAGE, tag).apply()
    }

    /** 按保存的语言包装 Context；"跟随系统" 时原样返回 */
    fun wrap(base: Context): Context {
        val tag = savedTag(base)
        if (tag == SYSTEM) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    /** 当前语言选项的展示名（语言自称不翻译） */
    fun displayName(context: Context, tag: String): String = when (tag) {
        ZH_HANS -> "简体中文"
        ZH_HANT -> "繁體中文"
        EN -> "English"
        else -> context.getString(R.string.language_system)
    }
}
