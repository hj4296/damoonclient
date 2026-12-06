#!/usr/bin/env bash
# 게임 실행용 네이티브 부품을 안드로이드(arm64)용으로 빌드 (자동 빌드 전용)
#
#   liblwjgl.so, liblwjgl_opengl.so, liblwjgl_stb.so, liblwjgl_tinyfd.so  ← LWJGL 3.3.3 (+ libffi)
#   libfreetype.so  ← FreeType (1.21 이상 글꼴)
#   libopenal.so    ← OpenAL Soft (소리)
#   libgl4es.so     ← GL4ES (데스크톱 OpenGL → 안드로이드 GLES 변환, 1.13 ~ 1.16)
#   libmobileglues.so ← MobileGlues (OpenGL 3.2 이상 → GLES 3, 1.17 이상, 시험)
#
# 부품마다 '조리법 버전'을 stamps 폴더에 남겨, 버전이 같고 결과 파일이 있으면 다시 빌드하지 않습니다.
#
# 사용: natives.sh <결과 폴더(jniLibs/arm64-v8a)> [부품 이름 ...]
# 한 부품이 실패해도 나머지는 계속 빌드하고, 끝에 실패 목록을 보여 줍니다.
set -uo pipefail

OUT=$(mkdir -p "$1" && cd "$1" && pwd)
shift
ONLY=("$@")
HERE=$(cd "$(dirname "$0")" && pwd)
W=${WORK:-$PWD/natives-work}
mkdir -p "$W"

LWJGL_VERSION=3.3.3
LIBFFI_VERSION=3.4.6
FREETYPE_VERSION=2.13.3
OPENAL_VERSION=1.24.3
GL4ES_REF=${GL4ES_REF:-master}
MOBILEGLUES_REF=${MOBILEGLUES_REF:-main}
API=26
ABI=arm64-v8a

SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/usr/local/lib/android/sdk}}
NDK=""
for c in "$SDK/ndk/27.3.13750724" "${ANDROID_NDK_LATEST_HOME:-}" "${ANDROID_NDK_HOME:-}"; do
  if [ -n "$c" ] && [ -d "$c/toolchains/llvm" ]; then NDK=$c; break; fi
