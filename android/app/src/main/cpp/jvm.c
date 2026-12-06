// 자바 가상 머신(HotSpot) 실행
//
// 안드로이드 앱 프로세스 안에서 별도로 내려받은 자바 런타임의 libjvm.so 를 직접 불러
// JNI_CreateJavaVM 으로 마인크래프트를 실행합니다. (java 실행 파일을 쓰지 않음:
// 최신 안드로이드는 앱 데이터 폴더의 실행 파일 실행을 막기 때문)
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

/* 안드로이드 개발 도구의 jni.h 에는 1.6 까지만 정의되어 있음 */
#ifndef JNI_VERSION_1_8
#define JNI_VERSION_1_8 0x00010008
#endif
#include "damoon.h"

typedef jint (*create_vm_fn)(JavaVM **, void **, void *);

static char g_exit_file[1024];

HIDDEN void dm_write_exit_code(int code) {
    if (!g_exit_file[0]) return;
    int fd = open(g_exit_file, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) return;
    char buf[32];
    int n = snprintf(buf, sizeof(buf), "%d\n", code);
    write(fd, buf, (size_t) n);
    close(fd);
}

// System.exit() 가 불리면 여기로 옴: 종료 코드를 남기고 게임 프로세스를 끝냄
static void JNICALL exit_hook(jint code) {
    LOGI("게임 종료 (System.exit %d)", code);
    fflush(stdout);
    fflush(stderr);
    dm_write_exit_code(code);
    _exit(code);
}

static void JNICALL abort_hook(void) {
    LOGE("JVM abort");
    fflush(stdout);
    fflush(stderr);
    dm_write_exit_code(134);
    _exit(134);
}

static jint JNICALL vfprintf_hook(FILE *fp, const char *fmt, va_list args) {
    (void) fp;
    return vfprintf(stderr, fmt, args);
}

static int file_exists(const char *p) {
    struct stat st;
    return stat(p, &st) == 0;
}

static void *open_libjvm(const char *java_home) {
    // JDK 9 이상: lib/server, JDK 8: lib/<arch>/server
    const char *candidates[] = {
        "%s/lib/server/libjvm.so",
        "%s/lib/aarch64/server/libjvm.so",
        "%s/lib/amd64/server/libjvm.so",
        "%s/lib/client/libjvm.so",
        NULL
    };
    char path[1200];
    for (int i = 0; candidates[i]; i++) {
        snprintf(path, sizeof(path), candidates[i], java_home);
        if (!file_exists(path)) continue;
        void *h = dlopen(path, RTLD_NOW | RTLD_GLOBAL);
        if (h) {
            LOGI("libjvm 로드: %s", path);
            return h;
        }
        LOGE("libjvm 로드 실패(%s): %s", path, dlerror());
        fprintf(stderr, "[Damoon] libjvm 로드 실패: %s\n", dlerror());
    }
    return NULL;
}

static jobjectArray make_string_array(JNIEnv *env, int argc, char **argv) {
    jclass string_cls = (*env)->FindClass(env, "java/lang/String");
    jobjectArray arr = (*env)->NewObjectArray(env, argc, string_cls, NULL);
    for (int i = 0; i < argc; i++) {
        jstring s = (*env)->NewStringUTF(env, argv[i]);
        (*env)->SetObjectArrayElement(env, arr, i, s);
        (*env)->DeleteLocalRef(env, s);
    }
    return arr;
}

// 시스템 클래스 로더로 메인 클래스를 찾음 (JNI FindClass 는 점 대신 슬래시 표기를 씀)
static jclass load_main_class(JNIEnv *env, const char *name) {
    jclass cl_cls = (*env)->FindClass(env, "java/lang/ClassLoader");
    jmethodID get_scl = (*env)->GetStaticMethodID(env, cl_cls, "getSystemClassLoader", "()Ljava/lang/ClassLoader;");
    jobject scl = (*env)->CallStaticObjectMethod(env, cl_cls, get_scl);
    if ((*env)->ExceptionCheck(env)) return NULL;
    jmethodID load = (*env)->GetMethodID(env, cl_cls, "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;");
    jstring jname = (*env)->NewStringUTF(env, name);
    jclass cls = (jclass) (*env)->CallObjectMethod(env, scl, load, jname);
    (*env)->DeleteLocalRef(env, jname);
    return cls;
}

