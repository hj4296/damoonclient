#!/usr/bin/env bash
# 푸른 숲 진주 사냥 시험: test-pearls.sh JAR 월드 초
cd "$(dirname "$0")"; J=$1; L=$2; T=$3; X=${4:--461}; Z=${5:-212}
./bot.sh launch "$J"; ./bot.sh wait-title; ./bot.sh world "load $L"; ./bot.sh cmd "respawn"; ./bot.sh cmd "setup s85"; sleep 1
for c in "item replace entity @s armor.head with golden_helmet" "item replace entity @s armor.legs with air" "give @s netherrack 64" "effect give @s resistance 25 255" "execute in minecraft:the_nether run tp @s $X 110 $Z"; do ./bot.sh cmd "cmd $c"; done; sleep 6
./bot.sh cmd "cmd execute in minecraft:the_nether run spreadplayers $X $Z 0 30 under 118 false @s"; sleep 5; [ -n "$HUNT" ] && ./bot.sh cmd "hunt $HUNT"; ./bot.sh cmd "start nether"
for _ in $(seq "$T"); do sleep 1; grep -q 'ender_pearl=1[2-9]' "${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}/inst/i${I:-1}/bot/status.txt" && break; done
./bot.sh events 25 | grep -v 'cmd'; ./bot.sh status | grep -a '^pos\|작업\|체력\|죽음'; ./bot.sh status | grep -aoE 'ender_pearl=[0-9]+'