done
[ -n "$NDK" ] || { echo "안드로이드 개발 도구(NDK)를 찾지 못했습니다"; exit 1; }
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64
CC=$TC/bin/aarch64-linux-android$API-clang
CXX=$TC/bin/aarch64-linux-android$API-clang++
SYSLIBS=$TC/sysroot/usr/lib/aarch64-linux-android/$API
CMAKE_ANDROID=(-DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=$ABI
  -DANDROID_PLATFORM=android-$API -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release
  -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384")
JOBS=$(nproc)
echo "개발 도구: $NDK"
command -v ant > /dev/null || { sudo apt-get install -y -q ant > /dev/null; }

want() {
  [ ${#ONLY[@]} -eq 0 ] && return 0
  local x; for x in "${ONLY[@]}"; do [ "$x" = "$1" ] && return 0; done
  return 1
}

fetch() { # 주소들 중 받아지는 것 하나 → 파일
  local dest=$1; shift
  [ -s "$dest" ] && return 0
  local u
  for u in "$@"; do
    if curl -fL --retry 3 --retry-delay 5 -o "$dest.part" "$u"; then mv "$dest.part" "$dest"; return 0; fi
  done
  echo "받기 실패: $*"; return 1
}

STAMPS=${STAMPS:-$OUT/../../stamps}
STAMPS=$(mkdir -p "$STAMPS" && cd "$STAMPS" && pwd)
FAILED=()
run() { # 이름 조리법버전 함수 결과파일...
  local name=$1 recipe=$2 fn=$3; shift 3
  want "$name" || return 0
  local f have=1
  for f in "$@"; do [ -s "$OUT/$f" ] || have=0; done
  if [ $have -eq 1 ] && [ "$(cat "$STAMPS/$name" 2>/dev/null)" = "$recipe" ]; then
    echo "[$name] 이미 있음 ($recipe)"
    return 0
  fi
  echo "::group::$name ($recipe)"
  local t0=$SECONDS
  # if 조건 안에서는 set -e 가 꺼지므로 따로 실행하고 결과만 확인
  ( set -e; "$fn" )
  local rc=$?
  for f in "$@"; do [ -s "$OUT/$f" ] || rc=1; done
  if [ $rc -eq 0 ]; then
    echo "$recipe" > "$STAMPS/$name"
    echo "[$name] 성공 ($((SECONDS - t0))초)"
  else
    rm -f "$STAMPS/$name"
    # 실패하면 예전 결과도 지움 (깨진 파일이 앱에 들어가지 않게)
    for f in "$@"; do rm -f "$OUT/$f"; done
    echo "[$name] 실패"
    FAILED+=("$name")
  fi
  echo "::endgroup::"
}

strip_copy() { # 라이브러리를 결과 폴더로 (디버그 정보 제거)
  "$TC/bin/llvm-strip" --strip-unneeded -o "$OUT/$2" "$1"
  ls -l "$OUT/$2"
}

# ---------------- libffi (LWJGL 이 콜백에 사용, 정적 라이브러리) ----------------
build_libffi() {
  [ -f "$W/ffi/lib/libffi.a" ] && return 0
  cd "$W"
  fetch libffi.tar.gz "https://github.com/libffi/libffi/releases/download/v$LIBFFI_VERSION/libffi-$LIBFFI_VERSION.tar.gz"
  rm -rf "libffi-$LIBFFI_VERSION" && tar xf libffi.tar.gz && cd "libffi-$LIBFFI_VERSION"
  ./configure --host=aarch64-linux-android --prefix="$W/ffi" --disable-shared --enable-static --with-pic \
    --disable-docs --disable-multi-os-directory CC="$CC" AR="$TC/bin/llvm-ar" RANLIB="$TC/bin/llvm-ranlib" \
    CFLAGS="-O2 -fPIC" > configure.log 2>&1 || { tail -40 configure.log; return 1; }
  make -j"$JOBS" > make.log 2>&1 || { tail -40 make.log; return 1; }
  make install > /dev/null
  ls -l "$W/ffi/lib/libffi.a"
}

# ---------------- LWJGL ----------------
lwjgl_source() {
  local src="$W/lwjgl3"
  if [ ! -f "$src/.generated" ]; then
    rm -rf "$src"
    git clone -q --depth 1 --branch "$LWJGL_VERSION" https://github.com/LWJGL/lwjgl3.git "$src"
    cd "$src"
    # 바인딩 생성기 실행 → modules/lwjgl/*/src/generated/c
    ant -q compile-templates generate > "$W/lwjgl-generate.log" 2>&1 || { tail -60 "$W/lwjgl-generate.log"; return 1; }
    touch .generated
  fi
}

lwjgl_lib() { # 모듈 라이브러리이름 [추가 인자...]
  local module=$1 lib=$2; shift 2
  python3 "$HERE/lwjgl_compile.py" --lwjgl "$W/lwjgl3" --module "$module" --lib "$lib" --cc "$CC" \
    --nm "$TC/bin/llvm-nm" --sysroot-libs "$SYSLIBS" --out "$W/lwjgl-out" --work "$W/lwjgl-obj" "$@"
  strip_copy "$W/lwjgl-out/$lib" "$lib"
}

build_lwjgl() {
  build_libffi
  lwjgl_source
  lwjgl_lib core liblwjgl.so --include "$W/ffi/include" --link "$W/ffi/lib/libffi.a"
  lwjgl_lib opengl liblwjgl_opengl.so
  lwjgl_lib stb liblwjgl_stb.so
  # 파일 대화 상자(선택): 실패해도 게임은 실행됨
  lwjgl_lib tinyfd liblwjgl_tinyfd.so || echo "tinyfd 는 건너뜀"
}

# ---------------- FreeType ----------------
build_freetype() {
  cd "$W"
  fetch freetype.tar.xz \
    "https://download.savannah.gnu.org/releases/freetype/freetype-$FREETYPE_VERSION.tar.xz" \
    "https://downloads.sourceforge.net/project/freetype/freetype2/$FREETYPE_VERSION/freetype-$FREETYPE_VERSION.tar.xz"
  rm -rf "freetype-$FREETYPE_VERSION" ft-build && tar xf freetype.tar.xz
  cmake -S "freetype-$FREETYPE_VERSION" -B ft-build "${CMAKE_ANDROID[@]}" -DBUILD_SHARED_LIBS=ON \
    -DFT_DISABLE_ZLIB=ON -DFT_DISABLE_BZIP2=ON -DFT_DISABLE_PNG=ON -DFT_DISABLE_HARFBUZZ=ON -DFT_DISABLE_BROTLI=ON \
    > ft-cmake.log 2>&1 || { tail -40 ft-cmake.log; return 1; }
  cmake --build ft-build -j"$JOBS" > ft-build.log 2>&1 || { tail -40 ft-build.log; return 1; }
  strip_copy "$(find ft-build -maxdepth 1 -name 'libfreetype.so*' -type f | head -1)" libfreetype.so
}

# ---------------- OpenAL Soft ----------------
build_openal() {
  cd "$W"
  fetch openal.tar.gz "https://github.com/kcat/openal-soft/archive/refs/tags/$OPENAL_VERSION.tar.gz"
  rm -rf "openal-soft-$OPENAL_VERSION" al-build && tar xf openal.tar.gz
  cmake -S "openal-soft-$OPENAL_VERSION" -B al-build "${CMAKE_ANDROID[@]}" \
    -DALSOFT_UTILS=OFF -DALSOFT_EXAMPLES=OFF -DALSOFT_TESTS=OFF -DALSOFT_INSTALL=OFF \
    -DALSOFT_BACKEND_OPENSL=ON -DALSOFT_REQUIRE_OPENSL=ON -DALSOFT_EMBED_HRTF_DATA=ON \
    > al-cmake.log 2>&1 || { tail -60 al-cmake.log; return 1; }
  cmake --build al-build -j"$JOBS" > al-build.log 2>&1 || { tail -40 al-build.log; return 1; }
  strip_copy "$(find al-build -maxdepth 1 -name 'libopenal.so*' -type f | head -1)" libopenal.so
}

# ---------------- GL4ES ----------------
build_gl4es() {
  cd "$W"
  rm -rf gl4es
  git clone -q --depth 1 --branch "$GL4ES_REF" https://github.com/ptitSeb/gl4es.git gl4es
  cd gl4es
  echo "GL4ES 버전: $(git log -1 --format='%h %cs')"
  local so="" n
  # 안드로이드는 librt·libpthread 기능이 기본 라이브러리(libc)에 들어 있음 → 빈 대체 라이브러리로 링크만 통과
  mkdir -p "$W/stubs"
  for l in rt pthread; do [ -f "$W/stubs/lib$l.a" ] || "$TC/bin/llvm-ar" rc "$W/stubs/lib$l.a"; done
  # 1) CMake 로 공유 라이브러리 빌드 (gl 함수를 그대로 내보냄)
  if cmake -S . -B build "${CMAKE_ANDROID[@]}" -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384 -L$W/stubs" -DNOX11=ON -DNOEGL=OFF -DSTATICLIB=OFF -DGBM=OFF -DDEFAULT_ES=2 \
       -DUSE_CLOCK=ON -DUSE_ANDROID_LOG=ON > cmake.log 2>&1 \
     && cmake --build build -j"$JOBS" > build.log 2>&1; then
    so=$(find build lib -name 'libGL.so*' -type f 2>/dev/null | head -1 || true)
  else
    echo "CMake 빌드 실패:"; grep -E "error|Error" cmake.log build.log 2>/dev/null | head -20 || true
  fi
  n=0
  [ -n "$so" ] && n=$("$TC/bin/llvm-nm" -D --defined-only "$so" | grep -cE ' T gl[A-Z]' || true)
  echo "CMake 결과: ${so:-없음} (gl 함수 $n개)"
  # 2) 안 되면 ndk-build
  if [ "${n:-0}" -lt 100 ] && [ -f Android.mk ]; then
    so=""
    "$NDK/ndk-build" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=./Android.mk APP_ABI=$ABI APP_PLATFORM=android-$API \
      APP_LDFLAGS="-Wl,-z,max-page-size=16384" -j"$JOBS" > ndk-build.log 2>&1 || { tail -40 ndk-build.log; return 1; }
    so=$(find libs obj -name '*.so' -type f 2>/dev/null | head -1 || true)
    [ -n "$so" ] && n=$("$TC/bin/llvm-nm" -D --defined-only "$so" | grep -cE ' T gl[A-Z]' || true)
    echo "ndk-build 결과: ${so:-없음} (gl 함수 ${n:-0}개)"
  fi
  [ -n "$so" ] && [ "${n:-0}" -ge 100 ] || { echo "gl 함수를 내보내는 결과 파일이 없음"; return 1; }
  strip_copy "$so" libgl4es.so
  "$TC/bin/llvm-nm" -D --defined-only "$OUT/libgl4es.so" | grep -E ' (initialize_gl4es|set_getprocaddress|set_getmainfbsize|gl4es_pre_swap|gl4es_post_swap|gl4es_GetProcAddress|glXGetProcAddress.*)$' || true
}


# ---------------- MobileGlues (1.17 이상: OpenGL 3.2 이상을 GLES 3 으로) ----------------
build_mobileglues() {
  cd "$W"
  rm -rf mg
  git clone -q --depth 1 --branch "$MOBILEGLUES_REF" --recurse-submodules --shallow-submodules https://github.com/MobileGL-Dev/MobileGlues.git mg
  cd mg
  echo "MobileGlues 버전: $(git log -1 --format='%h %cs')"
  local cm dir
  echo "빌드 설정 파일들:"; find . -name CMakeLists.txt -not -path './build/*' | head -20
  cm=""
  for c in ./MobileGlues-cpp/CMakeLists.txt ./CMakeLists.txt ./MobileGlues/src/main/cpp/CMakeLists.txt; do
    [ -f "$c" ] && { cm=$c; break; }
  done
  [ -n "$cm" ] || cm=$(grep -rliE --include=CMakeLists.txt 'add_library\(\s*mobileglues' . | head -1 || true)
  if [ -z "$cm" ]; then
    echo "빌드 설정(CMakeLists.txt)을 찾지 못함:"; find . -maxdepth 6 -name CMakeLists.txt | head -20
    return 1
  fi
  dir=$(dirname "$cm")
  echo "빌드 설정: $cm"
  cmake -S "$dir" -B build "${CMAKE_ANDROID[@]}" > cmake.log 2>&1 || { tail -40 cmake.log; return 1; }
  cmake --build build -j"$JOBS" > build.log 2>&1 || { grep -E "error" build.log | head -30; tail -15 build.log; return 1; }
  local so
  so=$(find build -iname 'libmobileglues.so' -type f | head -1 || true)
  if [ -z "$so" ]; then echo "만들어진 라이브러리:"; find build -name '*.so' -type f | head; fi
  [ -n "$so" ] || { echo "결과 파일 없음"; return 1; }
  strip_copy "$so" libmobileglues.so
  "$TC/bin/llvm-nm" -D --defined-only "$OUT/libmobileglues.so" | grep -cE ' T gl[A-Z]' | sed 's/^/  내보낸 gl 함수: /' || true
  "$TC/bin/llvm-nm" -D --defined-only "$OUT/libmobileglues.so" | grep -E ' T (glXGetProcAddress.*|eglGetProcAddress|proc_init|init.*)$' || true
}

run lwjgl "lwjgl-$LWJGL_VERSION-ffi-$LIBFFI_VERSION-r3" build_lwjgl liblwjgl.so liblwjgl_opengl.so liblwjgl_stb.so
run freetype "freetype-$FREETYPE_VERSION-r1" build_freetype libfreetype.so
run openal "openal-$OPENAL_VERSION-r1" build_openal libopenal.so
run gl4es "gl4es-$GL4ES_REF-r5" build_gl4es libgl4es.so
run mobileglues "mobileglues-$MOBILEGLUES_REF-r3" build_mobileglues libmobileglues.so

echo "결과: $OUT"
ls -l "$OUT"
if [ ${#FAILED[@]} -gt 0 ]; then
  echo "실패한 부품: ${FAILED[*]}"
  exit 1
fi
