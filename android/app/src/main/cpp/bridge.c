// 코틀린(GameActivity) ↔ 네이티브 연결부
// 코틀린 쪽: net.damoon.launcher.game.NativeBridge
#include <dlfcn.h>
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <android/native_window_jni.h>
#include "damoon.h"

#define JNI_FN(name) Java_net_damoon_launcher_game_NativeBridge_##name

static char *dup_jstring(JNIEnv *env, jstring s) {
    if (!s) return NULL;
    const char *c = (*env)->GetStringUTFChars(env, s, NULL);
    char *r = strdup(c);
    (*env)->ReleaseStringUTFChars(env, s, c);
    return r;
}

static char **dup_jarray(JNIEnv *env, jobjectArray arr, int *count) {
    int n = arr ? (*env)->GetArrayLength(env, arr) : 0;
    char **out = calloc((size_t) n + 1, sizeof(char *));
    for (int i = 0; i < n; i++) {
        jstring s = (jstring) (*env)->GetObjectArrayElement(env, arr, i);
        out[i] = dup_jstring(env, s);
        (*env)->DeleteLocalRef(env, s);
    }
    *count = n;
    return out;
}

JNIEXPORT jboolean JNICALL JNI_FN(redirectLog)(JNIEnv *env, jclass cls, jstring path) {
    (void) cls;
    char *p = dup_jstring(env, path);
    int ok = dm_redirect_stdio(p);
    free(p);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL JNI_FN(setenv)(JNIEnv *env, jclass cls, jstring name, jstring value) {
    (void) cls;
    char *n = dup_jstring(env, name);
    char *v = dup_jstring(env, value);
    if (n && v) setenv(n, v, 1);
    free(n);
    free(v);
}

// 여러 라이브러리를 의존 순서와 상관없이 미리 불러 둠 (실패한 것은 다른 것이 로드된 뒤 다시 시도)
JNIEXPORT jstring JNICALL JNI_FN(preload)(JNIEnv *env, jclass cls, jobjectArray paths) {
    (void) cls;
    int n = 0;
    char **list = dup_jarray(env, paths, &n);
    char *done = calloc((size_t) n + 1, 1);
    char last_error[1024] = "";
    int progress = 1;
    while (progress) {
        progress = 0;
        for (int i = 0; i < n; i++) {
            if (done[i]) continue;
            if (dlopen(list[i], RTLD_NOW | RTLD_GLOBAL)) {
                done[i] = 1;
                progress = 1;
            } else {
                const char *e = dlerror();
                strncpy(last_error, e ? e : "?", sizeof(last_error) - 1);
            }
        }
    }
    char report[4096] = "";
    for (int i = 0; i < n; i++) {
        if (!done[i]) {
            LOGW("미리 불러오기 실패: %s", list[i]);
            strncat(report, list[i], sizeof(report) - strlen(report) - 2);
            strncat(report, "\n", sizeof(report) - strlen(report) - 1);
        }
        free(list[i]);
    }
    free(list);
    free(done);
    if (!report[0]) return NULL;
    strncat(report, last_error, sizeof(report) - strlen(report) - 1);
    return (*env)->NewStringUTF(env, report);
}

// 앱 기본 링커 검색 경로에 런타임 폴더를 추가 (가능한 기기에서만 동작)
JNIEXPORT void JNICALL JNI_FN(updateLibraryPath)(JNIEnv *env, jclass cls, jstring path) {
    (void) cls;
    typedef void (*update_fn)(const char *);
    update_fn fn = (update_fn) dlsym(RTLD_DEFAULT, "android_update_LD_LIBRARY_PATH");
    char *p = dup_jstring(env, path);
    if (fn && p) {
        fn(p);
        LOGI("링커 경로 갱신: %s", p);
    }
    free(p);
}

JNIEXPORT void JNICALL JNI_FN(setRenderer)(JNIEnv *env, jclass cls, jstring lib, jint gles_major) {
    (void) cls;
    char *p = dup_jstring(env, lib);
    memset(g_renderer.lib_path, 0, sizeof(g_renderer.lib_path));
    if (p) strncpy(g_renderer.lib_path, p, sizeof(g_renderer.lib_path) - 1);
    g_renderer.gles_major = gles_major >= 3 ? 3 : 2;
    free(p);
}

JNIEXPORT void JNICALL JNI_FN(setSurface)(JNIEnv *env, jclass cls, jobject surface, jint width, jint height) {
    (void) cls;
    ANativeWindow *nw = surface ? ANativeWindow_fromSurface(env, surface) : NULL;
    pthread_mutex_lock(&g_display.lock);
    if (g_display.window) ANativeWindow_release(g_display.window);
    g_display.window = nw;
    if (nw && width > 0 && height > 0) {
        g_display.width = width;
        g_display.height = height;
    }
    g_display.generation++;
    pthread_cond_broadcast(&g_display.cond);
    pthread_mutex_unlock(&g_display.lock);
    dm_queue_wake();
    LOGI("화면 %s: %dx%d", nw ? "설정" : "해제", width, height);
}

JNIEXPORT void JNICALL JNI_FN(setRefreshRate)(JNIEnv *env, jclass cls, jint rate) {
    (void) env;
    (void) cls;
    pthread_mutex_lock(&g_display.lock);
    g_display.refresh_rate = rate > 0 ? rate : 60;
    pthread_mutex_unlock(&g_display.lock);
}

JNIEXPORT void JNICALL JNI_FN(sendKey)(JNIEnv *env, jclass cls, jint key, jint scancode, jint action, jint mods) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_KEY, .i1 = key, .i2 = scancode, .i3 = action, .i4 = mods };
    dm_queue_push(&e);
}

