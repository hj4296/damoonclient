# 🌙 Damoon Client

마인크래프트 **1.8.9 ~ 26.3** 을 지원하는 데스크톱 런처입니다.
버전 설치, 모드로더 설치, 모드 검색·설치, 최적화까지 한 화면에서 처리합니다.

## Damoon Core (게임 안 기능)

**1.8.9 Forge**, **1.21.1 Fabric**, **1.21.11 Fabric**에서 자동으로 설치되는 Damoon 전용 모드입니다 (`core/` 폴더).
세 버전이 같은 코드(`core/common`)를 써서 화면과 기능이 똑같습니다.

- **다문 모드 메뉴** (오른쪽 Shift): 왼쪽 분류(전체·화면 표시·전투·화면 효과·편의·최적화), 검색, 카드마다 아이콘·설명·켜기 스위치, 카드의 '설정'을 누르면 그 모드의 세부 설정(스위치·슬라이더·색·고르기)
- **HUD 편집**: 끌어서 옮기기(가운데·가장자리·다른 HUD에 자석처럼 붙음), 휠로 크기 50~200%, 오른쪽 클릭으로 그 모드 설정
- **다문 첫 화면**: 별이 반짝이는 밤하늘, 별똥별, 언덕, 다문 로고, 팁
- **1.7 애니메이션** (세 버전 모두, 기본으로 켜짐): 칼 막기, 블록히트(막으며 휘두르기), 공격 쿨다운 모션 없애기 / 1.8.9: 맞으면 갑옷도 빨갛게, 먹는 중에도 휘두르기 보이기
- HUD: FPS · CPS · 핑 · 좌표/방향 · 키스트로크 · 갑옷 · 포션 · 시계 등
- 줌(C, 휠로 배율), 자유 시점(왼쪽 Alt), 십자선 꾸미기, 낮은 불꽃, 흔들림 없애기, 풀브라이트, 항상 달리기, 토글 웅크리기
- **다문 최적화**: 멀리 있는 몹·아이템·플레이어·이름표·파티클·상자 같은 블록 엔티티를 그리지 않기, 파티클 개수 제한, 다른 창을 볼 때·메뉴에서 FPS 낮추기, 움직이는 텍스처 줄이기(1.8.9), FPS 부스트(무거운 그래픽 설정을 한 번에 가볍게)
  - 직접 재 보기: 게임을 `-Ddamoon.bench=true`로 켜고 월드에 들어가면 몹 700·아이템 600·상자·파티클이 많은 장면을 만들어 최적화를 껐을 때와 켰을 때를 번갈아 재고 `config/damoon-bench.txt`에 적습니다
  - 그래픽 카드 없는 테스트 환경(소프트웨어 렌더링)에서 잰 값: 1.8.9 103.1 → 116.1 FPS (1.13배), 1.21.11 8.2 → 10.2 FPS (1.24배). 몹이 많은 곳일수록, 컴퓨터마다 차이가 납니다

GitHub Actions(`core.yml`)가 빌드한 뒤 가상 화면에서 실제로 게임을 켜 메뉴·HUD·줌을 눌러 보고, 스크린샷을 `ci/<버전>` 브랜치에 올립니다.

## 모든 망토 (`capes-mod/`)

Mojang 공식 망토 **50종**을 골라 입는 모드입니다. Damoon Core와 같은 버전(1.8.9 Forge, 1.21.1 Fabric, 1.21.11 Fabric)에 자동으로 설치되고, 다른 런처에서도 `allcapes-*.jar`만 mods 폴더에 넣어 따로 쓸 수 있습니다.

- 여는 법: 게임에서 **J** · 설정 → 스킨 사용자 지정 → **✦ 망토 고르기** · 오른쪽 Shift 메뉴 → **✦ 망토**
- 왼쪽에서 내 캐릭터가 돌면서 망토를 미리 보여 주고, 누르는 즉시 입습니다
- **다른 사람에게도 보이기**: 고른 망토를 망토 서버(`server/capes-worker.js`, Cloudflare Workers)에 올리고, 같은 모드를 쓰는 사람끼리 서로 보입니다
  - 올릴 때는 Mojang 세션 서버로 진짜 그 계정인지 확인하므로(서버 접속 때와 같은 방식) 남의 망토를 바꿀 수 없습니다
  - 그래서 **정품 로그인**일 때만 올라가고, 이 모드를 안 쓰는 사람에게는 보이지 않습니다
