# Qi 设计语言规范（Design System）

> 本文定义 Qi 浏览器的视觉设计语言、Design Tokens、组件规范、动效基准与核心页面美术规则。信息架构与功能交互见 [ui.md](ui.md) 与 [features.md](features.md)。

---

## 1. 风格定位与设计原则

Qi 采用 **精致克制的 Chrome 145 / Material 3 Expressive** 设计语言：以网页内容为绝对主角，以冷静的中性色阶与分段圆角卡片建立秩序感，用有节制的表达性形状与流畅动效传递品质，而非堆砌装饰。

| 原则 | 具体含义 | 反模式（禁止） |
| --- | --- | --- |
| **克制留白，内容优先** | 浏览器外壳尽量退隐，网页占据最大视口；高密信息页靠清晰层级与留白呼吸 | 无意义的装饰渐变、重投影、工具栏塞满按钮导致地址栏被挤扁 |
| **色彩有序，层级真实** | 浅色模式灰底浮白卡，深色/无痕模式深底浮微亮卡；动态取色与品牌回退保持同一明暗逻辑 | 深色模式下卡片比背景更暗（凹陷感）；未配置中性色阶导致退回 M3 默认紫灰 |
| **表达性形状，规格统一** | 全局统一分段圆角卡片（外 `20dp` / 内 `4dp`）、胶囊控件与 `40dp` 图标底框 | 不同页面混用 `12/16/20dp` 卡片、多种站点头像、多种搜索栏与行尾图标墙 |
| **单手可达，触控友好** | 高频操作贴近拇指区域；危险操作（删除）收纳进溢出菜单或二次确认 | 把删除图标赤裸紧贴 Switch 开关；超过 2 个行尾操作按钮挤占主标题 |

---

## 2. 品牌标识（Brand Identity）

- **图形标识**：`QiLogo`（开口圆环 + 右下圆点，见 [QiLogo.kt](../core/designsystem/src/main/kotlin/com/dumese/qi/core/designsystem/component/QiLogo.kt) 与 [qi-icon.svg](logo/qi-icon.svg)）。
- **品牌色锁定**：Logo 始终使用固定品牌色，**不受系统动态取色影响**：
  - 浅色表面：圆环 `#2B5EA7`（品牌蓝）、圆点 `#00A6A6`（品牌青）。
  - 深色表面：圆环 `#A9C7FF`、圆点 `#4DDADA`。
- **新标签页使用规范**：
  - 普通模式：`QiLogo(56.dp)` 搭配简洁字标或独立居中展示，周围保留不少于 `24.dp` 安全呼吸区。
  - 无痕模式：替换为无痕标识（`Icons.Rounded.VisibilityOff` 置于 `64.dp` `surfaceContainerHigh` 圆形托底中），明确区分浏览态。

---

## 3. 色彩系统（Color System）

### 3.1 主题模式与取色优先级

1. **无痕模式（最高优先级）**：强制启用固定炭灰无痕色板（`QiIncognitoColorScheme`），**绝不受动态取色或系统深浅色影响**。
2. **动态取色（Android 12+ 默认开启）**：采用 `dynamicLightColorScheme` / `dynamicDarkColorScheme`，但严格通过第 3.3 节的语义表面映射确保深浅色卡片层级正确。
3. **品牌回退色板（关闭动态取色时）**：采用冷蓝中性色阶（`QiLightColorScheme` / `QiDarkColorScheme`），**必须显式补全所有 `surfaceContainer*` 与 `outline*` Token**，杜绝 Compose M3 回退到默认薰衣草紫灰。

### 3.2 完整品牌与无痕色板（Fallback & Incognito）

#### 核心品牌与容器色

