<p align="center">
<a href="../../README.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="README.en.md"><img src="https://img.shields.io/badge/EN-777777?style=flat-square" alt="English"/></a>
<a href="README.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="README.zh.md"><img src="https://img.shields.io/badge/ZH-777777?style=flat-square" alt="中文"/></a>
<a href="README.de.md"><img src="https://img.shields.io/badge/DE-777777?style=flat-square" alt="Deutsch"/></a>
<a href="README.fr.md"><img src="https://img.shields.io/badge/FR-777777?style=flat-square" alt="Français"/></a>
<a href="README.es.md"><img src="https://img.shields.io/badge/ES-777777?style=flat-square" alt="Español"/></a>
<a href="README.tr.md"><img src="https://img.shields.io/badge/TR-777777?style=flat-square" alt="Türkçe"/></a>
<a href="README.ko.md"><img src="https://img.shields.io/badge/KO-FF5500?style=flat-square" alt="한국어"/></a>
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest">
<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/main/docs/icon.png" width="160px" alt="SoundCloud iOS" />
</a>
</p>

<h1 align="center">SoundCloud iOS</h1>

<p align="center">
<b>iPhone 및 iPad용 비공식 SoundCloud 클라이언트</b><br>
웨이브 · 재생목록 · 오프라인
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://img.shields.io/github/v/release/okeydw/SoundCloud-IOS?style=for-the-badge&logo=github&color=FF5500&label=VERSION" alt="Version"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS/releases"><img src="https://img.shields.io/github/downloads/okeydw/SoundCloud-IOS/total?style=for-the-badge&logo=github&color=FF5500&label=Downloads" alt="Downloads"/></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/License-MIT-FF5500?style=for-the-badge" alt="License"/></a>
</p>

<p align="center">
<a href="https://github.com/zxcloli666/SoundCloud-Desktop"><img src="https://img.shields.io/badge/Desktop-777777?style=for-the-badge&logo=github&logoColor=white" alt="Desktop"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://img.shields.io/badge/IPA_%EB%8B%A4%EC%9A%B4%EB%A1%9C%EB%93%9C-FF5500?style=for-the-badge&logo=apple&logoColor=white" alt="IPA 다운로드"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android"><img src="https://img.shields.io/badge/Android-777777?style=for-the-badge&logo=android&logoColor=white" alt="Android"/></a>
</p>

<p align="center">
<a href="https://t.me/soundcloud_desktop"><b>Telegram</b></a> |
<a href="https://discord.gg/Au3ebtfYu3"><b>Discord</b></a> |
<a href="https://getsoundcloud.app/"><b>웹사이트</b></a> |
<a href="https://docs.getsoundcloud.app/install/ios"><b>iOS 설치</b></a>
</p>

---

## 어떤 앱인가요?

SoundCloud iOS는 Kotlin, Compose Multiplatform, AVFoundation으로 만든 iPhone/iPad용 네이티브 클라이언트입니다. 로그인과 라이브러리가 [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop)과 동기화됩니다.

---

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/poster-ko.webp" width="100%" alt="SoundCloud iOS 개요: 웨이브, Shazam, 인기 차트, 클립, 프로필, 연말 결산, EQ 및 8D" /></a>
</p>

---

> [!WARNING]
> **무료 기능과 Star 구독 안내**
>
> 광고와 캡차 없이 무료로 사용할 수 있습니다. **Star**는 추가 기능과 서버 유지를 위한 선택형 구독입니다.
>
> - **무료:** HQ 음질, 웨이브, Shazam, 인기 차트, 가사, 클립, 재생목록·좋아요, 오프라인·캐시, 10밴드 EQ, 속도·음정, 가져오기, 테마·RGB 팔레트, 연말 결산, 슈퍼라이크 최대 10개, SoundCloud Auto.
> - **Star:** UQ 음질, 사운드 장면(8D, 리버브, 베이스 부스트, 속도 장면), 대기열 없는 전용 서버, 프로필 꾸미기(아우라, 폰트, 그라데이션, 글로우), 결산 테마, 무제한 슈퍼라이크.
> - **프로필 태그:** 태그 상점에서 별도 판매하며 Star 구독이 필요하지 않습니다.

---

## 실제 화면

### 실시간 가사

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/live-lyrics-ko.webp" width="100%" alt="실시간 가사" />

글자, 단어, 줄 단위로 강조합니다. 가사가 없으면 LRCLIB에서 검색하고 싱크를 수정해 로컬에 저장할 수 있습니다.

### 플레이어 속 클립

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/live-clips-ko.webp" width="100%" alt="플레이어 속 클립" />

뮤직 비디오가 있는 곡은 설정에서 정사각 커버 자리나 전체 화면 배경으로 표시할 수 있습니다.

---

<details>
<summary><b>공식 SoundCloud와 비교</b></summary>

| 기능 | 공식 SoundCloud | SoundCloud iOS |
| --- | :---: | :---: |
| 광고 및 캡차 없음 | 아니오 | 예 |
| 다국어 지원 (한국어 포함) | 아니오 | 예 |
| 웨이브 및 취향 지문 | 아니오 | 예 |
| 내장 Shazam 및 인기 차트 | 아니오 | 예 |
| 가사 및 플레이어 클립 | 일부 | 예 |
| 10밴드 EQ, 속도 및 음정 | 아니오 | 예 |
| 사운드 장면 (8D, 리버브, 베이스) | 아니오 | 예 (Star) |
| 오프라인 라이브러리 및 캐시 | 유료 요금제 | 예 |
| 연말 결산 | 일부 | 예 (추가 테마 - Star) |
| Spotify, Yandex, YouTube, VK 가져오기 | 아니오 | 예 |
| 테마 및 RGB 팔레트 | 아니오 | 예 |
| 프로필 스타일 (닉네임, 아우라) | 아니오 | 예 (Star) |
| SoundCloud Auto (iOS 17+ 단축어) | 아니오 | 예 |

