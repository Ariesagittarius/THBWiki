# THBWiki for Android

[THBWiki（东方 Project 百科）](https://thwiki.cc) 的原生 Android 客户端，使用 Jetpack Compose 与 Material 3 编写，不依赖 WebView。

A native Android client for [THBWiki](https://thwiki.cc) built with Jetpack Compose and Material 3, without WebView.

## 界面预览

<p align="center">
  <img src="docs/screenshots/1.jpg" width="23%" alt="首页与热点" />
  <img src="docs/screenshots/2.jpg" width="23%" alt="词条头图与语义入口" />
  <img src="docs/screenshots/3.jpg" width="23%" alt="原生词条正文排版" />
  <img src="docs/screenshots/4.jpg" width="23%" alt="东方幻存神签渲染" />
</p>

## 主要功能

- **原生词条排版**：直接解析 MediaWiki 接口与页面 HTML，原生渲染信息框、音乐室（含音频试听）、双语歌词、展会作品目录、导航框、折叠块、消歧义页、东方幻存神签与 LaTeX 公式（JLaTeXMath），适配平板分栏与大屏阅读。
- **检索与语义筛选**：支持按命名空间与标题范围过滤的 CirrusSearch 检索，以及基于 Semantic MediaWiki 的属性组合筛选、常用模板预设和词条语义反查。
- **编辑与维护工具**：内置基于 Sora Editor 的 Wikitext / Lua / JSON 编辑器，支持语法高亮、补全提示、行内差异对比、预览诊断、HotCat 分类增删与模板表单编辑。
- **社区与账号**：支持多账号登录切换、FlowThread 评论、监视列表、站内通知、最近更改、修订历史对比以及常用 MediaWiki 特殊页。
- **阅读与离线**：支持词条离线缓存、书签、阅读历史、页内搜索、多套主题配色、字重调整与预测性返回手势。

## 下载与安装

- **GitHub Releases**：在 [Releases](https://github.com/Ariesagittarius/THBWiki/releases) 下载 `THBWiki-v*-foss-release.apk`（可使用 [Obtainium](https://obtainium.imranr.dev/) 跟踪更新）。
- **F-Droid**：仓库包含 `fastlane/` 商店元数据与 `fdroid/cc.thbwiki.reader.yml` 构建脚本，供 F-Droid 收录构建。

## 从源码构建

项目提供两种发布构建方式：

- **开源版（`fossRelease`）**：关闭应用内更新检查，移除 Google 专有依赖元数据块，用于 GitHub Releases 与 F-Droid：
  ```bash
  ./gradlew :app:assembleFossRelease
  ```
- **直装版（`release`）**：保留应用内更新检查，输出位于 `app/build/outputs/apk/release/app-release.apk`：
  ```bash
  ./gradlew :app:assembleRelease
  ```

## 隐私与统计

应用默认集成开源的 [PostHog Android SDK](https://github.com/PostHog/posthog-android)（MIT 协议），仅用于排查排版兼容问题和了解版本分布：

- 仅上报匿名页面访问、应用生命周期及基础版本/设备信息；
- 不关联个人账号，不收集个人身份信息，已关闭录屏（Session Replay）；
- 可随时在应用内 **设置 → 体验分析** 中关闭。

## 开源协议

本项目采用 [GNU General Public License v3.0](LICENSE) 开源。百科词条内容版权归 THBWiki 及其贡献者所有，东方 Project 相关著作权归上海爱丽丝幻乐团所有。
