# Iridium — 모드린스 소개 글

모드린스 프로젝트 만들 때 쓰는 정보와 소개 글입니다. 아래 "소개 글" 부분을 그대로 붙여 넣으면 됩니다.

| 항목 | 값 |
|---|---|
| 이름 | Iridium |
| 요약 (Summary) | 화면은 그대로, FPS는 크게. 안 보이는 면·가려진 지형·가려진 엔티티를 그리지 않는 최적화 모드 / Same picture, more FPS: skips back faces, hidden terrain and hidden entities |
| 분류 (Categories) | Optimization, Utility |
| 환경 | Client: Required, Server: Unsupported |
| 게임 버전 | 1.21.11 |
| 로더 | Fabric |
| 필요한 모드 | Fabric API |
| 라이선스 | MIT |
| 아이콘 | `iridium/logo.png` (512x512) |
| 올릴 파일 | `iridium-fabric-1.21.11-<버전>.jar` (`-sources` 가 붙지 않은 것) |

---

## 소개 글 (한국어)

### ◆ Iridium — 화면은 그대로, FPS는 크게

Iridium은 **그려도 화면에 한 점도 안 나오는 것**을 찾아서 그래픽 카드에 보내지 않는 클라이언트 최적화 모드입니다.
거르는 기준을 모두 보수적으로 잡아서, 켜고 끈 화면이 픽셀 단위로 같습니다.

**비교** (같은 컴퓨터·같은 월드·같은 자리, 렌더 거리 12)

{{RESULTS}}

**지형**
- **안 보이는 면 건너뛰기** — 카메라 반대쪽을 향한 블록 면은 방향별로 통째로 건너뜀
- **지형 묶어 그리기** — 조각 256개를 버퍼 하나에 모아 구역마다 그리기 명령 한 번
- **그릴 목록 빨리 만들기** — 매 프레임 지형 그리기 목록을 바닐라보다 가볍게 한 번에 만듦
- **가려진 지형 숨기기 (자동)** — CPU의 작은 깊이 버퍼로 산·땅 뒤에 완전히 가려진 지형·물을 거름. 이 컴퓨터에서 실제로 더 빠른지 몇 초마다 켜고 끈 시간을 재서, 빠를 때만 켭니다. 카메라가 멈춰 있으면 지난 계산을 다시 씁니다
- **나뭇잎 안쪽 면 건너뛰기** — 나무 속 깊이 묻힌 잎 면은 만들지 않음
- **셰이더 계산 순서** — 정점마다 행렬 곱셈을 절반으로 (결과 같음)

**엔티티**
- **가려진 엔티티 숨기기** — 벽·땅 뒤의 몹·아이템·상자를 같은 프레임에 정확히 거름
- **먼 엔티티·블록 엔티티·표지판 글자 숨기기** (거리 조절 가능, 플레이어·투사체·보스는 항상 표시)
- **파티클 개수 제한**, **창 비활성 시 FPS 제한**

**함께 쓰기**
- Sodium이 있으면 지형은 Sodium에 맡기고 나머지 기능만 켭니다.
- EntityCulling, Dynamic FPS가 있으면 겹치는 기능은 그쪽에 맡깁니다.
- Lithium, FerriteCore, ImmediatelyFast, ModernFix, MoreCulling과 함께 자동 테스트를 돌립니다.

설정: ESC → 설정 → 왼쪽 위 `Iridium` 버튼

---

## Description (English)

### ◆ Iridium — same picture, more FPS

Iridium is a client-side optimization mod that finds everything that would be drawn **without putting a single pixel on screen**, and never sends it to the GPU.
Every test is conservative, so the picture with Iridium on is pixel-identical to the picture with it off.

**Comparison** (same PC, same world, same spot, render distance 12)

{{RESULTS_EN}}

**Terrain**
- **Back-face skipping** — block faces pointing away from the camera are skipped per direction group
- **Region batching** — 256 chunk sections share one buffer and are drawn with one multi-draw call per region
- **Faster draw list** — the per-frame terrain draw list is built in one lighter pass than vanilla
- **Occlusion culling (automatic)** — a small CPU depth buffer removes terrain and water completely hidden behind hills and ground. Iridium times frames with it on and off every so often and keeps it on only when it is faster on your PC; a still camera reuses the last result
- **Inner leaf culling** — leaf faces buried deep inside trees are not built
- **Shader math order** — half the matrix multiplications per vertex (same result)

**Entities**
- **Hidden entity culling** — mobs, items and chests behind walls are removed exactly, in the same frame
- **Far entity / block entity / sign text culling** (adjustable; players, projectiles and bosses are always shown)
- **Particle limit**, **FPS limit while the window is unfocused**

**Compatibility**
- With Sodium installed, Iridium leaves terrain to Sodium and keeps its other features.
- With EntityCulling or Dynamic FPS installed, the overlapping feature is left to them.
- Tested together with Lithium, FerriteCore, ImmediatelyFast, ModernFix and MoreCulling.

Settings: Esc → Options → `Iridium` button at the top left
