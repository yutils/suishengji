package io.github.yutils.suishengji.core.asr

object TinyAsrNative {
    init {
        System.loadLibrary("suishengji_jni")
    }

    external fun nativeVersion(): Int
    external fun nativeLastErrorBytes(): ByteArray
    external fun nativePinBigCores(): Int
    external fun nativeLoadModel(modelPath: String, vadPath: String, paraPath: String?, threads: Int): Long
    external fun nativeFreeModel(m: Long)
    external fun nativeSetPara(m: Long, paraPath: String?)
    external fun nativeChunkMs(m: Long): Int
    external fun nativeLangCount(m: Long): Int
    external fun nativeLang(m: Long, index: Int): String?

    external fun nativeSessionNew(m: Long, lang: String, beam: Int, lowCpu: Boolean): Long
    external fun nativeSessionPush(s: Long, pcm: FloatArray, n: Int): ByteArray?
    external fun nativeSessionFinish(s: Long): ByteArray?
    external fun nativeSessionSetContext(s: Long, title: ByteArray?, desc: ByteArray?, caption: ByteArray?, score: Float)
    external fun nativeSessionFree(s: Long)

    external fun nativeFileNew(m: Long, lang: String, beam: Int): Long
    external fun nativeFileSetContext(f: Long, title: ByteArray?, desc: ByteArray?, caption: ByteArray?, score: Float)
    external fun nativeFilePush(f: Long, pcm: FloatArray, n: Int)
    external fun nativeFileFinish(f: Long)
    external fun nativeFileNext(f: Long): ByteArray?
    external fun nativeFilePosition(f: Long): Float
    external fun nativeFileProgress(f: Long): Float
    external fun nativeFileFree(f: Long)

    external fun nativeTinylidLoad(lidPath: String, vadPath: String): Boolean
    external fun nativeTinylidDetect(pcm: FloatArray, n: Int, candidates: String): ByteArray?
    external fun nativeTinylidFree()

    fun lastError(): String = runCatching {
        String(nativeLastErrorBytes(), Charsets.UTF_8)
    }.getOrDefault("")
}
