'use strict';
const { app, BrowserWindow, ipcMain, shell, dialog, safeStorage } = require('electron');
const path = require('path');
const fs = require('fs');
const { P, ensureDir } = require('./src/core/paths');
const versions = require('./src/core/versions');
const instances = require('./src/core/instances');
const mods = require('./src/core/mods');
const oldanim = require('./src/core/oldanim');
const damooncore = require('./src/core/damooncore');
const auth = require('./src/core/auth');
const skins = require('./src/core/skins');
const official = require('./src/core/official');
const { recommendedMemory } = require('./src/core/optimize');
const os = require('os');

let win;
const running = new Map(); // instanceId → child process
let loginCancelled = false;
let loginWin = null; // Microsoft 로그인 창

/* ---------- 설정 / 계정 ---------- */
function readSettings() {
  try { return JSON.parse(fs.readFileSync(P.settings, 'utf8')); } catch { return {}; }
}
function writeSettings(s) { ensureDir(P.root); fs.writeFileSync(P.settings, JSON.stringify(s, null, 2)); }
// 개발자용: 승인받은 Azure 앱 ID가 환경 변수에 있으면 디바이스 코드 방식으로 로그인
function loginClientId() { return process.env.DAMOON_MS_CLIENT_ID || ''; }
// 예전(디바이스 코드 방식)에 로그인한 계정의 토큰 갱신용
function clientId() { return process.env.DAMOON_MS_CLIENT_ID || readSettings().msClientId || ''; }

