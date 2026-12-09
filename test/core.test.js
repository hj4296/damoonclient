'use strict';
// 오프라인 단위 테스트: node test/core.test.js
const assert = require('assert');
const fs = require('fs');
const os = require('os');
const path = require('path');

process.env.DAMOON_HOME = fs.mkdtempSync(path.join(os.tmpdir(), 'damoon-test-'));
const { P, mavenPath } = require('../src/core/paths');
const { allowed } = require('../src/core/rules');
const { compareMc, mergeVersion } = require('../src/core/versions');
const { planLibraries } = require('../src/core/install');
const { buildArgs } = require('../src/core/launch');
const { neoPrefix } = require('../src/core/loaders/forge');
const { jvmFlags, presetFor } = require('../src/core/optimize');
const instances = require('../src/core/instances');
const mods = require('../src/core/mods');
const auth = require('../src/core/auth');

let n = 0;
const t = (name, fn) => { fn(); n++; console.log('✓', name); };

t('maven 경로', () => {
  assert.strictEqual(mavenPath('net.fabricmc:fabric-loader:0.16.9'), 'net/fabricmc/fabric-loader/0.16.9/fabric-loader-0.16.9.jar');
  assert.strictEqual(mavenPath('org.lwjgl:lwjgl:3.3.3:natives-windows'), 'org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar');
  assert.strictEqual(mavenPath('de.oceanlabs.mcp:mcp_config:1.20.1:mappings@txt'), 'de/oceanlabs/mcp/mcp_config/1.20.1/mcp_config-1.20.1-mappings.txt');
});

t('Microsoft 로그인 창 주소·결과 해석 (Azure 등록 없이)', () => {
  const u = new URL(auth.liveAuthorizeUrl());
  assert.strictEqual(u.origin + u.pathname, 'https://login.live.com/oauth20_authorize.srf');
  assert.strictEqual(u.searchParams.get('client_id'), '00000000402b5328');
  assert.strictEqual(u.searchParams.get('redirect_uri'), 'https://login.live.com/oauth20_desktop.srf');
  assert.strictEqual(u.searchParams.get('response_type'), 'code');
  assert.strictEqual(auth.parseLiveRedirect('https://login.live.com/ppsecure/post.srf?x=1'), null, '로그인 중');
  assert.strictEqual(auth.parseLiveRedirect('https://login.live.com/oauth20_authorize.srf?client_id=1'), null);
  assert.deepStrictEqual(auth.parseLiveRedirect('https://login.live.com/oauth20_desktop.srf?code=M.C123_BAY.2.U.abc&lc=1042'), { code: 'M.C123_BAY.2.U.abc' });
  assert.deepStrictEqual(auth.parseLiveRedirect('https://login.live.com/oauth20_desktop.srf?error=access_denied&error_description=The+user+denied'), { error: '로그인이 취소되었습니다.' });
  assert.deepStrictEqual(auth.parseLiveRedirect('https://login.live.com/oauth20_desktop.srf?error=server_error&error_description=oops'), { error: 'oops' });
});

t('버전 비교 (1.8.9 ~ 26.3)', () => {
  const sorted = ['26.3', '1.21.11', '1.8.9', '26.1.2', '1.20.1', '26.1', '1.12.2'].sort(compareMc);
  assert.deepStrictEqual(sorted, ['1.8.9', '1.12.2', '1.20.1', '1.21.11', '26.1', '26.1.2', '26.3']);
});

t('NeoForge 버전 접두사', () => {
  assert.strictEqual(neoPrefix('1.21.1'), '21.1.');
  assert.strictEqual(neoPrefix('1.21'), '21.0.');
  assert.strictEqual(neoPrefix('1.20.2'), '20.2.');
  assert.strictEqual(neoPrefix('1.20.1'), null);
  assert.strictEqual(neoPrefix('26.1'), '26.1.0.');
  assert.strictEqual(neoPrefix('26.1.2'), '26.1.2.');
  assert.strictEqual(neoPrefix('26.3'), '26.3.0.');
  assert.strictEqual(neoPrefix('1.8.9'), null);
});

t('규칙 평가', () => {
  const me = process.platform === 'win32' ? 'windows' : process.platform === 'darwin' ? 'osx' : 'linux';
  assert.strictEqual(allowed(undefined), true);
  assert.strictEqual(allowed([{ action: 'allow' }, { action: 'disallow', os: { name: me } }]), false);
  assert.strictEqual(allowed([{ action: 'allow', os: { name: me } }]), true);
  assert.strictEqual(allowed([{ action: 'allow', features: { is_demo_user: true } }], {}), false);
  assert.strictEqual(allowed([{ action: 'allow', features: { has_custom_resolution: true } }], { has_custom_resolution: true }), true);
});

