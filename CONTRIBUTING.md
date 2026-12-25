# 参与阅界开发

请遵守[行为准则](CODE_OF_CONDUCT.md)。先搜索[现有问题](https://github.com/Tavion619/YueJie/issues)，涉及数据迁移、同步规则或布局的改动请先讨论。敏感问题见[安全反馈](SECURITY.md)。

## 开发与检查

从 `main` 创建分支，使用 JDK 21、Android SDK 37.2 和仓库内的 Gradle Wrapper。`app` 包含页面和 Komga 接入，`domain` 为业务逻辑，`data` 为数据层，`presentation-core` 为通用组件，`i18n` 为翻译。

```sh
./gradlew spotlessCheck testDebugUnitTest verifySqlDelightMigration
./gradlew :app:assembleFast
```

每个 PR 聚焦一个问题，注明测试设备、实际结果和未覆盖项。界面改动请附脱敏的深浅色对照，转场问题请附连续帧；同步改动请验证同地址封面替换、离线失败及恢复。不得提交真实凭据、签名文件或私人书库。保留上游许可与版权，标明修改内容和来源。

## 维护者发布

1. 递增 `app/build.gradle.kts` 的版本号和版本代码，添加 `CHANGELOG.md` 的 `## 版本号 · 标题` 小节。检查主分支 CI、设备安装、启动、登录与阅读结果。
2. 仅从审核过的主分支提交推送 `v主.次.修订` 标签。YueJie Release 自动创建源码发布页。不要移动已发布标签。
3. APK 单独发布。为 GitHub 的 `release` 环境设置审批与分支保护，配置 `SIGNING_KEY`（密钥库的 Base64）、`KEY_STORE_PASSWORD`、`ALIAS`、`KEY_PASSWORD`。密钥库需离线备份，后续升级须沿用同一签名。不要在聊天或 Issue 中发送密钥。
4. 从 `main` 手动运行 YueJie Release，输入已审核的标签。流程检查测试和签名后附加五种 APK 及 SHA256SUMS。核对下载、签名证书和升级安装。

本地 `:app:assembleRelease` 若没有根目录 `keystore.properties`，只生成未签名包。该文件需要 `storeFile`（建议绝对路径）、`storePassword`、`keyAlias`、`keyPassword`；仅保存在本机。自行派生发行时，请更换包名、品牌、签名和更新来源。
