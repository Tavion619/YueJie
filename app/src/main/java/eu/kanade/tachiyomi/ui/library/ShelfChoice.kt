package eu.kanade.tachiyomi.ui.library

internal data class ShelfChoice(val sort: Int, val filter: Int) {
    val code get() = if (filter == 0 || sort == 0) sort + filter else filter * 10 + sort
    val activeCount get() = (if (sort == 0) 0 else 1) + (if (filter == 0) 0 else 1)

    fun selected(index: Int) = if (index == 0) code == 0 else index == sort || index == filter

    fun toggle(index: Int) = when (index) {
        1, 2 -> copy(sort = if (sort == index) 0 else index)
        3, 4 -> copy(filter = if (filter == index) 0 else index)
        else -> ShelfChoice(0, 0)
    }

    companion object {
        fun from(code: Int) = when (code) {
            1, 2 -> ShelfChoice(code, 0)
            3, 4 -> ShelfChoice(0, code)
            31, 32, 41, 42 -> ShelfChoice(code % 10, code / 10)
            else -> ShelfChoice(0, 0)
        }
    }
}
