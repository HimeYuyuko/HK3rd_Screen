# HK3rd 잠금화면 — 24시 하늘 라이브 배경화면

[![Latest APK Download](https://img.shields.io/github/v/release/HimeYuyuko/HK3rd_Screen?label=%EC%B5%9C%EC%8B%A0%20APK%20%EB%8B%A4%EC%9A%B4%EB%A1%9C%EB%93%9C&style=for-the-badge&color=8BE9FF)](https://github.com/HimeYuyuko/HK3rd_Screen/releases/latest)

> **[▶ 최신 APK 바로 다운로드 (GitHub Releases)](https://github.com/HimeYuyuko/HK3rd_Screen/releases/latest)** — GitHub Actions가 `version.json` 기준으로 APK를 자동 빌드·서명해 Releases에 게시합니다.

시간의 흐름(00~23시)과 **실시간 자동 감지 날씨**(맑음·흐림·비·눈)에 맞춰 24시간 하늘·달·구름바다 배경과 대기 효과가 변하고, 사용자가 **삼성 갤러리 / Google 포토**에서 원하는 캐릭터 이미지를 여러 장 불러와 **온디바이스 오프라인 AI 자동 누끼 + 매일 24시간 균등 랜덤 셔플**로 즐길 수 있는 Android 라이브 배경화면 앱입니다.

---

## 주요 기능

- **24시간 하늘·달·구름바다 배경 (`b00.webp` ~ `b23.webp`)**: 새벽 여명 → 구름 많은 오전 → 맑은 한낮 → 석양 노을 → 매직아워 → 은하수 밤하늘까지 24시간 자연스럽게 전환됩니다.
- **폰 내장 오프라인 AI 자동 누끼 (`isnet-anime` INT8)**: 서버 전송이나 외부 API 없이 스마트폰 내부(`ONNX Runtime`)에서 애니메이션 캐릭터 배경을 자동 제거합니다. (`JPG` / `PNG` / `WebP` 지원, 이미 투명한 PNG/WebP는 자동 누끼 끄기 가능)
- **다중 이미지 등록 + 매일 24시간 랜덤 셔플**:
  - **삼성 갤러리 / Google 포토** 선택 및 여러 장 동시 불러오기 지원
  - 등록된 사진을 하단 썸네일 바에서 한눈에 확인하고, 탭해서 미리보기 및 **`✕` 버튼으로 개별 삭제 / 전체 초기화** 가능
  - 등록한 사진들을 24시간 구간에 균등 배치하며, **매일 자정마다 새로운 랜덤 순서**로 자동 리셔플 (`다시 섞기` 버튼으로 즉시 셔플 가능)
- **홈 화면 / 잠금 화면 개별 선택 및 독립 설정**:
  - 홈 화면·잠금 화면 각각 다른 사진 풀과 크기·위치를 지정할 수 있으며, **홈만 / 잠금만 / 둘 다** 원하는 화면에만 캐릭터를 켜고 끌 수 있습니다.
  - 라이브 배경화면 적용을 완료하면 설정 화면이 자동으로 닫힙니다.
- **잠금화면 전용 SF 시계 (깊이 효과 / Depth Effect)**: `Orbitron` / `Oxanium` SF 폰트를 내장해 잠금 상태에서만 시계·날짜·날씨/기온을 표시하며, 시계를 캐릭터 뒤 레이어에 그려 자연스러운 입체 깊이 효과를 구현합니다.
- **무설정 실시간 자동 날씨 + 동적 이펙트**: GPS 권한이나 수동 도시 선택 없이 IP 기반 대략 위치(`geojs.io` + 타임존 폴백)와 **Open-Meteo** API로 현재 날씨를 자동 반영해 **반짝이는 별빛·유성·흘러가는 구름·빗줄기·3단 원근 눈송이**를 렌더링합니다.
- **5단 자이로스코프 패럴랙스**: 휴대폰을 기울이면 배경·대기·시계·캐릭터·전면 날씨 레이어가 서로 다른 깊이로 부드럽게 움직입니다.
- **시스템 언어 자동 지원 & 앱 내 업데이트 알림**: 기기 언어에 따라 한국어·일본어·영어를 자동 적용하며, GitHub Releases에 새 버전이 올라오면 앱 상단에 다운로드 배너를 표시합니다.

---

## 작동 원리 (아키텍처)

### 1. 5단 레이어 렌더링 파이프라인 (`SceneRenderer`)

화면이 켜져 있는 동안 자이로 센서(`TYPE_GYROSCOPE`)의 기울기 값을 부드럽게 감쇠·보간하며 아래 5개 레이어를 순서대로 합성합니다.

```text
[Layer 5] 전면 날씨 이펙트   ─ 빗줄기(RAIN) / 3단 원근 눈송이(SNOW) (캐릭터 앞을 지나감)
[Layer 4] 캐릭터 누끼        ─ 홈/잠금별 사용자 이미지 풀 (시계 앞을 가려 깊이 효과 연출)
[Layer 3] 잠금 전용 SF 시계  ─ 잠금 상태일 때만 표시 (Orbitron / Oxanium + 날짜/날씨/기온)
[Layer 2] 후면 대기 이펙트   ─ 시간대별 흐르는 구름, 밤하늘 반짝이는 별빛·유성·빛 입자
[Layer 1] 24시간 하늘 배경   ─ 현재 시각(00~23시)에 맞는 1152×2048 배경 (정각 1.2초 페이드)
```

### 2. 온디바이스 오프라인 자동 누끼 흐름 (`AnimeCutoutEngine`)

사용자가 갤러리에서 사진(`JPG` / `PNG` / `WebP`)을 선택하면 모든 처리가 **스마트폰 내부(오프라인)**에서 진행됩니다.

1. **이미지 디코딩**: 선택한 이미지를 메모리 효율을 위해 최대 `1600px` 이하로 리샘플링합니다.
2. **ONNX 모델 초기화**: APK 내부 `assets/models/isnet-anime-int8.onnx`(42.1 MB)를 최초 1회 앱 전용 경로(`noBackupFilesDir`)로 복사해 로드합니다.
3. **전경 마스크 추론**: 입력 이미지를 `1024×1024`로 변환해 `(pixel / 255.0 - 0.5)` 정규화 후 `ONNX Runtime (arm64-v8a)`으로 애니메이션 특화 알파 마스크(`[1, 1, 1024, 1024]`)를 추론합니다.
4. **알파 합성 & 타이트 크롭**: 추론된 마스크를 원본 크기로 업스케일해 알파 채널에 합성하고, 투명 여백을 자동 절단(Bounding Box Crop)합니다.
5. **로컬 풀 저장**: 결과물을 앱 내부 저장소(`filesDir/pool_lock/` 또는 `filesDir/pool_home/`)에 WebP로 저장합니다.
   - **`자동 누끼` 체크 해제** 시 AI 추론을 건너뛰고 이미 배경이 투명한 PNG/WebP를 그대로 등록합니다.

### 3. 매일 24시간 균등 랜덤 셔플 (`PublicCharSource`)

- 오늘 날짜(`YYYYMMDD`) + 화면 구분(홈/잠금) + 사용자 셔플 솔트(`shuffleSalt`)를 시드로 매일 결정적(Deterministic) 셔플을 생성합니다.
- 등록된 사진이 `N`장일 때 현재 시각 `h`(0~23시)에 대해 `slotIdx = (h * N) / 24`로 매핑하므로, 1장을 넣으면 종일 고정되고, 여러 장을 넣으면 24시간에 걸쳐 모든 사진이 균등하게 순환하며 다음 날 자정에 새로운 순서로 다시 섞입니다.

### 4. 홈 화면 / 잠금 화면 자동 분리 및 깜빡임 방지 (`BaseWallpaperService`)

Android의 `WallpaperService`는 "홈 화면 및 잠금 화면" 동시 적용 시 단일 엔진으로 동작합니다. 이를 분리하기 위해 아래 상태를 엔진 생명주기 전체에서 감지합니다.

- `KeyguardManager.isKeyguardLocked()` 상태 확인
- `ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` / `ACTION_USER_PRESENT` 브로드캐스트 상시 수신
- **화면 켬(Wake-up) / 잠금 전환**: 불필요한 페이드인·아웃 없이 현재 시각·화면에 맞는 배경과 캐릭터를 **즉시(`instant=true`)** 전환합니다.
- **정각 전환**: 화면이 켜져 있는 상태에서 정각(`ACTION_TIME_TICK`)이 바뀔 때만 1.2초 부드러운 크로스페이드를 수행합니다.

### 5. 무설정 자동 위치 & 실시간 날씨 연동 (`WeatherClient` + `SkyEffects`)

- **위치 자동 감지**: 별도 GPS/위치 권한 없이 `https://get.geojs.io/v1/ip/geo.json`으로 대략적인 위·경도를 조회(6시간 캐시)하며, 실패 시 기기 `TimeZone` 기준 대표 좌표로 자동 폴백합니다.
- **실시간 날씨**: `Open-Meteo` HTTPS API(API 키 불필요)로 현재 WMO 날씨 코드와 기온을 가져와 **맑음(`CLEAR`) / 흐림(`CLOUDY`) / 비(`RAIN`) / 눈(`SNOW`)** 4단계로 매핑합니다(30분 캐시).
- **배터리·오프라인 보호**: 네트워크가 없어도 오류 없이 마지막 캐시(또는 맑음)로 작동하며, 배경화면이 가려질 때(`onVisibilityChanged(false)`)는 센서와 렌더 루프를 즉시 중단합니다.

### 6. GitHub Actions 자동 빌드 & 앱 내 업데이트 (`build-release.yml` + `UpdateChecker`)

- `main` 브랜치에 푸시(또는 PR 머지) 시 GitHub Actions가 자동으로 APK를 빌드·서명(`uber-apk-signer`)해 GitHub Releases(`v{versionName}`)에 첨부합니다. (`Develop` 등 개발 브랜치 푸시에서는 자동 릴리스가 실행되지 않습니다.)
- 앱 실행 시 `UpdateChecker`가 GitHub Releases API(`releases/latest`)를 백그라운드 조회해 `version.json`보다 높은 버전이 있으면 상단 다운로드 배너를 띄웁니다. (상단 버전 라벨 터치로 수동 확인 가능)

---

## 설치 및 사용 방법

1. [GitHub Releases](https://github.com/HimeYuyuko/HK3rd_Screen/releases/latest)에서 최신 `HK3rd_Lockscreen_vX.XX.apk`를 받아 Android 기기(Android 8.0 / API 26 이상, `arm64-v8a`)에 설치합니다.
2. **`HK3rd 잠금화면`** 앱을 실행합니다.
3. 상단에서 **`잠금화면`** / **`홈화면`** 탭을 전환하고, 필요 시 해당 화면의 **`사용`** 스위치를 켜거나 끕니다.
4. **`사진 추가`**를 눌러 **삼성 갤러리** 또는 **Google 포토**에서 캐릭터 이미지를 1장 이상 선택합니다.
   - 일반 일러스트·사진: **`자동 누끼` ON** (자동 배경 제거)
   - 이미 배경이 투명한 PNG/WebP: **`자동 누끼` OFF**
5. 하단 썸네일 바에서 등록된 이미지를 탭해 미리보거나 `✕` 버튼으로 개별 삭제하고, **캐릭터 크기·위치**, **시계 위치·폰트(`Orbitron` / `Oxanium`)**, **날씨 모드(`실시간 자동` 또는 테스트)**를 취향에 맞게 조절합니다.
6. 하단 **`배경화면 적용`** 버튼을 눌러 적용하면 설정 화면이 자동으로 닫히고 바로 반영됩니다.

> **잠금화면 시계 팁**: 기기 기본 잠금화면 시계와 앱의 SF 시계가 겹치는 경우, 삼성 갤럭시 기준 **Good Lock → LockStar** 등에서 기본 시계를 숨기거나 상단으로 작게 옮겨두면 캐릭터 뒤로 시계가 비치는 깊이 효과를 가장 깔끔하게 감상할 수 있습니다.

---

## 폴더 구조

```text
HK3rd_Screen/
├── README.md
├── .gitignore
├── version.json                            # 앱 버전 관리 (versionCode, versionName)
├── build_public.py                         # Windows / Linux 공용 APK 빌드·서명 스크립트
├── .github/workflows/
│   └── build-release.yml                   # GitHub Actions 자동 빌드 & Releases 게시 워크플로
├── shared/                                 # 공통 렌더링·날씨·시계 엔진 및 기본 에셋
│   ├── assets/
│   │   ├── bg/b00.webp ~ b23.webp          # 24시간 하늘·달·구름바다 배경 (1152×2048)
│   │   └── fonts/                          # Orbitron, Oxanium (SIL OFL 1.1)
│   ├── res/
│   │   ├── drawable-nodpi/ic_launcher.png  # 앱 아이콘
│   │   ├── xml/wallpaper.xml               # 라이브 배경화면 메타데이터
│   │   └── values{,-ko,-ja}/strings.xml    # 다국어 리소스 (영어·한국어·일본어)
│   └── java/com/sky24/core/
│       ├── WeatherState.java               # WMO 날씨 코드 매핑 & 타임존 폴백 좌표
│       ├── WeatherClient.java              # IP 자동 위치(geojs.io) + Open-Meteo 클라이언트
│       ├── SkyEffects.java                 # 구름·별빛·유성·비·눈 동적 이펙트 엔진
│       ├── ClockRenderer.java              # 잠금 전용 SF 시계 렌더러
│       ├── CharSource.java                 # 캐릭터 레이어 인터페이스
│       ├── SceneRenderer.java              # 5단 자이로 패럴랙스 렌더러
│       └── BaseWallpaperService.java       # Keyguard 감지 기반 WallpaperService
└── public_edition/                         # 배포용 앱 전용 코드 및 매니페스트
    ├── AndroidManifest.xml                 # package: com.sky24.publicwall
    ├── res/values{,-ko,-ja}/app_name.xml   # 다국어 앱 이름
    └── java/com/sky24/publicwall/
        ├── PublicPrefs.java                # 홈/잠금 이미지 풀·위치·날씨·시계 설정 저장
        ├── AnimeCutoutEngine.java          # ONNX Runtime + isnet-anime INT8 오프라인 누끼 엔진
        ├── PublicCharSource.java           # 멀티 풀 로더 + 매일 24시간 균등 랜덤 셔플
        ├── PublicWallpaperService.java     # 배포용 라이브 배경화면 서비스
        ├── UpdateChecker.java              # GitHub Releases 최신 버전 확인기
        └── MainActivity.java               # 실시간 미리보기·갤러리/포토 선택·썸네일 관리 UI
```

---

## 직접 빌드하기 (개발자용)

### 사전 준비물
- **JDK 11 이상** (`javac`, `java`) & **Python 3.10+**
- `ANDROID_HOME` (Android SDK 35 + `build-tools;35.0.0`) 또는 로컬 `tools/`(또는 상위 `../tools/`) 경로에 아래 도구 배치(`.gitignore`로 제외):
  - `tools/android-sdk/platforms/android-35/android.jar`
  - `tools/android-sdk/build-tools/35.0.0/` (`aapt2` / `aapt2.exe`, `lib/d8.jar`)
  - `tools/apk/uber-apk-signer.jar` (v1.3.0)
  - `tools/android-libs/onnxruntime-android.aar` (v1.20.0, Maven Central)
  - `tools/android-libs/isnet-anime-int8.onnx` (`isnet-anime.onnx`를 ONNX Runtime `quantize_dynamic`으로 INT8 양자화한 파일)

### 로컬 빌드 명령
```powershell
python build_public.py
```
완료되면 `output/HK3rd_Lockscreen_v{versionName}.apk` (zipalign + v2/v3 서명 완료)가 생성됩니다.

---

## 오픈소스 및 리소스 출처·라이선스

이 프로젝트는 오픈소스 라이브러리·공개 API를 기반으로 구성되어 있으며, 앱 패키지 내부에 제3자 캐릭터 이미지는 포함되어 있지 않습니다.

- **24시간 하늘 배경 이미지 & 앱 아이콘**: Nano Banana 기반 AI 생성 후 자체 보간·후처리 제작
- **Fonts (`Orbitron`, `Oxanium`)**: Google Fonts — **SIL Open Font License 1.1**
- **ONNX Runtime Android**: Microsoft — **MIT License**
- **ISNet-Anime Segmentation Model**: SkyTNT / rembg — **Apache-2.0 License**
- **Weather API**: [Open-Meteo](https://open-meteo.com/) — **CC BY 4.0**
- **IP Geolocation API**: [GeoJS](https://www.geojs.io/) (비상업·무인증 공개 엔드포인트)
- **APK Signer**: [uber-apk-signer](https://github.com/patrickfav/uber-apk-signer) — **Apache-2.0 License**
