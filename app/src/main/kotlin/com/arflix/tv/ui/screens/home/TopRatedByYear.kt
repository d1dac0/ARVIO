package com.arflix.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.arflix.tv.R
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.repository.TOP_RATED_BY_YEAR_MIN_YEAR
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import kotlinx.coroutines.delay

internal const val TOP_RATED_BY_YEAR_CATEGORY_ID = "top_rated_by_year"

internal fun topRatedYearTabs(selectedYear: Int, currentYear: Int): List<Int> =
    listOf(selectedYear - 1, selectedYear, selectedYear + 1)
        .filter { it in TOP_RATED_BY_YEAR_MIN_YEAR..currentYear }
        .distinct()

internal fun moveTopRatedYearCandidate(candidateYear: Int, increment: Int, currentYear: Int): Int =
    (candidateYear + increment).coerceIn(TOP_RATED_BY_YEAR_MIN_YEAR, currentYear)

internal fun withTopRatedByYearRow(
    categories: List<Category>,
    items: List<MediaItem>
): List<Category> {
    val withoutRow = categories.filterNot { it.id == TOP_RATED_BY_YEAR_CATEGORY_ID }.toMutableList()
    val lastTrendingIndex = withoutRow.indexOfLast {
        it.id == "trending_movies" || it.id == "trending_tv" || it.id == "trending_series" || it.id == "trending_anime"
    }
    val insertionIndex = if (lastTrendingIndex >= 0) lastTrendingIndex + 1 else withoutRow.size.coerceAtMost(3)
    withoutRow.add(
        insertionIndex,
        Category(
            id = TOP_RATED_BY_YEAR_CATEGORY_ID,
            title = "Top Rated by Year",
            items = items
        )
    )
    return withoutRow
}

/** Years offered by the picker, newest first. */
internal fun topRatedYearOptions(currentYear: Int): List<Int> =
    (currentYear downTo TOP_RATED_BY_YEAR_MIN_YEAR).toList()

/** First visible row that keeps [candidateYear] two rows below the top of the open picker. */
internal fun topRatedYearPickerScrollIndex(candidateYear: Int, currentYear: Int): Int =
    (currentYear - candidateYear - TOP_RATED_YEAR_PICKER_LEAD_ROWS).coerceAtLeast(0)

private const val TOP_RATED_YEAR_PICKER_LEAD_ROWS = 2
private const val TOP_RATED_YEAR_PICKER_VISIBLE_ROWS = 7
private const val TOP_RATED_YEAR_PICKER_PAGE = 10
private val TopRatedYearPickerRowHeight = 40.dp
private val TopRatedYearAccent = Color(0xFFFFCD3C)

private fun isSelectKey(key: Key): Boolean =
    key == Key.Enter || key == Key.DirectionCenter || key == Key.NumPadEnter

@Composable
internal fun TopRatedByYearSelector(
    selectedYear: Int,
    currentYear: Int,
    isFocused: Boolean,
    onYearSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null
) {
    val selectorDescription = stringResource(R.string.home_top_rated_by_year_selector)
    var localExpanded by remember { mutableStateOf(false) }
    val menuExpanded = expanded ?: localExpanded
    fun setExpanded(value: Boolean) {
        if (expanded == null) localExpanded = value
        onExpandedChange?.invoke(value)
    }
    var anchorHeightPx by remember { mutableStateOf(0) }
    Box(
        modifier = Modifier
            .testTag("top_rated_by_year_selector")
            .semantics { contentDescription = selectorDescription }
            .onSizeChanged { anchorHeightPx = it.height },
    ) {
        val shape = RoundedCornerShape(8.dp)
        Row(
            modifier = modifier
                .testTag("top_rated_by_year_dropdown")
                .background(Color.White.copy(alpha = if (isFocused) 0.18f else 0.1f), shape)
                .then(if (isFocused) Modifier.border(2.dp, TopRatedYearAccent, shape) else Modifier)
                .onPreviewKeyEvent { event ->
                    if (!isSelectKey(event.key)) return@onPreviewKeyEvent false
                    // Open only, and only on a fresh press: a held OK repeats KeyDown and
                    // used to flip the picker open and shut.
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        setExpanded(true)
                    }
                    true
                }
                .clickable { setExpanded(true) }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedYear.toString(),
                style = ArflixTypography.label.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
            Text(text = "▾", style = ArflixTypography.label, color = Color.White)
        }
        if (menuExpanded) {
            TopRatedYearPickerPopup(
                selectedYear = selectedYear,
                currentYear = currentYear,
                anchorHeightPx = anchorHeightPx,
                onDismiss = { setExpanded(false) },
                onYearSelected = { year ->
                    setExpanded(false)
                    onYearSelected(year)
                }
            )
        }
    }
}