// 1.8.9 스타일 (minecraftArguments + 구형 natives)
const v189 = {
  id: '1.8.9', mainClass: 'net.minecraft.client.main.Main', assets: '1.8', assetIndex: { id: '1.8' },
  minecraftArguments: '--username ${auth_player_name} --version ${version_name} --gameDir ${game_directory} --assetsDir ${assets_root} --assetIndex ${assets_index_name} --uuid ${auth_uuid} --accessToken ${auth_access_token} --userProperties ${user_properties} --userType ${user_type}',
  javaVersion: { component: 'jre-legacy', majorVersion: 8 },
  libraries: [
    { name: 'com.mojang:netty:1.6', downloads: { artifact: { path: 'com/mojang/netty/1.6/netty-1.6.jar', url: 'https://x/netty.jar', sha1: 'a' } } },
    { name: 'org.lwjgl.lwjgl:lwjgl-platform:2.9.4-nightly-20150209', natives: { linux: 'natives-linux', windows: 'natives-windows', osx: 'natives-osx' },
      extract: { exclude: ['META-INF/'] },
      downloads: { classifiers: {
        'natives-linux': { path: 'n/linux.jar', url: 'https://x/l.jar' }, 'natives-windows': { path: 'n/win.jar', url: 'https://x/w.jar' }, 'natives-osx': { path: 'n/osx.jar', url: 'https://x/o.jar' } } } },
  ],
};

// Legacy Forge 1.8.9 프로필
const forge189 = {
  id: '1.8.9-forge1.8.9-11.15.1.2318-1.8.9', inheritsFrom: '1.8.9', jar: '1.8.9', mainClass: 'net.minecraft.launchwrapper.Launch',
  minecraftArguments: v189.minecraftArguments + ' --tweakClass net.minecraftforge.fml.common.launcher.FMLTweaker',
  libraries: [
    { name: 'net.minecraftforge:forge:1.8.9-11.15.1.2318-1.8.9', url: 'https://maven.minecraftforge.net/' },
    { name: 'net.minecraft:launchwrapper:1.12' },
    { name: 'com.typesafe.akka:akka-actor_2.11:2.3.3', url: 'https://maven.minecraftforge.net/', clientreq: true, serverreq: true },
    { name: 'net.sf.jopt-simple:jopt-simple:4.6', serverreq: true, clientreq: false },
  ],
};

t('Forge 1.8.9 상속 병합 + 라이브러리 계획', () => {
  const m = mergeVersion(forge189, { ...v189, clientJarId: '1.8.9', baseVersion: '1.8.9' });
  assert.strictEqual(m.mainClass, 'net.minecraft.launchwrapper.Launch');
  assert.strictEqual(m.clientJarId, '1.8.9');
  assert.ok(m.minecraftArguments.includes('FMLTweaker'));
  const plan = planLibraries(m);
  const names = plan.classpath.map(p => path.basename(p));
  assert.ok(names.includes('forge-1.8.9-11.15.1.2318-1.8.9.jar'));
  assert.ok(names.includes('launchwrapper-1.12.jar'));
  assert.ok(!names.includes('jopt-simple-4.6.jar'), '서버 전용 라이브러리 제외');
  assert.strictEqual(plan.natives.length, 1, '현재 OS 네이티브 1개');
  const lw = plan.tasks.find(x => x.dest.endsWith('launchwrapper-1.12.jar'));
  assert.ok(lw.urls[0] === null || lw.urls.includes('https://libraries.minecraft.net/net/minecraft/launchwrapper/1.12/launchwrapper-1.12.jar'));
});

t('1.8.9 실행 인자', () => {
  const args = buildArgs({
    version: { ...v189, baseVersion: '1.8.9' },
    install: { classpath: ['/a.jar', '/b.jar'], nativesDir: '/n', assets: { assetsRoot: '/as', virtualDir: '/as' }, loggingArg: null },
    account: { name: 'Damoon', uuid: 'uuid1', accessToken: 'TOKEN' }, gameDir: '/g', memoryMb: 2048, server: 'mc.example.com',
  });
  assert.ok(args.includes('-Djava.library.path=/n'));
  assert.ok(args.includes('net.minecraft.client.main.Main'));
  assert.strictEqual(args[args.indexOf('--username') + 1], 'Damoon');
  assert.strictEqual(args[args.indexOf('--server') + 1], 'mc.example.com');
  assert.ok(args.includes('-XX:+UseG1GC'), 'Java 8 → G1');
  assert.ok(!args.join(' ').includes('${'), '치환 안 된 변수 없음');
});

