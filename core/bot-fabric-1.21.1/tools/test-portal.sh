#!/usr/bin/env bash
# 양동이 포털 시험: test-portal.sh JAR 원본월드폴더 초
cd "$(dirname "$0")"; J=$1; SRC=$2; T=$3; H=${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}; N=pt
./bot.sh kill >/dev/null 2>&1; rm -rf "$H/inst/i${I:-1}/saves/$N"; cp -r "$SRC" "$H/inst/i${I:-1}/saves/$N"
./bot.sh launch "$J"; ./bot.sh wait-title; ./bot.sh world "load $N"; sleep 4; ./bot.sh cmd "start lavaportal"
for _ in $(seq "$T"); do sleep 1; tail -3 "$H/inst/i${I:-1}/bot/events.log" | grep -q '양동이 포털 \(실패\|완료\)' && break; done
./bot.sh events 12; ./bot.sh status | grep -a '^pos\|작업\|시간'; tail -12 "$H/inst/i${I:-1}/bot/debug.log" | cut -c1-170
