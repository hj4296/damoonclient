#!/usr/bin/env bash
# Modrinth에서 MC 버전에 맞는 최신 Fabric용 모드를 찾아 "프로젝트:버전ID,..." 로 출력합니다 (필수 의존성 포함).
# 사용법: ci-compat-mods.sh 1.21.11 sodium lithium ...
set -u
MC="$1"; shift
QUERY="game_versions=%5B%22${MC}%22%5D&loaders=%5B%22fabric%22%5D"
FABRIC_API_ID="P7dR8mSH"   # Fabric API는 이미 있으니 건너뜀
declare -A SEEN
OUT=""

add() {
  local p="$1" json pid id
  json=$(curl -fsSL "https://api.modrinth.com/v2/project/${p}/version?${QUERY}") || { echo "::warning::${p} 조회 실패" >&2; return; }
  id=$(jq -r '.[0].id // empty' <<<"$json")
  pid=$(jq -r '.[0].project_id // empty' <<<"$json")
  if [ -z "$id" ]; then echo "::warning::${p}: ${MC}용 Fabric 버전 없음, 건너뜀" >&2; return; fi
  [ -n "${SEEN[$pid]:-}" ] && return
  SEEN[$pid]=1
  echo "${p} → $(jq -r '.[0].version_number' <<<"$json")" >&2
  OUT="${OUT},${pid}:${id}"
  for dep in $(jq -r '.[0].dependencies[] | select(.dependency_type == "required") | .project_id // empty' <<<"$json"); do
    [ "$dep" = "$FABRIC_API_ID" ] && continue
    [ -n "${SEEN[$dep]:-}" ] && continue
    add "$dep"
  done
}

for m in "$@"; do add "$m"; done
echo "${OUT#,}"
