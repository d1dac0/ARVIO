package com.arflix.tv.ui.screens.collections

import com.arflix.tv.ui.screens.home.HOME_MOBILE_LANDSCAPE_CARD_WIDTH_DP
import com.arflix.tv.ui.screens.home.HOME_MOBILE_POSTER_CARD_WIDTH_DP
import com.arflix.tv.ui.screens.home.HOME_TV_LANDSCAPE_CARD_WIDTH_DP
import com.arflix.tv.ui.screens.home.HOME_TV_POSTER_CARD_WIDTH_DP

internal data class CollectionGridLayout(val columns: Int, val cardWidthDp: Int)

/** Share of a TV screen's width given to the poster grid; the preview panel takes the rest. */
internal const val COLLECTION_SIDE_GRID_FRACTION = 0.54f
internal const val COLLECTION_SIDE_GRID_COLUMNS = 4
internal const val COLLECTION_SIDE_GRID_START_DP = 42
internal const val COLLECTION_SIDE_GRID_END_DP = 14

/** TV layout with the preview beside the grid: four posters sized to fill the grid's share. */
internal fun collectionSideBySideLayout(containerWidthDp: Int): CollectionGridLayout {
    val gridWidth = (containerWidthDp * COLLECTION_SIDE_GRID_FRACTION).toInt()
    val gaps = (COLLECTION_SIDE_GRID_COLUMNS - 1) * 12
    val available = gridWidth - COLLECTION_SIDE_GRID_START_DP - COLLECTION_SIDE_GRID_END_DP - gaps
    return CollectionGridLayout(
        COLLECTION_SIDE_GRID_COLUMNS,
        (available / COLLECTION_SIDE_GRID_COLUMNS).coerceAtLeast(1)
    )
}

internal fun collectionGridLayout(containerWidthDp: Int, mobile: Boolean, posters: Boolean): CollectionGridLayout {
    val available = (containerWidthDp - if (mobile) 40 else 84).coerceAtLeast(1)
    val width = when {
        posters && mobile -> HOME_MOBILE_POSTER_CARD_WIDTH_DP
        posters -> HOME_TV_POSTER_CARD_WIDTH_DP
        mobile -> HOME_MOBILE_LANDSCAPE_CARD_WIDTH_DP
        else -> HOME_TV_LANDSCAPE_CARD_WIDTH_DP
    }.coerceAtMost(available)
    if (mobile) {
        // Touch grids use the available width; a phone must not become a half-empty single column.
        val minimumWidth = if (posters) 110 else 150
        val columns = ((available + 12) / (minimumWidth + 12)).coerceAtLeast(1)
        return CollectionGridLayout(columns, (available - (columns - 1) * 12) / columns)
    }
    return CollectionGridLayout(((available + 12) / (width + 12)).coerceAtLeast(1), width)
}
