package com.dumese.qi.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WifiLock
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.dumese.qi.core.model.SearchEngine
import com.dumese.qi.core.model.ThemeMode
import com.dumese.qi.core.model.UserSettings
import com.dumese.qi.core.ui.component.ChromeCardPosition

internal class SettingsActions(
    val onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    val onRequestDefaultBrowser: () -> Unit,
    val canLockIncognito: Boolean,
    val onOpenEngineDialog: () -> Unit,
    val onOpenLanguageDialog: () -> Unit,
    val onOpenThemeDialog: () -> Unit,
    val onOpenWebDarkDialog: () -> Unit,
    val onOpenTextZoomDialog: () -> Unit,
    val onOpenAdBlock: () -> Unit,
    val onOpenSiteSettings: () -> Unit,
    val onOpenClearOnExitDialog: () -> Unit,
    val onOpenClearDialog: () -> Unit,
    val onOpenProxy: () -> Unit,
    val onOpenLocation: () -> Unit,
    val onExportBookmarks: () -> Unit,
    val onImportBookmarks: () -> Unit,
    val onExportBackup: () -> Unit,
    val onImportBackup: () -> Unit,
    val onOpenAboutDialog: () -> Unit,
)

@Composable
internal fun collectSearchableSettings(
    settings: UserSettings,
    isDefaultBrowser: Boolean,
    canLockIncognito: Boolean,
    activeEngineName: String,
    adBlockSummary: String,
    clearOnExitSummary: String,
    appVersion: String,
): List<SearchableSettingEntry> {
    val groupGeneral = stringResource(R.string.settings_group_general)
    val groupAppearance = stringResource(R.string.settings_group_appearance)
    val groupPrivacy = stringResource(R.string.settings_group_privacy)
    val groupDownloads = stringResource(R.string.settings_group_downloads)
    val groupFeatures = stringResource(R.string.settings_group_features)
    val groupBackup = stringResource(R.string.settings_group_backup)
    val groupAbout = stringResource(R.string.settings_group_about)

    return listOf(
        SearchableSettingEntry(
            id = SettingItemId.DefaultBrowser,
            groupTitle = groupGeneral,
            title = stringResource(R.string.settings_default_browser),
            subtitle = if (isDefaultBrowser) {
                stringResource(R.string.settings_default_browser_is_default)
            } else {
                stringResource(R.string.settings_default_browser_tap)
            },
        ),
        SearchableSettingEntry(
            id = SettingItemId.SearchEngine,
            groupTitle = groupGeneral,
            title = stringResource(R.string.settings_search_engine),
            subtitle = activeEngineName,
        ),
        SearchableSettingEntry(
            id = SettingItemId.SearchSuggestions,
            groupTitle = groupGeneral,
            title = stringResource(R.string.settings_search_suggestions),
            subtitle = stringResource(R.string.settings_search_suggestions_desc),
        ),
        SearchableSettingEntry(
            id = SettingItemId.RestoreTabs,
            groupTitle = groupGeneral,
            title = stringResource(R.string.settings_restore_tabs),
        ),
        SearchableSettingEntry(
            id = SettingItemId.Language,
            groupTitle = groupGeneral,
            title = stringResource(R.string.settings_language),
            subtitle = currentLanguageLabel(),
        ),
        SearchableSettingEntry(
            id = SettingItemId.ThemeMode,
            groupTitle = groupAppearance,
            title = stringResource(R.string.settings_theme_mode),
            subtitle = themeModeLabel(settings.themeMode),
        ),
        SearchableSettingEntry(
            id = SettingItemId.DynamicColor,
            groupTitle = groupAppearance,
            title = stringResource(R.string.settings_dynamic_color),
        ),
        SearchableSettingEntry(
            id = SettingItemId.WebDark,
            groupTitle = groupAppearance,
            title = stringResource(R.string.settings_web_dark),
            subtitle = webDarkModeLabel(settings.webDarkMode),
        ),
        SearchableSettingEntry(
            id = SettingItemId.TextZoom,
            groupTitle = groupAppearance,
            title = stringResource(R.string.settings_text_zoom),
            subtitle = stringResource(R.string.settings_text_zoom_value, settings.textZoom),
        ),
        SearchableSettingEntry(
            id = SettingItemId.ToolbarAutoHide,
            groupTitle = groupAppearance,
            title = stringResource(R.string.settings_toolbar_autohide),
        ),
        SearchableSettingEntry(
            id = SettingItemId.BottomToolbar,
            groupTitle = groupAppearance,
            title = stringResource(R.string.settings_bottom_toolbar),
            subtitle = stringResource(R.string.settings_bottom_toolbar_desc),
        ),
        SearchableSettingEntry(
            id = SettingItemId.AdBlock,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_adblock_title),
            subtitle = adBlockSummary,
        ),
        SearchableSettingEntry(
            id = SettingItemId.ThirdPartyCookies,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_block_third_party_cookies),
        ),
        SearchableSettingEntry(
            id = SettingItemId.SafeBrowsing,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_safe_browsing),
        ),
        SearchableSettingEntry(
            id = SettingItemId.WebRtcProtection,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_webrtc_protection),
        ),
        SearchableSettingEntry(
            id = SettingItemId.IncognitoSecure,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_incognito_secure),
        ),
        SearchableSettingEntry(
            id = SettingItemId.IncognitoLock,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_incognito_lock),
            subtitle = if (canLockIncognito) {
                stringResource(R.string.settings_incognito_lock_desc)
            } else {
                stringResource(R.string.settings_incognito_lock_unavailable)
            },
        ),
        SearchableSettingEntry(
            id = SettingItemId.SiteSettings,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_site_settings),
        ),
        SearchableSettingEntry(
            id = SettingItemId.ClearOnExit,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_clear_on_exit),
            subtitle = clearOnExitSummary,
        ),
        SearchableSettingEntry(
            id = SettingItemId.ClearData,
            groupTitle = groupPrivacy,
            title = stringResource(R.string.settings_clear_data),
        ),
        SearchableSettingEntry(
            id = SettingItemId.DownloadThreads,
            groupTitle = groupDownloads,
            title = stringResource(R.string.settings_download_threads, settings.downloadThreads),
        ),
        SearchableSettingEntry(
            id = SettingItemId.MaxConcurrentDownloads,
            groupTitle = groupDownloads,
            title = stringResource(R.string.settings_max_concurrent_downloads, settings.maxConcurrentDownloads),
        ),
        SearchableSettingEntry(
            id = SettingItemId.DownloadLocation,
            groupTitle = groupDownloads,
            title = stringResource(R.string.settings_download_location_title),
            subtitle = stringResource(R.string.settings_download_location_desc),
        ),
        SearchableSettingEntry(
            id = SettingItemId.Proxy,
            groupTitle = groupFeatures,
            title = stringResource(R.string.settings_proxy),
        ),
        SearchableSettingEntry(
            id = SettingItemId.Location,
            groupTitle = groupFeatures,
            title = stringResource(R.string.settings_location),
        ),
        SearchableSettingEntry(
            id = SettingItemId.ExportBookmarks,
            groupTitle = groupBackup,
            title = stringResource(R.string.settings_export_bookmarks),
        ),
        SearchableSettingEntry(
            id = SettingItemId.ImportBookmarks,
            groupTitle = groupBackup,
            title = stringResource(R.string.settings_import_bookmarks),
        ),
        SearchableSettingEntry(
            id = SettingItemId.ExportBackup,
            groupTitle = groupBackup,
            title = stringResource(R.string.settings_export_backup),
        ),
        SearchableSettingEntry(
            id = SettingItemId.ImportBackup,
            groupTitle = groupBackup,
            title = stringResource(R.string.settings_import_backup),
        ),
        SearchableSettingEntry(
            id = SettingItemId.About,
            groupTitle = groupAbout,
            title = stringResource(R.string.settings_about_title),
            subtitle = stringResource(R.string.settings_about_subtitle, appVersion),
        ),
    )
}

