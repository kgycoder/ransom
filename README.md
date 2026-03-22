# 📱 X-WARE Android

YouTube 음악 플레이어 X-WARE의 Android 버전입니다.
기존 Windows Forms 앱의 HTML/CSS/JS UI를 그대로 사용하면서,
C# 백엔드를 Kotlin JavascriptInterface로 대체했습니다.

---

## 🗂️ 프로젝트 구조

```
xware-android/
├── .github/workflows/build.yml   ← GitHub Actions APK 자동 빌드
├── app/
│   ├── src/main/
│   │   ├── java/com/xware/app/
│   │   │   ├── MainActivity.kt   ← WebView 설정, 전체화면, 뒤로가기
│   │   │   └── XWareBridge.kt    ← C# 대체 브릿지 (검색/가사/제안)
│   │   ├── assets/www/
│   │   │   ├── index.html        ← UI (모바일 뷰포트 추가됨)
│   │   │   ├── app.js            ← 앱 로직 (Android 브릿지 지원 추가됨)
│   │   │   └── style.css         ← 스타일 (모바일 반응형 추가됨)
│   │   ├── res/                  ← Android 리소스
│   │   └── AndroidManifest.xml
│   ├── build.gradle
│   └── proguard-rules.pro
├── build.gradle
├── settings.gradle
├── gradle.properties
└── gradlew / gradlew.bat
```

---

## 🚀 빠른 시작 — Android Studio (가장 쉬운 방법)

### 1단계: Android Studio 설치
👉 https://developer.android.com/studio 에서 다운로드 후 설치

### 2단계: 프로젝트 열기
1. Android Studio 실행
2. **"Open"** 버튼 클릭
3. 이 폴더(`xware-android/`) 선택
4. Gradle 동기화가 자동으로 시작됩니다 (인터넷 필요, 최초 1~3분 소요)

### 3단계: 실행
**실기기 사용 시:**
1. 안드로이드 폰 → 설정 → 개발자 옵션 → USB 디버깅 켜기
2. USB로 컴퓨터에 연결
3. Android Studio 상단의 ▶ (Run) 버튼 클릭

**에뮬레이터 사용 시:**
1. Android Studio → Device Manager → Create Device
2. Phone 선택 → API 34 이미지 다운로드
3. ▶ 버튼 클릭

### 4단계: APK 추출 (설치 파일)
**Build → Build Bundle(s) / APK(s) → Build APK(s)**
완료 후 `app/build/outputs/apk/debug/app-debug.apk` 파일이 생성됩니다.

---

## 🤖 GitHub Actions로 자동 빌드

Android Studio 없이도 GitHub에서 APK를 빌드할 수 있습니다.

### 1단계: GitHub 저장소 만들기
```bash
git init
git add .
git commit -m "initial commit"
git remote add origin https://github.com/[내아이디]/xware-android.git
git push -u origin main
```

### 2단계: gradle-wrapper.jar 추가 (중요!)
GitHub Actions가 빌드하려면 `gradle/wrapper/gradle-wrapper.jar` 파일이 필요합니다.
Android Studio에서 프로젝트를 한 번 열면 자동으로 생성됩니다.
또는 아래 명령어로 생성:
```bash
# Android Studio 없이 생성하는 방법
# 1. Gradle 설치 (https://gradle.org/install/)
gradle wrapper --gradle-version=8.4
```

### 3단계: Actions 실행
- GitHub 저장소 → **Actions** 탭 → **🤖 Android APK 빌드** → **Run workflow**
- 빌드 완료 후 **Artifacts** 섹션에서 `xware-debug-apk.zip` 다운로드
- 압축 해제 → `app-debug.apk` 파일이 설치 파일입니다

---

## 📲 APK 설치 방법

1. 안드로이드 폰으로 APK 파일을 전송 (카카오톡, 구글 드라이브 등)
2. 파일 앱에서 APK 파일 탭
3. **"알 수 없는 앱 설치 허용"** → 설정에서 허용
4. 설치 완료!

---

## 🔧 Windows 앱과 달라진 점

| 기능 | Windows | Android |
|------|---------|---------|
| UI | WebView2 + HTML/CSS/JS | WebView + 동일 HTML/CSS/JS |
| 백엔드 | C# (.NET) | Kotlin |
| YouTube 검색 | C# HttpClient | Kotlin HttpURLConnection |
| 가사 검색 | C# HttpClient | Kotlin HttpURLConnection |
| 자동완성 | C# HttpClient | Kotlin HttpURLConnection |
| 오버레이 모드 | ✅ 지원 | ❌ (PC 전용, 숨김 처리) |
| 타이틀 바 | macOS 스타일 창 버튼 | 숨김 처리 |
| 사이드바 | 왼쪽 고정 | 하단 탭 바로 변환 |
| YouTube 재생 | IFrame API | IFrame API (동일) |
| 뒤로가기 | - | NP닫기 → 홈으로 → 최소화 |

---

## 🐛 자주 묻는 문제

**Q: 검색이 안 돼요**
A: 인터넷 연결을 확인해주세요. YouTube InnerTube API를 사용합니다.

**Q: 유튜브 영상이 안 재생돼요**
A: WebView가 YouTube IFrame API를 로드합니다. 일부 기기에서 `미디어 재생 설정`이 필요할 수 있습니다.

**Q: 가사가 안 나와요**
A: lrclib.net에 해당 곡의 가사가 없을 수 있습니다. lrclib은 동기화 가사 커뮤니티 DB입니다.

**Q: 빌드 오류: "SDK not found"**
A: Android Studio에서 SDK Manager → API 34 설치 후 재시도

**Q: "gradle-wrapper.jar not found" 오류**
A: Android Studio로 프로젝트를 열면 자동 생성됩니다.

---

## 📋 요구사항

- **Android**: 7.0 (API 24) 이상
- **빌드 환경**: JDK 17, Android SDK 34
- **Android Studio**: Hedgehog (2023.1.1) 이상 권장

---

## 📄 라이선스

기존 X-WARE 프로젝트를 Android용으로 포팅한 버전입니다.
