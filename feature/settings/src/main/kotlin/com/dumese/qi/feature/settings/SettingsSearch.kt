package com.dumese.qi.feature.settings

import kotlin.math.abs


/**
 * 设置主页面全部可检索条目的稳定标识。
 */
internal enum class SettingItemId {
    DefaultBrowser,
    SearchEngine,
    SearchSuggestions,
    RestoreTabs,
    Language,
    ThemeMode,
    DynamicColor,
    WebDark,
    TextZoom,
    ToolbarAutoHide,
    BottomToolbar,
    AdBlock,
    ThirdPartyCookies,
    SafeBrowsing,
    WebRtcProtection,
    IncognitoSecure,
    IncognitoLock,
    SiteSettings,
    ClearOnExit,
    ClearData,
    DownloadThreads,
    MaxConcurrentDownloads,
    DownloadLocation,
    Proxy,
    Location,
    ExportBookmarks,
    ImportBookmarks,
    ExportBackup,
    ImportBackup,
    About,
}

/**
 * 设置项搜索索引条目，包含当前语言下的展示文案与跨语种/拼音同义词。
 */
internal data class SearchableSettingEntry(
    val id: SettingItemId,
    val groupTitle: String,
    val title: String,
    val subtitle: String = "",
    val keywords: String = settingSearchKeywords(id),
)

/**
 * 模糊搜索命中结果，附带综合相关度分值与标题高亮字符下标集合。
 */
internal data class SettingSearchMatch(
    val entry: SearchableSettingEntry,
    val score: Int,
    val titleMatchIndices: Set<Int> = emptySet(),
)

/**
 * 设置页模糊匹配器。
 *
 * 支持多词 AND 查询、子串匹配、跳跃子序列匹配、Damerau-Levenshtein 拼写容错，
 * 以及中英同义词与拼音/首字母检索。
 */
internal object SettingsFuzzyMatcher {

    private val whitespaceRegex = Regex("\\s+")
    private val wordSplitRegex = Regex("[^\\p{L}\\p{N}]+")

    fun search(
        entries: List<SearchableSettingEntry>,
        query: String,
    ): List<SettingSearchMatch> {
        val tokens = query.trim()
            .lowercase()
            .split(whitespaceRegex)
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        return entries.mapIndexedNotNull { index, entry ->
            scoreEntry(entry, tokens)?.let { match -> index to match }
        }.sortedWith(
            compareByDescending<Pair<Int, SettingSearchMatch>> { it.second.score }
                .thenBy { it.first },
        ).map { it.second }
    }

    private fun scoreEntry(
        entry: SearchableSettingEntry,
        tokens: List<String>,
    ): SettingSearchMatch? {
        val titleLower = entry.title.lowercase()
        val subtitleLower = entry.subtitle.lowercase()
        val groupLower = entry.groupTitle.lowercase()
        val titleWords = splitWords(titleLower)
        val subtitleWords = splitWords(subtitleLower)
        val keywordWords = splitWords(entry.keywords.lowercase())

        var totalScore = 0
        val highlighted = LinkedHashSet<Int>()

        for (token in tokens) {
            val tokenResult = scoreToken(
                token = token,
                titleLower = titleLower,
                subtitleLower = subtitleLower,
                groupLower = groupLower,
                titleWords = titleWords,
                subtitleWords = subtitleWords,
                keywordWords = keywordWords,
            ) ?: return null
            totalScore += tokenResult.score
            highlighted.addAll(tokenResult.titleIndices)
        }
        return SettingSearchMatch(
            entry = entry,
            score = totalScore,
            titleMatchIndices = highlighted,
        )
    }

    private data class TokenScore(
        val score: Int,
        val titleIndices: Set<Int> = emptySet(),
    )

    private fun scoreToken(
        token: String,
        titleLower: String,
        subtitleLower: String,
        groupLower: String,
        titleWords: List<String>,
        subtitleWords: List<String>,
        keywordWords: List<String>,
    ): TokenScore? {
        val titleHit = matchTitle(token, titleLower, titleWords)
        val subtitleScore = matchSecondaryText(token, subtitleLower, subtitleWords, baseSubstring = 78, baseTypo = 52)
        val groupScore = matchGroup(token, groupLower)
        val keywordScore = matchKeywords(token, keywordWords)

        val bestScore = maxOf(
            titleHit?.score ?: 0,
            subtitleScore,
            groupScore,
            keywordScore,
        )
        if (bestScore <= 0) return null
        return TokenScore(
            score = bestScore,
            titleIndices = titleHit?.titleIndices ?: emptySet(),
        )
    }

