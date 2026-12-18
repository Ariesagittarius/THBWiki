# THBWiki for Android

面向 [THBWiki（东方 Project 百科）](https://thwiki.cc) 的纯原生 Android 阅读客户端，基于 Jetpack Compose 与 Material 3 构建，零 WebView 依赖。

A 100% native, zero-WebView Android reader for [THBWiki](https://thwiki.cc), built with Jetpack Compose and Material 3.

## 界面预览

<p align="center">
  <img src="docs/screenshots/1.jpg" width="23%" alt="首页与热点" />
  <img src="docs/screenshots/2.jpg" width="23%" alt="词条头图与语义入口" />
  <img src="docs/screenshots/3.jpg" width="23%" alt="原生词条正文排版" />
  <img src="docs/screenshots/4.jpg" width="23%" alt="东方幻存神签渲染" />
</p>

## 核心特性

- **纯原生词条渲染引擎**：直接解析 MediaWiki API 与 HTML DOM，按模板家族解耦渲染信息框、音乐室、双语歌词对照表、导航框、折叠块、消歧义页、东方幻存神签及原生 LaTeX 公式（JLaTeXMath）。
- **SMW 语义高级筛选**：基于 THBWiki 的 Semantic MediaWiki 接口，支持自由属性构建器、多值 OR（`||`）组合、常用模板预设（专辑/曲目/角色/游戏/同人志/社团/展会）以及词条内语义属性一键/多选反查。
- **CirrusSearch 全文检索增强**：支持按命名空间与标题范围快速过滤。
- **Material 3 阅读体验**：支持多套动态/自定义主题配色、标题与正文字重微调、阅读历史、书签收藏、滚动自动隐显底栏与预测性返回手势。

## 下载与安装

- **GitHub Releases**：前往 [Releases](https://github.com/Ariesagittarius/THBWiki/releases) 下载最新 `THBWiki-v*-foss-release.apk`（支持使用 [Obtainium](https://obtainium.imranr.dev/) 订阅自动更新）。
- **F-Droid**：仓库已内置 `fastlane/` 商店元数据与 `fdroid/cc.thbwiki.reader.yml` 构建配置，可直接用于 F-Droid 编译收录。

## 从源码构建

项目保留两条互不干扰的发布构建路径：

- **开源商店 / GitHub Release 构建（`fossRelease`）**：关闭应用内自更新检查，禁用 Google 专有依赖元数据块，供 F-Droid 与 GitHub Releases 使用：
  ```bash
  ./gradlew :app:assembleFossRelease
  ```
- **直装发布构建（`release`）**：保留完整直装更新检查逻辑，输出路径保持 `app/build/outputs/apk/release/app-release.apk`：
  ```bash
  ./gradlew :app:assembleRelease
  ```

## 隐私与统计说明

为持续优化排版兼容性与用户体验，本应用默认集成开源的 [PostHog Android SDK](https://github.com/PostHog/posthog-android)（MIT 协议）进行轻量匿名统计：

- 仅收集匿名页面访问、应用生命周期与基础版本/设备分布信息；
- 不绑定个人账号，不采集个人身份信息，已关闭录屏（Session Replay）；
- 你可以随时在应用内 **设置 → 体验分析** 中一键关闭统计。

## 开源协议

本项目基于 [GNU General Public License v3.0](LICENSE) 开源。百科词条内容版权归 THBWiki 及其贡献者所有，东方 Project 相关著作权归上海爱丽丝幻乐团所有。
