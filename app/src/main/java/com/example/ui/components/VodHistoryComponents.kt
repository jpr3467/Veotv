package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.DebridProvider
import com.example.model.TorrentBridgeConfig
import com.example.model.VodWatchProgress
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PrimeCyan
import java.util.Locale

fun formatVodTimeMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@Composable
fun ContinueWatchingVodCard(
    progress: VodWatchProgress,
    onContinueClick: () -> Unit,
    onRemoveClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(16.dp)
    val epLabel = if (progress.mediaType == "series" && progress.episodeSeason > 0) {
        "T${progress.episodeSeason}:E${progress.episodeNumber}"
    } else ""
    val timeLabel = buildString {
        if (epLabel.isNotBlank()) {
            append(epLabel)
            append(" • ")
        }
        append(formatVodTimeMs(progress.positionMs))
        if (progress.durationMs > 0L) {
            append(" / ")
            append(formatVodTimeMs(progress.durationMs))
        }
    }

    Card(
        modifier = modifier
            .width(208.dp)
            .clip(cardShape)
            .tvFocusOutline(cardShape)
            .clickable(onClick = onContinueClick)
            .testTag("continue_watching_card_${progress.mediaKey}"),
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = ElevatedNavy),
        border = BorderStroke(1.dp, PrimeCyan.copy(alpha = 0.48f))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(MidnightNavy),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (progress.mediaType == "series") Icons.Filled.Tv else Icons.Filled.Movie,
                    contentDescription = null,
                    tint = ElectricBlue.copy(alpha = 0.45f),
                    modifier = Modifier.size(34.dp)
                )
                val img = progress.backgroundUrl.ifBlank { progress.posterUrl }
                if (img.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(img)
                            .size(360, 225)
                            .crossfade(false)
                            .build(),
                        contentDescription = progress.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, ObsidianBlack.copy(alpha = 0.85f))
                            )
                        )
                )
                Surface(
                    shape = CircleShape,
                    color = PrimeCyan,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Seguir viendo ${progress.title}",
                            tint = ObsidianBlack,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                if (onRemoveClick != null) {
                    IconButton(
                        onClick = onRemoveClick,
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = ObsidianBlack.copy(alpha = 0.65f),
                            modifier = Modifier.size(24.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Quitar de Seguir viendo",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                if (progress.durationMs > 0L) {
                    LinearProgressIndicator(
                        progress = { progress.progressFraction.coerceIn(0.03f, 1f) },
                        color = PrimeCyan,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
            }
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = progress.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TorrentBridgeDialog(
    currentConfig: TorrentBridgeConfig,
    onDismiss: () -> Unit,
    onSave: (torrServerUrl: String, provider: DebridProvider, token: String?) -> Unit
) {
    var torrUrl by remember(currentConfig) { mutableStateOf(currentConfig.torrServerUrl) }
    var selectedProvider by remember(currentConfig) { mutableStateOf(currentConfig.debridProvider) }
    var debridToken by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightNavy,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Settings, contentDescription = null, tint = ElectricBlue)
                Text("Motor P2P / Debrid", color = Color.White)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Reproduce enlaces P2P (torrent) directo en VortexTV usando TorrServer en tu TV/red Wi-Fi o con tu cuenta Debrid (Real-Debrid, TorBox o AllDebrid) para obtener video 4K HTTP sin lag.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = torrUrl,
                    onValueChange = { torrUrl = it },
                    label = { Text("URL de TorrServer (opcional)") },
                    placeholder = { Text("http://127.0.0.1:8090") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = NavyOutline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("torrserver_url_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = torrUrl.trim() == "http://127.0.0.1:8090",
                        onClick = { torrUrl = "http://127.0.0.1:8090" },
                        label = { Text("Usar TV local (127.0.0.1:8090)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricBlue,
                            selectedLabelColor = ObsidianBlack,
                            containerColor = ElevatedNavy,
                            labelColor = Color.White
                        )
                    )
                }

                Text(
                    text = "Proveedor Debrid (opcional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricBlue
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DebridProvider.entries.forEach { provider ->
                        FilterChip(
                            selected = selectedProvider == provider,
                            onClick = { selectedProvider = provider },
                            label = { Text(provider.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricBlue,
                                selectedLabelColor = ObsidianBlack,
                                containerColor = ElevatedNavy,
                                labelColor = Color.White
                            )
                        )
                    }
                }

                if (selectedProvider != DebridProvider.NONE) {
                    OutlinedTextField(
                        value = debridToken,
                        onValueChange = { debridToken = it },
                        label = { Text("API Key / Token de ${selectedProvider.displayName}") },
                        placeholder = {
                            Text(if (currentConfig.hasDebridToken) "Guardada (escribe para reemplazar)" else "Pega tu token aquí")
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = NavyOutline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("debrid_token_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tokenToSave = when {
                        selectedProvider == DebridProvider.NONE -> ""
                        debridToken.isNotBlank() -> debridToken
                        else -> null
                    }
                    onSave(torrUrl, selectedProvider, tokenToSave)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    contentColor = ObsidianBlack
                ),
                modifier = Modifier.testTag("save_torrent_bridge_button")
            ) {
                Text("Guardar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
