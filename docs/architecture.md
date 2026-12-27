# 技术实现

本文描述 Qi 的工程结构、架构分层与各子系统的实现方案。功能定义见 [features.md](features.md)，UI 见 [ui.md](ui.md)。

## 1. 技术栈

| 领域 | 选型 |
| --- | --- |
| 语言 | Kotlin（AGP 9 内置 Kotlin 支持），JVM Target 17 |
| 构建 | Gradle Kotlin DSL、Version Catalog（`gradle/libs.versions.toml`）、`build-logic` 约定插件 |
| UI | Jetpack Compose（BOM 管理版本）、Material 3、Material Symbols |
| 导航 | Navigation 3（`androidx.navigation3`），类型安全的 `NavKey` |
| 架构 | MVVM + 单向数据流，`ViewModel` + `StateFlow`，单 Activity |
| 依赖注入 | Hilt（KSP） |
| 异步 | Kotlin Coroutines + Flow |
| 数据库 | Room（KSP） |
| 设置存储 | DataStore（类型化，kotlinx.serialization 序列化） |
| 序列化 | kotlinx.serialization（JSON），YAML 解析使用 kaml（Clash 订阅） |
| 网络 | OkHttp（下载、规则/订阅更新、测速辅助） |
| 网页内核 | `android.webkit.WebView` + `androidx.webkit` |
| 媒体 | Media3 ExoPlayer（含 HLS）、Media3 UI Compose、Media3 Transformer / Muxer |
| 后台任务 | WorkManager（规则与订阅定期更新）、前台服务（下载、代理） |
| 代理 | sing-box（libbox） |
| 地图 | MapLibre Native Android（BSD-2）+ 天地图在线瓦片与 Web API（仅用于虚拟定位选点） |
| 图片 | Coil 3（favicon、缩略图、嗅探图片预览） |
| 测试 | JUnit4、kotlinx-coroutines-test、Turbine、Robolectric（按需）、Compose UI Test、Room Testing |
| 静态检查 | Android Lint、ktlint（Spotless）、Detekt |

> [!NOTE]
> 具体版本以 `libs.versions.toml` 为准，统一使用编写时的最新稳定版。现有模板中的 `appcompat` / `material`（View 体系）依赖仅保留 `appcompat`（用于应用内语言切换），`com.google.android.material` 将移除。

## 2. 工程结构（多模块）

```
qi/
├── build-logic/convention/          # 约定插件
├── app/                             # Application、MainActivity、导航装配
├── core/
│   ├── common/                      # 工具、协程调度器注入、Result、URL 工具
│   ├── model/                       # 纯 Kotlin 领域模型（无 Android 依赖）
│   ├── designsystem/                # 主题、颜色、排版、通用组件、图标
│   ├── ui/                          # 跨 feature 复用的业务组件（如 favicon、空状态）
│   ├── database/                    # Room 数据库、Entity、DAO、迁移
│   ├── datastore/                   # 设置 DataStore 与序列化器
│   ├── data/                        # Repository 实现，组合 database/datastore/network
│   ├── network/                     # OkHttpClient 工厂（感知代理状态）
│   ├── browser/                     # WebView 引擎：Tab 管理、WebView 工厂、客户端回调、脚本注入、请求拦截链
│   ├── adblock/                     # 过滤规则解析、编译、匹配
│   ├── sniffer/                     # 资源嗅探与分类
│   ├── download/                    # 下载引擎：HTTP 多线程、M3U8、合并、前台服务
│   ├── proxy/                       # sing-box 集成、配置生成、订阅/分享链接解析、测速
│   └── location/                    # 定位伪装脚本生成、坐标解析、时区工具
└── feature/
    ├── browser/                     # 浏览主界面、地址栏、菜单、新标签页
    ├── tabs/                        # 标签切换器
    ├── bookmarks/
    ├── history/
    ├── downloads/
    ├── sniffer/                     # 嗅探面板、播放器
    ├── proxy/
    ├── location/                    # 定位方案、天地图选点
    └── settings/                    # 设置、站点设置、过滤订阅、备份恢复
```

### 2.1 依赖规则

```mermaid
flowchart TD
    app --> feature
    feature["feature:*"] --> coreUi["core:ui / core:designsystem"]
    feature --> coreData["core:data"]
    feature --> coreBrowser["core:browser"]
    coreBrowser --> adblock["core:adblock"]
    coreBrowser --> sniffer["core:sniffer"]
    coreBrowser --> location["core:location"]
    coreData --> database["core:database"]
    coreData --> datastore["core:datastore"]
    coreData --> network["core:network"]
    download["core:download"] --> network
    download --> database
    network --> proxy["core:proxy"]
    coreData --> model["core:model"]
    coreBrowser --> model
```

- `feature` 模块之间**禁止相互依赖**，跨页面跳转由 `app` 通过回调装配。
- `core:model` 为纯 Kotlin 模块，供所有模块使用。
- 每个 feature 对外暴露：`NavKey` 定义 + `EntryProviderScope<NavKey>.xxxEntries(...)` 扩展函数。

### 2.2 约定插件（build-logic）

| 插件 ID | 作用 |
| --- | --- |
| `qi.android.application` | compileSdk/minSdk/targetSdk、JVM 17、签名与 ABI 拆分 |
| `qi.android.library` | Android Library 通用配置 |
| `qi.android.compose` | 启用 Compose 编译器插件、Compose BOM、调试工具 |
| `qi.android.feature` | library + compose + hilt + 常用依赖（lifecycle、navigation3、core:ui、core:designsystem） |
| `qi.hilt` | Hilt + KSP |
| `qi.room` | Room + KSP + schema 导出目录 |
| `qi.jvm.library` | 纯 Kotlin 模块 |

