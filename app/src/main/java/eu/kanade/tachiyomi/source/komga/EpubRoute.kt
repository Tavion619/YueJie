package eu.kanade.tachiyomi.source.komga

// Local fragment only; never include it in Komga API paths.
private val bookPath = Regex("/api/v1/books/[A-Za-z0-9_-]+")
private const val EPUB = "#yuejie-epub"

internal fun isKomgaEpub(url: String) = url.endsWith(EPUB) && bookPath.matches(url.removeSuffix(EPUB))

internal fun KomgaBookDto.readerPath(): String {
    val path = "/api/v1/books/$id"
    val epub = media.mediaProfile.equals("EPUB", true) ||
        media.mediaType.equals("application/epub+zip", true) ||
        (media.mediaProfile.isNullOrBlank() && name.endsWith(".epub", true))
    return if (epub && !(media.epubDivinaCompatible && media.pagesCount > 0)) path + EPUB else path
}