t('오프라인 계정: 닉네임 검사, 정품 서버와 같은 UUID', () => {
  // 마인크래프트 서버가 오프라인 플레이어 'Notch'에게 주는 UUID와 같아야 함
  assert.strictEqual(auth.offlineUuid('Notch'), 'b50ad385829d3141a2167e7d7539ba7f');
  const a = auth.offlineAccount('  Steve_12 ');
  assert.strictEqual(a.name, 'Steve_12');
  assert.strictEqual(a.type, 'offline');
  assert.strictEqual(a.uuid[12], '3', 'UUID 버전 3 (정품 계정은 4)');
  assert.ok(auth.isOffline(a) && !auth.isOffline({ uuid: 'x' }));
  for (const bad of ['', 'ab', 'a'.repeat(17), '한글이름', 'bad name', 'x-y']) assert.throws(() => auth.offlineAccount(bad), bad);
  assert.ok(auth.checkOfflineName('abc') && auth.checkOfflineName('A_1234567890_bcd'));
});

t('오프라인 스킨: 64x64 PNG만 받음', () => {
  const skins = require('../src/core/skins');
  const png = (w, h) => {
    const b = Buffer.alloc(33);
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]).copy(b, 0);
    b.writeUInt32BE(13, 8); b.write('IHDR', 12, 'ascii'); b.writeUInt32BE(w, 16); b.writeUInt32BE(h, 20);
    return 'data:image/png;base64,' + b.toString('base64');
  };
  assert.deepStrictEqual(skins.pngSize(skins.parseSkin(png(64, 64))), { width: 64, height: 64 });
  assert.throws(() => skins.parseSkin(png(64, 32)), /64x64/);
  assert.throws(() => skins.parseSkin(png(128, 128)), /64x64/);
  assert.throws(() => skins.parseSkin('data:image/jpeg;base64,AAAA'), /PNG/);
  assert.throws(() => skins.parseSkin('data:image/png;base64,' + Buffer.from('hello world, not a png').toString('base64')), /PNG/);
  const u = auth.offlineUuid('Skinny');
  skins.save(u, png(64, 64));
  assert.ok(skins.has(u) && P.skin(u).startsWith(P.skins));
  assert.ok(skins.read(u).startsWith('data:image/png;base64,'));
  skins.remove(u);
  assert.ok(!skins.has(u) && skins.read(u) === null);
  assert.ok(!P.skin('../../etc/passwd').includes('..'), '경로 밖으로 못 나감');
});

t('오프라인 계정 실행 인자: 체험판 아님, 다문 코어에 알림', () => {
  const acc = { ...auth.offlineAccount('Damoon'), skinFile: '/s/x.png', skinModel: 'slim' };
  const args = buildArgs({
    version: { ...v189, baseVersion: '1.8.9' },
    install: { classpath: ['/a.jar'], nativesDir: '/n', assets: { assetsRoot: '/as', virtualDir: '/as' }, loggingArg: null },
    account: acc, gameDir: '/g', memoryMb: 2048,
  });
  assert.strictEqual(args[args.indexOf('--accessToken') + 1], '0');
  assert.strictEqual(args[args.indexOf('--userType') + 1], 'legacy');
  assert.strictEqual(args[args.indexOf('--uuid') + 1], acc.uuid);
  assert.ok(args.includes('-Ddamoon.offline=true'));
  assert.ok(args.includes('-Ddamoon.skin=/s/x.png') && args.includes('-Ddamoon.skin.model=slim'));
  assert.ok(!args.includes('--demo'), '시간 제한(체험판) 없음');
  assert.ok(args.indexOf('-Ddamoon.offline=true') < args.indexOf('net.minecraft.client.main.Main'), 'JVM 인자 자리');
  // 정품 계정에는 붙지 않음
  const msa = buildArgs({
    version: { ...v189, baseVersion: '1.8.9' },
    install: { classpath: ['/a.jar'], nativesDir: '/n', assets: { assetsRoot: '/as', virtualDir: '/as' }, loggingArg: null },
    account: { name: 'Damoon', uuid: 'u', accessToken: 'TOKEN' }, gameDir: '/g', memoryMb: 2048,
  });
  assert.ok(!msa.some(a => a.startsWith('-Ddamoon.offline')));
  // 다문 코어가 들어가는 인스턴스에서만
  assert.ok(instances.offlinePlayable({ loader: 'forge', mc: '1.8.9' }));
  assert.ok(instances.offlinePlayable({ loader: 'fabric', mc: '1.21.11' }));
  assert.ok(!instances.offlinePlayable({ loader: 'fabric', mc: '1.21.11', damoonCore: false }));
  assert.ok(!instances.offlinePlayable({ loader: 'vanilla', mc: '1.20.4' }));
});

