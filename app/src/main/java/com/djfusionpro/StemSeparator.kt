package com.djfusionpro

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

object StemSeparator {
    private const val MODEL_URL = "https://huggingface.co/adefossez/HTDemucs-6s/resolve/3c5ee475be622df764938de97e4281a7b07ffa58/5c90dfd2.safetensors"
    private const val MODEL_SHA = "d2a1745f0744721f6b8ca5bf469b67c651ea5ed1b52998cab033b2158609d411"
    private val cancelled = AtomicBoolean(false)
    data class Result(val vocals: File, val instrumental: File)
    fun cancel() { cancelled.set(true); NativeEngine.cancel() }

    fun separate(context: Context, uri: Uri, progress: (Int, String) -> Unit): Result {
        cancelled.set(false)
        val root = File(context.cacheDir, "stems").apply { mkdirs() }
        val model = File(context.filesDir, "htdemucs_6s.safetensors")
        if (!model.exists() || sha256(model) != MODEL_SHA) {
            val tmp = File(model.parentFile, model.name + ".part")
            URL(MODEL_URL).openStream().use { input -> FileOutputStream(tmp).use { output ->
                val buffer=ByteArray(1024*128); var total=0L
                while(true) { if(cancelled.get()) throw InterruptedException("Cancelled")
                    val n=input.read(buffer); if(n<0) break; output.write(buffer,0,n); total+=n
                    progress((total*100/55_000_000L).toInt().coerceIn(0,99),"Downloading AI model")
                }
            } }
            check(sha256(tmp)==MODEL_SHA) { "AI model checksum failed" }
            if(!tmp.renameTo(model)) { tmp.copyTo(model,true); tmp.delete() }
        }
        val raw=File(root,"input.f32"); val prepared=File(root,"prepared.f32")
        val out=File(root,"separated").apply { mkdirs() }
        decodeToFloat(context,uri,raw) { p -> progress(p,"Preparing track") }
        NativeEngine.loadModel(model.absolutePath)
        NativeEngine.prepareInput(raw.absolutePath,48000,2,prepared.absolutePath) { f,stage ->
            !cancelled.get().also { if(it) progress((f*100).toInt(),stage) }
        }
        NativeEngine.separate(prepared.absolutePath,out.absolutePath,
            setOf("drums","bass","other","vocals","guitar","piano"),
            if ((Runtime.getRuntime().maxMemory()/(1024*1024)) < 6000) 1 else 2) { f,stage ->
                if(!cancelled.get()) progress((f*100).toInt(),stage)
                !cancelled.get()
            }
        val vocals=File(out,"vocals.wav")
        val instrumental=File(out,"instrumental.wav")
        combineInstrumental(out,instrumental)
        check(vocals.exists() && instrumental.exists()) { "Stem files were not created" }
        return Result(vocals,instrumental)
    }

    private fun decodeToFloat(context: Context, uri: Uri, target: File, progress:(Int)->Unit) {
        val extractor=MediaExtractor(); var codec:MediaCodec?=null
        try {
            extractor.setDataSource(context,uri,null)
            var track=-1; var format:MediaFormat?=null
            for(i in 0 until extractor.trackCount) { val f=extractor.getTrackFormat(i)
                if(f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true){track=i;format=f;break} }
            require(track>=0 && format!=null) { "No supported audio track" }
            extractor.selectTrack(track)
            val mime=format!!.getString(MediaFormat.KEY_MIME)!!
            codec=MediaCodec.createDecoderByType(mime); codec.configure(format,null,null,0); codec.start()
            val info=MediaCodec.BufferInfo(); var inputDone=false; var outputDone=false
            val rate=format!!.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels=format!!.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1,2)
            DataOutputStream(BufferedOutputStream(FileOutputStream(target))).use { stream ->
                while(!outputDone) {
                    if(cancelled.get()) throw InterruptedException("Cancelled")
                    if(!inputDone) { val idx=codec.dequeueInputBuffer(10000)
                        if(idx>=0){val b=codec.getInputBuffer(idx)!!; val n=extractor.readSampleData(b,0)
                            if(n<0){codec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true}
                            else {codec.queueInputBuffer(idx,0,n,extractor.sampleTime,0);extractor.advance()} } }
                    val oi=codec.dequeueOutputBuffer(info,10000)
                    if(oi>=0){val b=codec.getOutputBuffer(oi)
                        if(info.size>0 && b!=null){b.position(info.offset);b.limit(info.offset+info.size)
                            val pcm=b.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            while(pcm.remaining()>=channels){val left=pcm.get().toFloat()/32768f
                                val right=if(channels==2) pcm.get().toFloat()/32768f else left
                                stream.writeFloat(left);stream.writeFloat(right)}
                        }
                        outputDone=(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0
                        codec.releaseOutputBuffer(oi,false)
                        progress(((extractor.sampleTime.coerceAtLeast(0)*100)/(max(1L,format!!.getLong(MediaFormat.KEY_DURATION)))).toInt().coerceIn(0,99))
                    } else if(oi==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { /* decoder output is PCM */ }
                }
            }
            check(rate==48000) { "This decoder produced $rate Hz; 48 kHz input required by the current stem pipeline" }
        } finally { try{codec?.stop()}catch(_:Exception){}; try{codec?.release()}catch(_:Exception){}; extractor.release() }
    }

    private fun combineInstrumental(dir:File,target:File) {
        val names=listOf("drums.wav","bass.wav","other.wav","guitar.wav","piano.wav")
        val files=names.map{File(dir,it)}
        require(files.all{it.exists()}) { "One or more instrumental stems are missing" }
        val payloads=files.map{it.readBytes()}
        val header=payloads.first().copyOfRange(0,44)
        val dataBytes=payloads.minOf{it.size-44}.coerceAtLeast(0)
        val out=ByteArray(dataBytes)
        val buffers=payloads.map{ByteBuffer.wrap(it,44,dataBytes).order(ByteOrder.LITTLE_ENDIAN)}
        val dst=ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        while(dst.remaining()>=2) { var sum=0
            for(b in buffers) sum+=b.short.toInt()
            dst.putShort(sum.coerceIn(Short.MIN_VALUE.toInt(),Short.MAX_VALUE.toInt()).toShort())
        }
        header[4]=(36+out.size).toByte(); header[5]=((36+out.size) ushr 8).toByte()
        header[6]=((36+out.size) ushr 16).toByte(); header[7]=((36+out.size) ushr 24).toByte()
        val size=out.size
        for(i in 0..3) header[40+i]=(size ushr (8*i)).toByte()
        FileOutputStream(target).use{it.write(header);it.write(out)}
    }
    private fun sha256(file:File):String { val md=MessageDigest.getInstance("SHA-256")
        file.inputStream().use{input->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;md.update(b,0,n)}}
        return md.digest().joinToString(""){"%02x".format(it)} }
}
