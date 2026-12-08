'use strict';
// 1.7 애니메이션: 모든 버전에서 켜고 끄기
//  - 다문 코어가 켜진 버전(포지 1.8.9, 패브릭 1.21.1, 패브릭 1.21.11): 다문 코어 안의 "1.7 애니메이션"을 켜고 끔
//    (게임 안 메뉴에서 바꾼 값은 런처 설정을 바꿀 때만 덮어씀)
//  - 그 밖의 버전: Modrinth의 1.7 애니메이션 모드 중 이 버전·로더에 맞는 첫 번째를 설치하고, 끄면 런처가 넣은 것만 지움
//    후보는 모두 화면만 바꾸는 클라이언트 전용 모드라 서버에 영향이 없음
const fs = require('fs');
const path = require('path');
const mods = require('./mods');

// 로더별 후보 (앞에서부터 첫 번째로 설치 가능한 것 하나)
const CANDIDATES = {
  fabric: ['animations', 'oldcombatmod', 'sword-blocking', 'bring-blocking-back', 'swordblock', 'ancient-animations'],
  quilt: ['animations', 'oldcombatmod', 'sword-blocking', 'bring-blocking-back', 'swordblock', 'ancient-animations'],
  neoforge: ['sword-blocking'],
  forge: ['animations', 'older-animations'],
};
// 같이 설치돼도 끌 때 지우지 않는 공용 라이브러리 (다른 모드도 씀)
const KEEP = new Set(['fabric-api', 'P7dR8mSH']);
const ALL_SLUGS = new Set([].concat(...Object.values(CANDIDATES)));

function candidates(loader) { return CANDIDATES[loader] || []; }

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
  onLog(`✦ 1.7 애니메이션 모드를 껐습니다 (${record.title || record.slug})`);
}

// 이 인스턴스에서 1.7 애니메이션을 어떻게 켜는지 (화면 안내용)
//   core: 다문 코어 내장 / mod: Modrinth 모드 설치 / none: 방법 없음(바닐라 등)
function method(inst, hasCore) {
  if (hasCore) return 'core';
  return candidates(inst.loader).length ? 'mod' : 'none';
}

// 실행 준비 때 호출. 바뀐 인스턴스 정보(저장할 값)를 돌려줌
async function ensure(inst, gameDir, { core = false, onLog = () => {}, install = mods.install } = {}) {
  const want = wanted(inst);
  let patch = {};

  // 다문 코어가 있으면 코어 기능을 씀 → 런처가 넣었던 다른 애니메이션 모드는 치움 (두 개가 겹치지 않게)
  if (core) {
    if (inst.oldAnimMod) {
      removeInstalled(gameDir, inst.oldAnimMod, onLog);
      patch.oldAnimMod = null;
    }
    if (inst.oldAnimApplied !== want) {
      setProp(propsFile(gameDir), 'on.oldanim', want ? 'true' : 'false');
      onLog(`✦ 다문 코어 1.7 애니메이션: ${want ? '켬' : '끔'}`);
      patch.oldAnimApplied = want;
    }
    return patch;
  }

  // 다문 코어가 없으면 다음에 코어가 켜질 때 다시 적용
  if (inst.oldAnimApplied !== undefined) patch.oldAnimApplied = undefined;

  if (!want) {
    if (inst.oldAnimMod) {
      removeInstalled(gameDir, inst.oldAnimMod, onLog);
      patch.oldAnimMod = null;
    }
    return patch;
  }

  const list = candidates(inst.loader);
  if (!list.length) return patch;
  // 이미 넣은 모드 파일이 그대로 있으면 그대로 씀 (사용자가 모드 목록에서 끈 경우도 존중)
  if (inst.oldAnimMod) {
    const dir = path.join(gameDir, 'mods');
    const present = (inst.oldAnimMod.files || []).some(f => fs.existsSync(path.join(dir, f)) || fs.existsSync(path.join(dir, f + '.disabled')));
    if (present && inst.oldAnimMod.mc === inst.mc && inst.oldAnimMod.loader === inst.loader) return patch;
    // 버전이 바뀌었으면 옛 버전용 파일을 치우고 다시 고름
    if (present) removeInstalled(gameDir, inst.oldAnimMod, () => {});
  }

  // 사용자가 직접 넣은 1.7 애니메이션 모드가 있으면 그걸 씀 (런처가 지우지 않음)
  const own = Object.values(readManifest(gameDir)).find(m => ALL_SLUGS.has(m.slug) && !(inst.oldAnimMod?.files || []).includes(m.filename));
  if (own) {
    onLog(`✦ 이미 넣은 1.7 애니메이션 모드를 씁니다 (${own.title})`);
    if (inst.oldAnimMod) patch.oldAnimMod = null;
    return patch;
  }

  const before = new Set(Object.keys(readManifest(gameDir)));
  for (const slug of list) {
    let r = null;
    try { r = await install(slug, { gameDir, mc: inst.mc, loader: inst.loader, onLog }); } catch (e) { onLog(`· ${slug}: ${e.message}`); }
    if (!r) continue;
    // 이번에 새로 들어온 파일 (주 모드 + 필수 라이브러리, 공용 라이브러리는 빼고)
    const manifest = readManifest(gameDir);
    const files = [r.filename];
    for (const [id, m] of Object.entries(manifest)) {
      if (before.has(id) || m.filename === r.filename) continue;
      if (KEEP.has(id) || KEEP.has(m.slug)) continue;
      files.push(m.filename);
    }
    onLog(`✦ 1.7 애니메이션 모드 설치: ${r.title}`);
    patch.oldAnimMod = { slug, title: r.title, files, mc: inst.mc, loader: inst.loader };
    return patch;
  }
  onLog(`✦ ${inst.mc} ${inst.loader}에는 쓸 수 있는 1.7 애니메이션 모드가 아직 없습니다`);
  patch.oldAnimMod = null;
  return patch;
}

// 이 인스턴스에서 1.7 애니메이션을 어떻게 켜는지 미리 확인 (화면 안내용, Modrinth 조회)
//   { method: 'core' } / { method: 'mod', slug } / { method: 'none' }
async function info(inst, hasCore, compatible = mods.compatibleVersion) {
  if (hasCore) return { method: 'core' };
  for (const slug of candidates(inst.loader)) {
    if (await compatible(slug, inst.mc, inst.loader)) return { method: 'mod', slug };
  }
  return { method: 'none' };
}

function readManifest(gameDir) {
  try { return JSON.parse(fs.readFileSync(path.join(gameDir, 'mods', '.damoon-mods.json'), 'utf8')); } catch { return {}; }
}

module.exports = { ensure, info, method, candidates, wanted, setProp, getProp, propsFile, CANDIDATES };