// 26.3 스타일 (arguments 객체 + natives 분류자 라이브러리)
const v263 = {
  id: '26.3', mainClass: 'net.minecraft.client.main.Main', assetIndex: { id: '30' }, javaVersion: { component: 'java-runtime-epsilon', majorVersion: 25 },
  arguments: {
    game: ['--username', '${auth_player_name}', '--version', '${version_name}', '--accessToken', '${auth_access_token}', '--versionType', '${version_type}',
      { rules: [{ action: 'allow', features: { has_custom_resolution: true } }], value: ['--width', '${resolution_width}', '--height', '${resolution_height}'] },
      { rules: [{ action: 'allow', features: { is_demo_user: true } }], value: '--demo' },
      { rules: [{ action: 'allow', features: { is_quick_play_multiplayer: true } }], value: ['--quickPlayMultiplayer', '${quickPlayMultiplayer}'] }],
    jvm: [{ rules: [{ action: 'allow', os: { name: 'osx' } }], value: ['-XstartOnFirstThread'] },
      '-Djava.library.path=${natives_directory}', '-Dminecraft.launcher.brand=${launcher_name}', '-cp', '${classpath}'],
  },
  libraries: [
    { name: 'org.lwjgl:lwjgl:3.3.3', downloads: { artifact: { path: 'org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar', url: 'https://x', sha1: 'b' } } },
    { name: 'org.lwjgl:lwjgl:3.3.3:natives-linux', rules: [{ action: 'allow', os: { name: 'linux' } }], downloads: { artifact: { path: 'org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar', url: 'https://x', sha1: 'c' } } },
    { name: 'org.lwjgl:lwjgl:3.3.3:natives-windows', rules: [{ action: 'allow', os: { name: 'windows' } }], downloads: { artifact: { path: 'org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar', url: 'https://x', sha1: 'd' } } },
    { name: 'org.lwjgl:lwjgl:3.3.3:natives-macos', rules: [{ action: 'allow', os: { name: 'osx' } }], downloads: { artifact: { path: 'org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-macos.jar', url: 'https://x', sha1: 'e' } } },
  ],
};
const fabric263 = {
  id: 'fabric-loader-0.19.3-26.3', inheritsFrom: '26.3', mainClass: 'net.fabricmc.loader.impl.launch.knot.KnotClient',
  arguments: { game: [], jvm: ['-DFabricMcEmu= net.minecraft.client.main.Main '] },
  libraries: [{ name: 'net.fabricmc:fabric-loader:0.19.3', url: 'https://maven.fabricmc.net/' }],
};

t('Fabric 26.3 병합 + 실행 인자 (Java 25 → ZGC)', () => {
  const m = mergeVersion(fabric263, { ...v263, clientJarId: '26.3', baseVersion: '26.3' });
  assert.strictEqual(m.mainClass, 'net.fabricmc.loader.impl.launch.knot.KnotClient');
  assert.strictEqual(m.baseVersion, '26.3');
  const plan = planLibraries(m);
  assert.strictEqual(plan.classpath.length, 3, 'loader + lwjgl + 현재 OS natives');
  const args = buildArgs({
    version: m, install: { classpath: [...plan.classpath, '/v.jar'], nativesDir: '/n', assets: { assetsRoot: '/as', virtualDir: '/as' }, loggingArg: '-Dlog4j.configurationFile=/x.xml' },
    account: { name: 'Damoon', uuid: 'u', accessToken: 'TOKEN' }, gameDir: '/g', memoryMb: 6144, width: 1280, height: 720, server: 'play.example.com:25566',
  });
  assert.ok(args.includes('-XX:+UseZGC'));
  assert.ok(!args.includes('-XX:+ZGenerational'), 'Java 25에서는 ZGenerational 플래그 불필요');
  assert.ok(!args.includes('--demo'));
  assert.strictEqual(args[args.indexOf('--width') + 1], '1280');
  assert.strictEqual(args[args.indexOf('--quickPlayMultiplayer') + 1], 'play.example.com:25566');
  assert.strictEqual(args.filter(a => a === '--quickPlayMultiplayer').length, 1);
  assert.strictEqual(args[args.indexOf('--versionType') + 1], 'Damoon Client');
  assert.ok(args.indexOf('-DFabricMcEmu= net.minecraft.client.main.Main ') < args.indexOf('net.fabricmc.loader.impl.launch.knot.KnotClient'));
  assert.ok(!args.join(' ').includes('${'), '치환 안 된 변수 없음');
});

