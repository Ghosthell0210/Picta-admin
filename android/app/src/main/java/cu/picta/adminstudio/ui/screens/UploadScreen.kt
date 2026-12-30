package cu.picta.adminstudio.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import cu.picta.adminstudio.core.model.CanalDto
import cu.picta.adminstudio.core.model.PlaylistCanalDto
import cu.picta.adminstudio.core.model.PublicationUploadRequest
import cu.picta.adminstudio.core.model.TipologiaRef
import cu.picta.adminstudio.core.network.PictaApiClient
import cu.picta.adminstudio.ui.theme.PictaAmber
import cu.picta.adminstudio.ui.theme.PictaCard
import cu.picta.adminstudio.ui.theme.PictaCardAlt
import cu.picta.adminstudio.ui.theme.PictaGreen
import cu.picta.adminstudio.ui.theme.PictaOrange
import cu.picta.adminstudio.ui.theme.PictaRed
import cu.picta.adminstudio.ui.theme.PictaTextMuted
import cu.picta.adminstudio.upload.VideoUploadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadScreen(
    apiClient: PictaApiClient,
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workManager = remember { WorkManager.getInstance(context) }
    val workInfos by workManager.getWorkInfosByTagFlow("picta_upload").collectAsState(initial = emptyList())

    var canales by remember { mutableStateOf<List<CanalDto>>(emptyList()) }
    var tipologias by remember { mutableStateOf<List<TipologiaRef>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<PlaylistCanalDto>>(emptyList()) }

    var selectedCanal by remember { mutableStateOf<CanalDto?>(null) }
    var selectedTipologia by remember { mutableStateOf<TipologiaRef?>(null) }
    var selectedPlaylist by remember { mutableStateOf<PlaylistCanalDto?>(null) }

    var nombre by remember { mutableStateOf("") }
    var descripcion by remember { mutableStateOf("") }
    var clasificacion by remember { mutableStateOf("ATP") }
    var publicado by remember { mutableStateOf(true) }
    var descargable by remember { mutableStateOf(true) }
    var mostrarComentarios by remember { mutableStateOf(true) }
    var internacional by remember { mutableStateOf(false) }

    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var videoName by remember { mutableStateOf("") }
    var videoMime by remember { mutableStateOf("video/mp4") }

    var posterUri by remember { mutableStateOf<Uri?>(null) }
    var posterName by remember { mutableStateOf("") }

    var subUri by remember { mutableStateOf<Uri?>(null) }
    var subName by remember { mutableStateOf("") }

    var canalExpanded by remember { mutableStateOf(false) }
    var tipoExpanded by remember { mutableStateOf(false) }
    var playlistExpanded by remember { mutableStateOf(false) }
    var isEnqueueing by remember { mutableStateOf(false) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            takePersistableReadPermission(context, uri)
            videoUri = uri
            videoName = queryFileName(context, uri) ?: "video.mp4"
            videoMime = context.contentResolver.getType(uri) ?: "video/mp4"
            if (nombre.isBlank()) {
                nombre = videoName.substringBeforeLast('.')
            }
        }
    }

    val posterPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            takePersistableReadPermission(context, uri)
            posterUri = uri
            posterName = queryFileName(context, uri) ?: "poster.jpg"
        }
    }

    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            takePersistableReadPermission(context, uri)
            subUri = uri
            subName = queryFileName(context, uri) ?: "subtitulo.vtt"
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            canales = apiClient.getCanales()
            tipologias = apiClient.getTipologias()
            if (selectedCanal == null && canales.isNotEmpty()) selectedCanal = canales.first()
            if (selectedTipologia == null && tipologias.isNotEmpty()) selectedTipologia = tipologias.first()
        }.onFailure {
            snackbarHostState.showSnackbar("No se pudieron cargar canales/tipologías: ${it.message}")
        }
    }

    LaunchedEffect(selectedCanal?.id) {
        selectedCanal?.let { canal ->
            runCatching {
                playlists = apiClient.getChannelPlaylists(canal.id)
                selectedPlaylist = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Subida directa a MinIO + Picta API",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Corre en segundo plano con WorkManager y reintentos automáticos.",
            style = MaterialTheme.typography.bodySmall,
            color = PictaTextMuted
        )

        if (workInfos.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PictaCardAlt)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Cola de subidas en segundo plano", fontWeight = FontWeight.Bold)
                    workInfos.take(5).forEach { info ->
                        val pct = info.progress.getInt(VideoUploadWorker.KEY_PROGRESS_PCT, 0)
                        val warning = info.outputData.getString(VideoUploadWorker.KEY_OUT_WARNING)
                        val error = info.outputData.getString(VideoUploadWorker.KEY_OUT_ERROR)
                        val titlePrefix = info.progress.getString(VideoUploadWorker.KEY_NOMBRE)
                            ?: info.outputData.getString(VideoUploadWorker.KEY_NOMBRE)
                        val rawStatus = info.progress.getString(VideoUploadWorker.KEY_PROGRESS_MSG)
                            ?: error
                            ?: warning
                            ?: when (info.state) {
                                WorkInfo.State.SUCCEEDED -> "Completado correctamente"
                                WorkInfo.State.CANCELLED -> "Cancelado"
                                else -> info.state.name
                            }
                        val msg = if (!titlePrefix.isNullOrBlank()) "$titlePrefix — $rawStatus" else rawStatus
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        info.state == WorkInfo.State.SUCCEEDED && !warning.isNullOrBlank() -> PictaAmber
                                        info.state == WorkInfo.State.SUCCEEDED -> PictaGreen
                                        info.state == WorkInfo.State.FAILED -> PictaRed
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                if (!info.state.isFinished) {
                                    IconButton(onClick = { workManager.cancelWorkById(info.id) }) {
                                        Icon(Icons.Default.Cancel, contentDescription = "Cancelar")
                                    }
                                }
                            }
                            if (!info.state.isFinished) {
                                LinearProgressIndicator(
                                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                                    color = PictaOrange,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = PictaCard)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { videoPicker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.VideoFile, contentDescription = null)
                    Text(
                        if (videoName.isBlank()) " Seleccionar video *" else " Video: $videoName",
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { posterPicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null)
                        Text(if (posterName.isBlank()) " Póster" else " $posterName", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { subPicker.launch(arrayOf("text/vtt", "application/x-subrip", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Subtitles, contentDescription = null)
                        Text(if (subName.isBlank()) " Subtítulo" else " $subName", maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Título *") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = descripcion,
                    onValueChange = { descripcion = it },
                    label = { Text("Sinopsis / Descripción *") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                ExposedDropdownMenuBox(
                    expanded = canalExpanded,
                    onExpandedChange = { canalExpanded = !canalExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedCanal?.nombre ?: "Seleccionar canal",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Canal *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = canalExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = canalExpanded,
                        onDismissRequest = { canalExpanded = false }
                    ) {
                        canales.forEach { canal ->
                            DropdownMenuItem(
                                text = { Text(canal.nombre) },
                                onClick = {
                                    selectedCanal = canal
                                    canalExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = tipoExpanded,
                    onExpandedChange = { tipoExpanded = !tipoExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedTipologia?.nombre ?: "Seleccionar tipología",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Tipología *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = tipoExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = tipoExpanded,
                        onDismissRequest = { tipoExpanded = false }
                    ) {
                        tipologias.forEach { tip ->
                            DropdownMenuItem(
                                text = { Text("${tip.nombre} (${tip.modelo ?: "video"})") },
                                onClick = {
                                    selectedTipologia = tip
                                    tipoExpanded = false
                                }
                            )
                        }
                    }
                }

                if (playlists.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = playlistExpanded,
                        onExpandedChange = { playlistExpanded = !playlistExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedPlaylist?.nombre ?: "Sin lista de reproducción",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Lista del canal (opcional)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = playlistExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = playlistExpanded,
                            onDismissRequest = { playlistExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Ninguna") },
                                onClick = {
                                    selectedPlaylist = null
                                    playlistExpanded = false
                                }
                            )
                            playlists.forEach { pl ->
                                DropdownMenuItem(
                                    text = { Text(pl.nombre) },
                                    onClick = {
                                        selectedPlaylist = pl
                                        playlistExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = clasificacion,
                    onValueChange = { clasificacion = it },
                    label = { Text("Clasificación (ej. ATP, +12, +16, +18)") },
                    modifier = Modifier.fillMaxWidth()
                )

                SwitchRow("Publicar al finalizar conversión", publicado) { publicado = it }
                SwitchRow("Permitir descarga local", descargable) { descargable = it }
                SwitchRow("Mostrar comentarios", mostrarComentarios) { mostrarComentarios = it }
                SwitchRow("Visible internacionalmente", internacional) { internacional = it }

                Button(
                    onClick = {
                        val vUri = videoUri
                        val canal = selectedCanal
                        val tip = selectedTipologia
                        if (vUri == null || nombre.isBlank() || canal == null || tip == null) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Completa video, título, canal y tipología.")
                            }
                            return@Button
                        }
                        val req = PublicationUploadRequest(
                            nombre = nombre.trim(),
                            descripcion = descripcion.trim(),
                            canalId = canal.id,
                            tipologiaId = tip.id,
                            modelo = tip.modelo ?: "video",
                            publicado = publicado,
                            descargable = descargable,
                            mostrarComentarios = mostrarComentarios,
                            internacional = internacional,
                            clasificacion = clasificacion.trim().ifBlank { "ATP" },
                            playlistId = selectedPlaylist?.id,
                            videoUriString = vUri.toString(),
                            videoFileName = videoName,
                            videoMimeType = videoMime,
                            posterUriString = posterUri?.toString(),
                            posterFileName = posterName.takeIf { it.isNotBlank() },
                            subtitleUriString = subUri?.toString(),
                            subtitleFileName = subName.takeIf { it.isNotBlank() }
                        )
                        isEnqueueing = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    VideoUploadWorker.enqueue(context, req)
                                }
                                snackbarHostState.showSnackbar("Subida encolada en segundo plano")
                            } catch (ex: Exception) {
                                snackbarHostState.showSnackbar(
                                    "No se pudo encolar la subida: ${ex.message ?: ex.javaClass.simpleName}"
                                )
                            } finally {
                                isEnqueueing = false
                            }
                        }
                    },
                    enabled = !isEnqueueing,
                    colors = ButtonDefaults.buttonColors(containerColor = PictaOrange),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Text(
                        if (isEnqueueing) " Preparando archivo..." else " Iniciar subida directa",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun takePersistableReadPermission(context: Context, uri: Uri) {
    try {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    } catch (ex: Exception) {
        Log.w("UploadScreen", "Persistable URI permission unavailable (${ex.javaClass.simpleName}); worker will stage locally if needed.")
    }
}

private fun queryFileName(context: Context, uri: Uri): String? {
    return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
    }
}
