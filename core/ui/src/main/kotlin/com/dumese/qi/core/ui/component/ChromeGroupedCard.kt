package com.dumese.qi.core.ui.component

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Position of an item inside a Chrome 145 / Material 3 Expressive segmented card group.
 */
enum class ChromeCardPosition {
    Single,
    First,
    Middle,
    Last,
}

/**
 * Returns the segmented rounded card shape matching Chrome 145 Settings/Lists:
 * 20.dp outer corners on group boundaries, 4.dp inner corners between items.
 */
fun chromeCardShape(position: ChromeCardPosition): RoundedCornerShape = when (position) {
    ChromeCardPosition.Single -> RoundedCornerShape(20.dp)
    ChromeCardPosition.First -> RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = 4.dp,
        bottomEnd = 4.dp,
    )
    ChromeCardPosition.Middle -> RoundedCornerShape(4.dp)
    ChromeCardPosition.Last -> RoundedCornerShape(
        topStart = 4.dp,
        topEnd = 4.dp,
        bottomStart = 20.dp,
        bottomEnd = 20.dp,
    )
}

/**
 * Convenience helper to map a list index and total size into a [ChromeCardPosition].
 */
fun chromeCardPosition(index: Int, count: Int): ChromeCardPosition = when {
    count <= 1 -> ChromeCardPosition.Single
    index <= 0 -> ChromeCardPosition.First
    index >= count - 1 -> ChromeCardPosition.Last
    else -> ChromeCardPosition.Middle
}
