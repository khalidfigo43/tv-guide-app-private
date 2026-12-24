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


/** Shown in place of a blank grid, e.g. on first launch before the schedules are downloaded. */
@Composable
private fun EmptyScheduleMessage(isRefreshing: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isRefreshing) "جاري تحميل أحدث الجداول..." else "لا توجد مواعيد متاحة الآن",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (isRefreshing) "لحظات وتظهر المواعيد هنا." else "تأكد من الاتصال بالإنترنت، ثم اضغط زر التحديث لتحميل أحدث الجداول.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun LiveNowTabView(
    items: List<NowAiringItem>,
    isRefreshing: Boolean,
    onItemClick: (Long) -> Unit,
    onChannelClick: (Long) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(3) }) {
            Column(modifier = Modifier.padding(bottom = 6.dp)) {
                Text(
                    text = "البث المباشر الآن 🔴",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "${items.size} قناة تبث برامج وأفلام مباشرة في هذا التوقيت",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        if (items.isEmpty()) {
            item(span = { GridItemSpan(3) }) { EmptyScheduleMessage(isRefreshing) }
        }

        items(items) { item ->
            LiveCardGrid3(item = item, onClick = { onChannelClick(item.channelId) })
        }
    }
}

@Composable
fun LiveCardGrid3(item: NowAiringItem, onClick: () -> Unit) {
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
                val posterModel = com.tvguide.app.util.rememberResolvedPoster(item.title, item.posterUrl ?: item.backdropUrl, item.channelLogo)
                AsyncImage(
                    model = posterModel,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = if (!posterModel.isNullOrBlank() && posterModel != item.channelLogo) ContentScale.Crop else ContentScale.Fit
                )

                // Top-end Live Badge
                Surface(
                    color = PrimaryRed,
                    shape = RoundedCornerShape(bottomStart = 6.dp),
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Text(
                        text = "مباشر",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                // Channel Logo Bottom-Start
                Surface(
                    color = Color.Black.copy(alpha = 0.75f),
                    shape = RoundedCornerShape(topEnd = 6.dp),
                    modifier = Modifier.align(Alignment.BottomStart)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = item.channelLogo,
                            contentDescription = item.channelName,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = item.channelName,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${item.startTime} - ${item.endTime ?: "..."}",
                style = MaterialTheme.typography.labelSmall,
                color = AccentGold,
                fontSize = 9.sp
            )
            if (item.remainingMinutes > 0) {
                Text(
                    text = "متبقي ${item.remainingMinutes}د",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(3.dp))

        LinearProgressIndicator(
            progress = { item.progressPercent / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = PrimaryRed,
            trackColor = BorderColor
        )
    }
}

// -------------------------------------------------------------------------------------------------
// TAB 2: UP NEXT TAB VIEW (3 CARDS PER ROW GRID)
// -------------------------------------------------------------------------------------------------
@Composable
fun UpNextTabView(
    items: List<NextAiringItem>,
    isRefreshing: Boolean,
    onItemClick: (Long) -> Unit,
    onChannelClick: (Long) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(3) }) {
            Column(modifier = Modifier.padding(bottom = 6.dp)) {
                Text(
                    text = "العروض القادمة (التالي) ⏰",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "مواعيد البرامج والأفلام التي ستبدأ بعد قليل",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        if (items.isEmpty()) {
            item(span = { GridItemSpan(3) }) { EmptyScheduleMessage(isRefreshing) }
        }

        items(items) { item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChannelClick(item.channelId) }
            ) {
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val posterModel = com.tvguide.app.util.rememberResolvedPoster(item.title, item.posterUrl ?: item.backdropPath, item.channelLogo)
                        AsyncImage(
                            model = posterModel,
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = if (!posterModel.isNullOrBlank() && posterModel != item.channelLogo) ContentScale.Crop else ContentScale.Fit
                        )

                        // Start Time Badge Top-End
                        Surface(
                            color = AccentCyan,
                            shape = RoundedCornerShape(bottomStart = 6.dp),
                            modifier = Modifier.align(Alignment.TopEnd)
                        ) {
                            Text(
                                text = item.startTime,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }

                        // Channel Logo Bottom-Start
                        Surface(
                            color = Color.Black.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(topEnd = 6.dp),
                            modifier = Modifier.align(Alignment.BottomStart)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = item.channelLogo,
                                    contentDescription = item.channelName,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = item.channelName,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "يبدأ ${item.startTime}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan,
                    fontSize = 10.sp
                )
            }
        }
    }
}

// -------------------------------------------------------------------------------------------------
// TAB 3: ALL SHOWS & MOVIES TAB VIEW (3 CARDS PER ROW GRID)
// -------------------------------------------------------------------------------------------------
