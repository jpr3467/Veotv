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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    onRegister: suspend (countryCode: String, rawPhone: String, pin: String, displayName: String) -> Result<PhoneAccountProfile>,
    onSignIn: suspend (countryCode: String, rawPhone: String, pin: String) -> Result<Pair<PhoneAccountProfile, Int>>,
    onSignOut: () -> Unit,
    onRequestExportBackup: (pin: String) -> Unit,
    onRequestImportBackup: (countryCode: String, rawPhone: String, pin: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(initialMode) }
    var countryCode by remember { mutableStateOf("+57") }
    var phoneInput by remember { mutableStateOf("") }
    var pinInput by remember { mutableStateOf("") }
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
                        }
                    }

                    Text(
                        text = "Tus listas M3U, addons Stremio/Nuvio y progreso de Seguir viendo se guardan automáticamente con tu número. Para pasarlos a otro celular o TV, exporta un archivo .vortex cifrado con tu PIN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 8) pinInput = it },
                        label = { Text("Confirma tu PIN para exportar (.vortex)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = ElectricBlue) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_pin_input")
                    )

                    Button(
                        onClick = {
                            if (pinInput.trim().length < 4) {
                                errorMsg = "Ingresa tu PIN de 4 a 8 dígitos para cifrar el respaldo."
                            } else {
                                errorMsg = null
                                onRequestExportBackup(pinInput.trim())
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_vortex_backup_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = ObsidianBlack
                        )
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Exportar respaldo para otro dispositivo", fontWeight = FontWeight.Bold)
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
                                modifier = Modifier.testTag("phone_auth_mode_${option.name}")
                            )
                        }
                    }

                    Text(
                        text = if (mode == PhoneAuthMode.REGISTER) {
                            "Registra tu número de celular y un PIN de 4 a 8 dígitos. Tus listas M3U, addons y progreso quedarán protegidos bajo tu número."
                        } else {
                            "Inicia sesión con tu número de celular y PIN para restaurar tus listas M3U y addons, o importa tu archivo .vortex desde otro dispositivo."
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
                                )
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

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { ch -> pinInput = ch.filter { !it.isWhitespace() }.take(8) },
                        label = { Text("PIN de seguridad (4-8 caracteres)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = ElectricBlue) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = NavyOutline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("phone_pin_input")
                    )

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

                    OutlinedButton(
                        onClick = {
                            if (phoneInput.isBlank() || pinInput.trim().length < 4) {
                                errorMsg = "Ingresa primero tu número y PIN para abrir tu respaldo .vortex."
                            } else {
                                errorMsg = null
                                onRequestImportBackup(countryCode, phoneInput, pinInput.trim())
                            }
                        },
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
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
                                onRegister(countryCode, phoneInput, pinInput, nameInput).map { Unit }
                            } else {
                                onSignIn(countryCode, phoneInput, pinInput).map { Unit }
                            }
                            isBusy = false
                            res.onSuccess { onDismiss() }
                                .onFailure { err -> errorMsg = err.message ?: "Error al procesar la cuenta." }
                        }
                    },
                    enabled = !isBusy && phoneInput.isNotBlank() && pinInput.length >= 4,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        contentColor = ObsidianBlack
                    ),
                    modifier = Modifier.testTag("confirm_phone_auth_button")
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
            TextButton(onClick = onDismiss) {
                Text(if (activeProfile != null) "Cerrar" else "Cancelar")
            }
        }
    )
}
