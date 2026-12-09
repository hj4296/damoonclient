'use strict';
// 모드 관리: Modrinth 검색/설치(필수 의존성 자동 설치), 로컬 jar 추가, 켜기/끄기, 삭제, 업데이트
const fs = require('fs');
const path = require('path');
const AdmZip = require('adm-zip');
const { getJson, download } = require('./http');
const { presetFor } = require('./optimize');

const API = 'https://api.modrinth.com/v2';

function loaderFilter(loader) {
  if (loader === 'quilt') return ['quilt', 'fabric']; // Quilt는 대부분의 Fabric 모드 실행 가능
  return [loader];
}

async function search(query, mc, loader, offset = 0) {
  const facets = [['project_type:mod'], [`versions:${mc}`], loaderFilter(loader).map(l => `categories:${l}`)];
  const url = `${API}/search?query=${encodeURIComponent(query || '')}&limit=20&offset=${offset}` +
    `&index=${query ? 'relevance' : 'downloads'}&facets=${encodeURIComponent(JSON.stringify(facets))}`;
  const r = await getJson(url);
  return {
    total: r.total_hits,
    hits: r.hits.map(h => ({
      id: h.project_id, slug: h.slug, title: h.title, description: h.description,
      icon: h.icon_url, downloads: h.downloads, author: h.author,
    })),
  };
}

async function compatibleVersion(project, mc, loader) {
  const url = `${API}/project/${encodeURIComponent(project)}/version?loaders=${encodeURIComponent(JSON.stringify(loaderFilter(loader)))}` +
    `&game_versions=${encodeURIComponent(JSON.stringify([mc]))}`;
  let list;
  try { list = await getJson(url); } catch { return null; }
  if (!list.length) return null;
  return list.find(v => v.version_type === 'release') || list[0];
}

/* ---------- 인스턴스 모드 목록 (mods/.damoon-mods.json) ---------- */

function modsDir(gameDir) { const d = path.join(gameDir, 'mods'); fs.mkdirSync(d, { recursive: true }); return d; }
function manifestPath(gameDir) { return path.join(modsDir(gameDir), '.damoon-mods.json'); }
function readManifest(gameDir) {
  try { return JSON.parse(fs.readFileSync(manifestPath(gameDir), 'utf8')); } catch { return {}; }
}
function writeManifest(gameDir, m) { fs.writeFileSync(manifestPath(gameDir), JSON.stringify(m, null, 2)); }

// 모드 + 필수 의존성 설치
async function install(project, { gameDir, mc, loader, onLog = () => {} }, _visited = new Set()) {
  const manifest = readManifest(gameDir);
  const ver = await compatibleVersion(project, mc, loader);
  if (!ver) { onLog(`· ${project}: ${mc} ${loader}용 파일 없음 → 건너뜀`); return null; }
  if (_visited.has(ver.project_id)) return null;
  _visited.add(ver.project_id);

  const existing = manifest[ver.project_id];
  if (existing && existing.versionId === ver.id) { onLog(`· ${existing.title} 이미 설치됨`); return existing; }

  const file = ver.files.find(f => f.primary) || ver.files[0];
  const dir = modsDir(gameDir);
  if (existing) {
    for (const f of [existing.filename, existing.filename + '.disabled']) fs.rmSync(path.join(dir, f), { force: true });
  }
  await download(file.url, path.join(dir, file.filename), { sha1: file.hashes?.sha1, size: file.size });

  let title = project;
  try { title = (await getJson(`${API}/project/${ver.project_id}`)).title; } catch { /* 제목은 선택 */ }
  manifest[ver.project_id] = {
    title, slug: project, versionId: ver.id, versionNumber: ver.version_number,
    filename: file.filename, enabled: true,
  };
  writeManifest(gameDir, manifest);
  onLog(`✓ ${title} ${ver.version_number}`);

  for (const dep of ver.dependencies || []) {
    if (dep.dependency_type !== 'required' || !dep.project_id) continue;
    if (readManifest(gameDir)[dep.project_id]) continue;
    await install(dep.project_id, { gameDir, mc, loader, onLog }, _visited);
  }
  return manifest[ver.project_id];
}

