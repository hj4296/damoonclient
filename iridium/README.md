# ◆ Iridium

<img src="logo.png" width="128" align="right" alt="Iridium 로고">

**화면은 그대로, FPS는 크게.** 마인크래프트 **Fabric 1.21.11**용 클라이언트 최적화 모드입니다.

"그려도 화면에 한 점도 안 나오는 것"을 찾아서 그래픽 카드에 보내지 않는 것이 핵심입니다.
카메라 반대쪽을 향한 면, 산·땅 뒤에 완전히 가려진 지형·물, 벽 뒤의 몹과 상자를 거르고,
남은 지형은 구역째 묶어서 한 번에 그립니다. 거르는 기준을 모두 보수적으로 잡아서, 켜고 끈 화면이 픽셀 단위로 같습니다.

## 비교 (같은 컴퓨터, 같은 월드, 연달아 잰 값)

{{RESULTS}}

## 기능

### 지형 (Sodium 같은 지형 렌더러 교체 모드가 없을 때)

| 기능 | 기본값 | 내용 |
|---|---|---|
| 안 보이는 면 건너뛰기 | 켬 | 조각을 만들 때 면을 방향별(축 6방향 + 풀·꽃 같은 X자 4방향)로 모아 두고, 카메라 반대쪽을 향한 방향은 통째로 보내지 않음 |
| 지형 묶어 그리기 | 켬 | 가까운 조각 256개(8x4x8)를 큰 버퍼 하나에 모아, 구역마다 `glMultiDrawElementsBaseVertex` 한 번으로 그림. 조각마다 따로 보내던 명령·상태 바꾸기가 사라짐 |
| 나뭇잎 안쪽 면 건너뛰기 | 켬 | 잎 두 겹을 뚫고 봐야만 보이는 나무 속 잎 면은 만들지 않음 |
| 가려진 지형 숨기기 | 켬 (자동) | CPU에서 작은 깊이 버퍼(가로 192픽셀)에 꽉 찬 블록 덩어리를 가리개로 그리고, 완전히 가려진 지형 조각·면 묶음·물(반투명 층)과 화면 밖으로 나간 부분을 그리지 않음. 가림 계산도 CPU를 쓰므로 몇 초마다 켬/끔 프레임 시간을 짧게 재서 **이 컴퓨터에서 더 빠를 때만** 씀 (그래픽 카드가 느린 컴퓨터에서는 켜지고, 빠른 그래픽 카드에서는 꺼짐). 카메라가 멈춰 있으면 지난 계산을 그대로 다시 씀 |
| 그릴 목록 빨리 만들기 | 항상 | 바닐라가 프레임마다 모든 조각을 돌며 그릴 목록을 만드는 단계를 더 가벼운 코드로 대신함 (조각마다 시계 읽기·행렬 복사 없음, 순서·결과는 같음) |
| 셰이더 계산 순서 | 항상 | `ProjMat * ModelViewMat * v` 를 `ProjMat * (ModelViewMat * v)` 로 바꿔 정점마다 행렬 곱셈 64번 → 32번 (결과 같음) |

**가려진 지형 숨기기가 화면을 바꾸지 않는 이유**
- 가리개는 실제로 그려지는 꽉 찬 불투명 블록 덩어리 안쪽에만 놓고, 픽셀을 *완전히* 덮을 때만, 그 픽셀 안에서 가장 *먼* 깊이로 기록합니다.
- 검사하는 상자는 카메라를 향한 면을 픽셀마다 그 면의 가장 *가까운* 깊이로 비교하고, 반 픽셀 넓혀서 조금이라도 닿는 픽셀은 모두 봅니다.
- 실제 화면과 같은 투영·시점 행렬(화면 흔들림 포함)을 쓰고, 카메라 바로 앞을 지나는 상자는 항상 보이는 것으로 칩니다.
- 측정 도구의 확인 모드는 같은 장면을 켜고/끄고/다시 켜서 찍은 세 장을 비교합니다. 다른 픽셀은 구름·동물 움직임뿐이었습니다.

### 엔티티·블록 엔티티

