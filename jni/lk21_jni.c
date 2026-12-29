#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "lk21_json.h"

// JNI glue. Every method returns only Strings (or String[]) — no native types
// leak into Java and the whole surface stays a handful of symbols, registered
// from JNI_OnLoad so the Java class needs no naming convention.

static const char *jchars(JNIEnv *env, jstring s, jchar **hold) {
    *hold = NULL;
    if (!s) return NULL;
    jsize n = (*env)->GetStringLength(env, s);
    const jchar *jc = (*env)->GetStringChars(env, s, NULL);
    char *out = malloc((size_t)n * 3 + 1);
    size_t k = 0;
    for (jsize i = 0; i < n; i++) {
        jchar c = jc[i];
        if (c < 0x80) out[k++] = (char)c;
        else if (c < 0x800) {
            out[k++] = (char)(0xC0 | (c >> 6));
            out[k++] = (char)(0x80 | (c & 0x3F));
        } else {
            out[k++] = (char)(0xE0 | (c >> 12));
            out[k++] = (char)(0x80 | ((c >> 6) & 0x3F));
            out[k++] = (char)(0x80 | (c & 0x3F));
        }
    }
    out[k] = 0;
    (*env)->ReleaseStringChars(env, s, jc);
    return out;
}

static jstring jstr(JNIEnv *env, const char *s) {
    return (*env)->NewStringUTF(env, s ? s : "");
}

static jstring j_json_str(JNIEnv *env, jclass k_, jstring src, jstring key) {
    (void)k_;
    jchar *h1 = NULL, *h2 = NULL;
    const char *s = jchars(env, src, &h1);
    const char *k = jchars(env, key, &h2);
    char *v = json_str(s, k);
    jstring r = jstr(env, v);
    free(v); free(h1); free(h2);
    return r;
}

static jdouble j_json_num(JNIEnv *env, jclass k_, jstring src, jstring key) {
    (void)k_;
    jchar *h1 = NULL, *h2 = NULL;
    const char *s = jchars(env, src, &h1);
    const char *k = jchars(env, key, &h2);
    double d = 0;
    int ok = json_num(s, k, &d);
    free(h1); free(h2);
    return ok ? d : 0.0;
}

static jstring j_decode(JNIEnv *env, jclass k_, jstring src) {
    (void)k_;
    jchar *h = NULL;
    const char *s = jchars(env, src, &h);
    char *v = html_decode(s);
    jstring r = jstr(env, v);
    free(v); free(h);
    return r;
}

static jstring j_attr(JNIEnv *env, jclass k_, jstring tag, jstring name) {
    (void)k_;
    jchar *h1 = NULL, *h2 = NULL;
    const char *s = jchars(env, tag, &h1);
    const char *n = jchars(env, name, &h2);
    char *v = attr(s, n);
    jstring r = jstr(env, v);
    free(v); free(h1); free(h2);
    return r;
}

static jstring j_strip(JNIEnv *env, jclass k_, jstring html) {
    (void)k_;
    jchar *h = NULL;
    const char *s = jchars(env, html, &h);
    char *v = strip_tags(s);
    jstring r = jstr(env, v);
    free(v); free(h);
    return r;
}

static jstring j_element(JNIEnv *env, jclass k_, jstring html, jstring tag, jstring needle) {
    (void)k_;
    jchar *h1 = NULL, *h2 = NULL, *h3 = NULL;
    const char *s = jchars(env, html, &h1);
    const char *t = jchars(env, tag, &h2);
    const char *n = jchars(env, needle, &h3);
    char *v = element(s, t, n);
    jstring r = jstr(env, v);
    free(v); free(h1); free(h2); free(h3);
    return r;
}

static jstring j_element_open(JNIEnv *env, jclass k_, jstring html, jstring tag) {
    (void)k_;
    jchar *h1 = NULL, *h2 = NULL;
    const char *s = jchars(env, html, &h1);
    const char *t = jchars(env, tag, &h2);
    char *v = element_open(s, t);
    jstring r = jstr(env, v);
    free(v); free(h1); free(h2);
    return r;
}

static jobjectArray j_articles(JNIEnv *env, jclass k_, jstring html) {
    (void)k_;
    jchar *h = NULL;
    const char *s = jchars(env, html, &h);
    int n = 0;
    char **arr = articles(s, &n);
    jclass sc = (*env)->FindClass(env, "java/lang/String");
    jobjectArray out = (*env)->NewObjectArray(env, n, sc, NULL);
    for (int i = 0; i < n; i++) {
        (*env)->SetObjectArrayElement(env, out, i, jstr(env, arr[i]));
        free(arr[i]);
    }
    free(arr); free(h);
    return out;
}

static JNINativeMethod METHODS[] = {
    {"jsonStr", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", (void *)j_json_str},
    {"jsonNum", "(Ljava/lang/String;Ljava/lang/String;)D", (void *)j_json_num},
    {"decode", "(Ljava/lang/String;)Ljava/lang/String;", (void *)j_decode},
    {"attr", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", (void *)j_attr},
    {"strip", "(Ljava/lang/String;)Ljava/lang/String;", (void *)j_strip},
    {"element", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", (void *)j_element},
    {"elementOpen", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", (void *)j_element_open},
    {"articles", "(Ljava/lang/String;)[Ljava/lang/String;", (void *)j_articles},
};

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass c = (*env)->FindClass(env, "com/leo/tinyplayer/data/lk21/Lk21Html");
    if (!c) return JNI_ERR;
    (*env)->RegisterNatives(env, c, METHODS, (jint)(sizeof(METHODS) / sizeof(METHODS[0])));
    return JNI_VERSION_1_6;
}
