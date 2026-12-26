# THBWiki 模板语义化改动包架构复盘与轻量规范草案

> **复盘性质**：开放性、批判性工程架构审计（仅输出分析与规范方案，不修改 Android 源码，不覆盖现有模板目录）
> **复盘日期**：2026-12-24
> **审视资产**：
> - 风险分层模板包（198 模板 / 792 文件）：[`thbwiki-templates-by-risk`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/scratch/thbwiki-templates-by-risk)
> - 原始模板改动目录（字节一致镜像）：[`thbwiki-templates-wikitext`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/scratch/thbwiki-templates-wikitext)
> - 抓取、转换与分层脚本：[`fetch_all_197.py`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/scratch/gen_templates/fetch_all_197.py)、[`transform_rules.py`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/scratch/gen_templates/transform_rules.py)、[`build_risk_tiered_repo.py`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/scratch/gen_templates/build_risk_tiered_repo.py)、[`apply_revert_and_reorg.py`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/scratch/gen_templates/apply_revert_and_reorg.py)、[`wikitext_repo_manifest.json`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/scratch/gen_templates/wikitext_repo_manifest.json)
> - Android 客户端契约与解析器：[`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt) 及 `data/parser/` 全量解析实现
> - 现网验证基线：`thwiki.cc` MediaWiki `siteinfo` + 全量 198 模板实时 `embeddedin` 分命名空间数据

---

## 核心结论速览（Executive Summary）

**站方管理员 Gzz 提出的 4 点工程质疑全部切中要害，且实证审计表明问题比表面看到的更深。**

现有 198 个模板的改动包在“技术实现严谨度”（diff 回环校验、保留 SMW 属性与变量、不破坏原类、沙盒验证）上做得非常细致，但在**工程边界与成本收益比（ROI）**上出现了严重的**“过度供给（Over-engineering）”与“职责越界”**：

| 审计维度 | 现状实测数据 | 批判性结论 |
| :--- | :--- | :--- |
| **1. 命名空间筛选失准** | 198 个模板中，**20 个（10.1%）在全部 4 个内容命名空间引用数为 0**；另有 **48 个（24.2%）仅覆盖 1–5 个正文页**（其中 23 个是单页模板） | 全命名空间混计 + Batch 5/6 “追求全覆盖”式长尾清扫，把文档页、用户页、废弃 Widget 拖入改动包 |
| **2. 类名严重产消倒挂** | 198 模板新增 **258 个** `template-*` 类名，其中 **212 个（82.2%）是一模板一类的孤立类名**；**183 个（70.9%）Android 客户端一行代码都没读过**；**84 个模板（42.4%）的所有新增标记客户端零消费** | 大量模板只是为了“形式完备”贴标签，强行让站方为“客户端并未消费的假想需求”背长期维护债 |
| **3. `data-thb-*` 膨胀且漂移** | 36 个模板引入 **23 种** `data-thb-*` 属性，其中 **14 种客户端从未读取**；已读取的 9 种中 **8 种与既有 HTML/iframe/属性完全冗余**（`data-thb-page-type` 甚至与解析器预期值错位） | **唯一真正不可替代的属性只有 1 个**：MIDI 音乐文件的 `data-thb-audio-url`；其余 22 种均可删减或收口 |
| **4. 破坏公共模板复用 & 反向降级** | 10 个源状态模板拆掉站内统一 `{{color:...}}` 改手写 `<span style="...">`（其中 7 个全站仅用在 `东方公式资料源` 1 页）；客户端 [`CssColorParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/style/CssColorParser.kt) 本可原生渲染全部配色，加类后反而被 [`WikiHtmlParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/WikiHtmlParser.kt#L1327-L1341) 降级成无色 `KeyCap` | 典型的“站方增成本、客户端降体验”双输改动，应 **100% 撤回** |
| **5. MediaWiki 缓存重建风暴** | 改动包触碰了 `词条头部`（73,768 页）、`同人封面信息/顶部`（58,518 页）、`同人志信息`（31,804 页）、`通贩网址`（26,661 页）、`专辑搜索链接`（25,283 页）、`专辑曲目列表`（24,997 页）等十余个万页级模板 | 其中绝大多数**已有唯一现网类名**或**客户端未消费**，贸然修改只会触发数十万次 `refreshLinks` / ParserCache 失效，收益近零 |
| **6. 契约自身已发生漂移** | 客户端仍在读取 4 个模板包**从未输出**的属性（`data-thb-block`/`slot`/`track-no`/`variant`）及 3 个不匹配类名（如找 `.template-notice-text`，模板却输出 `.template-info-text`） | 证明**契约越细碎、双端越容易在自己手里先漂移**，必须大幅瘦身 |

**最终建议收口方案**：
- 从 **198 个模板** 强力收敛至 **33 个高杠杆最小核心集（16.7%）**（其中 **P0 核心必选仅 21 个**），直接砍掉 **133 个（67.2%）**，延后 **32 个（16.2%）**随站方 Lua 重构顺手带入；
- 从 **258 个类名 + 23 种 `data-thb-*`** 收敛至 **≤ 9 个通用原语类名 + 1 个必选数据属性（外加 2 个仅限纯 JS 播放器备用的可选属性）**；
- 将“现网真实语法/暗色模式 Bug 修复”彻底剥离为独立的善意 Bug 建议单，不再与客户端语义契约捆绑交付。

---

## 一、对现有 198 模板改动包的批判性逐层复盘

`thbwiki-templates-by-risk` 当前按侵入度分为 6 个一级目录、14 个子目录，共 198 个模板（与 `thbwiki-templates-wikitext` 逐字节一致）。下表逐层拆解其真实工程价值与过度改造点：

### 1.1 六大风险层级全景审计

| 风险层级 | 子分类与数量 | 真实高价值亮点 | 过度改造 / 工程缺陷 |
| :--- | :--- | :--- | :--- |
| **1-仅增加类名（142）** | 单处加类（109）<br>多处加类（18）<br>通过外壳加类（15） | • `通贩列表`（26,661 页）、`摊位列表`（746 页）彻底解决 `.doujininfo` 与信息框撞车<br>• `同人社团信息`（6,412 页）、`官方曲目信息`（634 页）等裸 `wikitable` 信息框获得唯一身份<br>• `子页导航`（2,255 页）、`符卡登场信息`（1,831 页）、`软件配置需求`（942 页）消灭最脆弱的客户端盲猜 | • **54 个单处加类 + 3 个多处加类 + 12 个外壳加类 = 69 个模板的新增类名客户端一行未读**（如 `引用曲目列表` 1.8 万页、`社团参展列表` 5,945 页、`墙外标记` 6,208 页、`失效标记` 5,827 页、各种 `新闻模板/*` / `QQ群列表` / `CP列表框架`）<br>• 大量模板**已有唯一现网类名**却仍被修改，触发万级缓存重建（如 `同人封面信息/顶部` 5.8 万页已有 `.cover-artwork-mobile`、`专辑曲目列表` 2.5 万页已有 `.musicTable`、`Hide` 6,049 页已有 `.mw-collapsible.wikitable`）<br>• 含 **12 个零内容命名空间模板**（`Fmbox`/`Yes`/`No`/`Yes2`/`Oquote`/`Cuneiform`/`Wide image-noborder`/`code`/`代码演示`/`德文标记`/`图片来源`/`Rellink`）<br>• `日文标记` 在“仅加类”层悄悄把参数 `jp` 改成了 `ja` |
| **2-增加类与数据属性（20）** | 使用外壳补充data（10）<br>直接补充data（10） | • 思路初衷良好（想在 `模板:` 层不动 `Widget:` 暴露结构化数据） | • **20 个模板几乎全部过度设计**：<br>  - `通贩网址`（26,661 页）、`专辑音频`（14,387 页）、`星级`、`纪念日`、`倒计时`、`Unihan` 的全部 `data-thb-*` 客户端均未读取<br>  - `词条头部`（73,768 页）的 `data-thb-page-type` 把中文 `{{{名称|}}}` 填进了解析器期望英文 `danger/robot/music` 的字段里，与既有 `title` / `class` 重复且错位<br>  - 6 个音视频嵌入（`Youtube`/`SoundCloud`/`Nico`/`Vimeo`/`bandlab`/`Steam资料卡`）渲染出的 `<iframe>` URL 本身已包含完整 ID 与平台，客户端 Pass 2 已覆盖绝大多数<br>  - `角色登场信息`/`官方角色登场信息` 原有 `.bg-color-*-30` 类，客户端已直接映射；`日历` 已有 `.app-calendar`；`捏他列表筛选`/`列表角色筛选` 已有 `table.navbox#filter`<br>  - `Widget:取用限制` 全站 0 引用、`倒计时` 纯用户页、`Steam资料卡` 0 正文页 |
| **3-更改其他属性（14）** | 去除HTML4属性（3）<br>更改color模板为span（8）<br>更改可读性（3） | • `设定集模板/框架`（346 页）加 `template-layout-split` 解决无边框布局表误判为信息框/展示卡 | • **8 个状态模板拆 `{{color:...}}` 是全包最大反模式**（详见 1.3 节）<br>• `专辑搜索链接`（25,283 页）已有 `.thcsearchlinks`，硬塞默认中文 `data-thb-label` 白白膨胀 2.5 万页 HTML 体积<br>• `施工提示`/`翻译提示` 仅传客户端未读子类与加 `alt=`，非客户端刚需<br>• `设定集模板/框架`、`符卡攻略信息`、`符卡信息` 夹带了 HTML4 `align`/`valign` 迁移，与语义契约无关 |
| **4-更改颜色（3）** | 文字适配夜间模式（3） | • 客观发现了 `扫图模板`、`休止`、`结束` 在 Citizen 夜间模式下硬编码 `Black` 黑字看不清的问题 | • 属于**站方皮肤/样式 Bug**，不应混入客户端契约包；`休止`/`结束`（各仅 1 页）还顺手拆了 `{{color:...}}`，其实直接去掉 `{{color:Black|...}}` 写成 `'''休止'''` 即可自动继承皮肤正文色！`扫图模板` 仅用于 `文件:` 命名空间 |
| **5-更改模板内语法问题（10）** | 不规范语法（2）<br>错误语法（8） | • **真实发现了一批有价值的现网 Bug**：`Info` 冒号笔误、`Netease` 多余 `}`、`官方音乐文件`/`东方风自作曲音乐文件` 未闭合 `<tr>` 与缺 `</td></tr>`、`漫才信息` 缺 `</div>`、`东方决斗乡卡片` 多余引号<br>• **`官方音乐文件`/`东方风自作曲音乐文件` 的 `data-thb-audio-url` 是全包唯一真正不可替代的数据属性** | • **把“修现网 Bug”与“加客户端契约”打包绑定**：站方若只想修 Bug 就被迫一并接下类名契约<br>• `Image label`、`Quote classic` 全站 0 正文引用（仅模板自身文档页）<br>• 分类与实情出现残留不一致：`首页/近期热点` 早已回滚重复 ID 修复，实际只剩加 2 个类名，却仍留在第 5 级；`Info` 仍保留了 `var(--mw-background-color-highlight, ...)` 背景色改动，与 [`apply_revert_and_reorg.py`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/scratch/gen_templates/apply_revert_and_reorg.py#L41) 注释宣称的保持 `#fbfbfb` 不符 |
| **6-更改DOM结构（9）** | 不规范排版技巧（4）<br>包装裸文字（2）<br>引用（3） | • 指出 `Tquote`/`Rquote` 的 6 层无类 `display:table` 极难解析，是客户端真痛点 | • **过度侵入重写 DOM**：<br>  - `Tquote`/`Rquote`/`Cquote 2` 原本只需在现有外层/正文/出处 `<div>` 追加 1–3 个 class 就能 100% 解决识别问题，却将整套 6 层 `div` 重写为 3 层 + `<blockquote>` + 大量 `<!-- -->` 吞换行，极大增加站方审阅与回归验证成本（且 `Cquote 2` 仅 1 个正文页）<br>  - `音频播放`（2,637 页）、`音乐室音频文件`（1,010 页）本身已输出 `<audio src="...">`，客户端 [`AudioBlockHandler`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/BlockTemplateRegistry.kt#L559-L579) 已直接解析 `<audio>`，无需改成 `<span>` 包裹结构<br>  - `Catmain`/`Catmore` 纯属 `分类:` 命名空间；`参考资料` 客户端未读 `.template-citation`；`纯文本文档` 仅 `附带文档:` 冒号缩进整理 |

---

### 1.2 实证剖析一：为什么会出现大量“非正文 / 极低频”模板？

直接核查 `thwiki.cc` 实时 API（`meta=siteinfo&siprop=namespaces`）可知，THBWiki 官方声明的**内容命名空间（`$wgContentNamespaces`，即 `content=True`）共有 4 个**：
- `ns=0`：**主命名空间**（百科词条正文）
- `ns=506`：**`附带文档:`**（游戏官方说明书、Omake、设定文档）
- `ns=508`：**`游戏对话:`**（正作剧情对话）
- `ns=512`：**`歌词:`**（同人/官方歌词）

对全部 198 个模板逐一查询 `thwiki.cc` 实时 `embeddedin` 分命名空间数据，分布如下：

| 内容命名空间（`0\|506\|508\|512`）引用量 | 模板数 | 占比 | 典型代表与问题诊断 |
| :--- | :---: | :---: | :--- |
| **0 次（彻底废弃）** | **2** | 1.0% | `Widget:取用限制`（`insource` 仅命中 `THBWiki:计划表`/`图片素材` 和自身）、`模板:德文标记` |
| **0 次（纯模板文档/用户/帮助页）** | **12** | 6.1% | `Image label`(1)、`Quote classic`(1)、`Cuneiform`(2)、`Fmbox`(1)、`Oquote`(1)、`Wide image-noborder`(1)、`Yes`(4)、`No`(4)、`Yes2`(2)、`代码演示`(11，全在 ns=10/12/200)、`code`(48，全在 ns=8/10/12/14/200)、`倒计时`(10，全在 ns=2/200 用户页) |
| **0 次（纯分类页 `ns=14`）** | **4** | 2.0% | `Steam资料卡`(1 分类+1 用户Wiki)、`Catmain`(1,958)、`Catmore`(49)、`Rellink`(2,594) |
| **0 次（纯文件页 `ns=6`）** | **2** | 1.0% | `图片来源`(500+)、`扫图模板`(238) |
| **1–5 页（含 23 个单页模板）** | **48** | 24.2% | 7 个源状态模板全只在 `东方公式资料源` 1 页；`CP列表框架`/`QQ群列表`/`其他概念列表`/`原曲列表`/`吃土乡画师列表`/`官方游戏作品版本信息`/`漫才信息`/`纪念日`/`捏他列表筛选`/`列表角色筛选`/`头像框`/`渐变色文字`/`Cquote 2`/`Quote` 等 |
| **6–20 页** | **23** | 11.6% | `店铺特典`(13)、`官方游戏配置需求`(15)、`凭依华操作`(10)、`深秘录操作`(6)、`NoFact`(20)、`宽图`(6) 等 |
| **21–100 页** | **32** | 16.2% | `Rquote`(95)、`官方场景信息`(92)、`东方风自作曲音乐文件`(92)、`TitleCon`(70, ns=512)、`有效`(62)、`失效`(38) 等 |
| **> 100 页（真正高频）** | **75** | 37.9% | `词条头部`(7.3万)、`同人封面信息/顶部`(5.8万)、`同人志信息`(3.1万)、`通贩列表`(2.6万)、`同人社团信息`(6,412)、`子页导航`(2,255)、`符卡登场信息`(1,831) 等 |

**根因复盘**（直指 [`fetch_all_197.py`](file:///C:/Users/%E7%99%BD%E7%BE%8A%E6%AC%A3%E5%AD%98/.gemini/antigravity/brain/7edae3bf-43d7-43ba-af57-cb5d8b2487ed/scratch/gen_templates/fetch_all_197.py#L271-L306)）：
1. 上游统计直接读取全命名空间混计的 `MostLinkedTemplates` 和**不带 `einamespace`** 的 `embeddedin`，导致大量模板文档自引用（如 `Navbox subgroup/doc` 引用 `Yes`/`No`/`Yes2`、`模板:Oquote/doc` 引用 `Oquote`）、用户页（`倒计时`）和帮助页（`代码演示`/`code`）被当成“站内活跃模板”。
2. 后期 Batch 5/6 为了追求“长尾零遗漏”的心理满足感，把仅 1–4 次引用的单页/测试模板全部卷入改造范围，稀释了真正高价值改动的信噪比。

---

### 1.3 实证剖析二：`{{color:...}}` 状态模板为什么是“双输改动”？

站方指出 8 个状态模板（`有效`/`失效`/`有源`/`无源`/`持续`/`转述`/`需代理`/`其他`，外加第 4 层的 `休止`/`结束` 共 10 个）原本统一调用 `{{color:...}}`，改包把它们拆成了各自手写 `<span style="...">`。

经实时解析 `thwiki.cc` 与核查 Android 源码，发现三重事实：
1. **破坏站内统一抽象**：THBWiki 的 `{{color:颜色|文本}}` 是内置解析器函数，原版 `'''{{color:LimeGreen|有效}}'''` 渲染为 `<b><span style="color:LimeGreen;">有效</span></b>`。拆散为手写 `<span class="color-limegreen template-status-badge ..." style="color: LimeGreen; font-weight: bold;">` 不仅让站方失去通过 `{{color:...}}` 统一做配色/夜间模式升级的能力，还凭空造出了站内 CSS 中根本不存在的 `color-limegreen` 等类名。
2. **使用面极窄**：10 个模板中，**7 个全站仅用在 `东方公式资料源` 这 1 个页面**（`休止`/`其他`/`持续`/`无源`/`有源`/`结束`/`转述`），`需代理` 仅 3 页，只有 `有效`(62) 和 `失效`(38) 稍高。
3. **客户端不仅不需要，加了反而变差**：
   - Android 客户端的 [`CssColorParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/style/CssColorParser.kt#L86-L235) **已经内置了全部 148 个 W3C CSS3 命名色**（`limegreen`、`firebrick`、`mediumaquamarine`、`dimgray`、`plum`、`cadetblue`、`indigo`、`chocolate` 全部在内），对原版 `{{color:...}}` 输出已经能 100% 保色加粗渲染；
   - 客户端**从未读取 `data-thb-status`**；
   - 相反，一旦模板加上 `template-status-badge`，就会命中 [`WikiHtmlParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/WikiHtmlParser.kt#L1327-L1341) 的逻辑，把原本绿色的“有效”、红色的“失效”全部抹平为**无颜色区分的普通 `WikiInlineSpan.KeyCap` 键帽**！

**结论**：这 10 个模板应 **100% 不做语义化改造**。至于 `休止`/`结束` 在 Citizen 夜间模式下硬编码 `Black` 黑字看不清的问题，站方只需**删掉 `{{color:Black|...}}` 直接写 `'''休止'''` / `'''结束'''`**（自然继承皮肤正文色 `--color-base`），比拆成 `<span>` 更短、更干净！

---

### 1.4 实证剖析三：逐个审视 23 种 `data-thb-*` 属性的真实必要性

198 个模板中共有 36 个引入了 **23 种** `data-thb-*` 属性。对照 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt) 与 Android 全量解析源码逐一审计如下：

| # | 属性名 | 输出模板（数量） | Android 是否读取 | 现网 HTML 是否已有等价信息 | 批判性判定 |
| :-: | :--- | :--- | :---: | :--- | :--- |
| 1 | **`data-thb-audio-url`** | `官方音乐文件`、`东方风自作曲音乐文件`、`音乐室音频文件`（3） | **是**（[`MediaEmbedParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/media/MediaEmbedParser.kt#L300) 已接；[`DataTableParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/datatable/DataTableParser.kt#L458) 待接） | `音乐室音频文件` 已有 `<audio src>`；**但两张音乐文件表的 MIDI 行只有 `[[:文件:xxx.mid]]` 维基链接，HTML 中彻底缺失真实音频 URL**（客户端被迫本地算 MD5 模拟私有分桶路径） | **✅ 唯一真正必选保留**（仅限 2 个 MIDI 音乐文件模板；`音乐室音频文件` 无需加） |
| 2 | `data-thb-platform` | `Youtube`/`SoundCloud`/`Nico`/`Netease`/`Vimeo`/`bandlab`/`Steam资料卡`（7） | **是** | **全部已有**：实测 `thwiki.cc` 7 个 Widget 均直接输出带完整域名与 ID 的 `<iframe>`（如 `youtube-nocookie.com/embed/{id}`、`ext.nicovideo.jp/thumb/{id}`、`music.163.com/outchain/player?type=...&id=...`、`bandlab.com/embed/?id=...`、`store.steampowered.com/widget/{appid}/`），客户端 [`MediaEmbedParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/media/MediaEmbedParser.kt#L63-L144) Pass 2 已覆盖 5/7，补齐其余 2 个仅需客户端加 6 行正则 | **🟡 降级为条件可选**：当前 7 个模板**不必改**；仅当未来站方改用纯前端 JS 延迟加载、静态 HTML 中**不再输出 `<iframe>`/`<a>` URL** 时才需启用 |
| 3 | `data-thb-id` | 同上（7） | **是** | 同上，全部明文存在于 `iframe[src]` | **🟡 同上（条件可选）** |
| 4 | `data-thb-type` | `SoundCloud`、`Netease`、`bandlab`（3） | **是** | `SoundCloud` 的 `/tracks/` vs `/playlists/`、`Netease` 的 `?type=0/1/2` 均已明文存在于 `iframe[src]` | **❌ 删除**（可从 URL 直接读出） |
| 5 | `data-thb-page-type` | `词条头部`（1，73,768 页） | **是**（但错位！） | 现网已有 `title="{{{名称|}}}"` + `class="page-content-header {{{类型|}}}"`；模板把中文 `{{{名称|}}}` 塞入该属性，但 [`NoticeBannerParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/notice/NoticeBannerParser.kt#L67-L80) 期待的是 `danger`/`robot`/`music` 等英文 `{{{类型|}}}`，不仅冗余而且语义错配！ | **❌ 删除**（且避免刷 7.3 万页缓存） |
| 6 | `data-thb-media` | `角色登场信息`、`官方角色登场信息`（2） | **是** | `<td>` 本身已有 `bg-color-danger-30` / `success-30` / `info-30` / `neutral-30`，且 [`DataTableParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/datatable/DataTableParser.kt#L358-L384) 读完 `data-thb-media` 又立刻映射回 `danger/success/info/neutral`，纯属脱裤子放屁 | **❌ 删除** |
| 7 | `data-thb-label` | `专辑搜索链接`（1，25,283 页） | **是** | 现网已有 `.thcsearchlinks` 与 `<span title="...">`，客户端已有默认兜底文案 `"🔍 流通检索"`；在 2.5 万页 HTML 里重复输出长默认中文毫无必要 | **❌ 删除** |
| 8 | `data-thb-fallback` | `日历`、`捏他列表筛选`、`列表角色筛选`（3） | **是** | `Widget:日历` 已有 `<div class="app-calendar">`（客户端已识别）；两个筛选表均已有 `<table class="navbox" id="filter">`（客户端已在 `isExcludedFromNavbox` 识别 `#filter`，且各仅 1 页） | **❌ 删除**（如确需通用降级约定，未来直接用一个无值 class 如 `template-web-only` 即可，不必造 `data-*`） |
| 9 | `data-thb-rating-cond` | `Widget:取用限制`（1） | **是** | 该 Widget 全站 **0 引用**，且 HTML 文本 `<li>{$cond}</li>` 本身明文包含条件 | **❌ 删除** |
| 10–23 | **`data-thb-status`**(10)、**`data-thb-midi-file`**(2)、**`data-thb-date`**(2)、**`data-thb-audio-file`**(1)、**`data-thb-audio-id`**(1)、**`data-thb-audio-src`**(1)、**`data-thb-audio-type`**(1)、**`data-thb-codepoint`**(1)、**`data-thb-end`**(1)、**`data-thb-lang`**(1)、**`data-thb-rating`**(1)、**`data-thb-shop`**(1)、**`data-thb-shop-name`**(1)、**`data-thb-tz`**(1) | 共 19 个模板（其中 `通贩网址` 2.6 万页、`专辑音频` 1.4 万页、`languageicon` 1.2 万页） | **❌ 全部未读（14 种）** | 要么文本本身就是可见值（如 `★★★` 长度即星级、文件名即链接文本、日期已写出），要么客户端完全没有对应消费逻辑 | **❌ 全部删除** |

> **触目惊心的附加发现（契约已自我漂移）**：Android 客户端源码中还在检查 `data-thb-block`、`data-thb-slot`、`data-thb-track-no`、`data-thb-variant` 4 个属性及 `.template-notice-text` / `.template-hide-title` / `.template-hide-content` 3 个类名，但在 198 个模板改动包中**一个也没有输出**（例如 `Info` 输出了 `template-info-text`，`Hide` 输出了 `template-collapsible-body`）。这直接印证了 Gzz 的担忧：**超过 10 个以上的契约符号，连客户端作者自己都很难保证长期零漂移，更不可能要求多位站方维护者人肉牢记。**

---

### 1.5 实证剖析四：为什么说“高杠杆、不可替代”的核心集只有极小一部分？

判断一个模板是否**真的值得请站方加标记**，应严格卡死 **3 条硬标准**（缺一不可）：
1. **活跃正文覆盖**：在 THBWiki 内容命名空间（`0|506|508|512`）被真实词条使用（而非文档/用户/废弃页）。
2. **存在真实 DOM 歧义或信息缺失**：
   - 要么**类名撞车**（如 `.doujininfo` 同时被同人信息框、通贩列表、摊位列表共用）；
   - 要么**彻底裸标签 / 无类 `wikitable`**（如 `同人社团信息` 6,412 页、`官方曲目信息` 634 页是无标题行的裸 `wikitable`，[`InfoboxTableHandler.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/infobox/InfoboxTableHandler.kt#L43-L70) Pass 2 甚至无法识别 `官方曲目信息`；`符卡登场信息` 1,831 页被迫用 `descText.length <= 450` 盲猜；`子页导航` 2,255 页被迫猜 `<` `>`；`Tquote`/`Rquote` 被迫用正则猜 SVG 文件名；`设定集模板/框架` 与 `设定集模板/头部信息` 同为无类 `<table border="0">` 互相撞车）；
   - 要么**机器必需数据在 HTML 中彻底缺失**（仅 MIDI 音乐文件缺真实 `{{filepath:...}}` 直链，逼迫客户端写死 MD5 分桶路径）。
3. **极低改动成本与零破坏**：仅在现有标签补 1 个通用类名（最多加 1 个 `data-thb-audio-url`），**不改 DOM 层级、不拆 `{{color}}`、不改配色、不刷已有唯一类名的万页大模板**。

用这 3 条硬标准过筛后，**最痛的 90%+ 客户端盲猜问题，仅靠修改 21 个 P0 核心模板（外加 12 个可选 P1 配对模板，总计 33 个）即可彻底根治！**

---

## 二、更优替代方案探讨（解决 Gzz 的三大工程痛点）

### 2.1 `{{color:...}}` 类小模板的零侵入替代方案

针对 `有效`/`失效`/`有源`/`无源`/`休止`/`持续`/`结束`/`转述`/`需代理`/`其他` 等基于公共基础模板/解析器函数的行内小模板，从优到次有 3 层解法：

1. **首选方案（零改动，强烈推荐）**：**站方 1 个字都不用改**。客户端本就应该直接渲染 `{{color:...}}` 产出的 `<span style="color:...">`（Android 端的 `CssColorParser.kt` 已经原生支持全部 CSS3 命名色），客户端侧只需移除对这批模板无意义的 `template-status-badge` 期望，避免把彩色状态字误转成无色 `KeyCap`。对于 `休止`/`结束` 的夜间模式黑字不可读问题，站方只需将其从 `'''{{color:Black|休止}}'''` 简化为 `'''休止'''` 即可。
2. **次选方案（若未来某行内模板确实需要客户端特殊交互，如点击弹窗）**：**绝不拆散内部基础模板**，只在最外层套一个极轻的透明 `<span>` 壳：
   ```wikitext
   <onlyinclude><span class="template-xxx">'''{{color:LimeGreen|有效}}'''</span></onlyinclude>
   ```
   这样站方仍 100% 保持对 `{{color:...}}` 样式的统一控制权。
3. **远期平台方案（若站方自己想统一规范所有颜色标签）**：若站方未来用 Lua 或插件改造 `{{color:...}}` 本身支持暗色自适应，完全是站方内部演进，与客户端零耦合。

### 2.2 23 种 `data-thb-*` 的极限收敛方案

确立一条铁律：**“HTML 文本、链接或 `iframe[src]` 里已经看得到的东西，一律不准重复写进 `data-thb-*`！”**

按此铁律收敛：
- **纯分类/布局/样式语义（原 15+ 种属性 + 258 类名）** → 全部取消 `data-thb-*`，只收口为 **≤ 9 个通用原语 `class`**（如 `template-infobox`、`template-store-links`、`template-sysreq`、`template-layout-split` 等）。
- **外部音视频嵌入（原 `Youtube`/`Nico`/`SoundCloud`/`Netease`/`Vimeo`/`bandlab`/`Steam` 共 7 模板 + `专辑音频`）** → **当前无需加任何属性**，客户端继续直接解析 `iframe[src]`（仅需在 [`MediaEmbedParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/media/MediaEmbedParser.kt) 补齐 `bandlab` 和 `steam` 两段 3 行正则）。只有将来站方把某个 Widget 改造成**纯前端 JS 动态注入、静态 HTML 里再也看不到 `iframe`/`<a>` URL** 时，才在该 Widget 根节点补 `data-thb-platform` + `data-thb-id`。
- **站内缺失直链的音频/MIDI 文件（仅 2 模板：`官方音乐文件`、`东方风自作曲音乐文件`）** → **唯一立即保留的 `data-thb-*` 属性：`data-thb-audio-url="{{filepath:{{{MIDI|}}}}}"`**。
  > 甚至可以更克制：如果未来站方认为连 `data-thb-audio-url` 都不想引入 `data-thb-*` 命名空间，替代方案是在 MIDI 单元格直接输出一个不可见的标准链接或让客户端调一次 MediaWiki 原生 `action=query&prop=imageinfo&iiprop=url` 按需查文件 URL——但相比多一次网络请求，在 2 个音乐文件模板上挂 1 个 `data-thb-audio-url` 确实是成本最低、最优雅的折中。

最终结果：**23 种 `data-thb-*` 立即收敛为 1 种现用 + 2 种纯 JS 播放器预留（降幅 87%–96%）**。

### 2.3 可复现的“正文模板精准剪枝规则”

为防止未来再把文档页、用户页、低频长尾模板扫进改造清单，给出一套**四重硬门禁剪枝算法**（任何脚本/人工筛查均可 100% 复现）：

#### 门禁 1：只统计 THBWiki 官方内容命名空间（拒绝全站混计）
通过 MediaWiki API 查 `meta=siteinfo&siprop=namespaces` 获取 `content=True` 集合：**`einamespace=0|506|508|512`**（主词条、附带文档、游戏对话、歌词），并加上 **`eifilterredir=nonredirects`** 排除重定向虚高：
```text
GET https://thwiki.cc/api.php
  ?action=query
  &list=embeddedin
  &eititle=模板:<模板名>
  &einamespace=0|506|508|512
  &eifilterredir=nonredirects
  &eilimit=500
  &format=json&formatversion=2
```
- **硬淘汰**：`content_count == 0` 直接剔除（自动过滤 `Yes`/`No`/`Yes2`/`Oquote`/`Fmbox`/`Cuneiform`/`Image label`/`Quote classic`/`Wide image-noborder`/`代码演示`/`code`/`倒计时`/`Steam资料卡`/`德文标记` 等全部非正文模板）。
- **特殊说明（`Widget:` 命名空间）**：Widgets 不走 `embeddedin` 表，改用 CirrusSearch `list=search&srsearch=insource:"#widget:<名>"&srnamespace=0|506|508|512` 校验，命中为 0 直接剔除（自动过滤 `Widget:取用限制`）。
- **分类页（`ns=14`）/ 文件页（`ns=6`）隔离**：除非阅读器明确上线原生“分类页/文件详情页”浏览功能，否则 `ns=6`/`14` 单独建池，不混入正文优先级。

#### 门禁 2：正文页数阈值分层（防止为单页模板改站）
- **`content_count < 10`**：默认**不建议提 PR 请站方改旧模板**（除非属于核心家族配对，如 `官方游戏配置需求日文` 与中文版配对，或站方自己正在用 Lua 重写该族模板）。
- **`10 <= content_count < 100`**：仅当客户端 Pass 2 无法稳定解析时纳入 P1 候选。
- **`content_count >= 100`**：进入核心审视池，再经过门禁 3、4 过滤。

#### 门禁 3：既有 DOM 信号与缓存成本门禁（拒绝“为贴标而贴标”）
对通过门禁 2 的模板，检查其当前渲染 HTML：
1. **已有唯一且稳定的 class/id/标签？**（如 `.musicTable`、`.page-content-header`、`.thcsearchlinks`、`.ambox`、`.mw-collapsible`、`.inside`、`.hide-header`、`.cover-artwork-mobile`、`.app-calendar`、`<audio src>`、`<iframe src>`）→ **不改！客户端直接消费现网类名即可。**
2. **客户端只是当普通表格/正文渲染，无专属卡片 UI？**（如 `引用曲目列表`、`展会信息框架`、`原曲同人数据`、`符卡登场信息目录` 等）→ **不改！普通 `wikitable` 本身就是最好的语义契约。**
3. **单模板引用量 > 5,000 页且现网已可解析？** → **高缓存重建成本否决**（除非存在像 `通贩列表` 2.6 万页撞车 `.doujininfo` 这种真实歧义）。

#### 门禁 4：产消闭环校验（防死契约）
**任何提议新增的 `class` 或 `data-thb-*`，必须能指出客户端代码库中具体消费它的解析器文件和明确的 UI 行为差异。** 不允许提交“先加上，以后也许有用”的预埋标记。

---

## 三、THBWiki 模板语义标记轻量规范草案（站方 30 秒速查版）

> 本章可直接作为站内文档（例如 `THBWiki:模板语义标记规范`）草案发布。设计目标：**站方管理员与模板/Lua 作者花 30 秒就能看懂，记住极少几条原则，且永远不用担心“漏标把客户端搞崩”。**

### 3.1 总原则（四条铁律）

1. **零强制依赖承诺（站方免责）**：所有语义类名与属性仅为“阅读器增强提示”。即使新增模板未加标记、或日后 Lua 重写时漏写/变更了标记，第三方客户端也必须保证能按标准 HTML 正常阅读，**站方无需为客户端兼容性承担“不能改模板结构”的枷锁**。
2. **只标“原语角色”，不标“模板名字”**：不要一模板一类名（禁止造 `template-infobox-xxx` 这类细分子类）。客户端只关心组件在页面中扮演的**视觉/交互角色**（信息框？分栏排版壳？翻页条？），普通表格继续用标准 `wikitable` 即可。
3. **已有稳定类名不必重复加**：现网已带 `.musicTable`、`.ambox`、`.mw-collapsible`、`.page-content-header`、`.inside`、`.hide-header`、`.cover-artwork-mobile`、`.thcsearchlinks`、`<blockquote>`、`<audio>`、`<iframe>` 的模板，**保持原样即可，不需要重复贴标**。
4. **能从 HTML 看出来的，绝不加 `data-thb-*`**：禁止把页面上已经写明的文字、颜色、日期、星级或 `iframe` URL 再抄一遍进 `data-thb-*`。

---

### 3.2 核心必选词表（Core MUST — 新建或 Lua 重写对应组件时遵守）

整个规范只需记住 **8 个通用类名**（全小写、短横线分隔、`template-` 前缀）和 **1 个特殊数据属性**：

#### A. 通用角色类名（共 8 个，按需挂在最外层容器上）

| 语义类名 | 适用场景（何时需要加） | 常见旧模板示例 | 备注 |
| :--- | :--- | :--- | :--- |
| **`template-infobox`** | 词条主体键值信息框（尤其是用裸 `wikitable` 或无边框表实现、没有 `.infobox`/`.doujininfo` 的信息框） | `同人社团信息`、`官方曲目信息`、`官方角色信息`、`设定集模板/头部信息` | **只加这 1 个类**，不要再加 `-character` 等后缀 |
| **`template-store-links`** | 购买/通贩渠道表（特别是借用 `.doujininfo` 样式但并非词条信息框时） | `通贩列表` | 用于与信息框区分 |
| **`template-booth-list`** | 展会摊位目录表（同上，借用 `.doujininfo` 但不是信息框） | `摊位列表` | 同上 |
| **`template-sysreq`** | 游戏/软件配置需求表 | `软件配置需求`、`官方游戏配置需求` | 不区分中/日/同人后缀 |
| **`template-subpage-nav`** | 上一页/目录/下一页子页翻页条 | `子页导航` | 可选子格类：`-prev` / `-center` / `-next` |
| **`template-spellcard-showcase`** | 左图右文（或右图左文）的符卡/条目图文展示卡（避免被当普通表或分栏布局） | `符卡登场信息` | 挂在 `<table>` 根节点即可 |
| **`template-layout-split`** | **纯视觉分栏布局表**（告诉阅读器：这不是数据表，窄屏下应拆开竖排） | `设定集模板/框架` | 重要：避免与信息框/数据表混淆 |
| **`template-quote`** | **仅当不用标准 `<blockquote>`**、改用 `<div>`/`<table>` 拼装饰引号框时 | `Tquote`、`Rquote` | 若直接用 `<blockquote>` 则无需此表；可选内部槽位 `template-quote-body` / `template-quote-cite` |

> **响应式重复内容补充约定**：若新建模板同时输出“桌面端一套 DOM + 移动端另一套重复 DOM”（靠 CSS 媒体查询二选一显示），请在仅移动端显示的副本节点上附带 **`template-mobile-duplicate`**（旧模板已有 `.cover-artwork-mobile` / `.bonus-image-mobile` 无需回改）。

#### B. 机器元数据属性（Core MUST：全站仅 1 个常规属性 + 2 个纯 JS 兜底预留）

| 属性名 | 适用场景 | 取值规范 |
| :--- | :--- | :--- |
| **`data-thb-audio-url`** | **仅限**：页面展示站内音频/MIDI 文件链接，但 HTML 中**没有 `<audio src="...">`**（例如仅输出 `[[:文件:xxx.mid]]`） | `{{filepath:{{{文件名}}}}}`（未上传文件为空时可省略该属性） |
| **`data-thb-platform`** + **`data-thb-id`** *(条件可选)* | **仅限**：外站音视频播放器改用纯前端 JS 渲染、**静态 HTML 中完全没有 `<iframe>` 或原站链接**时 | 平台小写标识（如 `youtube`/`nico`/`bilibili`/`netease`/`soundcloud`）+ 原始视频/音轨 ID |

---

### 3.3 站方友好指南（Optional SHOULD / 绝对不要做的 4 件事）

**新建模板或 Lua 重写时的 3 条可选最佳实践（不强求回改旧模板）：**
1. **能用原生 HTML 语义标签就别用 `<div>`/`<table>` 硬拼**：引用优先 `<blockquote>`，表格就是数据表，纯排版优先 Flexbox/CSS 而非 `<table border="0">`。
2. **通知横幅/折叠框优先复用现网公共基类**：通知复用 `{{Ambox}}` / `.ambox`，折叠复用 `.mw-collapsible`，曲目表复用 `.musicTable`——天然被所有皮肤与客户端原生识别，零额外契约成本。
3. **装饰性小图标顺手补 `|link=|alt=`**：如引用引号 SVG、提示图标，避免无障碍朗读和误点进文件页（纯加分项，不强求）。

**4 条“绝对不要做”红线（避免过度工程化）：**
1. ❌ **不要为了加 class 拆散 `{{color:...}}`、`{{languageicon}}` 等公共基础模板**。
2. ❌ **不要为普通数据表造专属类名**（只要客户端按普通表格展示，标准 `class="wikitable"` 就是终点）。
3. ❌ **不要为了加语义类名而重写既有模板的 DOM 结构或内联样式**（如无需把 `Tquote` 重写成 `<blockquote>`，在现网外层 `<div>` 加 1 个 class 即可）。
4. ❌ **不要在语义契约改动中夹带夜间模式调色、HTML4 属性清理或无关语法重构**——样式和 Bug 修复应走独立提交，职责清晰、方便回滚。

---

## 四、给站方（Gzz / アナスターシャ）的 198 模板采纳分级清单

以下将现有 `thbwiki-templates-by-risk` 中的 **全部 198 个模板** 互斥归类为三大处理档位（`33 + 32 + 133 = 198`，零遗漏、零重复），并附独立通道的现网真实 Bug 修复建议单。

### 4.1 汇总分布

| 采纳档位 | 模板数 | 占比 | 改动形态与站方成本 |
| :--- | :---: | :---: | :--- |
| **B 档：建议优先采纳（最小高杠杆核心集）** | **33**（P0: 21 / P1: 12） | **16.7%** | 31 个纯加 1 处（或极少槽位）class + 2 个 MIDI 直链属性；**零 DOM 重写、零拆 `{{color}}`、零样式变更** |
| **C 档：延后处理（随 Lua 重构/日常编辑顺手带入）** | **32** | **16.2%** | 现网 Pass 2 已能稳健解析，或触碰数万页缓存、或客户端尚无专属 UI；**无需专门去改** |
| **A 档：直接砍掉，不建议修改** | **133** | **67.2%** | 零正文引用、破坏 `{{color}}` 复用、已有唯一现网类名/`iframe`、或客户端零消费的过度语义化模板 |
| **合计** | **198** | **100.0%** | — |

---

### 4.2 B 档：建议优先采纳的“最小高杠杆核心集”（共 33 个）

> **特别修订建议**：以下清单中，对 `Tquote`、`Rquote` **撤销原第 6 层的 DOM 重写**（改回仅在现网最外层 `<div>` 和正文/出处 `<div>` 纯加 class）；对 `设定集模板/框架` **撤销 HTML4 `align`/`valign` 修改**（改回纯加 `template-layout-split` 1 个 class）；对全部信息框 **删除 `-circle`/`-track`/`-character` 等实体子类**，只保留 1 个 `template-infobox`！

#### P0 核心必选（21 个 — 解决 90%+ 客户端真实痛点）

| 分组 | 模板名 | 正文页数 | 现网痛点 | 精简后的最小改动（极低侵入） |
| :--- | :--- | :---: | :--- | :--- |
| **1. 消除 `.doujininfo` 撞车（2）** | `模板:通贩列表` | 26,661 | 挂 `.doujininfo` 与同人信息框撞车 | `<table>` 追加 **`template-store-links`** |
| | `模板:摊位列表` | 746 | 挂 `.doujininfo` 与同人信息框撞车 | `<table>` 追加 **`template-booth-list`** |
| **2. 核心无类信息框（11）** | `模板:同人社团信息` | 6,412 | 裸 `wikitable` 无标题行，客户端极易漏判 | `<table>` 追加 **`template-infobox`** |
| | `模板:同人角色信息` | 809 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| | `模板:官方曲目信息` | 634 | 裸 `wikitable` 无标题行（实测 Pass 2 漏判！） | `<table>` 追加 **`template-infobox`** |
| | `模板:设定集模板/头部信息` | 259 | 零类名 `<table border="0">`，与分栏表撞车 | `<table>` 追加 **`template-infobox`** |
| | `模板:东方风自作曲曲目信息` | 216 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| | `模板:官方角色信息` | 179 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| | `模板:官方场景信息` | 92 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| | `模板:官方CD信息` | 46 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| | `模板:官方游戏信息` | 40 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| | `模板:公司会社信息` | 39 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| | `模板:官方出版物信息` | 38 | 裸 `wikitable` 信息框 | `<table>` 追加 **`template-infobox`** |
| **3. 高频零类名盲猜根治（6）** | `模板:子页导航` | 2,255 | 零类名表格，客户端靠 `<` `>` 硬猜翻页 | `{|` 追加 **`template-subpage-nav`**（可选 prev/center/next 3 格加类，不必标箭头格） |
| | `模板:符卡登场信息` | 1,831 | 零类名 `<table>`，客户端被迫按“字数 ≤ 450”盲猜 | `<table>` 追加 **`template-spellcard-showcase`**（可选 2 格加 `-media`/`-desc`） |
| | `模板:软件配置需求` | 942 | 裸 `wikitable`，客户端靠中文硬件词表猜 | `<table>` 追加 **`template-sysreq`** |
| | `模板:设定集模板/框架` | 343 | 零类名 `<table border="0">`，与信息框/展示卡撞车 | `<table>` 仅追加 **`template-layout-split`**（**不改** HTML4 属性） |
| | `模板:Tquote` | 276 | 6 层零类名 `div`，客户端靠正则猜 SVG 文件名 | **不重写 DOM**，仅在现有外层/正文/出处 `<div>` 追加 **`template-quote`** / `template-quote-body` / `template-quote-cite` |
| | `模板:Rquote` | 95 | 同上 | 同上（**不重写 DOM**，纯加类） |
| **4. 缺失音频直链（2）** | `模板:官方音乐文件` | 633 | MIDI 行只有维基链接无 URL，客户端被迫算 MD5 | MIDI `<span>` 加 **`data-thb-audio-url="{{filepath:...}}"`**（顺手可修表内未闭合 `<tr>`/`</td></tr>` 真 Bug；**删除**未用的 `data-thb-midi-file`） |
| | `模板:东方风自作曲音乐文件` | 92 | 同上 | 同上 |

#### P1 推荐配对补齐（12 个 — 全部为低频、极低风险单处加类，可与 P0 同批或次批）

- **配置需求同族补齐（2 个）**：`模板:官方游戏配置需求`（15 页）、`模板:官方游戏配置需求日文`（9 页，ns=506，解决客户端缺日文关键字表）→ 统一追加 `template-sysreq`。
- **其余中低频无类信息框（5 个）**：`模板:官方角色信息（西方）`（30）、`模板:光盘角色2`（31）、`模板:光盘角色`（28）、`模板:东方关联人物信息`（27）、`模板:种族信息`（24）→ 统一追加 `template-infobox`。
- **无边框说明书表防误拆（4 个，均在 `附带文档:`）**：`模板:说明书机体表格`（7）、`模板:说明书机体日文表格`（7）、`模板:说明书装备表格`（3）、`模板:说明书装备日文表格`（3）→ 原版为无类 `<table border="0">`，易被拆包器误拆，统一加 1 个 `template-manual-spec`（或改用标准 `wikitable` 风格）即可彻底防误拆。
- **摊位行槽位（1 个，可选）**：`模板:摊位信息`（745 页）→ 为 5 列加槽位类（虽客户端 Pass 2 按表头列索引也能解析，但配合 `摊位列表` 改动成本极低，可由站方决定是否一并采纳）。

---

### 4.3 C 档：建议延后处理（共 32 个 — 随站方 Lua 重构或日常维护顺手带入）

这批模板**现在不需要专门去改**，只要在站方未来用 Lua 重写模板或日常维护时自然遵守第 3 章规范即可：

1. **已有 `.doujininfo` 的高频同人信息框（7 个，现在改会白刷 6 万+ 页面缓存）**：
   `同人志信息`（31,804）、`同人专辑信息`（24,980）、`人物信息`（2,099）、`同人软件信息`（1,335）、`周边信息`（672）、`模型周边信息`（433）、`同人视频信息`（400）。
   *原因*：只要 P0 先把撞车的 `通贩列表` 和 `摊位列表` 标出来，客户端就能直接把剩余 `.doujininfo` 100% 确定为同人信息框，无需现在重刷这 6 万个页面！未来 Lua 重构时顺手带 `template-infobox` 即可。
2. **极低频边缘信息框（6 个，正文 1–11 页）**：
   `官方周边信息`（11）、`未命名角色`（9）、`软盘角色`（5）、`MUGEN角色信息`（4）、`官方关联角色信息`（2）、`漫才信息`（1）。
3. **现网已有稳定类名，客户端 Pass 2 已成熟覆盖（5 个）**：
   `同人封面信息/顶部`（58,518 页，已有 `.cover-artwork-mobile`，改它触发 5.8 万页缓存重建得不偿失！）、`店铺特典`（13 页，已有 `.store-bonus` + `.bonus-image-mobile`）、`Fact`（419）、`NoFact`（20）、`二设代表作品`（44，三者现网靠 `.bg-color-info-10` / `.bg-color-warning-30` 与 `title` 已能稳定区分）。
4. **客户端尚未上线对应新卡片 UI（6 个，等客户端需要且站方有意联动再议）**：
   `翻译表/页首`（642）、`MusicRoom（中文）`（23）、`MusicRoom（二次）`（23）、`黑市卡牌`（77）、`虹龙洞卡牌`（55）、`兽王园卡牌`（21）。
5. **非主词条专题清理（4 个）**：
   `Catmain`（1,958，纯分类页）、`Catmore`（49，纯分类页）、`Rellink`（2,594，纯分类页且已有 `.rellink`）、`纯文本文档`（186，ns=506 附带文档去冒号 `<dl>`）。
6. **其余低频边缘项（4 个）**：
   `设定集模板/报纸导航`（4）、`Quote`（1，已有 `<blockquote>` + `.templatequotecite`）、`Cquote 2`（1）、`首页/近期热点`（2，客户端 Pass 2 已有标题识别）。

---

### 4.4 A 档：建议直接砍掉、不修改（共 133 个 — 占比 67.2%）

| 子类别 | 数量 | 完整模板名单 | 砍掉理由 |
| :--- | :---: | :--- | :--- |
| **A1. 零内容命名空间（废弃 / 文档 / 用户 / 帮助 / 文件页）** | **17** | `Widget:取用限制`、`德文标记`、`Cuneiform`、`Fmbox`、`Image label`、`No`、`Oquote`、`Quote classic`、`Wide image-noborder`、`Yes`、`Yes2`、`code`、`代码演示`、`倒计时`、`Steam资料卡`、`图片来源`、`扫图模板` | 在 `0\|506\|508\|512` 全部正文命名空间引用数为 **0**，不属于阅读器目标正文范围（其中 `Catmain`/`Catmore`/`Rellink` 3 个高频分类页单列 C 档，合共 20 个零正文模板） |
| **A2. 破坏 `{{color:...}}` 复用且反向降级渲染** | **10** | `有效`、`失效`、`有源`、`无源`、`休止`、`持续`、`结束`、`转述`、`需代理`、`其他` | 拆散公共函数、增维护债、7/10 仅用于 1 页、客户端本已原生保色渲染，加类反被降级为无色 `KeyCap` |
| **A3. 现网已有唯一类名 / `iframe` / `<audio>`，改动徒增缓存开销** | **48** | • **万页级缓存重灾区（9）**：`词条头部`(7.3万)、`专辑搜索链接`(2.5万)、`专辑曲目列表`(2.5万)、`languageicon`(1.2万)、`墙外标记`(6,208)、`Hide`(6,049)、`失效标记`(5,827)、`Youtube`(5,592)、`SoundCloud`(5,008)<br>• **其余嵌入与音频（8）**：`Nico`(2,570)、`音频播放`(2,637)、`音乐室音频文件`(1,010)、`Netease`(46)、`Vimeo`(7)、`bandlab`(4)、`官方CD曲目列表`(52)、`视频节目列表`(9)<br>• **已有稳定类名的通知/折叠/徽章/控件（31）**：`Ambox`、`Ambox/core`、`施工提示`、`翻译提示`、`剧透提示`、`Info`、`折叠框`、`并行折叠框`、`吃土乡画师列表`、`黑幕`、`循环纵列图像`、`隐含标题`、`日文标记`、`英文标记`、`当地时间标记`、`韩文标记`、`法文标记`、`角色登场信息`、`官方角色登场信息`、`角色登场信息框架`、`官方角色登场信息框架`、`角色列表/蓝色表格`、`年表/蓝色表格`、`日历`、`捏他列表筛选`、`列表角色筛选`、`External`、`H:title`、`居中块`、`凭依华操作`、`深秘录操作` | 现网 HTML 本身已具备独一无二的稳定标识（`.page-content-header`、`.musicTable`、`.thcsearchlinks`、`.ambox`、`.mw-collapsible`、`.inside`、`.hide-header`、`.bg-color-*-30`、`.app-calendar`、`#filter`、`iframe[src]`、`<audio src>`），客户端 Pass 2 已 100% 稳定覆盖（`bandlab` 只需客户端补 3 行正则） |
| **A4. 客户端完全未消费的“形式语义化”模板** | **58** | `通贩网址`(2.6万)、`引用曲目列表`(1.8万)、`专辑音频`(1.4万)、`社团参展列表`(5,945)、`展会信息框架`(1,541)、`符卡登场信息目录`(1,399)、`曲目出场信息框架`(937)、`展会信息调用`(746)、`原曲同人数据`(634)、`活动演出参与信息`(480)、`符卡信息框架（二次）`(431)、`参考资料`(371)、`符卡信息框架（二次cn）`(186)、`角色列表/框架`(166)、`角色配音`(164)、`通用符卡信息`(158)、`符卡引用`(128)、`灰底`(120)、`符卡技能信息框架2`(108)、`符卡技能信息框架`(97)、`符卡攻略信息`(86)、`角色同人数据`(75)、`附带文档信息框架`(73)、`TitleCon`(70)、`星级`(64)、`符卡列表框架`(36)、`新闻模板/角色信息`(30)、`pre`(27)、`通用技能道具`(23)、`新闻模板/广告`(20)、`对话表/页首`(20)、`成就表/页首`(13)、`版面`(10)、`幻想的音觉`(9)、`限制头部`(8)、`新闻模板/人物`(7)、`宽图`(6)、`文文新闻四格`(6)、`官方游戏列表`(5)、`符卡信息框架`(4)、`符卡信息`(4)、`Unihan`(4)、`东方风自作曲同人数据`(3)、`相关报道`(3)、`IPA`(2)、`ZUN参与作品`(2)、`官方音乐CD列表`(2)、`CP列表框架`(1)、`QQ群列表`(1)、`东方决斗乡卡片`(1)、`东方祀争录卡牌`(1)、`其他概念列表`(1)、`原曲列表`(1)、`头像框`(1)、`官方出版物列表`(1)、`官方游戏作品版本信息`(1)、`渐变色文字`(1)、`纪念日`(1) | 新增的全部类名与 `data-thb-*` 在 Android 源码中 **0 处读取**；绝大多数是标准 `wikitable` / `<dl>` / `<pre>` / 行内文本，无需任何额外契约 |

---

### 4.5 附表（独立通道）：与语义契约剥离的“现网真实 Bug / 暗色模式缺陷”建议单

在审视 198 个模板过程中，确实排查出了一批客观存在的现网小 Bug。建议将这些修复**彻底从“客户端语义化改造包”中剥离**，仅作为纯站内质量的善意 Bug Report 递交给 Gzz / アナスターシャ 自主决定是否修复，**不附带任何 `template-*` 或 `data-thb-*` 契约要求**：

| 优先级 | 模板 / 页面 | 现网缺陷说明 | 最小纯修复建议（零契约夹带） |
| :-: | :--- | :--- | :--- |
| **高** | `模板:Info` | `border-left: 10px solid {{{color:#1e90ff}}}` 误用冒号导致默认蓝色左边框 CSS 语法破损 | 将冒号改为竖线 `{{{color|#1e90ff}}}` |
| **高** | `模板:Netease` | `playlists` 分支 `id={{{1}}}}` 多出一个右花括号导致歌单嵌入损坏 | 删除多余的 `}` |
| **高** | `模板:官方音乐文件` / `模板:东方风自作曲音乐文件` | 表头多出 1 个未闭合 `<tr>`，且 `MP3格式` 行尾缺少 `</td></tr>` | 删除多余 `<tr>`，补齐 `</td></tr>` |
| **中** | `模板:漫才信息` | 剧透折叠区缺少 1 个闭合 `</div>` | 末尾补齐 1 个 `</div>` |
| **中** | `模板:东方决斗乡卡片` | `tabs` 行 `align="center" "{{!}}` 存在多余孤立引号 `"` | 删除孤立引号 `"` |
| **中** | `模板:扫图模板`、`模板:休止`、`模板:结束` | 硬编码 `Black` 黑字在 Citizen 夜间模式下几乎不可见 | `休止`/`结束` 直接去掉 `{{color:Black|...}}` 改为 `'''休止'''`/`'''结束'''`；`扫图模板` 改为 `color: var(--color-base, inherit)` |
| **低** | `首页/近期热点` | “最近更新官方词条”与“近期热点”两个并列 `<div>` 复用重复 `id="a-news-news"` | 若不影响站内 CSS/JS，可改用 class 或区分 ID |
| **低** | `模板:剧透提示` | 使用已废弃 HTML4 `<font color=Red>`，且固定 `id="spoiler"` 同页多次调用重复 | 换 `<span style="color:red;">` 并去掉固定 `id`（MW 1.47 Linter 清洁） |
| **低** | `模板:Image label` / `模板:Quote classic` | 分别存在 `color: {{{color:}}}` 冒号笔误与 `</div >` 空格（目前仅模板文档使用） | 顺手清理或标记废弃即可 |

---

## 五、客户端侧的同步反思与后续行动建议（仅规划，不改代码）

为了配合这份更克制的轻量规范，后续 Android 客户端侧也应主动做“减法”，把本该客户端自己扛的活扛稳，不把负担甩给站方：

1. **瘦身 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt)**：清理从未落地的 4 个幽灵属性（`data-thb-block`/`slot`/`track-no`/`variant`）、22 个未使用常量以及误配的 `data-thb-page-type`、`template-notice-text`、`template-status-badge` 降级逻辑。
2. **补齐客户端零侵入小能力（总计不到 20 行代码）**：
   - 在 [`MediaEmbedParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/media/MediaEmbedParser.kt) Pass 2 补上 `bandlab.com/embed/?id=` 与 `store.steampowered.com/widget/` 两条 `iframe` 正则（彻底摆脱对 7 个嵌入模板的改造需求）；
   - 在 [`WikiHtmlParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/WikiHtmlParser.kt) 移除对 `template-status-badge` 的无色 `KeyCap` 强制覆盖，让 `{{color:...}}` 状态字继续保留站方原色；
   - 在 [`DataTableParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/datatable/DataTableParser.kt) 优先消费 `data-thb-audio-url`（对接 P0 两个 MIDI 音乐文件模板），保留 MD5 算桶作为无契约兜底。
3. **对外沟通策略（给 Gzz / アナスターシャ 的一句话同步口径）**：
   - 坦诚认同 Gzz 的 4 点反馈，主动撤回 198 模板全量包中的 133 个过度改动（含全部 0 正文模板、10 个拆 `{{color}}` 状态模板、22 种冗余 `data-thb-*` 和万页无效缓存改动）；
   - 仅递交 **21 个 P0 核心单处纯加类模板（+ 12 个 P1 可选配对）**、**1 份 30 秒能读完的轻量规范草案（≤ 8 类名 + 1 属性，且承诺客户端永不强依赖）**，以及 **1 份完全解耦的现网小 Bug 善意清单**。