    private fun matchTitle(
        token: String,
        titleLower: String,
        titleWords: List<String>,
    ): TokenScore? {
        if (titleLower.isEmpty()) return null
        if (titleLower == token) {
            return TokenScore(score = 140, titleIndices = (0 until titleLower.length).toSet())
        }
        if (titleLower.startsWith(token)) {
            return TokenScore(score = 120, titleIndices = (0 until token.length).toSet())
        }
        val subIdx = titleLower.indexOf(token)
        if (subIdx >= 0) {
            return TokenScore(
                score = 100 - subIdx.coerceAtMost(15),
                titleIndices = (subIdx until subIdx + token.length).toSet(),
            )
        }
        if (token.length >= 2) {
            findTightSubsequence(token, titleLower)?.let { subseq ->
                val span = subseq.last() - subseq.first() + 1
                val maxSpan = maxOf(token.length * 4, 10)
                if (span <= maxSpan) {
                    val consecutive = countConsecutive(subseq)
                    val score = (70 + consecutive * 6 - (span - token.length) * 2).coerceIn(48, 88)
                    return TokenScore(score = score, titleIndices = subseq.toSet())
                }
            }
        }
        val typoDist = bestTypoDistance(token, titleWords)
        if (typoDist != null) {
            return TokenScore(score = 68 - typoDist * 14)
        }
        return null
    }

    private fun matchSecondaryText(
        token: String,
        textLower: String,
        words: List<String>,
        baseSubstring: Int,
        baseTypo: Int,
    ): Int {
        if (textLower.isEmpty()) return 0
        if (textLower.contains(token)) return baseSubstring
        val typoDist = bestTypoDistance(token, words)
        if (typoDist != null) return baseTypo - typoDist * 12
        return 0
    }

    private fun matchGroup(token: String, groupLower: String): Int {
        if (groupLower.isEmpty()) return 0
        if (groupLower.contains(token)) return 66
        if (token.length >= 2 && findTightSubsequence(token, groupLower) != null) return 44
        return 0
    }

    private fun matchKeywords(token: String, keywordWords: List<String>): Int {
        var best = 0
        for (word in keywordWords) {
            val candidate = when {
                word == token -> 74
                word.startsWith(token) -> 64
                word.contains(token) -> 56
                token.length >= 2 && word.length <= token.length * 3 &&
                    findTightSubsequence(token, word) != null -> 42
                else -> {
                    val maxDist = allowedEditDistance(token)
                    if (maxDist > 0 && word.length >= 3) {
                        val d = damerauLevenshtein(token, word, maxDist)
                        if (d <= maxDist) 50 - d * 12 else 0
                    } else {
                        0
                    }
                }
            }
            if (candidate > best) best = candidate
        }
        return best
    }

    private fun splitWords(text: String): List<String> =
        if (text.isBlank()) emptyList() else text.split(wordSplitRegex).filter { it.isNotEmpty() }

    private fun bestTypoDistance(token: String, words: List<String>): Int? {
        val maxDist = allowedEditDistance(token)
        if (maxDist <= 0) return null
        var best: Int? = null
        for (word in words) {
            if (word.length < 3) continue
            val d = damerauLevenshtein(token, word, maxDist)
            if (d <= maxDist && (best == null || d < best)) {
                best = d
            }
        }
        return best
    }

    private fun allowedEditDistance(token: String): Int = when {
        token.length >= 6 -> 2
        token.length >= 3 -> 1
        else -> 0
    }

    /**
     * 在目标字符串中查找紧凑子序列匹配；尽量缩短首尾跨度以避免分散误命中。
     */
    private fun findTightSubsequence(query: String, target: String): IntArray? {
        if (query.length > target.length) return null
        var best: IntArray? = null
        var bestSpan = Int.MAX_VALUE
        var startSearch = 0

        while (startSearch <= target.length - query.length) {
            val firstIdx = target.indexOf(query[0], startSearch)
            if (firstIdx < 0) break
            val indices = IntArray(query.length)
            indices[0] = firstIdx
            var pos = firstIdx + 1
            var matched = true
            for (i in 1 until query.length) {
                val next = target.indexOf(query[i], pos)
                if (next < 0) {
                    matched = false
                    break
                }
                indices[i] = next
                pos = next + 1
            }
            if (!matched) break
            val span = indices.last() - indices.first() + 1
            if (span < bestSpan) {
                bestSpan = span
                best = indices
                if (bestSpan == query.length) break
            }
            startSearch = firstIdx + 1
        }
        return best
    }

    private fun countConsecutive(indices: IntArray): Int {
        var count = 0
        for (i in 1 until indices.size) {
            if (indices[i] == indices[i - 1] + 1) count++
        }
        return count
    }

    /**
     * 计算带相邻换位代价的编辑距离（Optimal String Alignment），超出 [maxDist] 时提前剪枝。
     */
    internal fun damerauLevenshtein(a: String, b: String, maxDist: Int): Int {
        val m = a.length
        val n = b.length
        if (abs(m - n) > maxDist) return maxDist + 1
        if (m == 0) return n
        if (n == 0) return m

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j

        for (i in 1..m) {
            var rowMin = Int.MAX_VALUE
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var cell = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    cell = minOf(cell, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = cell
                if (cell < rowMin) rowMin = cell
            }
            if (rowMin > maxDist) return maxDist + 1
        }
        return dp[m][n]
    }
}

/**
 * 为每个设置项提供中英文同义词、拼音与首字母索引，支持跨语言与口语化搜索。
 */
