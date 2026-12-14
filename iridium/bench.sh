#!/usr/bin/env bash
# Iridium 성능 비교: 같은 월드·같은 장면을 여러 모드 조합으로 재서 iridium-bench-all.txt 에 모읍니다.
# 사용법: bash iridium/bench.sh [조합...]
#   조합: vanilla iridium sodium sodiumpack iridium+sodium (기본: 모두)
#   BENCH_NOOP=1 이면 그래픽 카드 몫을 0으로 (Mesa GALLIUM_NOOP: 그리기 명령을 버림 → 게임 쪽 CPU 비용만 잼, 아주 빠른 그래픽 카드 가정)
#     이때 드라이버의 일 처리 스레드는 끔(GALLIUM_THREAD=0): 이 드라이버는 그 스레드로 버퍼를 다시 쓰면 가끔 멈춰서(바닐라 손 그리기에서도 생김) 모든 조합을 같게 끔
#   BENCH_ARGS 로 벤치마크 설정 추가 (예: "-Diridium.bench.sec=5 -Diridium.bench.noentities=true")
# 실제 게임(runClient)을 그대로 켜서 잽니다. 화면이 필요합니다 (리눅스는 Xvfb :99, 소프트웨어 렌더링 llvmpipe).
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
PROJ="$HERE/fabric-1.21.11"
GRADLE="${GRADLE:-gradle}"
LOADER="${LOADER:-0.20.1}"
FAPI="${FAPI:-0.141.7+1.21.11}"
MODS_DIR="${MODS_DIR:-$HERE/.bench-mods}"
WORLD="${WORLD:-$HERE/.bench-world}"
OUT="${OUT:-$HERE/iridium-bench-all.txt}"
# 다문 런처가 "최적화"로 같이 설치하는 Fabric 모드 (Dynamic FPS는 창 포커스에 따라 FPS를 낮춰서 측정에서 뺌, Krypton은 네트워크용)
PACK="sodium lithium entityculling immediatelyfast ferrite-core modernfix moreculling"
GBASE=(-Ploader_version="$LOADER" -Pfabric_version="$FAPI" --no-daemon -q)

export DISPLAY="${DISPLAY:-:99}" LIBGL_ALWAYS_SOFTWARE=1 __GLX_VENDOR_LIBRARY_NAME=mesa MESA_GL_VERSION_OVERRIDE=4.6 GALLIUM_DRIVER=llvmpipe
if [ "${BENCH_NOOP:-0}" = 1 ]; then MODE=noop; else MODE=llvmpipe; fi

fetch() { # fetch <폴더> <모드...>
  local d="$1"; shift
  if [ ! -d "$d" ] || [ -z "$(ls "$d" 2>/dev/null)" ]; then bash "$HERE/ci-compat-mods.sh" 1.21.11 "$d" "$@"; fi
}

# 1) 벤치마크 월드 (처음 한 번만 만듦)
if [ ! -d "$WORLD/region" ]; then
  echo "=== 벤치마크 월드 만들기 ==="
  (cd "$PROJ" && timeout 3600 "$GRADLE" runClientGameTest "${GBASE[@]}" "-Pgame_args=-Diridium.benchgen=$WORLD" > "$HERE/.bench-worldgen.log" 2>&1)
  [ -d "$WORLD/region" ] || { echo "월드를 만들지 못했어요 (.bench-worldgen.log 확인)"; exit 1; }
fi

run() { # run <이름> <iridium 켬 true/false> <추가 모드 폴더 또는 빈칸>
  local name="$1" on="$2" extra="$3" args
  args="-Diridium.bench=$name-$MODE ${BENCH_ARGS:-}"
  [ "$on" = true ] || args="$args -Diridium.off=true"
  # BENCH_JFR=1 이면 측정하는 동안만 자바 프로파일(JFR)도 기록 (.bench-<이름>-<장면>.jfr)
  [ "${BENCH_JFR:-0}" = 1 ] && args="$args -Diridium.bench.jfr=$HERE/.bench-$name-$MODE"
  local gargs=("${GBASE[@]}" "-Pgame_args=$args" "-Pclient_args=--quickPlaySingleplayer iridium-bench")
  [ -n "$extra" ] && gargs+=(-Pextra_mods="$extra")
  echo "=== $name ($MODE) ==="
  # 매번 같은 상태에서 시작: 월드 새로 복사, 설정 파일 지움
  local R="$PROJ/run"
  rm -rf "$R/saves/iridium-bench" "$R/options.txt" "$R/config" "$R/iridium-bench.txt"
  mkdir -p "$R/saves" && cp -r "$WORLD" "$R/saves/iridium-bench"
  # 첫 실행 안내 화면(접근성)이 뜨면 월드에 들어가지 않으니 꺼 둠
  printf 'onboardAccessibility:false\ntutorialStep:none\njoinedFirstServer:true\n' > "$R/options.txt"
  if [ "$MODE" = noop ]; then export GALLIUM_NOOP=1 GALLIUM_THREAD=0; else unset GALLIUM_NOOP GALLIUM_THREAD; fi
  (cd "$PROJ" && timeout 1800 "$GRADLE" runClient "${gargs[@]}" > "$HERE/.bench-$name-$MODE.log" 2>&1)
  echo "(종료 코드 $?)"
  unset GALLIUM_NOOP GALLIUM_THREAD
  cat "$R/iridium-bench.txt" 2>/dev/null | tee -a "$OUT"
}

CONFIGS=("$@"); [ ${#CONFIGS[@]} -eq 0 ] && CONFIGS=(vanilla iridium sodium sodiumpack iridium+sodium)
for c in "${CONFIGS[@]}"; do
  case "$c" in
    vanilla) run vanilla false "" ;;
    iridium) run iridium true "" ;;
    sodium) fetch "$MODS_DIR/sodium" sodium; run sodium false "$MODS_DIR/sodium" ;;
    sodiumpack) fetch "$MODS_DIR/pack" $PACK; run sodiumpack false "$MODS_DIR/pack" ;;
    iridium+sodium) fetch "$MODS_DIR/sodium" sodium; run iridium+sodium true "$MODS_DIR/sodium" ;;
    *) echo "모르는 조합: $c" ;;
  esac
done