| Role | Light Fallback | Dark Fallback | Incognito（固定炭灰） | 用途 |
| --- | --- | --- | --- | --- |
| `primary` | `#2B5EA7` | `#A9C7FF` | `#CFD4DE` | 主按钮、选中边框、高亮匹配文本 |
| `onPrimary` | `#FFFFFF` | `#003063` | `#1F232A` | 主色上的图标与文字 |
| `primaryContainer` | `#D6E3FF` | `#16468A` | `#363B47` | 激活标签卡头、FAB、主色调胶囊 |
| `onPrimaryContainer` | `#001B3E` | `#D6E3FF` | `#E6EAF2` | `primaryContainer` 上的内容 |
| `secondary` | `#535F70` | `#BBC7DB` | `#B4BAC5` | 次级图标、辅助控件 |
| `secondaryContainer` | `#D7E3F7` | `#3B4858` | `#323640` | 多选/选中列表卡片高亮底色、选中 Chip |
| `onSecondaryContainer` | `#101C2B` | `#D7E3F7` | `#E0E4EC` | 选中列表项文字与图标 |
| `tertiary` | `#006A6A` | `#4DDADA` | `#A7C8CC` | 品牌青色点缀（次级状态提示） |
| `tertiaryContainer` | `#9EF2F0` | `#004F4F` | `#2C4044` | 特殊功能徽章底色 |
| `error` | `#BA1A1A` | `#FFB4AB` | `#F2B8B5` | 错误文案、SSL 警告、破坏性操作 |
| `errorContainer` | `#FFDAD6` | `#93000A` | `#8C1D18` | 滑动删除底色、「受保护」徽章 |
| `onErrorContainer` | `#410002` | `#FFDAD6` | `#F9DEDC` | 错误容器内前景 |

#### 中性色与 Surface 阶梯（冷调中性灰，零紫色偏移）

| Role | Light Fallback | Dark Fallback | Incognito | 视觉明度方向 |
| --- | --- | --- | --- | --- |
| `surfaceContainerLowest` | `#FFFFFF` | `#0B0E13` | `#0E0F12` | Light 最亮（白卡）/ Dark 最暗 |
| `surface` / `background` | `#FAFBFD` | `#111419` | `#141518` | 全屏基础画布（NTP、标签页、Dark 列表底） |
| `surfaceContainerLow` | `#F4F6FA` | `#181C23` | `#1D1E22` | Light 菜单/弹层；Dark 分组列表卡片 |
| `surfaceContainer` | `#EDF1F6` | `#1E232B` | `#24262B` | Light 分组列表底；Dark 菜单/BottomSheet |
| `surfaceContainerHigh` | `#E5EAF2` | `#272D37` | `#2D3036` | 搜索胶囊、图标托底、标签卡片容器 |
| `surfaceContainerHighest` | `#DCE2EC` | `#313844` | `#373B42` | 非激活标签卡头、进度条轨道、按压态 |
| `onSurface` | `#181C22` | `#E2E6EE` | `#E6E8EC` | 主标题与正文（AA 对比度 ≥ 12:1） |
| `onSurfaceVariant` | `#444B57` | `#B9C1CE` | `#A8AEB8` | 副标题、次级图标、分组头（AA 对比度 ≥ 7:1） |
| `outline` | `#747C8A` | `#848D9B` | `#7A808B` | 输入框边框、未开启状态点 |
| `outlineVariant` | `#C4CCD8` | `#3D4552` | `#383C44` | 细分隔线（`0.5dp–1dp`）、标签卡片边框 |

### 3.3 语义表面映射规则（彻底消除深色卡片凹陷）

在 `core/designsystem` 中通过 `QiSurfaceColors`（或 `MaterialTheme` 扩展属性）提供以下语义角色，**业务模块禁止直接硬编码 `surfaceContainerLowest` 或 `Color.White`**：

| 语义角色 | Light Mode | Dark / Incognito Mode | 适用场景 |
| --- | --- | --- | --- |
| `qiListBackdrop` | `surfaceContainer` | `surface` | 设置、书签、历史、下载、代理、定位、嗅探、地址编辑等分组列表页画布与顶栏 |
| `qiCardContainer` | `surfaceContainerLowest` | `surfaceContainerLow` | 所有分段圆角列表卡片、状态总览卡 |
| `qiCardSelected` | `secondaryContainer` | `secondaryContainer` | 代理当前选中节点、多选态书签/历史/下载项 |
| `qiElevatedOverlay` | `surfaceContainerLow` | `surfaceContainer` | `ChromePopupMenu`、`ChromeMoreMenuOverlay`、`ModalBottomSheet`、`AlertDialog` |
| `qiPillContainer` | `surfaceContainerHigh` | `surfaceContainerHigh` | 地址胶囊、新标签页搜索框、顶栏搜索胶囊、`40dp` 图标底框 |
| `qiBrowserBarDefault` | `surface` | `surface` | 网页未声明 `theme-color` 时的默认浏览器工具栏与系统栏底色（消除白闪） |

