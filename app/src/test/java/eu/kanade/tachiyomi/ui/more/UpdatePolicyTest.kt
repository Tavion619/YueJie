package eu.kanade.tachiyomi.ui.more

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tachiyomi.data.release.GitHubAsset
import tachiyomi.data.release.GithubRelease
import tachiyomi.data.release.ReleaseServiceImpl
import tachiyomi.domain.release.interactor.GetApplicationRelease

class UpdatePolicyTest {
    private val repo = "Tavion619/YueJie"
    private val args = GetApplicationRelease.Arguments(false, false, 0, "1.1.0-beta01", repo, fast = true)
    private val base = "https://github.com/$repo/releases"

    private fun release(tag: String, variant: String = "fast"): GithubRelease {
        val prefix = "YueJie-${tag.removePrefix("v")}-$variant"
        val names = listOf("$prefix-universal.apk", "$prefix-arm64-v8a.apk", "SHA256SUMS")
        return GithubRelease(
            tag,
            prerelease = variant == "fast",
            releaseLink = "$base/tag/$tag",
            assets = names.map { GitHubAsset(it, "$base/download/$tag/$it") },
        )
    }

    private val beta = release("v1.1.0-beta02")
    private val stable = release("v1.1.0", "release")
    private val arm = listOf("arm64-v8a")

    @Test
    fun requireExactUniqueManifestEntry() {
        val name = beta.assets.first().name
        val hash = "a".repeat(64)
        val entry = "$hash  $name"
        assertEquals(hash, expectedApkHash("$hash  other.apk\r\n$entry\r\n", name))
        listOf("", "$entry\n$entry", "$hash  other  $name", "abc  $name", "$entry.bak").forEach {
            org.junit.jupiter.api.Assertions.assertTrue(runCatching { expectedApkHash(it, name) }.isFailure)
        }
    }

    @Test
    fun selectHighestCompatibleChannel() {
        val entries = listOf(stable, release("v1.1.0-beta10"), beta)
        val result = ReleaseServiceImpl.selectRelease(entries, args, arm)
        assertEquals("v1.1.0-beta10", result?.version)
        assertEquals("YueJie-1.1.0-beta10-fast-arm64-v8a.apk", result?.downloadLink?.substringAfterLast('/'))
        val normal = args.copy(fast = false, versionName = "1.0.0")
        assertEquals(stable.version, ReleaseServiceImpl.selectRelease(entries, normal, arm)?.version)
    }

    @Test
    fun rejectDraftMismatchedLinksAndMissingManifest() {
        val invalid = listOf(
            beta.copy(draft = true),
            beta.copy(releaseLink = "$base/tag/wrong"),
            beta.copy(assets = beta.assets.dropLast(1)),
            beta.copy(assets = beta.assets.map { it.copy(downloadLink = it.downloadLink + "?other") }),
            beta.copy(prerelease = false),
            stable,
        )
        invalid.forEach { assertNull(ReleaseServiceImpl.selectRelease(listOf(it), args, arm)) }
    }

    @Test
    fun incompatibleArchitectureNeedsUniversal() {
        val abi = listOf("x86_64")
        val result = ReleaseServiceImpl.selectRelease(listOf(beta), args, abi)
        assertEquals(beta.assets.first().downloadLink, result?.downloadLink)
        val onlyArm = beta.copy(assets = beta.assets.drop(1))
        assertNull(ReleaseServiceImpl.selectRelease(listOf(onlyArm), args, abi))
    }
}