## 3. 架构分层

```mermaid
flowchart LR
    UI["Compose Screen"] -- "事件 onXxx()" --> VM["ViewModel"]
    VM -- "StateFlow UiState" --> UI
    VM --> Repo["Repository / Engine"]
    Repo --> Source["Room / DataStore / OkHttp / WebView / sing-box"]
```

- **UI 层**：Screen 分为有状态的 `XxxRoute`（获取 ViewModel、收集状态）与无状态的 `XxxScreen`（纯参数，便于预览与测试）。
- **ViewModel**：暴露单一 `StateFlow<XxxUiState>`（`collectAsStateWithLifecycle` 收集）；一次性事件（Snackbar、导航）使用 `Channel` 转 Flow。
- **数据层**：Repository 接口定义在 `core:data`，以 Flow 暴露数据；所有 IO 在注入的 `IoDispatcher` 上执行。
- **引擎层**：`core:browser`、`core:download`、`core:proxy` 是长生命周期的单例组件（`@Singleton`），持有运行时状态并以 `StateFlow` 暴露。

## 4. 浏览器引擎（core:browser）

### 4.1 核心对象

| 类 | 职责 |
| --- | --- |
| `TabManager` | 标签列表、当前标签、创建/关闭/切换、活跃 WebView 数量控制、会话持久化 |
| `Tab` | 标签运行时对象：`id`、`isIncognito`、`parentId`、`StateFlow<TabState>`（url、title、favicon、progress、canGoBack/Forward、securityState、blockedCount、sniffedResources） |
| `WebViewFactory` | 创建并统一配置 WebView（Settings、Profile、客户端、脚本、消息通道） |
| `QiWebViewClient` | 导航拦截、外部协议、SSL 错误、渲染进程崩溃、`shouldInterceptRequest` 拦截链 |
| `QiWebChromeClient` | 进度、标题、图标、新窗口、全屏视频、文件选择、权限、定位权限 |
| `RequestInterceptor` | 拦截链接口：`AdBlockInterceptor` → `SnifferObserver` |
| `ScriptInjector` | 通过 `WebViewCompat.addDocumentStartJavaScript` 注入：元素隐藏 CSS、定位伪装、WebRTC 防泄露、DOM 媒体扫描 |
| `ThumbnailCapturer` | 生成标签缩略图 |

### 4.2 Compose 与 WebView 集成

- WebView 实例由 `TabManager` 持有，**不随重组创建**；Compose 侧通过 `AndroidView(factory = { container })` 放置一个 `FrameLayout` 容器，切换标签时将对应 WebView 从旧父容器移除并加入容器。
- WebView 使用 Application Context 包装的 `MutableContextWrapper` 创建，挂载时切换为 Activity Context（保证弹窗、文件选择等功能正常），Activity 销毁时切回，避免泄露。
- Activity `onPause/onResume` 时调用当前 WebView 的 `onPause/onResume`；App 进入后台时调用 `pauseTimers`。

### 4.3 WebView 统一配置

| 配置 | 值 |
| --- | --- |
| `javaScriptEnabled` / `domStorageEnabled` | true |
| `allowFileAccess` / `allowContentAccess` | false |
| `mixedContentMode` | `MIXED_CONTENT_COMPATIBILITY_MODE` |
| `javaScriptCanOpenWindowsAutomatically` | false（仅用户手势触发新窗口） |
| `setSupportMultipleWindows` | true（由 `onCreateWindow` 转为新标签） |
| `mediaPlaybackRequiresUserGesture` | true |
| Safe Browsing | 默认开启，可在设置关闭 |
| 第三方 Cookie | `CookieManager.setAcceptThirdPartyCookies(webView, false)`（默认） |
| 原生桥 | 使用 `WebViewCompat.addWebMessageListener`（限定 `allowedOriginRules`），**不使用** `addJavascriptInterface` |

所有 `androidx.webkit` 能力调用前均使用 `WebViewFeature.isFeatureSupported(...)` 检查并提供降级。

### 4.4 多标签与内存

- 活跃 WebView 上限默认 3 个（低内存设备 2 个，基于 `ActivityManager.isLowRamDevice` / `memoryClass`），按 LRU 淘汰。
- 淘汰时：调用 `WebView.saveState(bundle)` 保存前进后退栈 → 序列化存入 `TabEntity.stateBlob` → `destroy()`。再次激活时 `restoreState` 或按 URL 重新加载。
- 响应 `onTrimMemory`：`TRIM_MEMORY_RUNNING_LOW` 及以上时淘汰至仅保留当前标签。
- 会话持久化：标签列表变化时防抖（500ms）写入 Room；无痕标签不落盘。

### 4.5 缩略图

- 打开标签切换器前及标签切出时，对当前 WebView 调用 `View.drawToBitmap()`（硬件加速失败时回退 `PixelCopy` 截取窗口区域），缩放至宽 360px，WebP 压缩写入 `cacheDir/thumbnails/{tabId}.webp`。
- 无痕标签缩略图仅保存在内存（`LruCache`）。

### 4.6 无痕模式

- 使用 `androidx.webkit` Multi-Profile（`WebViewFeature.MULTI_PROFILE`）：
  - `ProfileStore.getInstance().getOrCreateProfile("incognito")`，无痕 WebView 创建后立即 `WebViewCompat.setProfile(webView, "incognito")`。
  - 最后一个无痕标签关闭时 `ProfileStore.deleteProfile("incognito")`（需确保该 Profile 下的 WebView 均已销毁）。
