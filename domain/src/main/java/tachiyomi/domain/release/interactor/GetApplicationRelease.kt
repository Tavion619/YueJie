package tachiyomi.domain.release.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

@Inject
class GetApplicationRelease(
    private val service: ReleaseService,
) {
    suspend fun await(arguments: Arguments): Result {
        val release = service.latest(arguments) ?: return Result.NoNewUpdate

        // Check if latest version is different from current version
        val isNewVersion = isNewVersion(
            arguments.isNightly,
            arguments.commitCount,
            arguments.versionName,
            release.version,
        )
        return when {
            isNewVersion -> Result.NewUpdate(release)
            else -> Result.NoNewUpdate
        }
    }

    private fun isNewVersion(
        isNightly: Boolean,
        commitCount: Int,
        versionName: String,
        versionTag: String,
    ): Boolean {
        if (isNightly) return (versionTag.removePrefix("r").toIntOrNull() ?: return false) > commitCount
        return newerRelease(versionTag, versionName)
    }

    data class Arguments(
        val isFoss: Boolean,
        val isNightly: Boolean,
        val commitCount: Int,
        val versionName: String,
        val repository: String,
        val forceCheck: Boolean = false,
        val fast: Boolean = false,
    )

    sealed interface Result {
        data class NewUpdate(val release: Release) : Result
        data object NoNewUpdate : Result
        data object OsTooOld : Result
    }
}

fun newerRelease(candidate: String, current: String): Boolean {
    fun parts(value: String): List<Int>? {
        val pattern = Regex("""v?([0-9]+)\.([0-9]+)\.([0-9]+)(?:-beta([0-9]+))?""")
        val match = pattern.matchEntire(value) ?: return null
        return match.groupValues.drop(1).map { if (it.isEmpty()) Int.MAX_VALUE else it.toIntOrNull() ?: return null }
    }
    val next = parts(candidate) ?: return false
    val installed = parts(current) ?: return false
    for (i in next.indices) if (next[i] != installed[i]) return next[i] > installed[i]
    return false
}
