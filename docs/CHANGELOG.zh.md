## [0.5.0] 年度回顾

播放器和 Wave 会显示当前音频流的实际音质。应用会比较图片内容以减少歌单封面拼图中的重复图片。在 iOS 17 及更高版本中，可以将 SoundCloud Auto 操作添加到快捷指令的蓝牙自动化。

[Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md) · [Беларуская](CHANGELOG.be.md) · [Deutsch](CHANGELOG.de.md) · [Español](CHANGELOG.es.md) · [Français](CHANGELOG.fr.md) · [Türkçe](CHANGELOG.tr.md) · [한국어](CHANGELOG.ko.md) · 中文

如果你今年的播放次数达到 20 次，12 月首次打开应用时就会看到年度回顾。要再次观看，可以点按统计页面中时间范围选择器上方的卡片。

### 音乐库

- 头像会保存在设备上，即使离线重启应用也能看到。恢复网络连接后，应用会检查头像是否有更新。
- 新喜欢的歌曲排在列表顶部。修复了喜欢或下载一首歌、重启应用后，以前喜欢的歌曲从列表中消失的问题。

### SoundCloud Core

API 请求现已使用 SoundCloud Core 的 Rust crate。修复了中继服务器自动切换的问题。

### 下载与性能

- 下载歌单时，如果某首歌卡住，队列会继续下载其他歌曲，稍后再重试。你点播的歌曲优先加载。
- 启动时只扫描一次下载文件夹。在轻量效果模式下或关闭特效后，搜索页的流派栏只在手动滑动时滚动。

历史版本 · [Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md)
