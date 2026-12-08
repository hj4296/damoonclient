'use strict';
// Microsoft 계정 로그인 → Xbox Live → XSTS → Minecraft
// ※ 정품(자바 에디션) 계정이 있어야 실행됩니다.
//
// 기본 방식 (Azure 등록 필요 없음):
//   런처가 Microsoft 공식 로그인 페이지(login.live.com)를 창으로 띄우고, 사용자가 거기서 아이디·비밀번호를 입력합니다.
//   로그인이 끝나 리디렉션 주소로 돌아오는 순간 code만 받아 토큰으로 바꿉니다. 비밀번호는 Damoon 코드가 보지도, 저장하지도 않습니다.
//   클라이언트 ID는 공식 마인크래프트 런처의 공개 ID(비밀값 없음)이며, 여러 오픈소스 런처가 같은 방식을 씁니다.
// 개발자용 방식: 환경 변수 DAMOON_MS_CLIENT_ID 에 승인받은 Azure 앱 ID를 넣으면 기존 디바이스 코드 방식을 씁니다.
const fs = require('fs');
const crypto = require('crypto');
const { P } = require('./paths');

const MS = 'https://login.microsoftonline.com/consumers/oauth2/v2.0';
const SCOPE = 'XboxLive.signin offline_access';

/* ---------- 기본 방식: Microsoft 로그인 창 ---------- */

const LIVE = {
  clientId: '00000000402b5328',
  redirect: 'https://login.live.com/oauth20_desktop.srf',
  scope: 'service::user.auth.xboxlive.com::MBI_SSL',
};

// 로그인 창에 띄울 주소
function liveAuthorizeUrl() {
  const q = new URLSearchParams({
    client_id: LIVE.clientId, response_type: 'code', redirect_uri: LIVE.redirect, scope: LIVE.scope, prompt: 'select_account',
  });
  return `https://login.live.com/oauth20_authorize.srf?${q}`;
}

// 로그인 창이 이동한 주소가 로그인 결과인지 확인
//   null: 아직 로그인 중 / { code } : 성공 / { error } : 실패·취소
function parseLiveRedirect(url) {
  if (typeof url !== 'string' || !url.startsWith(LIVE.redirect)) return null;
  const u = new URL(url);
  const code = u.searchParams.get('code');
  if (code) return { code };
  const err = u.searchParams.get('error');
  if (err === 'access_denied') return { error: '로그인이 취소되었습니다.' };
  return { error: u.searchParams.get('error_description') || err || '로그인 실패' };
}

async function liveToken(params) {
  const r = await post('https://login.live.com/oauth20_token.srf', {
    client_id: LIVE.clientId, redirect_uri: LIVE.redirect, scope: LIVE.scope, ...params,
  }, true);
  if (!r.ok) throw new Error(r.json.error_description || 'Microsoft 토큰 발급 실패');
  return r.json; // { access_token, refresh_token, expires_in, ... }
}
const liveExchange = (code) => liveToken({ grant_type: 'authorization_code', code });
async function liveRefresh(refreshToken) {
  try { return await liveToken({ grant_type: 'refresh_token', refresh_token: refreshToken }); }
  catch { throw new Error('세션이 만료되었습니다. 다시 로그인하세요.'); }
}

async function post(url, body, form = false) {
  const res = await fetch(url, {
    method: 'POST',
    headers: form ? { 'Content-Type': 'application/x-www-form-urlencoded' } : { 'Content-Type': 'application/json', Accept: 'application/json' },
    body: form ? new URLSearchParams(body).toString() : JSON.stringify(body),
  });
  const text = await res.text();
  let json; try { json = JSON.parse(text); } catch { json = { raw: text }; }
  return { ok: res.ok, status: res.status, json };
}

// 1단계: 사용자에게 보여줄 코드 발급
async function startDeviceLogin(clientId) {
  if (!clientId) throw new Error('Microsoft Client ID가 설정되지 않았습니다. 설정 → 계정에서 입력하세요.');
  const r = await post(`${MS}/devicecode`, { client_id: clientId, scope: SCOPE }, true);
  if (!r.ok) throw new Error(r.json.error_description || '디바이스 코드 요청 실패');
  return r.json; // { user_code, device_code, verification_uri, interval, expires_in, message }
}