JNIEXPORT void JNICALL JNI_FN(sendChar)(JNIEnv *env, jclass cls, jint codepoint, jint mods) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_CHAR, .i1 = codepoint, .i2 = mods };
    dm_queue_push(&e);
}

JNIEXPORT void JNICALL JNI_FN(sendMouseButton)(JNIEnv *env, jclass cls, jint button, jint action, jint mods) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_MOUSE_BUTTON, .i1 = button, .i2 = action, .i3 = mods };
    dm_queue_push(&e);
}

JNIEXPORT void JNICALL JNI_FN(sendCursorPos)(JNIEnv *env, jclass cls, jfloat x, jfloat y) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_CURSOR_POS, .d1 = x, .d2 = y };
    dm_queue_push(&e);
}

JNIEXPORT void JNICALL JNI_FN(sendCursorDelta)(JNIEnv *env, jclass cls, jfloat dx, jfloat dy) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_CURSOR_DELTA, .d1 = dx, .d2 = dy };
    dm_queue_push(&e);
}

JNIEXPORT void JNICALL JNI_FN(sendScroll)(JNIEnv *env, jclass cls, jfloat dx, jfloat dy) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_SCROLL, .d1 = dx, .d2 = dy };
    dm_queue_push(&e);
}

JNIEXPORT void JNICALL JNI_FN(sendFocus)(JNIEnv *env, jclass cls, jboolean focused) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_FOCUS, .i1 = focused ? 1 : 0 };
    dm_queue_push(&e);
}

JNIEXPORT void JNICALL JNI_FN(requestClose)(JNIEnv *env, jclass cls) {
    (void) env;
    (void) cls;
    dm_event e = { .type = DM_EV_CLOSE };
    dm_queue_push(&e);
}

JNIEXPORT jboolean JNICALL JNI_FN(isCursorGrabbed)(JNIEnv *env, jclass cls) {
    (void) env;
    (void) cls;
    return atomic_load(&g_cursor_grabbed) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL JNI_FN(isGameWindowReady)(JNIEnv *env, jclass cls) {
    (void) env;
    (void) cls;
    return atomic_load(&g_game_window_ready) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL JNI_FN(setClipboardText)(JNIEnv *env, jclass cls, jstring text) {
    (void) cls;
    char *t = dup_jstring(env, text);
    dm_clipboard_set_in(t);
    free(t);
}

JNIEXPORT jstring JNICALL JNI_FN(takeCopiedText)(JNIEnv *env, jclass cls) {
    (void) cls;
    char *s = dm_clipboard_take_out();
    if (!s) return NULL;
    jstring r = (*env)->NewStringUTF(env, s);
    free(s);
    return r;
}

JNIEXPORT jboolean JNICALL JNI_FN(startGame)(JNIEnv *env, jclass cls, jstring java_home, jobjectArray jvm_args,
                                             jstring main_class, jobjectArray game_args, jstring work_dir,
                                             jstring exit_file) {
    (void) cls;
    dm_launch *L = calloc(1, sizeof(dm_launch));
    L->java_home = dup_jstring(env, java_home);
    L->main_class = dup_jstring(env, main_class);
    L->work_dir = dup_jstring(env, work_dir);
    L->exit_file = dup_jstring(env, exit_file);
    L->jvm_argv = dup_jarray(env, jvm_args, &L->jvm_argc);
    L->game_argv = dup_jarray(env, game_args, &L->game_argc);
    return dm_start_jvm_thread(L) ? JNI_TRUE : JNI_FALSE;
}
