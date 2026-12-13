'use strict';
// CI 전용 끝-끝 테스트: Damoon 런처 코드로 실제 버전·로더를 설치하고 게임을 실행합니다.
// 사용법: node test/e2e-launch.js <loader> <mc> [damoon-core.jar] [allcapes.jar]
// ※ 테스트용 이름으로 싱글플레이만 확인합니다 (CI 가상 머신 전용).
//   E2E_OPTIMIZE=1 이면 최적화 모드팩도 설치, E2E_OFFLINE=<닉네임> 이면 런처의 오프라인 계정으로 실행, E2E_SKIN=<png> 이면 그 스킨을 입힘
const fs = require('fs');
const path = require('path');

process.env.DAMOON_HOME = path.resolve(process.env.E2E_HOME || 'e2e-home');
const { P } = require('../src/core/paths');
const instances = require('../src/core/instances');
const versions = require('../src/core/versions');
const mods = require('../src/core/mods');
const { installVersion } = require('../src/core/install');
const { buildArgs, launch, redact } = require('../src/core/launch');
const auth = require('../src/core/auth');

const [loader, mc, coreJar, capesJar] = process.argv.slice(2);
const log = s => process.stdout.write(s.endsWith('\n') ? s : s + '\n');
let lastPct = -1;
const progress = p => {
  const pct = p.total ? Math.floor((p.done / p.total) * 10) : 0;
  if (pct !== lastPct || p.done === p.total) { lastPct = pct; log(`[진행] ${p.label} ${p.done}/${p.total}`); }
};

(async () => {
  // E2E_OPTIMIZE=1 이면 실제 사용자처럼 최적화 모드팩(소듐 등)도 같이 설치해서 다문 코어와 충돌이 없는지 봄
  let inst = instances.create({ name: `e2e ${loader} ${mc}`, mc, loader, optimize: process.env.E2E_OPTIMIZE === '1' });
  // 방금 빌드한 jar를 직접 넣음. E2E_JAVA 가 있으면 그 자바로 실행 (프로파일용)
  inst = instances.save({ ...inst, damoonCore: false, capes: false, ...(process.env.E2E_JAVA ? { javaPath: process.env.E2E_JAVA } : {}) });
  const gameDir = P.instanceDir(inst.id);
  fs.mkdirSync(path.join(gameDir, 'mods'), { recursive: true });

  const prep = await instances.prepare(inst.id, { onLog: log, onProgress: progress });
  // 런처가 꺼진 기능의 파일을 치운 뒤에 넣어야 함
  for (const [jar, label] of [[coreJar, 'Damoon Core'], [capesJar, '모든 망토']]) {
    if (!jar) continue;
    if (!fs.existsSync(jar)) { log(`${label} jar 없음, 건너뜀: ${jar}`); continue; }
    fs.copyFileSync(jar, path.join(gameDir, 'mods', path.basename(jar)));
    log(`${label} 넣음: ${path.basename(jar)}`);
  }
  // 다문 코어는 Fabric API 없이 동작함. 다른 모드 시험용으로만 E2E_FABRIC_API=1 이면 넣음
  // 모든 망토는 Fabric API가 있어야 함 (실제 런처도 패브릭이면 Fabric API를 같이 넣음)
  if (loader === 'fabric' && (process.env.E2E_FABRIC_API === '1' || capesJar)) await mods.install('fabric-api', { gameDir, mc, loader, onLog: log });
  // 첫 실행 안내 화면(접근성 안내 등)이 시험을 막지 않게 게임 설정을 미리 씀
  if (process.env.E2E_OPTIONS) fs.writeFileSync(path.join(gameDir, 'options.txt'), process.env.E2E_OPTIONS.replace(/\\n/g, '\n'));
  // 다문 설정을 미리 씀 (예: E2E_DAMOON='on.leaves=false\non.fpsboost=false')
  if (process.env.E2E_DAMOON) { fs.mkdirSync(path.join(gameDir, 'config'), { recursive: true }); fs.writeFileSync(path.join(gameDir, 'config', 'damoon.properties'), process.env.E2E_DAMOON.replace(/\\n/g, '\n')); }

  const version = await versions.resolveVersion(prep.inst.versionId);
  const installed = await installVersion(version, gameDir, progress);
  const args = buildArgs({
    version, install: installed, gameDir, memoryMb: 3072,
    // E2E_SIZE=가로x세로 이면 창 크기를 정함 (성능 측정용)
    ...(process.env.E2E_SIZE ? { width: +process.env.E2E_SIZE.split('x')[0], height: +process.env.E2E_SIZE.split('x')[1] } : {}),
    account: process.env.E2E_OFFLINE
      ? { ...auth.offlineAccount(process.env.E2E_OFFLINE), skinFile: process.env.E2E_SKIN || null, skinModel: process.env.E2E_SKIN_MODEL || 'classic' }
      : { name: 'DamoonCI', uuid: '00000000000000000000000000000000', accessToken: '0', xuid: '0' },
  });
  log(`LOGFILE=${path.join(gameDir, 'logs', 'latest.log')}`);
  fs.writeFileSync(path.resolve('e2e-logfile.txt'), path.join(gameDir, 'logs', 'latest.log'));
  log(`실행: ${prep.java} ${redact(args).join(' ')}`);
  const child = launch(prep.java, args, gameDir, s => process.stdout.write(s));
  child.on('exit', code => { log(`게임 종료 코드: ${code}`); process.exit(0); });
})().catch(e => { console.error('E2E 실패:', e); process.exit(1); });