// 2단계: 사용자가 브라우저에서 승인할 때까지 대기
async function pollDeviceLogin(clientId, dc, isCancelled = () => false) {
  const deadline = Date.now() + dc.expires_in * 1000;
  let interval = (dc.interval || 5) * 1000;
  while (Date.now() < deadline) {
    if (isCancelled()) throw new Error('로그인이 취소되었습니다.');
    await new Promise(r => setTimeout(r, interval));
    const r = await post(`${MS}/token`, {
      grant_type: 'urn:ietf:params:oauth:grant-type:device_code', client_id: clientId, device_code: dc.device_code,
    }, true);
    if (r.ok) return r.json;
    if (r.json.error === 'authorization_pending') continue;
    if (r.json.error === 'slow_down') { interval += 5000; continue; }
    throw new Error(r.json.error_description || r.json.error || '로그인 실패');
  }
  throw new Error('코드가 만료되었습니다. 다시 시도하세요.');
}

async function refreshMs(clientId, refreshToken) {
  const r = await post(`${MS}/token`, { grant_type: 'refresh_token', client_id: clientId, refresh_token: refreshToken, scope: SCOPE }, true);
  if (!r.ok) throw new Error('세션이 만료되었습니다. 다시 로그인하세요.');
  return r.json;
}

const XSTS_ERRORS = {
  2148916233: '이 Microsoft 계정에는 Xbox 프로필이 없습니다. minecraft.net에서 먼저 로그인하세요.',
  2148916235: '이 국가/지역에서는 Xbox Live를 사용할 수 없습니다.',
  2148916236: '성인 인증이 필요한 계정입니다 (Xbox 페이지에서 확인).',
  2148916237: '성인 인증이 필요한 계정입니다 (Xbox 페이지에서 확인).',
  2148916238: '미성년자 계정입니다. 보호자가 가족 그룹에 추가해야 합니다.',
};

// kind: 'live' (로그인 창) 또는 'azure' (디바이스 코드). 토큰 앞에 붙는 접두사가 다름
async function msToMinecraft(msAccessToken, kind = 'azure') {
  const prefixes = kind === 'live' ? ['t=', 'd='] : ['d='];
  let xbl;
  for (const pre of prefixes) {
    xbl = await post('https://user.auth.xboxlive.com/user/authenticate', {
      Properties: { AuthMethod: 'RPS', SiteName: 'user.auth.xboxlive.com', RpsTicket: `${pre}${msAccessToken}` },
      RelyingParty: 'http://auth.xboxlive.com', TokenType: 'JWT',
    });
    if (xbl.ok) break;
  }
  if (!xbl.ok) throw new Error('Xbox Live 인증 실패');
  const uhs = xbl.json.DisplayClaims.xui[0].uhs;

  const xsts = await post('https://xsts.auth.xboxlive.com/xsts/authorize', {
    Properties: { SandboxId: 'RETAIL', UserTokens: [xbl.json.Token] },
    RelyingParty: 'rp://api.minecraftservices.com/', TokenType: 'JWT',
  });
  if (!xsts.ok) throw new Error(XSTS_ERRORS[xsts.json.XErr] || 'XSTS 인증 실패');
  const xuid = xsts.json.DisplayClaims?.xui?.[0]?.xid;

  const mc = await post('https://api.minecraftservices.com/authentication/login_with_xbox', {
    identityToken: `XBL3.0 x=${uhs};${xsts.json.Token}`,
  });
  if (!mc.ok) {
    throw new Error(kind === 'live' ? 'Minecraft 서비스 인증 실패. 잠시 후 다시 시도하세요.'
      : 'Minecraft 서비스 인증 실패 (Client ID가 Minecraft API 사용 승인을 받았는지 확인)');
  }

  const prof = await fetch('https://api.minecraftservices.com/minecraft/profile', {
    headers: { Authorization: `Bearer ${mc.json.access_token}` },
  });
  if (prof.status === 404) throw new Error('이 계정은 Minecraft: Java Edition을 보유하고 있지 않습니다.');
  if (!prof.ok) throw new Error('프로필 조회 실패');
  const p = await prof.json();
  return {
    uuid: p.id, name: p.name, accessToken: mc.json.access_token, xuid: xuid || '0',
    expiresAt: Date.now() + (mc.json.expires_in || 86400) * 1000,
    skin: p.skins?.find(s => s.state === 'ACTIVE')?.url || null,
  };
}

