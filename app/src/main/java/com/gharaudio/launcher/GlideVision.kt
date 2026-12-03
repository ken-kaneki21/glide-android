package com.gharaudio.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.math.roundToInt

internal enum class VisionPack(val filename:String, val bytes:Int, val digest:String) {
    ENGLISH("eng.traineddata",4113088,"7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"),
    OBJECTS("mobilenet.tflite",4276352,"ecc3a67c47c5a609ec35f6a58a7d97532834e43df4cb7d3f1204a8164b7d20dd"),
    HI_MODEL("model.hien.intgemm.alphas.bin",17141051,"c82fd6ed3794b79fb9dde0718a22324502a408a9eca73497b5d0a4b8024ec6de"),
    HI_VOCAB("vocab.hien.spm",925436,"9cbc02094ac2ebd75211b3bb6789a9d6fa112ce3c08e897f1645f18b21fbab00"),
    HI_LEX("lex.50.50.hien.s2t.bin",4605984,"e789be33dfdb639e98f5cf9eb01aa945ec3c882f68f3c8860389cf846f0112d8");
    fun file(context:Context) = File(context.filesDir, "vision/" + (if(this==ENGLISH) "tessdata/" else "") + filename)
}

internal fun installVision(context:Context, uri:Uri, pack:VisionPack, checkActive:()->Unit) {
    val target=pack.file(context)
    val dir=requireNotNull(target.parentFile)
    dir.mkdirs()
    require(dir.usableSpace > pack.bytes + 65536L) { "Insufficient storage" }
    val temp=File.createTempFile("pack-", ".partial",dir)
    try {
        var total=0
        val hash=MessageDigest.getInstance("SHA-256")
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            temp.outputStream().use { out ->
                val b=ByteArray(32768)
                while(true) {
                    checkActive()
                    val n=input.read(b)
                    if(n<0) break
                    total+=n
                    require(total<=pack.bytes) { "Incorrect pack size" }
                    hash.update(b,0,n)
                    out.write(b,0,n)
                }
            }
        }
        require(total==pack.bytes && hash.digest().joinToString(""){"%02x".format(it)}==pack.digest) { "Incorrect model file" }
        checkActive()
        Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
    } finally { temp.delete() }
}

internal fun previewBitmap(context:Context,uri:Uri,limit:Int):Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)) { d,info,_ ->
        val scale=minOf(1.0,limit.toDouble()/maxOf(info.size.width,info.size.height))
        d.setTargetSize((info.size.width*scale).roundToInt().coerceAtLeast(1),(info.size.height*scale).roundToInt().coerceAtLeast(1))
        d.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
    }

internal fun <T> withEnglishOcr(context:Context, work:(TessBaseAPI)->T):T {
    require(VisionPack.ENGLISH.file(context).isFile) { "Import eng.traineddata in Read printed text first" }
    val api=TessBaseAPI()
    try {
        check(api.init(File(context.filesDir,"vision").absolutePath,"eng")) { "English model could not load" }
        return work(api)
    } finally { api.recycle() }
}

internal fun objectLabels(model:Interpreter, labels:List<String>, image:Bitmap):String {
    val scaled=Bitmap.createScaledBitmap(image,224,224,true)
    try {
        val input=ByteBuffer.allocateDirect(224*224*3).order(ByteOrder.nativeOrder())
        val pixels=IntArray(224*224)
        scaled.getPixels(pixels,0,224,0,0,224,224)
        for(pixel in pixels) { input.put(Color.red(pixel).toByte());input.put(Color.green(pixel).toByte());input.put(Color.blue(pixel).toByte()) }
        input.rewind()
        val output=arrayOf(ByteArray(labels.size))
        model.run(input,output)
        return labels.indices.drop(1).filter { (output[0][it].toInt() and 255)>=13 }
            .sortedByDescending { output[0][it].toInt() and 255 }.take(3).joinToString(", "){labels[it]}
    } finally { if(scaled!==image) scaled.recycle() }
}

