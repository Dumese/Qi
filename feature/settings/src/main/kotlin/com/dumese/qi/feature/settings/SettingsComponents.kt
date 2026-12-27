package com.dumese.qi.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dumese.qi.core.model.ClearDataType
import com.dumese.qi.core.model.ClearTimeRange
import com.dumese.qi.core.model.LocationSitePolicy
import com.dumese.qi.core.model.PermissionPolicy
import com.dumese.qi.core.model.ThemeMode
import com.dumese.qi.core.model.WebDarkMode
import com.dumese.qi.core.designsystem.theme.QiShapes
import com.dumese.qi.core.designsystem.theme.qiCardContainer
import com.dumese.qi.core.designsystem.theme.qiPillContainer
import com.dumese.qi.core.designsystem.theme.tabularNumbers
import com.dumese.qi.core.ui.component.ChromeCardPosition
import com.dumese.qi.core.ui.component.QiAlertDialog
import com.dumese.qi.core.ui.component.QiSectionHeader
import com.dumese.qi.core.ui.component.QiSegmentedButtonRow
import com.dumese.qi.core.ui.component.chromeCardShape
import kotlin.math.roundToInt

@Composable
internal fun SectionHeader(title: String, isFirst: Boolean = false) {
    QiSectionHeader(title = title, isFirst = isFirst)
}

