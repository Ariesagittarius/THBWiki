# THBWiki 模板语义化统一规范与新站重构方案（v1.0 体系草案）

> **文档定位**：面向 THBWiki 站方（MW 1.47 + Citizen 新站统一模板重构、未来新模板与 Lua 模块编写）及第三方阅读器/客户端（如 THBWiki-Android 同步重构对齐）的**长期共享 HTML 语义体系规范**。
> **文档性质**：只读分析与规范设计文档（不修改 Android 源码，不覆盖现有模板目录）。
> **衔接前序审计**：保留 [TEMPLATE_CONTRACT_REVIEW_AND_SPEC.md](file:///D:/Antigravity/project/THBWiki-Android/docs/handoff/TEMPLATE_CONTRACT_REVIEW_AND_SPEC.md) 中已验证的工程红线（剔除零正文噪声、不破坏公共基础模板复用、消除冗余/错位 `data-thb-*` 与双端漂移），并基于新站统一重构前提全面转向**正向体系建设**。
> **制定日期**：2026-12-24

---

## 零、三项核心前提与架构目标

本规范基于以下三项明确协作共识构建：
1. **双端协同对齐**：客户端将主动重构 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt) 及所有模板解析器以 100% 对齐站方定稿规范，**不以“当前客户端是否已写好解析代码”限制站内合理语义化**。
2. **全站统一重构窗口**：站方认可借新站上线契机做一次广范围、系统化的模板语义规范建设，目标不是“给 20 个痛点打补丁”，而是**为 THBWiki 未来 5–10 年的 Wikitext / TemplateStyles / Lua 模板建立一套统一语言**。
3. **无历史缓存重建包袱**：两个月后新站点（MediaWiki 1.47 + Citizen）切流时全站缓存将整体重建，因此高频核心模板（如 `词条头部`、`同人志信息`、`同人专辑信息`、`专辑曲目列表`、`同人封面信息/顶部`）可以放心纳入统一收口，一次性消除全站历史命名割裂。

**本次体系重构的定量收口目标**：
- 覆盖范围：从现有 198 模板包中**精准纳入 131 个正文核心与专题模板（+ 5 个可选分类/文件页模板，合 68.7%）**，坚决剥离 **62 个（31.3%）** 废弃/纯文档/拆 `{{color}}`/可自动继承/纯普通表噪音；
- 词表收敛：将原包中碎片化的 **258 个杂乱类名（107 个前缀）** 收敛为 **四层正交体系（约 20 个原语家族 + 严格受控变体 + 7 个全站通用槽位后缀 + 4 个横切行为类）**；
- 数据属性收敛：将原包 **23 种 `data-thb-*`** 收敛为 **4 个正交媒体资源属性**（日期/语言/提示全部回归标准 HTML5，JS 交互回退回归无值工具类），让站内维护者**1 分钟查表即可写对，零心智负担**。

---

## 一、长期双向互惠价值：为什么这是站方与客户端的“双赢基建”

这套语义规范不是“站方为了迁就某一个 Android App 而额外背负的兼容债”，而是 THBWiki 迈向 **MW 1.47 + Citizen + TemplateStyles + Lua 现代化架构** 的公共语义底座：

| 收益维度 | 对 THBWiki 网页端（站方）的直接收益 | 对客户端 / 站内工具 / 第三方生态的收益 |
| :--- | :--- | :--- |
| **1. Citizen 日/夜双主题与全站样式统一** | 过去 28 个信息框模板各写各的 `wikitable` / `doujininfo` / `border="0"`，改一处圆角或暗色边框要改 28 个模板。统一挂 `.template-infobox`、`.template-quote`、`.template-notice` 后，**在 `Citizen.css` 或公共 TemplateStyles 中写一套 CSS 即可接管全站同族组件**，并天然接入 `--color-base` / `--surface-*` 暗色变量，无需在模板里到处写死内联 `style`。 | 客户端直接按标准语义家族映射到原生 Compose 卡片与暗色主题色板，彻底消除按中文表头/像素宽度/SVG 文件名盲猜的脆弱代码。 |
| **2. 移动端窄屏响应式统一治理** | 现网响应式双份图各自为战（`同人封面信息/顶部` 叫 `.cover-artwork-mobile`，`店铺特典` 叫 `.bonus-image-mobile`），分栏表 `<table border="0">` 在手机浏览器撑破布局。统一 `.template-mobile-duplicate` 与 `.template-layout-split` 后，**网页端只需一套全局 `@media` 规则就能自动实现全站双栏折单栏与移动端副本去重**。 | 阅读器一行选择器精准剔除重复图、优雅拆包双栏布局为竖向阅读流，不再把设定集正文拆坏或把说明书数据表误拆。 |
| **3. MW 1.47 Parsoid 与 Linter 演进友好** | MW 1.47 逐步强化 Parsoid HTML5 严格解析与 Linter 告警（废弃标签 `<font>`、未闭合标签 `<tr>`/`</div>`、暗色无感知底色、重复 `id`）。统一语义外壳配合渐进式 HTML5 规范（如 `<time>`、`lang`、消除无意义冒号缩进 `<dl><dd>`），直接降低全站 Linter 债。 | MW 1.39 与 MW 1.47 跨版本切换零阵痛；解析器不再被畸形 DOM 嵌套或版本差异（如 `.mw-heading` 包裹）击穿。 |
| **4. 延展 THBWiki 既有的 Lua + TemplateStyles 范式** | THBWiki 近年自建的现代模板（如 `模板:捏他列表` `.neta-card/-title/-content/-footer`、`模板:详细作品信息` `.detail_work-*`、`模板:锚点` `.anchor-*`、`模板:简单对话Beta` `.dialogue-*`）**已经自发走向组件化 BEM 风格**。本规范正是将这种优秀实践制度化，为未来 `模块:*` 提供统一的“公共接口层”。 | 未来站方用 Lua 重写任意旧模板或上线全新专题模板时，只要遵守家族+槽位约定，**老版本客户端无需发版就能自动正确渲染**！ |
| **5. 无障碍（WAI-ARIA）与开放数据生态** | 装饰引号/图标规范补 `|link=|alt=`、语义角色清晰，改善读屏器体验；站内小工具（Gadgets）、Bots、全文检索引擎、未来 iOS/小程序/桌面阅读器全部共享同一套低耦合 DOM 契约。 | 形成“站方一次语义化，多端长期复用”的良性循环，而不是为每个外部工具单独打补丁。 |

