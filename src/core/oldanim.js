'use strict';
// 1.7 애니메이션 (웅크리기 · 칼 막기 · 블록히트 · 옛 휘두르기 모션)
//  - 다문 코어 안의 "1.7 애니메이션"을 켜고 끔 (게임 안 메뉴에서 바꾼 값은 런처 설정을 바꿀 때만 덮어씀)
//  - 다른 모드를 대신 설치하지 않음. 예전 런처(1.5.0)가 넣었던 1.7 애니메이션 모드는 실행할 때 치움
const fs = require('fs');
const path = require('path');
const mods = require('./mods');

// 켤지 여부 (기본: 켬)
function wanted(inst) { return inst.oldAnim !== false; }

/* ---------- 다문 코어 설정 파일 (config/damoon.properties) ---------- */

function propsFile(gameDir) { return path.join(gameDir, 'config', 'damoon.properties'); }

// properties 파일에서 한 줄만 바꿈 (나머지 설정은 그대로)
function setProp(file, key, value) {
  let lines = [];
  try { lines = fs.readFileSync(file, 'latin1').split(/\r?\n/); } catch { lines = ['#Damoon Client']; }
  while (lines.length && lines[lines.length - 1] === '') lines.pop();
  const re = new RegExp('^\\s*' + key.replace(/\./g, '\\.') + '\\s*[=:]');
  const line = `${key}=${value}`;
  const i = lines.findIndex(l => re.test(l));
  if (i >= 0) lines[i] = line; else lines.push(line);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, lines.join('\n') + '\n', 'latin1');
}

function getProp(file, key) {
  try {
    const re = new RegExp('^\\s*' + key.replace(/\./g, '\\.') + '\\s*[=:]\\s*(.*)$');
    for (const l of fs.readFileSync(file, 'latin1').split(/\r?\n/)) {
      const m = l.match(re);
      if (m) return m[1].trim();
    }
  } catch { /* 파일 없음 */ }
  return null;
}

/* ---------- 런처가 넣은 모드 치우기 ---------- */

function removeInstalled(gameDir, record, onLog) {
  if (!record) return;
  for (const file of record.files || []) {
    for (const f of [file, file + '.disabled']) {
      if (fs.existsSync(path.join(gameDir, 'mods', f))) mods.remove(gameDir, f);
    }
  }
  onLog(`✦ 예전에 넣은 1.7 애니메이션 모드를 치웠습니다 (${record.title || record.slug})`);
}

// 이 인스턴스에서 1.7 애니메이션을 쓸 수 있는지 (화면 안내용)
//   core: 다문 코어 내장 / none: 다문 코어가 없는 조합(바닐라 등)
function method(inst, hasCore) { return hasCore ? 'core' : 'none'; }

// 실행 준비 때 호출. 바뀐 인스턴스 정보(저장할 값)를 돌려줌
async function ensure(inst, gameDir, { core = false, onLog = () => {} } = {}) {
  const want = wanted(inst);
  const patch = {};

  // 예전 런처가 대신 넣었던 1.7 애니메이션 모드는 치움 (런처가 넣은 파일만)
  if (inst.oldAnimMod) {
    removeInstalled(gameDir, inst.oldAnimMod, onLog);
    patch.oldAnimMod = null;
  }

  if (!core) {
    // 다문 코어가 없으면 다음에 코어가 켜질 때 다시 적용
    if (inst.oldAnimApplied !== undefined) patch.oldAnimApplied = undefined;
    return patch;
  }
  if (inst.oldAnimApplied !== want) {
    setProp(propsFile(gameDir), 'on.oldanim', want ? 'true' : 'false');
    onLog(`✦ 다문 코어 1.7 애니메이션: ${want ? '켬' : '끔'}`);
    patch.oldAnimApplied = want;
  }
  return patch;
}

// 화면 안내용: { method: 'core' } / { method: 'none' }
async function info(inst, hasCore) { return { method: method(inst, hasCore) }; }

module.exports = { ensure, info, method, wanted, setProp, getProp, propsFile };
