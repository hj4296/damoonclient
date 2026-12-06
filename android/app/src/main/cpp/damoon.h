// Damoon 안드로이드 실행 엔진 공용 선언
#pragma once
#include <pthread.h>
#include <stdatomic.h>
#include <android/log.h>
#include <android/native_window.h>
#include <EGL/egl.h>
#include "glfw_api.h"

#define LOG_TAG "Damoon"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define HIDDEN __attribute__((visibility("hidden")))

/* ---------- 입력 이벤트 큐 (UI 스레드 → 게임 스레드) ---------- */

enum dm_event_type {
    DM_EV_KEY = 1,
    DM_EV_CHAR,
    DM_EV_MOUSE_BUTTON,
    DM_EV_CURSOR_POS,
    DM_EV_CURSOR_DELTA,
    DM_EV_SCROLL,
    DM_EV_FOCUS,
    DM_EV_RESIZE,
    DM_EV_CLOSE,
};

typedef struct dm_event {
    int type;
    int i1, i2, i3, i4;
    double d1, d2;
} dm_event;

HIDDEN void dm_queue_push(const dm_event *ev);
// 큐에 쌓인 이벤트를 out으로 옮기고 개수를 반환
HIDDEN int dm_queue_drain(dm_event *out, int max);
// 이벤트가 올 때까지 최대 timeout초 대기 (timeout < 0 이면 무한 대기)
HIDDEN void dm_queue_wait(double timeout);
HIDDEN void dm_queue_wake(void);

/* ---------- 화면(서피스) 상태 ---------- */

typedef struct dm_display_state {
    pthread_mutex_t lock;
    pthread_cond_t cond;
    ANativeWindow *window;     // UI가 넘겨준 현재 네이티브 창 (없으면 NULL)
    int generation;            // 서피스가 바뀔 때마다 증가
    int width, height;         // 렌더 버퍼 크기 (픽셀)
    int refresh_rate;
} dm_display_state;

extern HIDDEN dm_display_state g_display;

/* ---------- 렌더러 설정 ---------- */

typedef struct dm_renderer_config {
    char lib_path[1024];       // 데스크톱 OpenGL 변환 라이브러리 경로 (gl4es 등). 비어 있으면 시스템 GLES 직접 사용
    int gles_major;            // 만들 GLES 컨텍스트 버전 (2 또는 3)
} dm_renderer_config;

extern HIDDEN dm_renderer_config g_renderer;

/* ---------- 게임 → UI 로 알리는 상태 ---------- */

extern HIDDEN atomic_int g_cursor_grabbed;   // 1이면 마우스가 잠김(시점 조작 모드)
extern HIDDEN atomic_int g_game_window_ready;

HIDDEN void dm_clipboard_set_in(const char *text);
HIDDEN char *dm_clipboard_take_out(void);

/* ---------- 로그 / JVM ---------- */

HIDDEN int dm_redirect_stdio(const char *log_path);

typedef struct dm_launch {
    char *java_home;
    char *main_class;
    char *work_dir;
    char *exit_file;
    int jvm_argc;
    char **jvm_argv;
    int game_argc;
    char **game_argv;
} dm_launch;

HIDDEN int dm_start_jvm_thread(dm_launch *launch);
HIDDEN void dm_write_exit_code(int code);
