package cu.picta.adminstudio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cu.picta.adminstudio.core.model.PublicacionDto
import cu.picta.adminstudio.core.network.PictaApiClient
import cu.picta.adminstudio.ui.theme.PictaAmber
import cu.picta.adminstudio.ui.theme.PictaCard
import cu.picta.adminstudio.ui.theme.PictaGreen
import cu.picta.adminstudio.ui.theme.PictaOrange
import cu.picta.adminstudio.ui.theme.PictaRed
import cu.picta.adminstudio.ui.theme.PictaTextMuted
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PublicationsScreen(
    apiClient: PictaApiClient,
    snackbarHostState: SnackbarHostState
) {
    val scope = rememberCoroutineScope()
    var publications by remember { mutableStateOf<List<PublicacionDto>>(emptyList()) }
    var totalCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(1) }
    var selectedFilter by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var editingPub by remember { mutableStateOf<PublicacionDto?>(null) }
    var deletingPub by remember { mutableStateOf<PublicacionDto?>(null) }

    fun fetch(page: Int = currentPage) {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val resp = apiClient.getPublications(
                    page = page,
                    pageSize = 15,
                    filterTab = selectedFilter,
                    searchQuery = searchQuery
                )
                publications = resp.results
                totalCount = resp.count
                currentPage = page
            } catch (ex: Exception) {
                errorMsg = ex.message ?: "Error al cargar videos."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(selectedFilter) {
        fetch(1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar por título...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { fetch(1) }) {
                Icon(Icons.Default.Refresh, contentDescription = "Buscar / Recargar")
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val filters = listOf(
                "all" to "Todos",
                "publicado" to "Publicados",
                "lista" to "Listos",
                "convertida" to "Convirtiendo"
            )
            filters.forEach { (key, label) ->
                FilterChip(
                    selected = selectedFilter == key,
                    onClick = { selectedFilter = key },
                    label = { Text(label) }
                )
            }
        }

        Text(
            text = "Total: $totalCount publicaciones · Página $currentPage",
            style = MaterialTheme.typography.labelMedium,
            color = PictaTextMuted
        )

        when {
            loading -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = PictaOrange)
                }
            }
            errorMsg != null -> {
                Text(errorMsg.orEmpty(), color = PictaRed)
                Button(onClick = { fetch(currentPage) }) { Text("Reintentar") }
            }
            publications.isEmpty() -> {
                Text("No hay publicaciones para este filtro.", color = PictaTextMuted)
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(publications, key = { it.id }) { pub ->
                        PublicationCard(
                            pub = pub,
                            onTogglePublish = {
                                scope.launch {
                                    runCatching { apiClient.togglePublished(pub) }
                                        .onSuccess {
                                            snackbarHostState.showSnackbar("Estado actualizado")
                                            fetch(currentPage)
                                        }
                                        .onFailure { snackbarHostState.showSnackbar(it.message ?: "Error") }
                                }
                            },
                            onConvert = {
                                scope.launch {
                                    val minioId = pub.minioId
                                    if (minioId.isBlank()) {
                                        snackbarHostState.showSnackbar("Sin identificador MinIO válido")
                                        return@launch
                                    }
                                    runCatching {
                                        apiClient.proxyNomadAction("convert", minioId, pub.descargable)
                                        apiClient.patchPublicationFlags(pub, convertido = false)
                                    }.onSuccess {
                                        snackbarHostState.showSnackbar("Conversión iniciada")
                                        fetch(currentPage)
                                    }.onFailure {
                                        snackbarHostState.showSnackbar(it.message ?: "Error al convertir")
                                    }
                                }
                            },
                            onToggleInternacional = {
                                scope.launch {
                                    runCatching {
                                        apiClient.patchPublicationFlags(pub, internacional = !pub.internacional)
                                    }.onSuccess {
                                        snackbarHostState.showSnackbar("Visibilidad internacional actualizada")
                                        fetch(currentPage)
                                    }.onFailure { snackbarHostState.showSnackbar(it.message ?: "Error") }
                                }
                            },
                            onToggleDescargable = {
                                scope.launch {
                                    val minioId = pub.minioId
                                    runCatching {
                                        apiClient.patchPublicationFlags(pub, descargable = !pub.descargable)
                                        if (minioId.isNotBlank()) {
                                            val act = if (pub.descargable) "delete_download" else "generate_download"
                                            apiClient.proxyNomadAction(act, minioId)
                                        }
                                    }.onSuccess {
                                        snackbarHostState.showSnackbar("Opción de descarga actualizada")
                                        fetch(currentPage)
                                    }.onFailure { snackbarHostState.showSnackbar(it.message ?: "Error") }
                                }
                            },
                            onDestacar = {
                                scope.launch {
                                    runCatching { apiClient.destacarPublication(pub.id, !pub.destacar) }
                                        .onSuccess {
                                            snackbarHostState.showSnackbar("Destacado actualizado")
                                            fetch(currentPage)
                                        }
                                        .onFailure { snackbarHostState.showSnackbar(it.message ?: "Error") }
                                }
                            },
                            onEdit = { editingPub = pub },
                            onDelete = { deletingPub = pub }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = { if (currentPage > 1) fetch(currentPage - 1) },
                        enabled = currentPage > 1
                    ) {
                        Text("Anterior")
                    }
                    OutlinedButton(
                        onClick = { fetch(currentPage + 1) },
                        enabled = currentPage * 15 < totalCount
                    ) {
                        Text("Siguiente")
                    }
                }
            }
        }
    }

    editingPub?.let { target ->
        EditPublicationDialog(
            pub = target,
            onDismiss = { editingPub = null },
            onSave = { newName, newDesc ->
                scope.launch {
                    runCatching {
                        apiClient.patchPublicationFlags(target, nombre = newName, descripcion = newDesc)
                    }.onSuccess {
                        editingPub = null
                        snackbarHostState.showSnackbar("Publicación actualizada")
                        fetch(currentPage)
                    }.onFailure {
                        snackbarHostState.showSnackbar(it.message ?: "No se pudo editar")
                    }
                }
            }
        )
    }

    deletingPub?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingPub = null },
            title = { Text("Eliminar publicación") },
            text = { Text("¿Seguro que deseas eliminar \"${target.nombre}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        runCatching { apiClient.deletePublication(target.id) }
                            .onSuccess {
                                deletingPub = null
                                snackbarHostState.showSnackbar("Eliminada")
                                fetch(currentPage)
                            }
                            .onFailure { snackbarHostState.showSnackbar(it.message ?: "Error al eliminar") }
                    }
                }) {
                    Text("Eliminar", color = PictaRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPub = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun PublicationCard(
    pub: PublicacionDto,
    onTogglePublish: () -> Unit,
    onConvert: () -> Unit,
    onToggleInternacional: () -> Unit,
    onToggleDescargable: () -> Unit,
    onDestacar: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PictaCard),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (!pub.urlImagen.isNullOrBlank()) {
                    AsyncImage(
                        model = pub.urlImagen,
                        contentDescription = pub.nombre,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 96.dp, height = 64.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pub.nombre,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = listOfNotNull(
                            pub.canal?.nombre,
                            pub.categoria?.tipologia?.nombre
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = PictaTextMuted
                    )
                }
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Opciones")
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (pub.publicado) "Despublicar" else "Publicar") },
                            leadingIcon = {
                                Icon(
                                    if (pub.publicado) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            },
                            onClick = { menuExpanded = false; onTogglePublish() }
                        )
                        DropdownMenuItem(
                            text = { Text("Editar título / sinopsis") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = { menuExpanded = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text("Convertir video (Nomad)") },
                            leadingIcon = { Icon(Icons.Default.Sync, contentDescription = null) },
                            onClick = { menuExpanded = false; onConvert() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (pub.descargable) "Desactivar descarga" else "Habilitar descarga") },
                            leadingIcon = { Icon(Icons.Default.CloudDownload, contentDescription = null) },
                            onClick = { menuExpanded = false; onToggleDescargable() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (pub.internacional) "Solo Cuba" else "Hacer internacional") },
                            leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) },
                            onClick = { menuExpanded = false; onToggleInternacional() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (pub.destacar) "Quitar destacado" else "Destacar") },
                            leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) },
                            onClick = { menuExpanded = false; onDestacar() }
                        )
                        DropdownMenuItem(
                            text = { Text("Eliminar", color = PictaRed) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = PictaRed) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val badgeColor = when {
                    !pub.convertido -> PictaAmber
                    pub.publicado -> PictaGreen
                    else -> PictaTextMuted
                }
                AssistChip(
                    onClick = onTogglePublish,
                    label = { Text(pub.statusLabel, color = badgeColor) },
                    colors = AssistChipDefaults.assistChipColors()
                )
                pub.cantVisitas?.let {
                    Text("$it vistas", style = MaterialTheme.typography.labelSmall, color = PictaTextMuted)
                }
                pub.cantComentarios?.let {
                    Text("· $it com.", style = MaterialTheme.typography.labelSmall, color = PictaTextMuted)
                }
            }
        }
    }
}

@Composable
private fun EditPublicationDialog(
    pub: PublicacionDto,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var title by remember { mutableStateOf(pub.nombre) }
    var desc by remember { mutableStateOf(pub.descripcion.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar publicación") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Descripción") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (title.isNotBlank()) onSave(title.trim(), desc.trim()) }
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
