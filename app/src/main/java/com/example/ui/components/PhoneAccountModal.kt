package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.model.PhoneAccountProfile
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.ObsidianBlack
import kotlinx.coroutines.launch

enum class PhoneAuthMode(val label: String) {
    REGISTER("Registrarse"),
    SIGN_IN("Iniciar sesión")
}

private val COUNTRY_CODES = listOf(
    "+57" to "CO +57",
    "+52" to "MX +52",
    "+1" to "US +1",
    "+34" to "ES +34",
    "+54" to "AR +54",
    "+51" to "PE +51",
    "+56" to "CL +56"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhoneAccountDialog(
    activeProfile: PhoneAccountProfile?,
    initialMode: PhoneAuthMode = PhoneAuthMode.REGISTER,
    onDismiss: () -> Unit,
    onRegister: suspend (countryCode: String, rawPhone: String, displayName: String) -> Result<PhoneAccountProfile>,
    onSignIn: suspend (countryCode: String, rawPhone: String) -> Result<Pair<PhoneAccountProfile, Int>>,
    onSignOut: () -> Unit,
    onRequestExportBackup: () -> Unit,
    onRequestImportBackup: (countryCode: String, rawPhone: String) -> Unit,
    onRestoreSavedItems: (suspend () -> Result<String>)? = null,
    onBuildWifiBackup: (suspend () -> Result<String>)? = null,
    onReceiveFromWifi: (suspend (hostAndPort: String, code: String, countryCode: String, rawPhone: String) -> Result<Unit>)? = null
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(initialMode) }
    var countryCode by remember { mutableStateOf("+57") }
    var phoneInput by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightNavy,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = ElectricBlue)
                Text(
                    text = if (activeProfile != null) "Tu cuenta de celular" else "Cuenta con Celular",
                    color = Color.White
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (activeProfile != null) {
                    Surface(
                        color = ElevatedNavy,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = activeProfile.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Número: ${activeProfile.phoneE164}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ElectricBlue
                            )
                            Text(
                                text = "Respaldados: ${activeProfile.savedPlaylistsCount} listas M3U • ${activeProfile.savedAddonsCount} addons",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Pantallas: ${activeProfile.linkedScreensCount} de ${activeProfile.maxScreensAllowed}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlue
                            )
                        }
                    }

                    Text(
                        text = "Solo necesitas tu número de celular y puedes usarlo hasta en ${PhoneAccountProfile.MAX_SCREENS} pantallas. Para pasar tus listas M3U, addons y progreso a tu TV al instante usa Wi-Fi o exporta tu archivo .vortex.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (onBuildWifiBackup != null) {
                        WifiSendToTvSection(onBuildBackupEnvelope = onBuildWifiBackup)
                    }

                    if (onReceiveFromWifi != null) {
                        val activeCc = remember(activeProfile.phoneE164) {
                            COUNTRY_CODES.firstOrNull { activeProfile.phoneE164.startsWith(it.first) }?.first ?: "+57"
                        }
                        WifiReceiveFromPhoneSection(
                            countryCode = activeCc,
                            phoneInput = activeProfile.phoneE164,
                            onReceiveFromWifi = onReceiveFromWifi,
                            onSuccessDismiss = onDismiss
                        )
                    }

                    if (onRestoreSavedItems != null) {
                        OutlinedButton(
                            onClick = {
                                errorMsg = null
                                isBusy = true
                                scope.launch {
                                    val res = onRestoreSavedItems()
                                    isBusy = false
                                    res.onFailure { err ->
                                        errorMsg = err.message ?: "No se pudieron restaurar los elementos."
                                    }
                                }
                            },
                            enabled = !isBusy,
                            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusOutline(RoundedCornerShape(50))
                                .testTag("restore_saved_vault_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = ElectricBlue,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Filled.Sync, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Restaurar listas y addons guardados", color = ElectricBlue)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            errorMsg = null
                            onRequestExportBackup()
                        },
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusOutline(RoundedCornerShape(50))
                            .testTag("export_vortex_backup_button")
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Exportar archivo .vortex", color = ElectricBlue)
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Text(
                            text = errorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonRed
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            onSignOut()
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusOutline(RoundedCornerShape(50))
                            .testTag("phone_sign_out_button")
                    ) {
                        Text("Cerrar sesión en este equipo", color = CrimsonRed)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PhoneAuthMode.entries.forEach { option ->
                            FilterChip(
                                selected = mode == option,
                                onClick = {
                                    mode = option
                                    errorMsg = null
                                },
                                label = { Text(option.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricBlue,
                                    selectedLabelColor = ObsidianBlack,
                                    containerColor = ElevatedNavy,
                                    labelColor = Color.White
                                ),
                                modifier = Modifier
                                    .tvFocusOutline(RoundedCornerShape(8.dp))
                                    .testTag("phone_auth_mode_${option.name}")
                            )
                        }
                    }

                    Text(
                        text = if (mode == PhoneAuthMode.REGISTER) {
                            "Regístrate solo con tu número de celular. Podrás usarlo hasta en ${PhoneAccountProfile.MAX_SCREENS} pantallas entre celulares y TVs para guardar tus listas M3U, addons y progreso."
                        } else {
                            "Ingresa solo con tu número de celular hasta en ${PhoneAccountProfile.MAX_SCREENS} pantallas, o importa tu archivo .vortex desde otro celular o TV."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        COUNTRY_CODES.forEach { (code, label) ->
                            FilterChip(
                                selected = countryCode == code,
                                onClick = { countryCode = code },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricBlue,
                                    selectedLabelColor = ObsidianBlack,
                                    containerColor = ElevatedNavy,
                                    labelColor = Color.White
                                ),
                                modifier = Modifier.tvFocusOutline(RoundedCornerShape(8.dp))
                            )
                        }
                    }

                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { ch -> phoneInput = ch.filter { it.isDigit() || it == '+' || it == ' ' }.take(16) },
                        label = { Text("Número de celular") },
                        placeholder = { Text("3001234567") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        leadingIcon = { Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = ElectricBlue) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = NavyOutline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("phone_number_input")
                    )

                    if (mode == PhoneAuthMode.REGISTER) {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it.take(40) },
                            label = { Text("Tu nombre o apodo (opcional)") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = ElectricBlue) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricBlue,
                                unfocusedBorderColor = NavyOutline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("phone_display_name_input")
                        )
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Surface(
                            color = CrimsonRed.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = NavyOutline)

                    if (onReceiveFromWifi != null) {
                        WifiReceiveFromPhoneSection(
                            countryCode = countryCode,
                            phoneInput = phoneInput,
                            onReceiveFromWifi = onReceiveFromWifi,
                            onSuccessDismiss = onDismiss
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (phoneInput.isBlank()) {
                                errorMsg = "Ingresa primero tu número de celular para abrir tu respaldo .vortex."
                            } else {
                                errorMsg = null
                                onRequestImportBackup(countryCode, phoneInput)
                            }
                        },
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusOutline(RoundedCornerShape(50))
                            .testTag("import_vortex_backup_button")
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Importar respaldo (.vortex) de otro equipo", color = ElectricBlue)
                    }
                }
            }
        },
        confirmButton = {
            if (activeProfile == null) {
                Button(
                    onClick = {
                        errorMsg = null
                        isBusy = true
                        scope.launch {
                            val res = if (mode == PhoneAuthMode.REGISTER) {
                                onRegister(countryCode, phoneInput, nameInput).map { Unit }
                            } else {
                                onSignIn(countryCode, phoneInput).map { Unit }
                            }
                            isBusy = false
                            res.onSuccess { onDismiss() }
                                .onFailure { err -> errorMsg = err.message ?: "Error al procesar la cuenta." }
                        }
                    },
                    enabled = !isBusy && phoneInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = ObsidianBlack
                    ),
                    modifier = Modifier
                        .tvFocusOutline(RoundedCornerShape(50))
                        .testTag("confirm_phone_auth_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = ObsidianBlack,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = if (mode == PhoneAuthMode.REGISTER) "Crear cuenta" else "Entrar",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusOutline(RoundedCornerShape(50))
            ) {
                Text(if (activeProfile != null) "Cerrar" else "Cancelar")
            }
        }
    )
}
