#!/usr/bin/env bash
# 실제 사용자처럼: 가상 화면(Xvfb)에서 다문 런처 코드로 마인크래프트·로더를 설치하고 빌드한 다문 코어를 넣어 실행.
# 다문 코어 시험 모드(-Ddamoon.smoke=true)가 첫 화면 → 다문 메뉴 → 새 월드 → HUD → 게임 안 메뉴를
# 저절로 지나가고, 로그의 "DAMOON-SMOKE <단계>" 줄을 볼 때마다 화면을 찍음. "DAMOON-SMOKE done" 이 없으면 실패.
# 사용법: ci-e2e.sh <로더> <마인크래프트 버전> <코어 jar> [망토 jar]
L=$1; V=$2; JAR=$3; CAPES=${4:-}
export DISPLAY=:99 LIBGL_ALWAYS_SOFTWARE=1 __GLX_VENDOR_LIBRARY_NAME=mesa MESA_GL_VERSION_OVERRIDE=4.6 GALLIUM_DRIVER=llvmpipe

# xrandr: 1.8.9~1.12.2(LWJGL 2)는 이 도구로 화면 크기를 읽어서, 없으면 창을 못 만듦
# EGL: 26.3 이상은 아래처럼 EGL 로 창을 띄움
sudo apt-get update -qq > /dev/null
sudo apt-get install -y -qq xvfb ffmpeg x11-xserver-utils libegl1 libegl-mesa0 libgl1-mesa-dri > /dev/null
Xvfb :99 -screen 0 1280x720x24 +extension GLX +extension RANDR +render -noreset &
sleep 2

# 1.11 전에는 언어 코드가 ko_KR
case "$V" in 1.8*|1.9*|1.10*) LANGV=ko_KR ;; *) LANGV=ko_kr ;; esac
export E2E_OPTIONS="onboardAccessibility:false\nlang:$LANGV\nskipMultiplayerWarning:true\ntutorialStep:none\npauseOnLostFocus:false\njoinedFirstServer:true\n"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Ddamoon.smoke=true"
# 26.3 이상은 SDL3 창이 sRGB 를 지원하는 GL 화면을 찾는데, 가상 화면(Xvfb)의 GLX 에는 그게 없어서 EGL 로 띄움 (시험 환경에서만 필요)
export SDL_VIDEO_FORCE_EGL=1
rm -f e2e-logfile.txt
timeout 900 node test/e2e-launch.js "$L" "$V" "$JAR" $CAPES > run.log 2>&1 &
PID=$!

shot() { sleep 2; ffmpeg -loglevel error -y -f x11grab -video_size 1280x720 -i :99 -frames:v 1 "$1.png"; echo "사진 $1"; }
LOG=""; seen=""; n=0
for _ in $(seq 1 900); do
  [ -z "$LOG" ] && [ -f e2e-logfile.txt ] && LOG=$(cat e2e-logfile.txt)
  for st in title menu world ingame-menu; do
    case " $seen " in *" $st "*) continue ;; esac
    if grep -aq "DAMOON-SMOKE $st" ${LOG:-/dev/null} run.log 2>/dev/null; then seen="$seen $st"; n=$((n + 1)); shot "$n-$st"; fi
  done
  grep -aq "DAMOON-SMOKE done\|DAMOON-SMOKE error" ${LOG:-/dev/null} run.log 2>/dev/null && break
  kill -0 $PID 2>/dev/null || break
  sleep 1
done
sleep 3; kill $PID 2>/dev/null
[ -n "$LOG" ] && cp "$LOG" game.log 2>/dev/null
CRASH=$(dirname "$(dirname "${LOG:-x/x/x}")")/crash-reports
[ -d "$CRASH" ] && cp -r "$CRASH" . 2>/dev/null

echo "단계: $(grep -ah 'DAMOON-SMOKE' game.log run.log 2>/dev/null | sed 's/.*DAMOON-SMOKE //;s/\]\].*//' | awk '!s[$0]++' | tr '\n' '|')"
if grep -aq "DAMOON-SMOKE done" game.log run.log 2>/dev/null && ! grep -aq "Mixin apply failed\|InvalidInjectionException\|InvalidMixinException" game.log run.log 2>/dev/null; then
  echo "성공: $L $V"
  exit 0
fi
echo "실패: $L $V"
grep -a "ERROR\|Exception\|Mixin apply failed\|Caused by" game.log run.log 2>/dev/null | grep -v "^\s*at " | head -30
tail -40 run.log
exit 1