> **给站方的免责铁律（零维护枷锁承诺）**：本规范中所有 `template-*` 类名与 `data-thb-*` 属性均遵循**渐进增强（Progressive Enhancement）**原则。客户端承诺永远保留标准 HTML 降级渲染能力——即使未来站方修改或重构某个模板时漏写、调整或移除了某个标记，客户端也绝不会崩溃、白屏或丢内容。站方始终保有对模板结构与视觉的 100% 自主权。

---

## 二、核心设计：四层正交语义体系（1 分钟查表规范）

现有 198 模板包之所以膨胀出 **258 个类名 + 23 种 `data-thb-*`**，根源在于把“组件角色、业务实体名、子槽位、状态属性、媒体元数据”全部混成了一层平铺命名。本规范将其拆解为 **四层正交结构**：

```text
  [第 1 层：语义原语家族]   template-<family>            ← 必选，决定“组件是什么”，固定小词表
  [第 2 层：语义细分变体]   template-<family>-<variant>  ← 按需，仅当样式或交互需区分时添加
  [第 3 层：统一内部槽位]   template-<family>-<slot>     ← 按需，仅当内部子区块存在歧义时添加
  [第 4 层：横切行为工具]   template-<utility>           ← 按需，可叠加在任何元素上的行为声明
  [数据属性层：资源元数据]  data-thb-<key>               ← 严格准入，仅用于音视频资源定位
```

### 2.1 第 1 层：标准语义原语家族总表（Core Families — 20 个正交家族）

所有纳入重构的 THBWiki 模板（以及未来新增模板、Lua 模块）均归入以下 **4 大组、20 个标准原语家族**。**重要原则：只要只是普通二维信息展示表，直接使用标准 `class="wikitable"` 即可，不强行编造 `template-*` 家族。**

#### A. 通用块级容器（7 个）

| 家族类名 | 语义角色 | 典型归属模板 / 场景 | 允许的标准变体（第 2 层） | 标准槽位（第 3 层） |
| :--- | :--- | :--- | :--- | :--- |
| **`template-infobox`** | 词条主体键值信息框 | 全站全部 28 个官方/同人实体信息框、`设定集模板/头部信息` | 默认**不加实体后缀**；仅当设定集无边框或站方需按大类统一样式时，最多使用 `-book` / `-official` / `-doujin` | *(复用现网 `th`/`td`/`.label`/`.text`)* |
| **`template-quote`** | 独立引用块（非普通正文段落） | `Tquote`、`Rquote`、`Cquote 2`、`Quote` | `-tquote`（直角引号）、`-rquote`（双引号）、`-classic`（经典框） | `-body`、`-cite`、`-decor` |
| **`template-notice`** | 页面顶部说明、警示、提示横幅 | `词条头部`、`Ambox/core`、`Info`、`剧透提示`、`限制头部` | `-header`（词条头部）、`-info`、`-spoiler`、`-danger`、`-warning` | `-title`、`-body` |
| **`template-hatnote`** | 顶部引导、消歧义、分类主条目 | `消歧义`、`Rellink`、`Catmain`、`Catmore` | `-catmain`、`-catmore` | *(无需子槽位)* |
| **`template-collapsible`** | 独立折叠容器（表格或块级） | `Hide`、`折叠框`、`并行折叠框` | `-hide`（单列隐藏表） | `-title`、`-body` |
| **`template-layout-split`** | **纯视觉多栏排版壳**（非数据表） | `设定集模板/框架` 及未来所有左右分栏壳 | `-book`（设定集双栏） | `-main`、`-side` |
| **`template-nav`** | 局部翻页/章节导航条 | `子页导航`、`设定集模板/报纸导航` | `-subpage`（上下页翻页）、`-toc`（专题目录） | `-prev`、`-center`、`-next` |

#### B. 媒体与外部嵌入（3 个）

| 家族类名 | 语义角色 | 典型归属模板 / 场景 | 允许的标准变体（第 2 层） | 标准槽位 / 属性 |
| :--- | :--- | :--- | :--- | :--- |
| **`template-embed`** | 外部音视频/互动卡片嵌入 | `Youtube`、`SoundCloud`、`Nico`、`Netease`、`Vimeo`、`bandlab`（及未来 `bilibili`/`thvideo` 统一） | `-group`（仅用于 `专辑音频` 等分发外包壳） | 属性：`data-thb-platform`、`data-thb-id`、可选 `data-thb-type` |
| **`template-audio`** | 站内原生音频播放与音乐文件区 | `音频播放`、`音乐室音频文件`、`官方音乐文件`、`东方风自作曲音乐文件` | `-files`（音乐文件汇总表） | 槽位：`-title`；MIDI 属性：`data-thb-audio-url` |
| **`template-media`** | 特殊图文/多图/全景图容器 | `符卡登场信息`、`循环纵列图像`、`宽图`（及未来 `并列图像` 对齐） | `-showcase`（左图右文展示卡）、`-gallery`（纵列多图）、`-wide`（横滑全景图） | 槽位：`-media`、`-body` |

#### C. 专题结构化表格与卡片（5 个高频固定原语 + 3 个东方百科专属领域表簇）

