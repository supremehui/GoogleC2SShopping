# GoogleC2SShopping（谷歌圈搜购物胶囊）

一个基于 **LSPosed / Xposed API** 的 Android 模块，在 **Google 圈定即搜（Circle to Search）** 圈选图片后的结果界面上方，注入类似三星国行即圈即搜的横向购物识图快捷胶囊栏，一键将圈选后的高清裁剪图直达主流购物 App 搜同款。

## 功能特性

- **主流购物识图直达**：支持拼多多（图片搜低价）、淘宝（拍立淘）、京东（拍照购）、闲鱼（拍图搜），以及得物、唯品会（自动检测本机是否安装且支持 `ACTION_SEND image/*`，未安装或不支持的自动隐藏）。
- **原生质感悬浮胶囊栏**：挂载在 Google 圈定即搜底部结果面板（`lens_info_panel`）正上方，自动适配深浅色模式；随面板上滑平滑淡出，不遮挡搜索结果与操作。
- **高清裁剪图无痕共享**：在 `LensientActivity` 活跃期间捕获圈选后的高清裁剪图（并保留搜索框缩略图兜底），通过模块内置 `ContentProvider` 临时共享给目标购物 App，**不写入系统相册、不污染图库**。
- **独立管理界面**：打开桌面应用「谷歌圈搜购物胶囊」即可随时开关各项购物服务，通过 `ContentProvider` 实时同步，修改立即生效无需重启。

## 使用要求

- Android 12+（`minSdk = 31`）
- 已安装 **LSPosed** 框架
- 已安装 **Google** App（`com.google.android.googlequicksearchbox`）并启用圈定即搜（Circle to Search）

## 使用方法

1. 编译或安装生成的 APK。
2. 在 **LSPosed 管理器** 中启用「谷歌圈搜购物胶囊」，勾选作用域 **Google**（`com.google.android.googlequicksearchbox`）。
3. 强行停止一次 **Google** App 使 Hook 生效。
4. 触发 Google 圈定即搜并圈选任意商品图片，结果面板上方即会出现购物识图胶囊栏；点击任意胶囊即可直接跳转对应 App 识图比价。

## 构建说明

本项目使用 Gradle Kotlin DSL 构建（需要 JDK 17 与 Android SDK 36）：

```bash
./gradlew :app:assembleRelease
```

生成的 APK 位于 `app/build/outputs/apk/release/app-release.apk`。
