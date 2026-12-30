package cu.picta.adminstudio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cu.picta.adminstudio.core.model.AdminModulesCatalog
import cu.picta.adminstudio.core.network.PictaApiClient
import cu.picta.adminstudio.core.network.SessionStore
import cu.picta.adminstudio.ui.theme.PictaAmber
import cu.picta.adminstudio.ui.theme.PictaCard
import cu.picta.adminstudio.ui.theme.PictaCardAlt
import cu.picta.adminstudio.ui.theme.PictaOrange
import cu.picta.adminstudio.ui.theme.PictaRed
import cu.picta.adminstudio.ui.theme.PictaTextMuted
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    apiClient: PictaApiClient,
    sessionStore: SessionStore,
    onNavigateToUpload: () -> Unit,
    onNavigateToVideos: () -> Unit,
    onNavigateToModeration: () -> Unit,
    onLogout: () -> Unit
) {
    val user by sessionStore.user.collectAsState()
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<JsonObject?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var remainingSec by remember { mutableStateOf(sessionStore.getRemainingSeconds()) }

    fun loadDashboard() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                summary = apiClient.getDashboardSummary()
            } catch (ex: Exception) {
                errorMsg = ex.message ?: "No se pudo cargar el resumen."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadDashboard()
        while (true) {
            remainingSec = sessionStore.getRemainingSeconds()
            delay(1000L)
        }
    }

    val visibleModules = remember(user) { AdminModulesCatalog.visibleForUser(user) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = PictaCard)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "@${user?.username ?: "usuario"}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Sesión directa: ${remainingSec / 60}m ${remainingSec % 60}s restantes",
                                style = MaterialTheme.typography.bodySmall,
                                color = PictaTextMuted
                            )
                        }
                        Row {
                            IconButton(onClick = { loadDashboard() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                            }
                            IconButton(onClick = {
                                sessionStore.clear()
                                onLogout()
                            }) {
                                Icon(Icons.Default.Logout, contentDescription = "Cerrar sesión", tint = PictaRed)
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        user?.roleNames.orEmpty().forEach { role ->
                            AssistChip(
                                onClick = {},
                                label = { Text(role, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    sessionStore.storageNotice?.let { notice ->
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = PictaAmber
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onNavigateToUpload,
                    colors = ButtonDefaults.buttonColors(containerColor = PictaOrange),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Text(" Subir video", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onNavigateToVideos,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null)
                    Text(" Mis videos")
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onNavigateToModeration,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = PictaAmber)
                Text(" Moderación (Comentarios, Denuncias, Aprobaciones)")
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = PictaCardAlt)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Resumen en tiempo real (/v2/resumen/datos/)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    when {
                        loading -> CircularProgressIndicator(color = PictaOrange)
                        errorMsg != null -> Text(errorMsg.orEmpty(), color = PictaRed)
                        summary != null -> {
                            val entries = summary!!.entries.toList()
                            if (entries.isEmpty()) {
                                Text("Sin métricas disponibles.", color = PictaTextMuted)
                            } else {
                                entries.forEach { (k, v) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = k.replace('_', ' '),
                                            color = PictaTextMuted,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = runCatching { v.jsonPrimitive.content }.getOrElse { v.toString() },
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Módulos habilitados para tu cuenta: ${visibleModules.size}",
                style = MaterialTheme.typography.bodySmall,
                color = PictaTextMuted
            )
        }
    }
}