> **暗色浮层描边规则**：深色与无痕模式下，弹出菜单（`ChromePopupMenu`、`ChromeMoreMenuOverlay`）额外叠加 `BorderStroke(0.5.dp, outlineVariant.copy(alpha = 0.6f))`，确保浮层在暗色网页或暗色列表上边界清晰。

### 3.4 语义状态色（Light / Dark 自适应）

统一收口到 `LocalQiExtendedColors`，**严禁在 feature 模块中硬编码色值**：

| 状态 | Light 前景 / 容器 / 容器前景 | Dark & Incognito 前景 / 容器 / 容器前景 | 适用场景 |
| --- | --- | --- | --- |
| **Success** | `#1E7E34` / `#DFF5E4` / `#0C4B1D` | `#7BD88F` / `#163820` / `#C6F6D0` | 代理已连接、延迟 `< 150ms`、HTTPS 安全（站点信息内） |
| **Warning** | `#C66900` / `#FFF0D9` / `#5A2E00` | `#FFB95E` / `#3D280C` / `#FFE0B5` | 代理启动中、延迟 `150–399ms`、HTTP 不安全警示 |
| **Danger** | `error` / `errorContainer` / `onErrorContainer` | `error` / `errorContainer` / `onErrorContainer` | 代理报错/超时、SSL 错误、受保护流、删除确认 |
| **Neutral** | `onSurfaceVariant` / `surfaceContainerHigh` / `onSurfaceVariant` | 同左 | 已停止、未知延迟（`—` / `UDP`）、不可续传标识 |

#### 3.4.1 标签分组色标（Tab Group Accent）

标签分组使用**固定 6 色调色板**（蓝 / 青 / 绿 / 橙 / 紫 / 粉），定义于 `core/designsystem` 的 `QiGroupPaletteLight` / `QiGroupPaletteDark`，顺序与 `TabGroupColor` 枚举一一对应：

- 不随系统动态取色漂移，确保同一分组在浅色 / 深色 / 无痕外观下始终可辨识。
- 仅用于分组徽章、筛选 Chip 前导圆点与分组编辑器色板，**不承载成功 / 警告 / 危险等语义状态**。
- feature 模块通过 `TabGroupColor.resolveColor(darkAppearance)` 取色，禁止自行硬编码分组色值。

### 3.5 深浅色判断统一规范

全项目统一通过 `LocalQiThemeConfig.current.isDarkAppearance`（或 `MaterialTheme.colorScheme.surface.luminance() < 0.5f` 封装的单一函数 `isQiDarkAppearance()`）判断暗色状态，移除散落在各模块的手算 RGB 均值逻辑。

---

## 4. 字体与排版（Typography）

延续系统默认无衬线字体（遵循 [ui.md](ui.md) 零额外字体包策略），通过**清晰的字重对比、收紧的标题行高、等宽数字（Tabular Numerals）**提升精致感。

### 4.1 字体阶梯（`QiTypography`）

| Role | Size / LineHeight | Weight | Tracking | 适用场景 |
| --- | --- | --- | --- | --- |
| `headlineSmall` | `24sp / 32sp` | SemiBold (600) | `-0.2sp` | 无痕页标题、SSL/断网/崩溃错误页大标题 |
| `titleLarge` | `20sp / 28sp` | Medium (500) | `-0.1sp` | 二级页 `TopAppBar` 标题（比默认 `22sp` 更克制） |
| `titleMedium` | `16sp / 24sp` | SemiBold (600) | `0sp` | 弹窗标题、BottomSheet 标题、状态主卡标题、空状态标题 |
| `titleSmall` | `13sp / 18sp` | SemiBold (600) | `+0.2sp` | 全项目分组标题（`QiSectionHeader`）、表单字段标签 |
| `bodyLarge` | `16sp / 22sp` | Normal (400) | `0sp` | 列表主标题、地址栏输入正文 |
| `bodyMedium` | `14sp / 20sp` | Normal (400) | `0sp` | 列表副标题（域名/摘要）、弹出菜单项、对话框正文 |
| `bodySmall` | `12sp / 17sp` | Normal (400) | `+0.1sp` | 下载速度/进度、坐标文案、辅助说明 |
| `labelLarge` | `14sp / 20sp` | Medium (500) | `+0.1sp` | 按钮文字、Chip、分段按钮 |
| `labelMedium` | `12sp / 16sp` | Medium (500) | `+0.2sp` | 标签卡标题、状态胶囊（`82ms`、`M3U8`）、查找计数 |
| `labelSmall` | `11sp / 14sp` | SemiBold (600) | `+0.2sp` | 标签计数方块、嗅探角标、时间戳、常用站点标签 |

