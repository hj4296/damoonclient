#!/usr/bin/env bash
# Modrinth에서 MC 버전에 맞는 최신 Fabric용 모드 파일을 받아 폴더에 넣습니다 (필수 의존성 포함).
# 실제 사용자처럼 게임의 mods 폴더에 그대로 넣어 테스트하려는 용도입니다.
# 사용법: ci-compat-mods.sh 1.21.11 <받을 폴더> sodium lithium ...
set -u
MC="$1"; DEST="$2"; shift 2
QUERY="game_versions=%5B%22${MC}%22%5D&loaders=%5B%22fabric%22%5D"
FABRIC_API_ID="P7dR8mSH"   # Fabric API는 이미 있으니 건너뜀
declare -A SEEN
mkdir -p "$DEST"

add() {
  local p="$1" json pid url name
  json=$(curl -fsSL "https://api.modrinth.com/v2/project/${p}/version?${QUERY}") || { echo "::warning::${p} 조회 실패" >&2; return; }
  pid=$(jq -r '.[0].project_id // empty' <<<"$json")
  if [ -z "$pid" ]; then echo "::warning::${p}: ${MC}용 Fabric 버전 없음, 건너뜀" >&2; return; fi
  [ -n "${SEEN[$pid]:-}" ] && return
  SEEN[$pid]=1
  url=$(jq -r '.[0].files | (map(select(.primary)) + .)[0].url' <<<"$json")
  name=$(jq -r '.[0].files | (map(select(.primary)) + .)[0].filename' <<<"$json")
  curl -fsSL -o "${DEST}/${name}" "$url" || { echo "::warning::${p} 다운로드 실패" >&2; return; }
  echo "${p} → ${name}"
  for dep in $(jq -r '.[0].dependencies[] | select(.dependency_type == "required") | .project_id // empty' <<<"$json"); do
    [ "$dep" = "$FABRIC_API_ID" ] && continue
    [ -n "${SEEN[$dep]:-}" ] && continue
    add "$dep"
  done
}

for m in "$@"; do add "$m"; done