/* ---------- Microsoft 로그인 창 (아이디·비밀번호는 Microsoft 페이지에만 입력) ---------- */
function liveLoginWindow() {
  return new Promise((resolve, reject) => {
    if (loginWin && !loginWin.isDestroyed()) loginWin.close();
    const w = new BrowserWindow({
      parent: win, modal: true, width: 520, height: 700, title: 'Microsoft 로그인',
      autoHideMenuBar: true, backgroundColor: '#ffffff',
      // 메모리 전용 세션: 로그인 쿠키를 디스크에 남기지 않음 (다른 계정 추가도 쉬움)
      webPreferences: { partition: 'damoon-login', contextIsolation: true, nodeIntegration: false, sandbox: true },
    });
    loginWin = w;
    let finished = false;
    const finish = (result) => {
      if (finished) return;
      finished = true;
      if (!w.isDestroyed()) w.close();
      if (result.code) resolve(result.code); else reject(new Error(result.error));
    };
    const check = (e, url) => {
      const r = auth.parseLiveRedirect(url);
      if (!r) return;
      if (e && e.preventDefault) e.preventDefault();
      finish(r);
    };
    w.webContents.on('will-redirect', check);
    w.webContents.on('will-navigate', check);
    w.webContents.on('did-navigate', check);
    w.webContents.on('did-fail-load', (_e, _c, _d, url) => check(null, url));
    w.webContents.setWindowOpenHandler(({ url }) => { if (/^https:\/\//.test(url)) shell.openExternal(url); return { action: 'deny' }; });
    w.on('closed', () => { if (loginWin === w) loginWin = null; finish({ error: '로그인 창을 닫았습니다.' }); });
    w.loadURL(auth.liveAuthorizeUrl()).catch(() => {}); // 리디렉션을 막으면 로드가 '중단'으로 끝나는 것은 정상
  });
}

const crypt = {
  encrypt: s => safeStorage.isEncryptionAvailable() ? 'enc:' + safeStorage.encryptString(s).toString('base64') : 'b64:' + Buffer.from(s).toString('base64'),
  decrypt: s => s.startsWith('enc:') ? safeStorage.decryptString(Buffer.from(s.slice(4), 'base64')) : Buffer.from(s.slice(4), 'base64').toString(),
};
let accounts = null;
function accountsData() { if (!accounts) accounts = auth.load(crypt); return accounts; }
function publicAccounts() {
  const d = accountsData();
  return {
    selected: d.selected,
    // 정품 계정으로 한 번이라도 로그인했는지 (오프라인 계정은 그 뒤에만 만들 수 있음)
    ownerVerified: ownerVerified(),
    accounts: d.accounts.map(a => ({
      uuid: a.uuid, name: a.name, type: auth.isOffline(a) ? 'offline' : 'microsoft',
      skinModel: a.skinModel === 'slim' ? 'slim' : 'classic', hasSkin: auth.isOffline(a) && skins.has(a.uuid),
    })),
  };
}
function ownerVerified() {
  return !!readSettings().ownerVerified || accountsData().accounts.some(a => !auth.isOffline(a));
}
function offlineOf(uuid) {
  const a = accountsData().accounts.find(x => x.uuid === uuid);
  if (!a) throw new Error('계정을 찾을 수 없어요.');
  if (!auth.isOffline(a)) throw new Error('스킨 올리기는 오프라인 계정만 할 수 있어요. Microsoft 계정 스킨은 마인크래프트 공식 사이트에서 바꿔 주세요.');
  return a;
}

/* ---------- 창 ---------- */
function createWindow() {
  win = new BrowserWindow({
    width: 1180, height: 760, minWidth: 940, minHeight: 620,
    backgroundColor: '#0d0f14', title: 'Damoon Client',
    autoHideMenuBar: true,
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  win.loadFile(path.join(__dirname, 'src', 'renderer', 'index.html'));
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https:\/\//.test(url)) shell.openExternal(url); return { action: 'deny' }; });
}

const send = (ch, data) => win && !win.isDestroyed() && win.webContents.send(ch, data);
const handle = (ch, fn) => ipcMain.handle(ch, async (_e, ...a) => {
  try { return { ok: true, data: await fn(...a) }; } catch (e) { return { ok: false, error: e.message }; }
});

/* ---------- IPC ---------- */
handle('app:info', () => ({ root: P.root, totalMemMb: Math.floor(os.totalmem() / 1048576), platform: process.platform, arch: process.arch }));
handle('versions:list', (snap) => versions.listVersions({ includeSnapshots: !!snap }));
handle('loaders:available', (mc) => instances.availableLoaders(mc));
handle('core:supported', () => require('./src/core/damooncore').supportedList());

handle('instances:list', () => instances.list().map(i => ({ ...i, running: running.has(i.id) })));
handle('instances:create', (o) => instances.create(o));
handle('instances:update', (id, patch) => instances.update(id, patch));
handle('instances:remove', (id) => { if (running.has(id)) throw new Error('실행 중인 인스턴스는 삭제할 수 없습니다.'); instances.remove(id); });
handle('instances:openFolder', (id, sub) => { const d = ensureDir(path.join(P.instanceDir(id), sub || '')); shell.openPath(d); });
handle('instances:recommendedMemory', (mc) => recommendedMemory(mc));
handle('instances:oldAnimInfo', (id) => {
  const i = instances.get(id);
  return oldanim.info(i, !!damooncore.coreFile(i.loader, i.mc) && i.damoonCore !== false);
});

const instCtx = (id) => { const i = instances.get(id); return { gameDir: P.instanceDir(id), mc: i.mc, loader: i.loader }; };
handle('mods:list', (id) => mods.list(P.instanceDir(id)));
handle('mods:search', (id, q, offset) => { const c = instCtx(id); return mods.search(q, c.mc, c.loader, offset); });
handle('mods:install', (id, project) => mods.install(project, { ...instCtx(id), onLog: s => send('log', { id, text: s + '\n' }) }));
handle('mods:toggle', (id, file) => mods.toggle(P.instanceDir(id), file));
handle('mods:remove', (id, file) => mods.remove(P.instanceDir(id), file));
handle('mods:optimize', (id) => mods.installOptimizationPack({ ...instCtx(id), onLog: s => send('log', { id, text: s + '\n' }) }));
handle('mods:updateAll', (id) => mods.updateAll({ ...instCtx(id), onLog: s => send('log', { id, text: s + '\n' }) }));
handle('mods:addLocal', async (id) => {
  const r = await dialog.showOpenDialog(win, { title: '모드 파일 선택', properties: ['openFile', 'multiSelections'], filters: [{ name: 'Mod', extensions: ['jar'] }] });
  if (!r.canceled) mods.addLocal(P.instanceDir(id), r.filePaths);
  return r.filePaths?.length || 0;
});
handle('mods:addPaths', (id, paths) => { mods.addLocal(P.instanceDir(id), paths || []); });

handle('settings:get', () => ({ ...readSettings(), msClientId: clientId() }));
handle('settings:set', (patch) => { writeSettings({ ...readSettings(), ...patch }); });

handle('accounts:list', () => publicAccounts());
handle('accounts:select', (uuid) => { const d = accountsData(); d.selected = uuid; auth.save(d, crypt); return publicAccounts(); });
handle('accounts:remove', (uuid) => {
  const d = accountsData();
  if (auth.isOffline(d.accounts.find(a => a.uuid === uuid))) skins.remove(uuid);
  d.accounts = d.accounts.filter(a => a.uuid !== uuid);
  if (d.selected === uuid) d.selected = d.accounts[0]?.uuid || null;
  auth.save(d, crypt); return publicAccounts();
});
handle('accounts:login', async () => {
  loginCancelled = false;
  const cid = loginClientId();
  let ms, kind;
  if (cid) {
    const dc = await auth.startDeviceLogin(cid);
    send('login:code', { code: dc.user_code, url: dc.verification_uri });
    ms = await auth.pollDeviceLogin(cid, dc, () => loginCancelled);
    kind = 'azure';
  } else {
    const code = await liveLoginWindow();
    send('login:status', '마인크래프트 계정을 확인하는 중…');
    ms = await auth.liveExchange(code);
    kind = 'live';
  }
  const mc = await auth.msToMinecraft(ms.access_token, kind);
  const d = accountsData();
  d.accounts = [...d.accounts.filter(a => a.uuid !== mc.uuid), { ...mc, refreshToken: ms.refresh_token, authType: kind }];
  d.selected = mc.uuid;
  auth.save(d, crypt);
  if (!readSettings().ownerVerified) writeSettings({ ...readSettings(), ownerVerified: true });
  return publicAccounts();
});
// 오프라인 계정 추가 (닉네임만)
handle('accounts:addOffline', (name) => {
  if (!ownerVerified()) throw new Error('오프라인 계정은 마인크래프트를 산 Microsoft 계정으로 한 번 로그인한 뒤에 만들 수 있어요.');
  const acc = auth.offlineAccount(name);
  const d = accountsData();
  const old = d.accounts.find(a => a.uuid === acc.uuid);
  d.accounts = [...d.accounts.filter(a => a.uuid !== acc.uuid), old ? { ...acc, skinModel: old.skinModel || 'classic' } : acc];
  d.selected = acc.uuid;
  auth.save(d, crypt);
  return publicAccounts();
});
// 오프라인 계정 스킨: dataUrl = 64x64 PNG data URL / null = 기본 스킨으로 / false = 그대로, model = classic | slim
handle('accounts:setSkin', (uuid, dataUrl, model) => {
  const a = offlineOf(uuid);
  if (dataUrl === null) skins.remove(uuid);
  else if (typeof dataUrl === 'string') skins.save(uuid, dataUrl); // false 면 그림은 그대로 (팔 모양만 바꿈)
  if (model === 'slim' || model === 'classic') a.skinModel = model;
  auth.save(accountsData(), crypt);
  return publicAccounts();
});
handle('accounts:skin', (uuid) => skins.read(uuid));
handle('accounts:cancelLogin', () => {
  loginCancelled = true;
  if (loginWin && !loginWin.isDestroyed()) loginWin.close();
});
handle('shell:open', (url) => { if (/^https:\/\//.test(url)) shell.openExternal(url); });

handle('game:play', async (id, opts = {}) => {
  if (running.has(id)) throw new Error('이미 실행 중입니다.');
  const d = accountsData();
  let acc = d.accounts.find(a => a.uuid === d.selected);
  if (!acc) throw new Error('먼저 오른쪽 위에서 계정을 추가하세요.');
  if (auth.isOffline(acc)) {
    if (!instances.offlinePlayable(instances.get(id))) throw new Error(instances.OFFLINE_NEEDS_CORE);
    acc = { ...acc, accessToken: '0', skinFile: skins.has(acc.uuid) ? P.skin(acc.uuid) : null };
  } else {
    acc = await auth.ensureFresh(acc, clientId());
    d.accounts = d.accounts.map(a => a.uuid === acc.uuid ? acc : a);
    auth.save(d, crypt);
  }

  running.set(id, null);
  send('game:state', { id, state: 'preparing' });
  try {
    const child = await instances.play(id, acc, {
      verify: !!opts.verify,
      onProgress: p => send('progress', { id, ...p }),
      onLog: text => send('log', { id, text }),
      onExit: code => { running.delete(id); send('game:state', { id, state: 'stopped', code }); },
    });
    running.set(id, child);
    send('game:state', { id, state: 'running' });
    if (readSettings().hideOnLaunch) win.minimize();
  } catch (e) {
    running.delete(id);
    send('game:state', { id, state: 'stopped', error: e.message });
    throw e;
  }
});
handle('game:kill', (id) => { const c = running.get(id); if (c) c.kill(); });

// 로그인 없이: 공식 Minecraft Launcher에 프로필로 추가
handle('game:exportOfficial', async (id) => {
  if (running.has(id)) throw new Error('준비 중이거나 실행 중입니다.');
  running.set(id, null);
  send('game:state', { id, state: 'preparing' });
  try {
    return await official.exportToOfficial(id, {
      onProgress: p => send('progress', { id, ...p }),
      onLog: text => send('log', { id, text }),
    });
  } finally {
    running.delete(id);
    send('game:state', { id, state: 'stopped' });
  }
});

app.whenReady().then(() => {
  const custom = readSettings().dataDir;
  if (custom) P.setRoot(custom);
  ensureDir(P.root);
  createWindow();
  app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});
app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
