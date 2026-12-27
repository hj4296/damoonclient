#!/usr/bin/env bash
# watch.sh: 단계가 바뀔 때·죽을 때·4분 멈춤·클리어를 한 줄씩 알려 줌
D=${BOT_HOME:-/tmp/claude-0/s/320148187093/scratchpad/mc}/inst/i${I:-1}/bot; last=; px=; still=0; n=$(wc -l <"$D/events.log")
while :; do
  sleep 10
  pgrep -f "gameDir ${D%/bot}( |\$)" >/dev/null || { echo "게임 꺼짐"; exit; }
  t=$(grep -ao '시간 [0-9:]*' "$D/status.txt" | head -1); st=$(grep -a '작업' "$D/status.txt" | grep -aoE '\[?[0-9]+(-[0-9])?\. [^(—:]*|밤[^(]*|엔더 드래곤[^(]*' | head -1)
  m=$(wc -l <"$D/events.log"); [ "$m" -gt "$n" ] && tail -n +$((n+1)) "$D/events.log" | grep -aE '죽|엔딩|클리어|네더 도착|엔드 도착|포털에 불|벙커|요새 예상|틀 발견|파이레이로|Exception|갇힘|교환 시작|뒤틀린 숲|주조' | sed "s/^/[$t] /"; n=$m
  [ -n "$st" ] && [ "$st" != "$last" ] && { echo "[$t] 단계: $st | $(grep -a '^pos' "$D/status.txt" | cut -c1-60)"; last=$st; }
  x=$(grep -aoE '^pos=[-0-9.]+ [-0-9.]+ [-0-9.]+' "$D/status.txt" | tr -d 'pos=' | awk '{printf "%d %d %d",$1/4,$2/4,$3/4}'); [ "$x" = "$px" ] && still=$((still+1)) || still=0; px=$x
  [ $still = 24 ] && { echo "[$t] 4분 멈춤: $(grep -a '작업\|이동' "$D/status.txt" | tr '\n' ' ')"; still=0; }
  grep -q 'victory=true' "$D/status.txt" && { echo "[$t] 드래곤 클리어!"; exit; }
done