### 4.2 数值与网址排版规则

1. **等宽数字（`fontFeatureSettings = "tnum"`）**：凡是动态变化的数字——下载进度百分比、速度/剩余时间、节点延迟（`82ms`）、经纬度坐标、查找命中数（`3/12`）、标签数量——必须开启 `tnum`，避免数字刷新时文字左右抖动。
2. **网址降噪展示**：
   - 在列表项（书签、历史、地址栏建议、站点设置）的副标题中，去掉 `https://`、`http://`（非安全页由图标提示）与末尾 `/`，优先展示 `host + 精简路径`（如 `github.com/user/repo`），单行 `TextOverflow.Ellipsis`。
   - 仅在地址编辑框、长按菜单头部和 SSL 详情卡片中展示完整 URL。
3. **字号缩放兼容**：支持系统 `200%` 字体缩放；单行卡片使用 `heightIn(min = ...)` 而非写死 `height(...)`，避免大字号裁切文字。

---

## 5. 形状与圆角体系（Shape & Geometry）

Material 3 Expressive 的精致感来自**大外圆角 + 小内接缝 + 胶囊控件**的鲜明几何节奏。全局只允许使用以下 6 档圆角（定义于 `QiShapes`）：

| Token | 数值 | 适用元素 |
| --- | --- | --- |
| `SegmentInner` | `4.dp` | 分组列表卡片之间的相邻内角（配合 `2.dp` 间距） |
| `Compact` | `8.dp` | 紧凑徽章（`M3U8`、`受保护`、延迟胶囊）、Favicon 裁切（`6.dp`）、标签计数方框（`6.dp`） |
| `Tile` | `12.dp` | 统一的 `40.dp` 列表前导图标底框、标签切换器 `+` 按钮（`14.dp`） |
| `Card` | `16.dp` | 标签缩略图卡片、弹出菜单（`ChromePopupMenu` / 主菜单）、地图搜索结果浮卡 |
| `GroupOuter` | `20.dp` | Chrome 145 分组列表卡片外角、独立状态总览卡片（代理状态卡、定位总开关卡） |
| `Sheet` | `28.dp` | `ModalBottomSheet` 顶部圆角、`AlertDialog` 容器、地图悬浮搜索条 |
| `Pill` | `50%` / `CircleShape` | 地址栏胶囊、新标签页搜索框、顶栏搜索胶囊、快捷圆按钮、常用站点圆托底 |

### 分段圆角卡片规则（Chrome 145 风格）

延续 [ChromeGroupedCard.kt](../core/ui/src/main/kotlin/com/dumese/qi/core/ui/component/ChromeGroupedCard.kt) 的 `chromeCardShape(position)`：
- **单条分组（`Single`）**：四角均为 `20.dp`。
- **首项（`First`）**：上 `20.dp` / 下 `4.dp`。
- **中间项（`Middle`）**：四角均为 `4.dp`。
- **末项（`Last`）**：上 `4.dp` / 下 `20.dp`。
- **组内行间距**：固定 `2.dp`；左右页边距固定 `16.dp`。

---

## 6. 间距、布局网格与触控规范（Spacing & Layout）

### 6.1 空间节律（4dp 基网格）

| 场景 | 标准值 |
| --- | --- |
| 分组卡片组内行距 | `2.dp` |
| 元素微距（图标与紧邻文字、标题与副标题） | `4.dp` / `6.dp` |
| 卡片内元素间距（Leading Icon 到文本） | `14.dp` |
| 页面水平外边距（卡片、Chip 栏、底部栏） | `16.dp` |
| 卡片内边距（列表项） | `horizontal = 16.dp, vertical = 12.dp`（纯文字设置项 `horizontal = 20.dp, vertical = 14.dp`） |
| 分组标题对齐与留白 | `start = 28.dp, end = 24.dp, top = 20.dp`（首组 `12.dp`）, `bottom = 8.dp` |
| 列表底部安全留白 | 无 FAB 页面 `28.dp`；有 FAB 页面 `88.dp`（防止遮挡末项） |

### 6.2 触控区与响应式宽度

