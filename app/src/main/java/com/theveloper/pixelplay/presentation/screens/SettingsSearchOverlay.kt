@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.theveloper.pixelplay.presentation.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.presentation.components.MixPolygonShape
import com.theveloper.pixelplay.presentation.components.StaggeredPillRows
import com.theveloper.pixelplay.presentation.model.SettingsCategory
import com.theveloper.pixelplay.presentation.viewmodel.SettingsUiState
import com.theveloper.pixelplay.presentation.viewmodel.SettingsViewModel

private val PillRowHeight = 48.dp
private val SectionSpacing = 20.dp
private val HeaderInset = 8.dp
private const val MaxSuggestions = 9
private const val TOP_MATCH_SCORE = 800

/** One row in the full-screen settings search results. */
internal data class SettingsSearchEntry(
    val title: String,
    val subtitle: String,
    val categoryTitle: String,
    val category: SettingsCategory?,
    val score: Int,
    val toggle: SettingsSearchToggle? = null,
)

internal data class SettingsSearchToggle(
    val checked: Boolean,
    val enabled: Boolean = true,
    val onToggle: (Boolean) -> Unit,
)

/** A scored section of the full-screen search results (best matches / related). */
internal data class SettingsSearchSection(
    val title: String,
    val items: List<SettingsSearchEntry>,
)

/**
 * Scores the local settings index the same way the upstream search does: category entries,
 * keywords and real setting titles are all matched, then split into best matches and related.
 */
internal fun buildSettingsSearchSections(
    query: String,
    categoryTitles: Map<String, String>,
    keywordItems: List<Pair<String, SettingsCategory>>,
    settingItems: List<Pair<String, SettingsCategory>>,
    toggles: Map<String, SettingsSearchToggle>,
    categorySubtitle: String,
    categorySettingsFormat: String,
    bestTitle: String,
    relatedTitle: String,
): List<SettingsSearchSection> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    val scored = mutableListOf<SettingsSearchEntry>()

    SettingsCategory.entries.forEach { category ->
        val title = categoryTitles[category.id] ?: category.id
        val score = fuzzyMatchScore(q, title)
        if (score > 0) scored += SettingsSearchEntry(
            title = title,
            subtitle = categorySubtitle,
            categoryTitle = title,
            category = category,
            score = score + 20,
        )
    }
    keywordItems.forEach { (keyword, category) ->
        val score = fuzzyMatchScore(q, keyword)
        if (score > 0) {
            val categoryTitle = categoryTitles[category.id] ?: category.id
            scored += SettingsSearchEntry(
                title = keyword,
                subtitle = categorySettingsFormat.format(categoryTitle),
                categoryTitle = categoryTitle,
                category = category,
                score = score,
            )
        }
    }
    settingItems.forEach { (title, category) ->
        val score = fuzzyMatchScore(q, title)
        if (score > 0) {
            val categoryTitle = categoryTitles[category.id] ?: category.id
            scored += SettingsSearchEntry(
                title = title,
                subtitle = categorySettingsFormat.format(categoryTitle),
                categoryTitle = categoryTitle,
                category = category,
                score = score,
                toggle = toggles[title],
            )
        }
    }

    val ranked = scored
        .sortedByDescending { it.score }
        .distinctBy { it.title to it.subtitle }
        .take(30)
    val (top, related) = ranked.partition { it.score >= TOP_MATCH_SCORE }
    return listOf(
        SettingsSearchSection(bestTitle, top),
        SettingsSearchSection(relatedTitle, related),
    ).filter { it.items.isNotEmpty() }
}

