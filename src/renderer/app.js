'use strict';
/* Damoon Client – 화면 로직 */
const D = window.damoon;
const $ = (s) => document.querySelector(s);
const el = (tag, props = {}, ...kids) => {
  const e = Object.assign(document.createElement(tag), props);
  for (const k of kids) if (k != null) e.append(k);
  return e;
};
const LOADER_NAMES = { vanilla: '바닐라', fabric: 'Fabric', quilt: 'Quilt', forge: 'Forge', neoforge: 'NeoForge', 'legacy-fabric': 'Legacy Fabric' };
const headUrl = (uuid) => `https://mc-heads.net/avatar/${uuid}/32`;

const state = { instances: [], current: null, logs: {}, info: null, accounts: { accounts: [] }, search: { q: '', offset: 0 }, core: [] };
const coreFor = (mc, loader) => state.core.find(c => c.mc === mc && (!loader || c.loader === loader));

function toast(msg, err = false) {
  const t = $('#toast');
  t.textContent = msg; t.className = 'toast' + (err ? ' err' : ''); t.hidden = false;
  clearTimeout(toast._t); toast._t = setTimeout(() => (t.hidden = true), err ? 7000 : 3000);
}
async function guard(fn) { try { return await fn(); } catch (e) { toast(e.message, true); } }
const cur = () => state.instances.find(i => i.id === state.current);

/* ---------------- 인스턴스 목록 ---------------- */
async function loadInstances(selectId) {
  state.instances = await D.instances.list();
  if (selectId) state.current = selectId;
  if (!state.instances.find(i => i.id === state.current)) state.current = state.instances[0]?.id || null;
  renderSide();
  renderMain();
}

function renderSide() {
  const ul = $('#inst-list');
  ul.replaceChildren(...state.instances.map(i => {
    const li = el('li', { className: i.id === state.current ? 'on' : '' },
      el('div', { className: 'inst-icon', textContent: i.mc.replace(/^1\./, '') }),
      el('div', { className: 'inst-meta' }, el('b', { textContent: i.name }), el('small', { textContent: `${i.mc} · ${LOADER_NAMES[i.loader]}` })),
      i.running ? el('span', { className: 'dot', title: '실행 중' }) : null);
    li.onclick = () => { state.current = i.id; renderSide(); renderMain(); };
    return li;
  }));
}

function renderMain() {
  const i = cur();
  $('#empty').hidden = !!i;
  $('#inst').hidden = !i;
  if (!i) return;
  $('#inst-name').textContent = i.name;
  const b = [el('span', { className: 'badge gold', textContent: i.mc }), el('span', { className: 'badge', textContent: LOADER_NAMES[i.loader] + (i.loaderVersion && i.loader !== 'vanilla' ? ' ' + i.loaderVersion : '') })];
  if (i.optimize) b.push(el('span', { className: 'badge', textContent: '⚡ 최적화' }));
  if (i.damoonCore !== false && coreFor(i.mc, i.loader)) b.push(el('span', { className: 'badge core', textContent: '✦ Damoon Core' }));
  $('#badges').replaceChildren(...b);
  setPlayButton(i.running ? 'running' : 'idle');
  $('#log').textContent = state.logs[i.id] || '';
  const modTabs = i.loader !== 'vanilla';
  for (const t of ['mods', 'browse']) $(`#tabs [data-tab="${t}"]`).hidden = !modTabs;
  if (state.shownFor !== i.id) { $('#results').replaceChildren(); $('#search').value = ''; state.shownFor = i.id; }
  let tab = state.tab || (modTabs ? 'mods' : 'config');
  if (!modTabs && (tab === 'mods' || tab === 'browse')) tab = 'config';
  showTab(tab);
  fillConfig(i);
}

function showTab(name) {
  state.tab = name;
  for (const btn of document.querySelectorAll('#tabs button')) btn.classList.toggle('on', btn.dataset.tab === name);
  for (const t of document.querySelectorAll('.tab')) t.hidden = t.id !== 'tab-' + name;
  if (name === 'mods') loadMods();
  if (name === 'browse' && !$('#results').children.length) doSearch(true);
  if (name === 'log') $('#tab-log').scrollTop = 1e9;
}
document.querySelectorAll('#tabs button').forEach(b => (b.onclick = () => showTab(b.dataset.tab)));

/* ---------------- 플레이 ---------------- */
function setPlayButton(s) {
  const btn = $('#btn-play');
  btn.disabled = s === 'preparing';
  btn.classList.toggle('stop', s === 'running');
  btn.textContent = s === 'running' ? '종료' : s === 'preparing' ? '준비 중…' : '플레이';
  $('#progress').hidden = s !== 'preparing';
  $('#btn-official').hidden = s !== 'idle';
}

