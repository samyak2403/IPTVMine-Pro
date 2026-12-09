package com.samyak.iptvminepro.ui.screens.provider

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.provider.VertexEngineManager
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.vertex.providerengine.models.DiscoveryStageUpdate
import com.vertex.providerengine.models.ErrorCode
import com.vertex.providerengine.models.StageStatus
import com.vertex.providerengine.provider.DiscoveryOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VertexWebsiteScreen(
    onWebsiteSaved: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val engine = remember { VertexEngineManager.getInstance(context) }
    val savedConfigs by engine.configStore.observeAll().collectAsState(initial = emptyList())
    val isBlackTheme = LocalIsBlackTheme.current

    var urlInput by remember { mutableStateOf("") }
    var isDiscovering by remember { mutableStateOf(false) }
    var stageUpdates by remember { mutableStateOf<List<DiscoveryStageUpdate>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun saveWebsite() {
        val trimmed = urlInput.trim()
        if (trimmed.isEmpty()) {
            Toast.makeText(context, "Please paste a website URL", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            isDiscovering = true
            errorMessage = null
            stageUpdates = emptyList()
            try {
                val options = DiscoveryOptions(
                    allowHttp = trimmed.startsWith("http://", ignoreCase = true),
                    inspectSitemap = true,
                    inspectFeeds = true
                )
                val result = withContext(Dispatchers.IO) {
                    var res = engine.discoveryEngine.discover(
                        rawUrl = trimmed,
                        options = options,
                        onStageProgress = { stages -> stageUpdates = stages }
                    )
                    if (!res.success && res.error?.code == ErrorCode.TIMEOUT) {
                        val host = android.net.Uri.parse(
                            if (trimmed.contains("://")) trimmed else "https://$trimmed"
                        ).host.orEmpty()
                        if (host.isNotBlank() && !host.startsWith("www.", ignoreCase = true)) {
                            val wwwUrl = trimmed.replaceFirst(host, "www.$host", ignoreCase = true)
                            res = engine.discoveryEngine.discover(
                                rawUrl = wwwUrl,
                                options = options,
                                onStageProgress = { stages -> stageUpdates = stages }
                            )
                        }
                    }
                    res
                }
                val report = result.data
                if (result.success && report != null) {
                    val config = withContext(Dispatchers.IO) {
                        engine.discoveryEngine.toProviderConfig(report, options).also {
                            engine.configStore.save(it)
                            engine.registry.registerFromConfig(it)
                        }
                    }
                    Toast.makeText(context, "Saved ${config.name}", Toast.LENGTH_SHORT).show()
                    urlInput = ""
                    onWebsiteSaved()
                } else {
                    errorMessage = result.error?.message
                        ?: report?.unsupportedReason
                        ?: "Failed to load website data"
                }
            } catch (e: Exception) {
                errorMessage = e.message ?: "Failed to load website data"
            } finally {
                isDiscovering = false
            }
        }
    }

    val activeStage = stageUpdates.lastOrNull {
        it.status == StageStatus.RUNNING || it.status == StageStatus.COMPLETED
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isBlackTheme) Color(0xFF121212) else Color.White
                ),
                border = if (isBlackTheme) BorderStroke(1.dp, Color(0xFF242424)) else null,
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_flash),
                            contentDescription = null,
                            tint = Color(0xFF26A69A),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Add Website with Vertex Engine",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Paste a website URL and save to load its content on the Home screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            errorMessage = null
                        },
                        enabled = !isDiscovering,
                        label = { Text("Website URL") },
                        placeholder = { Text("https://example.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { saveWebsite() }),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (urlInput.isNotEmpty() && !isDiscovering) {
                                    IconButton(onClick = { urlInput = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear")
                                    }
                                }
                                IconButton(
                                    enabled = !isDiscovering,
                                    onClick = {
                                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            urlInput = pasted
                                            errorMessage = null
                                        } else {
                                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste URL")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isDiscovering) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFF26A69A)
                        )
                        if (activeStage != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = activeStage.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFEF4444)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        enabled = !isDiscovering,
                        onClick = { saveWebsite() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26A69A))
                    ) {
                        if (isDiscovering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Loading Website Data...", fontSize = 15.sp)
                        } else {
                            Text("Save & Load", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (savedConfigs.isNotEmpty()) {
            item {
                Text(
                    text = "Saved Websites",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(savedConfigs, key = { it.id }) { config ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isBlackTheme) Color(0xFF121212) else Color.White
                    ),
                    border = if (isBlackTheme) BorderStroke(1.dp, Color(0xFF242424)) else null,
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = config.enabled,
                            onCheckedChange = { checked ->
                                scope.launch(Dispatchers.IO) {
                                    engine.configStore.setEnabled(config.id, checked)
                                }
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Color(0xFF26A69A),
                                checkmarkColor = Color.White
                            )
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = config.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = config.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    engine.configStore.delete(config.id)
                                    engine.registry.unregister(config.id)
                                }
                            }
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = Color(0xFFEF4444)
                            )
                        }
                    }
                }
            }
        }
    }
}
