# java.time.zone shim for R8

`kotlinx-datetime` 0.9.x 的 `JvmTimeZone.toString()` 调用了
`java.time.zone.ZoneRulesProvider.getVersions()`。该类属于 JDK 内部实现，
Android 的 `android.jar`（含 37 / 38 / DEV）并不包含它，因此 R8 在
`-PminifyDebug` 下会报 `Missing class java.time.zone.ZoneRulesProvider`。

本 jar 只收录 `desugar_jdk_libs:2.1.5` 中 android.jar 缺失的 6 个
`java/time/zone/*` 类，通过 `compileOnly(files(...))` 加入 R8 分析 classpath。
它不进入 APK，也不改变运行时行为——只是让 R8 能解析该引用。

更新 desugar 版本后运行 `./regenerate.sh` 重新生成，并核对类清单仍然最小。
不要改用 `-dontwarn`：那只是掩盖告警；也不要回退 kotlinx-datetime。
