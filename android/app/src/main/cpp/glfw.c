// Damoon 안드로이드용 GLFW 구현
//
// 마인크래프트(LWJGL 3)는 창·입력·OpenGL 컨텍스트를 GLFW로 다룹니다.
// 안드로이드에는 데스크톱 창이 없으므로, 이 파일이 GLFW 3.4 API 전체를 직접 구현합니다.
//  - 창 = 안드로이드 SurfaceView 의 ANativeWindow 하나 (+ 필요하면 화면 밖 pbuffer 창)
//  - 컨텍스트 = EGL 로 만든 GLES 컨텍스트 (그 위에서 gl4es 같은 변환 라이브러리가 데스크톱 GL 을 흉내냄)
//  - 입력 = UI 스레드가 넣은 이벤트 큐를 glfwPollEvents 에서 꺼내 LWJGL 콜백으로 전달
#include <dlfcn.h>
#include <math.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "damoon.h"
#include <EGL/eglext.h>

#ifndef EGL_OPENGL_ES3_BIT_KHR
#define EGL_OPENGL_ES3_BIT_KHR 0x00000040
#endif

/* ------------------------------------------------------------------ */
/* 내부 구조체                                                          */
/* ------------------------------------------------------------------ */

struct GLFWmonitor {
    char name[32];
    GLFWvidmode mode;
    void *user;
};

struct GLFWcursor {
    int shape;
};

struct GLFWwindow {
    int is_main;               // 1: 안드로이드 화면에 그려지는 창, 0: 화면 밖(pbuffer) 창
    int width, height;
    int should_close;
    int focused;
    int cursor_mode;
    int sticky_keys, sticky_mouse, lock_mods, raw_motion;
    char keys[GLFW_KEY_LAST + 1];
    char buttons[GLFW_MOUSE_BUTTON_LAST + 1];
    double cx, cy;
    void *user;
    char title[256];
    int hint_api, hint_major, hint_minor, hint_profile, hint_fwd;

    EGLSurface surface;
    EGLContext context;
    int surface_generation;

    GLFWwindowposfun pos_cb;
    GLFWwindowsizefun size_cb;
    GLFWwindowclosefun close_cb;
    GLFWwindowrefreshfun refresh_cb;
    GLFWwindowfocusfun focus_cb;
    GLFWwindowiconifyfun iconify_cb;
    GLFWwindowmaximizefun maximize_cb;
    GLFWframebuffersizefun fbsize_cb;
    GLFWwindowcontentscalefun scale_cb;
    GLFWmousebuttonfun button_cb;
    GLFWcursorposfun cursor_cb;
    GLFWcursorenterfun enter_cb;
    GLFWscrollfun scroll_cb;
    GLFWkeyfun key_cb;
    GLFWcharfun char_cb;
    GLFWcharmodsfun charmods_cb;
    GLFWdropfun drop_cb;
};

/* ------------------------------------------------------------------ */
/* 전역 상태                                                            */
/* ------------------------------------------------------------------ */

HIDDEN dm_display_state g_display = {
    .lock = PTHREAD_MUTEX_INITIALIZER,
    .cond = PTHREAD_COND_INITIALIZER,
    .window = NULL,
    .generation = 0,
    .width = 1280,
    .height = 720,
    .refresh_rate = 60,
};

HIDDEN dm_renderer_config g_renderer = { .lib_path = "", .gles_major = 2 };
HIDDEN atomic_int g_cursor_grabbed = 0;
HIDDEN atomic_int g_game_window_ready = 0;

static int g_initialized = 0;
static int g_last_error = GLFW_NO_ERROR;
static GLFWerrorfun g_error_cb = NULL;
static GLFWmonitorfun g_monitor_cb = NULL;
static GLFWjoystickfun g_joystick_cb = NULL;

static GLFWmonitor g_monitor = { .name = "Android" };
static GLFWmonitor *g_monitors[1] = { &g_monitor };

static GLFWwindow *g_main_window = NULL;
static __thread GLFWwindow *t_current = NULL;

static EGLDisplay g_egl_display = EGL_NO_DISPLAY;
static EGLConfig g_egl_config = NULL;

static void *g_renderer_handle = NULL;
static int g_renderer_ready = 0;
typedef void *(*proc_lookup_fn)(const char *);
static proc_lookup_fn g_renderer_getproc = NULL;
static void (*g_renderer_pre_swap)(void) = NULL;
static void (*g_renderer_post_swap)(void) = NULL;

static double g_time_offset = 0.0;

GLFWAPI void glfwDestroyWindow(GLFWwindow *w);

/* 기본 창 힌트 */
static int h_api = GLFW_OPENGL_API, h_major = 1, h_minor = 0, h_profile = 0, h_fwd = 0;

/* 클립보드 (게임 ↔ UI) */
static pthread_mutex_t g_clip_lock = PTHREAD_MUTEX_INITIALIZER;
static char *g_clip_in = NULL;    // 안드로이드 클립보드 내용 (UI가 넣어 줌)
static char *g_clip_out = NULL;   // 게임이 복사한 내용 (UI가 가져감)
static char *g_clip_returned = NULL;

static void dm_error(int code, const char *desc) {
    g_last_error = code;
    LOGW("GLFW 오류 0x%x: %s", code, desc);
    if (g_error_cb) g_error_cb(code, desc);
}

static double now_seconds(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double) ts.tv_sec + (double) ts.tv_nsec / 1e9;
}

/* ------------------------------------------------------------------ */
/* 이벤트 큐                                                            */
/* ------------------------------------------------------------------ */

#define DM_QUEUE_SIZE 8192
static dm_event g_queue[DM_QUEUE_SIZE];
static int g_q_head = 0, g_q_count = 0;
static pthread_mutex_t g_q_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_q_cond = PTHREAD_COND_INITIALIZER;
static int g_q_wake = 0;

HIDDEN void dm_queue_push(const dm_event *ev) {
    pthread_mutex_lock(&g_q_lock);
    // 연속된 커서 이동은 하나로 합쳐 큐가 넘치지 않게 함
    if (g_q_count > 0) {
        dm_event *last = &g_queue[(g_q_head + g_q_count - 1) % DM_QUEUE_SIZE];
        if (ev->type == DM_EV_CURSOR_DELTA && last->type == DM_EV_CURSOR_DELTA) {
            last->d1 += ev->d1;
            last->d2 += ev->d2;
            pthread_cond_broadcast(&g_q_cond);
            pthread_mutex_unlock(&g_q_lock);
            return;
        }
        if (ev->type == DM_EV_CURSOR_POS && last->type == DM_EV_CURSOR_POS) {
            *last = *ev;
            pthread_cond_broadcast(&g_q_cond);
            pthread_mutex_unlock(&g_q_lock);
            return;
        }
    }
    if (g_q_count < DM_QUEUE_SIZE) {
        g_queue[(g_q_head + g_q_count) % DM_QUEUE_SIZE] = *ev;
        g_q_count++;
    }
    pthread_cond_broadcast(&g_q_cond);
    pthread_mutex_unlock(&g_q_lock);
}

