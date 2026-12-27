#!/usr/bin/env bash
# 엔드 실전 시험: 저장해 둔 '엔드 도착 직후' 월드에서 끝까지. test-end.sh JAR 초 [추가 명령...]
cd "$(dirname "$0")"; J=$1; T=$2; shift 2; H=${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}; D=$H/inst/i${I:-1}
./bot.sh kill >/dev/null 2>&1; rm -rf "$D/saves/endt"; cp -r "$H/snap-end" "$D/saves/endt"; : > "$D/bot/debug.log"
./bot.sh launch "$J"; ./bot.sh wait-title; ./bot.sh world "load endt"; sleep 3; for c in "$@"; do ./bot.sh cmd "$c"; done; ./bot.sh cmd "start full"
for _ in $(seq "$T"); do sleep 1; tail -4 "$D/bot/events.log" | grep -q '죽었다\|클리어 완료\|잡기 완료\|엔딩\|크레딧' && break; done
./bot.sh events 22; ./bot.sh status | grep -a '^pos\|작업\|시간'; tail -25 "$D/bot/debug.log" | cut -c1-200