- **最小触控区域**：通用交互按钮 `48.dp × 48.dp`；高密度浏览工具栏内按钮允许 `44.dp` 宽度，但高度撑满工具栏或保留清晰点击热区。
- **单行 / 双行卡片最小高度**：单行 `56.dp`，双行 `64.dp`。
- **大屏与横屏适配**：
  - 新标签页、地址编辑页、单列设置/列表页内容最大宽度限制为 `640.dp` 并水平居中。
  - 标签切换器采用 `GridCells.Adaptive(minSize = 152.dp)`（确保 360dp 宽手机保持两列网格），卡片宽高比 `0.78f`。
  - 全局严格 Edge-to-Edge，正确消费 `statusBarsPadding()`、`navigationBarsPadding()`、`imePadding()`。

---

## 7. 图标与站点头像体系（Iconography & Site Avatar）

### 7.1 图标风格与尺寸

全项目统一使用 **Material Icons Rounded（`Icons.Rounded.*`）**，禁止混用 Outlined / Sharp / Filled 风格。

| 尺寸 | 用途 |
| --- | --- |
| `16.dp` | 地址胶囊安全锁/定位标、标签卡头 Favicon、状态徽章前置图标 |
| `18.dp` | 地址栏刷新/清除按钮、行内次级图标按钮、对话框内辅助图标 |
| `20.dp` | 列表前导图标（置于 `40dp` 底框内）、弹出菜单图标、主菜单快捷圆按钮 |
| `22.dp` | 浏览工具栏主按钮（Home/Sniffer）、主菜单列表项图标 |
| `24.dp` | `TopAppBar` 导航与操作按钮、`FloatingActionButton` |
| `30.dp` | 空状态图标（置于 `64dp` 圆形底托内） |

### 7.2 统一站点头像组件（`QiSiteAvatar`）

合并目前书签、历史、站点设置、新标签页 4 套各异的头像实现：

| 场景 | 容器尺寸与形状 | 底色规则 | 内容规则 |
| --- | --- | --- | --- |
| **列表项（书签/历史/站点设置/长按菜单）** | `40.dp × 40.dp`，圆角 `12.dp` | 常规：`qiPillContainer`；文件夹：`primaryContainer`；多选选中：`primary` | 命中缓存显示 `22.dp` Favicon（`6.dp` 圆角）；未命中显示域名首字母（采用低饱和浅/深双套自适应色调）或对应语义图标 |
| **新标签页常用站点** | `48.dp × 48.dp`，`CircleShape` | `qiCardContainer` + `0.5.dp` `outlineVariant`（浅色）或 `qiPillContainer`（深色） | 命中缓存显示 `26.dp` Favicon；未命中显示 `primary` 粗体首字母 |
| **媒体嗅探 / 下载缩略图** | `40.dp × 40.dp`，圆角 `12.dp` | `qiPillContainer` | 图片类型全铺裁切缩略图；视频/音频/M3U8/APK 等显示 `20.dp` `primary` 类型图标 |

---

## 8. 统一组件规范（Core UI Component Catalog）

以下组件沉淀至 `core/ui`，所有 `feature/*` 模块必须复用，禁止各页自行拼装同功能控件：

### 8.1 顶栏与搜索栏（`QiTopAppBar` & `QiSearchTopBar`）

- 顶栏底色与 `qiListBackdrop` 保持同色，滚动时无突兀阴影色块。
- 搜索态统一采用 **顶栏内 `40.dp` 高胶囊输入框**（`qiPillContainer` + `CircleShape` + 左侧 `18.dp` 搜索图标 + 内部 `BasicTextField` + 右侧清除图标），替换目前各页不居中的透明 `TextField`。
- 多选态顶栏：左图标变为 `Close`，标题显示「已选 N 项」，右侧按顺序放置「全选」「移动（如有）」「删除」，背景切为 `surfaceContainerHigh` 以提示当前处于临时模式。

### 8.2 列表卡片与行尾操作约束（`QiListItemCard`）

- **结构**：`[ 40dp 图标/头像 ]` — `14dp` — `[ 主标题 + 最多 2 行副标题/徽章 ]` — `8dp` — `[ 行尾区 ]`。
- **行尾区硬性上限**：**最多 1 个主交互控件 + 1 个 `⋮` 溢出菜单按钮**（总宽 ≤ `96.dp`）。
  - 允许：仅 `Switch`；仅 `ChevronRight`；`主按钮（暂停/下载）+ ⋮`；仅 `⋮`。
  - **禁止**：在行尾并排放置 3 个及以上图标按钮（清理嗅探页 3 按钮、代理订阅头 4 按钮、过滤规则 3 控件、定位项 2 按钮）。
  - **禁止**：把删除图标裸露在行尾（尤其紧挨 Switch 旁边）。删除、编辑、复制链接等次级或破坏性操作统一收入 `ChromePopupMenu`，删除项文字与图标使用 `colorScheme.error`。

