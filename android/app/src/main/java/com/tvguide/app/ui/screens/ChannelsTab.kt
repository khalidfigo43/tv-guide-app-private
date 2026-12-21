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
fun ChannelsTabView(
    channels: List<Channel>,
    favoriteChannelIds: List<Long> = emptyList(),
    selectedCategory: String,
    showPaidChannels: Boolean,
    onTogglePaidChannels: (Boolean) -> Unit,
    onCategorySelected: (String) -> Unit,
    onChannelClick: (Long) -> Unit
) {
    val categories = listOf(
        "all" to "الكل (${channels.size})",
        "movies" to "🎬 سينما وأفلام",
        "series" to "📺 دراما ومسلسلات",
        "sports" to "⚽ رياضة",
        "general" to "🌐 عامة ومنوعات",
        "news" to "📰 أخبار",
        "kids" to "🧸 أطفال",
        "religious" to "🕌 إسلامية",
        "documentary" to "🌍 وثائقيات"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Paid Channels Filter Toggle Card
        Surface(
            color = if (showPaidChannels) PrimaryRed.copy(alpha = 0.12f) else DarkSurface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .border(
                    width = 1.dp,
                    color = if (showPaidChannels) PrimaryRed.copy(alpha = 0.5f) else BorderColor,
                    shape = RoundedCornerShape(12.dp)
                )
                .clickable { onTogglePaidChannels(!showPaidChannels) }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (showPaidChannels) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (showPaidChannels) PrimaryRed else AccentGold,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "القنوات المشفرة والمدفوعة (OSN & beIN)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = if (showPaidChannels) "مفعلة (تظهر القنوات المشفرة وعروضها)" else "معطلة (يتم عرض القنوات المجانية المفتوحة فقط)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (showPaidChannels) PrimaryRed else TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
                Switch(
                    checked = showPaidChannels,
                    onCheckedChange = onTogglePaidChannels,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = PrimaryRed,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = DarkSurfaceVariant
                    )
                )
            }
        }

        // Channel Category Chips
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(categories) { (key, title) ->
                FilterChip(
                    selected = selectedCategory == key,
                    onClick = { onCategorySelected(key) },
                    label = { Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentCyan,
                        selectedLabelColor = Color.Black,
                        containerColor = DarkSurface,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        // 3 Channels Per Row Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(channels) { channel ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onChannelClick(channel.id) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(55.dp)
                                    .background(DarkSurfaceVariant, CircleShape)
                                    .padding(6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = channel.logoUrl,
                                    contentDescription = channel.displayName,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = channel.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            Text(
                                text = channel.quality ?: "HD",
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentGold,
                                fontSize = 10.sp
                            )
                        }

                        // Paid Channel Badge Top-End
                        if (channel.isPaidChannel) {
                            Surface(
                                color = PrimaryRed,
                                shape = RoundedCornerShape(bottomStart = 6.dp),
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Text(
                                    text = "مشفرة",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }

                        // Favorite Channel Star Badge Top-Start ⭐
                        if (favoriteChannelIds.contains(channel.id)) {
                            Surface(
                                color = AccentGold,
                                shape = RoundedCornerShape(bottomEnd = 6.dp),
                                modifier = Modifier.align(Alignment.TopStart)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "Favorite",
                                    tint = Color.Black,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .padding(2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------------------------------
// UNIVERSAL INSTANT SEARCH RESULTS VIEW (3 CARDS PER ROW GRID)
// -------------------------------------------------------------------------------------------------
