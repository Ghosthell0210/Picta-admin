package cu.picta.adminstudio.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cu.picta.adminstudio.core.model.AdminModuleSpec
import cu.picta.adminstudio.core.model.AdminModulesCatalog
import cu.picta.adminstudio.core.network.PictaApiClient
import cu.picta.adminstudio.core.network.SessionStore
import cu.picta.adminstudio.ui.theme.PictaCard
import cu.picta.adminstudio.ui.theme.PictaCardAlt
import cu.picta.adminstudio.ui.theme.PictaOrange
import cu.picta.adminstudio.ui.theme.PictaRed
import cu.picta.adminstudio.ui.theme.PictaTextMuted
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun ModulesExplorerScreen(
    apiClient: PictaApiClient,
    sessionStore: SessionStore
) {
    val user by sessionStore.user.collectAsState()
    val modules = remember(user) { AdminModulesCatalog.visibleForUser(user) }
    var activeModule by remember { mutableStateOf<AdminModuleSpec?>(null) }

    if (activeModule == null) {
        val grouped = remember(modules) { modules.groupBy { it.category } }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    text = "Todos los módulos de la API (${modules.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Filtrados automáticamente según tus roles de Picta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PictaTextMuted
                )
            }
            grouped.forEach { (category, list) ->
                item {
                    Text(
                        text = category.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = PictaOrange,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(list, key = { it.id }) { mod ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = PictaCard),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeModule = mod }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mod.title, fontWeight = FontWeight.Bold)
                                Text(
                                    text = mod.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PictaTextMuted
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    } else {
        ModuleDetailView(
            module = activeModule!!,
            apiClient = apiClient,
            onBack = { activeModule = null }
        )
    }
}

@Composable
private fun ModuleDetailView(
    module: AdminModuleSpec,
    apiClient: PictaApiClient,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var page by remember { mutableIntStateOf(1) }
    var totalCount by remember { mutableIntStateOf(0) }
    var records by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun load(targetPage: Int = page) {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val (count, items) = apiClient.fetchModuleRecords(module.endpointUrl, targetPage)
                totalCount = count
                records = items
                page = targetPage
            } catch (ex: Exception) {
                errorMsg = ex.message ?: "Error al consultar ${module.title}"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(module.id) {
        load(1)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                }
                Column {
                    Text(module.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Total: $totalCount · Pág. $page", style = MaterialTheme.typography.labelSmall, color = PictaTextMuted)
                }
            }
            IconButton(onClick = { load(page) }) {
                Icon(Icons.Default.Refresh, contentDescription = "Recargar")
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
                Text(errorMsg.orEmpty(), color = PictaRed)
                OutlinedButton(onClick = { load(page) }) { Text("Reintentar") }
            }
            records.isEmpty() -> {
                Text("Sin registros en este módulo.", color = PictaTextMuted)
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(records) { obj ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = PictaCardAlt)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                obj.entries.take(8).forEach { (k, v) ->
                                    val textVal = runCatching { v.jsonPrimitive.content }.getOrElse { v.toString() }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = k,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PictaTextMuted,
                                            modifier = Modifier.weight(0.4f)
                                        )
                                        Text(
                                            text = textVal.take(120),
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(0.6f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(onClick = { if (page > 1) load(page - 1) }, enabled = page > 1) {
                        Text("Anterior")
                    }
                    OutlinedButton(onClick = { load(page + 1) }, enabled = page * 20 < totalCount) {
                        Text("Siguiente")
                    }
                }
            }
        }
    }
}