### 8.3 分组标题（`QiSectionHeader`）

- 全局统一 `titleSmall` + `onSurfaceVariant`（修正代理订阅组标题混用 `primary` 蓝色的不一致）。
- 可折叠分组（如代理订阅组）：左侧为标题与一行精简副信息（如 `12 节点 · 更新于 2 小时前`），右侧仅保留 **刷新按钮 + `⋮`（编辑/删除）+ 折叠箭头** 紧凑组合，或把刷新/编辑/删除全部收入 `⋮` 仅留 `⋮ + 折叠箭头`。

### 8.4 「新增」主入口位置规范

| 页面类型 | 入口形式与位置 | 适用页面 |
| --- | --- | --- |
| **无常驻底栏的集合管理页** | 右下角 `FloatingActionButton`（圆角 `16.dp`，`primaryContainer` / `onPrimaryContainer`） | 书签、虚拟定位、站点设置、过滤规则订阅 |
| **含常驻底栏或队列型页面** | 顶栏右侧 `FilledTonalIconButton`（`+`） | 代理（底部有测速/自动选择栏）、下载管理 |
| **标签切换器** | 顶栏左上角 `40.dp` 圆角方块（`14.dp`，`primaryContainer` / `onPrimaryContainer`） | 标签切换器（遵循 Chrome 145 视觉习惯） |

### 8.5 状态徽章（`QiStatusBadge`）

- 胶囊或 `8.dp` 圆角小标签，`padding(horizontal = 8.dp, vertical = 2.dp)`，`labelMedium` + `tnum` 等宽数字。
- 用于：`M3U8`、`受保护`、`直播`、`不可续传`、代理延迟（`82ms` / `超时`）、代理连接态（`已连接`）。

### 8.6 空状态（`QiEmptyState`）

- 所有列表页（含过滤规则订阅）必须使用 `QiEmptyState`。
- **必须传入 `icon`**（`64.dp` `qiPillContainer` 圆形底托 + `30.dp` `onSurfaceVariant` 图标）与 `title`，必要时补充简短 `description` 与引导按钮（`FilledTonalButton`，如“添加订阅”“添加位置方案”）。

### 8.7 弹窗与底部面板分工

| 容器 | 适用场景 | 按钮与样式规范 |
| --- | --- | --- |
| **`AlertDialog`** | 轻量确认、单字段输入（新建文件夹/添加域名）、短单选列表（主题/语言/搜索引擎） | `28.dp` 圆角，`qiElevatedOverlay` 底色；主确认操作使用 `FilledTonalButton`（危险确认用 `error` 文本或 `errorContainer` 按钮），取消用 `TextButton` |
| **`ModalBottomSheet`** | 多字段表单与复合设置面板（站点信息、站点设置编辑、虚拟定位方案编辑、新建下载、资源嗅探面板、长按菜单） | 顶部 `28.dp` 圆角，`qiElevatedOverlay` 底色，标准 DragHandle，底部留 `navigationBarsPadding()`，主提交按钮使用全宽或右对齐 `Button` |

---

## 9. 核心页面视觉统一规则

### 9.1 浏览主界面（`BrowserScreen` & `BrowserToolbar`）

- **工具栏融合**：默认使用 `qiBrowserBarDefault`（`surface`），使新标签页与普通网页之间无“纯白闪烁”；仅当网页声明合法 `<meta name="theme-color">` 时以 `220ms` 平滑过渡底色，并自动切换深/浅前景与半透明地址胶囊。
- **地址胶囊呼吸空间**：
  - 浏览网页时，地址胶囊保持 `40.dp` 高度、`CircleShape`，内边距紧凑清晰；域名使用 `bodyMedium`（Medium 字重）。
  - 嗅探角标出现时使用紧凑 `primary` 徽章（深色工具栏下使用 `surface` 徽章配 `primary` 数字），确保任何网页主题色下都具备高对比度。
  - 新标签页下工具栏与新标签页同底色、无顶/底分隔线，保持极简通透。