async function play(verify = false) {
  const i = cur(); if (!i) return;
  if (i.running) return guard(() => D.kill(i.id));
  if (!state.accounts.selected) {
    // 로그인 안 했으면 공식 런처 방식으로 안내
    if (confirm('로그인된 계정이 없어요.\n\n공식 마인크래프트 런처로 플레이할까요?\n(로그인은 공식 런처 계정을 사용합니다)\n\n취소를 누르면 Microsoft 계정이나 오프라인 계정을 추가할 수 있어요.')) return playOfficial();
    return openLogin();
  }
  state.logs[i.id] = '';
  setPlayButton('preparing');
  await guard(() => D.play(i.id, { verify }));
}
async function playOfficial() {
  const i = cur(); if (!i || i.running) return;
  state.logs[i.id] = '';
  setPlayButton('preparing');
  const r = await guard(() => D.exportOfficial(i.id));
  if (r) { $('#official-name').textContent = r.profileName; $('#dlg-official').showModal(); }
}
$('#btn-official').onclick = playOfficial;
$('#official-close').onclick = () => $('#dlg-official').close();
$('#btn-play').onclick = () => play(false);
$('#btn-verify').onclick = () => play(true);

D.on('progress', p => {
  if (p.id && p.id !== state.current) return;
  const pct = p.total ? Math.round((p.done / p.total) * 100) : 0;
  $('#bar').style.width = pct + '%';
  $('#progress-text').textContent = `${p.label} ${p.done}/${p.total}`;
});
D.on('log', ({ id, text }) => {
  state.logs[id] = ((state.logs[id] || '') + text).slice(-200000);
  if (id === state.current) {
    const log = $('#log'); log.textContent = state.logs[id];
    const tab = $('#tab-log'); if (!tab.hidden) tab.scrollTop = tab.scrollHeight;
  }
});
D.on('game:state', async ({ id, state: s, code, error }) => {
  const inst = state.instances.find(x => x.id === id);
  if (inst) inst.running = s === 'running';
  if (id === state.current) setPlayButton(s === 'stopped' ? 'idle' : s);
  if (s === 'stopped' && code && code !== 0) toast(`게임이 오류 코드 ${code}로 종료되었습니다. 로그 탭을 확인하세요.`, true);
  if (error) toast(error, true);
  if (s !== 'preparing') await loadInstances();
});

/* ---------------- 모드 ---------------- */
async function loadMods() {
  const i = cur(); if (!i || i.loader === 'vanilla') return;
  const mods = await guard(() => D.mods.list(i.id)) || [];
  const f = $('#mod-filter').value.trim().toLowerCase();
  const shown = mods.filter(m => !f || m.title.toLowerCase().includes(f));
  $('#mod-list').replaceChildren(...(shown.length ? shown.map(m => {
    const sw = el('button', { className: 'switch' + (m.enabled ? ' on' : ''), title: m.enabled ? '끄기' : '켜기' });
    sw.onclick = () => guard(async () => { await D.mods.toggle(i.id, m.file); loadMods(); });
    const del = el('button', { className: 'icon-btn', textContent: '🗑', title: '삭제' });
    del.onclick = () => guard(async () => { if (confirm(`${m.title} 을(를) 삭제할까요?`)) { await D.mods.remove(i.id, m.file); loadMods(); } });
    return el('li', { className: m.enabled ? '' : 'off' },
      el('div', { className: 't' }, el('b', { textContent: m.title }), el('small', { textContent: m.version || m.file })), sw, del);
  }) : [el('li', {}, el('div', { className: 't' }, el('small', { textContent: '설치된 모드가 없습니다. ⚡ 최적화 팩을 설치하거나 "모드 찾기"에서 추가하세요.' })))]));
}
$('#mod-filter').oninput = loadMods;

async function busy(btn, fn) {
  const t = btn.textContent; btn.disabled = true; btn.textContent = '처리 중…';
  try { return await fn(); } finally { btn.disabled = false; btn.textContent = t; }
}
$('#btn-optimize').onclick = (e) => guard(() => busy(e.target, async () => {
  const done = await D.mods.optimize(state.current);
  toast(done.length ? `최적화 모드 ${done.length}개 설치: ${done.join(', ')}` : '이 버전/로더에 맞는 새 최적화 모드가 없습니다.');
  loadMods();
}));
$('#btn-update').onclick = (e) => guard(() => busy(e.target, async () => {
  const n = await D.mods.updateAll(state.current); toast(n ? `${n}개 모드 업데이트` : '모두 최신입니다.'); loadMods();
}));
$('#btn-addfile').onclick = () => guard(async () => { const n = await D.mods.addLocal(state.current); if (n) { toast(`${n}개 추가`); loadMods(); } });
$('#btn-modfolder').onclick = () => guard(() => D.instances.openFolder(state.current, 'mods'));

