# 参与贡献

感谢你有兴趣让 XposedSmsCode 变得更好！

## 开发环境

- JDK 与 Android SDK：以仓库内 Gradle Wrapper 与 `gradle/libs.versions.toml` 声明为准，无需手动安装 Gradle。
- 克隆时带上子模块：`git clone --recursive <仓库地址>`。

## 本地构建

```bash
./gradlew :app:assembleGithubDebug
```

产物在 `app/build/outputs/apk/github/debug/` 下，直接安装调试即可。
安装调试后，请在 Xposed 框架（如 LSPosed）中启用本模块并重启目标应用，功能才会生效。

## 测试与静态检查

```bash
./gradlew test            # 单元测试（CI 硬门禁）
./gradlew detekt          # 静态检查（CI 硬门禁）
```

## 提交规范

- 提交信息使用 Conventional Commits（`feat:` / `fix:` / `docs:` …），**标题请使用 ASCII**。
- 主仓库要求提交带 GPG 签名；fork 贡献者不做强制，但推荐。
- 改动 UI 请附截图（暗色/亮色两态更佳）。
- 版本号由 CI 按日历版本（`年.月.日`）自动管理，**PR 里不需要、也不要手改版本号**。

## 翻译

界面文案位于各模块 `res/values-*/strings.xml`，欢迎提交翻译 PR（请保留 `%1$s` 等占位符原样）。

## 行为准则

参与本项目的讨论与贡献即表示你同意 [行为准则](CODE_OF_CONDUCT.md)。