### 9.2 新标签页（`NewTabPage`）

- **构图重心**：支持 `verticalScroll`，顶部按屏幕高度上移至视觉黄金位（约距顶 `18%–22%`，而非机械居中），上方展示 `QiLogo(56.dp)`，下方 `28.dp` 接 `52.dp` 胶囊搜索框（`qiPillContainer` + 浅色下 `0.5.dp` `outlineVariant` 细描边）。
- **常用站点**：搜索框下方 `28.dp` 展示 4 列快捷网格，单个站点采用 `QiSiteAvatar` 圆形规格 + 单行 `labelSmall` 标题，长按唤出 `ChromePopupMenu`。
- **无痕新标签页**：使用 `64.dp` 圆形无痕徽标 + 简洁隐私说明卡（`qiCardContainer`，`20.dp` 圆角），与普通新标签页保持一致的构图重心。

### 9.3 地址栏编辑态（`AddressEditOverlay`）

- **背景与卡片统一**：整体底色改为 `qiListBackdrop`，当前页卡片、剪贴板快捷卡与建议列表全部采用 **`chromeCardShape` 分段卡片（`qiCardContainer`）**，与全应用二级页风格完全同源。
- **搜索引擎切换器**：输入框左侧改为带可见下拉指示的紧凑胶囊（`32.dp` 高度：引擎首字/图标 + `14.dp` `KeyboardArrowDown`），一眼可知可点击切换。

### 9.4 主菜单（`ChromeMoreMenuOverlay`）

宽度 `292.dp`，圆角 `20.dp`，背景 `qiElevatedOverlay`（暗色加 `0.5.dp` 描边），严格分为 3 层：

1. **顶部 5 图标快捷栏**：`42.dp` 圆形 `qiPillContainer` 按钮（前进、收藏当前页、下载、网站信息、刷新/停止）。当当前页已收藏时，“收藏”按钮切换为 `primaryContainer` 高亮底色 + 实心书签图标，明确区别于下方“书签管理”入口。
2. **核心特色状态卡区**（菜单内紧凑 `14.dp` 圆角 tonal 卡片）：
   - **代理行**：统一使用 `20.dp` 图标（`Icons.Rounded.VpnKey` / `Public`）搭配状态色小圆点角标 + 节点摘要 + 紧凑 `Switch`。
   - **广告拦截行**（仅网页态）：`Icons.Rounded.Shield` + 拦截计数 + 紧凑 `Switch`（**统一状态控件**，不再混用纯文字按钮）。
3. **分组功能列表**：
   - 桌面版网站、网页深色模式统一采用 **右侧紧凑状态胶囊（`开启` / `关闭` / `跟随`）或统一 `Switch`**，**移除 `Checkbox` 混搭**。
   - 列表项行高 `44.dp`，图标统一 `20.dp`，组间用 `0.5.dp` `outlineVariant.copy(alpha = 0.5f)` 细线分隔。

### 9.5 标签切换器（`TabsRoute` & `MainActivity`）

- **转场零穿帮**：抽出共享常量与样式函数，使 `TabSwitcherTransitionOverlay` 与 `TabCard` 的激活卡头严格一致（`primaryContainer` 背景、`onPrimaryContainer` 前景、`2.dp` `primary` 边框、`16.dp` 圆角）。
- **无痕背景平滑渐变**：在 `QiTheme(incognito = ...)` 外层先捕获常规主题的 `surface` 色值，再传给 `HorizontalPager` 背景插值，保证普通 ↔ 无痕双向滑动全程平滑无闪白。
- **卡片精修**：缩略图与卡头之间无生硬重色差，非激活卡头使用 `surfaceContainerHigh`，外框使用 `1.dp` `outlineVariant.copy(alpha = 0.7f)`。

### 9.6 二级业务页统一细则

