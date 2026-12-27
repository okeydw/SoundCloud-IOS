<p align="center">
<a href="../../README.md"><img src="https://img.shields.io/badge/RU-777777?style=flat-square" alt="Русский"/></a>
<a href="README.en.md"><img src="https://img.shields.io/badge/EN-777777?style=flat-square" alt="English"/></a>
<a href="README.be.md"><img src="https://img.shields.io/badge/BE-777777?style=flat-square" alt="Беларуская"/></a>
<a href="README.zh.md"><img src="https://img.shields.io/badge/ZH-FF5500?style=flat-square" alt="中文"/></a>
<a href="README.de.md"><img src="https://img.shields.io/badge/DE-777777?style=flat-square" alt="Deutsch"/></a>
<a href="README.fr.md"><img src="https://img.shields.io/badge/FR-777777?style=flat-square" alt="Français"/></a>
<a href="README.es.md"><img src="https://img.shields.io/badge/ES-777777?style=flat-square" alt="Español"/></a>
<a href="README.tr.md"><img src="https://img.shields.io/badge/TR-777777?style=flat-square" alt="Türkçe"/></a>
<a href="README.ko.md"><img src="https://img.shields.io/badge/KO-777777?style=flat-square" alt="한국어"/></a>
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest">
<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/main/docs/icon.png" width="160px" alt="SoundCloud iOS" />
</a>
</p>

<h1 align="center">SoundCloud iOS</h1>

<p align="center">
<b>非官方 SoundCloud iPhone 和 iPad 客户端</b><br>
电台 · 歌单 · 离线音乐
</p>

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://img.shields.io/github/v/release/okeydw/SoundCloud-IOS?style=for-the-badge&logo=github&color=FF5500&label=VERSION" alt="Version"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS/releases"><img src="https://img.shields.io/github/downloads/okeydw/SoundCloud-IOS/total?style=for-the-badge&logo=github&color=FF5500&label=Downloads" alt="Downloads"/></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/License-MIT-FF5500?style=for-the-badge" alt="License"/></a>
</p>

<p align="center">
<a href="https://github.com/zxcloli666/SoundCloud-Desktop"><img src="https://img.shields.io/badge/Desktop-777777?style=for-the-badge&logo=github&logoColor=white" alt="Desktop"/></a>
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://img.shields.io/badge/下载_IPA-FF5500?style=for-the-badge&logo=apple&logoColor=white" alt="下载 IPA"/></a>
<a href="https://github.com/okeydw/SoundCloud-Android"><img src="https://img.shields.io/badge/Android-777777?style=for-the-badge&logo=android&logoColor=white" alt="Android"/></a>
</p>

<p align="center">
<a href="https://t.me/soundcloud_desktop"><b>Telegram</b></a> |
<a href="https://discord.gg/Au3ebtfYu3"><b>Discord</b></a> |
<a href="https://getsoundcloud.app/"><b>官网</b></a> |
<a href="https://docs.getsoundcloud.app/install/ios"><b>iOS 安装</b></a>
</p>

---

## 这是什么？

SoundCloud iOS 是基于 Kotlin、Compose Multiplatform 和 AVFoundation 的 iPhone / iPad 原生客户端。登录与曲库和 [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) 互通，点赞、歌单和历史记录可在多设备间同步。

---

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest"><img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/poster-zh.webp" width="100%" alt="SoundCloud iOS 概览：电台、Shazam、排行榜、MV、主页样式、年度回顾、均衡器与 8D" /></a>
</p>

---

> [!WARNING]
> **免费功能与 Star 订阅说明**
>
> 软件可以免费使用，没有广告和验证码。**Star** 为可选订阅，用于解锁额外功能并分担服务器费用。
>
> - **免费：** HQ 音质、漫游电台、Shazam、排行榜、歌词、MV、歌单与点赞、离线与缓存、10 段均衡器、变速变调、导入、主题与 RGB 调色盘、年度回顾、最多 10 个超级赞、SoundCloud Auto。
> - **Star：** UQ 音质、声音场景（8D、混响、低音增强、速度场景）、专属无排队服务器、主页装扮（光环、昵称字体、渐变与发光）、年度回顾主题、无限超级赞。
> - **主页标签：** 在标签商店单独购买，不需要 Star 订阅。

---

## 实机效果

### 动态歌词

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/live-lyrics-zh.webp" width="100%" alt="动态歌词" />

支持逐字、逐词和整行高亮。没有歌词时可通过 LRCLIB 搜索、微调时间轴并保存在本地。

### 播放器内 MV

<img src="https://raw.githubusercontent.com/okeydw/SoundCloud-IOS/fd5cfc86cae9d40f0ef3b605e5ca57ee36c1aaf9/readme/live-clips-zh.webp" width="100%" alt="播放器内 MV" />

如果歌曲带有 MV，可在设置中选择替换方形封面或铺满整个播放器背景。

---

<details>
<summary><b>与官方 SoundCloud 对比</b></summary>

| 功能 | 官方 SoundCloud | SoundCloud iOS |
| --- | :---: | :---: |
| 无广告、无验证码 | 否 | 是 |
| 多语言界面（含中文） | 否 | 是 |
| 漫游电台与声音指纹 | 否 | 是 |
| 内置 Shazam 与排行榜 | 否 | 是 |
| 歌词与播放器 MV | 部分 | 是 |
| 10 段均衡器、变速变调 | 否 | 是 |
| 声音场景（8D、混响、低音增强） | 否 | 是（Star） |
| 离线曲库与缓存 | 订阅 | 是 |
| 年度回顾 | 部分 | 是（扩展主题需 Star） |
| 导入 Spotify / Yandex / YouTube / VK | 否 | 是 |
| 主题与 RGB 调色盘 | 否 | 是 |
| 主页装扮（昵称、光环） | 否 | 是（Star） |
| SoundCloud Auto（iOS 17+ 快捷指令） | 否 | 是 |