const drop = $('#drop');
['dragenter', 'dragover'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.add('over'); }));
['dragleave', 'drop'].forEach(ev => drop.addEventListener(ev, e => { e.preventDefault(); drop.classList.remove('over'); }));
drop.addEventListener('drop', e => guard(async () => {
  const files = [...e.dataTransfer.files].filter(f => f.name.endsWith('.jar'));
  if (!files.length) return;
  await D.mods.addFiles(state.current, files); toast(`${files.length}개 추가`); loadMods();
}));

/* ---------------- 모드 찾기 (Modrinth) ---------------- */
let searchTimer;
$('#search').oninput = () => { clearTimeout(searchTimer); searchTimer = setTimeout(() => doSearch(true), 350); };
$('#btn-more').onclick = () => doSearch(false);

async function doSearch(reset) {
  const i = cur(); if (!i) return;
  if (reset) { state.search = { q: $('#search').value.trim(), offset: 0 }; $('#results').replaceChildren(); }
  $('#browse-hint').textContent = `${i.mc} · ${LOADER_NAMES[i.loader]} 호환 모드만 표시됩니다.`;
  const r = await guard(() => D.mods.search(i.id, state.search.q, state.search.offset));
  if (!r) return;
  state.search.offset += r.hits.length;
  $('#results').append(...r.hits.map(h => {
    const btn = el('button', { textContent: '설치' });
    btn.onclick = () => guard(() => busy(btn, async () => { await D.mods.install(i.id, h.slug); btn.textContent = '설치됨 ✓'; toast(`${h.title} 설치 완료`); }).then(() => { btn.disabled = true; btn.textContent = '설치됨 ✓'; }));
    const img = el('img', { alt: '' }); if (h.icon) img.src = h.icon;
    return el('li', {}, img,
      el('div', { className: 't' }, el('b', { textContent: h.title }), el('small', { textContent: `${h.description} · ⬇ ${h.downloads.toLocaleString()}` })), btn);
  }));
  $('#btn-more').hidden = state.search.offset >= r.total || !r.hits.length;
  if (!r.total) $('#browse-hint').textContent = '검색 결과가 없습니다.';
}

/* ---------------- 인스턴스 설정 ---------------- */
function fillConfig(i) {
  const f = $('#config-form');
  f.name.value = i.name;
  f.memoryMb.max = Math.max(2048, Math.floor((state.info?.totalMemMb || 8192) * 0.75 / 512) * 512);
  f.memoryMb.value = i.memoryMb;
  $('#mem-out').textContent = (i.memoryMb / 1024).toFixed(1) + ' GB';
  f.width.value = i.width || ''; f.height.value = i.height || '';
  f.server.value = i.server || ''; f.jvmArgs.value = i.jvmArgs || ''; f.javaPath.value = i.javaPath || '';
  f.optimize.checked = !!i.optimize;
  f.damoonCore.checked = i.damoonCore !== false;
  f.capes.checked = i.capes !== false;
  $('#core-row').hidden = $('#capes-row').hidden = !coreFor(i.mc, i.loader);
  f.oldAnim.checked = i.oldAnim !== false;
  oldAnimHint(i);
  D.instances.recommendedMemory(i.mc).then(r => { $('#mem-hint').textContent = `권장: ${(r / 1024).toFixed(1)} GB (시스템 ${(state.info.totalMemMb / 1024).toFixed(0)} GB)`; });
}
// 1.7 애니메이션을 이 인스턴스에서 어떻게 켜는지 안내
const OLDANIM_MODS = {
  animations: 'OverflowAnimations', oldcombatmod: 'OldCombatMod', 'sword-blocking': 'Sword Blocking',
  'bring-blocking-back': 'Bring Blocking Back', swordblock: 'SwordBlock', 'ancient-animations': 'Ancient Animations',
  'older-animations': 'Older Animations',
};
function oldAnimHint(i) {
  const hint = $('#oldanim-hint'), box = $('#config-form').oldAnim;
  hint.classList.remove('off');
  if (i.loader === 'vanilla') {
    box.disabled = true;
    hint.textContent = '바닐라에는 모드를 넣을 수 없어요. Fabric 같은 모드로더를 쓰면 켤 수 있어요.';
    hint.classList.add('off');
    return;
  }
  box.disabled = false;
  hint.textContent = '이 버전에서 쓸 방법을 확인하는 중…';
  D.instances.oldAnimInfo(i.id).then(r => {
    if (state.current !== i.id) return;
    if (r.method === 'core') hint.textContent = '다문 코어에 들어 있는 1.7 애니메이션을 씁니다 (게임 안 오른쪽 Shift 메뉴에서 자세히 설정).';
    else if (r.method === 'mod') hint.textContent = `실행할 때 ${OLDANIM_MODS[r.slug] || r.slug} 모드를 자동으로 설치합니다 (화면만 바뀌는 클라이언트 모드).`;
    else { hint.textContent = `${i.mc} ${LOADER_NAMES[i.loader] || i.loader}용 1.7 애니메이션 모드가 아직 없어요. 다문 코어가 들어가는 버전(Forge 1.8.9, Fabric 1.21.1·1.21.11)에서는 바로 쓸 수 있어요.`; hint.classList.add('off'); }
  }).catch(() => { if (state.current === i.id) hint.textContent = '인터넷 연결이 없어 확인하지 못했어요. 실행할 때 다시 확인합니다.'; });
}
$('#config-form').memoryMb.oninput = (e) => { $('#mem-out').textContent = (e.target.value / 1024).toFixed(1) + ' GB'; };
$('#config-form').onsubmit = (e) => guard(async () => {
  e.preventDefault();
  const f = e.target;
  await D.instances.update(state.current, {
    name: f.name.value.trim() || cur().name, memoryMb: +f.memoryMb.value,
    width: +f.width.value || 0, height: +f.height.value || 0,
    server: f.server.value.trim(), jvmArgs: f.jvmArgs.value.trim(), javaPath: f.javaPath.value.trim(), optimize: f.optimize.checked, damoonCore: f.damoonCore.checked, capes: f.capes.checked, oldAnim: f.oldAnim.checked,
  });
  toast('저장했습니다.'); loadInstances();
});
$('#btn-folder').onclick = () => guard(() => D.instances.openFolder(state.current));
$('#btn-delete').onclick = () => guard(async () => {
  const i = cur();
  if (!confirm(`'${i.name}' 인스턴스를 삭제할까요?\n월드, 모드, 설정이 모두 삭제됩니다.`)) return;
  await D.instances.remove(i.id); state.current = null; loadInstances();
});

