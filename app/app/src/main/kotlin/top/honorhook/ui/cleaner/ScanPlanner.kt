package top.honorhook.ui.cleaner

/** 扫描单元 → 调度块（纯函数，单测覆盖）。 */
object ScanPlanner {

    // 真机实测（2026-12-02）：/data/data 只有 2 个应用目录、Android/data 只有 ~9 个，
    // 根路径总数 ~21，远小于计划里的 200/批 —— 「一批 200 目录」的前提不成立。
    // 改成默认一根一块：命令超时（120s）按块计，大目录（媒体/下载）不会拖垮同批的小目录，
    // 4 worker 也能真正并行。批量上限参数保留给「应用数据特别多」的机器。
    const val MAX_PATHS_PER_BLOCK = 1

    fun blocks(units: List<ScanUnit>, maxPathsPerBlock: Int = MAX_PATHS_PER_BLOCK): List<ScanBlock> {
        require(maxPathsPerBlock > 0) { "maxPathsPerBlock must be positive" }
        val roots = units.flatMap { u -> u.roots.map { root -> u to root } }
        return roots.chunked(maxPathsPerBlock).mapIndexed { seq, chunk ->
            ScanBlock(seq, chunk.map { it.second })
        }
    }

    /** 单元根下的 find 深度：媒体缓存要挖到 thumb/thumb/xxx，应用单元两三层足够。 */
    fun depthOf(unit: ScanUnit): Int = when (unit.kind) {
        UnitKind.MEDIA_CACHE -> 4
        UnitKind.MEDIA_USER -> 4
        else -> 3
    }

    fun unitOf(root: String, units: List<ScanUnit>): ScanUnit? =
        units.firstOrNull { it.roots.contains(root) }
}
