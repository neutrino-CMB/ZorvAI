package com.ai.assistance.quro.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.ai.assistance.quro.core.agent.QuroAgentTrace
import com.ai.assistance.quro.core.chat.ApprovalDecision
import com.ai.assistance.quro.ui.chat.ApprovalCard
import org.json.JSONArray
import org.json.JSONObject

/** LYRA presentation hosted in Android; model execution and tools remain native. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LyraAgentChatScreen(vm: QuroChatViewModel, modelVm: QuroModelConfigViewModel, personaVm: QuroPersonaViewModel) {
    val messages by vm.messages.collectAsState()
    val busy by vm.busy.collectAsState()
    val approvalRequest by vm.approvalRequest.collectAsState()
    val currentId by vm.currentId.collectAsState()
    val conversations by vm.conversations.collectAsState()
    val thinking by vm.thinking.collectAsState()
    val autoSaveMemory by vm.autoSaveMemory.collectAsState()
    val subAgentEnabled by vm.subAgentEnabled.collectAsState()
    val modelConfig by modelVm.cfg.collectAsState()
    val personas by personaVm.personas.collectAsState()
    val activePersona by personaVm.activePersona.collectAsState()
    var settingsOpen by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    val traces = remember { mutableStateListOf<QuroAgentTrace.AgentTraceEvent>() }
    var pageReady by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(currentId) { traces.clear() }

    // Preserve external text directives when LYRA replaces the legacy Compose chat.
    LaunchedEffect(Unit) {
        com.ai.assistance.quro.core.directive.AssistantDirectiveBus.pending.collect { directive ->
            if (directive == null) return@collect
            com.ai.assistance.quro.core.directive.AssistantDirectiveBus.consume()
            runCatching { vm.send(directive.text) }
        }
    }

    LaunchedEffect(Unit) {
        QuroAgentTrace.flow.collect { event ->
            if (traces.none { it.id == event.id }) {
                traces.add(event)
                if (traces.size > 80) traces.removeAt(0)
            }
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                settings.javaScriptCanOpenWindowsAutomatically = false
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { pageReady = true }
                }
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun sendMessage(text: String) {
                        val clean = text.trim()
                        if (clean.isNotEmpty()) mainHandler.post { vm.send(clean) }
                    }
                    @JavascriptInterface
                    fun openSettings() { mainHandler.post { settingsOpen = true } }
                    @JavascriptInterface
                    fun openHistory() { mainHandler.post { historyOpen = true } }
                    @JavascriptInterface
                    fun newConversation() { mainHandler.post { vm.newConversation() } }
                    @JavascriptInterface
                    fun stopGeneration() { mainHandler.post { vm.stop() } }
                }, "LyraNative")
                webView = this
                loadUrl("file:///android_asset/lyra/index.html")
            }
        },
        update = { webView = it }
    )

    LaunchedEffect(pageReady, messages, busy, traces.toList(), currentId) {
        val view = webView ?: return@LaunchedEffect
        if (!pageReady) return@LaunchedEffect
        val stepByTag = linkedMapOf<String, JSONObject>()
        traces.forEach { event ->
            val key = event.tag.ifBlank { event.summary }
            when (event.kind) {
                QuroAgentTrace.TraceKind.ACTION -> {
                    stepByTag[key] = JSONObject()
                        .put("name", key)
                        .put("args", event.detail)
                        .put("result", "")
                        .put("state", "run")
                }
                QuroAgentTrace.TraceKind.RESULT -> {
                    val step = stepByTag[key] ?: JSONObject().put("name", key).put("args", "")
                    step.put("result", event.detail.ifBlank { event.summary })
                    step.put("state", "done")
                    stepByTag[key] = step
                }
                else -> Unit
            }
        }
        val steps = JSONArray()
        stepByTag.values.forEach { steps.put(it) }
        val visibleMessages = messages.filterNot { it.hidden }
        val payload = JSONObject().apply {
            put("busy", busy)
            put("messages", JSONArray().apply {
                visibleMessages.forEachIndexed { index, message ->
                    put(JSONObject().apply {
                        put("role", message.role)
                        put("content", message.content)
                        put("thinking", message.reasoning.orEmpty())
                        put("t", message.createdAt)
                        put("hidden", message.hidden)
                        if (index == visibleMessages.lastIndex && message.role == "assistant") put("steps", steps)
                    })
                }
            })
        }
        val encoded = JSONObject.quote(payload.toString())
        view.evaluateJavascript("window.LyraNativeSync && window.LyraNativeSync($encoded)", null)
    }


    DisposableEffect(Unit) {
        onDispose {
            pageReady = false
            webView?.apply { stopLoading(); removeJavascriptInterface("LyraNative"); destroy() }
            webView = null
        }
    }

    if (settingsOpen) {
        AlertDialog(
            onDismissRequest = { settingsOpen = false },
            title = { Text("LYRA · 统一设置") },
            text = {
                Column(Modifier.fillMaxWidth().height(520.dp).verticalScroll(rememberScrollState())) {
                    Text("模型接入", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = modelConfig.baseUrl,
                        onValueChange = { value -> modelVm.update { copy(baseUrl = value) } },
                        label = { Text("API 地址") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelConfig.apiKey,
                        onValueChange = { value -> modelVm.update { copy(apiKey = value) } },
                        label = { Text("API Key") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelConfig.model,
                        onValueChange = { value -> modelVm.update { copy(model = value) } },
                        label = { Text("模型名称") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("对话行为", style = MaterialTheme.typography.titleSmall)
                    SettingSwitchRow("深度思考", thinking, vm::setThinking)
                    SettingSwitchRow("自动保存记忆", autoSaveMemory, vm::setAutoSaveMemory)
                    SettingSwitchRow("允许子 Agent", subAgentEnabled, vm::setSubAgentEnabled)
                    Spacer(Modifier.height(14.dp))
                    Text("当前人格", style = MaterialTheme.typography.titleSmall)
                    Text(activePersona?.name?.ifBlank { "默认人格" } ?: "默认人格", style = MaterialTheme.typography.bodySmall)
                    personas.forEach { persona ->
                        TextButton(
                            onClick = { personaVm.setActive(persona.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text((if (activePersona?.id == persona.id) "✓  " else "") + persona.name.ifBlank { "未命名人格" })
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("会话", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { settingsOpen = false; historyOpen = true }) {
                        Text("打开历史会话 · " + conversations.size)
                    }
                    TextButton(onClick = { vm.newConversation(); settingsOpen = false }) {
                        Text("＋ 新建对话")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { modelVm.save(); settingsOpen = false }) { Text("完成") } },
            dismissButton = { TextButton(onClick = { settingsOpen = false }) { Text("关闭") } }
        )
    }

    // Keep the native tool permission gate visible above the LYRA WebView.
    // Never auto-approve: the user must explicitly allow or deny each gated action.
    approvalRequest?.let { request ->
        Dialog(
            onDismissRequest = { /* An approval must receive an explicit decision. */ },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ApprovalCard(
                request = request,
                onAllow = { _, scope -> vm.resolveApproval(ApprovalDecision.Allow(scope)) },
                onDeny = { _, note -> vm.resolveApproval(ApprovalDecision.Deny(note)) },
            )
        }
    }

    if (historyOpen) {
        AlertDialog(
            onDismissRequest = { historyOpen = false },
            title = { Text("历史会话") },
            text = {
                Column(Modifier.fillMaxWidth().height(460.dp).verticalScroll(rememberScrollState())) {
                    conversations.forEach { conversation ->
                        TextButton(
                            onClick = { vm.selectConversation(conversation.id); historyOpen = false },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text((if (conversation.id == currentId) "● " else "") + conversation.title,
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(conversation.preview, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyOpen = false }) { Text("关闭") } },
            dismissButton = { TextButton(onClick = { vm.newConversation(); historyOpen = false }) { Text("＋ 新建") } }
        )
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