internal fun settingSearchKeywords(id: SettingItemId): String = when (id) {
    SettingItemId.DefaultBrowser ->
        "default browser app role system moren liulanqi mrllq 默认 浏览器 系统默认"
    SettingItemId.SearchEngine ->
        "search engine google bing baidu duckduckgo default sousuo yinqing ssyq 搜索 引擎 默认搜索"
    SettingItemId.SearchSuggestions ->
        "search suggestions autocomplete suggest online sousuo lianxiang jianyi sslx 搜索 联想 建议 自动补全"
    SettingItemId.RestoreTabs ->
        "restore tabs launch startup session reopen huifu biaoqian qidong hfbq 恢复 标签 启动 会话"
    SettingItemId.Language ->
        "language locale english chinese japanese i18n yuyan yy 语言 中文 英文 日文 切换语言"
    SettingItemId.ThemeMode ->
        "theme mode dark light night system appearance zhuti moshi ztms anhei 主题 模式 深色 暗黑 夜间 浅色 亮色"
    SettingItemId.DynamicColor ->
        "dynamic color material you monet wallpaper palette dongtai quse dtqs 动态 取色 莫奈 壁纸 配色"
    SettingItemId.WebDark ->
        "web dark mode force night page algorithmic darkening wangye shense wyss 网页 深色 暗黑 夜间 强制深色"
    SettingItemId.TextZoom ->
        "text zoom font size scale accessibility wenzi suofang ziti wzsf 网页 文字 字体 大小 缩放 放大"
    SettingItemId.ToolbarAutoHide ->
        "toolbar autohide scroll bar fullscreen gongjulan yincang gjl 自动隐藏 工具栏 全屏"
    SettingItemId.BottomToolbar ->
        "bottom toolbar address bar omnibox one hand dibu dizhilan dbdzl 底部 地址栏 工具栏 单手"
    SettingItemId.AdBlock ->
        "adblock ad blocker filter list subscribe subscription rule easylist tracking utm spm " +
            "guanggao guolv lanjie guize dingyue genzong gggl gglj gzdy " +
            "广告 过滤 拦截 去广告 过滤规则 规则订阅 订阅 跟踪 清理跟踪参数 追踪"
    SettingItemId.ThirdPartyCookies ->
        "cookie cookies third party tracker privacy disanfang 阻止 第三方 隐私 曲奇"
    SettingItemId.SafeBrowsing ->
        "safe browsing phishing malware security warning anquan liulan aqll 安全 浏览 恶意 钓鱼 防护"
    SettingItemId.WebRtcProtection ->
        "webrtc ip leak proxy vpn privacy xielou 代理 阻止 泄露 隐私"
    SettingItemId.IncognitoSecure ->
        "incognito private screenshot record flag secure wuhen jieping jietu whjp 无痕 隐私 禁止 截屏 截图 录屏"
    SettingItemId.IncognitoLock ->
        "incognito lock biometric fingerprint face pin password wuhen suoding zhiwen whsd 无痕 锁定 生物识别 指纹 面容 密码 锁屏"
    SettingItemId.SiteSettings ->
        "site settings permission camera microphone location desktop host domain " +
            "zhandian quanxian zdqx 站点 网站 设置 权限 摄像头 麦克风 定位 桌面版 域名"
    SettingItemId.ClearOnExit ->
        "clear exit quit auto clean data tuichu qingchu tcqc 退出 自动 清除 清理 数据"
    SettingItemId.ClearData ->
        "clear browsing data history cache cookie clean erase qingchu shuju lishi huancun qcsj 清除 清理 浏览 数据 历史 缓存 痕迹"
    SettingItemId.DownloadThreads ->
        "download threads speed multi parallel xiazai xiancheng xzxc 下载 线程 多线程 加速"
    SettingItemId.MaxConcurrentDownloads ->
        "download concurrent max parallel queue xiazai bingfa xzbf 最大 同时 下载 并发"
    SettingItemId.DownloadLocation ->
        "download location path folder directory save storage xiazai weizhi mulu xzwz 下载 保存 位置 目录 路径 文件夹"
    SettingItemId.Proxy ->
        "proxy vpn singbox socks http vmess vless trojan shadowsocks hysteria tuic node subscribe " +
            "daili jiedian dl 内置 代理 节点 订阅 规则 全局 直连"
    SettingItemId.Location ->
        "location gps spoof fake virtual map coordinate dingwei weizhi xuni dw 虚拟 定位 位置 伪装 地图 坐标"
    SettingItemId.ExportBookmarks ->
        "export bookmarks html save backup daochu shuqian dcsq 导出 书签 收藏 备份"
    SettingItemId.ImportBookmarks ->
        "import bookmarks html restore load daoru shuqian drsq 导入 书签 收藏 恢复"
    SettingItemId.ExportBackup ->
        "export backup json config settings daochu beifen dcbf 导出 备份 配置"
    SettingItemId.ImportBackup ->
        "import backup json restore config settings daoru beifen drbf 导入 备份 配置 恢复"
    SettingItemId.About ->
        "about qi version license crash log feedback guanyu banben rizhi gy 关于 版本 开源 许可证 崩溃 日志"
}