| 家族类名 | 语义角色 | 典型归属模板 / 场景 | 允许的标准变体（第 2 层） | 标准槽位（第 3 层） |
| :--- | :--- | :--- | :--- | :--- |
| **`template-tracklist`** | 专辑曲目表 / 视频节目单 | `专辑曲目列表`、`官方CD曲目列表`、`视频节目列表` | `-video`（视频节目单） | *(复用现网 `.title`/`.time`/`.label`/`.text`)* |
| **`template-store-links`** | 购买/通贩渠道汇总表 | `通贩列表`（从 `.doujininfo` 解耦） | *(无需变体)* | *(复用现网 `.label`)* |
| **`template-booth-list`** | 展会摊位目录表 | `摊位列表` + `摊位信息`（从 `.doujininfo` 解耦） | *(无需变体)* | `-row`、`-code`、`-circle`、`-official`、`-promo`、`-note` |
| **`template-sysreq`** | 游戏/软件配置需求表 | `软件配置需求`、`官方游戏配置需求`、`官方游戏配置需求日文` | *(无需中/日/同人后缀)* | *(标准两列键值行)* |
| **`template-card`** | 站内专题展示卡片（非词条主信息框） | `黑市/虹龙洞/兽王园卡牌`、`店铺特典`、`新闻模板/*` 报刊框×7、以及既有现代模板 `简单/详细作品信息`、`捏他列表`、`技能信息` | `-ability`（能力卡）、`-bonus`（店铺特典）、`-newspaper`（报刊专栏框）、`-work`（作品卡）、`-neta`（捏他卡）、`-skill`（招式卡） | `-title`、`-media`、`-body`、`-footer` |
| **`template-bilingual`** | 手工双语对照/对话/音乐室表（与扩展 `.tt-table` 互补） | `翻译表/页首`、`对话表/页首`、`MusicRoom（中文）`、`MusicRoom（二次）` | `-translation`、`-dialogue`、`-musicroom` | *(按列或复用 `.tt-*`)* |
| **`template-spellcard-table`** | 符卡/技能/官方说明书结构表簇 | 符卡列表/信息/攻略/技能框架（12 个模板）、`说明书机体/装备表格`×4 | `-guide`（攻略卡）、`-manual-spec`（官方无边框说明书表，防拆包器误拆） | *(标准 `wikitable` 结构)* |
| **`template-appearances`** | 登场记录/出场履历/参展汇总表簇 | `角色登场信息框架`×2、`角色登场信息`×2、`曲目出场信息框架`、`社团参展列表`、`引用曲目列表`、`活动演出参与信息` | `-stats`（同人数据统计表×3：`原曲/角色/东方风自作曲同人数据`） | `-row`、`-minor`（次要/客串登场） |

#### D. 行内语义原语（5 个）

| 家族类名 | 语义角色 | 典型归属模板 / 场景 | 允许的标准变体（第 2 层） | 标准槽位（第 3 层） |
| :--- | :--- | :--- | :--- | :--- |
| **`template-citation`** | 行内来源标注与参考文献 | `Fact`、`NoFact`、`二设代表作品`、`参考资料` | `-verified`（有据）、`-dubious`（存疑）、`-fanwork`（二设代表作）、`-ref`（完整参考文献） | `-scope`（被标注的正文范围） |
| **`template-badge`** | 行内轻量元信息徽章 / 按键指令 | `languageicon`（自动覆盖所有语种/墙外/时间子模板）、`失效标记`、`凭依华操作`、`深秘录操作` | `-meta`（语言/外链/状态元徽章）、`-input`（格斗出招指令）、`-group`（徽章+存档链接组合） | *(无需子槽位)* |
| **`template-heimu`** | 黑幕遮罩文本 | `黑幕` | *(保留既有 `.inside`)* | — |
| **`template-tooltip`** | 行内悬浮注释 | `H:title` | *(配合标准 `title="..."`)* | — |
| **`template-link`** | 特殊语义检索入口 / 外部链接框 | `专辑搜索链接`、`External`、`角色配音`（可选） | `-search`（流通检索）、`-external`（外链信息框）、`-credit`（配音/署名） | — |

#### E. 横切行为工具类（4 个 — 可正交叠加在任意组件或单元格上）

| 工具类名 | 行为声明（网页端 & 客户端共享含义） | 替代的旧碎片 / 冗余属性 |
| :--- | :--- | :--- |
| **`template-mobile-duplicate`** | 响应式双份 DOM 中**仅限移动端显示**的重复副本（桌面 CSS 隐藏；阅读器直接去重跳过） | 统一 `.cover-artwork-mobile`、`.bonus-image-mobile` 及未来所有重复图 |
| **`template-hidden-heading`** | 仅用于注册目录/页内跳转锚点、正文不渲染的隐藏标题 | 统一 `.hide-header` |
| **`template-web-only`** | 强依赖网页端 JS 脚本的动态交互模块（阅读器识别后不误判为 `navbox`，并优雅引导在浏览器中打开） | **直接替代 `data-thb-fallback="web-interactive"`**，零 `data-*` 负担，且网页 CSS 可直接选中 |
| **`template-group-cell`** | 数据表中的分组标题单元格（统一样式高亮与阅读器分组渲染） | 统一 `角色列表/蓝色表格`、`年表/蓝色表格` 等 |

> **首页门户说明**：`首页/近期热点` 属于站内唯一门户特例，沿用专属区段标识 `.template-home-section` + `.template-home-official-updates` / `.template-home-hot-news` 即可，不占通用正文原语词表。

---

### 2.2 第 2 层规则：何时允许新增“语义细分变体”？

为彻底杜绝“一模板一类名”导致 258 类名爆炸，确立 **2 条硬准入门槛**——新增 `template-<family>-<variant>` **必须至少满足其一**：
1. **网页端需要差异化样式**：Citizen 皮肤或 TemplateStyles 需要针对该变体写独立 CSS（如 `-tquote` vs `-rquote`、`-spoiler` vs `-info`、`-verified` vs `-dubious` vs `-fanwork`、`-ability` vs `-newspaper`）。
2. **客户端需要差异化交互/卡片形态**：原生渲染逻辑会因该变体采用不同组件或行为（如 `template-media-showcase` 渲染图文卡 vs `template-media-gallery` 渲染多图相册 vs `template-media-wide` 渲染横滑全景图）。

**明确禁止的反模式**：
- ❌ **按业务名词机械拆分子类**：28 个结构同构的信息框统一只挂 `template-infobox`（绝不造 `template-infobox-character-seihou`、`template-infobox-unnamed-chara` 等 28 个孤立类）；7 个报刊框统一挂 `template-card template-card-newspaper`（绝不拆 7 个 `-4koma`/`-ad`/`-person` 子类）；3 个配置需求统一挂 `template-sysreq`（不拆 `-doujin`/`-official`/`-official-ja`）。
- ❌ **给普通二维列表造专属类**：如 `QQ群列表`、`CP列表框架`、`官方游戏列表`、`附带文档信息框架`、`展会信息框架`，保留 `class="wikitable"`（配合 `sortable` / `mw-collapsible`）即可。

---

