package com.ai.assistance.quro.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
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
import org.json.JSONArray
import org.json.JSONObject

/** LYRA presentation hosted in Android; model execution and tools remain native. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LyraAgentChatScreen(vm: QuroChatViewModel) {
    val messages by vm.messages.collectAsState()
    val busy by vm.busy.collectAsState()
    val currentId by vm.currentId.collectAsState()
    val traces = remember { mutableStateListOf<QuroAgentTrace.AgentTraceEvent>() }
    var pageReady by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(currentId) { traces.clear() }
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
}