| 기능 | 기본값 | 내용 |
|---|---|---|
| 가려진 엔티티 숨기기 | 켬 | 지형 가림 버퍼로 같은 프레임에 정확히 거르고(그림자 범위까지 포함), 따로 도는 스레드가 블록 사이를 광선으로 살펴 더 거름. 플레이어·이름표·발광·끈으로 묶인 엔티티는 항상 그림 |
| 먼 엔티티 숨기기 | 켬 · 64칸 | 설정한 거리보다 먼 몹·동물·아이템 등은 그리지 않음 |
| 플레이어는 항상 표시 | 켬 | 다른 플레이어는 거리와 상관없이 보임 (PvP용) |
| 먼 블록 엔티티 숨기기 | 켬 · 48칸 | 상자·표지판·현수막·머리·침대 등 |
| 먼 표지판 글자 숨기기 | 켬 · 24칸 | 나무판은 보이고 글자만 건너뜀. 망원경으로 보면 글자가 보임 |
| 파티클 개수 제한 | 켬 · 4000개 | TNT 폭발·농장 근처에서 갑자기 FPS가 떨어지는 것을 막음 |
| 창 비활성 시 FPS 제한 | 켬 · 30 FPS | 다른 창을 볼 때 CPU·그래픽카드·배터리 절약 |

### 일부러 숨기지 않는 것
- 화살·삼지창·엔더 진주·폭죽 같은 **투사체**, 엔더 드래곤·위더·가디언 같은 **보스**, **발광 효과**, 번개
- 서버가 홀로그램 등에 쓰는 **디스플레이 엔티티**, 내가 타고 있는 탈것, **신호기 빛줄기**처럼 원래 멀리서 보이게 만든 블록 엔티티

## 다른 모드와 함께 쓰기
- **Sodium** (또는 Embeddium 등 지형 렌더러를 바꾸는 모드)이 있으면 지형 기능은 자동으로 꺼지고 그 모드에 맡깁니다. 엔티티·파티클·FPS 기능은 그대로 켜져요.
- **EntityCulling**이 있으면 광선 검사는 그쪽에 맡깁니다.
- **Dynamic FPS**가 있으면 창 비활성 FPS 제한은 그쪽에 맡깁니다.
- Lithium, FerriteCore, ImmediatelyFast, ModernFix, MoreCulling과 함께 자동 테스트를 돌립니다.

## 설정 여는 법
- **ESC → 설정 → 왼쪽 위 `Iridium`**
- Damoon Core가 있으면 **오른쪽 Shift 메뉴 → `◆ Iridium 최적화`**

맨 위 `Iridium 최적화` 버튼으로 전체를 껐다 켜면서 FPS를 비교해 볼 수 있어요. 설정은 `config/iridium.json`에 저장됩니다.

## Damoon 런처와의 연동
"최적화" 옵션이 켜진 **Fabric 1.21.11** 인스턴스에는 런처가 Iridium을 자동으로 설치·업데이트합니다.
(릴리스의 `iridium-fabric-1.21.11.jar` 를 받음. 모드 목록에서 끄면 다시 설치하지 않음)

## 모드린스 배포
- 로고: [`logo.png`](logo.png) (512x512). 게임 안 아이콘은 `assets/iridium/icon.png` (256x256)
- 소개 글: [`MODRINTH.md`](MODRINTH.md) (한국어·영어)
- 버전 설명: [`CHANGELOG.md`](CHANGELOG.md)
- 올릴 파일: `gradle build` 후 `fabric-1.21.11/build/libs/iridium-fabric-1.21.11-<버전>.jar` (`-sources` 가 붙지 않은 것)
- 필요한 모드: Fabric API · 환경: 클라이언트 전용 · 게임 버전: 1.21.11 · 로더: Fabric

## 빌드 · 테스트

```bash
cd iridium/fabric-1.21.11
gradle build                 # build/libs/iridium-fabric-1.21.11-<버전>.jar
gradle runClientGameTest     # 실제 게임을 켜서 자동 테스트 (화면 필요, 리눅스는 Xvfb)
gradle runClientGameTest -Pextra_mods=<폴더>   # 그 폴더의 모드 jar(Sodium 등)를 함께 넣고 테스트
```

