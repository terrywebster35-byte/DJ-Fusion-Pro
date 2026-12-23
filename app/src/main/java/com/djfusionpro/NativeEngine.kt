package com.djfusionpro

object NativeEngine {
    fun interface ProgressListener { fun onProgress(fraction: Float, stage: String): Boolean }
    init { System.loadLibrary("sdengine_jni") }
    private val sources = listOf("drums", "bass", "other", "vocals", "guitar", "piano")
    @JvmStatic private external fun nativeLoadModel(path: String): String
    @JvmStatic private external fun nativePrepareInput(raw: String, rate: Int, channels: Int, out: String, listener: ProgressListener?): String
    @JvmStatic private external fun nativeAnalyze(path: String): DoubleArray
    @JvmStatic private external fun nativeSeparate(prepared: String, outDir: String, write: BooleanArray, threads: Int, computeThreads: Int, gpu: Boolean, listener: ProgressListener?): DoubleArray
    @JvmStatic private external fun nativeComputeInfo(computeThreads: Int, gpu: Boolean): String
    @JvmStatic private external fun nativeCancel()
    @Synchronized fun loadModel(path: String) { val e=nativeLoadModel(path); if(e.isNotEmpty()) error(e) }
    fun prepareInput(raw: String, rate: Int, channels: Int, out: String, listener: ProgressListener?=null) {
        val e=nativePrepareInput(raw,rate,channels,out,listener); if(e.isNotEmpty()) error(e)
    }
    fun separate(prepared: String, outDir: String, selected: Set<String>, threads: Int, listener: ProgressListener?=null) {
        val write=BooleanArray(sources.size){sources[it] in selected}
        nativeSeparate(prepared,outDir,write,threads,0,true,listener)
    }
    fun cancel()=nativeCancel()
    fun computeInfo()=nativeComputeInfo(0,true)
}