### 2.3 第 3 层规则：全站统一的 7 个标准插槽后缀

过去出现过 `Info` 叫 `template-info-text`、`Hide` 叫 `template-collapsible-body`、客户端却查 `template-notice-text` 的命名打架。本规范统一全站插槽词表，**所有家族只能从这 7 个标准后缀中选取**（按需使用，结构无歧义时可省略）：

| 标准槽位后缀 | 统一含义 | 示例 |
| :--- | :--- | :--- |
| **`-title`** | 组件标题栏 / 折叠标题 / 音频标题 | `template-collapsible-title`、`template-audio-title`、`template-card-title` |
| **`-body`** | 组件主内容区 / 提示正文 / 引用正文 / 图文说明 | `template-notice-body`、`template-quote-body`、`template-collapsible-body`、`template-media-body` |
| **`-cite` / `-footer`** | 引用出处（`-cite`）或卡片页脚（`-footer`） | `template-quote-cite`、`template-card-footer` |
| **`-media`** | 卡片主图 / 预览媒体区 | `template-media-media`（或简化为 `template-showcase-media`）、`template-card-media` |
| **`-decor`** | **纯装饰元素**（读屏器与阅读器自动忽略） | `template-quote-decor`（引号 SVG 格） |
| **`-scope`** | 行内标注所覆盖的文本范围 | `template-citation-scope` |
| **`-prev` / `-center` / `-next`** | 导航条方向槽位 | `template-nav-prev`、`template-nav-center`、`template-nav-next` |

---

### 2.4 第 4 层规则：`data-thb-*` 严格准入边界（23 → 4 的极限收敛）

**唯一准入铁律**：
> **“凡是能从可见 HTML 文本、标准标签、CSS 类名或已有 HTML5 属性读出的信息，一律禁止造 `data-thb-*`！”**

按此铁律，全站 `data-thb-*` **严格限定在“音视频资源定位”单一领域，总共只有 4 个合法属性**：

| 合法 `data-thb-*` 属性 | 适用家族 | 必须满足的使用场景 | 为什么需要它（网页端 & 客户端共同价值） |
| :--- | :--- | :--- | :--- |
| **`data-thb-audio-url`** | `template-audio` | **仅限** HTML 中无 `<audio src="...">` 的站内音频/MIDI 文件链接（取 `{{filepath:...}}`） | 消灭客户端硬编码 MD5 分桶 URL 算法；也为网页端未来一键在线试听 MIDI 小工具提供标准直链 |
| **`data-thb-platform`** | `template-embed` | 外部音视频嵌入（`youtube` / `soundcloud` / `nico` / `netease` / `vimeo` / `bandlab` / `bilibili` / `thvideo`） | 统一外站播放器语义，**未来站方若在 Citizen 中改用纯 JS 懒加载占位符（静态 HTML 不再直接吐 `<iframe>`）以提升首屏性能，客户端与站内脚本仍能 100% 稳定提取外站资源！** |
| **`data-thb-id`** | `template-embed` | 同上，对应平台的原始资源 ID | 同上，与 `data-thb-platform` 成对出现 |
| **`data-thb-type`** *(可选)* | `template-embed` | **仅限**同一平台存在多种资源形态时（如 `SoundCloud`/`Netease` 的 `track` / `album` / `playlist`） | 避免从各平台不一致的数字代号（如网易云 `type=0/1/2`）反推类型 |

**原 198 模板包中其余 19 种 `data-thb-*` 的规范替代去向**：
- 日期/时间类（`data-thb-date`、`data-thb-end`、`data-thb-tz`）→ **改用标准 HTML5 `<time datetime="YYYY-MM-DD">` 标签**（MediaWiki 原生允许，兼顾搜索引擎与浏览器时区脚本）；
- 语言类（`data-thb-lang`）→ **改用标准 HTML5 `lang="ja"` / `lang="en"` 属性**（MW Sanitizer 原生白名单，还能触发浏览器自动切换日文字体渲染！）；
- 可读标签类（`data-thb-label`）→ **沿用标准 `title="..."` 属性**，不写重复中文默认串；
- 交互回退类（`data-thb-fallback`）→ **改用横切工具类 `template-web-only`**；
- 视觉/状态/分类冗余类（`data-thb-status`、`data-thb-page-type`、`data-thb-media`、`data-thb-rating`、`data-thb-codepoint`、`data-thb-shop`、`data-thb-shop-name`、`data-thb-audio-file`、`data-thb-audio-src`、`data-thb-audio-id`、`data-thb-audio-type`、`data-thb-midi-file`、`data-thb-rating-cond`）→ **全部废止**（信息已在 `class`、`<audio src>`、`title` 或正文中完整存在）。

---

### 2.5 公共基础模板与 Lua 模块协作规范（DRY 原则与可复用样板）

这是回应站方“不能破坏公共基础模板复用”的长期工程规范：

#### 原则 1：永远在“基模板”加语义，禁止拆散或复制到子模板
1. **`{{color:...}}` 保护红线**：绝不为了加 class 而把 `'''{{color:LimeGreen|有效}}'''` 拆成手写 `<span style="...">`。
   - 彩色状态词本身依赖颜色区分含义，**保持 `{{color:...}}` 原样即可**；
   - `休止`/`结束` 的 Citizen 暗色黑字问题，直接删掉 `{{color:Black|...}}` 写成 `'''休止'''`/`'''结束'''` 即可自动继承皮肤正文色；
   - 若未来某基于 `{{color:...}}` 的模板确实需要容器级语义，**只在外层透明包裹** `<span class="template-badge ...">'''{{color:...|...}}'''</span>`。
2. **`{{languageicon}}` 单点收敛**：只需在 `模板:languageicon` 一处挂 `class="color-neutral-70 template-badge template-badge-meta{{#if:{{{class|}}}| {{{class}}}}}"` + 标准 `{{#if:{{{1|}}}|lang="{{{1}}}"}}`，**所有 8 个语种/墙外/时间子模板零修改自动继承**，无需单独改动 8 个子模板！
3. **`{{Ambox}}` / `{{Ambox/core}}` & `{{Info}}` 单点收敛**：在基模板挂 `template-notice` + `template-notice-body` 并透传可选 `{{{class|}}}`，上层 `施工提示`/`翻译提示` 等全部自动继承。

