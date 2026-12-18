package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.security.LocalWifiSyncServer
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import kotlinx.coroutines.launch

@Composable
fun WifiSendToTvSection(
    onBuildBackupEnvelope: suspend () -> Result<String>
) {
    val scope = rememberCoroutineScope()
    val server = remember { LocalWifiSyncServer() }
    val session by server.session.collectAsState()
    val servedCount by server.servedCount.collectAsState()
    var isStarting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { server.stop() }
    }

    val active = session
    if (active == null) {
        Button(
            onClick = {
                errorMsg = null
                isStarting = true
                scope.launch {
                    val res = onBuildBackupEnvelope()
                    isStarting = false
                    res.onSuccess { envelope ->
                        server.start(envelope)
                            .onFailure { err -> errorMsg = err.message ?: "No se pudo iniciar el envío por Wi-Fi." }
                    }.onFailure { err ->
                        errorMsg = err.message ?: "No se pudo preparar el respaldo."
                    }
                }
            },
            enabled = !isStarting,
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusOutline(RoundedCornerShape(50))
                .testTag("wifi_send_to_tv_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = ElectricBlue,
                contentColor = ObsidianBlack
            )
        ) {
            if (isStarting) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = ObsidianBlack, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.Tv, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text("Enviar a TV por Wi-Fi", fontWeight = FontWeight.Bold)
        }
    } else {
        Surface(
            color = ElevatedNavy,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (servedCount > 0) Icons.Filled.CheckCircle else Icons.Filled.Wifi,
                        contentDescription = null,
                        tint = ElectricBlue
                    )
                    Text(
                        text = if (servedCount > 0) "¡Datos enviados a tu TV!" else "En tu TV toca «Recibir desde celular (Wi-Fi)»",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Dirección: ${active.displayAddress}",
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricBlue,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Código: ${active.code}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Mantén esta ventana abierta hasta que la TV termine de recibir tus listas M3U y addons.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { server.stop() },
                    border = BorderStroke(1.dp, NavyOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusOutline(RoundedCornerShape(50))
                ) {
                    Text("Detener envío Wi-Fi", color = Color.White)
                }
            }
        }
    }

    if (!errorMsg.isNullOrBlank()) {
        Text(
            text = errorMsg.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = CrimsonRed
        )
    }
}

@Composable
fun WifiReceiveFromPhoneSection(
    countryCode: String,
    phoneInput: String,
    onReceiveFromWifi: suspend (hostAndPort: String, code: String, countryCode: String, rawPhone: String) -> Result<Unit>,
    onSuccessDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var hostInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var isReceiving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    if (!expanded) {
        OutlinedButton(
            onClick = {
                errorMsg = null
                expanded = true
            },
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusOutline(RoundedCornerShape(50))
                .testTag("wifi_receive_open_button")
        ) {
            Icon(Icons.Filled.Wifi, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Recibir desde celular (Wi-Fi)", color = ElectricBlue, fontWeight = FontWeight.SemiBold)
        }
        return
    }

    Surface(
        color = ElevatedNavy,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Recibir listas y addons del celular",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            OutlinedTextField(
                value = hostInput,
                onValueChange = { hostInput = it.trim().take(24) },
                label = { Text("Dirección del celular") },
                placeholder = { Text("192.168.1.25:8765") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricBlue,
                    unfocusedBorderColor = NavyOutline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_receive_host_input")
            )
            OutlinedTextField(
                value = codeInput,
                onValueChange = { ch -> codeInput = ch.filter { it.isDigit() }.take(4) },
                label = { Text("Código de 4 dígitos") },
                placeholder = { Text("4829") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricBlue,
                    unfocusedBorderColor = NavyOutline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wifi_receive_code_input")
            )
            if (!errorMsg.isNullOrBlank()) {
                Text(
                    text = errorMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonRed
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { expanded = false },
                    enabled = !isReceiving,
                    border = BorderStroke(1.dp, NavyOutline),
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusOutline(RoundedCornerShape(50))
                ) {
                    Text("Cancelar", color = Color.White)
                }
                Button(
                    onClick = {
                        if (phoneInput.isBlank()) {
                            errorMsg = "Escribe primero tu número de celular arriba."
                            return@Button
                        }
                        errorMsg = null
                        isReceiving = true
                        scope.launch {
                            val res = onReceiveFromWifi(hostInput, codeInput, countryCode, phoneInput)
                            isReceiving = false
                            res.onSuccess { onSuccessDismiss() }
                                .onFailure { err -> errorMsg = err.message ?: "No se pudo recibir desde el celular." }
                        }
                    },
                    enabled = !isReceiving && hostInput.isNotBlank() && codeInput.length == 4,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = ObsidianBlack
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusOutline(RoundedCornerShape(50))
                        .testTag("wifi_receive_confirm_button")
                ) {
                    if (isReceiving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = ObsidianBlack, strokeWidth = 2.dp)
                    } else {
                        Text("Recibir", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
