#!/usr/bin/env bash
# 봇 조종: [I=번호] bot.sh launch JAR | cmd "..." | status | shot NAME | rec NAME | rec-stop | kill | wait-title
# I 를 바꾸면 화면·소리·게임 폴더가 따로인 게임을 동시에 여러 개 돌릴 수 있음
HERE=$(cd "$(dirname "$0")" && pwd)
export BOT_HOME=${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}
I=${I:-1}; W=${W:-960}; H=${H:-540}; N=i$I
D=$BOT_HOME/inst/$N; O=$BOT_HOME/out; mkdir -p "$D/bot" "$O"
export DISPLAY=:$((98+I)) XDG_RUNTIME_DIR=$BOT_HOME/xdg; mkdir -p -m 700 "$XDG_RUNTIME_DIR"
export PULSE_SERVER=unix:$BOT_HOME/xdg/pulse.sock PULSE_SINK=game$I
case "$1" in
  launch)
    "$0" kill
    pgrep -f "Xvfb $DISPLAY " >/dev/null || (setsid nohup Xvfb $DISPLAY -screen 0 ${W}x${H}x24 +extension GLX +extension RANDR -noreset >/dev/null 2>&1 &)
    pactl info >/dev/null 2>&1 || { pulseaudio -n --daemonize=yes --exit-idle-time=-1 --load="module-native-protocol-unix socket=$BOT_HOME/xdg/pulse.sock auth-anonymous=1" >/dev/null 2>&1; sleep 1; }
    pactl list short sinks | grep -q "game$I" || pactl load-module module-null-sink sink_name=game$I >/dev/null
    rm -f "$D/bot/status.txt" "$D/bot/cmd.txt"; sleep 0.5
    LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.6 LP_NUM_THREADS=${LP:-2} setsid nohup node "$HERE/launch-bot.js" $N "$2" $W $H >"$O/$N.log" 2>&1 & ;;
  wait-title) for _ in $(seq 90); do grep -q 'screen=class_442' "$D/bot/status.txt" 2>/dev/null && { echo title; exit 0; }; sleep 1; done; echo timeout; tail -5 "$O/$N.log"; exit 1 ;;
  world) "$0" cmd "$2"; for _ in $(seq 120); do grep -q '^screen=-' "$D/bot/status.txt" && grep -q '^pos=' "$D/bot/status.txt" && { sleep 2; exit 0; }; sleep 0.5; done; echo '월드 안 열림'; exit 1 ;;
  kill) pkill -f "gameDir $D( |\$)" && sleep 2; true ;;
  cmd) shift; printf '%s\n' "$*" >>"$D/bot/cmd.txt" ;;
  status) cat "$D/bot/status.txt" ;;
  events) tail -n "${2:-20}" "$D/bot/events.log" ;;
  shot) ffmpeg -loglevel error -y -f x11grab -video_size ${W}x${H} -i $DISPLAY -frames:v 1 "$O/$2.png"; echo "$O/$2.png" ;;
  # 조각(fragment) mp4: 녹화 중 컴퓨터가 꺼져도 그때까지의 영상이 남음
  rec) setsid nohup ffmpeg -loglevel error -y -thread_queue_size 1024 -f x11grab -framerate ${FPS:-20} -video_size ${W}x${H} -i $DISPLAY -thread_queue_size 1024 -f pulse -i game$I.monitor \
         -c:v libx264 -preset veryfast -crf 28 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +frag_keyframe+empty_moov "$O/$2.mp4" >"$O/$2.reclog" 2>&1 & echo "$O/$2.mp4" ;;
  rec-stop) pkill -INT -f "$O/$2.mp4"; sleep 3; ls -la "$O/$2.mp4" ;;
esac
