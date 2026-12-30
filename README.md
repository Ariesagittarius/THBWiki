# THBWiki for Android

[THBWiki（东方 Project 百科）](https://thwiki.cc) 的原生 Android 客户端，使用 Jetpack Compose 与 Material 3 编写，不使用 WebView。

Native Android client for [THBWiki](https://thwiki.cc), written in Jetpack Compose and Material 3 without WebView.

## 界面预览

<p align="center">
  <img src="docs/screenshots/1.jpg" width="23%" alt="首页与热点" />
  <img src="docs/screenshots/2.jpg" width="23%" alt="词条头图与语义入口" />
  <img src="docs/screenshots/3.jpg" width="23%" alt="原生词条正文排版" />
  <img src="docs/screenshots/4.jpg" width="23%" alt="东方幻存神签渲染" />
</p>

## 主要功能

- **原生词条排版**：直接解析 MediaWiki API 与页面结构，原生渲染信息框、音乐室及内联音频、双语歌词、折叠块、导航框、消歧义、东方幻存神签和 LaTeX 公式（JLaTeXMath）。
- **检索与语义筛选**：支持 CirrusSearch 命名空间与标题过滤，内置 Semantic MediaWiki（SMW）条件查询和词条属性反查。
- **词条编辑**：内置 Wikitext / Lua / JSON 源码编辑器（语法高亮、补全、预览、行内对比），支持 HotCat 分类修改、表单编辑与模板查看。
- **社区与离线**：支持多账号登录、FlowThread 评论、监视列表、站内通知、最近更改及常用特殊页；支持离线缓存、书签收藏与阅读历史。
- **界面与适配**：支持手机与平板自适应布局、深浅色与多套配色、字重调节、滚动隐显底栏及预测性返回。

## 下载与安装

- **GitHub Releases**：在 [Releases](https://github.com/Ariesagittarius/THBWiki/releases) 下载 `THBWiki-v*-foss-release.apk`（可使用 [Obtainium](https://obtainium.imranr.dev/) 订阅更新）。
- **F-Droid**：仓库包含 `fastlane/` 元数据与 `fdroid/cc.thbwiki.reader.yml` 构建配置。

## 从源码构建

项目提供两种发布构建：

- **开源版（`fossRelease`）**：关闭应用内自更新，不含 Google 专有依赖元数据块，用于 GitHub Releases 与 F-Droid：
  ```bash
  ./gradlew :app:assembleFossRelease
  ```
- **直装版（`release`）**：保留应用内更新检查，产物位于 `app/build/outputs/apk/release/app-release.apk`：
  ```bash
  ./gradlew :app:assembleRelease
  ```

## 隐私与统计

应用默认接入开源的 [PostHog Android SDK](https://github.com/PostHog/posthog-android)（MIT 协议），仅用于基础匿名统计以排查排版与版本兼容问题：

- 仅记录匿名页面访问、生命周期及基础版本/设备分布；
- 不关联个人账号，不采集身份信息，已关闭录屏（Session Replay）；
- 可在应用内 **设置 → 体验分析** 中随时关闭。

## 开源协议

本项目采用 [GNU General Public License v3.0](LICENSE) 开源。百科词条内容版权归 THBWiki 及其贡献者所有，东方 Project 相关著作权归上海爱丽丝幻乐团所有。
