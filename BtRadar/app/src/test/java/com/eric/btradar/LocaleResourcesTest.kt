package com.eric.btradar

import android.content.Context
import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * 验证三套语言资源（values 英文兜底 / values-b+zh+Hans / values-b+zh+Hant）
 * 能按系统语言正确解析，包括常见地区码（zh-CN、zh-TW）与未支持语言回退英文。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocaleResourcesTest {

    private fun localized(tag: String): Context {
        val base = RuntimeEnvironment.getApplication()
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return base.createConfigurationContext(config)
    }

    @Test
    fun systemLocalesResolveToExpectedLanguage() {
        assertEquals("Bluetooth Radar", localized("en-US").getString(R.string.app_title))
        assertEquals("蓝牙雷达", localized("zh-CN").getString(R.string.app_title))
        assertEquals("藍牙雷達", localized("zh-TW").getString(R.string.app_title))
        // 未支持的语言回退到默认资源（英文）
        assertEquals("Bluetooth Radar", localized("fr-FR").getString(R.string.app_title))
    }

    @Test
    fun simplifiedChineseStrings() {
        val c = localized("zh-CN")
        assertEquals("已连接", c.getString(R.string.section_connected))
        assertEquals("打赏支持开发者", c.getString(R.string.donate_title))
        assertEquals("约 1.0 m", c.getString(R.string.distance_m1, 1.0f))
        assertEquals("信号已锁定 · BLE 连接轮询 · 每 0.5 秒", c.getString(R.string.status_locked, "BLE 连接轮询 · 每 0.5 秒"))
        assertTrue(c.getString(R.string.privacy_body).contains("不申请网络权限"))
    }

    @Test
    fun traditionalChineseStrings() {
        val c = localized("zh-TW")
        assertEquals("已連線", c.getString(R.string.section_connected))
        assertEquals("打賞支持開發者", c.getString(R.string.donate_title))
        assertEquals("訊號已鎖定 · BLE 連線輪詢 · 每 0.5 秒", c.getString(R.string.status_locked, "BLE 連線輪詢 · 每 0.5 秒"))
        assertTrue(c.getString(R.string.privacy_body).contains("不申請網路權限"))
        assertNotEquals(localized("zh-CN").getString(R.string.donate_title), c.getString(R.string.donate_title))
    }

    @Test
    fun englishStrings() {
        val c = localized("en-US")
        assertEquals("Tip the developer", c.getString(R.string.donate_title))
        assertEquals("~1.0 m", c.getString(R.string.distance_m1, 1.0f))
        assertEquals("Signal locked · BLE polling every 0.5 s", c.getString(R.string.status_locked, "BLE polling every 0.5 s"))
        assertTrue(c.getString(R.string.privacy_body).contains("does not request network access"))
    }

    @Test
    fun stringResourcesAreCompleteInAllLocales() {
        // 三个资源目录的键集合一致由构建期合并保证；这里抽查关键文案在每种语言下都非空
        for (tag in listOf("en-US", "zh-CN", "zh-TW")) {
            val c = localized(tag)
            val keys = listOf(
                R.string.app_title, R.string.donate_title, R.string.donate_note,
                R.string.about_share_text, R.string.privacy_body, R.string.tip_body,
                R.string.radar_footer, R.string.empty_desc,
            )
            for (k in keys) {
                assertTrue("$tag: ${c.resources.getResourceEntryName(k)} is empty", c.getString(k).isNotBlank())
            }
        }
    }
}
