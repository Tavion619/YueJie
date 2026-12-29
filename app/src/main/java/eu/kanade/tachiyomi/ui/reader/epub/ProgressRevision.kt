package eu.kanade.tachiyomi.ui.reader.epub

import java.time.Instant

internal fun sameRevision(a: String?, b: String): Boolean = a == b ||
    runCatching { Instant.parse(a) == Instant.parse(b) }.getOrDefault(false)

internal fun requiresChoice(
    pending: Boolean,
    known: String?,
    modified: String,
    newer: Boolean,
    canMove: Boolean,
): Boolean = (pending && !sameRevision(known, modified)) || (newer && !canMove)