- 降级：不支持多 Profile 时，无痕 WebView 关闭缓存（`LOAD_NO_CACHE`），无痕会话结束时清除全局 Cookie、`WebStorage.deleteAllData()`，UI 提示隔离受限。
- 无痕界面所在窗口设置 `FLAG_SECURE`（可配置）。

### 4.7 地址栏输入解析

`UrlResolver`（`core:common`，纯函数，可单测）：

```kotlin
sealed interface ResolvedInput {
    data class Url(val url: String) : ResolvedInput
    data class Search(val query: String) : ResolvedInput
}
```

判定顺序见 [features.md › 地址栏输入解析](features.md#11-地址栏输入解析)。TLD 校验使用内置公共后缀列表（Public Suffix List，随版本更新）。

### 4.8 导航拦截（shouldOverrideUrlLoading）

1. `http/https`：先经过跟踪参数清理（仅主框架导航），若 URL 变化则以新 URL 重新加载。
2. `intent://`：`Intent.parseUri(url, URI_INTENT_SCHEME)`，清除 `component`/`selector` 防止越权，存在可处理的 Activity 时确认后启动，否则尝试 `browser_fallback_url`。
3. 其他 scheme：查询可处理的 App，确认后启动（站点设置中「始终允许」则直接跳转）。
4. `javascript:`、`file:`、`content:` 主框架导航一律阻止。

### 4.9 桌面版网站

- UA：将默认 UA 中的 `Linux; Android X; Model` 替换为 `X11; Linux x86_64`，并去除 `Mobile`。
- UA Client Hints：`WebSettingsCompat.setUserAgentMetadata`（`USER_AGENT_METADATA` 特性）设置 `mobile=false`、`platform="Linux"`。
- 启用 `useWideViewPort` 与 `loadWithOverviewMode`，然后 `reload()`。

### 4.10 网页深色模式

- 应用主题为深色且设置为「跟随应用」或「始终强制深色」时：`WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true)`；页面声明了 `color-scheme` / `prefers-color-scheme` 深色样式时 WebView 优先使用页面样式。
- 「始终强制深色」在应用为浅色主题时，通过为该 WebView 所在视图设置深色 `Configuration`（`uiMode`）上下文实现；若实现不可靠则退化为仅在深色应用主题下生效（M4 期间验证）。

### 4.11 其他回调

| 回调 | 处理 |
| --- | --- |
| `onShowCustomView` / `onHideCustomView` | 将全屏视图放入 Compose 顶层覆盖层，`WindowInsetsControllerCompat` 隐藏系统栏，按视频比例设置 `requestedOrientation` |
| `onShowFileChooser` | `ActivityResultContracts` 启动系统文件选择 / 拍照 |
| `onPermissionRequest` | 映射为 Android 运行时权限 + 站点权限策略 |
| `onGeolocationPermissionsShowPrompt` | 虚拟定位生效时直接允许（不申请系统定位权限），否则走站点权限与系统权限 |
| `onRenderProcessGone` | 销毁该 WebView，标签标记为崩溃，UI 显示重新加载页；返回 true 避免 App 崩溃 |
| `onReceivedSslError` | 显示拦截页，默认 `cancel()` |
| `setDownloadListener` | 交给下载模块（携带 UA、Cookie、Referer、Content-Disposition、MIME） |

## 5. 请求拦截链

```mermaid
flowchart LR
    Req["WebResourceRequest"] --> AB{"AdBlock 匹配?"}
    AB -- "拦截" --> Empty["返回空 WebResourceResponse，blockedCount 加一"]
    AB -- "放行" --> SN["Sniffer 观察（只记录不修改）"]
    SN --> Null["返回 null，由 WebView 正常加载"]
```

- 在 `shouldInterceptRequest` 中执行（运行在 WebView 后台线程，需线程安全且快速，目标单次 < 0.2ms）。
- Service Worker 发起的请求通过 `ServiceWorkerControllerCompat.setServiceWorkerClient` 进入同一链路。
- 拦截链不发起网络请求、不读取响应体，所有正常请求均由 WebView 自身加载（保证 Cookie、缓存与 HTTP/2 行为一致）。

## 6. 广告拦截（core:adblock）

### 6.1 规则支持范围

| 规则 | MVP 支持 |
| --- | --- |
| 网络规则 `||domain^`、通配符、`|` 锚点、`^` 分隔符 | ✅ |
| 例外规则 `@@` | ✅ |
| 选项 `$third-party`、`$domain=`、资源类型 `$script/$image/$stylesheet/$xmlhttprequest/$subdocument/$media/$font` | ✅ |
| 正则规则 `/.../` | ✅（独立桶，数量受限） |
| 元素隐藏 `##` / `#@#`（通用与站点级） | ✅ |
| 扩展 CSS（`#?#`、`:has` 等）、脚本注入 `##+js`、`$redirect`、`$csp` | ❌ |

### 6.2 实现

- **解析与编译**：规则下载后在后台线程解析，编译为紧凑二进制索引文件（`filesDir/adblock/engine.bin`），启动时内存映射加载，避免每次启动重新解析文本。
- **匹配结构**：
  - 域名锚定规则按主机名后缀哈希表索引；
  - 其他规则按 URL 中最稀有的 token（≥3 个字符）建立倒排索引；
  - 请求匹配时对 URL 分词并查表，再校验选项；例外规则优先。
- **资源类型推断**：`WebResourceRequest` 不提供类型，按 `isForMainFrame`、`Accept` 头与扩展名推断。
- **元素隐藏**：按页面主机名生成 CSS（`selector{display:none!important}`），通过 DocumentStartScript 注入的脚本向原生请求本站规则并插入 `<style>`。
- **更新**：WorkManager 周期任务（默认 7 天，约束：联网、电量不低），使用 `ETag`/`If-Modified-Since` 条件请求；更新完成后原子替换引擎文件并热切换。
- **初始规则**：随 APK 内置一份编译好的引擎文件（构建时由 Gradle 任务下载并编译），保证首次启动即生效。

### 6.3 跟踪参数清理

内置参数黑名单（`utm_*`、`fbclid`、`gclid`、`msclkid`、`mc_eid`、`yclid` 等），仅对主框架导航生效，支持站点例外。

## 7. 资源嗅探（core:sniffer）

### 7.1 数据流

```mermaid
flowchart LR
    Intercept["shouldInterceptRequest"] --> Classifier["ResourceClassifier"]
    DomScan["DOM 扫描脚本 MutationObserver"] -- "WebMessage" --> Classifier
    Classifier -- "类型未知的媒体候选" --> Probe["HEAD 探测，限并发 2，带页面 Cookie/Referer"]
    Probe --> Classifier
    Classifier --> Store["Tab.sniffedResources 列表状态"]
    Store --> Badge["工具栏角标"]
    Store --> Panel["嗅探面板"]
```

### 7.2 要点

- `SniffedResource`：`url`、`type`、`mime`、`size`、`pageUrl`、`referer`、`requestHeaders`（UA、Origin 等）、`variants`（M3U8 清晰度）、`isProtected`、`discoveredAt`。
- 主框架导航开始时清空该标签的嗅探列表。
- 去重：URL 归一化（去除片段，保留查询参数）后去重。
- 过滤：HLS 分片（`.ts`、`.m4s`、`.aac` 且 URL 属于已知 M3U8 目录）、广告已拦截的请求、小于阈值的图片。
- M3U8 识别后在后台用 OkHttp 获取并解析：若为主列表则填充 `variants`；若包含 `METHOD=SAMPLE-AES` 或 `KEYFORMAT` 为 Widevine/FairPlay，标记 `isProtected`。
- 列表更新在嗅探线程聚合，按 300ms 节流后发射，避免高频重组。

### 7.3 播放器（feature:sniffer）

- ExoPlayer + `DefaultHttpDataSource.Factory().setDefaultRequestProperties(Referer/Cookie/UA)`；代理开启时改用 `OkHttpDataSource`（复用代理感知的 OkHttpClient）。
- M3U8 使用 `HlsMediaSource`；页面关闭不影响播放器（数据已拷贝）。

## 8. 下载引擎（core:download）

### 8.1 组件

| 组件 | 职责 |
| --- | --- |
| `DownloadManager` | 对外 API：新建、暂停、继续、取消、重试；调度队列（同时任务数上限） |
| `HttpDownloader` | 普通文件的多线程分块下载 |
| `HlsDownloader` | M3U8 解析、分片并发下载、解密 |
| `HlsMerger` | 分片合并与 Media3 转封装 |
| `DownloadService` | 前台服务（`foregroundServiceType="dataSync"`），持有进程并更新通知 |
| `DownloadStore` | Room 持久化任务、分块、分片进度 |
| `FileSink` | 通过 MediaStore 写入「Download/Qi/」 |

### 8.2 状态机

```mermaid
stateDiagram-v2
    [*] --> Queued
    Queued --> Running
    Running --> Paused
    Paused --> Queued
    Running --> Merging: "M3U8 分片完成"
    Merging --> Completed
    Running --> Completed: "HTTP 下载完成"
    Running --> Failed
    Merging --> Failed
    Failed --> Queued: "重试"
    Queued --> Cancelled
    Running --> Cancelled
    Paused --> Cancelled
    Completed --> [*]
    Cancelled --> [*]
```

### 8.3 HTTP 多线程分块

1. **探测**：`GET` 携带 `Range: bytes=0-0`（比 `HEAD` 兼容性更好），根据 `206` + `Content-Range` 判断是否支持分块，获取总长度、`ETag`、`Last-Modified`、文件名（`Content-Disposition` → URL → MIME 推断）。
2. **切分**：总长度按线程数 N 均分为 N 个分块（单块最小 1 MB，小文件自动减少线程数）；分块写入 `DownloadChunkEntity`。
3. **写入**：在 MediaStore 中创建 `IS_PENDING=1` 的条目，以 `"rw"` 模式打开 `ParcelFileDescriptor`，所有分块共享一个 `FileChannel`，使用 `channel.write(buffer, position)` 定位写入（线程安全）。
4. **进度**：内存中原子累加，每 1s 或每 1% 将分块进度批量写入 Room；速度使用 3s 滑动窗口计算。
5. **续传**：每个分块从 `start + downloaded` 继续，请求携带 `If-Range: <ETag 或 Last-Modified>`；若服务器返回 `200`（资源已变化）则重置任务。
6. **动态再分配（可选优化）**：某个分块完成后，若剩余最大分块仍很大，则将其后半段拆出给空闲线程。
7. **完成**：`IS_PENDING=0`，发送完成通知；不支持 Range 时单线程顺序写入、不可续传。

### 8.4 M3U8 下载与合并

```mermaid
flowchart LR
    A["获取播放列表"] --> B{"主列表?"}
    B -- "是" --> C["用户选择清晰度"] --> D["获取媒体列表"]
    B -- "否" --> D
    D --> E["解析分片/密钥/EXT-X-MAP，写入 Room"]
    E --> F["分片并发下载到 cacheDir/hls/taskId"]
    F --> G["AES-128-CBC 解密（密钥按 URI 缓存）"]
    G --> H["按序拼接为 TS 或 fMP4"]
    H --> I["Media3 Transformer 转封装为 MP4"]
    I --> J["写入 MediaStore，清理临时目录"]
```

- **解析器**：自研轻量 M3U8 解析（`#EXTM3U`、`#EXT-X-STREAM-INF`、`#EXTINF`、`#EXT-X-KEY`、`#EXT-X-MAP`、`#EXT-X-BYTERANGE`、`#EXT-X-MEDIA-SEQUENCE`、`#EXT-X-DISCONTINUITY`、`#EXT-X-ENDLIST`），相对 URL 基于播放列表 URL 解析。
- **解密**：`Cipher.getInstance("AES/CBC/PKCS5Padding")`；IV 未指定时为 16 字节大端媒体序列号；密钥请求同样携带页面上下文头。
- **独立音轨**：主列表中 `EXT-X-MEDIA TYPE=AUDIO` 单独提供音轨时，分别下载音视频，在转封装阶段通过 Transformer 的 `Composition`（两条 `EditedMediaItemSequence`）合成；MVP 若遇到复杂情况则提示不支持。
- **转封装**：`Transformer` 不设置任何 Effect 时对兼容格式（H.264/H.265 + AAC）执行直通转封装，不重新编码；输出到临时文件后复制进 MediaStore（Transformer 需要文件路径输出）。
- **失败回退**：转封装失败时将拼接好的 `.ts` 直接存入下载目录，并在任务中记录原因。
- 临时目录空间预检：开始前根据分片数 × 平均大小估算，空间不足时提示。

### 8.5 前台服务与后台限制

- 有活跃任务时启动 `DownloadService`，所有任务结束后 `stopSelf()`。
- Android 13+ 申请 `POST_NOTIFICATIONS`；拒绝时下载仍进行，但提示用户无法显示进度通知。
- Android 15+ `dataSync` 前台服务每 24 小时累计运行上限为 6 小时：实现 `Service.onTimeout()`，到达上限时暂停所有任务并通知用户。后续评估迁移到「用户发起的数据传输作业」（`JobInfo.Builder.setUserInitiated`）。
- 进程被杀后：App 下次启动时将 `Running` 状态任务恢复为 `Queued` 并自动继续（可配置）。

### 8.6 网络与代理

- 所有下载请求使用 `core:network` 提供的 `OkHttpClient`；代理开启且模式不为直连时，客户端配置 `Proxy(Proxy.Type.SOCKS, 127.0.0.1:port)`，入站仅监听回环地址。
- 请求头：页面 UA、`Cookie`（`CookieManager.getCookie(url)`，无痕任务从无痕 Profile 的 CookieManager 获取）、`Referer`。

## 9. 内置代理（core:proxy）

### 9.1 架构

```mermaid
flowchart LR
    WV["WebView（ProxyController 覆盖）"] --> Inbound
    DL["下载器 / 播放器（OkHttp Proxy）"] --> Inbound
    subgraph SB["sing-box 进程/服务"]
        Inbound["mixed 入站 127.0.0.1 随机端口（仅回环）"] --> Router["路由：规则 / 全局"]
        Router --> Out["代理出站 selector + urltest"]
        Router --> Direct["direct"]
        Router --> Block["block"]
    end
    Out --> Internet["互联网"]
    Direct --> Internet
```

- **不使用 VpnService**：仅 Qi 自身流量经过代理。
- **集成方式**：使用 sing-box 官方 gomobile 产物 `libbox`（AAR），由 `ProxyService` 加载配置并启动；`PlatformInterface` 中与 TUN、系统网络监控相关的方法提供最小实现。具体 API 以锁定的 sing-box 版本为准（libbox API 在不同版本间有变化，升级需回归测试）。
- **运行位置**：`ProxyService` 运行在独立进程 `:proxy`，隔离 Go 运行时的内存占用与崩溃；主进程通过 Bound Service（AIDL）控制启停、切换节点、获取状态与测速结果。
- **生命周期**：代理开启后，App 在前台时保持运行；App 进入后台且无下载任务时延时停止（默认 5 分钟），有下载任务时由下载前台服务绑定保持。

### 9.2 WebView 接入

- `ProxyController.getInstance().setProxyOverride(config, executor, listener)`（`PROXY_OVERRIDE` 特性）：
  - `addProxyRule("socks://127.0.0.1:port")` 或 HTTP 形式（取验证结论更稳定者）；
  - `bypassSimpleHostnames()` 与局域网地址加入 bypass。
- 直连模式或代理关闭时 `clearProxyOverride`。
- 切换前后需等待回调完成再继续加载，避免请求泄露到直连通道。
- **入站认证**：Android WebView 的全局代理规则与 Java SOCKS 传输均无法可靠传递本地代理的用户名/密码握手；`onReceivedHttpAuthRequest` 只处理目标站点的 HTTP 认证，不能替代 SOCKS5 入站认证。因此实际采用文档预留的降级方案：**随机高位端口 + 仅监听 `127.0.0.1`，不启用入站用户名/密码**，避免破坏 WebView 与 OkHttp 的代理连通性。`SingBoxConfigGenerator` 保留可选 `username`/`password` 参数，供未来传输层支持认证时接线。

### 9.3 配置生成

由 Kotlin 侧模型生成 sing-box JSON 配置：

- `inbounds`：一个 `mixed` 入站。
- `outbounds`：全部节点 + `selector`（手动选择）+ `urltest`（自动选择）+ `direct` + `block`。
- `route`：
  - 规则模式：私有地址 → direct；广告 geosite → block；`geosite-cn` / `geoip-cn` → direct；其余 → selector。
  - 全局模式：私有地址 → direct，其余 → selector。
  - 规则集使用 sing-box `rule_set`（二进制 `.srs`），随 APK 内置并可在线更新。
- `dns`：规则模式下国内域名使用国内 DNS 直连解析，其余经代理远程解析；启用 FakeIP 关闭（浏览器场景不需要）。
- 切换节点通过 Clash API 兼容接口或 libbox 提供的命令接口热切换，无需重启核心。

### 9.4 订阅与分享链接解析

| 输入 | 解析 |
| --- | --- |
| Base64 文本 | 解码后按行解析分享链接 |
| 分享链接 | `ss://`（SIP002）、`vmess://`（v2rayN JSON）、`vless://`、`trojan://`、`hy2://`/`hysteria2://`、`tuic://`、`socks://`、`http(s)://` |
| sing-box JSON | 读取 `outbounds` 中的代理类型出站 |
| Clash YAML | 读取 `proxies`，映射为 sing-box 出站 |

- 解析器均为纯 Kotlin，单元测试覆盖各协议样例。
- 订阅更新使用 WorkManager 周期任务；订阅请求可选「经代理」或「直连」。

### 9.5 测速

- 使用 sing-box `urltest` 能力或命令接口对每个出站请求 `https://www.gstatic.com/generate_204`（可配置），记录延迟；结果写回 `ProxyNodeEntity.latencyMs`。
- 全部测速并发上限 8。

### 9.6 WebRTC 防泄露

- 代理开启时注入 DocumentStartScript：移除或包装 `RTCPeerConnection`，强制 `iceTransportPolicy: "relay"`，阻止通过 STUN 获取真实 IP；可在设置中关闭。

## 10. 虚拟定位（core:location + feature:location）

### 10.1 注入脚本

- 通过 `WebViewCompat.addDocumentStartJavaScript(webView, script, allowedOriginRules = setOf("*"))` 注入，覆盖所有 frame，早于页面脚本执行。
- 脚本内容（由 Kotlin 按当前方案生成，站点级配置由脚本启动时通过 WebMessage 向原生查询本 origin 的方案）：
  - 重写 `navigator.geolocation.getCurrentPosition` / `watchPosition` / `clearWatch`，返回构造的 `GeolocationPosition`（坐标、精度、海拔、时间戳），`watchPosition` 定时回调并加入微小抖动（可配置）。
  - 使被重写函数的 `toString()` 返回 native 形式，降低被检测概率。
  - 时区伪装（可选）：包装 `Intl.DateTimeFormat`（默认 `timeZone`）、`Date.prototype.getTimezoneOffset`、`Date.prototype.toString` 等相关方法。
  - 语言伪装（可选）：覆盖 `navigator.language`、`navigator.languages`。
- 由于站点级方案需在页面脚本前确定，脚本采用「全局方案内联 + 站点覆盖表内联」的方式：方案或站点规则变化时重新注册 DocumentStartScript（`ScriptHandler.remove()` 后重新添加），从而无需异步查询。

### 10.2 Accept-Language

- 主框架导航时通过 `loadUrl(url, additionalHttpHeaders)` 设置 `Accept-Language`；子资源请求无法修改（已知限制）。

### 10.3 坐标系

- 天地图使用 **CGCS2000** 坐标系，与 `navigator.geolocation` 要求的 **WGS-84** 差异为厘米级，对虚拟定位可忽略：选点得到的经纬度**直接作为 WGS-84 保存与注入，不做任何转换**。
- 即使网页自身使用高德/百度等 GCJ-02/BD-09 地图，其 JS SDK 也会自行将浏览器定位的 WGS-84 坐标转换，因此 Qi 始终输出 WGS-84 即可。
- 必须使用天地图的 `_w`（球面墨卡托，EPSG:3857）瓦片矩阵集，以匹配 MapLibre 的投影；不使用 `_c`（经纬度投影）。

### 10.4 天地图 + MapLibre 集成

**地图引擎**

- MapLibre Native Android，Compose 中使用社区库 `maplibre-compose`，或以 `AndroidView` 包装 `MapView` 并用 `LifecycleEventObserver` 转发生命周期（M7 初期评估后二选一）。
- 不加载任何远程 Style：在代码中生成 Style JSON，仅包含天地图 raster source，避免向其他服务发请求。

**图层**（天地图 WMTS 瓦片，子域名 `t0`–`t7` 轮询，最大缩放级别 18）

| 模式 | 底图 | 注记（中文界面） | 注记（英/日文界面） |
| --- | --- | --- | --- |
| 矢量（默认） | `vec_w` | `cva_w` | `eva_w` |
| 影像 | `img_w` | `cia_w` | `eia_w` |

- 瓦片 URL 模板形如 `https://t{n}.tianditu.gov.cn/vec_w/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=vec&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}&tk=<KEY>`（以天地图官方文档为准）。
- 地图右下角显示「© 天地图」与 MapLibre 署名。
- 瓦片缓存使用 MapLibre 自带磁盘缓存（限制 50 MB），可在「清除浏览数据」中一并清除。

**地名搜索与逆地理编码**

- 地名搜索：天地图地名搜索 V2.0 API（按当前地图视野优先），输入防抖 400ms。
- 逆地理编码：天地图逆地理编码 API，地图停止移动后查询中心点地址。
- 通过 `core:network` 的 OkHttpClient 请求（不走内置代理，始终直连），结果用 kotlinx.serialization 解析。
- 海外地点搜索能力有限，搜索无结果时引导用户使用坐标输入。

**坐标输入**

- `CoordinateParser`（纯 Kotlin，单元测试覆盖）支持：十进制 `39.9087, 116.3975`、度分秒 `39°54'31"N 116°23'51"E`、`geo:39.9087,116.3975` URI；校验经纬度范围。
- 进入地图选点页时若剪贴板为可解析坐标，提示「定位到剪贴板坐标」。

**Key 管理**

- 天地图 Key（`tk`）存放在 `local.properties` / CI Secrets，通过 `BuildConfig` 注入，不提交到仓库。
- 未配置 Key 的构建（如社区自行编译）隐藏地图选点，仅保留坐标输入；设置中允许用户填写自己的 Key 覆盖内置 Key。
- Key 类型、安全限制及必要请求头（User-Agent / Referer）以天地图控制台要求为准，M7 初期验证。

**时区推荐**：逆地理编码结果位于中国境内时推荐 `Asia/Shanghai`；境外由用户选择（离线时区边界数据较大，MVP 不内置）。

## 11. 数据层

### 11.1 Room 实体

| 实体 | 主要字段 |
| --- | --- |
| `TabEntity` | `id`、`url`、`title`、`parentId`、`groupId`（预留）、`position`、`lastActiveAt`、`stateBlob`、`isDesktopMode` |
| `BookmarkEntity` | `id`、`parentId`、`isFolder`、`title`、`url`、`position`、`createdAt` |
| `HistoryEntity` | `id`、`url`（唯一）、`title`、`visitCount`、`lastVisitAt`（+ FTS4 表用于搜索） |
| `DownloadTaskEntity` | `id`、`type`（HTTP/HLS）、`url`、`fileName`、`mime`、`totalBytes`、`downloadedBytes`、`status`、`threadCount`、`headersJson`、`etag`、`lastModified`、`supportsRange`、`destUri`、`isIncognito`、`error`、`createdAt`、`completedAt` |
| `DownloadChunkEntity` | `taskId`、`index`、`start`、`end`、`downloaded` |
| `HlsSegmentEntity` | `taskId`、`index`、`url`、`byteRange`、`keyIndex`、`sequence`、`done` |
| `HlsKeyEntity` | `taskId`、`index`、`method`、`uri`、`iv` |
| `SiteSettingEntity` | `host`、`permissionsJson`、`adBlockEnabled`、`desktopMode`、`forceDark`、`locationPolicy`、`locationProfileId`、`externalAppAllowed` |
| `FilterListEntity` | `id`、`name`、`url`、`enabled`、`builtIn`、`etag`、`lastUpdatedAt`、`ruleCount` |
| `ProxySubscriptionEntity` | `id`、`name`、`url`、`updateIntervalHours`、`updateViaProxy`、`lastUpdatedAt` |
| `ProxyNodeEntity` | `id`、`subscriptionId`（手动添加为空）、`name`、`protocol`、`outboundJson`、`latencyMs`、`position` |
| `LocationProfileEntity` | `id`、`name`、`latitude`、`longitude`（WGS-84）、`accuracy`、`altitude`、`timeZone`、`locale` |
| `SearchEngineEntity` | `id`、`name`、`template`、`builtIn` |

- 导出 schema（`room/schemas`），所有版本升级编写 `Migration` 并提供迁移测试。

### 11.2 DataStore 设置

单个类型化 `UserSettings`（kotlinx.serialization），主要字段：

```kotlin
@Serializable
data class UserSettings(
    val searchEngineId: Long,
    val restoreTabsOnLaunch: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val webDarkMode: WebDarkMode = WebDarkMode.FollowApp,
    val toolbarAutoHide: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val trackingProtection: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val safeBrowsing: Boolean = true,
    val webRtcLeakProtection: Boolean = true,
    val incognitoSecureFlag: Boolean = true,
    val clearDataOnExit: Set<ClearDataType> = emptySet(),
    val downloadThreads: Int = 4,
    val maxConcurrentDownloads: Int = 3,
    val proxy: ProxySettings = ProxySettings(),
    val location: LocationSettings = LocationSettings(),
)
```

- 应用语言不存入 DataStore，使用 `AppCompatDelegate.setApplicationLocales()`（配合 `autoStoreLocales` 与 `generateLocaleConfig`）。

## 12. 多语言实现

- `androidResources { generateLocaleConfig = true }`，`res/resources.properties` 声明 `unqualifiedResLocale=en-US`。
- 资源目录：`values/`、`values-zh-rCN/`、`values-zh-rTW/`、`values-ja/`；各 feature 模块维护自己的字符串。
- Lint 将 `MissingTranslation` 设为 error，CI 中检查。

## 13. 安全与隐私

- 不集成任何第三方统计、广告或崩溃上报 SDK；崩溃日志仅保存在本地，用户可在「关于」中手动导出。
- 网络请求仅限：用户访问的网页、过滤规则更新、代理订阅更新与测速、规则集更新、GitHub 版本检查（可关闭）、天地图瓦片与搜索 API（仅在地图选点页面）。
- 代理凭据、订阅 URL 存储于 Room，数据库文件位于应用私有目录；备份导出时提示包含敏感信息。
- `android:allowBackup` 关闭云备份中的浏览数据（`data_extraction_rules.xml` 排除数据库与 WebView 目录）。
- 原生桥仅通过 `addWebMessageListener` 并校验 origin 与消息格式；DocumentStartScript 内的全局变量使用闭包避免被页面访问。

## 14. 性能目标

| 指标 | 目标 |
| --- | --- |
| 冷启动到可输入地址 | < 800ms（中端机），使用 Baseline Profile |
| 拦截链单次耗时 | P99 < 0.5ms |
| 过滤引擎加载 | < 150ms（内存映射） |
| 滚动 | 工具栏动画不掉帧，Compose 侧无多余重组（稳定性注解 + 状态细粒度拆分） |
| 内存 | 3 个活跃标签时 App 进程（不含渲染进程）< 250MB |

- 使用 Macrobenchmark 模块（`:benchmark`）生成 Baseline Profile 并度量启动。
- Release 开启 R8 全量优化与资源压缩。

## 15. 测试策略

| 层级 | 内容 |
| --- | --- |
| 单元测试（JVM） | `UrlResolver`、过滤规则解析与匹配、跟踪参数清理、M3U8 解析与 IV 计算、分块切分与续传计算、订阅/分享链接解析、sing-box 配置生成、坐标解析、定位脚本生成、ViewModel 状态 |
| 集成测试（设备） | Room DAO 与迁移、DataStore、下载引擎（MockWebServer 模拟 Range/中断/ETag 变化）、HLS 合并（内置测试流） |
| UI 测试 | 地址栏编辑、标签切换器、下载列表、代理页的 Compose UI 测试 |
| 手动回归 | WebView 兼容性（不同 WebView 版本）、代理协议实测、天地图选点（国内/海外）、四语种界面 |

## 16. 构建与发布

- **ABI 拆分**：libbox 与 MapLibre 含原生库，体积较大；Release 按 `arm64-v8a`、`armeabi-v7a`、`x86_64` 拆分 APK 并额外提供 universal APK。
- **签名**：Release 签名信息从环境变量 / `local.properties` 读取，CI 中通过 GitHub Secrets 注入。
- **CI（GitHub Actions）**：PR 执行 lint、detekt、单元测试、`assembleDebug`；打 tag 时构建 Release APK、生成 SHA-256 校验和并发布到 GitHub Releases。
- **版本号**：`versionName` 使用语义化版本，`versionCode` 由 CI 根据 tag 计算。
- **应用内更新检查**：请求 GitHub Releases API 比较版本，提示下载（使用自身下载器）。

## 17. 许可证与合规

### 17.1 MIT 源码开源与 GPLv3 组件兼容

- **Qi 自身源码**：采用 **MIT License** 开源（仓库根目录提供 `LICENSE`），任何第三方均可按 MIT 条款自由复用 Qi 编写的代码与模块。
- **与 sing-box（GPL-3.0-or-later）的组合分发**：
  - MIT 属于与 GPL-3.0 完全兼容的宽松许可证，App 中也不包含任何闭源 SDK（地图为 BSD-2 的 MapLibre + 天地图 HTTP 服务），不存在许可证冲突。
  - 当预编译 Release APK 中直接链接 `libbox`（AAR）时，**完整版二进制安装包整体受 GPL-3.0-or-later 分发条款约束**。由于 Qi 源码本就以 MIT 完整公开，天然满足 GPLv3「提供完整对应源码」的要求，发布时只需遵守以下合规清单：
    1. GitHub Releases 与应用内「关于 › 开源许可」明确声明安装包集成了 `sing-box`（GPL-3.0-or-later），附上 GPL-3.0 许可证文本及 Qi、sing-box 双方源码仓库地址。
    2. 遵守 sing-box 的附加条款：App 名称、图标及宣传材料中不使用「sing-box」名称暗示官方关联或背书。
  - **可选解耦方案**：若后续希望提供不受 GPL 约束的纯 MIT 预编译包，可通过 Gradle 构建变体（Product Flavor）提供不含 `libbox` 的 `foss/lite` 构建，或将 `sing-box` 改为独立可执行文件（`ProcessBuilder` + 本地端口通信）。
- **许可证清单自动化**：使用 Gradle 许可证插件（如 `aboutlibraries` 或 `licensee`）在构建时自动生成所有第三方依赖（Compose、OkHttp、Media3、MapLibre、sing-box 等）的许可证列表，在「关于 › 开源许可」中展示。

### 17.2 外部服务条款

- **天地图**：在 M7 开发前确认开发者 Key 的申请类型、每日调用配额、署名展示要求（「© 天地图」），以及公开开源项目内置 Key 的限流与防滥用策略（同时保留设置中「自定义天地图 Key」能力以分散配额压力）。

## 18. 面向后续规划的架构预留

为支持 [features.md › 后续版本规划](features.md#17-后续版本规划post-mvp) 中的预期功能，MVP 阶段在以下位置预留扩展点，不做过度设计但避免后续返工：

| 后续功能 | MVP 阶段预留设计 |
| --- | --- |
| 页面内查找 | `Tab` 接口预留查找状态槽位与 WebView 操作入口，底部工具栏外层采用可切换覆盖条（Overlay Bar）插槽设计 |
| 工具栏手势操作 | 底部工具栏组件将点击与水平/垂直滑动手势解耦，后续可直接挂载 `pointerInput` 手势修饰符 |
| 远程搜索建议 | 地址栏候选采用 `SuggestionSource` 接口聚合（MVP 实现本地历史、书签、剪贴板三个 Source），后续新增 `RemoteSuggestionSource` 即可插入且在无痕模式下自动屏蔽 |
| 标签页分组 | `TabEntity` 预留可空字段 `groupId: String? = null`，标签切换器列表项使用 sealed UI 模型以便后续混排分组卡片 |
| 阅读模式 / 网页翻译 | `ScriptInjector` 按脚本模块注册管理，后续可按需注入正文提取或页内翻译脚本并通过既有的 `WebMessageListener` 通道回传结果 |
| WebDAV 同步 | 备份与恢复模块将「序列化/合并逻辑」与「存储传输通道（`BackupTransport`）」分离，MVP 实现本地 SAF 文件通道，后续新增 WebDAV 通道即可复用同一套导入导出模型 |
| 直播流录制 / MSE 捕获 | `DownloadTaskEntity.type` 使用可扩展枚举，下载引擎按 `Downloader` 策略接口分发任务类型 |
