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

측정: 같은 컴퓨터(CPU 4코어)·같은 월드·같은 자리, 렌더 거리 12. 네 방향을 고정해서 본 평균과, 한 바퀴 도는 동안의 값을 함께 잽니다. 이 기계는 같은 조합도 회차마다 ±8%쯤 흔들려요.
"Sodium + 최적화 모드 묶음" = Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, MoreCulling.

**① 그래픽 카드가 약한 컴퓨터** (그래픽 카드 없이 CPU로 그리는 llvmpipe. 내장 그래픽·오래된 노트북처럼 FPS가 실제로 모자란 경우)

| 조합 | 지형 장면 FPS | 1% 낮은 FPS | 엔티티 장면 FPS | 1% 낮은 FPS | 한 바퀴 돌 때 (지형/엔티티) |
|---|---|---|---|---|---|
| 바닐라 | 7.1 | 5.0 | 6.6 | 4.7 | 6.9 / 6.6 |
| Sodium | 10.9 | 7.8 | 10.3 | 7.4 | 11.0 / 9.1 |
| Sodium + 최적화 모드 묶음 | 10.4 | 7.6 | 9.9 | 7.4 | 10.3 / 10.8 |
| Iridium + Sodium | 10.7 | 6.9 | 10.2 | 7.5 | 11.4 / 10.5 |
| **Iridium 혼자** | **13.3** | **9.9** | **12.0** | **8.6** | **14.6 / 13.0** |

→ Iridium 혼자가 **Sodium보다 지형 +22%, 엔티티 +17%**, 최적화 모드 묶음보다 +28% / +21%, 바닐라보다 +87% / +82%. 끊김 지표(1% 낮은 FPS)와 한 바퀴 돌 때도 가장 높아요.

**② 빠른 그래픽 카드** (그리기 명령을 바로 버리는 드라이버로 CPU 쪽 비용만 잰 값, 조합을 번갈아 두 번 잰 평균)

| 조합 | 지형 장면 FPS | 1% 낮은 FPS | 한 바퀴 돌 때 | 엔티티 장면 FPS | 1% 낮은 FPS | 한 바퀴 돌 때 |
|---|---|---|---|---|---|---|
| 바닐라 | 880 | 358 | 879 | 414 | 161 | 412 |
| Sodium | 3198 | 946 | 1763 | 747 | 253 | 681 |
| Sodium + 최적화 모드 묶음 | 2968 | 835 | 1359 | 732 | 296 | 697 |
| Iridium + Sodium | 3775 | 893 | 1878 | **917** | **361** | **811** |
| **Iridium 혼자** | **3890** | **1058** | **3794** | 846 | 311 | 808 |

→ Iridium 혼자가 **Sodium보다 지형 +22%, 시야를 돌릴 때 2.2배, 엔티티 +13%**, 엔티티 끊김 지표(1% 낮은 FPS) +23%. 최적화 모드 묶음보다 지형 +31%, 엔티티 +16%. 바닐라보다 지형 4.4배, 엔티티 2.0배. 엔티티 장면만은 Iridium + Sodium이 약 8% 더 높았어요(측정 오차 정도). 이 경우엔 모두 모니터 주사율(60~240Hz)보다 훨씬 높아서 체감 차이는 작아요.

**지형**
- **안 보이는 면 건너뛰기** — 카메라 반대쪽을 향한 블록 면은 방향별로 통째로 건너뜀
- **지형 묶어 그리기** — 256x512x256 블록 구역을 버퍼 하나에 모아 구역마다 그리기 명령 한 번, OpenGL 명령을 직접 보냄
- **물·유리 묶어 그리기** — 반투명 층도 먼 것부터 순서를 지키며 묶어서 그림
- **카메라가 움직일 때 가벼운 가림 계산** — 시야를 돌리는 동안 비용이 이득보다 크면 가림 계산을 건너뜀
- **그릴 목록 빨리 만들기** — 매 프레임 지형 그리기 목록을 바닐라보다 가볍게 한 번에 만듦
- **가려진 지형 숨기기 (자동)** — CPU의 작은 깊이 버퍼로 산·땅 뒤에 완전히 가려진 지형·물을 거름. 이 컴퓨터에서 실제로 더 빠른지 몇 초마다 켜고 끈 시간을 재서, 빠를 때만 켭니다. 카메라가 멈춰 있으면 지난 계산을 다시 씁니다
- **나뭇잎 안쪽 면 건너뛰기** — 나무 속 깊이 묻힌 잎 면은 만들지 않음
- **셰이더 계산 순서** — 정점마다 행렬 곱셈을 절반으로 (결과 같음)

