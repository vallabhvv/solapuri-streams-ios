package top.iptv18.streams.feature.catalog

/** A category chip/row as shown to the user, including the virtual ones. [locked] = parental lock is active on it. */
data class CategoryItem(val id: String, val name: String, val locked: Boolean = false)
