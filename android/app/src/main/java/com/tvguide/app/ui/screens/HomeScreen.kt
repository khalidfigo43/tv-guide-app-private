package com.tvguide.app.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tvguide.app.data.models.*
import com.tvguide.app.ui.components.BannerAdView
import com.tvguide.app.ui.theme.*
import com.tvguide.app.ui.viewmodel.AppTab
import com.tvguide.app.util.AppCountryTimezone
import com.tvguide.app.util.TimezoneHelper
import java.util.Calendar


@Composable
fun HomeScreen(
    selectedTab: AppTab,
    onTabSelected: (AppTab) -> Unit,
    showPaidChannels: Boolean,
    onTogglePaidChannels: (Boolean) -> Unit,
    selectedTimezone: AppCountryTimezone,
    onTimezoneSelected: (AppCountryTimezone) -> Unit,
    nowAiring: List<NowAiringItem>,
    nextAiring: List<NextAiringItem>,
    movies: List<Content>,
    channels: List<Channel>,
    rawAllChannels: List<Channel> = emptyList(),
    searchQuery: String,
    searchResults: SearchResults,
    isSearching: Boolean,
    isRefreshing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    selectedShowCategory: String,
    onShowCategorySelected: (String) -> Unit,
    selectedChannelCategory: String,
    onChannelCategorySelected: (String) -> Unit,
    categoryOrder: List<String> = emptyList(),
    onCategoryOrderChange: (List<String>) -> Unit = {},
    favoriteChannelIds: List<Long> = emptyList(),
    onToggleFavorite: (Long) -> Unit = {},
    onMoveFavorite: (Int, Int) -> Unit = { _, _ -> },
    hiddenChannelIds: Set<Long> = emptySet(),
    onToggleHideChannel: (Long) -> Unit = {},
    onUnhideAllChannels: () -> Unit = {},
    onMovieClick: (Long) -> Unit,
    onChannelClick: (Long) -> Unit
) {
    var showTimezoneDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopSearchBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                onClear = onClearSearch,
                selectedTimezone = selectedTimezone,
                isRefreshing = isRefreshing,
                onRefreshClick = onRefreshClick,
                onTimezoneClick = { showTimezoneDialog = true },
                onSettingsClick = { showSettingsDialog = true }
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                BannerAdView()
                BottomNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = {
                        onClearSearch()
                        onTabSelected(it)
                    }
                )
            }
        },
        containerColor = DarkBackground
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (isSearching || searchQuery.isNotBlank()) {
                // Search Results View
                SearchResultsView(
                    query = searchQuery,
                    searchResults = searchResults,
                    onMovieClick = onMovieClick,
                    onChannelClick = onChannelClick
                )
            } else {
                // Tab Content (3 Cards Per Row Grid)
                when (selectedTab) {
                    AppTab.LIVE_NOW -> LiveNowTabView(
                        items = nowAiring,
                        isRefreshing = isRefreshing,
                        onItemClick = onMovieClick,
                        onChannelClick = onChannelClick
                    )
                    AppTab.UP_NEXT -> UpNextTabView(
                        items = nextAiring,
                        isRefreshing = isRefreshing,
                        onItemClick = onMovieClick,
                        onChannelClick = onChannelClick
                    )
                    AppTab.ALL_SHOWS -> AllShowsTabView(
                        movies = movies,
                        selectedCategory = selectedShowCategory,
                        onCategorySelected = onShowCategorySelected,
                        onMovieClick = onMovieClick,
                        onChannelClick = onChannelClick
                    )
                    AppTab.CHANNELS -> ChannelsTabView(
                        channels = channels,
                        favoriteChannelIds = favoriteChannelIds,
                        selectedCategory = selectedChannelCategory,
                        showPaidChannels = showPaidChannels,
                        onTogglePaidChannels = onTogglePaidChannels,
                        onCategorySelected = onChannelCategorySelected,
                        onChannelClick = onChannelClick
                    )
                }
            }

            // Country / Timezone Picker Dialog
            if (showTimezoneDialog) {
                TimezonePickerDialog(
                    currentTimezone = selectedTimezone,
                    onTimezoneSelected = {
                        onTimezoneSelected(it)
                        showTimezoneDialog = false
                    },
                    onDismiss = { showTimezoneDialog = false }
                )
            }

            // Settings & Customization Dialog ⚙️
            if (showSettingsDialog) {
                com.tvguide.app.ui.components.SettingsDialog(
                    allChannels = if (rawAllChannels.isNotEmpty()) rawAllChannels else channels,
                    categoryOrder = categoryOrder,
                    onCategoryOrderChange = onCategoryOrderChange,
                    favoriteChannelIds = favoriteChannelIds,
                    onToggleFavorite = onToggleFavorite,
                    onMoveFavorite = onMoveFavorite,
                    hiddenChannelIds = hiddenChannelIds,
                    onToggleHideChannel = onToggleHideChannel,
                    onUnhideAllChannels = onUnhideAllChannels,
                    onDismiss = { showSettingsDialog = false }
                )
            }
        }
    }
}

