package com.gharaudio.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.json.JSONTokener

// The view has a single synthetic origin. Every resource comes from the app or a pinned import.
private const val origin = "https://glide.invalid/"
private val translationPacks=listOf(VisionPack.HI_MODEL,VisionPack.HI_VOCAB,VisionPack.HI_LEX)
private val runtimeFiles=setOf("translator-worker.js","bergamot-translator-worker.js","bergamot-translator-worker.wasm")

@SuppressLint("SetJavaScriptEnabled")
private fun translationView(ctx:Context,ready:()->Unit):WebView {
    val web=WebView(ctx)
    web.settings.apply {javaScriptEnabled=true;allowFileAccess=false;allowContentAccess=false;blockNetworkLoads=true}
    web.webViewClient=object:WebViewClient(){
        override fun shouldOverrideUrlLoading(view:WebView, request:WebResourceRequest)=true
        override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse {
            val path=request.url.path.orEmpty().removePrefix("/")
            if(request.url.scheme=="https" && request.url.authority=="glide.invalid" && request.method=="GET"){
                val pack=translationPacks.find { it.filename==path }
                try {
                    if(pack!=null) return WebResourceResponse("application/octet-stream",null,pack.file(ctx).inputStream())
                    if(path in runtimeFiles || path=="translate.html") {
                        val type=when {path.endsWith(".wasm")->"application/wasm";path.endsWith(".html")->"text/html";else->"application/javascript"}
                        return WebResourceResponse(type,null,ctx.assets.open("translation/"+path))
                    }
                } catch (_:java.io.IOException) {}
            }
            return WebResourceResponse("text/plain","utf-8",404,"Unavailable",emptyMap(),null)
        }
        override fun onPageFinished(view:WebView,url:String) { if(url==origin+"translate.html") ready() }
    }
    web.loadUrl(origin+"translate.html")
    return web
}

@Composable
internal fun TranslateLyric(line:String,close:()->Unit) {
    val ctx=LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var run by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { onDispose {web?.destroy()} }
    LaunchedEffect(run) {
        if(run==0)return@LaunchedEffect
        try {
            repeat(120) {
                delay(500)
                if(!active)return@LaunchedEffect
                web?.evaluateJavascript("window.answer || ''"){ raw->
                    if(active) {
                        val answer=runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
                        if(answer.isNotBlank()){status=answer;active=false}
                    }
                }
            }
            if(active){status="Translation timed out";active=false;ready=false;web?.destroy();web=null}
        } catch(_:IllegalStateException){status="Translation unavailable";active=false}
    }
    AlertDialog(onDismissRequest=close,title={Text("Hindi to English")},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(line)
            translationPacks.forEach { pack->ImportVisionPack(pack) }
            TextButton(enabled=!active && (web==null || ready),onClick={
                if(line.length>500){status="Choose a line under 501 characters";return@TextButton}
                if(translationPacks.any{!it.file(ctx).isFile}){status="Import the three Hindi-to-English files first";return@TextButton}
                fun start(){active=true;status="Translating on this device";web?.evaluateJavascript("startTranslation("+JSONObject.quote(line)+")",null);run++}
                if(web==null) web=translationView(ctx){ready=true;start()} else start()
            }){Text("Translate line")}
            Text(status)
        }
    },confirmButton={TextButton(onClick=close){Text("Close")}})
}