/* ---------------- 새 인스턴스 ---------------- */
const nw = { loader: 'vanilla', available: {} };
async function openNew() {
  $('#dlg-new').showModal();
  await fillVersions();
}
async function fillVersions() {
  const sel = $('#new-version');
  sel.replaceChildren(el('option', { textContent: '불러오는 중…' }));
  const list = await guard(() => D.versions($('#new-snap').checked)) || [];
  sel.replaceChildren(...list.map(v => el('option', { value: v.id, textContent: v.id + (v.type === 'snapshot' ? ' (스냅샷)' : '') })));
  await refreshLoaders();
}
async function refreshLoaders() {
  const mc = $('#new-version').value;
  const box = $('#new-loaders');
  box.replaceChildren(el('small', { textContent: '로더 확인 중…' }));
  nw.available = await guard(() => D.loaders(mc)) || { vanilla: [{ version: mc }] };
  // Damoon Core가 있는 버전이면 그 로더를 기본 선택
  const core = coreFor(mc);
  const hint = $('#new-core-hint');
  if (core && nw.available[core.loader]?.length) {
    nw.loader = core.loader;
    hint.className = 'core-hint';
    hint.textContent = `✦ ${mc} ${LOADER_NAMES[core.loader]}: Damoon 메인 메뉴 · HUD · 줌 · 풀브라이트 자동 포함`;
  } else {
    hint.className = 'core-hint off';
    hint.textContent = `✦ Damoon Core(게임 안 기능)는 ${state.core.map(c => `${c.mc} ${LOADER_NAMES[c.loader]}`).join(', ')}에서 지원됩니다`;
  }
  const order = ['vanilla', 'fabric', 'forge', 'neoforge', 'quilt', 'legacy-fabric'];
  if (!nw.available[nw.loader]?.length) nw.loader = 'vanilla';
  box.replaceChildren(...order.filter(k => k === 'vanilla' || k !== 'legacy-fabric' || nw.available[k]?.length).map(k => {
    const ok = !!nw.available[k]?.length;
    const c = el('button', { type: 'button', className: 'chip' + (k === nw.loader ? ' on' : ''), textContent: LOADER_NAMES[k], disabled: !ok, title: ok ? '' : `${mc}에서 사용할 수 없음` });
    c.onclick = () => { nw.loader = k; refreshLoaderChips(); };
    return c;
  }));
  fillLoaderVersions();
}
function refreshLoaderChips() {
  for (const c of $('#new-loaders').children) c.classList.toggle('on', c.textContent === LOADER_NAMES[nw.loader]);
  fillLoaderVersions();
}
function fillLoaderVersions() {
  const sel = $('#new-loader-ver');
  const list = nw.available[nw.loader] || [];
  sel.disabled = nw.loader === 'vanilla';
  sel.replaceChildren(...(nw.loader === 'vanilla' ? [el('option', { textContent: '-' })] :
    [el('option', { value: '', textContent: '추천 (자동)' }), ...list.map(v => el('option', { value: v.version, textContent: v.version + (v.stable ? '' : ' (베타)') }))]));
  $('#new-opt').disabled = nw.loader === 'vanilla';
}
$('#new-version').onchange = refreshLoaders;
$('#new-snap').onchange = fillVersions;
$('#btn-new').onclick = openNew;
$('#btn-new-2').onclick = openNew;
$('#new-create').onclick = (e) => guard(async () => {
  e.preventDefault();
  const mc = $('#new-version').value;
  if (!mc) return;
  const inst = await D.instances.create({
    name: $('#new-name').value.trim() || undefined, mc, loader: nw.loader,
    loaderVersion: nw.loader === 'vanilla' ? null : ($('#new-loader-ver').value || null),
    optimize: nw.loader !== 'vanilla' && $('#new-opt').checked,
    oldAnim: $('#new-oldanim').checked,
  });
  $('#dlg-new').close(); $('#new-name').value = '';
  state.tab = null;
  await loadInstances(inst.id);
  toast(`'${inst.name}' 생성 완료 — 플레이를 누르면 필요한 파일을 자동으로 받습니다.`);
});

