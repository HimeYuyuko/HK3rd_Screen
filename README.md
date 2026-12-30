# HK3rd 잠금화면 — 24시 하늘 라이브 배경화면 (배포용)

[![Latest APK Download](https://img.shields.io/github/v/release/HimeYuyuko/HK3rd_Screen?label=%EC%B5%9C%EC%8B%A0%20APK%20%EB%8B%A4%EC%9A%B4%EB%A1%9C%EB%93%9C&style=for-the-badge&color=8BE9FF)](https://github.com/HimeYuyuko/HK3rd_Screen/releases/latest)

> **[▶ 최신 APK 바로 다운로드 (GitHub Releases)](https://github.com/HimeYuyuko/HK3rd_Screen/releases/latest)** — GitHub Actions가 `version.json` 기준으로 APK를 자동 빌드·서명해 Releases에 게시합니다.

시간의 흐름(00~23시)과 **자동 지역 감지 실시간 날씨**(맑음·흐림·비·눈)에 맞춰 하늘과 대기 효과가 변하고, 사용자가 **삼성 갤러리 / Google 포토에서 원하는 캐릭터 이미지를 여러 장 불러와 오프라인 AI 자동 누끼 + 매일 24시간 랜덤 셔플**로 즐길 수 있는 Android 라이브 배경화면 앱입니다.

---

## 주요 기능

- **24시간 하늘·달·구름바다 배경 (`b00.webp` ~ `b23.webp`)**: 새벽 여명 → 구름 많은 오전 → 맑은 한낮 → 석양 노을 → 매직아워 → 은하수 밤하늘까지 24시간 자연스럽게 전환됩니다.
- **폰 내장 오프라인 AI 자동 누끼 (`isnet-anime` INT8)**: 서버 전송이나 외부 API 없이 기기 내부(ONNX Runtime)에서 1~3초 만에 애니메이션 캐릭터 배경을 자동 제거합니다. (이미 투명 배경인 PNG/WebP는 누끼 끄기 가능)
- **홈 화면 / 잠금 화면 별도 캐릭터 지정**: 하나의 라이브 배경화면으로 홈과 잠금화면에 서로 다른 캐릭터·크기·위치를 각각 설정할 수 있습니다.
- **잠금화면 전용 SF 시계 (깊이 효과 / Depth Effect)**: `Orbitron` / `Oxanium` SF 폰트를 내장해 잠금 상태에서만 시계·날짜·날씨/기온을 표시하며, 시계를 캐릭터 뒤 레이어에 그려 자연스러운 입체 깊이 효과를 구현합니다.
- **실시간 날씨 연동 + 동적 이펙트**: Open-Meteo API(API 키 불필요)로 선택한 도시의 현재 날씨를 받아와 **반짝이는 별빛·유성·흘러가는 구름·빗줄기·3단 원근 눈송이**를 실시간으로 렌더링합니다.
- **5단 자이로스코프 패럴랙스**: 휴대폰을 기울이면 배경·대기·시계·캐릭터·전면 날씨 레이어가 서로 다른 깊이로 부드럽게 움직입니다.

---

## 배포용 앱 작동 원리

### 1. 5단 레이어 렌더링 파이프라인 (`SceneRenderer`)

화면이 켜져 있는 동안 자이로 센서(`TYPE_GYROSCOPE`)의 기울기 값을 부드럽게 감쇠·보간하며 아래 5개 레이어를 순서대로 합성합니다.

```text
[Layer 5] 전면 날씨 이펙트   ─ 빗줄기(RAIN) / 3단 원근 눈송이(SNOW) (캐릭터 앞을 지나감)
[Layer 4] 캐릭터 누끼        ─ 홈/잠금별 사용자 이미지 (시계 앞을 가려 깊이 효과 연출)
[Layer 3] 잠금 전용 SF 시계  ─ 잠금 상태일 때만 표시 (Orbitron / Oxanium + 날짜/날씨/기온)
[Layer 2] 후면 대기 이펙트   ─ 시간대별 흐르는 구름, 밤하늘 반짝이는 별빛·유성·빛 입자
[Layer 1] 24시간 하늘 배경   ─ 현재 시각(00~23시)에 맞는 1152×2048 배경 (정각 1.2초 페이드)
```

### 2. 온디바이스 오프라인 자동 누끼 흐름 (`AnimeCutoutEngine`)

사용자가 `[갤러리 이미지 선택]`으로 사진을 고르면 모든 처리가 **스마트폰 내부(오프라인)**에서 진행됩니다.

1. **이미지 디코딩**: Android SAF(`ACTION_OPEN_DOCUMENT`)로 선택한 이미지를 메모리 효율을 위해 최대 `1600px` 이하로 리샘플링합니다.
2. **ONNX 모델 초기화**: APK 내부 `assets/models/isnet-anime-int8.onnx`(42.1 MB)를 최초 1회 앱 전용 경로(`noBackupFilesDir`)로 복사해 메모리 매핑 방식으로 로드합니다.
3. **전경 마스크 추론**: 입력 이미지를 `1024×1024`로 변환해 `(pixel / 255.0 - 0.5)` 정규화 후 `ONNX Runtime (arm64-v8a)`으로 애니메이션 특화 알파 마스크(`mask [1, 1, 1024, 1024]`)를 추론합니다.
4. **고해상도 알파 합성 & 타이트 크롭**: 추론된 마스크를 원본 크기로 부드럽게 업스케일해 알파 채널에 합성하고, 투명 여백을 자동 절단(Bounding Box Crop)합니다.
5. **로컬 캐싱 및 즉시 반영**: 결과물을 앱 내부 저장소(`filesDir/cutout_lock.webp` 또는 `cutout_home.webp`)에 저장한 뒤, 사용자가 조절한 **크기(50~150%) · 좌우/상하 위치** 값에 맞춰 `1152×2048` 기준 캔버스에 실시간 배치합니다.
   - `[자동 누끼]` 체크를 해제하면 AI 추론을 건너뛰고 이미 누끼가 따진 투명 PNG/WebP를 그대로 불러옵니다.

### 3. 홈 화면 / 잠금 화면 자동 분리 원리 (`BaseWallpaperService`)

Android의 `WallpaperService`는 "홈 화면 및 잠금 화면" 동시 적용 시 단일 엔진으로 동작합니다. 이를 분리하기 위해 아래 이벤트를 실시간으로 감지합니다.

- `KeyguardManager.isKeyguardLocked()` 상태 확인
- `ACTION_SCREEN_OFF` (잠금 진입) / `ACTION_SCREEN_ON` / `ACTION_USER_PRESENT` (잠금 해제) 브로드캐스트 수신
- **잠금 상태(`locked = true`)**: 잠금화면 캐릭터(`cutout_lock.webp`) + 잠금 전용 SF 시계 렌더링
- **홈 화면(`locked = false`)**: 홈화면 캐릭터(`cutout_home.webp`)로 부드럽게 전환 & SF 시계 숨김

### 4. 시간·실시간 날씨 연동 원리 (`WeatherClient` + `SkyEffects`)

- **시간 전환**: `ACTION_TIME_TICK`, `ACTION_TIME_CHANGED`, `ACTION_TIMEZONE_CHANGED`를 감지해 정각마다 다음 시간 배경(`b00~b23.webp`)으로 1.2초 동안 크로스페이드합니다.
- **실시간 날씨**: `Open-Meteo` HTTPS API를 호출해 선택한 도시(서울·인천·수원·대전·대구·광주·부산·제주·도쿄·시즈오카)의 WMO 날씨 코드와 기온을 가져와 **맑음(`CLEAR`) / 흐림(`CLOUDY`) / 비(`RAIN`) / 눈(`SNOW`)** 4단계로 매핑합니다.
- **배터리·오프라인 보호**: 날씨 결과는 30분간 로컬 캐싱되며, 오프라인이거나 네트워크가 끊겨도 오류 없이 마지막 캐시(또는 맑음)로 정상 작동합니다. 배경화면이 화면에 보이지 않을 때(`onVisibilityChanged(false)`)는 센서와 프레임 루프를 즉시 중단해 배터리 소모를 최소화합니다.

---

## 설치 및 사용 방법

1. 빌드된 `sky24_public.apk`를 Android 기기(Android 8.0 / API 26 이상, `arm64-v8a`)에 설치합니다.
2. 앱(`24시 하늘 배경화면`)을 실행합니다.
3. 상단 버튼으로 **`잠금화면 편집중`** / **`홈화면 편집중`**을 전환하며 각각 `[갤러리 이미지 선택]`으로 캐릭터 이미지를 불러옵니다.
   - 일반 일러스트·사진: **`자동 누끼` 체크 ON** (1~3초 자동 배경 제거)
   - 이미 배경이 투명한 PNG/WebP: **`자동 누끼` 체크 OFF**
4. **캐릭터 크기 / 좌우 위치 / 상하 위치**, **시계 위치 / 폰트(`Orbitron`·`Oxanium`)**, **날씨 효과(`실시간 자동` 또는 수동 테스트)**, **실시간 지역**을 취향에 맞게 맞춥니다.
5. 하단 **`[라이브 배경화면 적용하기]`**를 눌러 홈 화면 및 잠금 화면에 적용합니다.

> **잠금화면 시계 팁**: 기기 기본 잠금화면 시계와 앱의 SF 시계가 겹치는 경우, 삼성 갤럭시 기준 **Good Lock → LockStar** 등에서 기본 시계를 숨기거나 상단으로 작게 옮겨두면 캐릭터 뒤로 시계가 비치는 깊이 효과를 가장 깔끔하게 감상할 수 있습니다.

---

## 폴더 구조

```text
HK3rd_Screen/
├── README.md
├── .gitignore
├── build_public.py                  # 배포용 APK 원클릭 빌드·서명 스크립트
├── shared/                          # 공통 렌더링·날씨·시계 엔진 및 기본 에셋
│   ├── assets/
│   │   ├── bg/b00.webp ~ b23.webp   # 자체 제작 24시간 하늘·달 배경 (1152×2048)
│   │   └── fonts/                   # Orbitron, Oxanium (SIL OFL 1.1)
│   ├── res/                         # 공용 아이콘 및 wallpaper.xml
│   └── java/com/sky24/core/
│       ├── WeatherState.java        # 날씨 상태·WMO 코드 매핑·도시 좌표
│       ├── WeatherClient.java       # Open-Meteo HTTPS 클라이언트 (30분 캐시)
│       ├── SkyEffects.java          # 구름·별빛·유성·비·눈 동적 이펙트 엔진
│       ├── ClockRenderer.java       # 잠금 전용 SF 시계 렌더러
│       ├── CharSource.java          # 캐릭터 레이어 인터페이스
│       ├── SceneRenderer.java       # 5단 자이로 패럴랙스 렌더러
│       └── BaseWallpaperService.java# Keyguard 잠금 감지 기반 WallpaperService
└── public_edition/                  # 배포용 앱 전용 코드 및 매니페스트
    ├── AndroidManifest.xml          # package: com.sky24.publicwall
    ├── res/values/strings.xml
    └── java/com/sky24/publicwall/
        ├── PublicPrefs.java         # 홈/잠금 이미지·위치·날씨·시계 설정 저장
        ├── AnimeCutoutEngine.java   # ONNX Runtime + isnet-anime INT8 누끼 엔진
        ├── PublicCharSource.java    # 사용자 누끼 WebP 로더 및 좌표 계산
        ├── PublicWallpaperService.java
        └── MainActivity.java        # 실시간 미리보기·갤러리 선택·조절 UI
```

---

## 직접 빌드하기 (개발자용)

### 사전 준비물
- **JDK 11 이상** (`javac`, `java`) & **Python 3.10+**
- `tools/` 폴더(또는 상위 폴더 `../tools/`)에 아래 도구를 배치합니다(`.gitignore`로 제외됨):
  - `tools/android-sdk/platforms/android-35/android.jar`
  - `tools/android-sdk/build-tools/35.0.0/` (`aapt2.exe`, `lib/d8.jar`)
  - `tools/apk/uber-apk-signer.jar`
  - `tools/android-libs/onnxruntime-android.aar` (v1.20.0, Maven Central)
  - `tools/android-libs/isnet-anime-int8.onnx` (`isnet-anime.onnx`를 ONNX Runtime `quantize_dynamic`으로 INT8 양자화한 파일)

### 빌드 명령
```powershell
python build_public.py
```
완료되면 `output/sky24_public.apk` (zipalign + v2/v3 서명 완료)가 생성됩니다.

---

## 오픈소스 및 리소스 라이선스
- **Fonts**: Orbitron, Oxanium — Google Fonts (**SIL Open Font License 1.1**)
- **ONNX Runtime Android**: Microsoft (**MIT License**)
- **ISNet-Anime Segmentation Model**: SkyTNT / rembg (**Apache-2.0 License**)
- **Weather Data**: [Open-Meteo](https://open-meteo.com/) (**CC BY 4.0**)
