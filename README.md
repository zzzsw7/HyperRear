<p align="center"><strong>English</strong> · <a href="README.zh-CN.md">简体中文</a></p>

<div align="center">
  <img src="docs/images/app-icon.png" alt="HyperRear app icon" width="128" height="128" />
  <h1>HyperRear</h1>
  <p><strong>A redesigned rear-screen music player for the Xiaomi 17 Pro and 18 Pro series</strong></p>
  <p>
    <a href="https://t.me/HyperMusicCoverEnhanced"><img alt="Official Telegram group" src="https://img.shields.io/badge/Telegram-Official_group-26A5E4?style=flat-square&amp;logo=telegram" /></a>
    <a href="https://t.me/HyperMusicCoverEnhancedChannel"><img alt="Official Telegram channel" src="https://img.shields.io/badge/Telegram-Official_channel-26A5E4?style=flat-square&amp;logo=telegram" /></a>
    <a href="LICENSE"><img alt="License AGPL-3.0" src="https://img.shields.io/badge/License-AGPL--3.0-ffaaa3?style=flat-square" /></a>
    <a href="https://github.com/Lewewe/HyperRear">
    <img src="https://img.shields.io/github/stars/Lewewe/HyperRear?style=for-the-badge&logo=github&label=Star&color=yellow" alt="Star on GitHub">
    </a>
  </p>
</div>

> [!IMPORTANT]
> HyperRear is an extension of **[HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced)**. It's now in beta. The latest build, [0.5.0-beta](https://github.com/Lewewe/HyperRear/releases/tag/v0.5.0-beta), is on the Releases page.

Swipe down on the rear screen while music plays and you normally get Xiaomi's music card, which only shows up for apps on the system's list. HyperRear replaces it with a major redesign of the rear-screen music player: it works with any app that plays music, the cover moves the way it does in HyperMusicCover-Enhanced, and the lyrics and visualizer are powered by HMC-E.

## Features

| | |
| --- | --- |
| 🎵 **Every player** | The card appears for any app that plays music, not just the ones on Xiaomi's list |
| 🖼️ **Artwork** | The cover shrinks when you pause and turns over when the track changes, as in HyperMusicCover-Enhanced |
| 🎚️ **HyperOS controls** | The system's own animated buttons and glowing seek bar. Drag the bar to seek |
| 🎤 **Lyrics and visualizer** | Both come from HyperMusicCover-Enhanced. Tap the lyrics button to swap the cover for the lyrics, at the size you pick |
| ⭕ **Camera rings** | A ring round the top camera shows the volume when you change it. With the lyrics open, the seek bar moves to a ring round the lower camera |
| 🔔 **Notification pill** | Like iOS Dynamic Island, a new notification grows out of the card's top right corner instead of covering the whole rear screen |
| 🔋 **Rest** | Like HyperImmersive, after a minute without a touch the rear screen drops its refresh rate, dims the backdrop and holds the lyrics still — or goes pure black for OLED. A touch brings it back smoothly. The delay is yours to change |
| 🌫️ **Artwork backdrop** | The current cover, blurred behind the card |

Still to come: a look for the rear always-on display.

## Requirements

- Xiaomi 17 Pro (tested), 17 Pro Max, 18 Pro or 18 Pro Max (untested), on HyperOS 4
- An unlocked bootloader, root and LSPosed
- HyperMusicCover-Enhanced, signed with the same key

## Install

1. Get the APK from HyperRear's card in HyperMusicCover-Enhanced's **Extensions** page, or from [Releases](https://github.com/Lewewe/HyperRear/releases). Then open **Extensions**.
2. Follow the HyperRear card: enable it in LSPosed, approve the **com.xiaomi.subscreencenter** scope, then let it restart the rear screen.
3. Turn on **Rear screen player** on HyperRear's page. It starts off, and only HyperMusicCover-Enhanced can switch it on.
4. Play some music and swipe down on the rear screen.

HyperRear's page in **Extensions** turns the player, the volume ring and the progress ring on or off, and sets how long the rear screen waits before it rests.

To build it yourself instead:

```sh
./gradlew assembleRelease
```

## Status

Beta, tested on the Xiaomi 17 Pro. The rear screen's app changes with system updates. HyperRear knows the builds it was tested on and looks up the names it needs on newer ones, so most updates keep working. If it can't find them, or the rear screen crashes five times in a row, HyperRear steps aside and you get the native card back. HyperRear's card in HMC-E then says why and offers a **Report** button that sends the logs to the developer (this button comes with the next HMC-E update).

## Credits

- [Lewewe](https://github.com/Lewewe): development
- [行啊您](https://www.coolapk.com/u/12689680): Xiaomi 18 Pro ring calibration on a real phone

Support development: [Ko-fi](https://ko-fi.com/yzc26623) (international) · [Afdian](https://afdian.com/a/yzc26623) (mainland China) · License: [AGPL-3.0](LICENSE)
