#!/usr/bin/env bash
# 녹화 판 시작: new-run.sh JAR 이름 — 1분 안에 나무를 못 구하는 시작 지점이면 새 시드로 다시 (최대 8번)
cd "$(dirname "$0")"; J=$1; N=$2; export I=${I:-1}; H=${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}
./bot.sh kill >/dev/null 2>&1; ./bot.sh launch "$J"; ./bot.sh wait-title
for k in $(seq 8); do
  S=$(od -An -N6 -tu8 /dev/urandom | tr -d ' '); W=$N; [ "$k" -gt 1 ] && W=${N}_$k
  ./bot.sh rec "$N"; sleep 1; ./bot.sh world "newworld $S $W"; ./bot.sh cmd gamma; ./bot.sh cmd "start full"
  for _ in $(seq 50); do sleep 1; grep -aq '_log=[1-9]\|_planks=\|crafting_table=' "$H/inst/i$I/bot/status.txt" && { echo "좋은 시작: 시드 $S 월드 $W (시도 $k)"; exit 0; }; done
  echo "나쁜 시작: 시드 $S"; ./bot.sh rec-stop "$N"; ./bot.sh cmd title; ./bot.sh wait-title
done
exit 1
