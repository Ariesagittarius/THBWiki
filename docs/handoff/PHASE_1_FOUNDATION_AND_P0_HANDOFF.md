# THBWiki-Android 底层架构升级与模板适配 —— 一期完成交接文档（Phase 1 Handoff）

> **目标仓库**：`D:\Antigravity\project\THBWiki-Android`（主仓，默认主域 `thwiki.cc`，支持单点切换 `test.thwiki.cc`）
> **规划依据**：[thbwiki_master_action_plan.md](file:///c:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/thbwiki_master_action_plan.md)（第二部分 C1–C26 客户端演进清单）
> **完成时间**：2026-12-23
> **当前阶段**：**Phase 1（一期）已完成并通过全量单测（57/57 通过）**，可无缝移交进入 Phase 2。

---

## 一、全周期四期推进总图（C1–C26 状态矩阵）

在站方推进 Batch 1–6 模板规范化并追加 `template-*` / `data-thb-*` 之前，客户端按以下 **4 个独立可交付周期**推进；其中 Phase 1–3 为**独立自驱（零站方阻塞）**，Phase 4 随站方模板落地协同收口：

| 分期 | 目标定位 | 包含任务编号 | 站方依赖 | 当前状态 |
| :--- | :--- | :--- | :---: | :---: |
| **Phase 1（一期）** | **底层架构底座重构 + 双站兼容合流 + P0 严重缺陷全量根治** | `C1`、`C2`、`C3`、`C4`、`C5`、`C6`、`C7` + `C24 底座`（容器统一注册表） + `C22 底座`（11 大解析器双通道契约优先） | 无（独立自驱） | **已完成 ✅** |
| **Phase 2（二期）** | **P1 高频核心页面阅读体验飞跃（覆盖 90,000+ 页）** | `C8`、`C9`、`C10`、`C11`、`C12`、`C13`、`C14` | 无（独立自驱） | 待开始（下一期） |
| **Phase 3（三期）** | **P2 中长尾组件补齐、细节打磨、边界合规保护与双站 Golden 套件** | `C15`、`C16`、`C17`、`C18`、`C19`、`C25` | 无（独立自驱） | 待排期 |
| **Phase 4（四期）** | **站方 Batch 3/5 契约直连、历史分节残骸退役与原语收敛** | `C20`、`C21`、`C22` 全量验收、`C23`、`C24` UI 原语收敛、`C26` | 需等站方 Batch 3/5 与新站切流 | 待站方联动 |

---

## 二、Phase 1 已完成内容与架构变更清单

### 2.1 底层架构底座（先于站方改模板搭建完备基础设施）

1. **单点站点与多域配置中心（`C2`）**
   - 新增 [`ThbWikiSiteConfig.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/network/ThbWikiSiteConfig.kt)：统一收口 `PRIMARY_HOST`、`SITE_BASE`、`API_BASE`、`INDEX_URL`、`USER_AGENT`、`REFERER`、`UPLOAD_BASE`/`STATIC_BASE`/`AVATAR_BASE`、`SUPPORTED_WIKI_HOSTS`、`WIKI_URL_REGEX` 以及 URL 归一化/站内链接提取工具。
   - 改造 [`app/build.gradle.kts`](file:///D:/Antigravity/project/THBWiki-Android/app/build.gradle.kts) 与 [`AndroidManifest.xml`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/AndroidManifest.xml)：默认主域保持 `thwiki.cc`（不影响现网发版与 `applicationId = "cc.thbwiki.reader"`），可通过 `-PwikiPrimaryHost=test.thwiki.cc` 一键切换至测试站或未来新主域。
   - 全仓消费点统一接入 `ThbWikiSiteConfig`：`ThbWikiApp.kt`、`ThbWikiApiClient.kt`、`NetworkErrorFormatter.kt`、`UpdateNoticeService.kt`、`ThbWikiLinkRouter.kt`、`InlineAudioPlayer.kt`、`ThbAudioPlaybackService.kt`、`ArticleScreen.kt`、`HomeScreen.kt`、`Theme.kt`、`WikiHtmlParser.kt`、`MediaEmbedParser.kt`、`DataTableParser.kt`。

2. **统一语义契约常量与工具层（`C22 底座`）**
   - 新增 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt)：集中声明站方 Batch 1–6 全套 `template-*` 类名与 `data-thb-*` 属性契约，提供 `blockType()`、`variant()`、`slot()`、`findSlot()`、`isIgnored()`、`isLayoutUnwrap()`、`isMobileDuplicate()`、`isExcludedFromNavbox()` 等无副作用判定原语。
   - **11 大核心解析器全部升级为“Pass 1 契约优先 → Pass 2 启发式兜底”双通道**：
     - [`QuoteTemplateParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/quote/QuoteTemplateParser.kt)（含 `QuoteTableHandler`）：Pass 1 认 `.template-quote` / `.template-tquote` / `.template-rquote` / `.template-cquote2` / `.template-oquote` / `[data-thb-block="quote"]` + `.template-quote-body` / `.template-quote-cite` / `.template-quote-decor` / `.template-quote-hidden` / `.template-quote-shown`。
     - [`PagePagerTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/pager/PagePagerTableHandler.kt)：Pass 1 认 `.template-subpage-nav` / `[data-thb-block="pager"]` + 槽位类 `.template-subpage-nav-prev` / `-center` / `-next`。
     - [`StoreLinksTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/store/StoreLinksTableHandler.kt)：Pass 1 认 `.template-store-links` / `[data-thb-block="kv-card"][data-thb-variant="store-links"]` + `label`/`value` 槽位。
     - [`BoothListTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/booth/BoothListTableHandler.kt)：Pass 1 认 `.template-booth-list` + `.template-booth-code/-circle/-official/-promo/-note`。
     - [`SystemReqTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/sysreq/SystemReqTableHandler.kt)：Pass 1 认 `.template-sysreq` / `[data-thb-block="kv-card"][data-thb-variant="sysreq"]`。
     - [`MediaShowcaseTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/mediacard/MediaShowcaseTableHandler.kt)：Pass 1 认 `.template-spellcard-showcase` + `.template-spellcard-media`/`-desc`，显式排斥 `.template-layout-split`/`.template-manual-spec`，同时兼容 MW 1.47 `<figure>`/`<figcaption>`。
     - [`InfoboxTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/infobox/InfoboxTableHandler.kt)：Pass 1 认 `.template-infobox`/`.template-book-infobox`，显式排斥 `.template-layout-split`/`.template-manual-spec`/`.template-book-toc`，并跳过 `.template-mobile-duplicate`/`.cover-artwork-mobile`/`.bonus-image-mobile`。
     - [`CollapsibleParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/collapsible/CollapsibleParser.kt)：Pass 1 认 `.template-collapsible`/`.template-hide` + `.template-collapsible-title`/`.template-hide-title`/`.template-hide-content`。
     - [`NoticeBannerParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/notice/NoticeBannerParser.kt)：Pass 1 认 `.template-notice`/`.template-info`/`.template-fmbox`/`.template-page-header`/`.template-spoiler` + `data-thb-page-type` + `.template-notice-text`。
     - [`MediaEmbedParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/media/MediaEmbedParser.kt)：Pass 1 认 `.template-embed` / `[data-thb-platform][data-thb-id]`（覆盖 YouTube/Bilibili/Niconico/SoundCloud/NetEase/Vimeo/THVideo/BandLab/Steam）及 `.template-audio` + `.template-audio-title`。
     - [`HomePortalParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/portal/HomePortalParser.kt)：Pass 1 认 `.template-home-hot-news` / `.template-home-official-updates`，Pass 2 兼容 MW 1.47 `.mw-heading` 包裹标题。

3. **统一容器级解析注册表（`C24 底座`）**
   - 新增 [`BlockTemplateRegistry.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/BlockTemplateRegistry.kt)：与 `TemplateParserRegistry` 对称，引入 `BlockTemplateHandler`、`BlockDispatchContext`、`BlockDispatchOutcome`（`Pass` / `Ignore` / `UnwrapChildren` / `HandledInPlace` / `Handled`），注册 **26 个优先级有序的容器/元素处理器**。
   - 重构 [`WikiHtmlParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/WikiHtmlParser.kt)：将原先平铺在 `parseElementsInto` 中 25+ 个模板硬编码分支全部抽离至 `BlockTemplateRegistry`，`parseElementsInto` 只保留注册表分发 + 标准 HTML 结构标签，并在 `Ignore` 分支上隔离 DOM 锚点防泄漏；`parseTableOrLayout` 原生支持 `.template-layout-split` 拆包与 `.template-manual-spec` 保护。
   - 预置 `NavboxBlockHandler` 过滤条件：自动排除 `table#filter`、`.template-neta-filter`、`.template-list-filter`，避免筛选器误入底部导航栏。

---

### 2.2 P0 全量根治清单（C1–C7）

| 编号 | 核心改动 | 涉及关键文件 |
| :---: | :--- | :--- |
| **C1** | 在已有整页 `action=parse` + 本地按章切分基础上，补齐 `MediaWikiApiException` 与 **`fetchFullPageParseSectionFallback`**（遇 `internal_api_error_*` 自动拉取 wikitext 目录并发按节恢复，并对崩溃章节下钻到直接子节、仅对单一崩溃子节输出降级提示，兜底 `test.thwiki.cc` 的 `SRF 6.0.2` 崩溃） | `ThbWikiApiClient.kt`、`NetworkErrorFormatter.kt` |
| **C2** | 将 `THBWiki-Android-TestDomain` 的 MW 1.47 + SMW 7.4 + TabberNeue 4.1 加固全部合流回主仓：`ThbWikiSiteConfig`、`action=smwbrowse&browse=subject` 优先（回退 `browsebysubject`）、`.mw-heading` 标题包裹、`<span typeof="mw:File">` 独立图片、`<figure>/<figcaption>`、TabberNeue 4.1 `.tabber__header` 标签提取、无方括号 `sup.reference` | `ThbWikiSiteConfig.kt`、`ThbWikiApiClient.kt`、`WikiHtmlParser.kt`、`TabberParser.kt`、`HomePortalParser.kt`、`MediaShowcaseTableHandler.kt`、`MultiImageParser.kt`、`MediaEmbedParser.kt`、`OmikujiParser.kt`、`DataTableParser.kt`、`TestDomainCompatibilityTest.kt` |
| **C3** | 在 `WikiHtmlParser.parseInlineNodes` 特判 `span.thcsearchlinks` 与 `.template-search-link`，按 `a.text` → `data-thb-label` → `aria-label` → `a[title]` → `[title]` → `"流通检索"` 顺序恢复空文本外部检索链接（渲染为 `🔍 ...`），找回 25,283 页消失的“东方同人音乐流通检索”入口 | `WikiHtmlParser.kt` |
| **C4** | 将 `<pre>` 改为原生 `WikiBlock.CodeBlock`；新增 `DefinitionListItem` + `WikiBlock.DefinitionList` 与 [`DefinitionListRenderer.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/ui/components/templates/DefinitionListRenderer.kt)，将 `<dl><dt><dd>` 从 `WikiBlock.Quote` 彻底解绑（支持嵌套块与 `<dl id="...">` 锚点，并同步接入 `WikiBlockRenderer` 与 `ArticleScreen` 页内搜索索引） | `WikiModels.kt`、`WikiHtmlParser.kt`、`DefinitionListRenderer.kt`、`WikiBlockRenderer.kt`、`ArticleScreen.kt` |
| **C5** | ① `WikiHtmlParser.parseInlineNodes` 补齐 `tag == "span" && node.hasClass("inside")` 与 `.template-heimu` 修复 `模板:黑幕` 漏匹配；② `NoticeBannerParser` 补齐 `.common-box`（`模板:Info` / `扫图模板`）、`.fmbox` 及全部 `.template-notice`/`.template-info`/`.template-fmbox`；③ 识别 `模板:限制头部` 的 `danger` 类/文案，并在 `NoticeBannerRenderer` 中以 Material 3 `errorContainer`/`error` 高警示样式渲染 | `WikiHtmlParser.kt`、`NoticeBannerParser.kt`、`NoticeBannerRenderer.kt` |
| **C6** | ① `MediaEmbedParser` 扩展 Niconico 正则同时支持 `embed.nicovideo.jp/watch/` 与 `Widget:nico` 的 `ext.nicovideo.jp/thumb/`；② 新增 `Widget:thvideo`（`.thvideo-video-container`，读 `data-vid`/`data-page`/`data-title` 与 `a.thvideo-title[href]`）；③ `BlockTemplateRegistry.MediaEmbedBlockHandler` 统一截获表格/容器形态嵌入卡并合并相邻 `VideoCard`；④ `VideoCardRenderer` 将 `BandLab` 纳入纯音频卡片分支 | `MediaEmbedParser.kt`、`BlockTemplateRegistry.kt`、`VideoCardRenderer.kt` |
| **C7** | 扩展 `WikiBlock.PagePager` 新增 `PagerLink` 与 `prevLinks` / `nextLinks`（通过 `resolvedPrevLinks`/`resolvedNextLinks` 保持 100% 向后兼容）；`PagePagerTableHandler` 提取格子内全部去重链接；`PagePagerRenderer` 在多分支时以纵向可点击列表展示全部支线（修复 `东方永夜抄/Stage 5` 丢失 `Stage 4B` / `Stage 6B`）；同步更新 `ArticleScreen` 搜索索引 | `WikiModels.kt`、`PagePagerTableHandler.kt`、`PagePagerRenderer.kt`、`ArticleScreen.kt` |

---

## 三、构建与验证状态（必读环境提示）

### 3.1 Windows 中文用户名 Gradle 构建注意
本机 Windows 用户目录包含中文字符，直接运行 `gradlew testDebugUnitTest` 会触发 Gradle Worker `ClassNotFoundException: GradleWorkerMain`。**务必通过 ASCII 路径设置 `GRADLE_USER_HOME`** 后再执行测试：

```powershell
$env:GRADLE_USER_HOME = 'D:\Antigravity\project\AstroLib-Android\.gradle-ascii-cache'
Set-Location D:\Antigravity\project\THBWiki-Android
.\gradlew.bat testDebugUnitTest --no-daemon --console=plain
```

如需构建指向测试站的包或单测：
```powershell
.\gradlew.bat testDebugUnitTest -PwikiPrimaryHost=test.thwiki.cc --no-daemon --console=plain
```

### 3.2 Phase 1 最终单测结果（57/57 全绿，0 失败，0 跳过）
- `cc.thbwiki.reader.data.model.SmwQuerySpecTest`: **4 passed**
- `cc.thbwiki.reader.data.network.TestDomainCompatibilityTest`: **6 passed**（新增）
- `cc.thbwiki.reader.data.network.UpdateNoticeServiceTest`: **5 passed**
- `cc.thbwiki.reader.data.parser.Phase1ArchitectureAndP0Test`: **7 passed**（新增）
- `cc.thbwiki.reader.data.parser.TemplateRegistryTest`: **28 passed**（已同步更新 `<dl>` 断言）
- `cc.thbwiki.reader.WikiParsersTest`: **7 passed**

> 注：仓库在 Phase 1 开始前已有 16 个未提交的整页解析工作区改动（v1.7.4.1 → v1.7.4.10），Phase 1 直接在该工作区基础上完成全部架构合并与 P0 根治，未擅自做 git commit，方便你按需 review 后统一提交。

---

## 四、Phase 2（二期）无缝接棒指南（C8–C14）

接手 Phase 2 时，**直接复用 Phase 1 建好的 `TemplateContract`、`TemplateParserRegistry`、`BlockTemplateRegistry`**，按以下顺序推进（共 7 项，全部零站方依赖）：

1. **C8 · `AlbumTracklistTableHandler`（25,000+ 张专辑 + 视频节目列表）**
   - **挂载点**：新增 `data/parser/templates/tracklist/AlbumTracklistTableHandler.kt` 并注册到 `TemplateParserRegistry`（优先级建议 `92`，高于 `StoreLinks`/`Infobox`）。
   - **匹配规则**：Pass 1 `table.hasClass(TemplateContract.CLASS_TRACKLIST)` / `table.hasClass("template-video-program-list")`；Pass 2 `table.hasClass("musicTable")`。
   - **提取字段**：曲号、曲名（`td.title`）、时长（`td.time`）、人员标签/值（`.label`/`.text`）、原曲备注（`.ogmusic`）、非东方来源（`.source`）。
   - **渲染**：新增 `WikiBlock.AlbumTracklist` + `ui/components/templates/AlbumTracklistRenderer.kt`，同步接入 `WikiBlockRenderer.kt` 与 `ArticleScreen.kt` 的 `extractBlockSearchText`。

2. **C9 · 表格行级 `mw-customtoggle-*` / `mw-customcollapsible-*` 折叠（19,500+ 页）**
   - **挂载点**：`DataTableParser.kt` + `WikiModels.kt`（可在 `WikiBlock.DataTable` 增加行级分组/折叠元数据 `rowGroups` 或 `collapsibleRowRanges`，避免破坏现有二维网格排序）+ `DataTableRenderer.kt`。
   - **典型样本**：`模板:引用曲目信息/模板`（`<th class="mw-customtoggle-othervers-N">` 控制 `<tr class="mw-collapsible mw-collapsed" id="mw-customcollapsible-othervers-N">`）与 `展会单届` 场内/LIVE 折叠行。

3. **C10 · `TableCell` 语义色标（1,310+ 页）**
   - **挂载点**：`WikiModels.kt`（`TableCell` 新增 `val semanticTone: String? = null`，取值 `"danger"` / `"success"` / `"info"` / `"warning"` / `"neutral"`）→ `DataTableParser.parseTableCell` 解析 `td.bg-color-*`、`.table-yes`/`.table-no`/`.table-yes2`、`data-thb-media`、`.template-cell-yes/-no` → `DataTableRenderer.kt` 用 Material 3 tonal 容器色（兼容深色模式）渲染单元格底色/胶囊。

4. **C11 · `SourceCitationParser` 区分 `Fact` / `NoFact` / `二设代表作品`（521 页）**
   - **挂载点**：`WikiModels.kt`（`WikiInlineSpan.SourceBadge` & `SourceScope` 增加 `tone` / `kind` 枚举：`VERIFIED` / `DUBIOUS` / `FANWORK`）→ `SourceCitationParser.kt` & `WikiHtmlParser.kt`（Pass 1 优先认 `.template-fact` / `.template-nofact` / `.template-fanwork-ref`；Pass 2 区分 `bg-color-warning-30` vs `bg-color-info-10` 及文案 `"需要来源"`/`"二设"`）→ `ExpressiveComponents.kt` 差异化徽章配色。

5. **C12 · `parseThumb()` 多图纵列图修复 + 重复特典图过滤（291+ 页）**
   - **挂载点**：
     - `MediaEmbedParser.parseThumb`：检测 `el.select("img")`（跳过微小装饰图标）数量 `>= 2`（如 `模板:循环纵列图像` 的 `<div class="thumb infobox noclear">` 或 `.template-vertical-gallery`）时返回 `WikiBlock.Gallery` 而非截断为单张 `ImageFigure`。
     - `DataTableParser.kt`：当表内同时存在 `.bonus-image` 与 `.bonus-image-mobile`（或存在 `.template-mobile-duplicate`）时过滤重复移动端单元格/行。

6. **C13 · `HomePortalParser` 首页 `.swiper-slide` 轮播 Banner**
   - **挂载点**：`WikiModels.kt`（新增 `HomeBannerSlide` 及 `HomePortalData.banners`）→ `HomePortalParser.kt` 解析 `.swiper-slide` 的 `data-src`/`data-url`/`data-start`/`data-end`（按当前日期过滤有效期，注意兼容空日期与多种时间格式）→ `HomeScreen.kt` 接入轮播展示。

7. **C14 · `DialogueCardParser` 高级气泡与情绪槽位（672 页）**
   - **挂载点**：`WikiModels.kt`（`WikiBlock.DialogueTurn` 新增 `tag: String = ""`、`avatarReversed: Boolean = false`、`bubbleStyle: String = "normal"` 对应 `sharp` / `cloud` / `cloudgray`）→ `DialogueCardParser.kt` 读取 `.dialogue-tag`、`.dialogue-avatar.reverse`、`.dialogue-content.bb-sharp/.bb-cloud/.bb-cloudgray` → `DialogueCardRenderer.kt` 呈现对应气泡样式、状态标签与头像水平镜像。

---

## 五、接手时的架构防坑约定

1. **所有新增/修改的解析器必须遵守双通道原则**：所有 `template-*` 类名与 `data-thb-*` 属性均应先注册到 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt)，解析器内按 **Pass 1（契约）→ Pass 2（启发式）** 顺序判定。
2. **新增 `WikiBlock` 子类时必须同步更新 3 处**：`WikiModels.kt`、`WikiBlockRenderer.kt`、`ArticleScreen.kt`（`extractBlockSearchText`）。
3. **禁止在 `WikiHtmlParser.parseElementsInto` 中继续堆砌模板 `when` 分支**：所有新增容器级模板一律作为 `BlockTemplateHandler` 注册进 [`BlockTemplateRegistry.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/BlockTemplateRegistry.kt)，表格级模板注册进 `TemplateParserRegistry`。
4. **每完成一期务必补齐回归单测并新增对应交接文档**（如 `docs/handoff/PHASE_2_P1_CORE_EXPERIENCE_HANDOFF.md`）。
