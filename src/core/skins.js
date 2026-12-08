'use strict';
// 오프라인 계정 스킨: 사용자가 올린 PNG를 <root>/skins/<uuid>.png 에 저장
//   화면(런처)에서 64x32 옛 스킨은 64x64로 바꿔서 보내므로, 여기서는 64x64 PNG만 받음
//   게임에서는 다문 코어가 -Ddamoon.skin 경로의 그림을 내 캐릭터에 입힘
const fs = require('fs');
const { P, ensureDir } = require('./paths');

const MAX_BYTES = 256 * 1024;
const SIG = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);

// PNG 머리에서 {width, height} 읽기 (PNG가 아니면 null)
function pngSize(buf) {
  if (!Buffer.isBuffer(buf) || buf.length < 24 || !buf.subarray(0, 8).equals(SIG)) return null;
  if (buf.toString('ascii', 12, 16) !== 'IHDR') return null;
  return { width: buf.readUInt32BE(16), height: buf.readUInt32BE(20) };
}

// "data:image/png;base64,..." → 검사한 PNG 버퍼
function parseSkin(dataUrl) {
  const m = /^data:image\/png;base64,([A-Za-z0-9+/=]+)$/.exec(String(dataUrl || ''));
  if (!m) throw new Error('PNG 그림 파일만 올릴 수 있어요.');
  const buf = Buffer.from(m[1], 'base64');
  if (buf.length > MAX_BYTES) throw new Error('스킨 파일이 너무 커요 (256KB 이하).');
  const size = pngSize(buf);
  if (!size) throw new Error('PNG 그림 파일이 아니에요.');
  if (size.width !== 64 || size.height !== 64) throw new Error(`스킨은 64x64 크기여야 해요 (올린 그림: ${size.width}x${size.height}).`);
  return buf;
}

function save(uuid, dataUrl) {
  const buf = parseSkin(dataUrl);
  ensureDir(P.skins);
  fs.writeFileSync(P.skin(uuid), buf);
}

function remove(uuid) { fs.rmSync(P.skin(uuid), { force: true }); }

function has(uuid) { return fs.existsSync(P.skin(uuid)); }

function read(uuid) {
  try { return 'data:image/png;base64,' + fs.readFileSync(P.skin(uuid)).toString('base64'); } catch { return null; }
}

module.exports = { pngSize, parseSkin, save, remove, has, read };
