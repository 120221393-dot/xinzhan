package com.jm.sillydroid.data.update

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * 通过 github.com 的 `/releases/latest` 重定向定位最新 Release，避开未认证
 * GitHub API（api.github.com）60 次/小时/IP 的限额——共享代理出口时该配额
 * 极易被耗尽并返回 403，而 github.com 本身不限流。
 *
 * 这里只放纯函数（URL 形态判断、Location 解析、tag -> artifact 名推导），
 * 方便 JVM 单测覆盖；真正的网络请求在 [AppUpdateRepositoryImpl]。
 */
internal object GitHubLatestReleaseRedirect {

    data class Target(val owner: String, val repo: String)

    // 发布命名规律（scripts/resolve-tavern-build-plan.sh）：
    //   release_tag   = <prefix>-v<host_version>-<tavern_tag>   例 xinzhan-v1.0.1.11-plignins-1
    //   artifact_name = <prefix>-android-v<host_version>-<tavern_tag>
    // 前缀不写死（xinzhan / xinzhan-lite / sillydroid 都符合），但要求 tag 严格
    // 符合「前缀-v数字开头」形态；不符合时返回 null，由调用方明确失败，
    // 避免拼出错误 URL 后拿到莫名其妙的 404。
    private val releaseTagPattern = Regex("^([A-Za-z0-9][A-Za-z0-9._-]*)-v([0-9][A-Za-z0-9._-]*)$")

    /** 判断元数据 URL 是否为 https://github.com/<owner>/<repo>/releases/latest 形态。 */
    fun parseReleasesLatestUrl(url: String): Target? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) &&
            !uri.scheme.equals("http", ignoreCase = true)
        ) {
            return null
        }
        if (!uri.host.equals("github.com", ignoreCase = true)) {
            return null
        }
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        if (segments.size != 4 || segments[2] != "releases" || segments[3] != "latest") {
            return null
        }
        return Target(owner = segments[0], repo = segments[1])
    }

    /**
     * 从重定向 Location（形如 https://github.com/<owner>/<repo>/releases/tag/<tag>）
     * 解析 tag。owner/repo 必须与请求目标一致，防止被重定向到其它仓库时误用。
     */
    fun parseTagFromLocation(location: String?, target: Target): String? {
        val raw = location?.trim().orEmpty()
        if (raw.isBlank()) {
            return null
        }
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (!uri.host.equals("github.com", ignoreCase = true)) {
            return null
        }
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotBlank() }
        if (segments.size != 5 || segments[2] != "releases" || segments[3] != "tag") {
            return null
        }
        if (!segments[0].equals(target.owner, ignoreCase = true) ||
            !segments[1].equals(target.repo, ignoreCase = true)
        ) {
            return null
        }
        val tag = runCatching {
            URLDecoder.decode(segments[4], StandardCharsets.UTF_8.name())
        }.getOrNull()?.trim().orEmpty()
        return tag.ifBlank { null }
    }

    /** tag -> artifact 名，如 xinzhan-v1.0.1.11-plignins-1 -> xinzhan-android-v1.0.1.11-plignins-1。 */
    fun deriveArtifactName(releaseTag: String): String? {
        val match = releaseTagPattern.matchEntire(releaseTag.trim()) ?: return null
        val (prefix, versionAndSuffix) = match.destructured
        return "$prefix-android-v$versionAndSuffix"
    }

    fun updateMetadataUrl(target: Target, releaseTag: String, artifactName: String): String {
        return assetDownloadUrl(target, releaseTag, "$artifactName.update.json")
    }

    fun assetDownloadUrl(target: Target, releaseTag: String, assetName: String): String {
        return "https://github.com/${target.owner}/${target.repo}/releases/download/$releaseTag/$assetName"
    }
}