- 망토 그림은 `textures.minecraft.net`에서 받아 `<게임 폴더>/allcapes/cache`에 저장합니다
- 공식 런처의 스킨 화면에는 나오지 않습니다 (그 화면은 Mojang 계정에 실제로 있는 망토만 보여 줌)

자세한 내용은 [`capes-mod/README.md`](capes-mod/README.md)를 보세요.

## 주요 기능

| 기능 | 내용 |
|---|---|
| 버전 | Mojang 공식 목록에서 1.8.9 이후 모든 정식 버전(+ 선택 시 스냅샷)을 자동으로 불러옴. 26.4 같은 새 버전도 코드 수정 없이 표시 |
| 모드로더 | Fabric, Quilt, Forge, NeoForge, Legacy Fabric(1.8.9용 Fabric) — 선택한 버전에서 쓸 수 있는 로더만 활성화 |
| 모드 | Modrinth 검색 → 원클릭 설치, **필수 의존성 자동 설치**(Fabric API 등), 켜기/끄기, 삭제, 일괄 업데이트, .jar 드래그 앤 드롭 |
| 최적화 | 아래 "최적화" 참고 |
| 자바 | Mojang 공식 Java 런타임을 버전에 맞게 자동 설치 (1.8.9→Java 8, 1.20.5+→21, 26.x→25) |
| 계정 | Microsoft 정품 계정 로그인 — 이메일·비밀번호만 입력 (리프레시 토큰은 OS 보안 저장소로 암호화) / 오프라인 계정 (닉네임만, 아래 참고) |
| 인스턴스 | 인스턴스마다 모드·월드·설정이 분리, 메모리·해상도·자동 접속 서버·JVM 인자 개별 설정 |

### 버전별 로더 지원

| MC 버전 | 사용 가능 로더 |
|---|---|
| 1.8.9 ~ 1.12.2 | Forge, Legacy Fabric |
| 1.14 ~ 1.20.1 | Fabric, Quilt, Forge |
| 1.20.2 ~ 1.21.11 | Fabric, Quilt, Forge, NeoForge |
| 26.1 ~ 26.3 | Fabric, Quilt, NeoForge (+ Forge가 지원하는 경우) |

실제 지원 여부는 각 로더 서버에 실시간으로 조회해서 결정합니다.

### 최적화

- **최적화 팩 자동 설치** — 버전·로더에 맞는 파일이 있는 모드만 골라 설치하고, 없으면 건너뜁니다.
  - Fabric/Quilt: Sodium, Lithium, FerriteCore, EntityCulling, ImmediatelyFast, ModernFix, MoreCulling, Dynamic FPS, Krypton (+ 구버전은 Starlight, LazyDFU)
  - NeoForge: Sodium(없으면 Embeddium), FerriteCore, ModernFix, EntityCulling, ImmediatelyFast, Dynamic FPS
  - Forge: Embeddium/Rubidium, FerriteCore, ModernFix, EntityCulling, ImmediatelyFast, Dynamic FPS, **1.8.9는 Patcher**
- **GC 튜닝** — Java 21+ 이고 메모리 4GB 이상이면 세대별 ZGC(프레임 끊김 감소), 그 외에는 클라이언트용 G1 설정
- **메모리 자동 할당** — 시스템 RAM과 설치된 모드 수에 맞춰 권장값 계산 (RAM의 절반 이하)
- **빠른 실행** — 첫 실행에 모든 파일을 SHA1로 검증한 뒤, 다음부터는 크기만 비교해 바로 시작 ("파일 검증 후 실행"으로 전체 재검증)
- **병렬 다운로드** — 에셋 32개, 라이브러리 16개 동시 다운로드 + 재시도
- **초기 옵션** — 새 인스턴스에 한국어, 렌더 거리 10, 엔티티 그림자 끔, (1.8.9) VBO/FBO 켬

