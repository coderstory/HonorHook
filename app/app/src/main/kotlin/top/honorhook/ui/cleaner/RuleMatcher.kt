package top.honorhook.ui.cleaner

/** 扫描期的一条文件系统条目（解析自 `find -printf` / `du -sk` 输出）。 */
data class FsEntry(
    val path: String,
    val isDir: Boolean,
    val bytes: Long,
    val mtimeMs: Long,
    val isProtected: Boolean,
)

/**
 * 纯函数匹配器：给定条目 + 所属单元 + 规则集，返回第一条命中的规则（或 null）。
 *
 * 规则排序见 docs/plans/2026-12-02-junk-cleaner.md §5：应用专属包优先，其次 specificity，
 * 再按 pathGlobs 数量（更具体的路径更靠前），最后按 id 保证稳定。
 * 保护区在最前面短路——即使规则写错也不会命中 /data/system 之类。
 */
object RuleMatcher {

    fun ordered(rules: List<Rule>): List<Rule> = rules
        .filter { it.enabled && it.hasMatcher() }
        .sortedWith(
            compareByDescending<Rule> { it.packages.isNotEmpty() }
                .thenByDescending { it.specificity }
                .thenByDescending { it.pathGlobs.size }
                .thenBy { it.id },
        )

    fun match(
        entry: FsEntry,
        unit: ScanUnit,
        orderedRules: List<Rule>,
        nowMillis: Long,
    ): Rule? {
        if (entry.isProtected || CleanRules.isProtected(entry.path)) return null
        val name = entry.path.substringAfterLast('/')
        val ext = if (entry.isDir) "" else name.substringAfterLast('.', "").lowercase()
        return orderedRules.firstOrNull { rule -> fits(rule, entry, unit, name, ext, nowMillis) }
    }

    /**
     * 规则维度判定（不含保护区与排序）：扫描期流式匹配用它做「预筛 + 精确判」的第二段，
     * 避免每条候选都重算 80 多条保护区模式。保护区由调用方在命中后统一校验一次。
     */
    internal fun fitsRule(entry: FsEntry, unit: ScanUnit, rule: Rule, nowMillis: Long): Boolean {
        val name = entry.path.substringAfterLast('/')
        val ext = if (entry.isDir) "" else name.substringAfterLast('.', "").lowercase()
        return fits(rule, entry, unit, name, ext, nowMillis)
    }

    private fun fits(
        rule: Rule,
        entry: FsEntry,
        unit: ScanUnit,
        name: String,
        ext: String,
        @Suppress("UNUSED_PARAMETER") nowMillis: Long,
    ): Boolean {
        if (rule.packages.isNotEmpty() && unit.packageName !in rule.packages) return false
        // 目录规则用 `/x/**` 表达「x 这一层 + 它的子树」：`/**` 让 Glob 要求 x 后面还有内容，
        // 于是 x 目录本身匹配不到。目录条目补判一次去掉 `/**` 的模式，否则整目录命中要靠子文件，
        // 大目录反而会漏（实测 MT 工作区 cache、相册回收站这类都是整目录）。
        if (rule.pathGlobs.isNotEmpty() && rule.pathGlobs.none {
                Glob.matches(it, entry.path) ||
                    (entry.isDir && it.endsWith("/**") && Glob.matches(it.removeSuffix("/**"), entry.path))
            }
        ) {
            return false
        }
        if (rule.dirNames.isNotEmpty() && (!entry.isDir || name !in rule.dirNames)) return false
        if (rule.extensions.isNotEmpty() && (entry.isDir || ext !in rule.extensions)) return false
        if (rule.fileNamePatterns.isNotEmpty() &&
            (entry.isDir || rule.fileNamePatterns.none { Glob.matches(it, name) })
        ) return false
        if (rule.isEmpty && (!entry.isDir || entry.bytes != 0L)) return false
        if (rule.emptyFile && (entry.isDir || entry.bytes != 0L)) return false
        if (rule.hiddenName && !name.startsWith(".")) return false
        if (rule.minSizeBytes > 0 && entry.bytes < rule.minSizeBytes) return false
        // 不看创建/修改时间（用户 2026-12-03 明确要求）：垃圾判定不许依赖 mtime，
        // 因为 mtime 会被搬运/恢复/同步改写，反而误伤。nowMillis 保留在签名里是为了
        // 不打断调用方，语义上不再参与判定。
        return true
    }
}
