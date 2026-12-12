'use strict';
// Damoon Core(게임 안 기능 모드) 자동 설치
//   메인 메뉴 · 오른쪽 Shift 메뉴 · HUD(FPS/CPS/키스트로크/좌표/핑/갑옷/포션) · 줌 · 풀브라이트 · 항상 달리기
// 모든 망토(allcapes)도 같이 설치: 공식 망토를 골라 입고, 이 모드를 쓰는 다른 사람에게도 보임
// Iridium(다문 최적화 모드): "최적화"가 켜진 지원 버전 인스턴스에 설치
const fs = require('fs');
const path = require('path');
const { download } = require('./http');
const mods = require('./mods');
const { compareMc } = require('./versions');

const releaseBase = () => process.env.DAMOON_CORE_URL || 'https://github.com/hj4296/damoonclient/releases/latest/download/';

// 다문 코어가 들어가는 버전: [로더, 가장 낮은 MC, 가장 높은 MC, 릴리스 파일 이름]
// 한 파일이 버전 묶음 하나를 맡음 (예: 1.20.3~1.20.4 → damoon-core-fabric-1.20.4.jar)
const RANGES = [
  ['forge', '1.8.9', '1.8.9', 'damoon-core-forge-1.8.9.jar'],
  ['forge', '1.9.4', '1.9.4', 'damoon-core-forge-1.9.4.jar'], // 1.9 는 파티클 클래스 이름이 달라서 빼 둠
  ['forge', '1.10', '1.10.2', 'damoon-core-forge-1.10.2.jar'],
  ['forge', '1.11', '1.11.2', 'damoon-core-forge-1.11.2.jar'],
  ['forge', '1.12', '1.12.2', 'damoon-core-forge-1.12.2.jar'],
  ['fabric', '1.14', '1.14.4', 'damoon-core-fabric-1.14.4.jar'],
  ['fabric', '1.15', '1.15.2', 'damoon-core-fabric-1.15.2.jar'],
  ['fabric', '1.16', '1.16.5', 'damoon-core-fabric-1.16.5.jar'],
  ['fabric', '1.17', '1.17.1', 'damoon-core-fabric-1.17.1.jar'],
  ['fabric', '1.18', '1.18.2', 'damoon-core-fabric-1.18.2.jar'],
  ['fabric', '1.19', '1.19.2', 'damoon-core-fabric-1.19.2.jar'],
  ['fabric', '1.19.3', '1.19.3', 'damoon-core-fabric-1.19.3.jar'],
  ['fabric', '1.19.4', '1.19.4', 'damoon-core-fabric-1.19.4.jar'],
  ['fabric', '1.20', '1.20.1', 'damoon-core-fabric-1.20.1.jar'],
  ['fabric', '1.20.2', '1.20.2', 'damoon-core-fabric-1.20.2.jar'],
  ['fabric', '1.20.3', '1.20.4', 'damoon-core-fabric-1.20.4.jar'],
  ['fabric', '1.20.5', '1.20.6', 'damoon-core-fabric-1.20.6.jar'],
  ['fabric', '1.21', '1.21.1', 'damoon-core-fabric-1.21.1.jar'],
  ['fabric', '1.21.2', '1.21.3', 'damoon-core-fabric-1.21.3.jar'],
  ['fabric', '1.21.4', '1.21.4', 'damoon-core-fabric-1.21.4.jar'],
  ['fabric', '1.21.5', '1.21.5', 'damoon-core-fabric-1.21.5.jar'],
  ['fabric', '1.21.6', '1.21.8', 'damoon-core-fabric-1.21.8.jar'],
  ['fabric', '1.21.9', '1.21.10', 'damoon-core-fabric-1.21.10.jar'],
  ['fabric', '1.21.11', '1.21.11', 'damoon-core-fabric-1.21.11.jar'],
  ['fabric', '26.1', '26.1.2', 'damoon-core-fabric-26.1.2.jar'],
  ['fabric', '26.2', '26.2', 'damoon-core-fabric-26.2.jar'],
  ['fabric', '26.3', '26.3', 'damoon-core-fabric-26.3.jar'],
  ['fabric', '26.4', '26.4', 'damoon-core-fabric-26.4.jar'],
];
// 모든 망토(공식 망토 고르기 + 다른 사용자에게 보이기) — 같은 버전들 지원
const CAPES = {
  'forge@1.8.9': 'allcapes-forge-1.8.9.jar',
  'fabric@1.21.1': 'allcapes-fabric-1.21.1.jar',
  'fabric@1.21.11': 'allcapes-fabric-1.21.11.jar',
};