#### 原则 2：既有模板改造遵守“最小原位增强”，不强行重写 DOM
- **保留全部历史类名**（`wikitable`、`doujininfo`、`musicTable`、`ambox`、`mw-collapsible`、`inside`、`hide-header`、`cover-artwork-mobile`、`thcsearchlinks`、`Template-Fact`、`bg-color-*`），避免破坏现网任何站内 CSS、用户脚本或 Gadget。
- **不为了加语义而重做复杂 DOM**：例如 `Tquote`/`Rquote`/`Cquote 2`，**现网原位**在现有外层 `<div>`、正文 `<div>`、出处 `<div>` 与装饰引号 `<div>` 追加 `template-quote` / `template-quote-body` / `template-quote-cite` / `template-quote-decor` 即可实现 100% 确定性解析，不必重写成 3 层 `<blockquote>`（待未来站方主动用 TemplateStyles + Lua 重写引用框时再一并重构 DOM）。
- **语义改动与样式/暗色 Bug 修复解耦**：纯语义加类与语法/配色 Bug 修复分批或分记录提交，确保回滚独立清晰。

#### 原则 3：新 Lua 模块开发规范（可直接复用的 `mw.html` 样板）
未来站方在 `模块:*` 中新建或重写模板时，推荐直接按以下标准模式输出（或抽为 `模块:libsemantic` 极简辅助函数）：

```lua
-- 示例 1：Lua 输出标准信息框（不拼实体后缀，保留 wikitable 兼容）
local root = mw.html.create('table')
    :addClass('wikitable')
    :addClass('template-infobox')
-- 若确有大类视觉差异，仅可加少量公共主题变体：:addClass('template-infobox-official')

-- 示例 2：Lua 输出标准专题卡片（如新能力卡 / 作品卡 / 报刊框）
local card = mw.html.create('div')
    :addClass('template-card')
    :addClass('template-card-ability')
card:tag('div'):addClass('template-card-title'):wikitext(args.title)
card:tag('div'):addClass('template-card-media'):wikitext(args.image)
card:tag('div'):addClass('template-card-body'):wikitext(args.desc)

-- 示例 3：Lua 输出外部媒体嵌入（兼顾现网 iframe 与未来 Citizen 懒加载占位）
local embed = mw.html.create('div')
    :addClass('template-embed')
    :attr('data-thb-platform', 'netease')
    :attr('data-thb-id', args.id)
    :attr('data-thb-type', args.kind or 'track')
```

#### 新模板上线 30 秒 5 项自检表（贴在站内规范页顶部）
- [ ] **1. 它是正文组件吗？**（仅文档/用户/帮助页使用则无需挂规范类）
- [ ] **2. 它是普通数据表吗？**（是 → 用 `class="wikitable"` 结束；否 → 查 2.1 表选 **1 个** `template-<family>`）
- [ ] **3. 真的需要变体类吗？**（仅当网页 CSS 或客户端行为需要区分时，才加 1 个 `template-<family>-<variant>`）
- [ ] **4. 复用基础模板了吗？**（绝不拆散 `{{color:...}}` / `{{languageicon}}` / `{{Ambox}}`）
- [ ] **5. 没乱加 `data-thb-*` 吧？**（仅音视频直链/外站 ID 使用 4 个白名单属性；日期用 `<time>`、语言用 `lang`、JS 交互加 `template-web-only`）

---

## 三、新前提下 198 模板包的重构范围重整（面向 2 个月新站窗口）

基于“**新站整体清缓存 + 站方统一建立全站语义性 + 客户端同步对齐**”的新前提，将现有 `thbwiki-templates-by-risk` 中的 **全部 198 个模板** 互斥重整为 **3 个上线波次（共 131–136 个）+ 1 个坚决剔除池（62 个）**（`69 + 62 + 5 + 62 = 198`，零重复、零遗漏）：

### 3.1 总览分布

| 分组 | 模板数 | 占比 | 定位与执行策略 |
| :--- | :---: | :---: | :--- |
| **Wave 1：全站核心原语与公共基模板** | **69** | **34.8%** | **新站上线前优先落地**。一次性统一全站 28 个信息框、消除 `.doujininfo` 与裸表歧义、收口全部公共基模板与通用行为工具类 |
| **Wave 2：音视频与多模板专题领域家族** | **62** | **31.3%** | **新站第二波 / 与 Lua 重构并行**。统一外部音视频嵌入、站内音频/MIDI、曲目表、能力卡、报刊框、符卡/登场/统计家族及纯 JS 交互组件 |
| **Wave 3：分类页 & 文件页扩展命名空间** | **5** | **2.5%** | **可选波次**（`ns=14` / `ns=6`），视站方对分类页与文件页样式统一规划决定是否顺手带入 |
| **剔除池：仍应坚决排除的噪音与反模式** | **62** | **31.3%** | 零正文引用（15）、保护 `{{color:...}}`（10）、基模板已自动继承（8）、无组件语义的普通表/微样式（29） |
| **合计** | **198** | **100.0%** | — |

---

### 3.2 Wave 1：全站核心原语与公共基模板（69 个 — 新站第一波）