// 최적화 프리셋 일괄 설치
async function installOptimizationPack({ gameDir, mc, loader, onLog = () => {} }) {
  const installed = [];
  for (const entry of presetFor(loader)) {
    const choices = Array.isArray(entry) ? entry : [entry];
    for (const slug of choices) {
      const ver = await compatibleVersion(slug, mc, loader);
      if (!ver) continue;
      const r = await install(slug, { gameDir, mc, loader, onLog });
      if (r) {
        installed.push(r.title);
        const m = readManifest(gameDir);
        if (m[ver.project_id]) { m[ver.project_id].pack = true; writeManifest(gameDir, m); }
      }
      break; // 대체 후보 중 하나만
    }
  }
  await ensureDeps({ gameDir, mc, loader, onLog });
  return installed;
}

/* ---------- 필수 모드 확인 ----------
 * 모드린스 정보에 빠진 필수 모드가 있어도(예: 1.20.1 모어컬링 → 클로스 컨피그) 게임이 꺼지지 않게,
 * jar 안의 모드 정보를 직접 읽어서 빠진 필수 모드를 깔고, 구할 수 없으면 런처가 넣은 최적화 모드만 뺌. */

// 로더·게임 자체, 자바 등 모드 파일이 아닌 것
const BUILTIN = new Set(['minecraft', 'java', 'fabricloader', 'fabric-loader', 'quilt_loader', 'quilt_base', 'forge', 'neoforge', 'javafml', 'lowcodefml', 'mixinextras']);
// 모드 이름(id)이 모드린스 주소와 다른 것
const SLUG_OF = {
  'cloth-config2': 'cloth-config', 'cloth_config': 'cloth-config', 'fabric': 'fabric-api', 'fabric-api-base': 'fabric-api',
  'architectury': 'architectury-api', 'yet_another_config_lib_v3': 'yacl', 'yet-another-config-lib': 'yacl',
  'sodium-extra': 'sodium-extra', 'fabric-language-kotlin': 'fabric-language-kotlin', 'kotlinforforge': 'kotlin-for-forge',
};

// jar 하나(와 그 안에 든 jar)의 모드 이름들과 필수 모드 이름들
function readModInfo(buf) {
  const out = { ids: [], deps: [] };
  let zip;
  try { zip = new AdmZip(buf); } catch { return out; }
  const text = (name) => { const e = zip.getEntry(name); return e ? e.getData().toString('utf8') : null; };
  const fmj = text('fabric.mod.json');
  if (fmj) {
    try {
      const j = JSON.parse(fmj.replace(/^\uFEFF/, ''));
      if (j.id) out.ids.push(j.id);
      for (const p of j.provides || []) out.ids.push(p);
      for (const id of Object.keys(j.depends || {})) out.deps.push(id);
    } catch { /* 깨진 정보는 무시 */ }
  }
  const qmj = text('quilt.mod.json');
  if (qmj) {
    try {
      const q = JSON.parse(qmj).quilt_loader || {};
      if (q.id) out.ids.push(q.id);
      for (const p of q.provides || []) out.ids.push(typeof p === 'string' ? p : p.id);
      for (const d of q.depends || []) { const id = typeof d === 'string' ? d : d.id; if (id && !(d.optional)) out.deps.push(id); }
    } catch { /* 무시 */ }
  }
  for (const toml of ['META-INF/mods.toml', 'META-INF/neoforge.mods.toml']) {
    const t = text(toml);
    if (!t) continue;
    // [[mods]] 칸의 modId 는 이 jar 가 가진 모드, [[dependencies.<모드>]] 칸은 필요한 모드
    const parts = t.split(/^\s*\[\[([^\]]+)\]\]\s*$/m);
    for (let i = 1; i + 1 < parts.length; i += 2) {
      const head = parts[i].trim(), block = parts[i + 1];
      const id = (block.match(/^\s*modId\s*=\s*"([^"]+)"/m) || [])[1];
      if (!id) continue;
      if (head === 'mods') out.ids.push(id);
      else if (/^dependencies\./.test(head) &&
        (/^\s*mandatory\s*=\s*true/m.test(block) || /^\s*type\s*=\s*"required"/mi.test(block))) out.deps.push(id);
    }
  }
  for (const e of zip.getEntries()) {
    if (!/^META-INF\/jars(injar)?\/.+\.jar$/i.test(e.entryName)) continue;
    const inner = readModInfo(e.getData());
    out.ids.push(...inner.ids);
  }
  return out;
}