const isRelease = (mc) => /^\d+(\.\d+)+$/.test(String(mc));
function coreFile(loader, mc) {
  if (!isRelease(mc)) return null; // 스냅샷은 지원 안 함
  const r = RANGES.find(([l, lo, hi]) => l === loader && compareMc(mc, lo) >= 0 && compareMc(mc, hi) <= 0);
  return r ? r[3] : null;
}
function capesFile(loader, mc) { return CAPES[`${loader}@${mc}`] || null; }
// Iridium 최적화 모드: "로더@MC버전" → 릴리스 파일 이름
const IRIDIUM = {
  'fabric@1.21.11': 'iridium-fabric-1.21.11.jar',
};
function iridiumFile(loader, mc) { return IRIDIUM[`${loader}@${mc}`] || null; }
// 화면용: 지원 범위 목록
function supportedList() { return RANGES.map(([loader, min, max]) => ({ loader, min, max })); }

const DAY = 24 * 3600 * 1000;

// 릴리스에서 jar 하나 받기 (설치 또는 하루 한 번 최신 버전 확인). 쓸 수 있는 파일이 있으면 true
async function ensureJar(dir, file, label, onLog) {
  const dest = path.join(dir, file);
  if (fs.existsSync(dest + '.disabled')) return false; // 사용자가 모드 목록에서 끈 경우
  const fresh = fs.existsSync(dest) && Date.now() - fs.statSync(dest).mtimeMs < DAY;
  if (fresh) return true;
  const tmp = dest + '.new';
  try {
    fs.rmSync(tmp, { force: true });
    await download(releaseBase() + file, tmp);
    fs.renameSync(tmp, dest);
    onLog(`✦ ${label} 설치/업데이트 완료 (${file})`);
    return true;
  } catch (e) {
    fs.rmSync(tmp, { force: true });
    if (fs.existsSync(dest)) { onLog(`✦ ${label} 업데이트 확인 실패, 기존 파일 사용: ${e.message}`); return true; }
    onLog(`✦ ${label}를 받지 못했습니다: ${e.message}`);
    return false;
  }
}

function removeJar(dir, file, label, onLog) {
  const dest = path.join(dir, file);
  if (!fs.existsSync(dest)) return;
  fs.rmSync(dest, { force: true });
  onLog(`✦ ${label}를 껐습니다 (${file} 제거)`);
}

// 사용자가 따로 넣은 "모든 망토" jar(예: allcapes-fabric-1.21.11-1.0.0.jar)가 있으면 겹치지 않게 그것을 씀
function ownCapesJar(dir, file) {
  try {
    return fs.readdirSync(dir).find(f => /^allcapes-.*\.jar$/i.test(f) && f !== file) || null;
  } catch { return null; }
}

// Damoon Core + 모든 망토 설치. Damoon Core가 준비됐으면 true
async function ensure(inst, gameDir, onLog = () => {}) {
  const file = coreFile(inst.loader, inst.mc);
  const capes = capesFile(inst.loader, inst.mc);
  const wantCore = !!file && inst.damoonCore !== false;
  const wantCapes = !!capes && inst.capes !== false;
  const dir = path.join(gameDir, 'mods');
  // 설정에서 끈 것은 런처가 넣었던 파일만 치움 (사용자가 직접 넣은 파일은 그대로)
  if (file && !wantCore) removeJar(dir, file, 'Damoon Core', onLog);
  if (capes && !wantCapes) removeJar(dir, capes, '모든 망토', onLog);
  if (!wantCore && !wantCapes) return false;
  fs.mkdirSync(dir, { recursive: true });

  const core = wantCore ? await ensureJar(dir, file, 'Damoon Core', onLog) : false;
  if (wantCapes) {
    const own = ownCapesJar(dir, capes);
    if (own) {
      if (fs.existsSync(path.join(dir, capes))) fs.rmSync(path.join(dir, capes), { force: true }); // 같은 모드 두 개 방지
      onLog(`✦ 직접 넣은 망토 모드를 사용합니다 (${own})`);
    } else {
      await ensureJar(dir, capes, '모든 망토', onLog);
    }
  }
  // Fabric 버전은 Fabric API도 같이 넣어 둠 (다른 모드들이 많이 씀)
  if (inst.loader === 'fabric') {
    const hasApi = mods.list(gameDir).some(m => /fabric-api/i.test(m.file) || /^Fabric API$/i.test(m.title));
    if (!hasApi) {
      try { await mods.install('fabric-api', { gameDir, mc: inst.mc, loader: inst.loader, onLog }); }
      catch (e) { onLog(`✦ Fabric API를 받지 못했어요 (다문 코어는 없어도 돌아가요): ${e.message}`); }
    }
  }
  return core;
}

// Iridium은 "최적화" 옵션이 켜진 인스턴스에 설치 (Fabric API 없이도 돌아감)
async function ensureIridium(inst, gameDir, onLog = () => {}) {
  const file = iridiumFile(inst.loader, inst.mc);
  if (!file || !inst.optimize) return false;
  const dir = path.join(gameDir, 'mods');
  fs.mkdirSync(dir, { recursive: true });
  return ensureJar(dir, file, 'Iridium', onLog);
}

module.exports = { ensure, ensureIridium, coreFile, capesFile, iridiumFile, supportedList, RANGES, CAPES, IRIDIUM };