| 模块 | 数量 | 涵盖模板清单 | 按 v1.0 规范修正后的精确改动（对比原 198 包的优化点） |
| :--- | :---: | :--- | :--- |
| **1. 全站信息框大一统** | **28** | `同人志信息`、`同人专辑信息`、`同人社团信息`、`人物信息`、`同人软件信息`、`同人角色信息`、`周边信息`、`官方曲目信息`、`模型周边信息`、`同人视频信息`、`设定集模板/头部信息`、`东方风自作曲曲目信息`、`官方角色信息`、`官方场景信息`、`官方CD信息`、`官方游戏信息`、`公司会社信息`、`官方出版物信息`、`光盘角色2`、`官方角色信息（西方）`、`光盘角色`、`东方关联人物信息`、`种族信息`、`官方周边信息`、`未命名角色`、`软盘角色`、`MUGEN角色信息`、`官方关联角色信息` | **统一只追加 1 个类 `template-infobox`**（`设定集模板/头部信息` 可选附 `template-infobox-book`）；**彻底删除 28 个孤立实体后缀**（不再造 `-character-seihou` 等），全站 7 万+ 词条信息框 100% 归口！ |
| **2. 高频无类结构与撞车解耦** | **18** | `通贩列表`、`摊位列表`、`摊位信息`、`子页导航`、`设定集模板/报纸导航`、`符卡登场信息`、`设定集模板/框架`、`软件配置需求`、`官方游戏配置需求`、`官方游戏配置需求日文`、`Tquote`、`Rquote`、`Quote`、`Cquote 2`、`说明书机体表格`、`说明书机体日文表格`、`说明书装备表格`、`说明书装备日文表格` | • `通贩列表` → `template-store-links`；`摊位列表`+`摊位信息` → `template-booth-list` + 6 列槽位<br>• `子页导航` → `template-nav template-nav-subpage` + `-prev`/`-center`/`-next`（删多余箭头格类）；`报纸导航` → `template-nav template-nav-toc`<br>• `符卡登场信息` → `template-media template-media-showcase` + `-media`/`-body`<br>• `设定集模板/框架` → `template-layout-split`（可纯加类，HTML4 清理独立评估）<br>• 配置需求×3 → 统一 `template-sysreq`（删 3 个多余后缀）<br>• 引用×4 → **`Tquote`/`Rquote`/`Cquote 2` 改回原位纯加类**（`template-quote` + `-tquote`/`-rquote` + `-body`/`-cite`/`-decor`），不强行重写 6 层 DOM<br>• 说明书表×4 → 统一 `template-spellcard-table template-spellcard-table-manual-spec`（删 4 个孤立后缀） |
| **3. 公共基模板与横切行为基建** | **23** | `词条头部`、`Ambox`、`Ambox/core`、`Info`、`剧透提示`、`限制头部`、`Hide`、`折叠框`、`并行折叠框`、`languageicon`、`失效标记`、`Fact`、`NoFact`、`二设代表作品`、`同人封面信息/顶部`、`店铺特典`、`黑幕`、`隐含标题`、`H:title`、`循环纵列图像`、`宽图`、`专辑搜索链接`、`External` | • `词条头部` → `template-notice template-notice-header`（**删除错位的 `data-thb-page-type`**，保留现网 `title` 与 `{{{类型|}}}` 类）<br>• `Ambox`/`Ambox/core`/`Info`/`剧透提示`/`限制头部` → 统一 `template-notice` + **`template-notice-body`**（修复 `Info` 冒号 Bug 与槽位名不统一问题）<br>• `Hide`/`折叠框`/`并行折叠框` → 统一 `template-collapsible` + `-title`/`-body`<br>• `languageicon` → `template-badge template-badge-meta` + 标准 `lang` 属性（**自动覆盖 6 个语种/墙外/时间子模板**）；`失效标记` 外包 `template-badge-group`<br>• `Fact`/`NoFact`/`二设代表作品` → 统一 `template-citation` + `-verified`/`-dubious`/`-fanwork` + `-scope`<br>• `同人封面信息/顶部`、`店铺特典` → 挂 `template-mobile-duplicate`（`店铺特典` 另挂 `template-card template-card-bonus`）<br>• `黑幕` → `template-heimu`；`隐含标题` → `template-hidden-heading`；`H:title` → `template-tooltip`；`循环纵列图像` → `template-media template-media-gallery`；`宽图` → `template-media template-media-wide`<br>• `专辑搜索链接` → `template-link template-link-search`（**删冗余 `data-thb-label`**）；`External` → `template-link template-link-external` |

---

### 3.3 Wave 2：音视频与多模板专题领域家族（62 个 — 新站第二波 / 与 Lua 协同）

| 模块 | 数量 | 涵盖模板清单 | 按 v1.0 规范修正后的精确改动 |
| :--- | :---: | :--- | :--- |
| **1. 外部嵌入与音频/曲目体系** | **14** | `Youtube`、`SoundCloud`、`Nico`、`Netease`、`Vimeo`、`bandlab`、`专辑音频`、`官方音乐文件`、`东方风自作曲音乐文件`、`音频播放`、`音乐室音频文件`、`专辑曲目列表`、`官方CD曲目列表`、`视频节目列表` | • 6 个外部嵌入 → `template-embed` + `data-thb-platform` + `data-thb-id`（`SoundCloud`/`Netease` 可选 `data-thb-type`，顺修 `Netease` 多余 `}` Bug）；`专辑音频` 仅挂 `template-embed-group`（**删冗余 `data-thb-audio-id/type`**）<br>• 2 个 MIDI 音乐文件 → `template-audio template-audio-files` + MIDI 专属 **`data-thb-audio-url="{{filepath:...}}"`**（**删冗余 `data-thb-midi-file`**，顺修表内 `<tr>`/`</td></tr>` Bug）<br>• `音频播放`/`音乐室音频文件` → 轻量 `template-audio` + `-title`（**删与 `<audio src>` 重复的 `data-thb-audio-src/file/url`**）<br>• 3 个曲目表 → 统一 `template-tracklist`（`视频节目列表` 附 `-video`） |
| **2. 正作能力卡 & 报刊专栏框** | **10** | `黑市卡牌`、`虹龙洞卡牌`、`兽王园卡牌`、`新闻模板/角色信息`、`新闻模板/广告`、`新闻模板/人物`、`文文新闻四格`、`幻想的音觉`、`相关报道`、`版面` | • 3 张能力卡 → 统一 `template-card template-card-ability`（删 `-th18`/`-th185`/`-th19` 后缀）<br>• 7 个报刊框 → 统一 `template-card template-card-newspaper`（删 7 个孤立叶子类名，一套 Citizen CSS 管全站报刊框！） |
| **3. 手工双语/对话/音乐室** | **4** | `翻译表/页首`、`对话表/页首`、`MusicRoom（中文）`、`MusicRoom（二次）` | 统一收口 `template-bilingual` + `-translation` / `-dialogue` / `-musicroom` |
| **4. 符卡与技能表家族** | **12** | `符卡登场信息目录`、`符卡信息框架（二次）`、`符卡信息框架（二次cn）`、`通用符卡信息`、`符卡引用`、`符卡技能信息框架`、`符卡技能信息框架2`、`符卡攻略信息`、`符卡列表框架`、`通用技能道具`、`符卡信息框架`、`符卡信息` | 全部归口 `template-spellcard-table`（`符卡攻略信息` 可附 `-guide`），彻底消灭 10+ 个分散的符卡表命名；`符卡攻略信息`/`符卡信息` 可纯加类，不强制混改 HTML4 属性 |
| **5. 登场履历与统计表家族** | **12** | `角色登场信息框架`、`官方角色登场信息框架`、`角色登场信息`、`官方角色登场信息`、`角色列表/蓝色表格`、`年表/蓝色表格`、`原曲同人数据`、`角色同人数据`、`东方风自作曲同人数据`、`引用曲目列表`、`社团参展列表`、`曲目出场信息框架` | • 登场框架×2 + 行×2 → `template-appearances` + `-row` + `-minor`（**删与 `.bg-color-*-30` 重复的 `data-thb-media`**）<br>• 蓝色分组格×2 → 统一 `template-group-cell`（删 2 个孤立子类）<br>• 统计表×3 → 统一 `template-appearances template-appearances-stats`<br>• `引用曲目列表`/`社团参展列表`/`曲目出场信息框架` → 统一 `template-appearances` |
| **6. 纯 JS 交互组件** | **3** | `日历`、`捏他列表筛选`、`列表角色筛选` | 统一挂横切类 **`template-web-only`**（**取代 `data-thb-fallback="web-interactive"`**），全站清晰标记依赖网页端 JS 的交互面板 |
| **7. 行内署名/格斗指令/文档/首页** | **7** | `凭依华操作`、`深秘录操作`、`参考资料`、`角色配音`、`活动演出参与信息`、`纯文本文档`、`首页/近期热点` | • 格斗操作×2 → 统一 `template-badge template-badge-input`（删 `-th145`/`-th155`）<br>• `参考资料` → `template-citation template-citation-ref`；`角色配音` → `template-link template-link-credit`<br>• `活动演出参与信息` → `template-appearances`；`纯文本文档`（ns=506）→ 消除冒号 `<dl>` 改标准 `div`；`首页/近期热点` → `.template-home-section` 区分两栏 |