| 页面 | 美术统一要点 |
| --- | --- |
| **设置（Settings）** | 全部设置项补充 `20.dp` 左侧 Rounded 图标；仅“进入子页”保留 `ChevronRight`，弹窗项只展示当前值副标题；只读项（如下载位置）文字降级为 `onSurfaceVariant` 且移除点击水波纹 |
| **站点设置（SiteSettings）** | 列表项保留开关；点击进入 **`ModalBottomSheet`** 编辑完整权限与定位策略（替换拥挤的 `AlertDialog`） |
| **过滤规则（FilterLists）** | 补全 `QiEmptyState`（含图标与“添加订阅”按钮）；行尾收敛为 `Switch + ⋮`（刷新/删除）；右下角提供统一 `FAB` |
| **代理（Proxy）** | 顶部状态卡增加 `QiStatusBadge` 连接态胶囊；选中节点使用 `qiCardSelected` 高亮底色；延迟采用 `QiStatusBadge`（`tnum` 等宽数字 + 语义色）；订阅头精简行尾按钮；节点删除收入 `⋮` / 长按菜单；底栏加 `0.5.dp` 顶部细线 |
| **下载（Downloads）** | 顶部分区从 `FilterChip` 改为 `SingleChoiceSegmentedButtonRow`；进度条圆角 `3.dp`（`height = 6.dp`）、`StrokeCap.Round`；进度信息拆为左右对齐单行（左：状态与速度，右：百分比与大小，`tnum`）；行尾固定为 `主控钮 + ⋮` |
| **资源嗅探（Sniffer）** | 保留 `FilterChip` 多类别筛选；行点击即预览，行尾收敛为 `主下载钮 + ⋮`（复制链接/播放）；补充带图标的 `QiEmptyState` |
| **虚拟定位 & 地图选点** | 「自定义天地图 Key」收纳进顶栏右上角设置按钮弹窗，不再常驻方案列表底部；方案行尾收敛为 `⋮`（编辑/删除）；地图选点页修复无地址时重复的 `© 天地图 MapLibre` 文案，顶部搜索栏与右侧悬浮图层按钮分离，释放输入宽度 |

---

## 10. 动效规范（Motion）

遵循 Material 3 Emphasized Motion，讲究**起手利落、落点顺滑、绝不拖泥带水**：

| 档位 | 时长 | 缓动曲线 | 适用场景 |
| --- | --- | --- | --- |
| **微反馈（Micro）** | `100–120ms` | `LinearEasing` / `FastOutSlowInEasing` | 透明度淡出、进度条收尾、图标选中态切换 |
| **标准过渡（Standard）** | `180–200ms` | `FastOutSlowInEasing` | 工具栏吸附、页面切换、分页指示滑块、颜色渐变 |
| **强调进入（Emphasized Enter）** | `220–250ms` | `CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)` | 弹出菜单展开、标签卡片缩放转场、地址栏滑升、BottomSheet 出现 |
| **强调退出（Emphasized Exit）** | `150–170ms` | `CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)` | 弹出菜单收起、浮层关闭 |

- 所有列表增删启用 Compose `Modifier.animateItem()`；
- 保留预测性返回手势（`predictivePopTransitionSpec`），并确保缩放退场与底页微淡入协同无重影。

---

## 11. 落地映射清单（Codebase Mapping）

实施改造时按以下三个阶段推进，可确保各模块零冲突收敛：

```mermaid
flowchart LR
    P1["阶段一：Design System 底座<br/>core/designsystem + core/ui"] --> P2["阶段二：核心浏览门面<br/>browser + tabs + MainActivity"]
    P2 --> P3["阶段三：二级业务页对齐<br/>settings / proxy / downloads / bookmarks / history / location / sniffer"]
```

| 阶段 | 涉及模块与关键文件 | 核心产出 |
| --- | --- | --- |
| **阶段一** | `core/designsystem/theme/{Color,Theme,Type,Shapes}.kt`<br/>`core/ui/component/*` | 补全浅/深/无痕色阶与 `QiSurfaceColors` / `QiExtendedColors`；新增 `QiShapes`、`QiSiteAvatar`、`QiSectionHeader`、`QiSearchTopBar`、`QiStatusBadge`、`QiListItemCard` |
| **阶段二** | `feature/browser/*`、`feature/tabs/*`、`app/.../MainActivity.kt` | 重做新标签页与地址编辑态；修复浏览工具栏白闪与拥挤；重构主菜单控件层次；统一标签卡与转场动画样式并修无痕渐变 |
| **阶段三** | `feature/settings/*`、`feature/proxy/*`、`feature/downloads/*`、`feature/bookmarks/*`、`feature/history/*`、`feature/location/*`、`feature/sniffer/*` | 全线切换语义表面 Token；设置页补图标与统一箭头；清理行尾图标墙；复杂编辑弹窗迁至 `ModalBottomSheet`；修复空状态与地图选点细节 |
