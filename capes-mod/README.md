# ✦ 모든 망토 (All Capes)

Mojang 공식 망토 **50종**을 골라 입는 마인크래프트 모드입니다.

| 버전 | 로더 | 파일 |
|---|---|---|
| 1.21.11 | Fabric (+ Fabric API) | `allcapes-fabric-1.21.11.jar` |
| 1.21.1 | Fabric (+ Fabric API) | `allcapes-fabric-1.21.1.jar` |
| 1.8.9 | Forge | `allcapes-forge-1.8.9.jar` |

Damoon Client로 실행하면 자동으로 설치됩니다. 다른 런처라면 jar를 `mods` 폴더에 넣으세요.

## 쓰는 법

- 게임에서 **J** (조작 설정에서 바꿀 수 있음)
- 설정 → 스킨 사용자 지정 → 왼쪽 위 **✦ 망토 고르기**
- Damoon Core가 있으면 오른쪽 Shift 메뉴 → **✦ 망토**

망토를 누르면 바로 입고, **없음**을 누르면 원래 망토로 돌아갑니다.
**다른 사람 망토 보기**를 끄면 다른 사람의 망토는 받아오지 않습니다.

## 다른 사람에게 보이는 원리

1. 망토를 고르면 모드가 Mojang 세션 서버에 "이 계정으로 접속합니다"라고 알립니다 (서버에 접속할 때와 같은 방식, 비밀번호·토큰은 보내지 않음)
2. 망토 서버(`../server/capes-worker.js`)가 Mojang에 그 알림이 진짜인지 확인한 뒤에만 `계정 → 망토`를 저장합니다
3. 다른 사람의 모드는 주변 플레이어의 망토를 망토 서버에서 한 번에 모아 받아 보여 줍니다 (10분마다 새로 확인)

그래서
- **정품 로그인**일 때만 내 망토가 올라갑니다 (오프라인·크랙 계정은 나에게만 보임)
- 이 모드를 쓰는 사람끼리만 보입니다
- 오프라인 서버(UUID 버전 3)에서는 닉네임으로 찾습니다

## 파일

```
common/java/net/damoon/capes/core/
  Cape.java       망토 목록 (assets/allcapes/capes.txt: 해시|한국어 이름|영어 이름)
  Capes.java      설정, 그림 내려받기·캐시, 망토 서버 통신 (모든 버전 공통, Java 8)
  Platform.java   버전마다 다른 부분 (텍스처 등록, 세션 등)
fabric-1.21.11/   Fabric 1.21.11 (mixin: AbstractClientPlayer#getSkin)
fabric-1.21.1/    Fabric 1.21.1
forge-1.8.9/      Forge 1.8.9 (탭 목록 플레이어 정보의 망토 값을 바꿈)
```

설정 파일: `<게임 폴더>/config/allcapes.properties`, 그림 캐시: `<게임 폴더>/allcapes/cache/`

## 빌드

| 폴더 | Gradle | Java |
|---|---|---|
| `fabric-1.21.11` | 9.2.1 | 21 |
| `fabric-1.21.1` | 8.14.3 | 21 |
| `forge-1.8.9` | 7.6.4 | 17로 실행, 8로 컴파일 |

```
cd capes-mod/fabric-1.21.11 && gradle build     # build/libs/allcapes-fabric-1.21.11-1.0.0.jar
```

GitHub Actions(`core.yml`의 `capes` 작업)가 세 버전을 빌드하고, 태그를 올리면 릴리스에 붙입니다.

## 망토 서버 다시 배포하기

`server/capes-worker.js`는 Cloudflare Workers + KV 하나로 돌아갑니다.
KV 이름공간을 만들어 `CAPES`로 연결하고 배포하면 됩니다. 주소를 바꿨다면 `Capes.java`의 `DEFAULT_SERVER`나
설정 파일의 `server=`를 고치세요.

| 요청 | 내용 |
|---|---|
| `POST /v1/select` | `{name, serverId, cape}` — Mojang `hasJoined`로 확인 뒤 저장 (`cape: null`이면 지움) |
| `POST /v1/lookup` | `{uuids: [...], names: [...]}` → 각자의 망토 해시 (한 번에 100명까지) |

## 망토 목록 갱신

새 공식 망토가 나오면 `python3 tools/cape_probe.py`로 위키에서 텍스처 해시를 모아 `capes.txt`에 한 줄씩 추가하세요.