</details>

---

## 下载

前往 [发布页](https://github.com/okeydw/SoundCloud-IOS/releases/latest) 下载需要的安装包：

| 文件 | 安装方式 |
| --- | --- |
| `SoundCloud-iOS-vX.Y.Z.tipa` | TrollStore |
| `SoundCloud-iOS-vX.Y.Z.ipa` | AltStore、SideStore、Sideloadly |

需要 iOS 15.0 或更高版本。安装包未经过 Apple 签名，需使用上述工具侧载。[安装说明](https://docs.getsoundcloud.app/install/ios)。

*(部分截图来自外观一致的 Android 毛玻璃版本。)*

---

## 如何登录

1. **桌面端扫码（推荐）。** 在 [SoundCloud-Desktop](https://github.com/zxcloli666/SoundCloud-Desktop) 打开 设置 -> 账号 -> 传输会话到其他设备，扫描二维码即可。
2. **手机扫码。** 在登录页点击“显示登录二维码”，用已登录设备扫描。
3. **浏览器登录。** 使用 SoundCloud 网页登录，在其他设备登录时会话可能被重置。

---

## 功能一览

- **漫游电台与声音指纹**：按点赞和历史推荐，指纹卡片可折叠，全屏电台支持滑动和进度拖动。
- **Shazam 与排行榜**：麦克风识别身边歌曲，搜索页内置 24 小时、7 天、30 天榜单。
- **年度回顾**：幻灯片故事、声音星系、Top 50 歌曲、听歌时期与分享海报。
- **主页装扮与标签商店**：光环、字体、渐变与昵称发光（Star），以及带预览的单独标签包。
- **音效**：10 段均衡器、预设、变速、变调与前级增益。8D、混响和低音增强需 Star。
- **播放器与曲库**：动态歌词、可拖拽队列、Spotify 风格艺人列表、本地与云端歌单。
- **离线与省电**：无网播放缓存、离线头像、HLS 完整性校验、手动及系统低电量模式联动、日志导出。
- **导入与自动化**：YouTube / YouTube Music、Spotify、Yandex Music、VK Music、TXT / CSV / M3U，以及 iOS 17+ 快捷指令。

---

## 反馈与社区

交流与提问：[Discord](https://discord.gg/Au3ebtfYu3) | [Telegram](https://t.me/soundcloud_desktop) | [节点状态](https://status.soundcloud-desktop.fun/)

可在“设置 -> 日志 -> 导出”获取日志并附在 [GitHub Issue](https://github.com/okeydw/SoundCloud-IOS/issues/new/choose) 中。

---

## 技术栈与构建

| 层级 | 技术 |
| --- | --- |
| 语言 | Kotlin |
| UI | Compose Multiplatform, Haze（毛玻璃） |
| 音频 | AVFoundation, `MTAudioProcessingTap` |
| 网络 | NSURLSession, kotlinx.serialization, SoundCloud Core (Rust) |
| 存储 | NSUserDefaults，JSON 下载与歌单索引 |

构建需要 macOS、Xcode、JDK 17 与 [XcodeGen](https://github.com/yonaskolb/XcodeGen)：

```bash
./gradlew :core:compileKotlinIosArm64 :ui:compileKotlinIosArm64
cd iosApp && xcodegen generate
open SoundCloud.xcodeproj
```

推送 `vX.Y.Z` 标签会构建未签名的 `.ipa` 与 `.tipa`。带连字符的标签（`vx.y.z-beta.n`）为预发布版本（Pre-release），不触发应用内更新提示。如果你想测试新功能可以尝试，但请注意它属于非稳定版（non-stable）。

网络与缓存逻辑基于桌面、Android 与 iOS 共用的 Rust 核心 [SoundCloud Core](https://github.com/zxcloli666/SoundCloud-Core)。

各版本更新记录见 [CHANGELOG.md](../CHANGELOG.zh.md)。

---

## 下载统计

<p align="center">
<img src="https://zxcloli666.github.io/download-history/okeydw_SoundCloud-iOS.svg" alt="下载历史" />
</p>

---

## 许可证

MIT，详见 [LICENSE](../../LICENSE)。

_SoundCloud 为 SoundCloud Ltd. 的商标。本应用与 SoundCloud 无隶属关系。_

<p align="center">
<a href="https://github.com/okeydw/SoundCloud-IOS/releases/latest">
<img src="https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD_SoundCloud_iOS-FF5500?style=for-the-badge&logo=apple&logoColor=white" alt="下载 SoundCloud iOS"/>
</a>
</p>

<p align="center">
<code>soundcloud ios</code> · <code>soundcloud iphone</code> · <code>soundcloud ipa</code> · <code>soundcloud ipad</code> · <code>soundcloud trollstore</code> · <code>soundcloud для айфона</code> · <code>soundcloud без рекламы</code> · <code>soundcloud россия</code> · <code>soundcloud не работает</code> · <code>soundcloud заблокирован</code> · <code>soundcloud без капчи</code> · <code>soundcloud alternative client</code> · <code>soundcloud no ads</code>
</p>
