#!/usr/bin/env python3
"""
LWJGL 네이티브 라이브러리를 안드로이드(arm64)용으로 컴파일 (자동 빌드 전용)

LWJGL 공식 빌드는 안드로이드를 지원하지 않으므로, 생성기로 만든 C 코드와 원본 C 코드를
안드로이드 개발 도구의 컴파일러로 직접 컴파일합니다. 컴파일되지 않는 파일(다른 운영체제용,
X11 등 안드로이드에 없는 기능)은 건너뛰고 목록을 남깁니다.

사용: lwjgl_compile.py --lwjgl <소스 폴더> --module core --lib liblwjgl.so --cc <clang> --out <폴더>
                       [--include 폴더 ...] [--link 인자 ...] [--with-core-headers]
"""
import argparse
import concurrent.futures
import hashlib
import os
import re
import subprocess
import sys

SKIP_PARTS = {"windows", "win32", "macos", "macosx", "darwin", "ios", "freebsd", "openbsd", "jawt"}


def platform_ok(path: str) -> bool:
    parts = set(path.replace("\\", "/").split("/"))
    return not (parts & SKIP_PARTS)


def module_dirs(lwjgl: str, module: str):
    base = os.path.join(lwjgl, "modules", "lwjgl", module, "src")
    return [d for d in (os.path.join(base, "main", "c"), os.path.join(base, "generated", "c")) if os.path.isdir(d)]


def all_dirs(roots):
    out = []
    for r in roots:
        for base, dirs, _ in os.walk(r):
            dirs[:] = sorted(d for d in dirs if d not in SKIP_PARTS)
            out.append(base)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--lwjgl", required=True)
    ap.add_argument("--module", required=True)
    ap.add_argument("--lib", required=True)
    ap.add_argument("--cc", required=True)
    ap.add_argument("--nm", default="llvm-nm")
    ap.add_argument("--sysroot-libs", default="")
    ap.add_argument("--out", required=True)
    ap.add_argument("--work", default="lwjgl-obj")
    ap.add_argument("--include", action="append", default=[])
    ap.add_argument("--link", action="append", default=[])
    ap.add_argument("--define", action="append", default=[])
    a = ap.parse_args()

    roots = module_dirs(a.lwjgl, a.module)
    if not roots:
        print(f"[{a.lib}] 소스 폴더가 없습니다: {a.module}")
        sys.exit(1)
    sources = []
    for r in roots:
        for base, dirs, files in os.walk(r):
            dirs[:] = sorted(d for d in dirs if d not in SKIP_PARTS)
            for f in sorted(files):
                p = os.path.join(base, f)
                if f.endswith(".c") and platform_ok(os.path.relpath(p, r)):
                    sources.append(p)

    # 다른 파일이 #include "x.c" 로 품는 파일은 따로 컴파일하지 않음 (예: stb_vorbis.c)
    included = set()
    for r in roots:
        for base, _, files in os.walk(r):
            for f in files:
                if f.endswith((".c", ".h")):
                    with open(os.path.join(base, f), errors="replace") as fh:
                        included.update(re.findall(r'#\s*include\s+"(?:[^"]*/)?([^"/]+\.c)"', fh.read()))
    skipped_included = [p for p in sources if os.path.basename(p) in included]
    sources = [p for p in sources if os.path.basename(p) not in included]
    if skipped_included:
        print(f"[{a.lib}] 다른 파일에 포함되어 따로 컴파일하지 않음: {', '.join(os.path.basename(p) for p in skipped_included)}")

    core_roots = module_dirs(a.lwjgl, "core")
    includes = list(a.include) + all_dirs(roots) + ([d for d in all_dirs(core_roots)] if a.module != "core" else [])
    seen = set()
    inc_flags = []
    for d in includes:
        if d not in seen:
            seen.add(d)
            inc_flags.append("-I" + d)

    cflags = ["-c", "-std=gnu11", "-O2", "-fPIC", "-fvisibility=hidden", "-w", "-DNDEBUG", "-DLWJGL_LINUX", "-DLWJGL_arm64",
              "-Wno-error=implicit-function-declaration", "-Wno-error=int-conversion",
              "-Wno-error=incompatible-function-pointer-types"] + ["-D" + d for d in a.define]

    objdir = os.path.abspath(os.path.join(a.work, a.lib))
    os.makedirs(objdir, exist_ok=True)

    def compile_one(src):
        obj = os.path.join(objdir, hashlib.md5(src.encode()).hexdigest()[:12] + "_" + os.path.basename(src) + ".o")
        extra = []
        for _ in range(4):
            r = subprocess.run([a.cc] + cflags + extra + inc_flags + [src, "-o", obj], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            if r.returncode == 0:
                break
            # libffi 의 다른 CPU 전용 상수(FFI_UNIX64 등)는 이 CPU 에 없음 → 쓸 수 없는 값(-1)으로 채움
            missing = sorted(set(re.findall(r"undeclared identifier '(FFI_[A-Z0-9_]+)'", r.stdout)))
            if not missing:
                break
            extra += ["-D%s=-1" % m for m in missing]
        if extra:
            print(f"  {os.path.basename(src)}: 없는 상수 {len(extra)}개를 -1 로 채움")
        return src, obj, r.returncode, r.stdout

    ok, failed = [], []
    with concurrent.futures.ThreadPoolExecutor(max_workers=os.cpu_count() or 4) as ex:
        for src, obj, rc, out in ex.map(compile_one, sources):
            (ok if rc == 0 else failed).append((src, obj, out))

    print(f"[{a.lib}] 소스 {len(sources)}개 중 {len(ok)}개 컴파일, {len(failed)}개 건너뜀")
    for src, _, out in failed:
        print(f"  건너뜀: {os.path.relpath(src, a.lwjgl)}")
    for src, _, out in failed[:6]:
        err = [l for l in out.splitlines() if "error" in l][:3]
        for l in err:
            print("    " + l.replace(a.lwjgl + "/", "")[:240])
    if not ok:
        sys.exit(1)

    os.makedirs(a.out, exist_ok=True)
    lib = os.path.join(a.out, a.lib)
    link = [a.cc, "-shared", "-o", lib, "-Wl,-soname," + a.lib, "-Wl,-z,max-page-size=16384", "-Wl,--gc-sections"] \
        + [o for _, o, _ in ok] + a.link + ["-ldl", "-lm", "-llog"]
    r = subprocess.run(link, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if r.returncode != 0:
        print(r.stdout[-4000:])
        sys.exit(1)

    # 안드로이드 기본 라이브러리에 없는 외부 함수 점검
    if a.sysroot_libs:
        have = set()
        for name in ("libc.so", "libm.so", "libdl.so", "liblog.so"):
            p = os.path.join(a.sysroot_libs, name)
            if os.path.isfile(p):
                o = subprocess.run([a.nm, "-D", "--defined-only", p], stdout=subprocess.PIPE, text=True).stdout
                have.update(l.split()[-1].split("@")[0] for l in o.splitlines() if l.strip())
        o = subprocess.run([a.nm, "-D", "--undefined-only", lib], stdout=subprocess.PIPE, text=True).stdout
        und = sorted({l.split()[-1].split("@")[0] for l in o.splitlines() if l.strip()} - have)
        if und:
            print(f"  경고: 안드로이드에 없는 함수 {len(und)}개: {' '.join(und[:40])}")
    print(f"[{a.lib}] 완료 ({os.path.getsize(lib) // 1024} KB)")


if __name__ == "__main__":
    main()