static void *jvm_thread(void *arg) {
    dm_launch *L = (dm_launch *) arg;
    int code = 1;

    if (L->work_dir && chdir(L->work_dir) != 0)
        fprintf(stderr, "[Damoon] 작업 폴더로 이동 실패: %s (%s)\n", L->work_dir, strerror(errno));

    void *jvm_lib = open_libjvm(L->java_home);
    if (!jvm_lib) {
        fprintf(stderr, "[Damoon] 자바 런타임을 찾을 수 없습니다: %s\n", L->java_home);
        dm_write_exit_code(201);
        _exit(201);
    }
    create_vm_fn create_vm = (create_vm_fn) dlsym(jvm_lib, "JNI_CreateJavaVM");
    if (!create_vm) {
        fprintf(stderr, "[Damoon] JNI_CreateJavaVM 없음\n");
        dm_write_exit_code(202);
        _exit(202);
    }

    int nopt = L->jvm_argc + 3;
    JavaVMOption *opts = calloc((size_t) nopt, sizeof(JavaVMOption));
    int o = 0;
    for (int i = 0; i < L->jvm_argc; i++) opts[o++].optionString = L->jvm_argv[i];
    opts[o].optionString = "exit";
    opts[o++].extraInfo = (void *) exit_hook;
    opts[o].optionString = "abort";
    opts[o++].extraInfo = (void *) abort_hook;
    opts[o].optionString = "vfprintf";
    opts[o++].extraInfo = (void *) vfprintf_hook;

    JavaVMInitArgs vm_args;
    vm_args.version = JNI_VERSION_1_8;
    vm_args.nOptions = o;
    vm_args.options = opts;
    vm_args.ignoreUnrecognized = JNI_TRUE;

    fprintf(stderr, "[Damoon] JVM 시작 (%s), 옵션 %d개, 메인 클래스 %s\n", L->java_home, L->jvm_argc, L->main_class);
    JavaVM *vm = NULL;
    JNIEnv *env = NULL;
    jint rc = create_vm(&vm, (void **) &env, &vm_args);
    if (rc != JNI_OK) {
        fprintf(stderr, "[Damoon] JVM 생성 실패: %d\n", rc);
        dm_write_exit_code(203);
        _exit(203);
    }

    jclass main_cls = load_main_class(env, L->main_class);
    if (!main_cls || (*env)->ExceptionCheck(env)) {
        fprintf(stderr, "[Damoon] 메인 클래스를 찾을 수 없습니다: %s\n", L->main_class);
        (*env)->ExceptionDescribe(env);
        code = 204;
        goto done;
    }
    jmethodID main_id = (*env)->GetStaticMethodID(env, main_cls, "main", "([Ljava/lang/String;)V");
    if (!main_id) {
        (*env)->ExceptionDescribe(env);
        code = 205;
        goto done;
    }
    jobjectArray jargs = make_string_array(env, L->game_argc, L->game_argv);
    (*env)->CallStaticVoidMethod(env, main_cls, main_id, jargs);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        code = 1;
    } else {
        code = 0;
    }

done:
    // 메인 메서드가 끝나도 다른(비데몬) 스레드가 남아 있으면 DestroyJavaVM 이 기다려 줌
    (*vm)->DestroyJavaVM(vm);
    fprintf(stderr, "[Damoon] 게임 종료 코드 %d\n", code);
    fflush(stderr);
    dm_write_exit_code(code);
    _exit(code);
    return NULL;
}

HIDDEN int dm_start_jvm_thread(dm_launch *launch) {
    if (launch->exit_file) {
        strncpy(g_exit_file, launch->exit_file, sizeof(g_exit_file) - 1);
        unlink(g_exit_file);
    }
    pthread_attr_t attr;
    pthread_attr_init(&attr);
    // 마인크래프트 메인(렌더) 스레드: 넉넉한 스택
    pthread_attr_setstacksize(&attr, 16 * 1024 * 1024);
    pthread_attr_setdetachstate(&attr, PTHREAD_CREATE_DETACHED);
    pthread_t t;
    int rc = pthread_create(&t, &attr, jvm_thread, launch);
    pthread_attr_destroy(&attr);
    if (rc != 0) {
        LOGE("게임 스레드 생성 실패: %d", rc);
        return 0;
    }
    pthread_setname_np(t, "Minecraft");
    return 1;
}