/** Common switch-backed settings that can be toggled right in the search results. */
@Composable
internal fun rememberSettingsSearchToggles(
    uiState: SettingsUiState,
    settingsViewModel: SettingsViewModel,
): Map<String, SettingsSearchToggle> {
    val kCrossfade = stringResource(R.string.setcat_crossfade_label)
    val kPersistentShuffle = stringResource(R.string.setcat_persistent_shuffle_title)
    val kQueueHistory = stringResource(R.string.setcat_show_queue_history_title)
    val kHeadphoneResume = stringResource(R.string.setcat_headphones_resume_title)
    val kFocusTransient = stringResource(R.string.setcat_audio_focus_transient_title)
    val kFocusPermanent = stringResource(R.string.setcat_audio_focus_permanent_title)
    val kFocusGain = stringResource(R.string.setcat_audio_focus_gain_title)
    val kFocusDuck = stringResource(R.string.setcat_audio_focus_duck_title)
    val kFocusCall = stringResource(R.string.setcat_audio_focus_resume_call_title)
    val kAutoScanLrc = stringResource(R.string.setcat_auto_scan_lrc_title)
    val kShowScrollbar = stringResource(R.string.setcat_show_scrollbar_title)
    val kShowFileInfo = stringResource(R.string.setcat_show_player_file_info_title)
    val kShowSpeed = stringResource(R.string.setcat_show_speed_button_title)
    val kShowLyricsInfo = stringResource(R.string.setcat_show_lyrics_track_info_title)
    val kBackgroundPlayback = stringResource(R.string.setcat_background_playback)
    val kKeepAwake = stringResource(R.string.setcat_keep_screen_awake_title)
    val kLoudness = stringResource(R.string.engine_loudness_analysis_title)
    val kSkipSilence = stringResource(R.string.engine_skip_silence_title)
    val kRhythmHaptics = stringResource(R.string.engine_rhythm_haptics_title)
    val kBluetoothAutoPlay = stringResource(R.string.setcat_bluetooth_autoplay_title)
    val kAutomation = stringResource(R.string.automation_allow_title)
    val kSmartCrossfade = stringResource(R.string.setcat_smart_crossfade_title)
    val kFavorLiked = stringResource(R.string.shuffle_rule_favor_liked_title)
    val kSpreadArtists = stringResource(R.string.shuffle_rule_spread_artists_title)
    val kSearchContinuous = stringResource(R.string.search_continuous_playback)
    val kCircularQueue = stringResource(R.string.settings_circular_queue_title)
    val kKeepPlayingSimilar = stringResource(R.string.settings_keep_playing_title)
    val kMiniSwipe = stringResource(R.string.setcat_mini_player_swipe_to_skip_title)
    val kAutoplaySkip = stringResource(R.string.setcat_autoplay_on_skip_title)
    val kChapterSkip = stringResource(R.string.settings_chapter_skip_title)
    return remember(uiState, kCrossfade) {
        mapOf(
            kCrossfade to SettingsSearchToggle(uiState.isCrossfadeEnabled) { settingsViewModel.setCrossfadeEnabled(it) },
            kPersistentShuffle to SettingsSearchToggle(uiState.persistentShuffleEnabled) { settingsViewModel.setPersistentShuffleEnabled(it) },
            kQueueHistory to SettingsSearchToggle(uiState.showQueueHistory) { settingsViewModel.setShowQueueHistory(it) },
            kHeadphoneResume to SettingsSearchToggle(uiState.resumeOnHeadsetReconnect) { settingsViewModel.setResumeOnHeadsetReconnect(it) },
            kFocusTransient to SettingsSearchToggle(uiState.focusPauseOnTransientLoss) { settingsViewModel.setFocusPauseOnTransientLoss(it) },
            kFocusPermanent to SettingsSearchToggle(uiState.focusPauseOnPermanentLoss) { settingsViewModel.setFocusPauseOnPermanentLoss(it) },
            kFocusGain to SettingsSearchToggle(uiState.focusResumeAfterGain) { settingsViewModel.setFocusResumeAfterGain(it) },
            kFocusDuck to SettingsSearchToggle(uiState.focusDuckOnTransientLoss) { settingsViewModel.setFocusDuckOnTransientLoss(it) },
            kFocusCall to SettingsSearchToggle(uiState.focusResumeAfterCall) { settingsViewModel.setFocusResumeAfterCall(it) },
            kAutoScanLrc to SettingsSearchToggle(uiState.autoScanLrcFiles) { settingsViewModel.setAutoScanLrcFiles(it) },
            kShowScrollbar to SettingsSearchToggle(uiState.showScrollbar) { settingsViewModel.setShowScrollbar(it) },
            kShowFileInfo to SettingsSearchToggle(uiState.showPlayerFileInfo) { settingsViewModel.setShowPlayerFileInfo(it) },
            kShowSpeed to SettingsSearchToggle(uiState.showPlaybackSpeedButton) { settingsViewModel.setShowPlaybackSpeedButton(it) },
            kShowLyricsInfo to SettingsSearchToggle(uiState.showLyricsTrackInfo) { settingsViewModel.setShowLyricsTrackInfo(it) },
            kBackgroundPlayback to SettingsSearchToggle(uiState.keepPlayingInBackground) { settingsViewModel.setKeepPlayingInBackground(it) },
            kKeepAwake to SettingsSearchToggle(uiState.keepScreenAwakeWhilePlaying) { settingsViewModel.setKeepScreenAwakeWhilePlaying(it) },
            kLoudness to SettingsSearchToggle(uiState.loudnessAnalysisEnabled) { settingsViewModel.setLoudnessAnalysisEnabled(it) },
            kSkipSilence to SettingsSearchToggle(uiState.skipSilenceEnabled) { settingsViewModel.setSkipSilenceEnabled(it) },
            kRhythmHaptics to SettingsSearchToggle(uiState.rhythmHapticsEnabled) { settingsViewModel.setRhythmHapticsEnabled(it) },
            kBluetoothAutoPlay to SettingsSearchToggle(uiState.bluetoothAutoPlay) { settingsViewModel.setBluetoothAutoPlay(it) },
            kAutomation to SettingsSearchToggle(uiState.allowAutomationApps) { settingsViewModel.setAllowAutomationApps(it) },
            kSmartCrossfade to SettingsSearchToggle(uiState.smartCrossfadeEnabled) { settingsViewModel.setSmartCrossfadeEnabled(it) },
            kFavorLiked to SettingsSearchToggle(uiState.shuffleFavorLiked) { settingsViewModel.setShuffleFavorLiked(it) },
            kSpreadArtists to SettingsSearchToggle(uiState.shuffleSpreadArtists) { settingsViewModel.setShuffleSpreadArtists(it) },
            kSearchContinuous to SettingsSearchToggle(uiState.searchContinuousPlayback) { settingsViewModel.setSearchContinuousPlayback(it) },
            kCircularQueue to SettingsSearchToggle(uiState.circularQueuePlayback) { settingsViewModel.setCircularQueuePlayback(it) },
            kKeepPlayingSimilar to SettingsSearchToggle(uiState.keepPlayingSimilarSongs) { settingsViewModel.setKeepPlayingSimilarSongs(it) },
            kMiniSwipe to SettingsSearchToggle(uiState.miniPlayerSwipeToSkip) { settingsViewModel.setMiniPlayerSwipeToSkip(it) },
            kAutoplaySkip to SettingsSearchToggle(uiState.autoplayOnSkip) { settingsViewModel.setAutoplayOnSkip(it) },
            kChapterSkip to SettingsSearchToggle(uiState.chapterSkipEnabled) { settingsViewModel.setChapterSkipEnabled(it) },
        )
    }
}