internal fun resolveSettingSubtitle(
    baseSubtitle: String,
    groupContext: String?,
): String? = when {
    groupContext.isNullOrBlank() -> baseSubtitle.ifBlank { null }
    baseSubtitle.isBlank() -> groupContext
    else -> "$groupContext · $baseSubtitle"
}

@Composable
internal fun SettingEntryRow(
    entry: SearchableSettingEntry,
    position: ChromeCardPosition,
    settings: UserSettings,
    actions: SettingsActions,
    groupContext: String? = null,
    highlightIndices: Set<Int> = emptySet(),
) {
    val subtitle = resolveSettingSubtitle(entry.subtitle, groupContext)
    when (entry.id) {
        SettingItemId.DefaultBrowser -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onRequestDefaultBrowser,
            icon = Icons.Rounded.OpenInBrowser,
            trailing = { ChevronIcon() },
            highlightIndices = highlightIndices,
        )
        SettingItemId.SearchEngine -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenEngineDialog,
            icon = Icons.Rounded.Search,
            highlightIndices = highlightIndices,
        )
        SettingItemId.SearchSuggestions -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.searchSuggestionsEnabled,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(searchSuggestionsEnabled = v) } },
            icon = Icons.AutoMirrored.Rounded.ManageSearch,
            highlightIndices = highlightIndices,
        )
        SettingItemId.RestoreTabs -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.restoreTabsOnLaunch,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(restoreTabsOnLaunch = v) } },
            icon = Icons.Rounded.Restore,
            highlightIndices = highlightIndices,
        )
        SettingItemId.Language -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenLanguageDialog,
            icon = Icons.Rounded.Language,
            highlightIndices = highlightIndices,
        )
        SettingItemId.ThemeMode -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenThemeDialog,
            icon = Icons.Rounded.Palette,
            highlightIndices = highlightIndices,
        )
        SettingItemId.DynamicColor -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.dynamicColor,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(dynamicColor = v) } },
            icon = Icons.Rounded.AutoAwesome,
            highlightIndices = highlightIndices,
        )
        SettingItemId.WebDark -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenWebDarkDialog,
            icon = Icons.Rounded.DarkMode,
            highlightIndices = highlightIndices,
        )
        SettingItemId.TextZoom -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenTextZoomDialog,
            icon = Icons.Rounded.TextFields,
            highlightIndices = highlightIndices,
        )
        SettingItemId.ToolbarAutoHide -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.toolbarAutoHide,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(toolbarAutoHide = v) } },
            icon = Icons.Rounded.Visibility,
            highlightIndices = highlightIndices,
        )
        SettingItemId.BottomToolbar -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.bottomToolbar,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(bottomToolbar = v) } },
            icon = Icons.Rounded.VerticalAlignBottom,
            highlightIndices = highlightIndices,
        )
        SettingItemId.AdBlock -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenAdBlock,
            icon = Icons.Rounded.Shield,
            trailing = { ChevronIcon() },
            highlightIndices = highlightIndices,
        )
        SettingItemId.ThirdPartyCookies -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.blockThirdPartyCookies,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(blockThirdPartyCookies = v) } },
            icon = Icons.Rounded.Cookie,
            highlightIndices = highlightIndices,
        )
        SettingItemId.SafeBrowsing -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.safeBrowsing,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(safeBrowsing = v) } },
            icon = Icons.Rounded.VerifiedUser,
            highlightIndices = highlightIndices,
        )
        SettingItemId.WebRtcProtection -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.webRtcLeakProtection,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(webRtcLeakProtection = v) } },
            icon = Icons.Rounded.WifiLock,
            highlightIndices = highlightIndices,
        )
        SettingItemId.IncognitoSecure -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.incognitoSecureFlag,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(incognitoSecureFlag = v) } },
            icon = Icons.Rounded.VisibilityOff,
            highlightIndices = highlightIndices,
        )
        SettingItemId.IncognitoLock -> ChromeSettingSwitchRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            checked = settings.incognitoLockEnabled,
            onCheckedChange = { v -> actions.onUpdateSettings { it.copy(incognitoLockEnabled = v) } },
            icon = Icons.Rounded.Lock,
            enabled = actions.canLockIncognito || settings.incognitoLockEnabled,
            highlightIndices = highlightIndices,
        )
        SettingItemId.SiteSettings -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenSiteSettings,
            icon = Icons.Rounded.Public,
            trailing = { ChevronIcon() },
            highlightIndices = highlightIndices,
        )
        SettingItemId.ClearOnExit -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenClearOnExitDialog,
            icon = Icons.Rounded.CleaningServices,
            highlightIndices = highlightIndices,
        )
        SettingItemId.ClearData -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenClearDialog,
            icon = Icons.Rounded.DeleteSweep,
            highlightIndices = highlightIndices,
        )
        SettingItemId.DownloadThreads -> ChromeSettingSliderRow(
            position = position,
            titleProvider = { v -> stringResource(R.string.settings_download_threads, v) },
            value = settings.downloadThreads,
            valueRange = 1..16,
            icon = Icons.Rounded.Speed,
            subtitle = groupContext,
            highlightIndices = highlightIndices,
            onValueCommit = { v ->
                actions.onUpdateSettings { it.copy(downloadThreads = v.coerceIn(1, 16)) }
            },
        )
        SettingItemId.MaxConcurrentDownloads -> ChromeSettingSliderRow(
            position = position,
            titleProvider = { v -> stringResource(R.string.settings_max_concurrent_downloads, v) },
            value = settings.maxConcurrentDownloads,
            valueRange = 1..8,
            icon = Icons.Rounded.CloudDownload,
            subtitle = groupContext,
            highlightIndices = highlightIndices,
            onValueCommit = { v ->
                actions.onUpdateSettings { it.copy(maxConcurrentDownloads = v.coerceIn(1, 8)) }
            },
        )
        SettingItemId.DownloadLocation -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = null,
            icon = Icons.Rounded.FolderOpen,
            muted = true,
            highlightIndices = highlightIndices,
        )
        SettingItemId.Proxy -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenProxy,
            icon = Icons.Rounded.VpnKey,
            trailing = { ChevronIcon() },
            highlightIndices = highlightIndices,
        )
        SettingItemId.Location -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenLocation,
            icon = Icons.Rounded.LocationOn,
            trailing = { ChevronIcon() },
            highlightIndices = highlightIndices,
        )
        SettingItemId.ExportBookmarks -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onExportBookmarks,
            icon = Icons.Rounded.UploadFile,
            highlightIndices = highlightIndices,
        )
        SettingItemId.ImportBookmarks -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onImportBookmarks,
            icon = Icons.Rounded.FileDownload,
            highlightIndices = highlightIndices,
        )
        SettingItemId.ExportBackup -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onExportBackup,
            icon = Icons.Rounded.SettingsBackupRestore,
            highlightIndices = highlightIndices,
        )
        SettingItemId.ImportBackup -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onImportBackup,
            icon = Icons.Rounded.Restore,
            highlightIndices = highlightIndices,
        )
        SettingItemId.About -> ChromeSettingCardRow(
            position = position,
            title = entry.title,
            subtitle = subtitle,
            onClick = actions.onOpenAboutDialog,
            icon = Icons.Rounded.Info,
            highlightIndices = highlightIndices,
        )
    }
}