/* ---------------- 계정 ---------------- */
const skinCache = new Map(); // uuid → 올린 스킨 (data URL, 없으면 null)
let loginKind = 'microsoft';
const selectedAccount = () => state.accounts.accounts.find(x => x.uuid === state.accounts.selected);
const isOffline = (a) => a?.type === 'offline';

function loadImage(src) {
  return new Promise((ok, no) => { const i = new Image(); i.onload = () => ok(i); i.onerror = () => no(new Error('그림을 읽을 수 없어요.')); i.src = src; });
}
async function skinOf(uuid) {
  if (!skinCache.has(uuid)) skinCache.set(uuid, await D.accounts.skin(uuid).catch(() => null));
  return skinCache.get(uuid);
}
// 스킨에서 얼굴 + 모자 겹 잘라 내기
async function headFromSkin(dataUrl) {
  const img = await loadImage(dataUrl);
  const c = el('canvas', { width: 8, height: 8 });
  const g = c.getContext('2d');
  g.drawImage(img, 8, 8, 8, 8, 0, 0, 8, 8);
  g.drawImage(img, 40, 8, 8, 8, 0, 0, 8, 8);
  return c.toDataURL();
}
// 스킨을 안 올린 오프라인 계정 얼굴 (직접 그린 8x8 얼굴)
let defaultHeadUrl = null;
function defaultHead() {
  if (defaultHeadUrl) return defaultHeadUrl;
  const P = { h: '#3b2a1d', s: '#c99a7b', w: '#f4f4f4', e: '#3d5bb5', n: '#8f5a44', m: '#6b3d2e' };
  const rows = ['hhhhhhhh', 'hhhhhhhh', 'hssssssh', 'ssssssss', 'swessews', 'sssnnsss', 'ssmmmmss', 'ssssssss'];
  const c = el('canvas', { width: 8, height: 8 });
  const g = c.getContext('2d');
  rows.forEach((r, y) => [...r].forEach((k, x) => { g.fillStyle = P[k]; g.fillRect(x, y, 1, 1); }));
  return (defaultHeadUrl = c.toDataURL());
}
async function setHead(img, acc) {
  img.onerror = () => img.removeAttribute('src'); // 인터넷이 안 되면 빈 칸으로
  if (!acc) return img.removeAttribute('src');
  if (!isOffline(acc)) { img.src = headUrl(acc.uuid); return; }
  const skin = acc.hasSkin ? await skinOf(acc.uuid) : null;
  img.src = skin ? await headFromSkin(skin).catch(defaultHead) : defaultHead();
}

function renderAccount() {
  const a = selectedAccount();
  $('#acc-name').textContent = a ? a.name : '로그인';
  $('#acc-sub').textContent = a ? (isOffline(a) ? '오프라인 계정' : 'Microsoft 계정') : '클릭해서 계정 추가';
  setHead($('#acc-head'), a);
  $('#acc-list').replaceChildren(...state.accounts.accounts.map(x => {
    const img = el('img', { alt: '' });
    setHead(img, x);
    const kind = el('em', { className: 'kind' + (isOffline(x) ? ' offline' : ''), textContent: isOffline(x) ? '오프라인' : 'Microsoft' });
    let skin = null;
    if (isOffline(x)) {
      skin = el('button', { textContent: '스킨', title: '스킨 PNG 파일 올리기' });
      skin.onclick = () => guard(() => openSkin(x.uuid));
    }
    const use = el('button', { textContent: x.uuid === state.accounts.selected ? '사용 중' : '사용', disabled: x.uuid === state.accounts.selected });
    use.onclick = () => guard(async () => { state.accounts = await D.accounts.select(x.uuid); renderAccount(); });
    const rm = el('button', { className: 'danger', textContent: isOffline(x) ? '삭제' : '로그아웃' });
    rm.onclick = () => guard(async () => {
      if (isOffline(x) && !confirm(`오프라인 계정 '${x.name}'을(를) 지울까요?\n올린 스킨도 같이 지워져요.`)) return;
      state.accounts = await D.accounts.remove(x.uuid);
      skinCache.delete(x.uuid);
      renderAccount();
      if (loginKind === 'offline') loginIdle();
    });
    return el('div', { className: 'acc-row' }, img, el('span', { textContent: x.name }), kind, skin, use, rm);
  }));
}

