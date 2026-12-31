@file:Suppress("DEPRECATION")
package com.gharaudio.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Camera
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

internal fun pageHint(y: ByteArray, width: Int, height: Int): String {
    if (width < 24 || height < 24 || width.toLong()*height > y.size) return "Waiting for preview"
    var samples = 0
    var bright = 0
    var dark = 0
    var edge = 0
    val stride = maxOf(2, width / 100)
    for (row in height/8 until height*7/8 step stride) for (col in width/8 until width*7/8 step stride) {
        val i = row * width + col
        val value = y[i].toInt() and 255
        if (value >= 248) bright++
        if (value < 40) dark++
        edge += kotlin.math.abs(value - (y[i+1].toInt() and 255))
        samples++
    }
    return when {
        dark * 3 > samples * 2 -> "Add light"
        bright * 3 > samples -> "Check for glare"
        edge < samples * 3 -> "Move closer or refocus"
        else -> "Hold steady, then capture"
    }
}

private class PagePreview(context: Context, val hint: (String)->Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private var camera: Camera? = null
    init { holder.addCallback(this) }
    override fun surfaceCreated(h: SurfaceHolder) {
        try {
            val info = Camera.CameraInfo()
            val id = (0 until Camera.getNumberOfCameras()).first { Camera.getCameraInfo(it,info); info.facing == Camera.CameraInfo.CAMERA_FACING_BACK }
            val c = Camera.open(id)
            camera = c
            val turn = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation * 90
            c.setDisplayOrientation((info.orientation - turn + 360) % 360)
            c.parameters = c.parameters.apply {
                val size = supportedPreviewSizes.filter { it.width <= 1280 }.maxByOrNull { it.width * it.height } ?: supportedPreviewSizes.minBy { it.width * it.height }
                setPreviewSize(size.width, size.height)
                val photo = supportedPictureSizes.filter { maxOf(it.width,it.height) <= 2048 }.maxByOrNull { it.width * it.height } ?: supportedPictureSizes.minBy { it.width * it.height }
                setPictureSize(photo.width, photo.height)
                previewFormat = android.graphics.ImageFormat.NV21
                if (supportedFocusModes?.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)==true) focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                setRotation((info.orientation + turn) % 360)
            }
            val size = c.parameters.previewSize
            var last = 0L
            c.setPreviewDisplay(h)
            c.setPreviewCallback { data, _ ->
                val now = SystemClock.elapsedRealtime()
                if (data != null && now-last >= 450) { last=now; hint(pageHint(data,size.width,size.height)) }
            }
            c.startPreview()
        } catch (_: Exception) { release(); hint("Camera unavailable") }
    }
    fun capture(done:(ByteArray?)->Unit) {
        val c=camera
        if(c==null){done(null);return}
        try { c.takePicture(null,null, Camera.PictureCallback { bytes, _ -> done(bytes) }) }
        catch (_:Exception){done(null)}
    }
    fun release() { val c=camera; camera=null; c?.let { runCatching { it.setPreviewCallback(null) }; runCatching { it.stopPreview() }; it.release() } }
    override fun surfaceChanged(h:SurfaceHolder,format:Int,width:Int,height:Int) {}
    override fun surfaceDestroyed(h:SurfaceHolder) { release() }
}

@Composable
internal fun PageCameraDialog(close:()->Unit) {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val scope=rememberCoroutineScope()
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) }
    var preview by remember { mutableStateOf<PagePreview?>(null) }
    var capture by remember { mutableStateOf<ByteArray?>(null) }
    var status by remember { mutableStateOf("Point at the page") }
    var busy by remember { mutableStateOf(false) }
    val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){allowed=it}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")){uri->
        val bytes=capture
        if(uri!=null && bytes!=null) scope.launch {
            busy=true
            try { withContext(Dispatchers.IO){requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(bytes) }}; capture=null;status="Saved page copy" }
            catch (_:Exception){status="Save failed; capture retained"}
            finally {busy=false}
        }
    }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,_ -> resumed=lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer);preview?.release() }
    }
    AlertDialog(onDismissRequest=close,title={Text("Capture a page")},text={
        Column {
            if(!allowed) TextButton(onClick={ask.launch(Manifest.permission.CAMERA)}){Text("Allow camera")}
            else if(resumed && capture==null) AndroidView(factory={ctx->PagePreview(ctx){status=it}.also{preview=it}},modifier=Modifier.fillMaxWidth().height(220.dp),onRelease={it.release()},update={})
            Text(status)
            if(capture==null && allowed) TextButton(enabled=!busy && resumed,onClick={
                busy=true
                val camera=preview
                if(camera==null){busy=false;status="Waiting for camera"} else camera.capture {bytes->
                    busy=false;capture=bytes;status=if(bytes==null)"Capture failed" else "Page captured"
                }
            }){Text("Capture")}
            if(capture!=null){
                TextButton(enabled=!busy,onClick={save.launch("Glide-page.jpg")}){Text("Save copy")}
                TextButton(enabled=!busy,onClick={capture=null}){Text("Retake")}
            }
        }
    },confirmButton={TextButton(onClick=close){Text("Close")}})
}
