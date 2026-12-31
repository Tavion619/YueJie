package eu.kanade.tachiyomi.source.komga

import kotlinx.serialization.Serializable

/**
 * Response of `GET /api/v1/series`.
 */
@Serializable
data class KomgaSeriesPageDto(
    val content: List<KomgaSeriesDto>,
    val totalPages: Int = 0,
    val totalElements: Int = -1,
    val number: Int = -1,
    val last: Boolean? = null,
)

internal class ShelfSnapshot {
    val memberships = mutableMapOf<String, String>()
    val counts = mutableMapOf<String, Int>()
    private var totals: Pair<Int, Int>? = null

    fun append(page: Int, result: KomgaSeriesPageDto, more: Boolean) {
        val current = result.totalPages to result.totalElements
        require(totals == null || totals == current)
        totals = current
        require(result.number == -1 || result.number == page - 1)
        require(result.totalPages >= 0 && result.totalElements >= -1)
        require(result.last == null || result.last != more)
        require(result.content.isNotEmpty() || (!more && result.totalElements == memberships.size))
        for (series in result.content) {
            val url = "/api/v1/series/${series.id}"
            require(series.id.isNotBlank() && url !in memberships)
            memberships[url] = series.libraryId
            counts[url] = series.booksCount
        }
        if (result.totalElements >= 0) {
            require(if (more) memberships.size < result.totalElements else memberships.size == result.totalElements)
        }
    }
}

@Serializable
data class KomgaMediaLibrary(val id: String, val name: String)

@Serializable
data class MediaIndex(val names: Map<String, String>, val series: Map<String, String>)

@Serializable
data class KomgaSeriesDto(
    val id: String,
    val libraryId: String = "",
    val name: String = "",
    val booksCount: Int = 0,
    val lastModified: String? = null,
    val metadata: KomgaSeriesMetadataDto = KomgaSeriesMetadataDto(),
    val booksMetadata: KomgaBooksMetadataDto = KomgaBooksMetadataDto(),
)

@Serializable
data class KomgaSeriesMetadataDto(
    val status: String? = null,
    val title: String? = null,
    val summary: String? = null,
    val readingDirection: String? = null,
    val publisher: String? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
)

@Serializable
data class KomgaBooksMetadataDto(
    val authors: List<KomgaAuthorDto> = emptyList(),
    val tags: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
)

@Serializable
data class KomgaAuthorDto(
    val name: String = "",
    val role: String = "",
)

/**
 * Response of `GET /api/v1/series/{seriesId}/books`.
 */
@Serializable
data class KomgaBookListDto(
    val content: List<KomgaBookDto> = emptyList(),
)

@Serializable
data class KomgaBookDto(
    val id: String,
    val seriesId: String = "",
    val name: String = "",
    val number: Int = 0,
    val created: String? = null,
    val lastModified: String? = null,
    val media: KomgaBookMediaDto = KomgaBookMediaDto(),
    val metadata: KomgaBookMetadataDto = KomgaBookMetadataDto(),
)

@Serializable
data class KomgaBookMediaDto(
    val mediaType: String? = null,
    val pagesCount: Int = 0,
    val mediaProfile: String? = null,
    val epubDivinaCompatible: Boolean = false,
    val status: String? = null,
)

@Serializable
data class KomgaBookMetadataDto(
    val title: String? = null,
    val number: String? = null,
    val numberSort: Double? = null,
    val releaseDate: String? = null,
    val authors: List<KomgaAuthorDto> = emptyList(),
)

/**
 * Element of `GET /api/v1/books/{bookId}/pages`.
 */
@Serializable
data class KomgaBookPageDto(
    val number: Int,
    val fileName: String = "",
    val mediaType: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

/**
 * Response of `GET /api/v2/users/me`.
 */
@Serializable
data class KomgaUserDto(
    val email: String = "",
)