---

### 3.4 Wave 3（可选扩展命名空间，5 个）与坚决剔除池（62 个）

- **Wave 3（5 个，非正文命名空间，按站方需要决定是否纳入）**：
  - 分类页（`ns=14`）：`Catmain`、`Catmore`、`Rellink` → 归口 `template-hatnote`（顺手消除 `Catmain`/`Catmore` 行首冒号 `<dl><dd>`）；
  - 文件页（`ns=6`）：`图片来源`（`template-citation` 或保持独立）、`扫图模板`（已继承 `Info` 的 `template-notice`，独立修复夜间模式黑字 `color: var(--color-base, inherit)`）。
- **坚决剔除池（62 个 — 即便全站重构也不应加语义契约）**：
  1. **零正文废弃 / 纯模板文档 / 用户 / 帮助页（15 个）**：`Widget:取用限制`、`德文标记`、`Cuneiform`、`Fmbox`、`Image label`、`No`、`Oquote`、`Quote classic`、`Wide image-noborder`、`Yes`、`Yes2`、`code`、`代码演示`、`倒计时`、`Steam资料卡`。
  2. **不拆散 `{{color:...}}` 的源状态模板（10 个）**：`有效`、`失效`、`有源`、`无源`、`休止`、`持续`、`结束`、`转述`、`需代理`、`其他`（其中 `休止`/`结束` 建议直接删去 `{{color:Black|...}}` 修复暗色可读性）。
  3. **Wave 1 基模板已自动继承，无需多改一次的子模板（8 个）**：`墙外标记`、`日文标记`、`英文标记`、`当地时间标记`、`法文标记`、`韩文标记`（全部由 `languageicon` 覆盖）；`施工提示`、`翻译提示`（全部由 `Ambox/core` 覆盖）。
  4. **无特殊组件语义的普通 `wikitable` / 原生 HTML / 单页微工具（29 个）**：
     - 普通二维数据表（15 个，标准 `wikitable` 即终点）：`展会信息框架`、`展会信息调用`、`角色列表/框架`、`附带文档信息框架`、`TitleCon`、`成就表/页首`、`官方游戏列表`、`官方出版物列表`、`官方音乐CD列表`、`CP列表框架`、`QQ群列表`、`原曲列表`、`ZUN参与作品`、`官方游戏作品版本信息`、`其他概念列表`；
     - 单页冷门二创旧模板（4 个，其中真实语法 Bug 归入独立 Bug 修复单）：`吃土乡画师列表`、`东方祀争录卡牌`、`东方决斗乡卡片`、`漫才信息`；
     - 原生 HTML 标签 / 纯样式行内微工具（10 个）：`通贩网址`（外层已在 `通贩列表` 中，无需再加 2 个 `data-thb-shop*`）、`pre`（本身就是 `<pre>`）、`灰底`、`星级`、`渐变色文字`、`头像框`、`居中块`、`Unihan`、`IPA`、`纪念日`（若站方想语义化日期请用标准 HTML5 `<time datetime="...">`）。

> **附：独立现网真 Bug 清单（与语义规范解耦，供站方新站前顺手修复）**：`Info`（`{{{color:#1e90ff}}}` 冒号笔误）、`Netease`（`playlists` 多余 `}`）、`官方音乐文件`/`东方风自作曲音乐文件`（多余 `<tr>` 与缺 `</td></tr>`）、`漫才信息`（缺闭合 `</div>`）、`东方决斗乡卡片`（`tabs` 多余引号 `"`）、`剧透提示`（废弃 `<font>` 与重复 `id`）、`扫图模板`/`休止`/`结束`（Citizen 夜间模式硬编码黑字不可见）、`首页/近期热点`（两个相邻 `div` 重复 `id="a-news-news"`）。

---

## 四、防漂移治理机制与客户端同步对齐路线

要让这套规范在未来数年内**不再次演变成“站方一套、客户端一套”的双端漂移**，必须从制度与工具上同时落锁：