/** Both shelves in one scrollable column, matching the upstream idle search screen. */
@Composable
internal fun SettingsSearchIdleContent(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearHistory: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val direction = LocalLayoutDirection.current
    val gutter = PaddingValues(
        start = contentPadding.calculateLeftPadding(direction),
        end = contentPadding.calculateRightPadding(direction),
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        SettingsSearchHistory(history, onPick, onRemove, onClearHistory, gutter)
        SettingsSearchSuggestions(history, onPick, gutter)
    }
}

@Composable
private fun SettingsSearchHistory(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    contentPadding: PaddingValues,
) {
    val motion = remember { MotionScheme.expressive() }
    val shown = rememberLastShown(history.takeIf { it.isNotEmpty() }).orEmpty()
    AnimatedVisibility(
        visible = history.isNotEmpty(),
        enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
        exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec()),
    ) {
        val direction = LocalLayoutDirection.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = contentPadding.calculateLeftPadding(direction),
                        end = contentPadding.calculateRightPadding(direction),
                    )
                    .padding(horizontal = HeaderInset),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShelfTitle(stringResource(R.string.settings_search_recent_title))
                Text(
                    text = stringResource(R.string.settings_search_clear_history),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onClear)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            val perRow = if (shown.size > 3) (shown.size + 1) / 2 else shown.size
            StaggeredPillRows(
                rows = shown.chunked(perRow.coerceAtLeast(1)),
                itemWidth = null,
                itemKey = { it },
                rowHeight = PillRowHeight,
                contentPadding = contentPadding,
            ) { query, pillModifier ->
                SettingsSearchPill(
                    label = query,
                    icon = Icons.Rounded.History,
                    polygon = MaterialShapes.Circle,
                    iconContainer = MaterialTheme.colorScheme.primaryContainer,
                    iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = { onPick(query) },
                    modifier = pillModifier,
                    onRemove = { onRemove(query) },
                    removeDescription = stringResource(R.string.settings_search_remove_recent, query),
                )
            }
        }
    }
}

private class SettingsSearchSuggestion(
    val labelRes: Int,
    val icon: ImageVector,
    val polygon: RoundedPolygon,
)

private fun settingsSearchSuggestions(): List<SettingsSearchSuggestion> = listOf(
    SettingsSearchSuggestion(R.string.setcat_global_theme, Icons.Rounded.Palette, MaterialShapes.Cookie4Sided),
    SettingsSearchSuggestion(R.string.setcat_crossfade_label, Icons.Rounded.SwapHoriz, MaterialShapes.PuffyDiamond),
    SettingsSearchSuggestion(R.string.settings_category_equalizer_title, Icons.Rounded.GraphicEq, MaterialShapes.Circle),
    SettingsSearchSuggestion(R.string.setcat_export_backup_title, Icons.Rounded.Backup, MaterialShapes.Cookie4Sided),
)