HIDDEN int dm_queue_drain(dm_event *out, int max) {
    pthread_mutex_lock(&g_q_lock);
    int n = g_q_count < max ? g_q_count : max;
    for (int i = 0; i < n; i++) out[i] = g_queue[(g_q_head + i) % DM_QUEUE_SIZE];
    g_q_head = (g_q_head + n) % DM_QUEUE_SIZE;
    g_q_count -= n;
    g_q_wake = 0;
    pthread_mutex_unlock(&g_q_lock);
    return n;
}

HIDDEN void dm_queue_wait(double timeout) {
    pthread_mutex_lock(&g_q_lock);
    if (g_q_count == 0 && !g_q_wake) {
        if (timeout < 0) {
            pthread_cond_wait(&g_q_cond, &g_q_lock);
        } else {
            struct timespec ts;
            clock_gettime(CLOCK_REALTIME, &ts);
            double sec = floor(timeout);
            ts.tv_sec += (time_t) sec;
            ts.tv_nsec += (long) ((timeout - sec) * 1e9);
            if (ts.tv_nsec >= 1000000000L) {
                ts.tv_sec += 1;
                ts.tv_nsec -= 1000000000L;
            }
            pthread_cond_timedwait(&g_q_cond, &g_q_lock, &ts);
        }
    }
    g_q_wake = 0;
    pthread_mutex_unlock(&g_q_lock);
}

HIDDEN void dm_queue_wake(void) {
    pthread_mutex_lock(&g_q_lock);
    g_q_wake = 1;
    pthread_cond_broadcast(&g_q_cond);
    pthread_mutex_unlock(&g_q_lock);
}

/* ------------------------------------------------------------------ */
/* 클립보드                                                            */
/* ------------------------------------------------------------------ */

HIDDEN void dm_clipboard_set_in(const char *text) {
    pthread_mutex_lock(&g_clip_lock);
    free(g_clip_in);
    g_clip_in = text ? strdup(text) : NULL;
    pthread_mutex_unlock(&g_clip_lock);
}

HIDDEN char *dm_clipboard_take_out(void) {
    pthread_mutex_lock(&g_clip_lock);
    char *s = g_clip_out;
    g_clip_out = NULL;
    pthread_mutex_unlock(&g_clip_lock);
    return s;
}

/* ------------------------------------------------------------------ */
/* EGL / 렌더러                                                         */
/* ------------------------------------------------------------------ */

static int egl_init(void) {
    if (g_egl_display != EGL_NO_DISPLAY) return 1;
    EGLDisplay d = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (d == EGL_NO_DISPLAY || !eglInitialize(d, NULL, NULL)) {
        LOGE("eglInitialize 실패: 0x%x", eglGetError());
        return 0;
    }
    eglBindAPI(EGL_OPENGL_ES_API);

    int es_bit = g_renderer.gles_major >= 3 ? EGL_OPENGL_ES3_BIT_KHR : EGL_OPENGL_ES2_BIT;
    // 깊이 24/스텐실 8 을 먼저 시도하고, 안 되면 낮춰서 다시 찾음
    const int depths[] = { 24, 16, 24, 16 };
    const int stencils[] = { 8, 8, 0, 0 };
    for (int i = 0; i < 4; i++) {
        EGLint attrs[] = {
            EGL_RENDERABLE_TYPE, es_bit,
            EGL_SURFACE_TYPE, EGL_WINDOW_BIT | EGL_PBUFFER_BIT,
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
            EGL_DEPTH_SIZE, depths[i], EGL_STENCIL_SIZE, stencils[i],
            EGL_NONE
        };
        EGLint n = 0;
        if (eglChooseConfig(d, attrs, &g_egl_config, 1, &n) && n > 0) {
            LOGI("EGL 설정 선택: 깊이 %d, 스텐실 %d, GLES %d", depths[i], stencils[i], g_renderer.gles_major);
            g_egl_display = d;
            return 1;
        }
    }
    LOGE("알맞은 EGL 설정을 찾지 못했습니다");
    return 0;
}

static EGLContext egl_create_context(EGLContext share) {
    if (g_renderer.gles_major >= 3) {
        // 3.2 → 3.1 → 3.0 순서로 시도
        for (int minor = 2; minor >= 0; minor--) {
            EGLint attrs[] = { EGL_CONTEXT_MAJOR_VERSION_KHR, 3, EGL_CONTEXT_MINOR_VERSION_KHR, minor, EGL_NONE };
            EGLContext c = eglCreateContext(g_egl_display, g_egl_config, share, attrs);
            if (c != EGL_NO_CONTEXT) {
                LOGI("GLES 3.%d 컨텍스트 생성", minor);
                return c;
            }
        }
    }
    EGLint attrs[] = { EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE };
    EGLContext c = eglCreateContext(g_egl_display, g_egl_config, share, attrs);
    if (c == EGL_NO_CONTEXT) LOGE("eglCreateContext 실패: 0x%x", eglGetError());
    return c;
}

// 현재 안드로이드 창이 생길 때까지 기다렸다가 EGL 서피스를 만듦 (게임 스레드)
static EGLSurface egl_create_window_surface(GLFWwindow *w) {
    pthread_mutex_lock(&g_display.lock);
    while (g_display.window == NULL) pthread_cond_wait(&g_display.cond, &g_display.lock);
    ANativeWindow *nw = g_display.window;
    ANativeWindow_acquire(nw);
    w->surface_generation = g_display.generation;
    w->width = g_display.width;
    w->height = g_display.height;
    pthread_mutex_unlock(&g_display.lock);

    EGLint format = 0;
    eglGetConfigAttrib(g_egl_display, g_egl_config, EGL_NATIVE_VISUAL_ID, &format);
    ANativeWindow_setBuffersGeometry(nw, 0, 0, format);
    EGLSurface s = eglCreateWindowSurface(g_egl_display, g_egl_config, (EGLNativeWindowType) nw, NULL);
    ANativeWindow_release(nw);   // EGL 서피스가 자체 참조를 가짐
    if (s == EGL_NO_SURFACE) LOGE("eglCreateWindowSurface 실패: 0x%x", eglGetError());
    return s;
}