function loginIdle() {
  document.querySelectorAll('#login-kind button').forEach(b => b.classList.toggle('on', b.dataset.kind === loginKind));
  if (loginKind === 'offline') return offlineForm();
  const btn = el('button', { className: 'primary', textContent: state.accounts.accounts.some(a => !isOffline(a)) ? '다른 Microsoft 계정 추가' : 'Microsoft로 로그인' });
  btn.onclick = startLogin;
  $('#login-body').replaceChildren(el('div', { className: 'off-form' }, btn,
    el('p', { className: 'hint' }, 'Microsoft 공식 로그인 창에 ', el('b', { textContent: '이메일과 비밀번호' }),
      '만 입력하면 돼요. 비밀번호는 Microsoft 창에만 입력되고 Damoon은 보거나 저장하지 않아요. (마인크래프트 자바 에디션을 산 계정이어야 해요)')));
}

// 오프라인 닉네임 검사 (런처 안쪽에서도 한 번 더 검사함)
function offlineNameProblem(v) {
  if (!v) return '';
  if (!/^[A-Za-z0-9_]*$/.test(v)) return '닉네임에는 영어, 숫자, 밑줄(_)만 쓸 수 있어요.';
  if (v.length < 3) return '닉네임은 3글자 이상이어야 해요.';
  return null;
}

function offlineForm() {
  const rules = el('ul', { className: 'rules' },
    el('li', { className: 'no', textContent: '정품 인증을 하는 서버(공식 서버, 대부분의 큰 서버)는 들어갈 수 없어요' }),
    el('li', { textContent: '정품 인증을 꺼 둔 서버(비정품 접속을 열어 둔 서버)는 들어갈 수 있어요' }),
    el('li', { className: 'no', textContent: '랜(LAN) 공개와 랜 월드 참가는 막혀 있어요' }),
    el('li', { textContent: '망토는 그대로 고를 수 있어요 (내 화면에 보여요)' }),
    el('li', { textContent: '스킨은 PNG 파일을 직접 올려서 써요' }),
    el('li', { textContent: '시간 제한 없이 플레이할 수 있어요' }),
    el('li', { className: 'info', textContent: '다문 코어가 들어가는 버전(1.8.9, 1.21.1, 1.21.11)에서 플레이할 수 있어요' }));
  if (!state.accounts.ownerVerified) {
    const go = el('button', { className: 'primary', textContent: 'Microsoft로 로그인하러 가기' });
    go.onclick = () => { loginKind = 'microsoft'; loginIdle(); };
    $('#login-body').replaceChildren(el('div', { className: 'off-form' },
      el('div', { className: 'notice', textContent: '오프라인 계정은 마인크래프트 자바 에디션을 산 Microsoft 계정으로 한 번 로그인한 뒤에 만들 수 있어요. 게임을 산 사람만 쓰도록 다른 런처들과 같은 방식으로 막아 두었어요.' }),
      go, rules));
    return;
  }
  const input = el('input', { placeholder: '닉네임 (영어·숫자·밑줄, 3~16글자)', maxLength: 16, spellcheck: false, autocomplete: 'off' });
  const add = el('button', { className: 'primary', textContent: '만들기' });
  const msg = el('small', { className: 'hint' });
  const check = () => {
    const v = input.value.trim();
    const p = offlineNameProblem(v);
    const dup = state.accounts.accounts.find(a => isOffline(a) && a.name === v);
    msg.textContent = p || (dup ? '이미 있는 계정이에요. 만들면 그 계정을 사용해요.' : '');
    msg.style.color = p ? 'var(--bad)' : '';
    add.disabled = p !== null;
  };
  input.oninput = check;
  input.onkeydown = (e) => { if (e.key === 'Enter' && !add.disabled) add.click(); };
  add.onclick = () => guard(async () => {
    const name = input.value.trim();
    state.accounts = await D.accounts.addOffline(name);
    renderAccount();
    input.value = ''; check();
    toast(`오프라인 계정 '${name}'을(를) 만들었어요. 목록의 '스킨' 버튼으로 스킨을 올릴 수 있어요.`);
  });
  $('#login-body').replaceChildren(el('div', { className: 'off-form' }, el('div', { className: 'row' }, input, add), msg, rules));
  check();
  setTimeout(() => input.focus(), 0);
}
document.querySelectorAll('#login-kind button').forEach(b => { b.onclick = () => { loginKind = b.dataset.kind; loginIdle(); }; });