@Composable
fun TopSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    selectedTimezone: AppCountryTimezone,
    isRefreshing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    onTimezoneClick: () -> Unit,
    onSettingsClick: () -> Unit = {}
) {
    Surface(
        color = DarkSurface,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 2.dp),
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = AccentGold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "ابحث عن فيلم، مسلسل، قناة، ممثل...",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    maxLines = 1,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(PrimaryRed),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (query.isNotBlank()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            // Refresh Schedules Button 🔄
            Surface(
                color = if (isRefreshing) PrimaryRed.copy(alpha = 0.2f) else DarkSurfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .height(28.dp)
                    .clickable(enabled = !isRefreshing, onClick = onRefreshClick)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = PrimaryRed,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "تحديث الجداول",
                            tint = AccentGold,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(5.dp))

            // Country & Timezone Button
            Surface(
                color = DarkSurfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .height(28.dp)
                    .clickable(onClick = onTimezoneClick)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedTimezone.flag,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = "Timezone",
                        tint = AccentCyan,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(5.dp))

            // Settings & Customization Button ⚙️
            Surface(
                color = DarkSurfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .height(28.dp)
                    .clickable(onClick = onSettingsClick)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "الإعدادات والتخصيص",
                        tint = AccentGold,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun BottomNavBar(
    selectedTab: AppTab,
    onTabSelected: (AppTab) -> Unit
) {
    NavigationBar(
        containerColor = DarkSurface,
        contentColor = Color.White,
        tonalElevation = 8.dp
    ) {
        NavigationBarItem(
            selected = selectedTab == AppTab.LIVE_NOW,
            onClick = { onTabSelected(AppTab.LIVE_NOW) },
            icon = { Icon(Icons.Default.PlayCircleFilled, contentDescription = "يعرض الآن") },
            label = { Text("يعرض الآن", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = PrimaryRed,
                selectedTextColor = PrimaryRed,
                indicatorColor = DarkSurfaceVariant,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )
        NavigationBarItem(
            selected = selectedTab == AppTab.UP_NEXT,
            onClick = { onTabSelected(AppTab.UP_NEXT) },
            icon = { Icon(Icons.Default.Schedule, contentDescription = "التالي") },
            label = { Text("التالي", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = AccentCyan,
                selectedTextColor = AccentCyan,
                indicatorColor = DarkSurfaceVariant,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )
        NavigationBarItem(
            selected = selectedTab == AppTab.ALL_SHOWS,
            onClick = { onTabSelected(AppTab.ALL_SHOWS) },
            icon = { Icon(Icons.Default.Movie, contentDescription = "العروض") },
            label = { Text("العروض والأفلام", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = AccentGold,
                selectedTextColor = AccentGold,
                indicatorColor = DarkSurfaceVariant,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )
        NavigationBarItem(
            selected = selectedTab == AppTab.CHANNELS,
            onClick = { onTabSelected(AppTab.CHANNELS) },
            icon = { Icon(Icons.Default.Tv, contentDescription = "القنوات") },
            label = { Text("القنوات", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color(0xFF4CAF50),
                selectedTextColor = Color(0xFF4CAF50),
                indicatorColor = DarkSurfaceVariant,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            )
        )
    }
}

// -------------------------------------------------------------------------------------------------
// TAB 1: LIVE NOW TAB VIEW (3 CARDS PER ROW GRID)
// -------------------------------------------------------------------------------------------------