// 화면이 사라졌거나 바뀌었으면 EGL 서피스를 다시 만듦 (게임 스레드에서만 호출)
static void refresh_main_surface(GLFWwindow *w) {
    pthread_mutex_lock(&g_display.lock);
    int gen = g_display.generation;
    int lost = g_display.window == NULL;
    pthread_mutex_unlock(&g_display.lock);
    if (!lost && gen == w->surface_generation && w->surface != EGL_NO_SURFACE) return;

    int was_current = (t_current == w);
    if (was_current) eglMakeCurrent(g_egl_display, EGL_NO_SURFACE, EGL_NO_SURFACE, w->context);
    if (w->surface != EGL_NO_SURFACE) {
        eglDestroySurface(g_egl_display, w->surface);
        w->surface = EGL_NO_SURFACE;
    }
    if (lost) LOGI("화면이 숨겨짐 - 다시 보일 때까지 렌더링 대기");
    w->surface = egl_create_window_surface(w);   // 새 화면이 올 때까지 여기서 대기
    if (was_current) {
        if (!eglMakeCurrent(g_egl_display, w->surface, w->surface, w->context))
            LOGE("eglMakeCurrent(재생성) 실패: 0x%x", eglGetError());
    }
    LOGI("화면 서피스 재생성: %dx%d", w->width, w->height);
}

static void *renderer_lookup(const char *name) {
    void *p = NULL;
    if (g_renderer_getproc) p = g_renderer_getproc(name);
    if (!p && g_renderer_handle) p = dlsym(g_renderer_handle, name);
    if (!p) p = (void *) eglGetProcAddress(name);
    return p;
}

static void get_main_fb_size(int *w, int *h) {
    if (g_main_window) {
        *w = g_main_window->width;
        *h = g_main_window->height;
    } else {
        *w = g_display.width;
        *h = g_display.height;
    }
}

static void *egl_getproc_bridge(const char *name) {
    return (void *) eglGetProcAddress(name);
}

// 컨텍스트가 처음 활성화될 때 변환 라이브러리를 불러 초기화
static void renderer_init_once(void) {
    if (g_renderer_ready) return;
    g_renderer_ready = 1;
    if (!g_renderer.lib_path[0]) {
        LOGI("변환 라이브러리 없음 - 시스템 GLES 를 그대로 사용");
        return;
    }
    g_renderer_handle = dlopen(g_renderer.lib_path, RTLD_NOW | RTLD_GLOBAL);
    if (!g_renderer_handle) {
        LOGE("렌더러를 불러오지 못했습니다: %s", dlerror());
        return;
    }
    LOGI("렌더러 로드: %s", g_renderer.lib_path);

    // gl4es 계열: EGL 없이 빌드된 경우 함수 조회 방법과 화면 크기 조회 방법을 알려줘야 함
    void (*set_getproc)(void *(*)(const char *)) = dlsym(g_renderer_handle, "set_getprocaddress");
    if (set_getproc) set_getproc(egl_getproc_bridge);
    void (*set_fbsize)(void (*)(int *, int *)) = dlsym(g_renderer_handle, "set_getmainfbsize");
    if (set_fbsize) set_fbsize(get_main_fb_size);
    void (*init_fn)(void) = dlsym(g_renderer_handle, "initialize_gl4es");
    if (init_fn) init_fn();

    const char *getproc_names[] = { "gl4es_GetProcAddress", "glXGetProcAddress", "glXGetProcAddressARB", "eglGetProcAddress", NULL };
    for (int i = 0; getproc_names[i]; i++) {
        g_renderer_getproc = (proc_lookup_fn) dlsym(g_renderer_handle, getproc_names[i]);
        if (g_renderer_getproc) break;
    }
    g_renderer_pre_swap = (void (*)(void)) dlsym(g_renderer_handle, "gl4es_pre_swap");
    g_renderer_post_swap = (void (*)(void)) dlsym(g_renderer_handle, "gl4es_post_swap");
}

/* ------------------------------------------------------------------ */
/* 초기화 / 버전 / 오류                                                  */
/* ------------------------------------------------------------------ */

GLFWAPI int glfwInit(void) {
    if (g_initialized) return GLFW_TRUE;
    g_time_offset = now_seconds();
    g_initialized = 1;
    LOGI("glfwInit (Damoon 안드로이드 구현)");
    return GLFW_TRUE;
}

GLFWAPI void glfwTerminate(void) {
    if (g_main_window) glfwDestroyWindow(g_main_window);
    g_initialized = 0;
}

GLFWAPI void glfwInitHint(int hint, int value) { (void) hint; (void) value; }
GLFWAPI void glfwInitAllocator(const GLFWallocator *allocator) { (void) allocator; }
GLFWAPI void glfwInitVulkanLoader(void *loader) { (void) loader; }

GLFWAPI void glfwGetVersion(int *major, int *minor, int *rev) {
    if (major) *major = GLFW_VERSION_MAJOR;
    if (minor) *minor = GLFW_VERSION_MINOR;
    if (rev) *rev = GLFW_VERSION_REVISION;
}

GLFWAPI const char *glfwGetVersionString(void) { return "3.4.0 Damoon Android EGL"; }

GLFWAPI int glfwGetError(const char **description) {
    int e = g_last_error;
    g_last_error = GLFW_NO_ERROR;
    if (description) *description = NULL;
    return e;
}

GLFWAPI GLFWerrorfun glfwSetErrorCallback(GLFWerrorfun cb) {
    GLFWerrorfun old = g_error_cb;
    g_error_cb = cb;
    return old;
}

GLFWAPI int glfwGetPlatform(void) { return GLFW_PLATFORM_X11; }

GLFWAPI int glfwPlatformSupported(int platform) {
    return platform == GLFW_PLATFORM_X11 || platform == GLFW_PLATFORM_NULL || platform == GLFW_ANY_PLATFORM;
}

/* ------------------------------------------------------------------ */
/* 모니터                                                              */
/* ------------------------------------------------------------------ */

static void update_monitor_mode(void) {
    pthread_mutex_lock(&g_display.lock);
    g_monitor.mode.width = g_display.width;
    g_monitor.mode.height = g_display.height;
    g_monitor.mode.refreshRate = g_display.refresh_rate;
    pthread_mutex_unlock(&g_display.lock);
    g_monitor.mode.redBits = g_monitor.mode.greenBits = g_monitor.mode.blueBits = 8;
}

