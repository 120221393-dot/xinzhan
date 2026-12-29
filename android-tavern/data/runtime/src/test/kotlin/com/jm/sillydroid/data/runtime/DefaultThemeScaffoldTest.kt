package com.jm.sillydroid.data.runtime

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DefaultThemeScaffoldTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `install writes scaffold theme settings and index`() {
        val serverDir = createServerDirWithDefaultSettings()
        val themeDir = createThemeDir()

        assertTrue(DefaultThemeScaffold.install(serverDir, themeDir))

        val scaffoldDir = File(serverDir, "default/scaffold")
        val scaffoldTheme = File(scaffoldDir, "themes/黑夜与金·顶笺文字顶栏.json")
        assertTrue(scaffoldTheme.isFile)
        assertEquals("黑夜与金·顶笺文字顶栏", JSONObject(scaffoldTheme.readText()).getString("name"))

        val settings = JSONObject(File(scaffoldDir, "settings.json").readText())
        val powerUser = settings.getJSONObject("power_user")
        assertEquals("黑夜与金·顶笺文字顶栏", powerUser.getString("theme"))
        assertEquals("rgba(230, 225, 220, 0.8)", powerUser.getString("main_text_color"))
        assertEquals(".mes { color: gold; }", powerUser.getString("custom_css"))
        // 上游默认 settings 的其它字段必须保留，不能只剩主题字段。
        assertEquals("Dark Lite", settings.getString("upstream_marker"))
        assertEquals(50, powerUser.getInt("chat_width"))

        // 默认 API 模式：聊天补全 + 自定义（兼容 OpenAI）来源，覆盖上游默认；
        // oai_settings 的其它字段必须保留。
        assertEquals("openai", settings.getString("main_api"))
        val oaiSettings = settings.getJSONObject("oai_settings")
        assertEquals("custom", oaiSettings.getString("chat_completion_source"))
        assertEquals("keep-me", oaiSettings.getString("upstream_oai_marker"))

        val index = JSONArray(File(scaffoldDir, "index.json").readText())
        val entries = (0 until index.length()).map { index.getJSONObject(it) }
        assertTrue(entries.any { it.getString("filename") == "settings.json" && it.getString("type") == "settings" })
        assertTrue(
            entries.any {
                it.getString("filename") == "themes/黑夜与金·顶笺文字顶栏.json" && it.getString("type") == "theme"
            }
        )
    }

    @Test
    fun `install preserves unrelated scaffold index entries`() {
        val serverDir = createServerDirWithDefaultSettings()
        val scaffoldDir = File(serverDir, "default/scaffold").apply { mkdirs() }
        File(scaffoldDir, "index.json").writeText(
            """[{"filename":"backgrounds/city.png","type":"background"},""" +
                """{"filename":"settings.json","type":"settings"}]"""
        )

        assertTrue(DefaultThemeScaffold.install(serverDir, createThemeDir()))

        val index = JSONArray(File(scaffoldDir, "index.json").readText())
        val fileNames = (0 until index.length()).map { index.getJSONObject(it).getString("filename") }
        assertTrue("backgrounds/city.png" in fileNames)
        // 本宿主负责的 settings 登记只能出现一次，避免重复播种登记。
        assertEquals(1, fileNames.count { it == "settings.json" })
    }

    @Test
    fun `install creates oai settings when upstream settings lack it`() {
        val serverDir = temporaryFolder.newFolder("server-no-oai")
        val contentDir = File(serverDir, "default/content").apply { mkdirs() }
        File(contentDir, "settings.json").writeText(
            """{"power_user":{"theme":"Dark Lite"}}"""
        )

        assertTrue(DefaultThemeScaffold.install(serverDir, createThemeDir()))

        val settings = JSONObject(File(serverDir, "default/scaffold/settings.json").readText())
        assertEquals("openai", settings.getString("main_api"))
        assertEquals(
            "custom",
            settings.getJSONObject("oai_settings").getString("chat_completion_source")
        )
    }

    @Test
    fun `install returns false before server source extracted`() {
        val serverDir = temporaryFolder.newFolder("server-empty")

        assertFalse(DefaultThemeScaffold.install(serverDir, createThemeDir()))
        assertFalse(File(serverDir, "default/scaffold/index.json").exists())
    }

    @Test
    fun `install returns false when theme file missing`() {
        val serverDir = createServerDirWithDefaultSettings()
        val emptyThemeDir = temporaryFolder.newFolder("theme-empty")

        assertFalse(DefaultThemeScaffold.install(serverDir, emptyThemeDir))
    }

    private fun createServerDirWithDefaultSettings(): File {
        val serverDir = temporaryFolder.newFolder("server-${System.nanoTime()}")
        val contentDir = File(serverDir, "default/content").apply { mkdirs() }
        File(contentDir, "settings.json").writeText(
            """
            {
                "upstream_marker": "Dark Lite",
                "main_api": "koboldhorde",
                "oai_settings": {
                    "chat_completion_source": "openai",
                    "upstream_oai_marker": "keep-me"
                },
                "power_user": {
                    "theme": "Dark Lite",
                    "main_text_color": "rgba(220, 220, 210, 1)",
                    "chat_width": 50
                }
            }
            """.trimIndent()
        )
        return serverDir
    }

    private fun createThemeDir(): File {
        val themeDir = temporaryFolder.newFolder("theme-${System.nanoTime()}")
        File(themeDir, "黑夜与金·顶笺文字顶栏.json").writeText(
            """
            {
                "name": "黑夜与金·顶笺文字顶栏",
                "main_text_color": "rgba(230, 225, 220, 0.8)",
                "custom_css": ".mes { color: gold; }"
            }
            """.trimIndent()
        )
        return themeDir
    }
}