**엔티티**
- **가려진 엔티티 숨기기** — 벽·땅 뒤의 몹·아이템·상자를 같은 프레임에 정확히 거름
- **몹 모델 뒷면 건너뛰기** — 카메라 반대쪽을 향한 몹·상자 모델 면은 만들지 않음 (화면 같음)
- **빈 윤곽선 합성 건너뛰기** — 발광 엔티티가 없을 때 화면 전체 윤곽선 합성을 건너뜀
- **엔티티 틱 가볍게** — 물·용암이 없는 곳의 잠김 검사, 움직이지 않는 엔티티의 충돌 찾기, 닫힌 상자의 뚜껑 틱을 건너뜀 (결과 같음, 몹이 많은 곳의 끊김 감소)
- **안 보이는 몹 틱 줄이기** — 화면에 안 그려진 가만히 있는 몹·아이템은 보일 때만 필요한 계산을 건너뜀. 보이면 바로 원래대로 (소리 내는 몹·보스·움직이는 몹은 그대로)
- **메모리 정리 끊김 줄이기** — 몹·아이템을 그릴 때 매 프레임 생기던 쓰레기 메모리를 크게 줄여서, 메모리 정리(GC)로 생기는 순간 끊김이 줄어듦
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

Measured on the same PC (4 CPU cores), same world, same spot, render distance 12. The average of four fixed view directions is shown, plus a full turn. Runs on this machine vary by about ±8%.
"Sodium + optimization pack" = Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, MoreCulling.

**① Weak GPU** (llvmpipe software rendering, like integrated graphics or an old laptop where FPS is actually short)

| Setup | Terrain FPS | 1% low | Entity FPS | 1% low | Full turn (terrain/entity) |
|---|---|---|---|---|---|
| Vanilla | 7.1 | 5.0 | 6.6 | 4.7 | 6.9 / 6.6 |
| Sodium | 10.9 | 7.8 | 10.3 | 7.4 | 11.0 / 9.1 |
| Sodium + optimization pack | 10.4 | 7.6 | 9.9 | 7.4 | 10.3 / 10.8 |
| Iridium + Sodium | 10.7 | 6.9 | 10.2 | 7.5 | 11.4 / 10.5 |
| **Iridium alone** | **13.3** | **9.9** | **12.0** | **8.6** | **14.6 / 13.0** |

→ Iridium alone is **+22% (terrain) / +17% (entities) over Sodium**, +28% / +21% over the optimization pack and +87% / +82% over vanilla, with the best 1% lows and the best full-turn numbers.

**② Fast GPU** (a driver that discards draw calls, so only the CPU cost is measured; average of two interleaved rounds)

| Setup | Terrain FPS | 1% low | Full turn | Entity FPS | 1% low | Full turn |
|---|---|---|---|---|---|---|
| Vanilla | 880 | 358 | 879 | 414 | 161 | 412 |
| Sodium | 3198 | 946 | 1763 | 747 | 253 | 681 |
| Sodium + optimization pack | 2968 | 835 | 1359 | 732 | 296 | 697 |
| Iridium + Sodium | 3775 | 893 | 1878 | **917** | **361** | **811** |
| **Iridium alone** | **3890** | **1058** | **3794** | 846 | 311 | 808 |

→ Iridium alone is **+22% (terrain), 2.2x while turning and +13% (entities) over Sodium**, with +23% better entity 1% lows. Over the optimization pack it is +31% (terrain) / +16% (entities), and over vanilla 4.4x / 2.0x. Only in the entity scene was Iridium + Sodium about 8% higher (within run-to-run noise). Every setup here is far above monitor refresh rates, so the difference you feel is small.

**Terrain**
- **Back-face skipping** — block faces pointing away from the camera are skipped per direction group
- **Region batching** — terrain in 256x512x256-block regions shares one buffer and is drawn with one multi-draw call per region, issued directly to OpenGL
- **Water and glass batching** — the translucent layer is batched too, keeping the far-to-near order
- **Cheap occlusion while turning** — while the camera keeps moving, the occlusion pass is skipped when it would cost more than it saves
- **Faster draw list** — the per-frame terrain draw list is built in one lighter pass than vanilla
- **Occlusion culling (automatic)** — a small CPU depth buffer removes terrain and water completely hidden behind hills and ground. Iridium times frames with it on and off every so often and keeps it on only when it is faster on your PC; a still camera reuses the last result
- **Inner leaf culling** — leaf faces buried deep inside trees are not built
- **Shader math order** — half the matrix multiplications per vertex (same result)

**Entities**
- **Hidden entity culling** — mobs, items and chests behind walls are removed exactly, in the same frame
- **Model back-face skipping** — mob and chest model faces pointing away from the camera are never built (same picture)
- **Empty outline pass skipping** — the full-screen glowing-outline blend is skipped when no outline was drawn
- **Lighter entity ticks** — the water/lava check is skipped where no fluid is nearby, still entities skip the collision search, and closed chests skip their lid tick (same result, less stutter with many mobs)
- **Skip hidden mob ticks** — still mobs and items that were not drawn skip work that only matters on screen, and go back to normal as soon as they are seen (mobs that make sounds, bosses and moving mobs are left alone)
- **Less garbage, fewer GC hitches** — far less memory is thrown away per frame when drawing mobs and items, so garbage collection pauses happen less often
- **Far entity / block entity / sign text culling** (adjustable; players, projectiles and bosses are always shown)
- **Particle limit**, **FPS limit while the window is unfocused**

**Compatibility**
- With Sodium installed, Iridium leaves terrain to Sodium and keeps its other features.
- With EntityCulling or Dynamic FPS installed, the overlapping feature is left to them.
- Tested together with Lithium, FerriteCore, ImmediatelyFast, ModernFix and MoreCulling.

Settings: Esc → Options → `Iridium` button at the top left
