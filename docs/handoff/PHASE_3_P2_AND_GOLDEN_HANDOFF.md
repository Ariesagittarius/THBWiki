# THBWiki-Android 底层架构升级与模板适配 —— 三期完成交接文档（Phase 3 Handoff）

> **目标仓库**：`D:\Antigravity\project\THBWiki-Android`（主仓，默认主域 `thwiki.cc`，支持单点切换 `test.thwiki.cc`）
> **规划依据**：[thbwiki_master_action_plan.md](file:///c:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/thbwiki_master_action_plan.md)（第二部分 C1–C26 客户端演进清单）
> **承接上期**：[PHASE_1_FOUNDATION_AND_P0_HANDOFF.md](file:///D:/Antigravity/project/THBWiki-Android/docs/handoff/PHASE_1_FOUNDATION_AND_P0_HANDOFF.md) · [PHASE_2_P1_CORE_EXPERIENCE_HANDOFF.md](file:///D:/Antigravity/project/THBWiki-Android/docs/handoff/PHASE_2_P1_CORE_EXPERIENCE_HANDOFF.md)
> **完成时间**：2026-12-23
> **当前里程碑**：**Phase 1–3 全部独立自驱任务（`C1–C19` + `C25` + `C22/C24` 架构底座）已 100% 完成，全量单测 70/70 全绿，并已通过 R8 混淆与 `lintVitalRelease` 打出签名版 Release APK！**

---

## 一、全周期四期推进总图（C1–C26 状态矩阵）

| 分期 | 目标定位 | 包含任务编号 | 站方依赖 | 当前状态 |
| :--- | :--- | :--- | :---: | :---: |
| **Phase 1（一期）** | **底层架构底座重构 + 双站兼容合流 + P0 严重缺陷全量根治** | `C1`、`C2`、`C3`、`C4`、`C5`、`C6`、`C7` + `C24 底座` + `C22 底座` | 无（独立自驱） | **已完成 ✅** |
| **Phase 2（二期）** | **P1 高频核心页面阅读体验飞跃（覆盖 90,000+ 页）** | `C8`、`C9`、`C10`、`C11`、`C12`、`C13`、`C14` | 无（独立自驱） | **已完成 ✅** |
| **Phase 3（三期）** | **P2 中长尾组件补齐、行内细节打磨、合规门禁与双站 Golden 回归套件** | `C15`、`C16`、`C17`、`C18`、`C19`、`C25` | 无（独立自驱） | **已完成 ✅（已出 Release 包）** |
| **Phase 4（四期）** | **站方 Batch 3/5 契约直连、历史分节残骸退役与 UI 原语收敛** | `C20`、`C21`、`C22` 全量验收、`C23`、`C24` UI 原语收敛、`C26` | 需等站方 Batch 3/5 与新站切流 | **待站方联动** |

---

## 二、Phase 3 已完成内容清单（C15–C19、C25）

本期新增的所有语义契约常量均已登记至 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt)（`CLASS_NETA_CARD`、`CLASS_WORK_CARD`、`CLASS_SKILL_INFO`、`CLASS_GAME_INPUT`、`CLASS_INLINE_BADGE`、`CLASS_STATUS_BADGE`、`CLASS_WIDGET`、`CLASS_WIDGET_CALENDAR`、`CLASS_IMAGE_SOURCE`、`CLASS_CITATION`、`CLASS_VOICE_CREDIT`、`CLASS_APPEARANCE_MINOR`），并继续严格践行 **C24 原语收敛**——本期零新增 `WikiBlock` 子类，全部复用现有成熟 Compose 卡片原语。

| 编号 | 核心改动 | 覆盖影响 | 涉及关键文件 |
| :---: | :--- | :---: | :--- |
| **C15** | **`.hide-header` 隐含标题抑制 + `.toclimit-N` 目录深度截断**：① `BlockTemplateRegistry` 新增 `BlockDispatchOutcome.CollectAnchorsOnly` 与 `HiddenHeadingBlockHandler`（优先级 `198`，识别 `.hide-header` / `.template-hidden-heading` / `data-thb-block="hidden-heading"`），在正文流中隐藏伪标题块的同时将其所有 DOM ID 与标题文本锚点压入 `pendingAnchors`，确保目录与页内跳转直达下一内容块（同时补齐文末残留 `pendingAnchors` 挂载到末块，防止尾部锚点丢失）；② `WikiHtmlParser.parseSync` 在清除 `#toc`/`.toc` 前扫描 `.toclimit-1..6`，新增 `ParsedHtmlResult.tocMaxLevel` 与 `LoadedArticle.tocMaxLevel`，按 `htmlLevel <= tocMaxLevel` 过滤 TOC 抽屉条目，同时完整保留深层标题的 `anchorTargets` | **328 页**（103 页隐含标题 + 225 页超长词条 TOC 深度截断） | `WikiModels.kt`、`BlockTemplateRegistry.kt`、`WikiHtmlParser.kt`、`WikiRepository.kt` |
| **C16** | **`.neta-card` 捏他卡片 + `NavboxParser` 筛选器纵深防御**：① 新增 [`NetaCardParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/neta/NetaCardParser.kt) 并作为 `NetaCardBlockHandler`（优先级 `162`）注册进 `BlockTemplateRegistry`，解析 `.neta-title`、`.neta-warning`（内部转 `warning` 警示 `Callout`）、`.neta-content`（完整保留富文本/列表/图片）与 `.neta-footer`，收敛映射到默认展开的 `WikiBlock.Collapsible` 卡片（兼顾长页独立折叠、全文搜索与零模型膨胀）；② 在 [`NavboxParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/navbox/NavboxParser.kt) 入口加装 `TemplateContract.isExcludedFromNavbox(navEl)` 二次防线，确保即使独立调用也绝不吞入 `table#filter` / `.template-neta-filter` / `.template-list-filter` | 捏他大专题页与角色筛选大表 | `NetaCardParser.kt`、`BlockTemplateRegistry.kt`、`NavboxParser.kt` |
| **C17** | **`.detail_work` 详细作品卡 + `table.skillinfo` 技能卡 + `.rellink` / `.template-catmain` 轻量引导条**：① 升级 [`WorkCardParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/workcard/WorkCardParser.kt) 与 `WorkCardBlockHandler` 兼容 `.detail_work`（`.detail_work-header`/`-title`/`-cover`/`-props`/`-desc`/`-body`/`-footer`）与 `.template-work-card`；② 新增 [`SkillInfoTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/skill/SkillInfoTableHandler.kt)（优先级 `82`，注册至 `TemplateParserRegistry`），将单招式 2 栏卡片转为竖向无横滑 `WikiBlock.Infobox`（保留截图与 `kbd` 出招键帽），同时精确放行 3 栏多招式网格表（如 `八云紫` 东方凭依华 `table.skillinfo`）继续走 `DataTableParser` 完整二维网格；③ 扩展 `WikiBlock.DisambigHatnote` 增加 `badgeLabel`（默认 `"消歧义导向"`），升级 [`DisambigHatnoteParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/disambiguation/DisambigHatnoteParser.kt) 与 [`DisambigHatnoteRenderer.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/ui/components/templates/DisambigHatnoteRenderer.kt) 全面支持 `.rellink` / `.hatnote` / `.template-hatnote`（`"延伸参见"`）与 `.template-catmain`（`"主条目"`） | **2,600+ 页**（含 `Rellink`/`Catmain` 2,596 页 + 格斗作招式表 + 详细作品卡） | `WikiModels.kt`、`WorkCardParser.kt`、`SkillInfoTableHandler.kt`、`TemplateParseContext.kt`、`DisambigHatnoteParser.kt`、`DisambigHatnoteRenderer.kt`、`BlockTemplateRegistry.kt` |
| **C18** | **行内与 `.noprint` 细节全面打磨**：① [`CssColorParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/style/CssColorParser.kt) 过滤 `color: transparent`、`rgba(..., 0)` 与 `#RRGGBB00`，防止 CSS 渐变文字在原生 Compose 中变隐形；② `WikiHtmlParser` 的 `.noprint` 清洗白名单补放 `.external-box` 与含外链的 `.plainlinks`（救回 `模板:External` 外链框）；③ 强化行内/独立 `.anchor[id]` 及文末残留锚点注册进 `anchorTargets`；④ 修复协议相对 Interwiki 外链（如 `//zh.wikipedia.org/wiki/...`）转 `https://` 可点击外链，并规范识别 `omakezh:` / `omakeja:` 前缀映射到站内 NS 506 `附带文档:`；⑤ 识别 `i.touhou98`（旧作表情/符号）、`.template-game-input`（格斗出招）与无链接的 `.languageicon`/`.template-inline-badge`/`.template-status-badge` 小徽章并呈现为胶囊键帽 | **26,000+ 页**（外链框、参考资料、渐变字、跨维基链接、附带文档、旧作表情与状态徽章） | `CssColorParser.kt`、`WikiHtmlParser.kt`、`TemplateContract.kt` |
| **C19** | **R18 合规取用限制门禁 + 纯 JS 交互组件优雅引导**：在 `BlockTemplateRegistry` 新增 `AgeGateBlockHandler`（优先级 `176`，识别 `#comfirm-access` / `#confirm-access` / `.template-age-gate` / `[data-thb-block="age-gate"]` 及 `data-thb-rating-cond`，转为高醒目度 `danger` `Callout` 警示门禁，不再将遮罩 DOM 泄为普通段落）与 `WebInteractiveFallbackBlockHandler`（优先级 `172`，识别 `.app-calendar` / `.template-widget-calendar` / `[data-thb-fallback="web-interactive"]`，输出“网页交互日历/筛选面板/交互组件”引导卡提示右上角浏览器打开） | R18 合规页 + 首页活动日历 + 纯 JS 动态交互模块 | `BlockTemplateRegistry.kt`、`TemplateContract.kt` |
| **C25** | **双站 Golden HTML 回归测试集**：新增 [`Phase3AndGoldenRegressionTest.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/test/java/cc/thbwiki/reader/data/parser/Phase3AndGoldenRegressionTest.kt)，系统覆盖 `C15–C19` 全部单测，并固化 `thwiki.cc`（MW 1.39）与 `test.thwiki.cc`（MW 1.47）的 **8 大标杆词条 Golden 回归用例**（`八云紫`、`Scarlet Inferno`、`竹取飞翔`、`东方香霖堂/第1话`、`东方永夜抄/Stage 5`、`东方萃梦想/雾雨魔理沙`、`首页`、`模板:Tquote/doc`） | 全站跨版本回归防线 | `Phase3AndGoldenRegressionTest.kt` |

---

## 三、验证结果与 Release APK 交付信息

### 3.1 全量单元测试结果（70/70 全绿，0 失败，0 错误，0 跳过；Phase 1–3 改动文件 0 告警）
- `cc.thbwiki.reader.data.model.SmwQuerySpecTest`: **4 passed**
- `cc.thbwiki.reader.data.network.TestDomainCompatibilityTest`: **6 passed**
- `cc.thbwiki.reader.data.network.UpdateNoticeServiceTest`: **5 passed**
- `cc.thbwiki.reader.data.parser.Phase1ArchitectureAndP0Test`: **7 passed**
- `cc.thbwiki.reader.data.parser.Phase2CoreExperienceTest`: **7 passed**
- `cc.thbwiki.reader.data.parser.Phase3AndGoldenRegressionTest`: **6 passed**（本期新增，含 C15–C19 + C25 八大 Golden 词条）
- `cc.thbwiki.reader.data.parser.TemplateRegistryTest`: **28 passed**
- `cc.thbwiki.reader.WikiParsersTest`: **7 passed**

### 3.2 签名版 Release APK 产物
- **构建命令**：
  ```powershell
  $env:GRADLE_USER_HOME = 'D:\Antigravity\project\AstroLib-Android\.gradle-ascii-cache'
  Set-Location D:\Antigravity\project\THBWiki-Android
  .\gradlew.bat testDebugUnitTest assembleRelease --no-daemon --console=plain
  ```
- **产物路径**：[`app-release.apk`](file:///D:/Antigravity/project/THBWiki-Android/app/build/outputs/apk/release/app-release.apk)
- **文件大小**：`5.66 MB`（`5,931,721` bytes）
- **SHA-256**：`9A99FA516638398B95E81768F22ADDB4B5BF869C09CE147BA60FA271D74DC6FA`
- **构建配置**：`applicationId = cc.thbwiki.reader` · `versionName = 1.7.4.10` (`versionCode = 24`) · `WIKI_PRIMARY_HOST = thwiki.cc` · 已启用 R8 代码/资源压缩（`isMinifyEnabled = true`, `isShrinkResources = true`）· 已通过 `:app:lintVitalRelease` · 已使用仓库内 `thbwiki-release.jks` 完成正式签名。

---

## 四、Phase 4（四期）站方联动收口指南（C20–C24、C26）

截至 Phase 3 结束，**所有不依赖站方改模板的客户端改造已全部完成**。待站方逐步落地语义化 Batch 1–6 并切流 MW 1.47 后，按以下清单推进 Phase 4 收口：

1. **`C20`（等站方 Batch 3）**：在 [`DataTableParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/datatable/DataTableParser.kt) 优先读取 `模板:官方音乐文件` 输出的 `data-thb-audio-url` 直链（常量 `TemplateContract.ATTR_AUDIO_URL` 已在 Phase 1 预置），将本地 MD5 算桶逻辑降级为 Pass 2 兜底。
2. **`C21`（等站方 Batch 5）**：消费 `.template-countdown` + `data-thb-date`（常量 `ATTR_DATE` 已预置）渲染实时倒计时，以及 `.template-ability-card` 渲染虹龙洞/黑市/兽王园卡牌。
3. **`C22` 全量实机验收**：在 `test.thwiki.cc`（可通过 `-PwikiPrimaryHost=test.thwiki.cc` 一键出测试包）对照站方已上线批次，拉取真实页面 HTML 验证 15+ 解析器全部命中 Pass 1 契约路径。
4. **`C23` 历史分节残骸退役**：确认现网与新站整页解析长期稳定、且 `SRF 6.0.2` 崩溃修复后，评估瘦身或下线 `MusicRoomDslParser`、`BilingualDslParser` 与 `TranslationTableParser.parseRawContainer` 中仅服务于历史 `section=N` 断链状态机的代码。
5. **`C24` UI 原语持续收敛**：Phase 3 已示范将 `.neta-card` 收敛至 `Collapsible`、将单招式 `table.skillinfo` 收敛至 `Infobox`、将门禁/交互回退收敛至 `Callout`；Phase 4 可继续评估将同类键值卡（`StoreLinks` / `SystemRequirements` / 未来新卡片）统一抽取共享 Compose 卡片骨架。
6. **`C26` 社区协同**：向 THBWiki 站方报备当前合规 `User-Agent`（`ThbWikiSiteConfig.USER_AGENT`）并提交 `test.thwiki.cc` 上 `SRF 6.0.2` 触发 `internal_api_error_*` 的崩溃复现报告。