GLFWAPI GLFWmonitor **glfwGetMonitors(int *count) {
    update_monitor_mode();
    if (count) *count = 1;
    return g_monitors;
}

GLFWAPI GLFWmonitor *glfwGetPrimaryMonitor(void) {
    update_monitor_mode();
    return &g_monitor;
}

GLFWAPI void glfwGetMonitorPos(GLFWmonitor *m, int *x, int *y) {
    (void) m;
    if (x) *x = 0;
    if (y) *y = 0;
}

GLFWAPI void glfwGetMonitorWorkarea(GLFWmonitor *m, int *x, int *y, int *w, int *h) {
    (void) m;
    update_monitor_mode();
    if (x) *x = 0;
    if (y) *y = 0;
    if (w) *w = g_monitor.mode.width;
    if (h) *h = g_monitor.mode.height;
}

GLFWAPI void glfwGetMonitorPhysicalSize(GLFWmonitor *m, int *wmm, int *hmm) {
    (void) m;
    if (wmm) *wmm = 150;
    if (hmm) *hmm = 70;
}

GLFWAPI void glfwGetMonitorContentScale(GLFWmonitor *m, float *xs, float *ys) {
    (void) m;
    if (xs) *xs = 1.0f;
    if (ys) *ys = 1.0f;
}

GLFWAPI const char *glfwGetMonitorName(GLFWmonitor *m) { return m ? m->name : NULL; }
GLFWAPI void glfwSetMonitorUserPointer(GLFWmonitor *m, void *p) { if (m) m->user = p; }
GLFWAPI void *glfwGetMonitorUserPointer(GLFWmonitor *m) { return m ? m->user : NULL; }

GLFWAPI GLFWmonitorfun glfwSetMonitorCallback(GLFWmonitorfun cb) {
    GLFWmonitorfun old = g_monitor_cb;
    g_monitor_cb = cb;
    return old;
}

GLFWAPI const GLFWvidmode *glfwGetVideoModes(GLFWmonitor *m, int *count) {
    (void) m;
    update_monitor_mode();
    if (count) *count = 1;
    return &g_monitor.mode;
}

GLFWAPI const GLFWvidmode *glfwGetVideoMode(GLFWmonitor *m) {
    (void) m;
    update_monitor_mode();
    return &g_monitor.mode;
}

GLFWAPI void glfwSetGamma(GLFWmonitor *m, float gamma) { (void) m; (void) gamma; }

GLFWAPI const GLFWgammaramp *glfwGetGammaRamp(GLFWmonitor *m) {
    (void) m;
    static unsigned short ramp[256];
    static GLFWgammaramp gr = { ramp, ramp, ramp, 256 };
    for (int i = 0; i < 256; i++) ramp[i] = (unsigned short) (i * 257);
    return &gr;
}

GLFWAPI void glfwSetGammaRamp(GLFWmonitor *m, const GLFWgammaramp *r) { (void) m; (void) r; }

/* ------------------------------------------------------------------ */
/* 창                                                                  */
/* ------------------------------------------------------------------ */

GLFWAPI void glfwDefaultWindowHints(void) {
    h_api = GLFW_OPENGL_API;
    h_major = 1;
    h_minor = 0;
    h_profile = 0;
    h_fwd = 0;
}

GLFWAPI void glfwWindowHint(int hint, int value) {
    switch (hint) {
        case GLFW_CLIENT_API: h_api = value; break;
        case GLFW_CONTEXT_VERSION_MAJOR: h_major = value; break;
        case GLFW_CONTEXT_VERSION_MINOR: h_minor = value; break;
        case GLFW_OPENGL_PROFILE: h_profile = value; break;
        case GLFW_OPENGL_FORWARD_COMPAT: h_fwd = value; break;
        default: break;
    }
}

GLFWAPI void glfwWindowHintString(int hint, const char *value) { (void) hint; (void) value; }

GLFWAPI GLFWwindow *glfwCreateWindow(int width, int height, const char *title, GLFWmonitor *monitor, GLFWwindow *share) {
    (void) monitor;
    if (!g_initialized) {
        dm_error(GLFW_NOT_INITIALIZED, "glfwInit 이 호출되지 않았습니다");
        return NULL;
    }
    // 변환 라이브러리(gl4es 등)는 우리 EGL 컨텍스트를 만들기 전에 불러 둠:
    // 불러올 때 기능 조사용 임시 EGL 컨텍스트를 만들었다 지우면서 현재 컨텍스트를 풀 수 있기 때문
    renderer_init_once();
    if (!egl_init()) {
        dm_error(GLFW_API_UNAVAILABLE, "EGL 초기화 실패");
        return NULL;
    }
    GLFWwindow *w = calloc(1, sizeof(GLFWwindow));
    w->focused = 1;
    w->cursor_mode = GLFW_CURSOR_NORMAL;
    w->hint_api = h_api;
    w->hint_major = h_major;
    w->hint_minor = h_minor;
    w->hint_profile = h_profile;
    w->hint_fwd = h_fwd;
    if (title) strncpy(w->title, title, sizeof(w->title) - 1);

    w->context = egl_create_context(share ? share->context : EGL_NO_CONTEXT);
    if (w->context == EGL_NO_CONTEXT) {
        free(w);
        dm_error(GLFW_API_UNAVAILABLE, "GLES 컨텍스트를 만들 수 없습니다");
        return NULL;
    }

    if (g_main_window == NULL) {
        w->is_main = 1;
        w->surface = egl_create_window_surface(w);
        if (w->surface == EGL_NO_SURFACE) {
            eglDestroyContext(g_egl_display, w->context);
            free(w);
            dm_error(GLFW_PLATFORM_ERROR, "화면 서피스를 만들 수 없습니다");
            return NULL;
        }
        g_main_window = w;
        w->cx = w->width / 2.0;
        w->cy = w->height / 2.0;
        atomic_store(&g_game_window_ready, 1);
        LOGI("게임 창 생성: 요청 %dx%d → 실제 %dx%d \"%s\"", width, height, w->width, w->height, w->title);
    } else {
        // 두 번째 창(보조 컨텍스트용)은 화면에 보이지 않는 1x1 pbuffer 로 만듦
        EGLint attrs[] = { EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE };
        w->surface = eglCreatePbufferSurface(g_egl_display, g_egl_config, attrs);
        w->width = width > 0 ? width : 1;
        w->height = height > 0 ? height : 1;
        LOGI("보조 창 생성 (pbuffer)");
    }
    return w;
}

