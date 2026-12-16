package top.iptv18.streams.core.model

/** Virtual categories shown before the provider's own categories. */
object CategoryIds {
    const val ALL = "__all__"
    const val FAVORITES = "__favorites__"
    const val RECENT = "__recent__"
    /** Movies / shows saved to "My list" (separate from favourites). */
    const val MYLIST = "__mylist__"
    /** Favourites of every playlist together. */
    const val ALL_FAVORITES = "__all_favorites__"
    /** Items without a category in the source. */
    const val UNCATEGORIZED = "__none__"

    fun isVirtual(id: String) = id == ALL || id == FAVORITES || id == RECENT || id == MYLIST || id == ALL_FAVORITES
}
