# THBWiki-Android 底层架构升级与模板适配 —— 二期完成交接文档（Phase 2 Handoff）

> **目标仓库**：`D:\Antigravity\project\THBWiki-Android`（主仓，默认主域 `thwiki.cc`，支持单点切换 `test.thwiki.cc`）
> **规划依据**：[thbwiki_master_action_plan.md](file:///c:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/thbwiki_master_action_plan.md)（第二部分 C1–C26 客户端演进清单）
> **承接上期**：[PHASE_1_FOUNDATION_AND_P0_HANDOFF.md](file:///D:/Antigravity/project/THBWiki-Android/docs/handoff/PHASE_1_FOUNDATION_AND_P0_HANDOFF.md)
> **完成时间**：2026-12-23
> **当前阶段**：**Phase 2（二期，P1 核心阅读体验 C8–C14）已全部完成并通过全量单测（64/64 全绿）**，可无缝移交进入 Phase 3。

---

## 一、全周期四期推进总图（C1–C26 状态矩阵）

| 分期 | 目标定位 | 包含任务编号 | 站方依赖 | 当前状态 |
| :--- | :--- | :--- | :---: | :---: |
| **Phase 1（一期）** | **底层架构底座重构 + 双站兼容合流 + P0 严重缺陷全量根治** | `C1`、`C2`、`C3`、`C4`、`C5`、`C6`、`C7` + `C24 底座` + `C22 底座` | 无（独立自驱） | **已完成 ✅** |
| **Phase 2（二期）** | **P1 高频核心页面阅读体验飞跃（覆盖 90,000+ 页）** | `C8`、`C9`、`C10`、`C11`、`C12`、`C13`、`C14` | 无（独立自驱） | **已完成 ✅** |
| **Phase 3（三期）** | **P2 中长尾组件补齐、行内细节打磨、边界合规保护与双站 Golden 回归套件** | `C15`、`C16`、`C17`、`C18`、`C19`、`C25` | 无（独立自驱） | **待开始（下一期）** |
| **Phase 4（四期）** | **站方 Batch 3/5 契约直连、历史分节残骸退役与 UI 原语收敛** | `C20`、`C21`、`C22` 全量验收、`C23`、`C24` UI 原语收敛、`C26` | 需等站方 Batch 3/5 与新站切流 | 待站方联动 |

---

## 二、Phase 2 已完成内容清单（C8–C14）

所有新增与改造解析器均严格遵循 Phase 1 确立的**双通道契约优先原则（Pass 1 `template-*` / `data-thb-*` → Pass 2 现网 DOM 启发式兜底）**，并在 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt) 中统一登记新增契约常量（`CLASS_FACT_SCOPE`、`CLASS_NOFACT_SCOPE`、`CLASS_FANWORK_REF_SCOPE`、`CLASS_VIDEO_PROGRAM_LIST`、`CLASS_CHARACTER_APPEARANCES`、`CLASS_GROUP_CELL`、`CLASS_CELL_YES`、`CLASS_CELL_NO`、`CLASS_VERTICAL_GALLERY`、`CLASS_STORE_BONUS`）。

| 编号 | 核心改动 | 覆盖影响 | 涉及关键文件 |
| :---: | :--- | :---: | :--- |
| **C8** | **专辑曲目列表 & 视频节目列表原生组件**：新增 `AlbumTrackField`、`AlbumTrackItem`、`WikiBlock.AlbumTracklist`；新增 [`AlbumTracklistTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/tracklist/AlbumTracklistTableHandler.kt)（优先级 `92`，注册至 `TemplateParserRegistry`），Pass 1 识别 `.template-tracklist` / `.template-video-program-list` / `data-thb-block="tracklist"`，Pass 2 识别 `table.musicTable`；完整解析曲号（含 `data-thb-track-no`）、曲目类型色标（`infoRD`/`infoYD`/`infoRL`/`infoYL`/`infoO`/`infoP`/`infoG`）、富文本曲名、`td.time` 时长、`td.label`/`td.text` 人员与外部流通检索链接（`.thcsearchlinks`）、`.ogmusic` 原曲备注与 `.source` 来源芯片；新增 Material 3 Expressive 卡片组件 [`AlbumTracklistRenderer.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/ui/components/templates/AlbumTracklistRenderer.kt)，并同步接入 `WikiBlockRenderer` 与 `ArticleScreen` 页内全文检索 | **25,000+ 张专辑 & 视频节目页** | `WikiModels.kt`、`TemplateContract.kt`、`AlbumTracklistTableHandler.kt`、`TemplateParseContext.kt`、`AlbumTracklistRenderer.kt`、`WikiBlockRenderer.kt`、`ArticleScreen.kt` |
| **C9** | **表格行级折叠（`mw-customtoggle-*` / `mw-customcollapsible-*`）**：在 `WikiBlock.DataTable` 新增 `TableRowMeta` 与 `rowMetas`；① `WikiHtmlParser` 的 `style="display:none"` 清洗白名单放行 `.mw-collapsible`/`.mw-collapsed`/`tr[id^=mw-customcollapsible-]`，避免预隐藏行在进入解析前被误删；② `CollapsibleParser.parseTable` 保护含行级折叠的表格，不再被当成单列隐藏框压平；③ `DataTableParser` 精确提取切换行 `toggleTargetId` 与受控分组 `collapsibleGroupId`/`initiallyCollapsed`；④ `DataTableRenderer` 渲染可点击展开/收起切换行（带箭头与隐藏行数胶囊 `展开 (N)` / `收起`），并按分组状态动态显隐行 | **19,500+ 页**（`引用曲目信息/模板`“其他版本”、`展会单届`场内/LIVE 行等） | `WikiModels.kt`、`WikiHtmlParser.kt`、`CollapsibleParser.kt`、`DataTableParser.kt`、`DataTableRenderer.kt` |
| **C10** | **`TableCell` 语义色标**：① `TableCell` 新增 `semanticTone: String?`（`"danger"` / `"success"` / `"info"` / `"warning"` / `"neutral"`）；② `DataTableParser.parseTableCell` 双通道解析 Pass 1（`data-thb-media="game|book|music|other"`、`.template-cell-yes`/`.template-cell-no`/`.template-group-cell`）与 Pass 2（`bg-color-danger/success/info/warning/neutral-*`、`.table-yes`/`.table-yes2`/`.table-no`），同步支持 `<tr>` 行级兜底；③ `DataTableRenderer` 为语义单元格渲染明暗主题自适应的圆角 tonal 底色；④ **顺手修复隐蔽冲突**：将 `InfoboxTableHandler` 的子串判断 `cls.contains("chara")` 升级为精确 token 匹配并显式排斥 `.template-character-appearances` / `.template-store-bonus`，杜绝登场信息表被误劫持为 Infobox | **1,310+ 页**（`角色登场信息`、`角色列表/蓝色表格`、`Yes`/`No` 状态表等） | `WikiModels.kt`、`DataTableParser.kt`、`DataTableRenderer.kt`、`InfoboxTableHandler.kt` |
| **C11** | **`Fact` / `NoFact` / `二设代表作品` 三态来源区分**：① 为 `WikiInlineSpan.SourceScope` 与 `SourceBadge` 新增 `SourceCitationKind`（`VERIFIED` / `DUBIOUS` / `FANWORK`）；② `WikiHtmlParser` 的 `.noprint` 白名单与行内解析补齐 `CLASS_FACT_SCOPE` / `CLASS_NOFACT_SCOPE` / `CLASS_FANWORK_REF_SCOPE` 及对应徽章类；③ `SourceCitationParser` 双通道分类（**避开 Jsoup `hasClass` 大小写不敏感陷阱**：优先判定 `template-nofact` / `template-fanwork-ref` 与前置范围 `bg-color-warning-*` / `title="可以参考..."` / `[不确定的内容]`，再回落为 `VERIFIED`）；④ `ExpressiveComponents.kt` 的 `WikiRichText` 为三种来源呈现独立明暗配色（官方实锤主色蓝、存疑内容警示琥珀橙、二设代表作第三色）及差异化下划线透明度 | **521 页**（准确区分官方出处、存疑警示与二设参考） | `WikiModels.kt`、`TemplateContract.kt`、`SourceCitationParser.kt`、`WikiHtmlParser.kt`、`ExpressiveComponents.kt` |
| **C12** | **多图纵列图修复 + 店铺特典重复图过滤**：① `MediaEmbedParser.parseThumb` 在保留 `.overflowbugx`/`.overflowbugy` 全景/长图检测基础上，支持 `模板:循环纵列图像`（多组 `.thumbimage` + 紧邻 `.thumbcaption`）与 `.template-vertical-gallery`，自动提取全部图片与对应图注并返回 `WikiBlock.Gallery`（修复旧 `selectFirst("img")` 静默丢失第 2~N 张图的 Bug）；`BlockTemplateRegistry.ThumbFigureBlockHandler` 同步放行 `.template-vertical-gallery`；② `DataTableParser` 检测 `.bonus-image` / `.cover-artwork` 桌面图并过滤同表内的 `.bonus-image-mobile` / `.cover-artwork-mobile` / `.template-mobile-duplicate` 行与单元格，同时通过 `consumeSkippedRowSpanStep()` 递减活跃 `rowspan`，避免多店铺连续排列时后续店铺错列 | **291+ 高含图页面**（纵列插图不再丢失、店铺特典不再双份重复且跨行对齐不乱） | `MediaEmbedParser.kt`、`BlockTemplateRegistry.kt`、`DataTableParser.kt` |
| **C13** | **首页 `.swiper-slide` 轮播 Banner**：① `WikiModels.kt` 新增 `HomeBannerSlide` 及 `HomePortalData.banners`；② `HomePortalParser` 解析 `.swiper-slide` 的懒加载图 `data-src`（跳过 `data:image/*` 占位图）、`data-url` / `a[href]`（自动区分站内词条与外部专题 URL，支持完整 URL、根相对路径及裸词条名），并按 `data-start` / `data-end` / `data-repeat`（含年度循环与跨年区间）做本地日期窗口过滤（纯整数 `YYYYMMDD`，无 API 26 `java.time` 兼容风险）；`WikiHtmlParser.parseHomePortalSync` 同步提供可测试日期重载；③ `HomeScreen.kt` 在 `ImmersiveHomeHero` 下方新增 `HomeEventBannerCard` 横向轮播条，点击站内词条直达阅读页，点击外链拉起浏览器 | 首页核心首屏活动展示 | `WikiModels.kt`、`HomePortalParser.kt`、`WikiHtmlParser.kt`、`HomeScreen.kt` |
| **C14** | **对话卡片高级气泡与情绪槽位**：① `WikiModels.kt` 新增 `DialogueBubbleStyle`（`NORMAL` / `SHARP` / `CLOUD` / `CLOUD_GRAY`），并在 `WikiBlock.DialogueTurn` 扩展 `tag`、`avatarReversed`、`bubbleStyle`；② `DialogueCardParser` 提取 `.dialogue-tag`、`.dialogue-avatar.reverse` 与 `.dialogue-content` 的 `bb-sharp` / `bb-cloud` / `bb-cloudgray` 类；③ `DialogueCardRenderer` 在说话人旁展示情绪标签胶囊、为镜像头像施加水平翻转 `graphicsLayer { scaleX = -1f }`、并按气泡类型呈现尖锐警示框（`SHARP`）、内心独白思考云与气泡圆点（`CLOUD`）、灰色淡出回忆云（`CLOUD_GRAY`）；④ `ArticleScreen` 搜索索引同步纳入 `DialogueTurn.tag` | **672 页**（官方与同人游戏对话情绪与气泡形态完整还原） | `WikiModels.kt`、`DialogueCardParser.kt`、`DialogueCardRenderer.kt`、`ArticleScreen.kt` |

---

## 三、构建与验证结果

### 3.1 验证命令（Windows ASCII 缓存路径）
```powershell
$env:GRADLE_USER_HOME = 'D:\Antigravity\project\AstroLib-Android\.gradle-ascii-cache'
Set-Location D:\Antigravity\project\THBWiki-Android
.\gradlew.bat testDebugUnitTest --no-daemon --console=plain
```

### 3.2 Phase 2 最终单测结果（64/64 全绿，0 失败，0 错误，0 跳过；本期改动文件 0 编译告警）
- `cc.thbwiki.reader.data.model.SmwQuerySpecTest`: **4 passed**
- `cc.thbwiki.reader.data.network.TestDomainCompatibilityTest`: **6 passed**
- `cc.thbwiki.reader.data.network.UpdateNoticeServiceTest`: **5 passed**
- `cc.thbwiki.reader.data.parser.Phase1ArchitectureAndP0Test`: **7 passed**
- `cc.thbwiki.reader.data.parser.Phase2CoreExperienceTest`: **7 passed**（本期新增，覆盖 C8–C14 全部核心路径与边界回归）
- `cc.thbwiki.reader.data.parser.TemplateRegistryTest`: **28 passed**
- `cc.thbwiki.reader.WikiParsersTest`: **7 passed**

### 3.3 本期测试捕获并根治的两个关键隐蔽问题（防复发备忘）
1. **Jsoup `Element.hasClass()` 大小写不敏感陷阱**：THBWiki 现网 `模板:Fact` / `NoFact` / `二设代表作品` 共用 `class="Template-Fact"`，在 Jsoup 中 `hasClass("template-fact")` 会将其命中。后续凡涉及与旧驼峰类名同拼写的契约类（如 `Template-Fact` vs `template-fact`），必须先判定更具体的否定/特化类或 Pass 2 信号，或改用大小写敏感的 `classNames().contains(...)`。
2. **`InfoboxTableHandler` 子串误伤**：旧版 `cls.contains("chara")` 会误伤 `template-character-appearances` 等包含 `chara` 子串的普通数据表。现已收紧为精确 token/前缀匹配，并在 `InfoboxTableHandler` 头部显式排除非 Infobox 契约类。

---

## 四、Phase 3（三期）无缝接棒指南（C15–C19、C25）

Phase 3 同样**完全零站方依赖**，共 6 项任务，建议按以下顺序推进：

1. **C15 · `.hide-header` 隐含标题与 `.toclimit-N` 目录深度截断（328 页）**
   - **挂载点**：`WikiHtmlParser.kt`（在 `parseElementsInto` 与 `splitBlocksIntoSections` 中识别 `.hide-header` / `.template-hidden-heading` 包裹的标题：保留其 DOM 锚点以便目录/跳转直达，但不输出可见 `WikiBlock.Heading` 或标记 `hidden = true`；扫描 `.toclimit-2` ~ `.toclimit-6` 提取最大目录深度 `maxTocLevel` 并透传至 `ParsedHtmlResult`）→ `ArticleScreen.kt` TOC 抽屉按 `maxTocLevel` 过滤深层条目。

2. **C16 · `.neta-card` 捏他卡片 + `NavboxParser` 筛选器二次兜底**
   - **挂载点**：新增 `data/parser/templates/neta/NetaCardParser.kt` 并作为 `BlockTemplateHandler` 注册到 `BlockTemplateRegistry.kt`；核查 `NavboxParser.kt` 确保即使独立调用也能跳过 `table#filter` / `.template-neta-filter` / `.template-list-filter`；新增轻量卡片渲染器或复用 `Callout` / `Infobox` 风格组件（践行 C24 原语收敛思想）。

3. **C17 · `WorkCardParser` 兼容 `.detail_work` + `table.skillinfo` + `.rellink` Hatnote（2,600+ 页）**
   - **挂载点**：
     - `WorkCardParser.kt` & `BlockTemplateRegistry.kt`：扩展支持 `.detail_work`（`模板:详细作品信息`）。
     - `DataTableParser` 或新增 `SkillInfoTableHandler`：识别 `table.skillinfo`（`技能信息框架`）呈现招式名、指令键帽、描述与截图。
     - `DisambigHatnoteParser.kt` & `BlockTemplateRegistry.kt`：扩展支持 `.rellink` / `.template-hatnote` / `.template-catmain` 轻量引导条（覆盖 `Rellink` / `Catmain` 2,596 页）。

4. **C18 · 行内与 `.noprint` 细节解析全面完善（26,000+ 页）**
   - **挂载点**：
     - `CssColorParser.kt`：过滤渐变文字上的 `color: transparent`（如 `background-clip: text` 场景），防止在原生 Text 中文字隐形。
     - `WikiHtmlParser.kt`：确认 `.noprint` 白名单放行 `.template-external-box`（救回 `模板:External` 外链框）；行内 `span.anchor[id]` / `[id]` 纳入 `collectElementAnchors` 锚点索引；规范识别 `wikipedia:` / `wikisource:` / `omakezh:` / `omakeja:` Interwiki 链接；识别 `i.touhou98`（旧作表情）、`.template-game-input`（格斗出招）与 `.template-inline-badge` / `.template-status-badge` 小徽章。

5. **C19 · `Widget:取用限制`（R18 门禁）与纯 JS 交互组件优雅引导**
   - **挂载点**：`BlockTemplateRegistry.kt` 新增处理器识别 `#comfirm-access` / `.template-age-gate`（输出带明确“确认/在浏览器查看”引导的 `Callout` 或轻量合规卡片）与 `.app-calendar` / `[data-thb-fallback="web-interactive"]`（输出“打开网页版交互组件”引导卡，不再输出空块或残缺表格）。

6. **C25 · 双站 Golden HTML 回归测试集**
   - **挂载点**：在 `app/src/test/resources/golden/` 或 `Phase3AndGoldenRegressionTest.kt` 中固化 `thwiki.cc`（MW 1.39）与 `test.thwiki.cc`（MW 1.47）典型词条结构快照（`八云紫`、`Scarlet Inferno`、`竹取飞翔`、`东方香霖堂/第1话`、`东方永夜抄/Stage 5`、`东方萃梦想/雾雨魔理沙`、`首页`、`模板:Tquote/doc`），覆盖 Phase 1–3 全部关键模板回归防线。

---

## 五、交接防坑约定（延续有效）

1. 所有新契约类/属性必须先登记到 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt)，并遵守 **Pass 1 契约优先 → Pass 2 启发式兜底**。
2. 所有新增容器级模板一律注册到 [`BlockTemplateRegistry.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/BlockTemplateRegistry.kt)，表格级模板注册到 [`TemplateParseContext.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateParseContext.kt) 的 `TemplateParserRegistry`。
3. 如新增 `WikiBlock` 子类，必须同步覆盖 3 处：`WikiModels.kt`、`WikiBlockRenderer.kt`、`ArticleScreen.kt`（`extractBlockSearchText`）；且优先考虑复用已有原语避免模型膨胀。
4. 仓库保持未提交状态供你按需审阅，完成后继续在 `docs/handoff/` 留下 `PHASE_3_P2_AND_GOLDEN_HANDOFF.md`。
