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
fun AllShowsTabView(
    movies: List<Content>,
    selectedCategory: String,
    onCategorySelected: (String) -> Unit,
    onMovieClick: (Long) -> Unit,
    onChannelClick: (Long) -> Unit
) {
    val categories = listOf(
        "all" to "الكل (${movies.size})",
        "movie" to "🎬 أفلام",
        "series" to "📺 مسلسلات",
        "documentary" to "🌍 وثائقيات",
        "sports" to "⚽ رياضة",
        "news" to "📰 أخبار",
        "kids" to "🧸 أطفال",
        "religious" to "🕌 إسلامية",
        "theatre" to "🎭 مسرحيات",
        "program" to "🎙️ برامج ومنوعات"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Category Chips
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(categories) { (key, title) ->
                FilterChip(
                    selected = selectedCategory == key,
                    onClick = { onCategorySelected(key) },
                    label = { Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryRed,
                        selectedLabelColor = Color.White,
                        containerColor = DarkSurface,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        val (todayStr, tomorrowStr) = remember {
            val cal = Calendar.getInstance()
            val tStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)
            cal.add(Calendar.DAY_OF_MONTH, 1)
            val tmrStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)
            tStr to tmrStr
        }

        // 3 Cards Per Row Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(movies) { movie ->
                val chId = movie.airings.firstOrNull()?.channelId ?: 0L
                MoviePosterCardGrid3(
                    movie = movie,
                    todayStr = todayStr,
                    tomorrowStr = tomorrowStr,
                    onClick = {
                        if (chId > 0) onChannelClick(chId) else onMovieClick(movie.id)
                    }
                )
            }
        }
    }
}

@Composable
fun MoviePosterCardGrid3(
    movie: Content,
    todayStr: String = "",
    tomorrowStr: String = "",
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Card(
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val chLogo = movie.airings.firstOrNull()?.channelLogo
                val posterModel = com.tvguide.app.util.rememberResolvedPoster(movie.titleAr, movie.posterUrl, chLogo)
                AsyncImage(
                    model = posterModel,
                    contentDescription = movie.titleAr,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = if (!posterModel.isNullOrBlank() && posterModel != chLogo) ContentScale.Crop else ContentScale.Fit
                )

                if (!movie.rating.isNullOrBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(bottomStart = 6.dp),
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = AccentGold,
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = movie.rating,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                // Nearest Airing Time Badge (Top-Start)
                val nearest = movie.airings.firstOrNull()
                if (nearest != null && nearest.startTime.isNotBlank()) {
                    val dateLabel = when (nearest.date) {
                        todayStr -> "اليوم"
                        tomorrowStr -> "غداً"
                        else -> nearest.date.replace("2026-", "")
                    }

                    Surface(
                        color = PrimaryRed.copy(alpha = 0.90f),
                        shape = RoundedCornerShape(bottomEnd = 6.dp),
                        modifier = Modifier.align(Alignment.TopStart)
                    ) {
                        Text(
                            text = "$dateLabel ${nearest.startTime}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = movie.titleAr,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (movie.airings.isNotEmpty()) {
            val nearest = movie.airings.first()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = nearest.channelName,
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentGold,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = "${nearest.startTime} ⏰",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// -------------------------------------------------------------------------------------------------
// TAB 4: CHANNELS & FREQUENCIES TAB VIEW (3 CARDS PER ROW GRID + PAID CHANNELS TOGGLE)
// -------------------------------------------------------------------------------------------------
