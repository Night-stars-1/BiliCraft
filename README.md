# 哔哩工坊 · BiliCraft

基于 **HookBridge**（同时支持 **LSPosed / libxposed API 102** 与 **Zygisk / Magisk / KernelSU**）、**Miuix & Material 3 (Compose)** 与 **DexKit** 的哔哩哔哩 Android 客户端净化与杂项增强模块，支持在哔哩哔哩「我的 → 哔哩工坊设置」中直接打开宿主内设置页管理配置，需要 Android 8.0+。

## 功能

- **净化与去广告**：去除开屏广告（保留品牌启动图）、自定义本地启动图（支持透明背景 / 全屏 / 半屏与实时预览）、跳过激励广告、净化竖屏/首页/游戏中心广告、屏蔽视频详情页广告（含暂停广告） / UP 主带货 / 视频中提及 / 视频浮窗 / 下方推荐
- **首页与布局**：首页过滤器、净化首页标签、自定义底栏、自定义我的页面（含排版样式与去红点）、净化用户空间，均带实时预览与悬浮小窗
- **搜索、动态与评论**：净化与过滤搜索、净化动态、过滤评论、屏蔽评论引导、自由复制（弹窗选字）、长按保存笔记图片
- **播放与画质**：解除后台/小窗/投屏限制、替换竖版视频、自动点赞、显示 AV 号、默认与长按倍速、禁用长按加速、半屏/全屏清晰度、弹幕屏蔽等级、过滤渐变色弹幕、繁体字幕转简中
- **直播与系统**：旧版直播间样式、禁止滑动切房、双击暂停、直播清晰度、去除小程序分享、净化分享链接、站外链接外部浏览器打开、自定义链接、禁止首页自动刷新、推荐封面比例、伪装非多窗口、关闭青少年弹窗、禁止检查更新等
- **双模式与双界面**：同一份代码支持 LSPosed 与 Zygisk（升级刷入免重启，重开 B 站即生效），设置页支持 **Miuix (HyperOS)** 与 **Material 3 (Expressive)** 双界面风格及完整 MD3 莫奈动态取色

## 截图

| 主页 | 净化与去广告 | 自定义我的页面 | 播放与倍速 |
| :---: | :---: | :---: | :---: |
| ![主页](docs/screenshots/home.jpg) | ![净化与去广告](docs/screenshots/purify.jpg) | ![自定义我的页面](docs/screenshots/mine.jpg) | ![播放与倍速](docs/screenshots/playback.jpg) |

## 编译

环境要求：JDK 21、Android SDK（`compileSdk 37`、NDK、CMake 3.22.1+）。

```bash
# 同时构建发布版 APK 与 Zygisk 模块 ZIP
./gradlew :app:assembleRelease

# 单元测试、代码与覆盖率检查
./gradlew :app:testDebugUnitTest :app:lintDebug :app:verifyHookHealthCoverage
```

## 开源鸣谢

- [BiliRoaming](https://github.com/yujincheng08/BiliRoaming)
- [hookbridge](https://github.com/Night-stars-1/hookbridge)
- [libxposed](https://github.com/libxposed)
- [Miuix](https://github.com/compose-miuix-ui/miuix)
- [DexKit](https://github.com/LuckyPray/DexKit)

## 免责声明

本项目仅供学习与交流使用，请遵守哔哩哔哩用户协议及相关法律法规，勿用于任何商业或违规用途。
