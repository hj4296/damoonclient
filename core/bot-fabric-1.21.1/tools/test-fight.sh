#!/usr/bin/env bash
# 근접전 시험: test-fight.sh JAR WORLD  — 철 장비로 여러 조합과 싸워 걸린 시간·남은 체력을 잼
cd "$(dirname "$0")"; S=${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}/inst/i${I:-1}/bot/status.txt
[ -n "$1" ] && { ./bot.sh launch "$1"; ./bot.sh wait-title; ./bot.sh world "$2"; }
for c in "gamerule doMobSpawning false" "time set 18000" "gamerule doDaylightCycle false" "gamerule keepInventory true"; do ./bot.sh cmd "cmd $c"; done
hp() { grep -aoE 'hp=[0-9.]+' "$S" | head -1 | cut -c4-; }
round() { # 이름, 소환 목록
  ./bot.sh cmd "stop"; ./bot.sh cmd "cmd kill @e[type=!player]"; ./bot.sh cmd "setup s6"; ./bot.sh cmd "cmd time set 18000"; ./bot.sh cmd "cmd effect give @s instant_health 1 10"; sleep 1.2
  local d0; d0=$(grep -ao '죽음 [0-9]*' "$S" | grep -o '[0-9]*'); ./bot.sh cmd "start idle"; k=0
  for m in $2; do k=$((k+1)); case $((k%4)) in 0) o="~4 ~1 ~";; 1) o="~-4 ~1 ~";; 2) o="~ ~1 ~4";; 3) o="~ ~1 ~-4";; esac
    case $m in zombie|husk) n="{IsBaby:0b}";; *) n="{}";; esac; ./bot.sh cmd "cmd summon $m $o $n"; done
  for _ in 1 2 3 4 5 6 7 8; do sleep 0.25; grep -aqE "^near=.*(zombie|skeleton|spider|creeper|husk)" "$S" && break; done; min=20; for t in $(seq 50); do sleep 0.5; h=$(hp); min=$(awk -v a="$h" -v b=$min 'BEGIN{print (a<b)?a:b}'); near=$(grep -a '^near' "$S"); grep -aqE 'zombie|skeleton|spider|creeper|husk' <<<"$near" || break; done
  echo "$1: $(awk -v t=$t 'BEGIN{print t/2}')초, 최저 체력 $min, 끝 체력 $(hp), $(grep -ao '죽음 [0-9]*' "$S"), 남은: ${near#near=}"
}
round "좀비1" "zombie"; round "좀비3" "zombie zombie zombie"; round "좀비4+스켈" "zombie zombie zombie zombie skeleton"; round "거미2" "spider spider"
