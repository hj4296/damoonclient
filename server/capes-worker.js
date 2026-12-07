// Damoon 망토 공유 서버 (클라우드플레어 워커 + KV)
//
// 모드를 쓰는 사람끼리 "누가 어떤 망토를 골랐는지"를 주고받습니다.
// 본인 확인: 모드가 모장 세션 서버에 joinServer(무작위 serverId)를 보낸 뒤 그 serverId를 여기로 보내면,
// 이 서버가 hasJoined로 확인합니다 (마인크래프트 서버에 접속할 때와 같은 방식). 접근 토큰은 받지 않습니다.
//
// API
//   GET  /                     상태 확인
//   POST /v1/lookup  {uuids: [...], names: [...]}   → {uuids: {uuid: 망토}, names: {이름: 망토}}
//   POST /v1/select  {name, serverId, cape|null}     → {ok, uuid, name, cape}
//
// 망토 값은 textures.minecraft.net 텍스처 해시(64자리 16진수)입니다.
// 모드는 자기 목록에 있는 공식 망토 해시만 그리므로, 여기서는 형식만 검사합니다.
//
// KV 키
//   u:<uuid>  = 망토 해시 (metadata: {n: 소문자 이름})
//   n:<이름>  = 망토 해시   (오프라인 서버처럼 UUID가 다른 곳에서 쓰는 보조 키)

const UUID = /^[0-9a-f]{32}$/;
const NAME = /^[A-Za-z0-9_]{1,16}$/;
const SERVER_ID = /^[0-9a-f]{16,40}$/;
const HASH = /^[0-9a-f]{64}$/;
const MAX_LOOKUP = 100;

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    try {
      if (req.method === 'GET' && url.pathname === '/') {
        return json({ service: 'damoon-capes', ok: true });
      }
      if (req.method === 'POST' && url.pathname === '/v1/lookup') {
        return await lookup(await readBody(req), env);
      }
      if (req.method === 'POST' && url.pathname === '/v1/select') {
        return await select(await readBody(req), env);
      }
      return json({ error: 'not found' }, 404);
    } catch (e) {
      return json({ error: 'bad request' }, 400);
    }
  },
};

function json(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' },
  });
}

async function readBody(req) {
  const text = await req.text();
  if (text.length > 16384) throw new Error('too large');
  return JSON.parse(text);
}

function list(v, normalize, re) {
  if (!Array.isArray(v)) return [];
  const out = new Set();
  for (const x of v) {
    const s = normalize(String(x));
    if (re.test(s)) out.add(s);
    if (out.size >= MAX_LOOKUP) break;
  }
  return [...out];
}

async function lookup(body, env) {
  const uuids = list(body.uuids, s => s.replace(/-/g, '').toLowerCase(), UUID);
  const names = list(body.names, s => s.toLowerCase(), /^[a-z0-9_]{1,16}$/);
  const out = { uuids: {}, names: {} };
  await Promise.all([
    ...uuids.map(async u => {
      const v = await env.CAPES.get('u:' + u, { cacheTtl: 60 });
      if (v && HASH.test(v)) out.uuids[u] = v;
    }),
    ...names.map(async n => {
      const v = await env.CAPES.get('n:' + n, { cacheTtl: 60 });
      if (v && HASH.test(v)) out.names[n] = v;
    }),
  ]);
  return json(out);
}

async function select(body, env) {
  const name = String(body.name || '');
  const serverId = String(body.serverId || '').toLowerCase();
  const cape = body.cape == null || body.cape === '' ? null : String(body.cape).toLowerCase();
  if (!NAME.test(name) || !SERVER_ID.test(serverId) || (cape !== null && !HASH.test(cape))) {
    return json({ error: 'invalid' }, 400);
  }

  // 정품 본인 확인
  const r = await fetch('https://sessionserver.mojang.com/session/minecraft/hasJoined?username='
    + encodeURIComponent(name) + '&serverId=' + serverId);
  if (r.status !== 200) return json({ error: 'not verified' }, 403);
  const profile = await r.json();
  const uuid = String(profile.id || '').toLowerCase();
  const realName = String(profile.name || name).toLowerCase();
  if (!UUID.test(uuid)) return json({ error: 'not verified' }, 403);

  // 이름이 바뀌었으면 예전 이름 키 정리
  const prev = await env.CAPES.getWithMetadata('u:' + uuid);
  const prevName = prev && prev.metadata && prev.metadata.n;
  if (prevName && prevName !== realName) await env.CAPES.delete('n:' + prevName);

  if (cape) {
    await env.CAPES.put('u:' + uuid, cape, { metadata: { n: realName } });
    await env.CAPES.put('n:' + realName, cape);
  } else {
    await env.CAPES.delete('u:' + uuid);
    await env.CAPES.delete('n:' + realName);
  }
  return json({ ok: true, uuid, name: profile.name || name, cape });
}
