# 阅界 · YueJie

[![构建与测试](https://github.com/Tavion619/YueJie/actions/workflows/build.yml/badge.svg)](https://github.com/Tavion619/YueJie/actions/workflows/build.yml) · [版本下载](https://github.com/Tavion619/YueJie/releases) · [更新记录](CHANGELOG.md) · [反馈问题](https://github.com/Tavion619/YueJie/issues/new/choose) · [Apache 2.0](LICENSE)

**阅界是一款面向自建 Komga 书库的 Android 漫画阅读器，基于 [Mihon v0.21.3](https://github.com/mihonapp/mihon/tree/feadad5e1e2bf638be6e2ca317d11657b09d4596) 修改。** 本项目独立维护，不是 Mihon 或 Komga 的官方发行版，不提供漫画内容、公共服务器或账号。

YueJie is an independent, unofficial Android fork of Mihon v0.21.3 for readers who host their own Komga libraries.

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

在 `app/build/outputs/apk/fast/` 中选择测试包。Fast 使用调试签名和 `.dev` 包名，不是正式发行版。项目默认关闭上游遥测及更新检查。测试、签名与发布流程见[贡献指南](CONTRIBUTING.md)。

## 来源与许可

上游：[mihonapp/mihon](https://github.com/mihonapp/mihon) · [基准提交 feadad5](https://github.com/mihonapp/mihon/commit/feadad5e1e2bf638be6e2ca317d11657b09d4596)。感谢 Tachiyomi、Mihon、Komga 及相关开源项目的贡献者。阅界的改动见[更新记录](CHANGELOG.md)，问题请提交至本仓库，不要向上游报告本修改版的问题。

Copyright © 2015 Javier Tomás<br>
Copyright © 2024 Mihon Open Source Project

本项目沿用 [Apache License 2.0](LICENSE)。第三方组件遵循各自许可证。请只访问有权使用的内容。