GLFWAPI void glfwDestroyWindow(GLFWwindow *w) {
    if (!w) return;
    if (t_current == w) {
        eglMakeCurrent(g_egl_display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        t_current = NULL;
    }
    if (w->surface != EGL_NO_SURFACE) eglDestroySurface(g_egl_display, w->surface);
    if (w->context != EGL_NO_CONTEXT) eglDestroyContext(g_egl_display, w->context);
    if (w == g_main_window) {
        g_main_window = NULL;
        atomic_store(&g_game_window_ready, 0);
    }
    free(w);
}

GLFWAPI int glfwWindowShouldClose(GLFWwindow *w) { return w ? w->should_close : GLFW_TRUE; }
GLFWAPI void glfwSetWindowShouldClose(GLFWwindow *w, int v) { if (w) w->should_close = v; }

GLFWAPI const char *glfwGetWindowTitle(GLFWwindow *w) { return w ? w->title : NULL; }

GLFWAPI void glfwSetWindowTitle(GLFWwindow *w, const char *title) {
    if (w && title) {
        strncpy(w->title, title, sizeof(w->title) - 1);
        w->title[sizeof(w->title) - 1] = 0;
    }
}

GLFWAPI void glfwSetWindowIcon(GLFWwindow *w, int count, const GLFWimage *images) { (void) w; (void) count; (void) images; }

GLFWAPI void glfwGetWindowPos(GLFWwindow *w, int *x, int *y) {
    (void) w;
    if (x) *x = 0;
    if (y) *y = 0;
}

GLFWAPI void glfwSetWindowPos(GLFWwindow *w, int x, int y) { (void) w; (void) x; (void) y; }

GLFWAPI void glfwGetWindowSize(GLFWwindow *w, int *width, int *height) {
    if (width) *width = w ? w->width : 0;
    if (height) *height = w ? w->height : 0;
}

GLFWAPI void glfwSetWindowSizeLimits(GLFWwindow *w, int a, int b, int c, int d) { (void) w; (void) a; (void) b; (void) c; (void) d; }
GLFWAPI void glfwSetWindowAspectRatio(GLFWwindow *w, int n, int d) { (void) w; (void) n; (void) d; }
GLFWAPI void glfwSetWindowSize(GLFWwindow *w, int width, int height) { (void) w; (void) width; (void) height; }

GLFWAPI void glfwGetFramebufferSize(GLFWwindow *w, int *width, int *height) {
    glfwGetWindowSize(w, width, height);
}

GLFWAPI void glfwGetWindowFrameSize(GLFWwindow *w, int *l, int *t, int *r, int *b) {
    (void) w;
    if (l) *l = 0;
    if (t) *t = 0;
    if (r) *r = 0;
    if (b) *b = 0;
}

GLFWAPI void glfwGetWindowContentScale(GLFWwindow *w, float *xs, float *ys) {
    (void) w;
    if (xs) *xs = 1.0f;
    if (ys) *ys = 1.0f;
}

GLFWAPI float glfwGetWindowOpacity(GLFWwindow *w) { (void) w; return 1.0f; }
GLFWAPI void glfwSetWindowOpacity(GLFWwindow *w, float o) { (void) w; (void) o; }
GLFWAPI void glfwIconifyWindow(GLFWwindow *w) { (void) w; }
GLFWAPI void glfwRestoreWindow(GLFWwindow *w) { (void) w; }
GLFWAPI void glfwMaximizeWindow(GLFWwindow *w) { (void) w; }
GLFWAPI void glfwShowWindow(GLFWwindow *w) { (void) w; }
GLFWAPI void glfwHideWindow(GLFWwindow *w) { (void) w; }
GLFWAPI void glfwFocusWindow(GLFWwindow *w) { (void) w; }
GLFWAPI void glfwRequestWindowAttention(GLFWwindow *w) { (void) w; }

GLFWAPI GLFWmonitor *glfwGetWindowMonitor(GLFWwindow *w) {
    // 항상 전체 화면처럼 동작
    return (w && w->is_main) ? &g_monitor : NULL;
}

GLFWAPI void glfwSetWindowMonitor(GLFWwindow *w, GLFWmonitor *m, int x, int y, int width, int height, int rate) {
    (void) w; (void) m; (void) x; (void) y; (void) width; (void) height; (void) rate;
}

GLFWAPI int glfwGetWindowAttrib(GLFWwindow *w, int attrib) {
    if (!w) return 0;
    switch (attrib) {
        case GLFW_FOCUSED: return w->focused;
        case GLFW_ICONIFIED: return 0;
        case GLFW_VISIBLE: return 1;
        case GLFW_HOVERED: return 1;
        case GLFW_MAXIMIZED: return 1;
        case GLFW_RESIZABLE: return 0;
        case GLFW_DECORATED: return 0;
        case GLFW_FLOATING: return 0;
        case GLFW_AUTO_ICONIFY: return 0;
        case GLFW_FOCUS_ON_SHOW: return 1;
        case GLFW_TRANSPARENT_FRAMEBUFFER: return 0;
        case GLFW_MOUSE_PASSTHROUGH: return 0;
        case GLFW_CLIENT_API: return w->hint_api;
        case GLFW_CONTEXT_VERSION_MAJOR: return w->hint_major > 1 ? w->hint_major : 2;
        case GLFW_CONTEXT_VERSION_MINOR: return w->hint_major > 1 ? w->hint_minor : 1;
        case GLFW_CONTEXT_REVISION: return 0;
        case GLFW_OPENGL_PROFILE: return w->hint_profile;
        case GLFW_OPENGL_FORWARD_COMPAT: return w->hint_fwd;
        case GLFW_CONTEXT_CREATION_API: return GLFW_EGL_CONTEXT_API;
        default: return 0;
    }
}

GLFWAPI void glfwSetWindowAttrib(GLFWwindow *w, int attrib, int value) { (void) w; (void) attrib; (void) value; }
GLFWAPI void glfwSetWindowUserPointer(GLFWwindow *w, void *p) { if (w) w->user = p; }
GLFWAPI void *glfwGetWindowUserPointer(GLFWwindow *w) { return w ? w->user : NULL; }

#define SET_CB(field, type)                    \
    type old = w ? w->field : NULL;            \
    if (w) w->field = cb;                      \
    return old;

GLFWAPI GLFWwindowposfun glfwSetWindowPosCallback(GLFWwindow *w, GLFWwindowposfun cb) { SET_CB(pos_cb, GLFWwindowposfun) }
GLFWAPI GLFWwindowsizefun glfwSetWindowSizeCallback(GLFWwindow *w, GLFWwindowsizefun cb) { SET_CB(size_cb, GLFWwindowsizefun) }
GLFWAPI GLFWwindowclosefun glfwSetWindowCloseCallback(GLFWwindow *w, GLFWwindowclosefun cb) { SET_CB(close_cb, GLFWwindowclosefun) }
GLFWAPI GLFWwindowrefreshfun glfwSetWindowRefreshCallback(GLFWwindow *w, GLFWwindowrefreshfun cb) { SET_CB(refresh_cb, GLFWwindowrefreshfun) }
GLFWAPI GLFWwindowfocusfun glfwSetWindowFocusCallback(GLFWwindow *w, GLFWwindowfocusfun cb) { SET_CB(focus_cb, GLFWwindowfocusfun) }
GLFWAPI GLFWwindowiconifyfun glfwSetWindowIconifyCallback(GLFWwindow *w, GLFWwindowiconifyfun cb) { SET_CB(iconify_cb, GLFWwindowiconifyfun) }
GLFWAPI GLFWwindowmaximizefun glfwSetWindowMaximizeCallback(GLFWwindow *w, GLFWwindowmaximizefun cb) { SET_CB(maximize_cb, GLFWwindowmaximizefun) }
GLFWAPI GLFWframebuffersizefun glfwSetFramebufferSizeCallback(GLFWwindow *w, GLFWframebuffersizefun cb) { SET_CB(fbsize_cb, GLFWframebuffersizefun) }
GLFWAPI GLFWwindowcontentscalefun glfwSetWindowContentScaleCallback(GLFWwindow *w, GLFWwindowcontentscalefun cb) { SET_CB(scale_cb, GLFWwindowcontentscalefun) }
GLFWAPI GLFWkeyfun glfwSetKeyCallback(GLFWwindow *w, GLFWkeyfun cb) { SET_CB(key_cb, GLFWkeyfun) }
GLFWAPI GLFWcharfun glfwSetCharCallback(GLFWwindow *w, GLFWcharfun cb) { SET_CB(char_cb, GLFWcharfun) }
GLFWAPI GLFWcharmodsfun glfwSetCharModsCallback(GLFWwindow *w, GLFWcharmodsfun cb) { SET_CB(charmods_cb, GLFWcharmodsfun) }
GLFWAPI GLFWmousebuttonfun glfwSetMouseButtonCallback(GLFWwindow *w, GLFWmousebuttonfun cb) { SET_CB(button_cb, GLFWmousebuttonfun) }
GLFWAPI GLFWcursorposfun glfwSetCursorPosCallback(GLFWwindow *w, GLFWcursorposfun cb) { SET_CB(cursor_cb, GLFWcursorposfun) }
GLFWAPI GLFWcursorenterfun glfwSetCursorEnterCallback(GLFWwindow *w, GLFWcursorenterfun cb) { SET_CB(enter_cb, GLFWcursorenterfun) }
GLFWAPI GLFWscrollfun glfwSetScrollCallback(GLFWwindow *w, GLFWscrollfun cb) { SET_CB(scroll_cb, GLFWscrollfun) }
GLFWAPI GLFWdropfun glfwSetDropCallback(GLFWwindow *w, GLFWdropfun cb) { SET_CB(drop_cb, GLFWdropfun) }

/* ------------------------------------------------------------------ */
/* 이벤트 처리                                                          */
/* ------------------------------------------------------------------ */

static void dispatch(GLFWwindow *w, const dm_event *e) {
    switch (e->type) {
        case DM_EV_KEY: {
            int key = e->i1, action = e->i3, mods = e->i4;
            if (key >= 0 && key <= GLFW_KEY_LAST) w->keys[key] = (char) (action == GLFW_RELEASE ? GLFW_RELEASE : GLFW_PRESS);
            if (w->key_cb) w->key_cb(w, key, e->i2, action, mods);
            break;
        }
        case DM_EV_CHAR:
            if (w->char_cb) w->char_cb(w, (unsigned int) e->i1);
            if (w->charmods_cb) w->charmods_cb(w, (unsigned int) e->i1, e->i2);
            break;
        case DM_EV_MOUSE_BUTTON: {
            int b = e->i1;
            if (b >= 0 && b <= GLFW_MOUSE_BUTTON_LAST) w->buttons[b] = (char) e->i2;
            if (w->button_cb) w->button_cb(w, b, e->i2, e->i3);
            break;
        }
        case DM_EV_CURSOR_POS:
            // 잠긴 상태에서는 절대 좌표 대신 이동량(DELTA)만 사용
            if (w->cursor_mode == GLFW_CURSOR_DISABLED) break;
            w->cx = e->d1;
            w->cy = e->d2;
            if (w->cursor_cb) w->cursor_cb(w, w->cx, w->cy);
            break;
        case DM_EV_CURSOR_DELTA:
            w->cx += e->d1;
            w->cy += e->d2;
            if (w->cursor_mode != GLFW_CURSOR_DISABLED) {
                if (w->cx < 0) w->cx = 0;
                if (w->cy < 0) w->cy = 0;
                if (w->cx > w->width) w->cx = w->width;
                if (w->cy > w->height) w->cy = w->height;
            }
            if (w->cursor_cb) w->cursor_cb(w, w->cx, w->cy);
            break;
        case DM_EV_SCROLL:
            if (w->scroll_cb) w->scroll_cb(w, e->d1, e->d2);
            break;
        case DM_EV_FOCUS:
            if (w->focused != e->i1) {
                w->focused = e->i1;
                if (w->focus_cb) w->focus_cb(w, e->i1);
            }
            break;
        case DM_EV_RESIZE:
            // 실제 크기 반영은 서피스 재생성 시점에 이루어지고, 여기서는 콜백만 알림
            if (w->fbsize_cb) w->fbsize_cb(w, w->width, w->height);
            if (w->size_cb) w->size_cb(w, w->width, w->height);
            break;
        case DM_EV_CLOSE:
            w->should_close = 1;
            if (w->close_cb) w->close_cb(w);
            break;
        default:
            break;
    }
}

static void process_events(void) {
    GLFWwindow *w = g_main_window;
    if (w && w->is_main) {
        int old_w = w->width, old_h = w->height;
        // 화면 크기가 바뀌었는지 확인 (서피스는 렌더 스레드에서만 다시 만듦)
        pthread_mutex_lock(&g_display.lock);
        int gen = g_display.generation;
        int nw = g_display.width, nh = g_display.height;
        int has_window = g_display.window != NULL;
        pthread_mutex_unlock(&g_display.lock);
        if (has_window && gen != w->surface_generation && t_current == w) {
            refresh_main_surface(w);
        } else if (has_window && gen != w->surface_generation) {
            w->width = nw;
            w->height = nh;
        }
        if (w->width != old_w || w->height != old_h) {
            dm_event e = { .type = DM_EV_RESIZE };
            dispatch(w, &e);
        }
    }

    static dm_event batch[512];
    int n;
    do {
        n = dm_queue_drain(batch, 512);
        for (int i = 0; i < n; i++) {
            if (g_main_window) dispatch(g_main_window, &batch[i]);
        }
    } while (n == 512);
}

GLFWAPI void glfwPollEvents(void) { process_events(); }

GLFWAPI void glfwWaitEvents(void) {
    dm_queue_wait(0.1);   // 화면 변화도 확인할 수 있게 짧게 대기
    process_events();
}

GLFWAPI void glfwWaitEventsTimeout(double timeout) {
    if (timeout > 0) dm_queue_wait(timeout);
    process_events();
}

GLFWAPI void glfwPostEmptyEvent(void) { dm_queue_wake(); }

/* ------------------------------------------------------------------ */
/* 입력                                                                */
/* ------------------------------------------------------------------ */

GLFWAPI int glfwGetInputMode(GLFWwindow *w, int mode) {
    if (!w) return 0;
    switch (mode) {
        case GLFW_CURSOR: return w->cursor_mode;
        case GLFW_STICKY_KEYS: return w->sticky_keys;
        case GLFW_STICKY_MOUSE_BUTTONS: return w->sticky_mouse;
        case GLFW_LOCK_KEY_MODS: return w->lock_mods;
        case GLFW_RAW_MOUSE_MOTION: return w->raw_motion;
        default:
            dm_error(GLFW_INVALID_ENUM, "알 수 없는 입력 모드");
            return 0;
    }
}

GLFWAPI void glfwSetInputMode(GLFWwindow *w, int mode, int value) {
    if (!w) return;
    switch (mode) {
        case GLFW_CURSOR:
            w->cursor_mode = value;
            if (w->is_main) atomic_store(&g_cursor_grabbed, value == GLFW_CURSOR_DISABLED ? 1 : 0);
            break;
        case GLFW_STICKY_KEYS: w->sticky_keys = value; break;
        case GLFW_STICKY_MOUSE_BUTTONS: w->sticky_mouse = value; break;
        case GLFW_LOCK_KEY_MODS: w->lock_mods = value; break;
        case GLFW_RAW_MOUSE_MOTION: w->raw_motion = value; break;
        default: dm_error(GLFW_INVALID_ENUM, "알 수 없는 입력 모드"); break;
    }
}

GLFWAPI int glfwRawMouseMotionSupported(void) { return GLFW_TRUE; }

GLFWAPI const char *glfwGetKeyName(int key, int scancode) {
    (void) scancode;
    // 키 설정 화면에 표시되는 이름. 글자 키만 이름을 돌려주고 나머지는 마인크래프트가 직접 표시
    static char names[GLFW_KEY_LAST + 1][2];
    if ((key >= GLFW_KEY_A && key <= GLFW_KEY_Z)) {
        names[key][0] = (char) (key - GLFW_KEY_A + 'a');
        names[key][1] = 0;
        return names[key];
    }
    if ((key >= GLFW_KEY_0 && key <= GLFW_KEY_9) || key == GLFW_KEY_APOSTROPHE || key == GLFW_KEY_COMMA ||
        key == GLFW_KEY_MINUS || key == GLFW_KEY_PERIOD || key == GLFW_KEY_SLASH || key == GLFW_KEY_SEMICOLON ||
        key == GLFW_KEY_EQUAL || key == GLFW_KEY_LEFT_BRACKET || key == GLFW_KEY_BACKSLASH ||
        key == GLFW_KEY_RIGHT_BRACKET || key == GLFW_KEY_GRAVE_ACCENT) {
        names[key][0] = (char) key;
        names[key][1] = 0;
        return names[key];
    }
    return NULL;
}

GLFWAPI int glfwGetKeyScancode(int key) {
    // 스캔코드는 키 값을 그대로 사용 (UI 쪽도 같은 규칙으로 보냄)
    return key > 0 ? key : -1;
}

GLFWAPI int glfwGetKey(GLFWwindow *w, int key) {
    if (!w || key < 0 || key > GLFW_KEY_LAST) return GLFW_RELEASE;
    return w->keys[key];
}

GLFWAPI int glfwGetMouseButton(GLFWwindow *w, int button) {
    if (!w || button < 0 || button > GLFW_MOUSE_BUTTON_LAST) return GLFW_RELEASE;
    return w->buttons[button];
}

GLFWAPI void glfwGetCursorPos(GLFWwindow *w, double *x, double *y) {
    if (x) *x = w ? w->cx : 0;
    if (y) *y = w ? w->cy : 0;
}

GLFWAPI void glfwSetCursorPos(GLFWwindow *w, double x, double y) {
    if (!w) return;
    w->cx = x;
    w->cy = y;
}

GLFWAPI GLFWcursor *glfwCreateCursor(const GLFWimage *image, int xhot, int yhot) {
    (void) image; (void) xhot; (void) yhot;
    return calloc(1, sizeof(GLFWcursor));
}

GLFWAPI GLFWcursor *glfwCreateStandardCursor(int shape) {
    GLFWcursor *c = calloc(1, sizeof(GLFWcursor));
    c->shape = shape;
    return c;
}

GLFWAPI void glfwDestroyCursor(GLFWcursor *c) { free(c); }
GLFWAPI void glfwSetCursor(GLFWwindow *w, GLFWcursor *c) { (void) w; (void) c; }

/* 조이스틱 / 게임패드: 아직 지원하지 않음 (항상 연결 안 됨) */
GLFWAPI int glfwJoystickPresent(int jid) { (void) jid; return GLFW_FALSE; }
GLFWAPI const float *glfwGetJoystickAxes(int jid, int *count) { (void) jid; if (count) *count = 0; return NULL; }
GLFWAPI const unsigned char *glfwGetJoystickButtons(int jid, int *count) { (void) jid; if (count) *count = 0; return NULL; }
GLFWAPI const unsigned char *glfwGetJoystickHats(int jid, int *count) { (void) jid; if (count) *count = 0; return NULL; }
GLFWAPI const char *glfwGetJoystickName(int jid) { (void) jid; return NULL; }
GLFWAPI const char *glfwGetJoystickGUID(int jid) { (void) jid; return NULL; }
GLFWAPI void glfwSetJoystickUserPointer(int jid, void *p) { (void) jid; (void) p; }
GLFWAPI void *glfwGetJoystickUserPointer(int jid) { (void) jid; return NULL; }
GLFWAPI int glfwJoystickIsGamepad(int jid) { (void) jid; return GLFW_FALSE; }

GLFWAPI GLFWjoystickfun glfwSetJoystickCallback(GLFWjoystickfun cb) {
    GLFWjoystickfun old = g_joystick_cb;
    g_joystick_cb = cb;
    return old;
}

GLFWAPI int glfwUpdateGamepadMappings(const char *s) { (void) s; return GLFW_TRUE; }
GLFWAPI const char *glfwGetGamepadName(int jid) { (void) jid; return NULL; }
GLFWAPI int glfwGetGamepadState(int jid, GLFWgamepadstate *st) { (void) jid; (void) st; return GLFW_FALSE; }

/* 클립보드 */
GLFWAPI void glfwSetClipboardString(GLFWwindow *w, const char *s) {
    (void) w;
    pthread_mutex_lock(&g_clip_lock);
    free(g_clip_out);
    g_clip_out = s ? strdup(s) : NULL;
    // 게임 안에서 복사한 내용은 바로 다시 붙여넣을 수 있게 입력 쪽에도 반영
    free(g_clip_in);
    g_clip_in = s ? strdup(s) : NULL;
    pthread_mutex_unlock(&g_clip_lock);
}

GLFWAPI const char *glfwGetClipboardString(GLFWwindow *w) {
    (void) w;
    pthread_mutex_lock(&g_clip_lock);
    free(g_clip_returned);
    g_clip_returned = g_clip_in ? strdup(g_clip_in) : NULL;
    pthread_mutex_unlock(&g_clip_lock);
    return g_clip_returned;
}

/* 시간 */
GLFWAPI double glfwGetTime(void) { return now_seconds() - g_time_offset; }
GLFWAPI void glfwSetTime(double t) { g_time_offset = now_seconds() - t; }

GLFWAPI uint64_t glfwGetTimerValue(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t) ts.tv_sec * 1000000000ULL + (uint64_t) ts.tv_nsec;
}