**성능 측정** (`iridium/bench.sh`): 실제 월드를 불러와 같은 자리에서 네 방향을 보며 FPS를 잽니다.

```bash
bash iridium/bench.sh vanilla iridium sodium sodiumpack iridium+sodium
```
- 처음 한 번 벤치마크 월드를 만들고(`WORLD=<폴더>` 로 다른 월드 지정 가능), 비교할 모드는 Modrinth에서 받아 둡니다.
- `지형` 장면과 몹을 깔아 둔 `엔티티` 장면을 따로 재고, 결과는 `iridium/iridium-bench-all.txt` 에 쌓입니다.
- `BENCH_NOOP=1`: 그리기 명령을 버려서 그래픽 카드 몫을 0으로 만들고 게임 쪽 CPU 비용만 잽니다 (아주 빠른 그래픽 카드를 가정한 값).
- 네 방향(고정)을 잰 뒤 한 바퀴 도는 구간(`회전`)도 잽니다. 결과 줄의 `평균`은 고정 네 방향 평균이고, `회전=`은 매 프레임 시야가 바뀌는 경우(움직이며 플레이할 때와 비슷)입니다.
- `BENCH_ARGS="-Diridium.bench.verify=true"`: 방향마다 가림 컬링을 켜고/끄고/다시 켠 스크린샷을 찍어 화면이 같은지 확인 (`-Diridium.bench.verifyfield=enabled` 면 Iridium 전체를 켜고 끔)
- `BENCH_ARGS="-Diridium.bench.ab=<설정 이름>"`: 한 번 실행하는 안에서 그 설정을 짧게 번갈아 끄고 켜며 따로 잼 (실행마다 흔들리는 기계 속도의 영향 없이 한 기능의 효과만 봄)
- 그래픽 카드가 없는 컴퓨터(llvmpipe)에서도 돌아갑니다. 이때는 그래픽 카드 일까지 CPU가 하므로, 그리는 양을 줄이는 효과가 그대로 FPS에 나옵니다.

GitHub Actions(`iridium.yml`)는 게임 안 자동 테스트를 **Iridium 단독**, 그리고 **Sodium·Lithium·EntityCulling·ImmediatelyFast·FerriteCore·ModernFix·MoreCulling과 함께** 두 번 돌리고,
결과를 `ci/iridium-fabric-1.21.11`, `ci/iridium-compat-fabric-1.21.11` 브랜치에 올립니다.

## 코드 구조

```
src/main/java/net/damoon/iridium/
  Iridium.java, IridiumConfig.java, IridiumMixinPlugin.java   시작점·설정·믹스인 켜고 끄기 (Sodium 있으면 지형 쪽 끔)
  terrain/
    FaceSorter, FaceData, FaceCulling   면을 방향별로 늘어놓기 / 카메라 반대쪽 묶음 거르기
    RegionRenderer, RegionArena         구역 버퍼에 조각 모으기, 구역마다 한 번에 그리기
    LeafCulling                         나무 속 잎 면 건너뛰기
    OccluderBoxes                       조각의 꽉 찬 블록 덩어리 → 가리개 상자, 물·실 층 상자
    OcclusionCuller                     CPU 깊이 버퍼: 가리개 그리기·상자 검사 (가림 컬링), 멈춘 카메라에서 다시 쓰기
    OcclusionGovernor                   가림 컬링을 켬/끔 번갈아 재서 더 빠를 때만 쓰기
    ChunkListBuilder                    바닐라 대신 그릴 조각 목록 만들기
    DepthCulling                        같은 버퍼로 엔티티·블록 엔티티 거르기
  cull/Occlusion.java                   따로 도는 스레드의 광선 검사 (엔티티)
  render/ShaderPatch.java               셰이더 계산 순서 바꾸기
  bench/                                성능 측정 (-Diridium.bench 일 때만 동작)
  mixin/                                게임 코드에 끼워 넣는 부분
src/gametest/   실제 게임 자동 테스트 (배포 jar에는 안 들어감)
```
