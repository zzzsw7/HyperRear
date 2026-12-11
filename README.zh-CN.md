<p align="center"><a href="README.md">English</a> · <strong>简体中文</strong></p>

<div align="center">
  <img src="docs/images/app-icon.png" alt="HyperRear 应用图标" width="128" height="128" />
  <h1>HyperRear</h1>
  <p><strong>为小米 17 Pro 与 18 Pro 系列全面重新设计的背屏音乐播放器</strong></p>
  <p>
    <a href="https://t.me/HyperMusicCoverEnhanced"><img alt="官方 Telegram 群组" src="https://img.shields.io/badge/Telegram-Official_group-26A5E4?style=flat-square&amp;logo=telegram" /></a>
    <a href="https://t.me/HyperMusicCoverEnhancedChannel"><img alt="官方 Telegram 频道" src="https://img.shields.io/badge/Telegram-Official_channel-26A5E4?style=flat-square&amp;logo=telegram" /></a>
    <a href="LICENSE"><img alt="AGPL-3.0 许可证" src="https://img.shields.io/badge/License-AGPL--3.0-ffaaa3?style=flat-square" /></a>
    <a href="https://github.com/Lewewe/HyperRear">
    <img src="https://img.shields.io/github/stars/Lewewe/HyperRear?style=for-the-badge&logo=github&label=Star&color=yellow" alt="在 GitHub 上 Star">
    </a>
  </p>
</div>

> [!IMPORTANT]
> HyperRear 是 **[HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced)** 的扩展，现已进入 Beta 阶段，最新版本 [0.5.0-beta](https://github.com/Lewewe/HyperRear/releases/tag/v0.5.0-beta) 已在 Releases 页面发布。

播放音乐时在背屏下滑，原本出现的是小米自带的音乐卡片，而且只有系统名单里的应用才有。HyperRear 把它换成全面重新设计的背屏播放器：任何播放音乐的应用都能用，封面动画和 HyperMusicCover-Enhanced 一样，歌词和频谱由 HMC-E 提供。

## 功能

| | |
| --- | --- |
| 🎵 **所有播放器** | 任何播放音乐的应用都会显示卡片，不再局限于小米的名单 |
| 🖼️ **封面** | 暂停时缩小，切歌时翻转，和 HyperMusicCover-Enhanced 一样 |
| 🎚️ **HyperOS 控件** | 系统自带的动画按钮和发光进度条，拖动进度条即可跳转 |
| 🎤 **歌词与频谱** | 都来自 HyperMusicCover-Enhanced。点歌词按钮，封面就换成歌词，字号可自行调整 |
| ⭕ **摄像头圆环** | 调音量时，上方摄像头周围会出现音量环。打开歌词时，进度条会变成下方摄像头周围的圆环 |
| 🔔 **通知胶囊** | 像 iOS 灵动岛一样，新通知会从卡片右上角展开成一个胶囊，不再占满整个背屏 |
| 🔋 **休息** | 参考 HyperImmersive，一分钟无操作后，背屏会降低刷新率、调暗背景并让歌词静止——也可以直接纯黑，更适合 OLED。轻触即可平滑恢复，等待时长可以自行调整 |
| 🌫️ **封面背景** | 卡片背后是当前封面的模糊效果 |

之后还会加入：背屏息屏显示的样式。

## 要求

- 小米 17 Pro（已测试）、17 Pro Max、18 Pro 或 18 Pro Max（未测试），HyperOS 4
- 已解锁 Bootloader、Root 和 LSPosed
- 使用相同签名的 HyperMusicCover-Enhanced

## 安装

1. 在 HyperMusicCover-Enhanced 的 **扩展** 页面，从 HyperRear 卡片下载 APK，或前往 [Releases](https://github.com/Lewewe/HyperRear/releases) 下载，然后打开 **扩展**。
2. 按 HyperRear 卡片的提示操作：在 LSPosed 中启用，批准 **com.xiaomi.subscreencenter** 作用域，再让它重启背屏。
3. 在 HyperRear 页面打开 **背屏播放器**。它默认关闭，只能通过 HyperMusicCover-Enhanced 开启。
4. 播放音乐，在背屏下滑。

在 **扩展** 里的 HyperRear 页面，可以分别开关播放器、音量环和进度环，并设置背屏进入休息前的等待时长。

如需自行构建：

```sh
./gradlew assembleRelease
```

## 状态

Beta 版，已在小米 17 Pro 上测试。背屏应用会随系统更新而变化。HyperRear 认得测试过的版本，遇到新版本会自己查找需要的名称，所以大多数更新后仍能正常使用。如果找不到，或者背屏连续崩溃五次，HyperRear 会自动让位，回到系统原生卡片。这时 HMC-E 里的 HyperRear 卡片会说明原因，并提供 **发送报告** 按钮，把日志直接发给开发者（该按钮将随下一个 HMC-E 版本推出）。

## 致谢

- [Lewewe](https://github.com/Lewewe)：开发
- [行啊您](https://www.coolapk.com/u/12689680)：在小米 18 Pro 实机上校准镜头环

支持开发：[Ko-fi](https://ko-fi.com/yzc26623)（国际）· [爱发电](https://afdian.com/a/yzc26623)（中国大陆）· 许可证：[AGPL-3.0](LICENSE)