async function ensureDeps({ gameDir, mc, loader, onLog = () => {} }, round = 0) {
  const dir = modsDir(gameDir);
  const jars = fs.readdirSync(dir).filter(f => /\.jar$/i.test(f));
  const have = new Set(BUILTIN);
  const needs = [];
  for (const f of jars) {
    const info = readModInfo(fs.readFileSync(path.join(dir, f)));
    info.ids.forEach(id => have.add(id));
    needs.push({ file: f, deps: info.deps });
  }
  const missingAll = new Set();
  for (const n of needs) for (const d of n.deps) if (!have.has(d)) missingAll.add(d);
  if (!missingAll.size || round > 2) return;
  let changed = false;
  for (const id of missingAll) {
    const slugs = [...new Set([SLUG_OF[id], id, id.replace(/_/g, '-')].filter(Boolean))];
    let ok = false;
    for (const slug of slugs) {
      if (!(await compatibleVersion(slug, mc, loader))) continue;
      onLog(`· 필요한 모드 ${id} 설치`);
      ok = !!(await install(slug, { gameDir, mc, loader, onLog }));
      if (ok) break;
    }
    if (ok) { changed = true; continue; }
    // 구할 수 없음: 그것을 필요로 하는 모드 중 런처가 넣은 최적화 모드만 뺌 (사용자가 넣은 모드는 그대로 두고 알려 줌)
    const manifest = readManifest(gameDir);
    const packSlugs = new Set(presetFor(loader).flat());
    for (const n of needs) {
      if (!n.deps.includes(id)) continue;
      const entry = Object.entries(manifest).find(([, m]) => m.filename === n.file);
      if (entry && (entry[1].pack || packSlugs.has(entry[1].slug))) {
        remove(gameDir, n.file);
        onLog(`· ${entry[1].title}: 필요한 모드(${id})를 구할 수 없어 뺐어요`);
        changed = true;
      } else {
        onLog(`· ${n.file}: 필요한 모드(${id})가 없어요. 직접 넣어 주세요`);
      }
    }
  }
  if (changed) await ensureDeps({ gameDir, mc, loader, onLog }, round + 1);
}

function list(gameDir) {
  const dir = modsDir(gameDir);
  const manifest = readManifest(gameDir);
  const byFile = Object.fromEntries(Object.entries(manifest).map(([id, m]) => [m.filename, { id, ...m }]));
  return fs.readdirSync(dir)
    .filter(f => /\.jar(\.disabled)?$/.test(f))
    .map(f => {
      const base = f.replace(/\.disabled$/, '');
      const m = byFile[base];
      return { file: f, title: m?.title || base.replace(/\.jar$/, ''), version: m?.versionNumber || '', enabled: !f.endsWith('.disabled'), projectId: m?.id || null };
    })
    .sort((a, b) => a.title.localeCompare(b.title));
}

function toggle(gameDir, file) {
  const dir = modsDir(gameDir);
  const to = file.endsWith('.disabled') ? file.replace(/\.disabled$/, '') : file + '.disabled';
  fs.renameSync(path.join(dir, file), path.join(dir, to));
  return to;
}

function remove(gameDir, file) {
  const dir = modsDir(gameDir);
  fs.rmSync(path.join(dir, file), { force: true });
  const manifest = readManifest(gameDir);
  const base = file.replace(/\.disabled$/, '');
  for (const [id, m] of Object.entries(manifest)) if (m.filename === base) delete manifest[id];
  writeManifest(gameDir, manifest);
}

function addLocal(gameDir, srcFiles) {
  const dir = modsDir(gameDir);
  for (const f of srcFiles) if (/\.jar$/i.test(f)) fs.copyFileSync(f, path.join(dir, path.basename(f)));
}

async function updateAll({ gameDir, mc, loader, onLog = () => {} }) {
  const manifest = readManifest(gameDir);
  let updated = 0;
  for (const [id, m] of Object.entries(manifest)) {
    const ver = await compatibleVersion(id, mc, loader);
    if (ver && ver.id !== m.versionId) {
      const wasDisabled = fs.existsSync(path.join(modsDir(gameDir), m.filename + '.disabled'));
      await install(id, { gameDir, mc, loader, onLog });
      if (wasDisabled) toggle(gameDir, readManifest(gameDir)[id].filename);
      updated++;
    }
  }
  return updated;
}

module.exports = { search, compatibleVersion, install, installOptimizationPack, ensureDeps, readModInfo, list, toggle, remove, addLocal, updateAll };