/* ---------- 계정 저장 (리프레시 토큰은 OS 보안 저장소로 암호화) ---------- */

function load(crypt) {
  try {
    const raw = JSON.parse(fs.readFileSync(P.accounts, 'utf8'));
    for (const a of raw.accounts) if (a.refreshEnc) a.refreshToken = crypt.decrypt(a.refreshEnc);
    return raw;
  } catch { return { accounts: [], selected: null }; }
}

function save(data, crypt) {
  const out = {
    selected: data.selected,
    accounts: data.accounts.map(({ refreshToken, accessToken, ...rest }) => ({ ...rest, refreshEnc: refreshToken ? crypt.encrypt(refreshToken) : null })),
  };
  fs.mkdirSync(P.root, { recursive: true });
  fs.writeFileSync(P.accounts, JSON.stringify(out, null, 2), { mode: 0o600 });
}

/* ---------- 오프라인 계정 ----------
 * 닉네임만으로 만드는 계정. 정품 인증을 안 하므로:
 *   - 정품 인증을 하는 서버(공식 서버, 대부분의 큰 서버)는 못 들어가고, 정품 인증을 꺼 둔 서버(online-mode=false)만 들어감
 *   - 랜(LAN) 공개·랜 월드 참가는 다문 코어가 막음 (-Ddamoon.offline=true)
 *   - 스킨은 사용자가 PNG 파일을 직접 올림 (다문 코어가 내 캐릭터에 입힘), 망토는 그대로 고를 수 있음
 *   - 체험판이 아니므로 시간 제한 없음
 * 정품을 산 Microsoft 계정으로 한 번 로그인한 뒤에만 만들 수 있음 (Prism 등 다른 런처와 같은 방식)
 */
const OFFLINE_NAME = /^[A-Za-z0-9_]{3,16}$/;

// 마인크래프트 서버가 오프라인 플레이어에게 주는 것과 같은 UUID (자바 UUID.nameUUIDFromBytes, 버전 3)
function offlineUuid(name) {
  const b = crypto.createHash('md5').update('OfflinePlayer:' + name, 'utf8').digest();
  b[6] = (b[6] & 0x0f) | 0x30;
  b[8] = (b[8] & 0x3f) | 0x80;
  return b.toString('hex');
}

function checkOfflineName(name) {
  const n = String(name ?? '').trim();
  if (!n) throw new Error('닉네임을 입력하세요.');
  if (n.length < 3 || n.length > 16) throw new Error('닉네임은 3~16글자여야 해요.');
  if (!OFFLINE_NAME.test(n)) throw new Error('닉네임에는 영어, 숫자, 밑줄(_)만 쓸 수 있어요.');
  return n;
}

function offlineAccount(name) {
  const n = checkOfflineName(name);
  return { type: 'offline', authType: 'offline', uuid: offlineUuid(n), name: n, xuid: '0', skinModel: 'classic' };
}

const isOffline = (a) => !!a && a.type === 'offline';

// 실행 직전: 토큰이 만료됐으면 갱신 (계정마다 로그인한 방식대로)
async function ensureFresh(account, clientId) {
  if (isOffline(account)) return { ...account, accessToken: '0' }; // 정품 토큰이 없음 (게임은 아무 값이나 받음)
  if (account.accessToken && account.expiresAt > Date.now() + 60_000) return account;
  const live = account.authType === 'live';
  if (!live && !clientId) throw new Error('세션이 만료되었습니다. 계정을 로그아웃한 뒤 다시 로그인하세요.');
  const ms = live ? await liveRefresh(account.refreshToken) : await refreshMs(clientId, account.refreshToken);
  const mc = await msToMinecraft(ms.access_token, live ? 'live' : 'azure');
  return { ...account, ...mc, refreshToken: ms.refresh_token || account.refreshToken };
}

module.exports = {
  liveAuthorizeUrl, parseLiveRedirect, liveExchange, liveRefresh, LIVE,
  startDeviceLogin, pollDeviceLogin, msToMinecraft, ensureFresh, load, save,
  offlineUuid, offlineAccount, checkOfflineName, isOffline,
};
