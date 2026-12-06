// 표준 출력/오류를 로그 파일과 안드로이드 로그캣으로 보냄
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
#include "damoon.h"

static int g_log_fd = -1;
static int g_pipe[2];

static void *log_thread(void *arg) {
    (void) arg;
    char buf[4096];
    char line[8192];
    size_t line_len = 0;
    for (;;) {
        ssize_t n = read(g_pipe[0], buf, sizeof(buf));
        if (n <= 0) break;
        if (g_log_fd >= 0) write(g_log_fd, buf, (size_t) n);
        // 로그캣에는 한 줄씩
        for (ssize_t i = 0; i < n; i++) {
            char c = buf[i];
            if (c == '\n' || line_len == sizeof(line) - 1) {
                line[line_len] = 0;
                __android_log_write(ANDROID_LOG_INFO, "Minecraft", line);
                line_len = 0;
                if (c == '\n') continue;
            }
            line[line_len++] = c;
        }
    }
    return NULL;
}

HIDDEN int dm_redirect_stdio(const char *log_path) {
    g_log_fd = open(log_path, O_WRONLY | O_CREAT | O_TRUNC | O_APPEND, 0644);
    if (g_log_fd < 0) LOGE("로그 파일을 열 수 없습니다: %s", log_path);
    if (pipe(g_pipe) != 0) return 0;
    setvbuf(stdout, NULL, _IOLBF, 0);
    setvbuf(stderr, NULL, _IONBF, 0);
    dup2(g_pipe[1], STDOUT_FILENO);
    dup2(g_pipe[1], STDERR_FILENO);
    pthread_t t;
    pthread_create(&t, NULL, log_thread, NULL);
    pthread_detach(t);
    return 1;
}
