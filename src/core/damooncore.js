'use strict';
// Damoon Core(게임 안 기능 모드) + Iridium(Damoon 최적화 모드) 자동 설치
//   Damoon Core: 메인 메뉴 · 오른쪽 Shift 메뉴 · HUD(FPS/CPS/키스트로크/좌표/핑/갑옷/포션) · 줌 · 풀브라이트 · 항상 달리기
//   Iridium: 먼 엔티티·블록 엔티티·표지판 글자 숨기기, 파티클 개수 제한, 창 비활성 시 FPS 제한
const fs = require('fs');
const path = require('path');
const { download } = require('./http');
const mods = require('./mods');

const RELEASE_BASE = process.env.DAMOON_CORE_URL || 'https://github.com/hj4296/damoonclient/releases/latest/download/';

// "로더@MC버전" → 릴리스 파일 이름
const SUPPORTED = {
  'forge@1.8.9': 'damoon-core-forge-1.8.9.jar',
  'fabric@1.21.1': 'damoon-core-fabric-1.21.1.jar',
  'fabric@1.21.11': 'damoon-core-fabric-1.21.11.jar',
};

// Iridium 최적화 모드: "로더@MC버전" → 릴리스 파일 이름
const IRIDIUM = {
  'fabric@1.21.11': 'iridium-fabric-1.21.11.jar',
};

function coreFile(loader, mc) { return SUPPORTED[`${loader}@${mc}`] || null; }
function iridiumFile(loader, mc) { return IRIDIUM[`${loader}@${mc}`] || null; }
function supportedList() { return Object.keys(SUPPORTED).map(k => { const [loader, mc] = k.split('@'); return { loader, mc }; }); }

// 릴리스에서 jar 받기: 설치 또는 하루 한 번 최신 버전 확인. 사용자가 끈(.disabled) 파일은 건드리지 않음
async function fetchJar(file, label, gameDir, onLog) {
  const dir = path.join(gameDir, 'mods');
  fs.mkdirSync(dir, { recursive: true });
  const dest = path.join(dir, file);
  const disabled = fs.existsSync(dest + '.disabled');
  const fresh = fs.existsSync(dest) && Date.now() - fs.statSync(dest).mtimeMs < 24 * 3600 * 1000;

  if (!disabled && !fresh) {
    const tmp = dest + '.new';
    try {
      fs.rmSync(tmp, { force: true });
      await download(RELEASE_BASE + file, tmp);
      fs.renameSync(tmp, dest);
      onLog(`${label} 설치/업데이트 완료 (${file})`);
    } catch (e) {
      fs.rmSync(tmp, { force: true });
      if (fs.existsSync(dest)) onLog(`${label} 업데이트 확인 실패, 기존 파일 사용: ${e.message}`);
      else { onLog(`${label} 받기 실패: ${e.message}`); return false; }
    }
  }
  return true;
}

// Fabric 버전 모드는 Fabric API 필요
async function ensureFabricApi(inst, gameDir, onLog) {
  if (inst.loader !== 'fabric') return;
  const hasApi = mods.list(gameDir).some(m => /fabric-api/i.test(m.file) || /^Fabric API$/i.test(m.title));
  if (!hasApi) await mods.install('fabric-api', { gameDir, mc: inst.mc, loader: inst.loader, onLog });
}

async function ensure(inst, gameDir, onLog = () => {}) {
  const file = coreFile(inst.loader, inst.mc);
  if (!file || inst.damoonCore === false) return false;
  if (!await fetchJar(file, '✦ Damoon Core', gameDir, onLog)) return false;
  await ensureFabricApi(inst, gameDir, onLog);
  return true;
}

// Iridium은 "최적화" 옵션이 켜진 인스턴스에 설치 (Sodium 등 다른 최적화 모드와 함께 동작)
async function ensureIridium(inst, gameDir, onLog = () => {}) {
  const file = iridiumFile(inst.loader, inst.mc);
  if (!file || !inst.optimize) return false;
  if (!await fetchJar(file, '◆ Iridium', gameDir, onLog)) return false;
  await ensureFabricApi(inst, gameDir, onLog);
  return true;
}

module.exports = { ensure, ensureIridium, coreFile, iridiumFile, supportedList, SUPPORTED, IRIDIUM };