@Composable
private fun SettingsSearchSuggestions(
    history: List<String>,
    onPick: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    val suggestions = remember { settingsSearchSuggestions() }
    val labels = suggestions.map { stringResource(it.labelRes) }
    val visible = suggestions.indices.filter { index ->
        history.none { it.equals(labels[index], ignoreCase = true) }
    }.take(MaxSuggestions)
    if (visible.isEmpty()) return
    val direction = LocalLayoutDirection.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShelfTitle(
            text = stringResource(R.string.settings_search_suggestions_title),
            modifier = Modifier
                .padding(
                    start = contentPadding.calculateLeftPadding(direction),
                    end = contentPadding.calculateRightPadding(direction),
                )
                .padding(horizontal = HeaderInset),
        )
        val perRow = (visible.size + 2) / 3
        StaggeredPillRows(
            rows = visible.chunked(perRow.coerceAtLeast(1)),
            itemWidth = null,
            itemKey = { it },
            rowHeight = PillRowHeight,
            contentPadding = contentPadding,
        ) { index, pillModifier ->
            val suggestion = suggestions[index]
            SettingsSearchPill(
                label = labels[index],
                icon = suggestion.icon,
                polygon = suggestion.polygon,
                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = { onPick(labels[index]) },
                modifier = pillModifier,
            )
        }
    }
}

@Composable
private fun ShelfTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}

@Composable
private fun SettingsSearchPill(
    label: String,
    icon: ImageVector,
    polygon: RoundedPolygon,
    iconContainer: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    removeDescription: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val wellShape = remember(polygon) { MixPolygonShape(polygon) }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(wellShape).background(iconContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = iconTint)
                }
                Text(
                    text = label,
                    modifier = Modifier.padding(end = if (onRemove == null) 10.dp else 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onRemove != null) {
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = removeDescription, onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = removeDescription,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsSearchResultsContent(
    query: String,
    sections: List<SettingsSearchSection>,
    categoryTitles: Map<String, String>,
    contentPadding: PaddingValues,
    onResultClick: (SettingsSearchEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sections.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SearchOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(48.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_search_no_results_query, query),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        return
    }

    // Group rows by category across sections, keeping best-match ordering inside each group.
    val grouped = linkedMapOf<SettingsCategory?, MutableList<SettingsSearchEntry>>()
    val seen = mutableSetOf<Pair<String, String>>()
    sections.forEach { section ->
        section.items.forEach { entry ->
            if (seen.add(entry.title to entry.subtitle)) {
                grouped.getOrPut(entry.category) { mutableListOf() }.add(entry)
            }
        }
    }

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        grouped.forEach { (category, items) ->
            item(key = "header_${category?.id ?: "other"}") {
                Text(
                    text = category?.let { categoryTitles[it.id] } ?: categoryTitles.values.firstOrNull().orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            item(key = "group_${category?.id ?: "other"}") {
                ExpressiveSettingsGroup {
                    items.forEachIndexed { index, entry ->
                        val shape = settingsSearchItemShape(index, items.size)
                        val toggle = entry.toggle
                        if (toggle != null) {
                            SearchResultSwitchItem(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                checked = toggle.checked,
                                enabled = toggle.enabled,
                                onToggle = toggle.onToggle,
                                onCardClick = { onResultClick(entry) },
                                shape = shape,
                            )
                        } else {
                            SearchResultNavigableItem(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                onClick = { onResultClick(entry) },
                                shape = shape,
                            )
                        }
                        if (index < items.size - 1) Spacer(Modifier.height(2.dp))
                    }
                }
            }
        }
    }
}

private fun settingsSearchItemShape(index: Int, total: Int): Shape = when {
    total <= 1 -> RoundedCornerShape(24.dp)
    index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    index == total - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
    else -> RoundedCornerShape(6.dp)
}

@Composable
private fun SearchResultSwitchItem(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onCardClick: () -> Unit,
    shape: Shape,
) {
    Surface(
        onClick = onCardClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onToggle,
                enabled = enabled,
                thumbContent = {
                    Icon(
                        imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedIconColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurface,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedIconColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun SearchResultNavigableItem(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    shape: Shape,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Keeps showing the last non-null value while an exit animation runs. */
@Composable
private fun <T : Any> rememberLastShown(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    return last
}
