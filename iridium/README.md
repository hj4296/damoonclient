# ◆ Iridium

Damoon Client의 **가벼운 클라이언트 최적화 모드**입니다. (Fabric 1.21.11)

Sodium·Lithium 같은 최적화 모드가 손대지 않는 부분 — **"멀리 있어서 어차피 잘 안 보이는데 그리느라 FPS를 잡아먹는 것들"** — 을 줄여 줍니다.
Sodium 등과 **함께** 쓰는 것을 전제로 만들었고, Iridium 혼자서도 동작합니다.

## 기능

| 기능 | 기본값 | 내용 |
|---|---|---|
| 먼 엔티티 숨기기 | 켬 · 64칸 | 설정한 거리보다 먼 몹·동물·아이템 등은 그리지 않음. 몹 농장, 사람 많은 서버에서 효과가 큼 |
| 플레이어는 항상 표시 | 켬 | 다른 플레이어는 거리와 상관없이 보임 (PvP용) |
| 먼 블록 엔티티 숨기기 | 켬 · 48칸 | 상자·표지판·현수막·머리·침대 등. 큰 창고·마을에서 효과가 큼 |
| 먼 표지판 글자 숨기기 | 켬 · 24칸 | 표지판 나무판은 보이고 글자만 건너뜀. 망원경으로 보면 글자가 보임 |
| 파티클 개수 제한 | 켬 · 4000개 | TNT 폭발·농장 근처에서 갑자기 FPS가 떨어지는 것을 막음 |
| 창 비활성 시 FPS 제한 | 켬 · 30 FPS | 다른 창을 볼 때 CPU·그래픽카드·배터리 절약 (Dynamic FPS가 있으면 자동으로 양보) |

### 일부러 숨기지 않는 것
- 화살·삼지창·엔더 진주·폭죽 같은 **투사체** (멀리서 날아오는 걸 봐야 피할 수 있으니까)
- 엔더 드래곤·위더 같은 **보스**, **발광 효과**가 있는 엔티티, 번개
- 서버가 홀로그램 등에 쓰는 **디스플레이 엔티티** (서버가 정한 거리를 따름)
- 내가 타고 있는 탈것, **신호기 빛줄기**처럼 원래 멀리서 보이게 만든 블록 엔티티

## 설정 여는 법
- **ESC → 설정 → 왼쪽 위 `Iridium` 버튼**
- Damoon Core가 있으면 **오른쪽 Shift 메뉴 → `◆ Iridium 최적화`**

설정 화면 위쪽에 **지난 프레임에 숨긴 엔티티·블록 엔티티·표지판 글자 수와 막은 파티클 수**가 실시간으로 표시됩니다.
맨 위 `Iridium 최적화` 버튼으로 전체를 껐다 켜면서 FPS를 비교해 볼 수 있어요. 설정은 `config/iridium.json`에 저장됩니다.

## Damoon 런처와의 연동
"최적화" 옵션이 켜진 **Fabric 1.21.11** 인스턴스에는 런처가 Damoon Core처럼 Iridium을 자동으로 설치·업데이트합니다.
(릴리스의 `iridium-fabric-1.21.11.jar` 를 받음. 모드 목록에서 끄면 다시 설치하지 않음)

## 빌드 · 테스트

```bash
cd iridium/fabric-1.21.11
gradle build                 # build/libs/iridium-fabric-1.21.11-<버전>.jar
gradle runClientGameTest     # 실제 게임을 켜서 자동 테스트 (화면 필요, 리눅스는 Xvfb)
gradle runClientGameTest -Pextra_mods=<폴더>   # 그 폴더의 모드 jar(Sodium 등)를 함께 넣고 테스트
```

자동 테스트는 평지 월드에 **멀리 소 300마리, 상자 64개, 표지판 16개**를 깔고, Iridium을 끈 상태와 켠 상태를 비교합니다.
그린 개수·숨긴 개수·FPS·파티클 수를 확인하고 스크린샷을 찍습니다.
GitHub Actions(`iridium.yml`)는 이 테스트를 **Iridium 단독**, 그리고 **Sodium·Lithium·EntityCulling·ImmediatelyFast·FerriteCore·ModernFix·MoreCulling과 함께** 두 번 돌리고,
결과를 `ci/iridium-fabric-1.21.11`, `ci/iridium-compat-fabric-1.21.11` 브랜치에 올립니다.

## 코드 구조

```
src/main/java/net/damoon/iridium/
  Iridium.java              시작점, 설정 화면 버튼
  IridiumConfig.java        config/iridium.json
  Culling.java              엔티티를 숨겨도 되는지 판단 (투사체·보스 등 예외)
  Stats.java                프레임마다 숨긴 개수 집계 (설정 화면 표시용)
  screen/IridiumScreen.java 설정 화면
  mixin/
    EntityRenderDispatcherMixin      먼 엔티티
    BlockEntityRenderDispatcherMixin 먼 블록 엔티티
    AbstractSignRendererMixin        먼 표지판 글자
    ParticleEngineMixin              파티클 개수 제한
    FramerateLimitTrackerMixin       창 비활성 FPS 제한
src/gametest/   실제 게임 자동 테스트 (배포 jar에는 안 들어감)
```