function openLogin() { renderAccount(); loginIdle(); if (!$('#dlg-login').open) $('#dlg-login').showModal(); }
async function startLogin() {
  $('#login-body').replaceChildren(el('p', { textContent: 'Microsoft 로그인 창이 열렸어요. 이메일과 비밀번호를 입력하세요.' }));
  try {
    state.accounts = await D.accounts.login();
    renderAccount(); loginIdle(); toast('로그인 완료!');
  } catch (e) { loginIdle(); toast(e.message, true); }
}
D.on('login:code', ({ code, url }) => {
  const open = el('button', { className: 'primary', textContent: '브라우저에서 열기' });
  open.onclick = () => D.open(url);
  $('#login-body').replaceChildren(
    el('p', { textContent: `${url} 에서 아래 코드를 입력하세요. 승인되면 자동으로 로그인됩니다.` }),
    el('div', { className: 'code', textContent: code }), open);
  D.open(url);
});
D.on('login:status', (text) => $('#login-body').replaceChildren(el('p', { textContent: text })));
$('#btn-account').onclick = openLogin;
$('#login-close').onclick = () => { D.accounts.cancel(); $('#dlg-login').close(); };

/* ---------------- 오프라인 계정 스킨 ---------------- */
let skinFor = null;

// 64x32 옛 스킨 → 64x64 (게임이 하는 것과 같게 팔·다리를 뒤집어 복사)
function upgradeLegacy(data) {
  const copy = (x, y, dx, dy, w, h, mx) => {
    for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
      const s = ((y + j) * 64 + x + i) * 4;
      const t = ((y + dy + j) * 64 + x + dx + (mx ? w - 1 - i : i)) * 4;
      for (let k = 0; k < 4; k++) data.data[t + k] = data.data[s + k];
    }
  };
  copy(4, 16, 16, 32, 4, 4, true); copy(8, 16, 16, 32, 4, 4, true);
  copy(0, 20, 24, 32, 4, 12, true); copy(4, 20, 16, 32, 4, 12, true); copy(8, 20, 8, 32, 4, 12, true); copy(12, 20, 16, 32, 4, 12, true);
  copy(44, 16, -8, 32, 4, 4, true); copy(48, 16, -8, 32, 4, 4, true);
  copy(40, 20, 0, 32, 4, 12, true); copy(44, 20, -8, 32, 4, 12, true); copy(48, 20, -16, 32, 4, 12, true); copy(52, 20, -8, 32, 4, 12, true);
}

// 고른 그림 → {dataUrl: 64x64 PNG, slim: 얇은 팔로 보이는지}
function normalizeSkin(img) {
  const c = el('canvas', { width: 64, height: 64 });
  const g = c.getContext('2d');
  g.drawImage(img, 0, 0);
  const data = g.getImageData(0, 0, 64, 64);
  let slim = false;
  if (img.height === 32) upgradeLegacy(data);
  else {
    // 얇은 팔 스킨은 오른팔 뒤쪽 마지막 두 줄(x 54~55)이 비어 있음
    slim = true;
    for (let y = 20; y < 32 && slim; y++) for (const x of [54, 55]) if (data.data[(y * 64 + x) * 4 + 3] !== 0) { slim = false; break; }
  }
  // 게임이 받은 스킨에 하는 것과 똑같이: 맨 아래 겹(머리·몸·팔·다리)은 불투명하게,
  // 옛 스킨의 모자 겹이 꽉 차 있으면 투명하게 (그래야 미리 보기와 게임 모습이 같음)
  const alpha = (x0, y0, x1, y1, a) => { for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) data.data[(y * 64 + x) * 4 + 3] = a; };
  alpha(0, 0, 32, 16, 255);
  if (img.height === 32) {
    let seeThrough = false;
    for (let y = 0; y < 32 && !seeThrough; y++) for (let x = 32; x < 64; x++) if (data.data[(y * 64 + x) * 4 + 3] < 128) { seeThrough = true; break; }
    if (!seeThrough) alpha(32, 0, 64, 32, 0);
  }
  alpha(0, 16, 64, 32, 255);
  alpha(16, 48, 48, 64, 255);
  g.putImageData(data, 0, 0);
  return { dataUrl: c.toDataURL('image/png'), slim };
}

// 앞·뒤 모습 그리기 (16x32 그림, 화면에서 5배로 키움)
async function paintBody(canvas, skin, slim, back) {
  const g = canvas.getContext('2d');
  g.imageSmoothingEnabled = false;
  g.clearRect(0, 0, 16, 32);
  if (!skin) return;
  const img = await loadImage(skin);
  const aw = slim ? 3 : 4;
  const part = (sx, sy, w, h, dx, dy) => g.drawImage(img, sx, sy, w, h, dx, dy, w, h);
  const parts = back ? [
    [24, 8, 8, 8, 4, 0, 56, 8],                 // 머리
    [32, 20, 8, 12, 4, 8, 32, 36],              // 몸
    [52 - (4 - aw), 20, aw, 12, 12, 8, 52 - (4 - aw), 36], // 오른팔 (뒤에서 보면 오른쪽)
    [44 - (4 - aw), 52, aw, 12, 4 - aw, 8, 60 - (4 - aw), 52], // 왼팔
    [12, 20, 4, 12, 8, 20, 12, 36],             // 오른다리
    [28, 52, 4, 12, 4, 20, 12, 52],             // 왼다리
  ] : [
    [8, 8, 8, 8, 4, 0, 40, 8],
    [20, 20, 8, 12, 4, 8, 20, 36],
    [44, 20, aw, 12, 4 - aw, 8, 44, 36],
    [36, 52, aw, 12, 12, 8, 52, 52],
    [4, 20, 4, 12, 4, 20, 4, 36],
    [20, 52, 4, 12, 8, 20, 4, 52],
  ];
  for (const [sx, sy, w, h, dx, dy] of parts) part(sx, sy, w, h, dx, dy);
  for (const [, , w, h, dx, dy, ox, oy] of parts) part(ox, oy, w, h, dx, dy); // 겉옷 겹
}

