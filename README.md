# 阅界 · YueJie

[![构建与测试](https://github.com/Tavion619/YueJie/actions/workflows/build.yml/badge.svg)](https://github.com/Tavion619/YueJie/actions/workflows/build.yml) · [版本下载](https://github.com/Tavion619/YueJie/releases) · [更新记录](CHANGELOG.md) · [反馈问题](https://github.com/Tavion619/YueJie/issues/new/choose) · [Apache 2.0](LICENSE)

**阅界是一款面向自建 Komga 书库的 Android 漫画与电子书阅读器，基于 [Mihon v0.21.3](https://github.com/mihonapp/mihon/tree/feadad5e1e2bf638be6e2ca317d11657b09d4596) 修改。** 本项目独立维护，不是 Mihon 或 Komga 的官方发行版，不提供漫画内容、公共服务器或账号。

YueJie is an independent, unofficial Android fork of Mihon v0.21.3 for readers who host their own Komga libraries.

## 1.1.0-beta03 公开测试版

[版本说明和下载](https://github.com/Tavion619/YueJie/releases/tag/v1.1.0-beta03) · [下载 ARM64 APK](https://github.com/Tavion619/YueJie/releases/download/v1.1.0-beta03/YueJie-1.1.0-beta03-fast-arm64-v8a.apk)

本次仅提供 Android 8.0 及以上的 ARM64 Fast 测试签名包（`io.github.tavion619.yuejie.dev`），不覆盖正式包，也不会自动迁移数据。更新测试包前请备份，遇到签名冲突请勿直接卸载。

- 书架按 Komga 实际媒体库切换，显示作品数、作者和电子书目录章数。
- 书架、详情页与历史优先接续最近访问的漫画章节，包括已经读完的章节。条漫图片内的停留位置保存在本机，不跨设备同步。

## 电子书

- Komga 文字型 EPUB 使用 Readium 阅读，支持分页、连续滚动、书内目录和离线文件。图像型书籍仍可走漫画阅读器。
- 在「更多 → 本地书库」导入 EPUB、TXT 或 Markdown。文本按章节标题分节，Markdown 只识别标题，不渲染嵌入的网页。导入会在应用私有目录保留副本，卸载会清除副本。
- 点击中央 → 工具：书签、全文搜索、阅读辅助。长按文字可复制、高亮、记笔记。自动滚动在滚动模式下可用，触屏暂停。
- 只有 Komga 阅读位置参与服务器同步。书签、笔记、统计与本地书不上传。隐私阅读不记录新进度、标记与阅读时长。在线全文搜索可能逐章请求正文，建议使用已下载版本。

## 从书架到阅读

- **书架同步**：连接 Komga，手动同步时也会检查同一地址下的封面是否已更换。
- **接续阅读**：登录后与服务器同步阅读进度，支持分页与条漫阅读。只有更换阅读模式时才提示一次操作区域。
- **界面**：采用「琉璃立书」图标，调整书架、详情页、阅读器的玻璃卡片、渐变和转场。

## 安装与迁移

适用于 **Android 8.0 及以上**。在 [Releases](https://github.com/Tavion619/YueJie/releases) 展开 Assets，不确定设备架构时选择 `universal.apk` 结尾的包；多数新款 ARM 手机可选择体积更小的 `arm64-v8a.apk`。可将文件 SHA-256 与同版本 `SHA256SUMS` 对照。**如果只有 Source code，表示该版本尚未提供可安装的 APK。**

阅界 1.0.0 使用独立包名 `io.github.tavion619.yuejie`，不会覆盖 Mihon 或早期测试包。请先保留旧应用并备份，确认服务器已记录阅读进度，再在新版重新登录。旧包的本地缓存、下载、偏好设置不会自动迁移，核对无误前不要卸载旧版。

## 连接 Komga

1. 先用手机浏览器确认能访问自己的 Komga 服务，并检查账号有书库读取权限。
2. 在阅界设置中打开 **Komga → 添加服务器**，填写名称、服务根地址、用户名和密码。地址建议使用 HTTPS，例如 `https://books.example.org`；若部署在子路径下，请保留该路径，不要粘贴具体书籍页面。
3. 保存连接，选择「立即同步书架」。更换封面后也可用这一操作刷新。若书架为空，先核对同一账号在网页端能否看到书籍。

账号与书库信息属于隐私。反馈问题前请遮挡地址、账户、请求头和书籍内容，详见[安全说明](SECURITY.md)。

## 从源码构建

准备 JDK 21 和 Android SDK Platform 37.2，设置 `ANDROID_HOME`。在仓库根目录运行（Windows 使用 `gradlew.bat`）：

```sh
git clone https://github.com/Tavion619/YueJie.git
cd YueJie
./gradlew :app:assembleFast
```

在 `app/build/outputs/apk/fast/` 中选择测试包。Fast 使用调试签名和 `.dev` 包名，不是正式发行版。上游遥测已关闭。可在关于页手动检查阅界更新，启动时自动检查默认关闭。测试、签名与发布流程见[贡献指南](CONTRIBUTING.md)。

## 来源与许可

上游：[mihonapp/mihon](https://github.com/mihonapp/mihon) · [基准提交 feadad5](https://github.com/mihonapp/mihon/commit/feadad5e1e2bf638be6e2ca317d11657b09d4596)。感谢 Tachiyomi、Mihon、Komga 及相关开源项目的贡献者。阅界的改动见[更新记录](CHANGELOG.md)，问题请提交至本仓库，不要向上游报告本修改版的问题。

Copyright © 2015 Javier Tomás<br>
Copyright © 2024 Mihon Open Source Project

本项目沿用 [Apache License 2.0](LICENSE)。第三方组件遵循各自许可证。请只访问有权使用的内容。
