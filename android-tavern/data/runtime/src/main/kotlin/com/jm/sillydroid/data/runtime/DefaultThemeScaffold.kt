package com.jm.sillydroid.data.runtime

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 把 APK 内置的默认主题写入酒馆的 scaffold 目录，让新用户首次启动就用上该主题。
 *
 * 原理（上游 SillyTavern 的 content-manager 播种逻辑）：
 * 1. `default/scaffold/index.json` 登记的文件会在服务启动时先于 `default/content` 播种到用户目录；
 * 2. 播种时目标文件已存在就跳过，所以已有用户的 settings.json 与同名主题都不会被覆盖；
 * 3. scaffold 里的 settings.json 以当前上游默认 settings 为底稿、合并主题字段生成，
 *    这样酒馆版本升级后默认设置的新增字段不会因为宿主写死一份旧 settings 而丢失。
 *
 * 主题文件本身对已有用户也会播种（缺失才复制），保证主题列表里能选到它；
 * 用户删掉主题文件后 content.log 会阻止重复播种，不会强行塞回去。
 */
internal object DefaultThemeScaffold {

    /** bootstrap assets 里存放内置默认主题的目录名，copyNode 会把它同步到 bootstrapRoot 下。 */
    const val assetDirectoryName = "default-theme"

    private const val settingsFileName = "settings.json"
    private const val scaffoldIndexFileName = "index.json"
    private const val themesDirectoryName = "themes"

    /**
     * 将 [themeDirectory] 里的主题 JSON（取第一个 .json 文件）安装为默认主题。
     *
     * @param serverDir 酒馆 server 根目录（bootstrap/server），其下应已有 default/content/settings.json
     * @param themeDirectory APK 内置主题同步到的目录（bootstrapRoot/default-theme）
     * @return 是否成功写入 scaffold；server 尚未解包或主题文件缺失时返回 false，等待下次启动重试
     */
    fun install(serverDir: File, themeDirectory: File): Boolean {
        val defaultSettingsFile = File(serverDir, "default/content/$settingsFileName")
        if (!defaultSettingsFile.isFile) {
            // server source 还没解包（例如设置页提前触发 host 资产同步），本次先跳过。
            return false
        }

        val themeFile = themeDirectory.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".json", ignoreCase = true) }
            .sortedBy { it.name }
            .firstOrNull()
            ?: return false

        val themeJson = JSONObject(themeFile.readText())
        val themeName = themeJson.optString("name").trim().ifBlank { themeFile.nameWithoutExtension }
        val themeFileName = "$themeName.json"

        val scaffoldDir = File(serverDir, "default/scaffold")
        val scaffoldThemesDir = File(scaffoldDir, themesDirectoryName)
        scaffoldThemesDir.mkdirs()

        // 主题文件原样复制，文件名用主题名，与酒馆主题列表的识别方式一致。
        themeFile.copyTo(File(scaffoldThemesDir, themeFileName), overwrite = true)

        // 默认 settings：以上游默认 settings 为底稿，把主题字段合并进 power_user 并选中该主题。
        // 酒馆加载时会按 power_user.theme 再 applyTheme 一次，但 settings 里先存好实际生效值，
        // 即便用户之后删掉主题文件，界面也不会突然变回上游默认配色。
        val settingsJson = JSONObject(defaultSettingsFile.readText())
        val powerUser = settingsJson.optJSONObject("power_user") ?: JSONObject().also {
            settingsJson.put("power_user", it)
        }
        themeJson.keys().forEach { key ->
            if (key != "name") {
                powerUser.put(key, themeJson.get(key))
            }
        }
        powerUser.put("theme", themeName)

        // 默认 API 模式：聊天补全 + 自定义（兼容 OpenAI）来源。
        // 上游默认是 main_api="koboldhorde"、chat_completion_source="openai"，新用户容易搞错模式；
        // 这里只改 scaffold 播种的默认 settings，已有用户的 settings 不会被覆盖（见类注释）。
        settingsJson.put("main_api", "openai")
        val oaiSettings = settingsJson.optJSONObject("oai_settings") ?: JSONObject().also {
            settingsJson.put("oai_settings", it)
        }
        oaiSettings.put("chat_completion_source", "custom")

        File(scaffoldDir, settingsFileName).writeText(settingsJson.toString(4))

        writeScaffoldIndex(
            scaffoldDir = scaffoldDir,
            themeRelativePath = "$themesDirectoryName/$themeFileName"
        )
        return true
    }

    /**
     * 写入 scaffold/index.json。保留已有的其它登记项，只替换本宿主负责的 settings 与主题两项，
     * 避免覆盖将来其它 scaffold 内容的登记。
     */
    private fun writeScaffoldIndex(scaffoldDir: File, themeRelativePath: String) {
        val indexFile = File(scaffoldDir, scaffoldIndexFileName)
        val existingEntries = if (indexFile.isFile) {
            runCatching { JSONArray(indexFile.readText()) }.getOrDefault(JSONArray())
        } else {
            JSONArray()
        }

        val ownedFileNames = setOf(settingsFileName, themeRelativePath)
        val mergedEntries = JSONArray()
        for (index in 0 until existingEntries.length()) {
            val entry = existingEntries.optJSONObject(index) ?: continue
            if (entry.optString("filename") !in ownedFileNames) {
                mergedEntries.put(entry)
            }
        }
        // settings 必须排在主题之前登记不重要，但保持与上游 index.json 相同的顺序习惯。
        mergedEntries.put(
            JSONObject()
                .put("filename", settingsFileName)
                .put("type", "settings")
        )
        mergedEntries.put(
            JSONObject()
                .put("filename", themeRelativePath)
                .put("type", "theme")
        )
        indexFile.writeText(mergedEntries.toString(4))
    }
}
