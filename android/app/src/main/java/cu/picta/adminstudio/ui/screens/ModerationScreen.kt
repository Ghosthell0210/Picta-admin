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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cu.picta.adminstudio.core.model.AprobacionDto
import cu.picta.adminstudio.core.model.ComentarioDto
import cu.picta.adminstudio.core.model.DenunciaDto
import cu.picta.adminstudio.core.model.SugerenciaDto
import cu.picta.adminstudio.core.network.PictaApiClient
import cu.picta.adminstudio.core.network.SessionStore
import cu.picta.adminstudio.ui.theme.PictaAmber
import cu.picta.adminstudio.ui.theme.PictaCard
import cu.picta.adminstudio.ui.theme.PictaGreen
import cu.picta.adminstudio.ui.theme.PictaOrange
import cu.picta.adminstudio.ui.theme.PictaRed
import cu.picta.adminstudio.ui.theme.PictaTextMuted
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModerationScreen(
    apiClient: PictaApiClient,
    sessionStore: SessionStore,
    snackbarHostState: SnackbarHostState
) {
    val user by sessionStore.user.collectAsState()
    val scope = rememberCoroutineScope()
    val isAdmin = user?.hasAnyRole(listOf("Administrador")) == true

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = remember(isAdmin) {
        buildList {
            add("Comentarios")
            if (isAdmin) {
                add("Denuncias")
                add("Aprobaciones")
            }
            add("Sugerencias")
        }
    }

    var comments by remember { mutableStateOf<List<ComentarioDto>>(emptyList()) }
    var denuncias by remember { mutableStateOf<List<DenunciaDto>>(emptyList()) }
    var approvals by remember { mutableStateOf<List<AprobacionDto>>(emptyList()) }
    var sugerencias by remember { mutableStateOf<List<SugerenciaDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var replyingTo by remember { mutableStateOf<ComentarioDto?>(null) }

    fun loadTab(index: Int = selectedTab) {
        val label = tabs.getOrNull(index) ?: return
        loading = true
        errorMsg = null
        scope.launch {
            try {
                when (label) {
                    "Comentarios" -> comments = apiClient.getComments().results
                    "Denuncias" -> denuncias = apiClient.getDenuncias().results
                    "Aprobaciones" -> approvals = apiClient.getApprovals().results
                    "Sugerencias" -> sugerencias = apiClient.getSugerencias().results
                }
            } catch (ex: Exception) {
                errorMsg = ex.message ?: "Error al cargar $label"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(selectedTab, tabs) {
        loadTab(selectedTab)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Moderación",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = { loadTab(selectedTab) }) {
                Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
            }
        }

        TabRow(selectedTabIndex = selectedTab.coerceAtMost((tabs.size - 1).coerceAtLeast(0))) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, maxLines = 1) }
                )
            }
        }

        when {
            loading -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) { CircularProgressIndicator(color = PictaOrange) }
            }
            errorMsg != null -> {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(errorMsg.orEmpty(), color = PictaRed)
                    OutlinedButton(onClick = { loadTab(selectedTab) }) { Text("Reintentar") }
                }
            }
            else -> {
                val activeLabel = tabs.getOrNull(selectedTab).orEmpty()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (activeLabel) {
                        "Comentarios" -> {
                            items(comments, key = { it.id }) { cmt ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = PictaCard)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "@${cmt.usuario?.username ?: "usuario"}",
                                                fontWeight = FontWeight.Bold
                                            )
                                            AssistChip(
                                                onClick = {},
                                                label = {
                                                    Text(
                                                        if (cmt.publicado) "Visible" else "Oculto",
                                                        color = if (cmt.publicado) PictaGreen else PictaAmber
                                                    )
                                                }
                                            )
                                        }
                                        Text(
                                            text = cmt.publicacion?.nombre ?: "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PictaTextMuted
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(cmt.texto, style = MaterialTheme.typography.bodyMedium)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            IconButton(onClick = { replyingTo = cmt }) {
                                                Icon(Icons.Default.Reply, contentDescription = "Responder")
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    runCatching {
                                                        apiClient.toggleCommentPublicado(cmt.id, !cmt.publicado)
                                                    }.onSuccess {
                                                        snackbarHostState.showSnackbar("Comentario actualizado")
                                                        loadTab(selectedTab)
                                                    }.onFailure {
                                                        snackbarHostState.showSnackbar(it.message ?: "Error")
                                                    }
                                                }
                                            }) {
                                                Icon(
                                                    if (cmt.publicado) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                    contentDescription = "Visibilidad"
                                                )
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    runCatching { apiClient.deleteComment(cmt.id) }
                                                        .onSuccess {
                                                            snackbarHostState.showSnackbar("Comentario eliminado")
                                                            loadTab(selectedTab)
                                                        }
                                                        .onFailure {
                                                            snackbarHostState.showSnackbar(it.message ?: "Error")
                                                        }
                                                }
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = PictaRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "Denuncias" -> {
                            items(denuncias, key = { it.id }) { den ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = PictaCard)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = den.publicacion?.nombre ?: "Publicación #${den.id}",
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${den.tipoDenuncia ?: "Denuncia"} · @${den.usuario?.username ?: ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = PictaTextMuted
                                        )
                                        if (!den.descripcion.isNullOrBlank()) {
                                            Text(den.descripcion, style = MaterialTheme.typography.bodySmall)
                                        }
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf("Pendiente", "En proceso", "No procede", "Procesada").forEach { st ->
                                                FilterChip(
                                                    selected = den.estado == st,
                                                    enabled = den.shortState !in listOf("np", "pr"),
                                                    onClick = {
                                                        scope.launch {
                                                            runCatching { apiClient.updateDenunciaState(den.id, st) }
                                                                .onSuccess {
                                                                    snackbarHostState.showSnackbar("Estado cambiado a $st")
                                                                    loadTab(selectedTab)
                                                                }
                                                                .onFailure {
                                                                    snackbarHostState.showSnackbar(it.message ?: "Error")
                                                                }
                                                        }
                                                    },
                                                    label = { Text(st, style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "Aprobaciones" -> {
                            items(approvals, key = { it.id }) { ap ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = PictaCard)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "@${ap.usuario?.username ?: "solicitud"} · ${ap.tipo ?: "#${ap.id}"}",
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Estado: ${ap.estado ?: "Pendiente"}",
                                            color = PictaAmber,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        if (!ap.descripcion.isNullOrBlank()) {
                                            Text(ap.descripcion, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = {
                                                scope.launch {
                                                    runCatching { apiClient.updateApprovalState(ap.id, "Aprobada") }
                                                        .onSuccess {
                                                            snackbarHostState.showSnackbar("Aprobada")
                                                            loadTab(selectedTab)
                                                        }
                                                        .onFailure { snackbarHostState.showSnackbar(it.message ?: "Error") }
                                                }
                                            }) { Text("Aprobar", color = PictaGreen) }
                                            OutlinedButton(onClick = {
                                                scope.launch {
                                                    runCatching { apiClient.updateApprovalState(ap.id, "Rechazada") }
                                                        .onSuccess {
                                                            snackbarHostState.showSnackbar("Rechazada")
                                                            loadTab(selectedTab)
                                                        }
                                                        .onFailure { snackbarHostState.showSnackbar(it.message ?: "Error") }
                                                }
                                            }) { Text("Rechazar", color = PictaRed) }
                                        }
                                    }
                                }
                            }
                        }
                        "Sugerencias" -> {
                            items(sugerencias, key = { it.id }) { sug ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = PictaCard)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(sug.nombre, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = listOfNotNull(sug.tipologiaNombre, sug.usuarioNombre).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PictaTextMuted
                                        )
                                        if (!sug.descripcion.isNullOrBlank()) {
                                            Text(sug.descripcion, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    replyingTo?.let { target ->
        var replyText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { replyingTo = null },
            title = { Text("Responder a @${target.usuario?.username ?: "usuario"}") },
            text = {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    label = { Text("Respuesta") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val pubId = target.publicacion?.id
                    if (pubId != null && replyText.isNotBlank()) {
                        scope.launch {
                            runCatching { apiClient.replyComment(pubId, replyText.trim()) }
                                .onSuccess {
                                    replyingTo = null
                                    snackbarHostState.showSnackbar("Respuesta enviada")
                                    loadTab(selectedTab)
                                }
                                .onFailure { snackbarHostState.showSnackbar(it.message ?: "Error") }
                        }
                    }
                }) { Text("Enviar") }
            },
            dismissButton = {
                TextButton(onClick = { replyingTo = null }) { Text("Cancelar") }
            }
        )
    }
}