/**
 * The open year list. It owns the D-pad itself instead of relying on focus search between
 * rows: the list is one focus target, Up and Down move a highlighted candidate year, and OK
 * applies it. Touch scrolls the list and taps a year.
 */
@Composable
private fun TopRatedYearPickerPopup(
    selectedYear: Int,
    currentYear: Int,
    anchorHeightPx: Int,
    onDismiss: () -> Unit,
    onYearSelected: (Int) -> Unit
) {
    val years = remember(currentYear) { topRatedYearOptions(currentYear) }
    val gapPx = with(LocalDensity.current) { 4.dp.roundToPx() }
    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(0, anchorHeightPx + gapPx),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        var candidateYear by remember {
            mutableStateOf(selectedYear.coerceIn(TOP_RATED_BY_YEAR_MIN_YEAR, currentYear))
        }
        // The press that opened the picker is still held when it appears; only a press that
        // starts inside the picker may apply a year.
        var selectArmed by remember { mutableStateOf(false) }
        var hasFocus by remember { mutableStateOf(false) }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = topRatedYearPickerScrollIndex(candidateYear, currentYear)
        )
        val focusRequester = remember { FocusRequester() }
        val popupView = LocalView.current
        LaunchedEffect(Unit) {
            repeat(20) {
                if (hasFocus) return@LaunchedEffect
                popupView.requestFocus()
                runCatching { focusRequester.requestFocus() }
                delay(50)
            }
        }
        LaunchedEffect(candidateYear) {
            listState.scrollToItem(topRatedYearPickerScrollIndex(candidateYear, currentYear))
        }
        val shape = RoundedCornerShape(10.dp)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .testTag("top_rated_by_year_menu")
                .width(132.dp)
                .height(TopRatedYearPickerRowHeight * TOP_RATED_YEAR_PICKER_VISIBLE_ROWS)
                .clip(shape)
                .background(Color(0xFF1B1B1F), shape)
                .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                .focusRequester(focusRequester)
                .onFocusChanged { hasFocus = it.hasFocus }
                .onPreviewKeyEvent { event ->
                    val isDown = event.type == KeyEventType.KeyDown
                    // The list runs newest to oldest, so Down and Right are earlier years.
                    val step = when (event.key) {
                        Key.DirectionDown -> -1
                        Key.DirectionUp -> 1
                        Key.DirectionRight -> -TOP_RATED_YEAR_PICKER_PAGE
                        Key.DirectionLeft -> TOP_RATED_YEAR_PICKER_PAGE
                        else -> 0
                    }
                    when {
                        step != 0 -> {
                            if (isDown) candidateYear = moveTopRatedYearCandidate(candidateYear, step, currentYear)
                            true
                        }
                        isSelectKey(event.key) -> {
                            if (isDown) {
                                if (event.nativeKeyEvent.repeatCount == 0) selectArmed = true
                            } else if (selectArmed) {
                                onYearSelected(candidateYear)
                            }
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
        ) {
            items(years, key = { it }) { year ->
                val isCandidate = year == candidateYear
                Box(
                    modifier = Modifier
                        .testTag("top_rated_by_year_$year")
                        .fillMaxWidth()
                        .height(TopRatedYearPickerRowHeight)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .background(if (isCandidate) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
                        // Not clickable(): rows stay out of D-pad focus, the list owns it.
                        .pointerInput(year) { detectTapGestures { onYearSelected(year) } },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = year.toString(),
                        style = ArflixTypography.label.copy(
                            fontSize = 14.sp,
                            fontWeight = if (isCandidate || year == selectedYear) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = when {
                            isCandidate -> Color(0xFF111114)
                            year == selectedYear -> TopRatedYearAccent
                            else -> Color.White.copy(alpha = 0.85f)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun TopRatedByYearEmptyMessage(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.home_top_rated_by_year_empty),
        style = ArflixTypography.body,
        color = TextSecondary,
        modifier = modifier
            .testTag("top_rated_by_year_empty")
            .padding(vertical = 22.dp)
    )
}