t('1.17~1.18 로더 병합: OS별 LWJGL 중 이 OS 것만 남김', () => {
  const lw = (v, rules, natives) => ({ name: `org.lwjgl:lwjgl:${v}`, rules, ...(natives ? { natives } : {}),
    downloads: { artifact: { path: `org/lwjgl/lwjgl/${v}/lwjgl-${v}.jar`, url: 'https://x/' + v } } });
  const mac = [{ action: 'allow', os: { name: 'osx' } }];
  const notMac = [{ action: 'allow' }, { action: 'disallow', os: { name: 'osx' } }];
  const v118 = { id: '1.18.2', libraries: [lw('3.2.1', mac), lw('3.2.2', notMac), lw('3.2.1', mac, { osx: 'natives-macos' }), lw('3.2.2', notMac, { linux: 'natives-linux', windows: 'natives-windows' })] };
  const m = mergeVersion({ id: 'fabric-1.18.2', inheritsFrom: '1.18.2', libraries: [] }, { ...v118, clientJarId: '1.18.2', baseVersion: '1.18.2' });
  const want = process.platform === 'darwin' ? '3.2.1' : '3.2.2';
  assert.deepStrictEqual(m.libraries.map(l => l.name), [`org.lwjgl:lwjgl:${want}`, `org.lwjgl:lwjgl:${want}`]);
  assert.ok(planLibraries(m).classpath.some(c => c.includes(`lwjgl-${want}.jar`)));
});

t('JVM 플래그: Java 21 저메모리 → G1, 고메모리 → 세대별 ZGC', () => {
  assert.ok(jvmFlags({ javaVersion: { majorVersion: 21 } }, 2048).includes('-XX:+UseG1GC'));
  const f = jvmFlags({ javaVersion: { majorVersion: 21 } }, 8192);
  assert.ok(f.includes('-XX:+UseZGC') && f.includes('-XX:+ZGenerational'));
});

t('최적화 프리셋', () => {
  assert.ok(presetFor('fabric').includes('sodium'));
  assert.ok(!JSON.stringify(presetFor('forge')).includes('patcher'), 'Patcher는 Essential 메인 메뉴를 끌고 와서 제외');
  const core = require('../src/core/damooncore');
  assert.strictEqual(core.coreFile('forge', '1.8.9'), 'damoon-core-forge-1.8.9.jar');
  assert.strictEqual(core.coreFile('fabric', '1.21.1'), 'damoon-core-fabric-1.21.1.jar');
  assert.strictEqual(core.coreFile('fabric', '1.21.11'), 'damoon-core-fabric-1.21.11.jar');
  assert.strictEqual(core.coreFile('fabric', '1.8.9'), null);
  // 버전 묶음: 한 파일이 여러 버전을 맡음
  assert.strictEqual(core.coreFile('fabric', '1.20.3'), 'damoon-core-fabric-1.20.4.jar');
  assert.strictEqual(core.coreFile('fabric', '1.21.2'), 'damoon-core-fabric-1.21.3.jar');
  assert.strictEqual(core.coreFile('fabric', '1.21.10'), 'damoon-core-fabric-1.21.10.jar');
  assert.strictEqual(core.coreFile('fabric', '1.14'), 'damoon-core-fabric-1.14.4.jar');
  assert.strictEqual(core.coreFile('fabric', '26.1.1'), 'damoon-core-fabric-26.1.2.jar');
  assert.strictEqual(core.coreFile('fabric', '26.4'), 'damoon-core-fabric-26.4.jar');
  assert.strictEqual(core.coreFile('fabric', '1.13.2'), null, '패브릭은 1.14부터');
  assert.strictEqual(core.coreFile('forge', '1.9.4'), 'damoon-core-forge-1.9.4.jar');
  assert.strictEqual(core.coreFile('forge', '1.9'), null, '1.9 는 게임 클래스 이름이 1.9.4 와 달라서 안 넣음');
  assert.strictEqual(core.coreFile('forge', '1.10'), 'damoon-core-forge-1.10.2.jar');
  assert.strictEqual(core.coreFile('forge', '1.11.2'), 'damoon-core-forge-1.11.2.jar');
  assert.strictEqual(core.coreFile('forge', '1.12.1'), 'damoon-core-forge-1.12.2.jar');
  assert.strictEqual(core.coreFile('forge', '1.13.2'), null, '포지는 1.12.2까지');
  assert.strictEqual(core.coreFile('forge', '1.7.10'), null);
  assert.strictEqual(core.coreFile('fabric', '25w14a'), null, '스냅샷은 지원 안 함');
  assert.strictEqual(core.coreFile('neoforge', '1.21.1'), null);
  // 모든 묶음이 빈틈 없이 이어지고 파일 이름이 그 묶음의 마지막 버전
  for (const [l, lo, hi, f] of core.RANGES) {
    assert.ok(compareMc(lo, hi) <= 0, `${l} ${lo}~${hi}`);
    assert.strictEqual(f, `damoon-core-${l}-${hi}.jar`);
  }
  assert.strictEqual(core.capesFile('forge', '1.8.9'), 'allcapes-forge-1.8.9.jar');
  assert.strictEqual(core.capesFile('fabric', '1.21.11'), 'allcapes-fabric-1.21.11.jar');
  assert.strictEqual(core.capesFile('fabric', '26.3'), null);
  assert.deepStrictEqual(presetFor('vanilla'), []);
});

