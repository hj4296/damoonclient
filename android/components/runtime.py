#!/usr/bin/env python3
"""
자바 런타임 만들기 (자동 빌드 전용)

터묵스(안드로이드용 리눅스 꾸러미 저장소)의 openjdk 꾸러미와 그 의존 라이브러리를 받아
앱에 넣을 런타임 묶음(jreNN.tar.xz)으로 다시 묶습니다.

  묶음 구조:  jre/   자바 홈 (lib/server/libjvm.so 등)
              deps/  자바가 필요로 하는 터묵스 라이브러리 (파일 이름 = soname)

사용: python3 runtime.py --out <폴더> --majors 17 21
"""
import argparse
import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tarfile
import urllib.request

REPO = "https://packages.termux.dev/apt/termux-main/"
INDEX = REPO + "dists/stable/main/binary-aarch64/Packages"
PREFIX = "data/data/com.termux/files/usr"

# 앱 프로세스에 이미 있는 안드로이드 시스템 라이브러리 (deps 에 없어도 됨)
SYSTEM_LIBS = {
    "libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so", "libz.so", "libEGL.so",
    "libGLESv1_CM.so", "libGLESv2.so", "libGLESv3.so", "libOpenSLES.so", "libjnigraphics.so",
    "libmediandk.so", "libvulkan.so", "libnativewindow.so", "libaaudio.so", "libsync.so",
}

# 화면 창(X11)·소리 장치용 자바 라이브러리: 게임은 쓰지 않으며, 펄스오디오·X11 같은 큰 의존성을 끌어옴
UNUSED_JDK_LIBS = {"libawt_xawt.so", "libsplashscreen.so", "libjawt.so", "libjsound.so"}

# 게임 실행에 필요 없는 자바 홈 구성 요소 (용량 절약)
TRIM = ["jmods", "demo", "man", "include", "bin", "lib/src.zip", "lib/ct.sym", "lib/server/classes_nocoops.jsa"]


def log(*a):
    print(*a, flush=True)


def fetch(url: str) -> bytes:
    last = None
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "damoon-build"})
            with urllib.request.urlopen(req, timeout=180) as r:
                return r.read()
        except Exception as e:  # 잠깐 끊기면 다시 시도
            last = e
            log(f"  다시 시도 ({attempt + 1}): {url}: {e}")
    raise RuntimeError(f"받기 실패: {url}: {last}")


def parse_index(text: str) -> dict:
    pkgs = {}
    for stanza in text.split("\n\n"):
        d, key = {}, None
        for line in stanza.splitlines():
            if line.startswith((" ", "\t")) and key:
                d[key] += "\n" + line.strip()
            elif ":" in line:
                key, v = line.split(":", 1)
                d[key] = v.strip()
        if "Package" in d:
            pkgs[d["Package"]] = d
    return pkgs


def depends(d: dict) -> list:
    out = []
    for part in d.get("Depends", "").split(","):
        part = part.strip()
        if part:
            first = part.split("|")[0].strip()
            out.append(re.split(r"[\s(]", first)[0])
    return out


def resolve(pkgs: dict, root: str) -> list:
    seen, stack = [], [root]
    while stack:
        n = stack.pop()
        if n in seen:
            continue
        if n not in pkgs:
            log(f"  경고: 꾸러미 목록에 없음: {n}")
            continue
        seen.append(n)
        stack.extend(depends(pkgs[n]))
    return seen


def ar_members(data: bytes):
    """deb 파일(ar 형식)의 구성 파일들"""
    if not data.startswith(b"!<arch>\n"):
        raise ValueError("deb 형식이 아님")
    pos = 8
    while pos + 60 <= len(data):
        hdr = data[pos:pos + 60]
        name = hdr[:16].decode().strip().rstrip("/")
        size = int(hdr[48:58].decode().strip())
        body = data[pos + 60:pos + 60 + size]
        yield name, body
        pos += 60 + size + (size & 1)


def open_data_tar(name: str, body: bytes) -> tarfile.TarFile:
    if name.endswith(".zst"):
        raw = subprocess.run(["zstd", "-dc"], input=body, stdout=subprocess.PIPE, check=True).stdout
        return tarfile.open(fileobj=io.BytesIO(raw), mode="r:")
    return tarfile.open(fileobj=io.BytesIO(body), mode="r:*")


