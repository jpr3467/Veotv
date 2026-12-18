package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.Channel
import com.example.model.ChannelWithEpg
import com.example.ui.MainUiState
import com.example.ui.components.ChannelLogoBox
import com.example.ui.components.LivePillBadge
import com.example.ui.components.formatProgramTimeRange
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.HighlightNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack

@Composable
fun EpgScreen(
    uiState: MainUiState,
    activeChannelId: Long?,
    onPlayChannel: (Channel) -> Unit,
    onRefreshEpg: (Long) -> Unit,
    onOpenPlaylists: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playlistsWithEpg = uiState.playlists.filter { !it.epgUrl.isNullOrBlank() }
    val channelsWithPrograms = uiState.liveChannels.filter { item ->
        val key = item.channel.tvgId.ifBlank { item.channel.tvgName.ifBlank { item.channel.name } }.lowercase()
        uiState.epgProgramsByChannel[key]?.isNotEmpty() == true
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (playlistsWithEpg.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(playlistsWithEpg, key = { it.id }) { playlist ->
                    OutlinedButton(
                        onClick = { onRefreshEpg(playlist.id) },
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = ElectricBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Actualizar EPG: ${playlist.name}")
                    }
                }
            }
        }

        if (channelsWithPrograms.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (uiState.totalChannelCount == 0) {
                            "Guía EPG sin datos"
                        } else {
                            "No se encontró guía EPG compatible"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Cuando tu lista M3U incluya una cabecera x-tvg-url o agregues una URL XMLTV en el gestor de listas, verás aquí la programación en tiempo real.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenPlaylists,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = ObsidianBlack
                        ),
                        modifier = Modifier.testTag("epg_open_playlists_btn")
                    ) {
                        Text("Configurar fuente EPG", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            val now = System.currentTimeMillis()
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(channelsWithPrograms, key = { it.channel.id }) { item ->
                    val key = item.channel.tvgId
                        .ifBlank { item.channel.tvgName.ifBlank { item.channel.name } }
                        .lowercase()
                    val upcoming = uiState.epgProgramsByChannel[key]
                        .orEmpty()
                        .filter { it.endTimeMillis >= now }
                        .take(5)

                    EpgChannelCard(
                        item = item,
                        programs = upcoming,
                        isActive = item.channel.id == activeChannelId,
                        onPlay = { onPlayChannel(item.channel) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EpgChannelCard(
    item: ChannelWithEpg,
    programs: List<com.example.model.EpgProgram>,
    isActive: Boolean,
    onPlay: () -> Unit
) {
    val now = System.currentTimeMillis()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onPlay),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) HighlightNavy else ElevatedNavy
        ),
        border = BorderStroke(1.dp, if (isActive) ElectricBlue else NavyOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                ChannelLogoBox(
                    logoUrl = item.channel.logoUrl,
                    channelName = item.channel.name,
                    size = 44.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.channel.category.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = ElectricBlue
                    )
                }
                IconButton(onClick = onPlay) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Reproducir ${item.channel.name}",
                        tint = ElectricBlue,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(programs, key = { it.id }) { program ->
                    val isCurrent = now in program.startTimeMillis..program.endTimeMillis
                    Surface(
                        modifier = Modifier.width(220.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) ElectricBlue.copy(alpha = 0.14f) else MidnightNavy,
                        border = BorderStroke(
                            1.dp,
                            if (isCurrent) ElectricBlue else NavyOutline
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isCurrent) {
                                    LivePillBadge(text = "AHORA")
                                }
                                Text(
                                    text = formatProgramTimeRange(program),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCurrent) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = program.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (program.description.isNotBlank()) {
                                Text(
                                    text = program.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isCurrent) {
                                Spacer(modifier = Modifier.height(2.dp))
                                LinearProgressIndicator(
                                    progress = { program.progressFraction(now) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp)),
                                    color = ElectricBlue,
                                    trackColor = ObsidianBlack
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
