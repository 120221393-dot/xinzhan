package com.jm.sillydroid.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubLatestReleaseRedirectTest {

    private val target = GitHubLatestReleaseRedirect.Target(owner = "120221393-dot", repo = "xinzhan")

    @Test
    fun parsesReleasesLatestUrl() {
        assertEquals(
            target,
            GitHubLatestReleaseRedirect.parseReleasesLatestUrl(
                "https://github.com/120221393-dot/xinzhan/releases/latest"
            )
        )
    }

    @Test
    fun rejectsNonLatestUrls() {
        // 旧 GitHub API 形态与站点 latest.json 不应走重定向路径。
        assertNull(
            GitHubLatestReleaseRedirect.parseReleasesLatestUrl(
                "https://api.github.com/repos/120221393-dot/xinzhan/releases?per_page=15"
            )
        )
        assertNull(
            GitHubLatestReleaseRedirect.parseReleasesLatestUrl(
                "https://sd.jlmaster.online/api/releases/latest.json"
            )
        )
        assertNull(
            GitHubLatestReleaseRedirect.parseReleasesLatestUrl(
                "https://github.com/120221393-dot/xinzhan/releases"
            )
        )
    }

    @Test
    fun parsesTagFromRedirectLocation() {
        assertEquals(
            "xinzhan-v1.0.1.11-plignins-1",
            GitHubLatestReleaseRedirect.parseTagFromLocation(
                "https://github.com/120221393-dot/xinzhan/releases/tag/xinzhan-v1.0.1.11-plignins-1",
                target
            )
        )
    }

    @Test
    fun rejectsLocationForOtherRepository() {
        assertNull(
            GitHubLatestReleaseRedirect.parseTagFromLocation(
                "https://github.com/120221393-dot/xinzhan-lite/releases/tag/xinzhan-lite-v1.0.1.13-plignins-1",
                target
            )
        )
        assertNull(GitHubLatestReleaseRedirect.parseTagFromLocation(null, target))
        assertNull(GitHubLatestReleaseRedirect.parseTagFromLocation("", target))
    }

    @Test
    fun derivesArtifactNameFromTag() {
        assertEquals(
            "xinzhan-android-v1.0.1.11-plignins-1",
            GitHubLatestReleaseRedirect.deriveArtifactName("xinzhan-v1.0.1.11-plignins-1")
        )
        // Lite 等同规律命名同样成立，前缀不写死。
        assertEquals(
            "xinzhan-lite-android-v1.0.1.13-plignins-1",
            GitHubLatestReleaseRedirect.deriveArtifactName("xinzhan-lite-v1.0.1.13-plignins-1")
        )
    }

    @Test
    fun rejectsTagOutsideNamingConvention() {
        assertNull(GitHubLatestReleaseRedirect.deriveArtifactName("v1.0.1.11"))
        assertNull(GitHubLatestReleaseRedirect.deriveArtifactName("release-2026"))
        assertNull(GitHubLatestReleaseRedirect.deriveArtifactName("xinzhan-vNext"))
    }

    @Test
    fun buildsMetadataAndApkDownloadUrls() {
        val tag = "xinzhan-v1.0.1.11-plignins-1"
        val artifact = "xinzhan-android-v1.0.1.11-plignins-1"
        assertEquals(
            "https://github.com/120221393-dot/xinzhan/releases/download/$tag/$artifact.update.json",
            GitHubLatestReleaseRedirect.updateMetadataUrl(target, tag, artifact)
        )
        assertEquals(
            "https://github.com/120221393-dot/xinzhan/releases/download/$tag/$artifact.apk",
            GitHubLatestReleaseRedirect.assetDownloadUrl(target, tag, "$artifact.apk")
        )
    }
}
