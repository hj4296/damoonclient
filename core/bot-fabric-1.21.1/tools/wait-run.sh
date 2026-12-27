#!/usr/bin/env bash
# wait-run.sh 최대초 [추가 정규식]: 시작 명령이 먹은 뒤 작업이 끝날(또는 정규식이 뜰) 때까지 기다리고 걸린 시간을 알려 줌
HERE=$(cd "$(dirname "$0")" && pwd); S=${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}/inst/i${I:-1}/bot/status.txt
s=$SECONDS; for _ in $(seq 20); do grep -q '^running=true' "$S" && break; sleep 0.5; done
while [ $((SECONDS-s)) -lt "$1" ]; do grep -qE "^running=false${2:+|$2}" "$S" && break; sleep 0.5; done
echo "[i${I:-1}] $((SECONDS-s))초"; "$HERE/bot.sh" events "${T:-10}" | grep -v '명령: cmd'; grep -a '^pos\|^inv\|작업' "$S"
