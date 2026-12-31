package tachiyomi.data.release

import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.interactor.newerRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReleaseServiceImpl(
    private val networkService: NetworkHelper,
    private val json: Json,
) : ReleaseService {

    override suspend fun latest(arguments: GetApplicationRelease.Arguments): Release? {
        val releases = withContext(Dispatchers.IO) {
            with(json) {
                networkService.client
                    .newCall(GET("https://api.github.com/repos/${arguments.repository}/releases?per_page=30"))
                    .awaitSuccess()
                    .parseAs<List<GithubRelease>>()
            }
        }
        return selectRelease(releases, arguments, Build.SUPPORTED_ABIS.toList())
    }

    companion object {
        fun selectRelease(
            releases: List<GithubRelease>,
            arguments: GetApplicationRelease.Arguments,
            abis: List<String>,
        ): Release? {
            val (release, downloadLink) = releases.asSequence().filter {
                !it.draft && it.prerelease == arguments.fast && it.version.contains("-beta") == arguments.fast &&
                    it.releaseLink == "https://github.com/${arguments.repository}/releases/tag/${it.version}" &&
                    newerRelease(it.version, arguments.versionName)
            }.mapNotNull { item ->
                val variant = if (arguments.fast) "fast" else "release"
                val prefix = "YueJie-${item.version.removePrefix("v")}-$variant-"
                val root = "https://github.com/${arguments.repository}/releases/download/${item.version}/"
                if (item.assets.none { it.name == "SHA256SUMS" && it.downloadLink == root + it.name }) {
                    return@mapNotNull null
                }
                val asset = (abis + "universal").firstNotNullOfOrNull { abi ->
                    item.assets.firstOrNull { it.name == "$prefix$abi.apk" && it.downloadLink == root + it.name }
                }
                asset?.let { item to it.downloadLink }
            }.reduceOrNull { best, next ->
                if (newerRelease(next.first.version, best.first.version)) next else best
            } ?: return null

            val notes = release.info.orEmpty().substringBeforeLast("<!-->")
            return Release(
                version = release.version,
                info = notes.replace(gitHubUsernameMentionRegex) { mention ->
                    "[${mention.value}](https://github.com/${mention.value.substring(1)})"
                },
                releaseLink = release.releaseLink,
                downloadLink = downloadLink,
            )
        }

        /**
         * Regular expression that matches a mention to a valid GitHub username, like it's
         * done in GitHub Flavored Markdown. It follows these constraints:
         *
         * - Alphanumeric with single hyphens (no consecutive hyphens)
         * - Cannot begin or end with a hyphen
         * - Max length of 39 characters
         *
         * Reference: https://stackoverflow.com/a/30281147
         */
        private val gitHubUsernameMentionRegex = """\B@([a-z0-9](?:-(?=[a-z0-9])|[a-z0-9]){0,38}(?<=[a-z0-9]))"""
            .toRegex(RegexOption.IGNORE_CASE)
    }
}