t('인스턴스 생성/수정 + 모드 켜기/끄기', () => {
  const i = instances.create({ name: '1.8.9 PvP', mc: '1.8.9', loader: 'forge' });
  assert.strictEqual(i.id, '1.8.9-pvp');
  const opts = fs.readFileSync(path.join(P.instanceDir(i.id), 'options.txt'), 'utf8');
  assert.ok(opts.includes('lang:ko_KR') && opts.includes('fboEnable:true'));
  const j = instances.create({ mc: '26.3', loader: 'fabric' });
  assert.ok(fs.readFileSync(path.join(P.instanceDir(j.id), 'options.txt'), 'utf8').includes('simulationDistance:8'));
  instances.update(j.id, { versionId: 'x' });
  assert.strictEqual(instances.update(j.id, { loader: 'neoforge' }).versionId, null, '로더 변경 시 재설치');
  const gd = P.instanceDir(j.id);
  fs.mkdirSync(path.join(gd, 'mods'), { recursive: true });
  fs.writeFileSync(path.join(gd, 'mods', 'sodium.jar'), 'x');
  assert.strictEqual(mods.list(gd)[0].enabled, true);
  mods.toggle(gd, 'sodium.jar');
  assert.strictEqual(mods.list(gd)[0].enabled, false);
  mods.remove(gd, 'sodium.jar.disabled');
  assert.strictEqual(mods.list(gd).length, 0);
  assert.strictEqual(instances.list().length, 2);
});


