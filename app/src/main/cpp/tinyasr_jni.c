/*
 * SuiShengJi JNI bridge for dkaraush/tinyasr C API v10 (Apache-2.0).
 * All calls for a models/session/file handle are serialized by the Kotlin engine executor.
 *
 * UTF-8 safety: strings returned from native code are returned as jbyteArray (UTF-8 bytes)
 * instead of jstring so supplementary characters (emoji / CJK ext B) never break NewStringUTF.
 * Context strings are also passed in as UTF-8 byte arrays for the same reason.
 */
#define _GNU_SOURCE
#include <android/log.h>
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "tinyasr.h"
#include "tinylid.h"

#define TAG "SuiShengJiJNI"

static char g_last_err[1024] = {0};
static TinylidModel *g_lid = NULL;

static void set_err(const char *msg) {
    if (!msg) msg = "unknown error";
    snprintf(g_last_err, sizeof(g_last_err), "%s", msg);
}

static void clear_err(void) {
    g_last_err[0] = '\0';
}

static jbyteArray to_bytes(JNIEnv *env, const char *s) {
    if (!s) return NULL;
    size_t n = strlen(s);
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)n);
    if (arr && n > 0) {
        (*env)->SetByteArrayRegion(env, arr, 0, (jsize)n, (const jbyte *)s);
    }
    return arr;
}

static char *arr_to_cstr(JNIEnv *env, jbyteArray arr) {
    if (!arr) return NULL;
    jsize n = (*env)->GetArrayLength(env, arr);
    char *buf = (char *)malloc((size_t)n + 1);
    if (!buf) return NULL;
    if (n > 0) (*env)->GetByteArrayRegion(env, arr, 0, n, (jbyte *)buf);
    buf[n] = '\0';
    return buf;
}

/* Pins the calling thread to the big performance cluster (best effort). */
static int big_cluster_count(void) {
    static int cached = -1;
    static cpu_set_t set;
    if (cached >= 0) {
        if (cached > 0) sched_setaffinity(0, sizeof(set), &set);
        return cached;
    }
    int cap[256];
    int n = 0;
    int max_cap = 0;
    CPU_ZERO(&set);
    for (; n < 256; n++) {
        char path[96];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (!f) break;
        cap[n] = 0;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max_cap) max_cap = cap[n];
    }
    int big = 0;
    if (max_cap > 0) {
        for (int i = 0; i < n; i++) {
            if (cap[i] * 10 >= max_cap * 9) {
                CPU_SET(i, &set);
                big++;
            }
        }
    }
    if (big == 0) {
        /* Fallback to max CPU frequency when cpu_capacity is restricted by SELinux/kernel. */
        long long freq[256];
        long long max_f = 0;
        for (int i = 0; i < n; i++) {
            char path[120];
            snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", i);
            FILE *f = fopen(path, "r");
            freq[i] = 0;
            if (f) {
                if (fscanf(f, "%lld", &freq[i]) != 1) freq[i] = 0;
                fclose(f);
            }
            if (freq[i] > max_f) max_f = freq[i];
        }
        CPU_ZERO(&set);
        if (max_f > 0) {
            for (int i = 0; i < n; i++) {
                if (freq[i] * 10 >= max_f * 9) {
                    CPU_SET(i, &set);
                    big++;
                }
            }
        }
    }
    cached = big;
    if (big > 0) {
        sched_setaffinity(0, sizeof(set), &set);
    }
    return big;
}

static uint8_t *read_whole_file(const char *path, size_t *out_len) {
    *out_len = 0;
    FILE *f = fopen(path, "rb");
    if (!f) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) { fclose(f); return NULL; }
    long sz = ftell(f);
    if (sz <= 0) { fclose(f); return NULL; }
    rewind(f);
    uint8_t *buf = (uint8_t *)malloc((size_t)sz);
    if (!buf) { fclose(f); return NULL; }
    size_t got = fread(buf, 1, (size_t)sz, f);
    fclose(f);
    if (got != (size_t)sz) { free(buf); return NULL; }
    *out_len = got;
    return buf;
}

/* ---- engine / model --------------------------------------------------- */