### 4.1 单一真相源（Single Source of Truth）+ 自动化契约体检
1. **站内发布规范主文档**：将本文第 2 章精简为站内项目页（如 `THBWiki:模板语义标记规范`），作为唯一权威定义；**凡是未登记在 20 个标准家族 + 4 个工具类 + 4 个 `data-thb-*` 白名单中的新符号，不进入跨端契约**。
2. **机器可读契约清单（`contract-v1.json`）**：随客户端仓库与模板构建脚本共享一份 ~100 行的 JSON 登记表（列出全部合法家族、变体、7 个槽位后缀与 4 个 `data-thb-*`）：
   - **模板侧准入脚本**：每次生成/审阅模板改动包（或未来审核新 Lua 模块）时自动执行 4 项检查：① 查 `einamespace=0|506|508|512` 禁止 0 正文模板混入；② 校验所有新增 `template-*` 与 `data-thb-*` 100% 命中白名单；③ 校验不得破坏既有历史类名与 `{{color:...}}`；④ 在 `test.thwiki.cc` 执行 `action=parse` 零 Linter/错误校验。
   - **客户端侧单测守卫**：单元测试直接断言 [`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt) 中的每个常量都 100% 与 `contract-v1.json` 一致，**彻底消灭“幽灵常量”与“零消费死契约”**。

### 4.2 客户端侧同步重构对齐清单（站方定稿后执行，本次不改代码）

一旦站方（Gzz / アナスターシャ）确认上述 v1.0 规范定稿，THBWiki-Android 将按以下清单一次性同步对齐：

| 客户端模块 | 同步重构对齐内容 |
| :--- | :--- |
| **[`TemplateContract.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/TemplateContract.kt)** | • 按 v1.0 四层词表重组常量（20 家族 + 合法变体 + 7 槽位 + 4 工具类 + 4 `data-thb-*`）<br>• 删除历史遗留的 4 个幽灵属性（`data-thb-block`/`slot`/`track-no`/`variant`）、19 个废弃 `data-thb-*` 常量与错配的 `ATTR_PAGE_TYPE`、`CLASS_NOTICE_TEXT`、`CLASS_HIDE_TITLE`/`CONTENT` |
| **通知与横幅解析器** ([`NoticeBannerParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/notice/NoticeBannerParser.kt)) | • 统一识别 `.template-notice` 及变体（`-header`/`-info`/`-spoiler`/`-danger`/`-warning`）与标准槽位 `.template-notice-body`<br>• `词条头部` 直接读现网 `title` 与 `class`（不再读错位的 `data-thb-page-type`） |
| **引用与行内标注** ([`QuoteTemplateParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/quote/QuoteTemplateParser.kt)、[`SourceCitationParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/source/SourceCitationParser.kt)、[`WikiHtmlParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/WikiHtmlParser.kt)) | • 引用对齐 `.template-quote` + `-body`/`-cite`/`-decor`（完美兼容原位加类的 6 层 `div` 与未来 `<blockquote>`）<br>• 来源标注统一识别 `.template-citation` + `-verified`/`-dubious`/`-fanwork`/`-ref` + `-scope`<br>• 徽章统一对齐 `.template-badge`（`-meta`/`-input`），**移除对彩色状态字的 `KeyCap` 强制覆盖**，保障 `{{color:...}}` 原色呈现 |
| **媒体与音频解析器** ([`MediaEmbedParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/media/MediaEmbedParser.kt)、[`DataTableParser.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/datatable/DataTableParser.kt)) | • `.template-embed` + `data-thb-platform`/`data-thb-id`/`data-thb-type` 作为 Pass 1，并补齐 Pass 2 的 `bandlab`/`steam` `iframe` 兜底<br>• `.template-audio` + `data-thb-audio-url` 直连 MIDI 音频，MD5 分桶降级为旧页面兜底<br>• `.template-media` 统一分流 `-showcase` / `-gallery` / `-wide` |
| **专题卡片与交互回退** ([`BlockTemplateRegistry.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/main/java/cc/thbwiki/reader/data/parser/templates/BlockTemplateRegistry.kt) 及表处理器) | • 接入 `.template-web-only` 替代 `data-thb-fallback`（自动排除 `navbox` 并渲染网页交互引导卡）<br>• 接入 `.template-card`（统一收口 `-ability`/`-bonus`/`-newspaper`/`-work`/`-neta`/`-skill`）、`.template-bilingual`（`-translation`/`-dialogue`/`-musicroom`）、`.template-nav`（`-subpage`/`-toc`）、`.template-spellcard-table`（`-manual-spec` 防误拆）与 `.template-appearances`（`-stats`） |
| **双站 Golden 回归测试** ([`Phase3AndGoldenRegressionTest.kt`](file:///D:/Antigravity/project/THBWiki-Android/app/src/test/java/cc/thbwiki/reader/data/parser/Phase3AndGoldenRegressionTest.kt)) | • 升级为双轨 Golden 套件：同一批标杆词条同时校验 `thwiki.cc`（老 DOM 降级通过）与 `test.thwiki.cc`（v1.0 新语义 Pass 1 命中），验证站方任意模板重构零破坏 |

---

### 4.3 面向两个月新站窗口的推荐协作节奏

1. **第 1 周（规范拍板）**：站方（Gzz / アナスターシャ）审阅本文第 2 章四层词表（20 家族 + 4 工具类 + 4 `data-thb-*`）与第 3 章 Wave 1/2 清单，敲定最终命名并落盘为站内 `THBWiki:模板语义标记规范` + `contract-v1.json`。
2. **第 2–4 周（Wave 1 落地 `test.thwiki.cc` + 客户端同步重构）**：按修正后的极简规则重新生成 Wave 1（69 个核心模板）并部署至 `test.thwiki.cc`；客户端同步重构 `TemplateContract.kt` 与解析器，连跑双站 Golden 测试验收。
3. **第 5–7 周（Wave 2 专题家族与 Lua 协同 + Citizen 统一样式联调）**：推进 Wave 2（62 个音视频与专题家族模板），同时站方可在 Citizen 新皮肤中直接基于 `.template-infobox` / `.template-quote` / `.template-card-newspaper` / `.template-layout-split` / `.template-mobile-duplicate` 编写统一 CSS 规则，直接兑现网页端红利。
4. **第 8 周（新站切流与全站缓存重建）**：MW 1.47 + Citizen 正式上线，全站缓存一次性刷新完成，新模板与未来 Lua 模块长期按站内规范自然演进。