// 공식 런처 내보내기 (네트워크 없이: 미리 받아둔 것처럼 파일을 준비)
(async () => {
  const official = require('../src/core/official');
  const off = path.join(process.env.DAMOON_HOME, 'official-mc');
  process.env.DAMOON_OFFICIAL_DIR = off;
  fs.mkdirSync(P.cache, { recursive: true });
  fs.writeFileSync(path.join(P.cache, 'version_manifest_v2.json'), JSON.stringify({ versions: [{ id: '26.3', type: 'release', releaseTime: '2026-09-15T00:00:00Z' }] }));
  for (const v of [{ ...v263 }, { ...fabric263 }]) {
    fs.mkdirSync(P.versionDir(v.id), { recursive: true });
    fs.writeFileSync(P.versionJson(v.id), JSON.stringify(v));
  }
  const lib = (rel) => { const f = path.join(P.libraries, rel); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, 'jar'); };
  for (const l of [...v263.libraries, ...fabric263.libraries]) lib(l.downloads?.artifact?.path || mavenPath(l.name));
  const inst = instances.create({ name: 'Official Test', mc: '26.3', loader: 'fabric' });
  instances.save({ ...instances.get(inst.id), versionId: fabric263.id, optimizedOnce: true });
  fs.mkdirSync(off, { recursive: true });
  fs.writeFileSync(path.join(off, 'launcher_profiles.json'), JSON.stringify({ profiles: { keep: { name: '기존 프로필' } }, settings: { x: 1 }, version: 3 }));

  const r = await official.exportToOfficial(inst.id);
  const prof = JSON.parse(fs.readFileSync(path.join(off, 'launcher_profiles.json'), 'utf8'));
  const mine = prof.profiles['damoon-official-test'];
  assert.strictEqual(r.profileName, 'Damoon · Official Test');
  assert.ok(prof.profiles.keep && prof.settings.x === 1, '기존 프로필/설정 보존');
  assert.strictEqual(mine.lastVersionId, fabric263.id);
  assert.strictEqual(mine.gameDir, P.instanceDir(inst.id));
  assert.ok(mine.javaArgs.includes('-Xmx') && mine.icon.startsWith('data:image/png'));
  assert.ok(fs.existsSync(path.join(off, 'versions', fabric263.id, fabric263.id + '.json')), '로더 JSON 복사');
  assert.ok(!fs.existsSync(path.join(off, 'versions', '26.3')), '바닐라는 공식 런처가 직접 받음');
  assert.ok(fs.existsSync(path.join(off, 'libraries', mavenPath('net.fabricmc:fabric-loader:0.19.3'))), '라이브러리 복사');
  assert.ok(fs.existsSync(path.join(off, 'launcher_profiles.json.damoon-backup')), '백업 생성');
  n++; console.log('✓ 공식 런처로 내보내기');

  // Damoon Core + 모든 망토 자동 설치 (가짜 릴리스 서버)
  {
    const http = require('http');
    const got = [];
    const srv = http.createServer((req, res) => {
      got.push(req.url);
      if (/^\/(damoon-core|allcapes)-fabric-1\.21\.11\.jar$/.test(req.url)) { res.end('jar:' + req.url); return; }
      res.statusCode = 404; res.end();
    });
    await new Promise(r => srv.listen(0, '127.0.0.1', r));
    process.env.DAMOON_CORE_URL = `http://127.0.0.1:${srv.address().port}/`;
    const core = require('../src/core/damooncore');
    const gd = path.join(process.env.DAMOON_HOME, 'core-test');
    const md = path.join(gd, 'mods');
    fs.mkdirSync(md, { recursive: true });
    fs.writeFileSync(path.join(md, 'fabric-api-0.141.6.jar'), 'x'); // 이미 있으니 받지 않음
    const inst = { mc: '1.21.11', loader: 'fabric' };
    assert.strictEqual(await core.ensure(inst, gd), true);
    assert.strictEqual(fs.readFileSync(path.join(md, 'allcapes-fabric-1.21.11.jar'), 'utf8'), 'jar:/allcapes-fabric-1.21.11.jar');
    assert.ok(fs.existsSync(path.join(md, 'damoon-core-fabric-1.21.11.jar')));
    got.length = 0;
    await core.ensure(inst, gd);
    assert.deepStrictEqual(got, [], '하루 안에는 다시 받지 않음');
    // 직접 넣은 망토 모드가 있으면 겹치지 않게 런처 것을 치움
    fs.writeFileSync(path.join(md, 'allcapes-fabric-1.21.11-1.0.0.jar'), 'mine');
    await core.ensure(inst, gd);
    assert.ok(!fs.existsSync(path.join(md, 'allcapes-fabric-1.21.11.jar')));
    fs.rmSync(path.join(md, 'allcapes-fabric-1.21.11-1.0.0.jar'));
    // 설정에서 끄면 런처가 넣은 파일 제거
    await core.ensure(inst, gd);
    assert.ok(fs.existsSync(path.join(md, 'allcapes-fabric-1.21.11.jar')));
    await core.ensure({ ...inst, capes: false, damoonCore: false }, gd);
    assert.ok(!fs.existsSync(path.join(md, 'allcapes-fabric-1.21.11.jar')) && !fs.existsSync(path.join(md, 'damoon-core-fabric-1.21.11.jar')));
    srv.close();
    delete process.env.DAMOON_CORE_URL;
    n++; console.log('✓ Damoon Core + 모든 망토 자동 설치/끄기');
  }

  {
    // 1.7 애니메이션: 다문 코어 설정만 바꾸고, 다른 모드는 설치하지 않음 (예전에 넣은 모드는 치움)
    const oldanim = require('../src/core/oldanim');
    const gd = path.join(process.env.DAMOON_HOME, 'oldanim-test');
    const md = path.join(gd, 'mods');
    fs.mkdirSync(md, { recursive: true });
    const manifestFile = path.join(md, '.damoon-mods.json');
    const readMan = () => { try { return JSON.parse(fs.readFileSync(manifestFile, 'utf8')); } catch { return {}; } };

    // 다문 코어: 설정 파일에 on.oldanim을 쓰되 다른 줄은 그대로
    const props = oldanim.propsFile(gd);
    fs.mkdirSync(path.dirname(props), { recursive: true });
    fs.writeFileSync(props, '#Damoon Client\non.zoom=true\nset.zoom.level=4\n');
    let p = await oldanim.ensure({ mc: '1.21.11', loader: 'fabric' }, gd, { core: true });
    assert.deepStrictEqual(p, { oldAnimApplied: true });
    assert.strictEqual(oldanim.getProp(props, 'on.oldanim'), 'true');
    assert.strictEqual(oldanim.getProp(props, 'set.zoom.level'), '4');
    // 게임 안에서 끈 값은 런처 설정이 그대로면 덮어쓰지 않음
    oldanim.setProp(props, 'on.oldanim', 'false');
    p = await oldanim.ensure({ mc: '1.21.11', loader: 'fabric', oldAnimApplied: true }, gd, { core: true });
    assert.deepStrictEqual(p, {});
    assert.strictEqual(oldanim.getProp(props, 'on.oldanim'), 'false');
    // 런처에서 끄면 끔
    oldanim.setProp(props, 'on.oldanim', 'true');
    p = await oldanim.ensure({ mc: '1.21.11', loader: 'fabric', oldAnim: false, oldAnimApplied: true }, gd, { core: true });
    assert.strictEqual(oldanim.getProp(props, 'on.oldanim'), 'false');
    assert.strictEqual(p.oldAnimApplied, false);

    // 예전 런처(1.5.0)가 넣었던 모드: 런처가 넣은 파일만 치우고, 다른 모드(Fabric API)는 남김
    for (const f of ['sword-blocking-2.1.jar', 'somelib-1.jar', 'fabric-api-1.jar']) fs.writeFileSync(path.join(md, f), 'x');
    fs.writeFileSync(manifestFile, JSON.stringify({
      SWB: { title: 'Sword Blocking', slug: 'sword-blocking', filename: 'sword-blocking-2.1.jar', enabled: true },
      LIB: { title: 'lib', slug: 'lib', filename: 'somelib-1.jar', enabled: true },
      P7dR8mSH: { title: 'Fabric API', slug: 'fabric-api', filename: 'fabric-api-1.jar', enabled: true },
    }));
    const old = { slug: 'sword-blocking', title: 'Sword Blocking', files: ['sword-blocking-2.1.jar', 'somelib-1.jar'], mc: '1.20.1', loader: 'fabric' };
    const logs = [];
    p = await oldanim.ensure({ mc: '1.20.1', loader: 'fabric', oldAnimMod: old }, gd, { onLog: s => logs.push(s) });
    assert.deepStrictEqual(p, { oldAnimMod: null });
    assert.ok(!fs.existsSync(path.join(md, 'sword-blocking-2.1.jar')) && !fs.existsSync(path.join(md, 'somelib-1.jar')));
    assert.ok(fs.existsSync(path.join(md, 'fabric-api-1.jar')));
    assert.ok(!readMan().SWB && !readMan().LIB && readMan().P7dR8mSH);
    assert.ok(logs.some(l => /치웠습니다/.test(l)));
    // 코어가 없는 조합(바닐라 등)에서는 아무것도 받지 않음
    const before = fs.readdirSync(md).sort();
    p = await oldanim.ensure({ mc: '1.21.11', loader: 'vanilla' }, gd);
    assert.deepStrictEqual(p, {});
    p = await oldanim.ensure({ mc: '1.21.11', loader: 'vanilla', oldAnimApplied: true }, gd);
    assert.deepStrictEqual(p, { oldAnimApplied: undefined });
    assert.deepStrictEqual(fs.readdirSync(md).sort(), before);
    assert.ok(!('install' in oldanim) && !('CANDIDATES' in oldanim));
    // 안내: 코어 / 없음
    assert.deepStrictEqual(await oldanim.info({ mc: '1.21.1', loader: 'fabric' }, true), { method: 'core' });
    assert.deepStrictEqual(await oldanim.info({ mc: '1.21.11', loader: 'vanilla' }, false), { method: 'none' });
    n++; console.log('✓ 1.7 애니메이션: 다문 코어 설정만, 예전에 넣은 모드는 치움');
  }

  {
    // 모드 jar 정보 읽기: 가진 모드 / 꼭 필요한 모드 (안에 든 jar 포함)
    const AdmZip = require('adm-zip');
    const inner = new AdmZip();
    inner.addFile('fabric.mod.json', Buffer.from(JSON.stringify({ id: 'cloth-config', provides: ['cloth-basic-math'] })));
    const fab = new AdmZip();
    fab.addFile('fabric.mod.json', Buffer.from(JSON.stringify({ id: 'moreculling', depends: { minecraft: '>=1.20', 'cloth-config': '*' } })));
    fab.addFile('META-INF/jars/cloth.jar', inner.toBuffer());
    let info = mods.readModInfo(fab.toBuffer());
    assert.deepStrictEqual(info.ids.sort(), ['cloth-basic-math', 'cloth-config', 'moreculling']);
    assert.deepStrictEqual(info.deps.sort(), ['cloth-config', 'minecraft']);
    const forge = new AdmZip();
    forge.addFile('META-INF/mods.toml', Buffer.from('modLoader="javafml"\n[[mods]]\nmodId="embeddium"\n[[dependencies.embeddium]]\n    modId="forge"\n    mandatory=true\n[[dependencies.embeddium]]\n    modId="oculus"\n    mandatory=false\n[[dependencies.embeddium]]\n    modId="somelib"\n    type="required"\n'));
    info = mods.readModInfo(forge.toBuffer());
    assert.deepStrictEqual(info.ids, ['embeddium']);
    assert.deepStrictEqual(info.deps, ['forge', 'somelib']);
    assert.deepStrictEqual(mods.readModInfo(Buffer.from('jar 아님')), { ids: [], deps: [] });
    n++; console.log('✓ 모드 jar 에서 가진 모드·필요한 모드 읽기');
  }

  fs.rmSync(process.env.DAMOON_HOME, { recursive: true, force: true });
  console.log(`\n${n}개 테스트 통과`);
})().catch(e => { console.error(e); process.exit(1); });