def extract_deb(data: bytes, stage: str) -> list:
    """deb 의 data.tar 를 stage 에 풀고, 풀린 파일 경로(stage 기준) 목록을 돌려줌.
    터묵스 절대 경로를 가리키는 심볼릭 링크는 stage 안을 가리키게 바꿈."""
    files = []
    for name, body in ar_members(data):
        if not name.startswith("data.tar"):
            continue
        with open_data_tar(name, body) as tf:
            for m in tf.getmembers():
                rel = os.path.normpath(m.name.lstrip("./").lstrip("/"))
                if rel.startswith("..") or rel == ".":
                    continue
                dest = os.path.join(stage, rel)
                if m.isdir():
                    os.makedirs(dest, exist_ok=True)
                    continue
                os.makedirs(os.path.dirname(dest), exist_ok=True)
                if os.path.lexists(dest):
                    os.remove(dest)
                if m.issym():
                    target = m.linkname
                    if target.startswith("/"):
                        target = os.path.join(stage, target.lstrip("/"))
                    os.symlink(target, dest)
                elif m.islnk():
                    src = os.path.join(stage, os.path.normpath(m.linkname.lstrip("./").lstrip("/")))
                    if os.path.exists(src):
                        shutil.copy2(src, dest)
                elif m.isfile():
                    with tf.extractfile(m) as f, open(dest, "wb") as out:
                        shutil.copyfileobj(f, out)
                    os.chmod(dest, m.mode & 0o755 | 0o644)
                else:
                    continue
                files.append(rel)
    return files


def elf_info(path: str):
    """(soname, [needed...]) — ELF 가 아니면 None"""
    with open(path, "rb") as f:
        if f.read(4) != b"\x7fELF":
            return None
    out = subprocess.run(["readelf", "-dW", path], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True).stdout
    soname = None
    needed = []
    for line in out.splitlines():
        m = re.search(r"\((SONAME|NEEDED)\)\s+.*\[(.+)\]", line)
        if m:
            if m.group(1) == "SONAME":
                soname = m.group(2)
            else:
                needed.append(m.group(2))
    return soname, needed