JNIEXPORT jint JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeVersion(JNIEnv *env, jobject thiz) {
    return (jint)tinyasr_version();
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeLastErrorBytes(JNIEnv *env, jobject thiz) {
    return to_bytes(env, g_last_err);
}

JNIEXPORT jint JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativePinBigCores(JNIEnv *env, jobject thiz) {
    return big_cluster_count();
}

JNIEXPORT jlong JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeLoadModel(JNIEnv *env, jobject thiz,
                                                               jstring modelPath, jstring vadPath,
                                                               jstring paraPath, jint threads) {
    clear_err();
    const char *mp = modelPath ? (*env)->GetStringUTFChars(env, modelPath, NULL) : NULL;
    const char *vp = vadPath ? (*env)->GetStringUTFChars(env, vadPath, NULL) : NULL;
    char err[512] = {0};
    tinyasr_models *m = NULL;
    if (mp && vp) {
        m = tinyasr_load_file(mp, vp, err, sizeof(err));
    }
    if (modelPath && mp) (*env)->ReleaseStringUTFChars(env, modelPath, mp);
    if (vadPath && vp) (*env)->ReleaseStringUTFChars(env, vadPath, vp);
    if (!m) {
        set_err(err[0] ? err : "tinyasr_load_file failed");
        __android_log_print(ANDROID_LOG_ERROR, TAG, "load failed: %s", g_last_err);
        return 0;
    }
    int big = big_cluster_count();
    int t = threads;
    if (t <= 0) t = big > 0 ? (big >= 2 ? 2 : 1) : 2;
    if (t > 4) t = 4;
    tinyasr_set_threads(m, (uint32_t)t);

    if (paraPath) {
        const char *pp = (*env)->GetStringUTFChars(env, paraPath, NULL);
        if (pp && pp[0]) {
            char perr[256] = {0};
            if (tinyasr_set_para_file(m, pp, perr, sizeof(perr)) != 1) {
                __android_log_print(ANDROID_LOG_WARN, TAG, "set_para failed: %s", perr);
            }
        }
        if (pp) (*env)->ReleaseStringUTFChars(env, paraPath, pp);
    }
    __android_log_print(ANDROID_LOG_INFO, TAG, "model loaded, big_cluster=%d threads=%d para=%d",
                        big, t, paraPath != NULL);
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFreeModel(JNIEnv *env, jobject thiz, jlong m) {
    tinyasr_free((tinyasr_models *)(intptr_t)m);
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeSetPara(JNIEnv *env, jobject thiz,
                                                             jlong m, jstring paraPath) {
    if (!m) return;
    const char *pp = paraPath ? (*env)->GetStringUTFChars(env, paraPath, NULL) : NULL;
    char err[256] = {0};
    int ok = tinyasr_set_para_file((tinyasr_models *)(intptr_t)m, pp ? pp : "", err, sizeof(err));
    if (paraPath && pp) (*env)->ReleaseStringUTFChars(env, paraPath, pp);
    if (!ok) set_err(err);
}

JNIEXPORT jint JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeChunkMs(JNIEnv *env, jobject thiz, jlong m) {
    return (jint)tinyasr_chunk_ms((const tinyasr_models *)(intptr_t)m);
}

JNIEXPORT jint JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeLangCount(JNIEnv *env, jobject thiz, jlong m) {
    return (jint)tinyasr_lang_count((const tinyasr_models *)(intptr_t)m);
}

JNIEXPORT jstring JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeLang(JNIEnv *env, jobject thiz, jlong m, jint i) {
    const char *c = tinyasr_lang((const tinyasr_models *)(intptr_t)m, (uint32_t)i);
    return c ? (*env)->NewStringUTF(env, c) : NULL;
}

/* ---- live session ------------------------------------------------------ */

JNIEXPORT jlong JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeSessionNew(JNIEnv *env, jobject thiz,
                                                                 jlong m, jstring lang,
                                                                 jint beam, jboolean lowCpu) {
    clear_err();
    if (!m || !lang) { set_err("null model or lang"); return 0; }
    big_cluster_count();
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    char err[512] = {0};
    tinyasr_session *s = tinyasr_session_new((const tinyasr_models *)(intptr_t)m, l, NULL,
                                             (uint32_t)(beam > 0 ? beam : 4), lowCpu ? 1 : 0,
                                             err, sizeof(err));
    if (l) (*env)->ReleaseStringUTFChars(env, lang, l);
    if (!s) {
        set_err(err[0] ? err : "session_new failed");
        return 0;
    }
    return (jlong)(intptr_t)s;
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeSessionPush(JNIEnv *env, jobject thiz,
                                                                  jlong s, jfloatArray pcm, jint n) {
    if (!s || !pcm || n <= 0) return NULL;
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!p) return NULL;
    const char *r = tinyasr_session_push((tinyasr_session *)(intptr_t)s, p, (size_t)n);
    jbyteArray out = to_bytes(env, r);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    return out;
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeSessionFinish(JNIEnv *env, jobject thiz, jlong s) {
    if (!s) return NULL;
    const char *r = tinyasr_session_finish((tinyasr_session *)(intptr_t)s);
    return to_bytes(env, r);
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeSessionSetContext(JNIEnv *env, jobject thiz,
                                                                       jlong s, jbyteArray title,
                                                                       jbyteArray desc, jbyteArray caption,
                                                                       jfloat score) {
    if (!s) return;
    char *t = arr_to_cstr(env, title);
    char *d = arr_to_cstr(env, desc);
    char *c = arr_to_cstr(env, caption);
    tinyasr_session_set_context((tinyasr_session *)(intptr_t)s, t, d, c, score);
    free(t); free(d); free(c);
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeSessionFree(JNIEnv *env, jobject thiz, jlong s) {
    tinyasr_session_free((tinyasr_session *)(intptr_t)s);
}

/* ---- whole file -------------------------------------------------------- */

JNIEXPORT jlong JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFileNew(JNIEnv *env, jobject thiz,
                                                              jlong m, jstring lang, jint beam) {
    clear_err();
    if (!m || !lang) { set_err("null model or lang"); return 0; }
    big_cluster_count();
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    char err[512] = {0};
    tinyasr_file *f = tinyasr_file_new((const tinyasr_models *)(intptr_t)m, l,
                                       (uint32_t)(beam > 0 ? beam : 4), err, sizeof(err));
    if (l) (*env)->ReleaseStringUTFChars(env, lang, l);
    if (!f) {
        set_err(err[0] ? err : "file_new failed");
        return 0;
    }
    return (jlong)(intptr_t)f;
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFileSetContext(JNIEnv *env, jobject thiz,
                                                                     jlong f, jbyteArray title,
                                                                     jbyteArray desc, jbyteArray caption,
                                                                     jfloat score) {
    if (!f) return;
    char *t = arr_to_cstr(env, title);
    char *d = arr_to_cstr(env, desc);
    char *c = arr_to_cstr(env, caption);
    tinyasr_file_set_context((tinyasr_file *)(intptr_t)f, t, d, c, score);
    free(t); free(d); free(c);
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFilePush(JNIEnv *env, jobject thiz,
                                                               jlong f, jfloatArray pcm, jint n) {
    if (!f || !pcm || n <= 0) return;
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!p) return;
    tinyasr_file_push((tinyasr_file *)(intptr_t)f, p, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFileFinish(JNIEnv *env, jobject thiz, jlong f) {
    tinyasr_file_finish((tinyasr_file *)(intptr_t)f);
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFileNext(JNIEnv *env, jobject thiz, jlong f) {
    if (!f) return NULL;
    const char *r = tinyasr_file_next((tinyasr_file *)(intptr_t)f);
    return to_bytes(env, r);
}

JNIEXPORT jfloat JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFilePosition(JNIEnv *env, jobject thiz, jlong f) {
    return tinyasr_file_position((const tinyasr_file *)(intptr_t)f);
}

JNIEXPORT jfloat JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFileProgress(JNIEnv *env, jobject thiz, jlong f) {
    return tinyasr_file_progress((const tinyasr_file *)(intptr_t)f);
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeFileFree(JNIEnv *env, jobject thiz, jlong f) {
    tinyasr_file_free((tinyasr_file *)(intptr_t)f);
}

/* ---- tinylid ----------------------------------------------------------- */

JNIEXPORT jboolean JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeTinylidLoad(JNIEnv *env, jobject thiz,
                                                                  jstring lidPath, jstring vadPath) {
    clear_err();
    if (g_lid) return JNI_TRUE;
    const char *lp = lidPath ? (*env)->GetStringUTFChars(env, lidPath, NULL) : NULL;
    const char *vp = vadPath ? (*env)->GetStringUTFChars(env, vadPath, NULL) : NULL;
    size_t ln = 0, vn = 0;
    uint8_t *lb = lp ? read_whole_file(lp, &ln) : NULL;
    uint8_t *vb = vp ? read_whole_file(vp, &vn) : NULL;
    if (lidPath && lp) (*env)->ReleaseStringUTFChars(env, lidPath, lp);
    if (vadPath && vp) (*env)->ReleaseStringUTFChars(env, vadPath, vp);
    if (!lb || !vb) {
        set_err("cannot read tinylid or vad file");
        free(lb); free(vb);
        return JNI_FALSE;
    }
    TinylidModel *m = tinylid_load(lb, ln);
    free(lb);
    if (!m) {
        set_err("tinylid_load failed");
        free(vb);
        return JNI_FALSE;
    }
    int ok = tinylid_set_vad(m, vb, vn);
    free(vb);
    if (ok != 0) {
        tinylid_free(m);
        set_err("tinylid_set_vad failed");
        return JNI_FALSE;
    }
    big_cluster_count();
    tinylid_set_threads(m, 2);
    g_lid = m;
    return JNI_TRUE;
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeTinylidDetect(JNIEnv *env, jobject thiz,
                                                                    jfloatArray pcm, jint n,
                                                                    jstring candidates) {
    if (!g_lid || !pcm || n <= 0) return to_bytes(env, "{\"lang\":\"\",\"p\":0}");
    const char *c = candidates ? (*env)->GetStringUTFChars(env, candidates, NULL) : NULL;
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    char lang[32] = {0};
    float prob = 0.f;
    int r = -1;
    if (p && c) {
        r = tinylid_detect(g_lid, p, (size_t)n, c, lang, sizeof(lang), &prob);
    }
    if (p) (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    if (c) (*env)->ReleaseStringUTFChars(env, candidates, c);
    if (r != 1) return to_bytes(env, "{\"lang\":\"\",\"p\":0}");
    char out[96];
    snprintf(out, sizeof(out), "{\"lang\":\"%s\",\"p\":%.4f}", lang, prob);
    return to_bytes(env, out);
}

JNIEXPORT void JNICALL
Java_io_github_yutils_suishengji_core_asr_TinyAsrNative_nativeTinylidFree(JNIEnv *env, jobject thiz) {
    if (g_lid) {
        tinylid_free(g_lid);
        g_lid = NULL;
    }
}