> OptiFine은 배포 라이선스상 자동 설치가 불가능합니다. 원하면 "파일에서 추가"로 직접 넣으세요.

## .exe 만들기

### 방법 1 — 내 PC에서 (가장 쉬움)
1. [Node.js](https://nodejs.org) LTS 설치
2. 이 폴더의 **`build-exe.bat` 더블클릭**
3. 끝나면 `dist` 폴더가 열립니다
   - `DamoonClient-Setup-1.0.0.exe` — 설치 프로그램 (바탕화면·시작 메뉴 바로가기 생성)
   - `DamoonClient-Portable-1.0.0.exe` — 설치 없이 바로 실행

### 방법 2 — GitHub에서 자동 빌드 (PC에 아무것도 설치 안 해도 됨)
1. GitHub에 새 저장소를 만들고 이 폴더 전체를 업로드
2. 저장소의 **Actions** 탭 → "Build Damoon Client" 실행이 자동으로 시작
3. 5~10분 뒤 실행 결과 아래 **Artifacts**에서 Windows/macOS/Linux 파일 다운로드
4. `v1.0.0` 같은 태그를 만들면 **Releases**에도 자동으로 올라갑니다

> 코드 서명이 없어서 처음 실행할 때 Windows SmartScreen 경고가 뜰 수 있습니다. "추가 정보 → 실행"을 누르면 됩니다.

## 개발 모드

```bash
npm install
npm start          # 개발 모드 실행
npm test           # 단위 테스트 (오프라인)
```

## 로그인 없이 플레이 (공식 런처 사용)

**공식 런처로 플레이** 버튼을 누르면 Damoon이 버전·모드로더·모드·최적화를 준비한 뒤 공식 Minecraft Launcher에 `Damoon · 인스턴스이름` 프로필을 추가합니다.
공식 런처 → Minecraft: Java Edition → 설치 버전에서 그 프로필로 플레이하면 됩니다. 로그인은 공식 런처 계정을 씁니다.

## Microsoft 로그인

**계정 → Microsoft 로그인**을 누르면 Microsoft 공식 로그인 창이 뜹니다. 이메일과 비밀번호만 입력하면 끝이고, Azure 앱 등록이나 Client ID 입력은 필요 없습니다.

- 로그인 창은 `login.live.com` 공식 페이지 그대로입니다. 비밀번호는 Microsoft 창에만 입력되고 Damoon은 보거나 저장하지 않습니다
- 공식 Minecraft 런처와 여러 오픈소스 런처가 쓰는 공개 로그인 방식(공개 클라이언트 ID)을 사용합니다
- 로그인 뒤에는 Microsoft → Xbox Live → Minecraft 순서로 인증하고, 리프레시 토큰은 OS 보안 저장소로 암호화해 둡니다
- 정품(Java Edition) 계정만 게임을 실행할 수 있습니다

직접 등록한 Azure 앱을 쓰고 싶다면 환경 변수 `DAMOON_MS_CLIENT_ID`를 설정하면 예전처럼 기기 코드 방식으로 로그인합니다.

## 오프라인 계정

**계정 → 오프라인 계정**에서 닉네임(영어·숫자·밑줄, 3~16글자)만으로 계정을 만듭니다.

| | |
|---|---|
| ✕ 정품 인증 서버 | 공식 서버, 대부분의 큰 서버처럼 정품 인증을 하는 서버는 못 들어가요. 들어가려 하면 모장 서버에 묻지 않고 바로 "정품 인증을 하는 서버예요" 안내가 떠요 |
| ✓ 비정품 허용 서버 | 정품 인증을 꺼 둔 서버(`online-mode=false`)는 들어갈 수 있어요 |
| ✕ 랜(LAN) | 내 월드 랜 공개(일시정지 화면 버튼과 `/publish` 명령 모두)와 랜 월드 찾기를 막아요 |
| ✓ 망토 | 그대로 고를 수 있어요. 정품 인증을 못 해서 망토 서버에는 안 올라가고 내 화면에만 보여요 |
| ✓ 스킨 | 계정 목록의 **스킨** 버튼으로 PNG 파일(64×64, 옛 64×32도 자동 변환)을 올리면 내 캐릭터(1인칭 손·3인칭·인벤토리·탭 목록)에 입혀져요. 보통 팔·얇은 팔 고르기, 앞·뒤 미리 보기 |
| ✓ 시간 제한 | 체험판이 아니라서 시간 제한이 없어요 |

- 마인크래프트 자바 에디션을 산 **Microsoft 계정으로 한 번 로그인한 뒤에** 만들 수 있어요 (게임을 산 사람만 쓰도록, Prism Launcher 같은 다른 런처와 같은 방식)
- 랜 막기·스킨은 Damoon Core가 맡으므로 Damoon Core가 들어가는 인스턴스(1.8.9 Forge, 1.21.1 Fabric, 1.21.11 Fabric)에서만 실행돼요
- UUID는 마인크래프트 서버가 오프라인 플레이어에게 주는 것과 같은 방식(`OfflinePlayer:<닉네임>`의 버전 3 UUID)이라, 비정품 서버에서 인벤토리·위치가 그대로 이어져요
- 런처는 게임에 `-Ddamoon.offline=true`, `-Ddamoon.skin=<스킨 파일>`, `-Ddamoon.skin.model=classic|slim` 을 넘겨요. 스킨 파일은 데이터 폴더의 `skins/<UUID>.png`에 저장돼요

## 폴더 구조

```
데이터 폴더 (Windows: %APPDATA%\.damoon, macOS: ~/Library/Application Support/damoon, Linux: ~/.damoon)
├── versions/     버전 JSON·jar (인스턴스끼리 공유 → 디스크 절약)
├── libraries/    라이브러리 (공유)
├── assets/       에셋 (공유)
├── runtime/      자동 설치된 Java
├── skins/        오프라인 계정이 올린 스킨
└── instances/<이름>/   인스턴스별 mods, saves, config, options.txt
```

## 코드 구조

```
main.js                  Electron 메인 프로세스 (IPC)
preload.js               화면 ↔ 메인 브리지
src/core/
  versions.js            버전 목록, 버전 JSON 상속 병합
  install.js             클라이언트·라이브러리·네이티브·에셋 설치
  java.js                Java 런타임 자동 설치
  launch.js              실행 인자 생성 (구형 minecraftArguments / 신형 arguments 모두)
  optimize.js            GC 튜닝, 메모리 계산, 최적화 모드 프리셋
  mods.js                Modrinth 검색·설치·의존성·업데이트
  auth.js                Microsoft 로그인 창 → Xbox → Minecraft 인증, 오프라인 계정
  skins.js               오프라인 계정 스킨 검사·저장
  instances.js           인스턴스 관리, 설치→실행 흐름
  damooncore.js          Damoon Core · 모든 망토 자동 설치
  loaders/fabric.js      Fabric / Quilt / Legacy Fabric
  loaders/forge.js       Forge / NeoForge (설치기 프로세서 직접 실행)
src/renderer/            화면 (HTML/CSS/JS)
core/                    Damoon Core (게임 안 기능 모드, 버전별)
capes-mod/               모든 망토 모드 (common: 버전 공통 코드, 버전별 폴더)
server/capes-worker.js   망토 공유 서버 (Cloudflare Workers + KV)
tools/cape_probe.py      공식 망토 목록 확인 도구
```

## 알려진 제한

- Apple Silicon Mac에서 1.8.9~1.18 은 x64 Java(Rosetta)로 실행됩니다.
- Forge 1.13~1.16 초기 빌드 중 일부는 설치기 형식이 달라 실패할 수 있습니다. 이 경우 같은 버전의 다른 Forge 빌드를 선택하세요.
- 이 저장소의 테스트는 오프라인 로직만 검사합니다. 실제 다운로드·실행은 각 OS에서 직접 확인하세요.