</details>

---

## 다운로드

[릴리스 페이지](https://github.com/okeydw/SoundCloud-IOS/releases/latest)에서 파일을 받으세요:

| 파일 | 설치 도구 |
| --- | --- |
| `SoundCloud-iOS-vX.Y.Z.tipa` | TrollStore |
| `SoundCloud-iOS-vX.Y.Z.ipa` | AltStore, SideStore, Sideloadly |

iOS 15.0 이상 필요. Apple 미서명 빌드이므로 위 도구로 설치하세요. [설치 안내](https://docs.getsoundcloud.app/install/ios).

*(일부 스크린샷은 동일한 글래스 UI의 Android 버전 화면입니다.)*

---

## 로그인 방법

1. **데스크톱 QR (권장).** [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) 설정 -> 계정 -> 다른 기기로 세션 전송에서 코드를 스캔하세요.
2. **휴대폰 QR.** 로그인 화면에서 «로그인 QR 보기»를 눌러 이미 로그인된 기기로 스캔하세요.
3. **브라우저 로그인.** 기본 SoundCloud 로그인이며, 다른 기기에서 로그인하면 해제될 수 있습니다.

---

## 주요 기능

- **웨이브 및 취향 지문** - 좋아요·기록 기반 추천, 접을 수 있는 지문 카드, 전체 화면 스와이프.
- **Shazam 및 인기 차트** - 마이크 곡 인식과 검색 화면 24시간 / 7일 / 30일 차트.
- **연말 결산** - 스토리 슬라이드, 사운드 갤럭시, Top 50, 시기별 분석, 포스터.
- **프로필 스타일 및 태그 상점** - 아우라, 글꼴, 그라데이션(Star)과 미리보기 가능한 별도 태그 팩.
- **오디오** - 10밴드 EQ, 프리셋, 속도, 음정, 프리앰프. 8D·리버브·베이스는 Star.
- **플레이어 및 라이브러리** - 실시간 가사, 드래그 대기열, Spotify 스타일 아티스트 목록, 로컬·클라우드 재생목록.
- **오프라인 및 배터리** - 인터넷 없는 캐시 재생, 오프라인 아바타, HLS 무결성 검사, 수동 및 시스템 저전력 모드, 로그 내보내기.
- **가져오기 및 자동화** - YouTube / YouTube Music, Spotify, Yandex Music, VK Music, TXT / CSV / M3U, iOS 17+ 단축어.

---

## 피드백

질문 및 커뮤니티: [Discord](https://discord.gg/Au3ebtfYu3) | [Telegram](https://t.me/soundcloud_desktop) | [서버 상태](https://status.soundcloud-desktop.fun/)

설정의 로그 내보내기에서 파일을 받아 [GitHub Issue](https://github.com/okeydw/SoundCloud-IOS/issues/new/choose)에 첨부하세요.

---

## 기술 스택 및 빌드

| 계층 | 기술 |
| --- | --- |
| 언어 | Kotlin |
| UI | Compose Multiplatform, Haze (글래스) |
| 오디오 | AVFoundation, `MTAudioProcessingTap` |
| 네트워크 | NSURLSession, kotlinx.serialization, SoundCloud Core (Rust) |
| 저장소 | NSUserDefaults, JSON 다운로드·재생목록 인덱스 |

빌드에 macOS, Xcode, JDK 17, [XcodeGen](https://github.com/yonaskolb/XcodeGen)이 필요합니다:

```bash
./gradlew :core:compileKotlinIosArm64 :ui:compileKotlinIosArm64
cd iosApp && xcodegen generate
open SoundCloud.xcodeproj
```

`vX.Y.Z` 태그는 미서명 `.ipa`와 `.tipa`를 빌드합니다. 하이픈 태그(`vx.y.z-beta.n`)는 앱 내 업데이트 알림이 없는 Pre-release입니다. 새 기능을 테스트하고 싶다면 써봐도 좋지만 non-stable임을 감안하세요.

네트워크와 캐시 로직은 Desktop, Android, iOS가 함께 쓰는 Rust 코어 [SoundCloud Core](https://github.com/zxcloli666/SoundCloud-Core)에서 동작합니다.

버전별 변경 내역은 [CHANGELOG.md](../CHANGELOG.ko.md)에서 확인할 수 있습니다.

---

## 통계

<p align="center">
<img src="https://zxcloli666.github.io/download-history/okeydw_SoundCloud-iOS.svg" alt="다운로드 기록" />
</p>

---

## 라이선스

MIT. 자세한 내용은 [LICENSE](../../LICENSE) 참고.

_SoundCloud는 SoundCloud Ltd.의 상표입니다. 이 앱은 SoundCloud와 제휴하지 않습니다._

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest">
<img src="https://img.shields.io/badge/SoundCloud_iOS_%EB%8B%A4%EC%9A%B4%EB%A1%9C%EB%93%9C-FF5500?style=for-the-badge&logo=apple&logoColor=white" alt="SoundCloud iOS 다운로드"/>
</a>
</p>

<p align="center">
<code>soundcloud ios</code> · <code>soundcloud iphone</code> · <code>soundcloud ipa</code> · <code>soundcloud ipad</code> · <code>soundcloud trollstore</code> · <code>soundcloud для айфона</code> · <code>soundcloud без рекламы</code> · <code>soundcloud россия</code> · <code>soundcloud не работает</code> · <code>soundcloud заблокирован</code> · <code>soundcloud без капчи</code> · <code>soundcloud alternative client</code> · <code>soundcloud no ads</code>
</p>