def build_runtime(major: int, pkgs: dict, work: str, out_dir: str, cacerts: str | None) -> dict | None:
    root = f"openjdk-{major}"
    if root not in pkgs:
        log(f"[자바 {major}] 터묵스에 {root} 꾸러미가 없어 건너뜀")
        return None
    names = resolve(pkgs, root)
    log(f"[자바 {major}] 꾸러미 {len(names)}개: {', '.join(names)}")

    work = os.path.abspath(work)
    stage = os.path.join(work, f"stage{major}")
    shutil.rmtree(stage, ignore_errors=True)
    os.makedirs(stage)
    owned = {}
    for n in names:
        d = pkgs[n]
        data = fetch(REPO + d["Filename"])
        want = d.get("SHA256")
        if want and hashlib.sha256(data).hexdigest() != want:
            raise RuntimeError(f"{n}: 체크섬 불일치")
        owned[n] = extract_deb(data, stage)
        log(f"  {n} {d.get('Version', '')} ({len(data) // 1024} KB, 파일 {len(owned[n])}개)")

    jvm_root = os.path.join(stage, PREFIX, "lib", "jvm")
    homes = [h for h in os.listdir(jvm_root) if os.path.isfile(os.path.join(jvm_root, h, "lib", "server", "libjvm.so"))] \
        if os.path.isdir(jvm_root) else []
    if not homes:
        raise RuntimeError(f"자바 {major}: libjvm.so 를 찾지 못함")
    java_home = os.path.join(jvm_root, sorted(homes)[0])

    name = f"jre{major}"
    dst = os.path.join(work, name)
    shutil.rmtree(dst, ignore_errors=True)
    jre = os.path.join(dst, "jre")
    deps = os.path.join(dst, "deps")
    shutil.copytree(java_home, jre, symlinks=False, ignore_dangling_symlinks=True)
    for t in TRIM:
        p = os.path.join(jre, t)
        if os.path.isdir(p):
            shutil.rmtree(p)
        elif os.path.exists(p):
            os.remove(p)
    if cacerts and os.path.isfile(cacerts):
        sec = os.path.join(jre, "lib", "security")
        os.makedirs(sec, exist_ok=True)
        dest = os.path.join(sec, "cacerts")
        if os.path.lexists(dest):
            os.remove(dest)
        shutil.copyfile(cacerts, dest)

    # 의존 라이브러리: 자바 꾸러미 외의 꾸러미가 가진 lib/*.so*
    os.makedirs(deps)
    provided = set()
    lib_prefix = PREFIX + "/lib/"
    for n in names:
        if n == root:
            continue
        for rel in owned[n]:
            if not rel.startswith(lib_prefix) or "/" in rel[len(lib_prefix):] or ".so" not in rel:
                continue
            real = os.path.realpath(os.path.join(stage, rel))
            if not os.path.isfile(real):
                continue
            info = elf_info(real)
            if info is None:
                continue
            soname = info[0] or os.path.basename(rel)
            if soname in provided:
                continue
            provided.add(soname)
            shutil.copyfile(real, os.path.join(deps, soname))
            os.chmod(os.path.join(deps, soname), 0o755)

    # 쓰지 않는 자바 라이브러리 제거
    for base, _, files in os.walk(jre):
        for f in files:
            if f in UNUSED_JDK_LIBS:
                os.remove(os.path.join(base, f))

    # 자바 라이브러리가 실제로 필요로 하는 의존 라이브러리만 남김 (NEEDED 를 따라감)
    dep_info = {f: elf_info(os.path.join(deps, f)) for f in os.listdir(deps)}
    queue = []
    for base, _, files in os.walk(jre):
        for f in files:
            if ".so" in f:
                info = elf_info(os.path.join(base, f))
                if info:
                    queue.extend(info[1])
    keep = set()
    while queue:
        n = queue.pop()
        if n in keep or n not in dep_info:
            continue
        keep.add(n)
        queue.extend(dep_info[n][1] if dep_info[n] else [])
    dropped = sorted(set(dep_info) - keep)
    for f in dropped:
        os.remove(os.path.join(deps, f))
    log(f"[자바 {major}] 의존 라이브러리 {len(keep)}개 사용: {', '.join(sorted(keep))}")
    log(f"  쓰지 않아 뺀 것 {len(dropped)}개")

    # 점검: 모든 라이브러리의 NEEDED 가 채워지는지
    # 묶기
    os.makedirs(out_dir, exist_ok=True)
    archive = os.path.join(out_dir, f"{name}.tar.xz")
    tar = subprocess.Popen(["tar", "--format=gnu", "--owner=0", "--group=0", "--numeric-owner", "--sort=name",
                            "-C", dst, "-cf", "-", "jre", "deps"], stdout=subprocess.PIPE)
    with open(archive, "wb") as out:
        subprocess.run(["xz", "-T0", "-9", "-c"], stdin=tar.stdout, stdout=out, check=True)
    if tar.wait() != 0:
        raise RuntimeError("tar 실패")
    log(f"[자바 {major}] {archive} ({os.path.getsize(archive) // (1024 * 1024)} MB)")
    shutil.rmtree(stage, ignore_errors=True)
    return {"name": name, "major": major, "file": f"{name}.tar.xz", "home": "jre", "libs": "deps",
            "version": pkgs[root].get("Version", "")}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True, help="assets/runtimes 로 들어갈 폴더")
    ap.add_argument("--work", default="runtime-work")
    ap.add_argument("--majors", nargs="+", type=int, default=[17, 21])
    ap.add_argument("--cacerts", default=os.path.join(os.environ.get("JAVA_HOME", ""), "lib", "security", "cacerts"))
    a = ap.parse_args()

    log("터묵스 꾸러미 목록 받는 중…")
    pkgs = parse_index(fetch(INDEX).decode("utf-8", "replace"))
    log(f"꾸러미 {len(pkgs)}개")
    os.makedirs(a.work, exist_ok=True)
    runtimes = []
    for m in a.majors:
        r = build_runtime(m, pkgs, a.work, a.out, a.cacerts)
        if r:
            runtimes.append(r)
    if not runtimes:
        log("만든 런타임이 없습니다")
        sys.exit(1)
    with open(os.path.join(a.out, "index.json"), "w") as f:
        json.dump({"runtimes": runtimes}, f, indent=2)
    log("완료: " + ", ".join(r["name"] for r in runtimes))


if __name__ == "__main__":
    main()
