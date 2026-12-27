#!/usr/bin/env bash
# 침대 폭격 시험: test-bed.sh JAR WORLD 침대수 최대초
cd "$(dirname "$0")"; J=$1; L=$2; N=$3; T=$4
./bot.sh launch "$J"; ./bot.sh wait-title; ./bot.sh world "$L"; ./bot.sh cmd "setup s9"; sleep 1
for _ in $(seq "$N"); do ./bot.sh cmd "cmd give @s white_bed"; done
for c in "give @s cobblestone 128" "clear @s bucket" "give @s water_bucket" "fill ~3 ~-1 ~-1 ~5 ~-1 ~1 minecraft:end_portal"; do ./bot.sh cmd "cmd $c"; done; sleep 1; ./bot.sh cmd "start end"
for k in $(seq "$T"); do sleep 1; [ "$(awk -v t="$(date +%H:%M:%S -d "-$T sec")" '$1>t' "${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}/inst/i${I:-1}/bot/events.log" | grep -c "침대 폭발")" -ge "${BOOMS:-99}" ] && break
  # QUICK=1: 활로 깨는 부분은 건너뛰고 철창 없는 크리스탈을 지움
  [ -n "$QUICK" ] && [ "$k" = 9 ] && ./bot.sh cmd 'cmd execute as @e[type=end_crystal] at @s unless block ~2 ~1 ~ iron_bars unless block ~2 ~ ~ iron_bars run kill @s'
  
  ./bot.sh status | grep -q 'victory=true\|screen=class_4\(45\|46\)' && break; done
./bot.sh events 24 | grep -v ' cmd '; ./bot.sh status | grep -a '^pos\|작업\|체력\|screen'