async function drawSkinDialog() {
  const a = state.accounts.accounts.find(x => x.uuid === skinFor);
  if (!a) return;
  $('#skin-name').textContent = a.name;
  document.querySelectorAll('#skin-model button').forEach(b => b.classList.toggle('on', b.dataset.model === a.skinModel));
  const skin = a.hasSkin ? await skinOf(a.uuid) : null;
  $('#skin-empty').hidden = !!skin;
  $('#skin-reset').disabled = !skin;
  await paintBody($('#skin-front'), skin, a.skinModel === 'slim', false);
  await paintBody($('#skin-back'), skin, a.skinModel === 'slim', true);
}
async function openSkin(uuid) {
  skinFor = uuid;
  await drawSkinDialog();
  $('#dlg-skin').showModal();
}
async function useSkinFile(file) {
  if (!file) return;
  if (file.size > 256 * 1024) throw new Error('스킨 파일이 너무 커요 (256KB 이하).');
  const url = await new Promise((ok, no) => {
    const r = new FileReader();
    r.onload = () => ok(r.result); r.onerror = () => no(new Error('파일을 읽을 수 없어요.'));
    r.readAsDataURL(file);
  });
  const img = await loadImage(url);
  if (img.width !== 64 || (img.height !== 64 && img.height !== 32)) throw new Error(`스킨은 64x64 또는 64x32 크기여야 해요 (고른 그림: ${img.width}x${img.height}).`);
  const { dataUrl, slim } = normalizeSkin(img);
  state.accounts = await D.accounts.setSkin(skinFor, dataUrl, slim ? 'slim' : 'classic');
  skinCache.set(skinFor, dataUrl);
  renderAccount();
  await drawSkinDialog();
  toast(slim ? '스킨을 올렸어요. 얇은 팔 스킨이라 팔 모양도 맞춰 두었어요.' : '스킨을 올렸어요. 다음 플레이부터 게임에 입혀져요.');
}
$('#skin-pick').onclick = () => $('#skin-file').click();
$('#skin-file').onchange = (e) => guard(async () => { try { await useSkinFile(e.target.files[0]); } finally { e.target.value = ''; } });
$('#skin-reset').onclick = () => guard(async () => {
  if (!confirm('올린 스킨을 지우고 기본 스킨으로 돌아갈까요?')) return;
  state.accounts = await D.accounts.setSkin(skinFor, null);
  skinCache.delete(skinFor);
  renderAccount();
  await drawSkinDialog();
});
document.querySelectorAll('#skin-model button').forEach(b => {
  b.onclick = () => guard(async () => {
    state.accounts = await D.accounts.setSkin(skinFor, false, b.dataset.model);
    await drawSkinDialog();
  });
});
const skinDrop = $('#skin-drop');
['dragenter', 'dragover'].forEach(ev => skinDrop.addEventListener(ev, e => { e.preventDefault(); e.stopPropagation(); skinDrop.classList.add('over'); }));
['dragleave', 'drop'].forEach(ev => skinDrop.addEventListener(ev, e => { e.preventDefault(); e.stopPropagation(); skinDrop.classList.remove('over'); }));
skinDrop.addEventListener('drop', e => guard(() => useSkinFile(e.dataTransfer.files[0])));
$('#skin-close').onclick = () => $('#dlg-skin').close();

/* ---------------- 런처 설정 ---------------- */
$('#btn-settings').onclick = async () => {
  const s = await D.settings.get();
  $('#set-hide').checked = !!s.hideOnLaunch;
  $('#set-root').textContent = `데이터 폴더: ${state.info.root}`;
  $('#dlg-settings').showModal();
};
$('#set-save').onclick = () => guard(() => D.settings.set({ hideOnLaunch: $('#set-hide').checked }));

/* ---------------- 시작 ---------------- */
(async () => {
  state.info = await D.info();
  state.core = await D.coreSupported().catch(() => []);
  state.accounts = await D.accounts.list();
  renderAccount();
  await loadInstances();
})();