@Composable
internal fun ChevronIcon() {
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingIconTile(
    icon: ImageVector,
    muted: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(
                color = MaterialTheme.qiPillContainer,
                shape = QiShapes.Tile,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (muted) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun highlightedSettingTitle(
    title: String,
    highlightIndices: Set<Int>,
    highlightColor: Color,
): AnnotatedString {
    if (highlightIndices.isEmpty()) return AnnotatedString(title)
    return buildAnnotatedString {
        append(title)
        highlightIndices.forEach { idx ->
            if (idx in title.indices) {
                addStyle(
                    style = SpanStyle(
                        color = highlightColor,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    start = idx,
                    end = idx + 1,
                )
            }
        }
    }
}

@Composable
internal fun ChromeSettingCardRow(
    position: ChromeCardPosition,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    icon: ImageVector? = null,
    muted: Boolean = false,
    highlightIndices: Set<Int> = emptySet(),
) {
    val shape = chromeCardShape(position)
    val hasIcon = icon != null
    val highlightColor = MaterialTheme.colorScheme.primary
    val titleText = remember(title, highlightIndices, highlightColor) {
        highlightedSettingTitle(title, highlightIndices, highlightColor)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = MaterialTheme.qiCardContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(
                    start = if (hasIcon) 16.dp else 20.dp,
                    end = if (hasIcon) 16.dp else 20.dp,
                    top = if (hasIcon) 12.dp else 14.dp,
                    bottom = if (hasIcon) 12.dp else 14.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                SettingIconTile(icon = icon, muted = muted)
                Spacer(modifier = Modifier.width(14.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (muted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailing()
            }
        }
    }
}

@Composable
internal fun ChromeSettingSwitchRow(
    position: ChromeCardPosition,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    highlightIndices: Set<Int> = emptySet(),
) {
    ChromeSettingCardRow(
        position = position,
        title = title,
        subtitle = subtitle,
        onClick = if (enabled) {
            { onCheckedChange(!checked) }
        } else {
            null
        },
        icon = icon,
        muted = !enabled,
        highlightIndices = highlightIndices,
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        },
    )
}

@Composable
internal fun ChromeSettingSliderRow(
    position: ChromeCardPosition,
    titleProvider: @Composable (Int) -> String,
    value: Int,
    valueRange: IntRange,
    onValueCommit: (Int) -> Unit,
    icon: ImageVector? = null,
    subtitle: String? = null,
    highlightIndices: Set<Int> = emptySet(),
) {
    val shape = chromeCardShape(position)
    val hasIcon = icon != null
    // 拖动过程仅更新局部 SliderState，松手后才写入 DataStore，避免高频磁盘 IO
    val sliderState = remember(valueRange) {
        SliderState(
            value = value.toFloat(),
            steps = (valueRange.last - valueRange.first - 1).coerceAtLeast(0),
            trackRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
        )
    }
    LaunchedEffect(value) {
        if (sliderState.value.roundToInt() != value) {
            sliderState.value = value.toFloat()
        }
    }
    val rawTitle = titleProvider(sliderState.value.roundToInt().coerceIn(valueRange))
    val highlightColor = MaterialTheme.colorScheme.primary
    val titleText = remember(rawTitle, highlightIndices, highlightColor) {
        highlightedSettingTitle(rawTitle, highlightIndices, highlightColor)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = shape,
        color = MaterialTheme.qiCardContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (hasIcon) 16.dp else 20.dp,
                    end = if (hasIcon) 16.dp else 20.dp,
                    top = if (hasIcon) 12.dp else 14.dp,
                    bottom = 6.dp,
                ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    SettingIconTile(icon = icon)
                    Spacer(modifier = Modifier.width(14.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.bodyLarge.tabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Slider(
                state = sliderState,
                onValueChange = { sliderState.value = it },
                onValueChangeFinished = {
                    val committed = sliderState.value.roundToInt().coerceIn(valueRange)
                    if (committed != value) onValueCommit(committed)
                },
            )
        }
    }
}

@Composable
internal fun AccessibleCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                onValueChange = onCheckedChange,
                role = Role.Checkbox,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(text = label, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
internal fun TriStateSegmentedField(
    label: String,
    value: Boolean?,
    onValueChange: (Boolean?) -> Unit,
) {
    val options = listOf(null, true, false)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        QiSegmentedButtonRow(
            options = options,
            selectedOption = value,
            onSelect = onValueChange,
            label = { optValue ->
                when (optValue) {
                    null -> stringResource(R.string.settings_site_follow_global)
                    true -> stringResource(R.string.settings_on)
                    false -> stringResource(R.string.settings_off)
                }
            },
        )
    }
}

@Composable
internal fun PermissionPolicyField(
    label: String,
    value: PermissionPolicy,
    onValueChange: (PermissionPolicy) -> Unit,
) {
    val options = listOf(
        PermissionPolicy.Ask,
        PermissionPolicy.Allow,
        PermissionPolicy.Deny,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        QiSegmentedButtonRow(
            options = options,
            selectedOption = value,
            onSelect = onValueChange,
            label = { policy ->
                when (policy) {
                    PermissionPolicy.Ask -> stringResource(R.string.settings_permission_ask)
                    PermissionPolicy.Allow -> stringResource(R.string.settings_permission_allow)
                    PermissionPolicy.Deny -> stringResource(R.string.settings_permission_deny)
                }
            },
        )
    }
}

@Composable
internal fun OptionDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    QiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                options.forEachIndexed { idx, label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = idx == selectedIndex,
                                onClick = { onSelect(idx) },
                                role = Role.RadioButton,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = idx == selectedIndex, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> stringResource(R.string.settings_theme_system)
    ThemeMode.Light -> stringResource(R.string.settings_theme_light)
    ThemeMode.Dark -> stringResource(R.string.settings_theme_dark)
}

@Composable
internal fun webDarkModeLabel(mode: WebDarkMode): String = when (mode) {
    WebDarkMode.FollowApp -> stringResource(R.string.settings_web_dark_follow)
    WebDarkMode.ForceDark -> stringResource(R.string.settings_on)
    WebDarkMode.Off -> stringResource(R.string.settings_off)
}

@Composable
internal fun clearTimeRangeLabel(range: ClearTimeRange): String = when (range) {
    ClearTimeRange.LastHour -> stringResource(R.string.settings_range_last_hour)
    ClearTimeRange.Today -> stringResource(R.string.settings_range_today)
    ClearTimeRange.All -> stringResource(R.string.settings_range_all)
}

@Composable
internal fun clearDataTypeLabel(type: ClearDataType): String = when (type) {
    ClearDataType.History -> stringResource(R.string.settings_clear_history)
    ClearDataType.CookiesAndSiteData -> stringResource(R.string.settings_clear_cookies)
    ClearDataType.Cache -> stringResource(R.string.settings_clear_cache)
    ClearDataType.DownloadRecords -> stringResource(R.string.settings_clear_downloads)
}

@Composable
internal fun locationPolicyLabel(policy: LocationSitePolicy): String = when (policy) {
    LocationSitePolicy.UseGlobal -> stringResource(R.string.settings_site_loc_global)
    LocationSitePolicy.UseProfile -> stringResource(R.string.settings_site_loc_profile)
    LocationSitePolicy.UseReal -> stringResource(R.string.settings_site_loc_real)
    LocationSitePolicy.Block -> stringResource(R.string.settings_site_loc_block)
}

internal fun matchLocaleOptionIndex(rawTag: String): Int {
    val tag = rawTag.lowercase()
    return when {
        tag.isBlank() -> 0
        tag.startsWith("en") -> 1
        tag.startsWith("zh-cn") || tag.startsWith("zh-hans") -> 2
        tag.startsWith("zh-tw") || tag.startsWith("zh-hk") || tag.startsWith("zh-hant") -> 3
        tag.startsWith("ja") -> 4
        else -> 0
    }
}

@Composable
internal fun currentLanguageLabel(): String {
    return when (matchLocaleOptionIndex(AppCompatDelegate.getApplicationLocales().toLanguageTags())) {
        1 -> "English"
        2 -> "简体中文"
        3 -> "繁體中文"
        4 -> "日本語"
        else -> stringResource(R.string.settings_language_system)
    }
}