GLFWAPI uint64_t glfwGetTimerFrequency(void) { return 1000000000ULL; }

/* ------------------------------------------------------------------ */
/* 컨텍스트                                                            */
/* ------------------------------------------------------------------ */

GLFWAPI void glfwMakeContextCurrent(GLFWwindow *w) {
    if (!w) {
        if (g_egl_display != EGL_NO_DISPLAY)
            eglMakeCurrent(g_egl_display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        t_current = NULL;
        return;
    }
    if (w->is_main) {
        t_current = w;   // refresh 가 현재 컨텍스트 여부를 알 수 있게 먼저 설정
        refresh_main_surface(w);
    }
    if (!eglMakeCurrent(g_egl_display, w->surface, w->surface, w->context)) {
        LOGE("eglMakeCurrent 실패: 0x%x", eglGetError());
        dm_error(GLFW_PLATFORM_ERROR, "컨텍스트를 활성화할 수 없습니다");
        return;
    }
    t_current = w;
    renderer_init_once();
    // 변환 라이브러리가 초기화 중에 컨텍스트를 풀었으면 다시 연결
    if (eglGetCurrentContext() != w->context)
        eglMakeCurrent(g_egl_display, w->surface, w->surface, w->context);
}

GLFWAPI GLFWwindow *glfwGetCurrentContext(void) { return t_current; }

GLFWAPI void glfwSwapBuffers(GLFWwindow *w) {
    if (!w) return;
    if (!w->is_main) return;
    if (g_renderer_pre_swap) g_renderer_pre_swap();
    if (!eglSwapBuffers(g_egl_display, w->surface)) {
        EGLint err = eglGetError();
        if (err == EGL_BAD_SURFACE || err == EGL_BAD_NATIVE_WINDOW || err == EGL_CONTEXT_LOST) {
            LOGW("eglSwapBuffers 실패(0x%x) - 서피스를 다시 만듭니다", err);
            pthread_mutex_lock(&g_display.lock);
            g_display.generation++;
            pthread_mutex_unlock(&g_display.lock);
        }
    }
    if (g_renderer_post_swap) g_renderer_post_swap();
    if (t_current == w) refresh_main_surface(w);
}

GLFWAPI void glfwSwapInterval(int interval) {
    if (g_egl_display != EGL_NO_DISPLAY) eglSwapInterval(g_egl_display, interval);
}

GLFWAPI int glfwExtensionSupported(const char *ext) {
    if (!ext || !t_current) return GLFW_FALSE;
    typedef const unsigned char *(*get_string_fn)(unsigned int);
    get_string_fn get_string = (get_string_fn) renderer_lookup("glGetString");
    if (!get_string) return GLFW_FALSE;
    const char *all = (const char *) get_string(0x1F03 /* GL_EXTENSIONS */);
    if (!all) return GLFW_FALSE;
    size_t len = strlen(ext);
    const char *p = all;
    while ((p = strstr(p, ext)) != NULL) {
        if ((p == all || p[-1] == ' ') && (p[len] == ' ' || p[len] == 0)) return GLFW_TRUE;
        p += len;
    }
    return GLFW_FALSE;
}

GLFWAPI GLFWglproc glfwGetProcAddress(const char *name) {
    return (GLFWglproc) renderer_lookup(name);
}

/* 불칸: 지원하지 않음 */
GLFWAPI int glfwVulkanSupported(void) { return GLFW_FALSE; }

GLFWAPI const char **glfwGetRequiredInstanceExtensions(uint32_t *count) {
    if (count) *count = 0;
    return NULL;
}

GLFWAPI GLFWvkproc glfwGetInstanceProcAddress(void *instance, const char *name) { (void) instance; (void) name; return NULL; }
GLFWAPI int glfwGetPhysicalDevicePresentationSupport(void *instance, void *device, uint32_t family) { (void) instance; (void) device; (void) family; return GLFW_FALSE; }
GLFWAPI int glfwCreateWindowSurface(void *instance, GLFWwindow *w, const void *alloc, void *surface) { (void) instance; (void) w; (void) alloc; (void) surface; return -7; }

/* EGL 직접 접근 (LWJGL GLFWNativeEGL) */
GLFWAPI EGLDisplay glfwGetEGLDisplay(void) { return g_egl_display; }
GLFWAPI EGLContext glfwGetEGLContext(GLFWwindow *w) { return w ? w->context : EGL_NO_CONTEXT; }
GLFWAPI EGLSurface glfwGetEGLSurface(GLFWwindow *w) { return w ? w->surface : EGL_NO_SURFACE; }
