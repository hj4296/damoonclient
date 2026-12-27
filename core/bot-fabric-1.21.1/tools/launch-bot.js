'use strict';
// 봇 시험·녹화용 실행기: node launch-bot.js <인스턴스 이름> <봇 jar> <가로> <세로>
// 처음엔 게임을 설치하고 실행 인자를 저장해 두며, 다음부터는 저장한 인자로 바로 켭니다 (오프라인 이름, 싱글플레이 전용).
const fs = require('fs');
const path = require('path');
const { spawn } = require('child_process');
const HOME = process.env.BOT_HOME;
process.env.DAMOON_HOME = path.join(HOME, 'launcher');
const root = path.resolve(__dirname, '../../..');
const [name, jar, W = '960', H = '540'] = process.argv.slice(2);
const MC = '1.21.1';
const dir = path.join(HOME, 'inst', name);
const cache = path.join(HOME, 'base.json');
const log = s => console.log(s);

(async () => {
  if (!fs.existsSync(cache)) {
    const { P } = require(root + '/src/core/paths');
    const instances = require(root + '/src/core/instances');
    const versions = require(root + '/src/core/versions');
    const mods = require(root + '/src/core/mods');
    const { installVersion } = require(root + '/src/core/install');
    const { buildArgs } = require(root + '/src/core/launch');
    let inst = instances.create({ name: 'base', mc: MC, loader: 'fabric', optimize: false });
    inst = instances.save({ ...inst, damoonCore: false });
    const gameDir = P.instanceDir(inst.id);
    const prep = await instances.prepare(inst.id, { onLog: log, onProgress: () => {} });
    for (const m of ['fabric-api', 'sodium', 'lithium']) await mods.install(m, { gameDir, mc: MC, loader: 'fabric', onLog: log });
    const version = await versions.resolveVersion(prep.inst.versionId);
    const installed = await installVersion(version, gameDir, () => {});
    const args = buildArgs({ version, install: installed, gameDir: '@DIR@', memoryMb: 3072, width: '@W@', height: '@H@',
      account: { name: 'DamoonBot', uuid: '00000000000000000000000000000000', accessToken: '0', xuid: '0' } });
    fs.writeFileSync(cache, JSON.stringify({ java: prep.java, args, mods: path.join(gameDir, 'mods') }));
    log('설치 끝');
  }
  if (!jar) return;
  const c = JSON.parse(fs.readFileSync(cache));
  fs.rmSync(path.join(dir, 'mods'), { recursive: true, force: true });
  fs.cpSync(c.mods, path.join(dir, 'mods'), { recursive: true });
  fs.copyFileSync(jar, path.join(dir, 'mods', 'damoon-bot.jar'));
  if (!fs.existsSync(path.join(dir, 'options.txt'))) fs.copyFileSync(path.join(__dirname, 'options.txt'), path.join(dir, 'options.txt'));
  const args = c.args.map(a => a.replaceAll('@DIR@', dir).replaceAll('@W@', W).replaceAll('@H@', H));
  const child = spawn(c.java, args, { cwd: dir, stdio: 'inherit' });
  child.on('exit', code => { log('게임 종료 코드: ' + code); process.exit(0); });
})().catch(e => { console.error('실패:', e); process.exit(1); });
