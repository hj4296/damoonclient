#!/usr/bin/env bash
# 두 판을 함께 요약: both.sh 횟수 간격초
cd "$(dirname "$0")"
for k in $(seq "${1:-1}"); do for i in 1 2; do echo "[$i] $(I=$i ./bot.sh status | grep -a '^pos\|작업\|체력' | sed 's/^pos=//;s/dim=//;s/ food=.*//;s/체력.*시간/|/;s/작업: //' | tr '\n' ' ')"; done; [ "$k" -lt "${1:-1}" ] && sleep "${2:-30}"; done
for i in 1 2; do echo "== $i"; I=$i ./bot.sh events 7 | cut -c1-120; done
