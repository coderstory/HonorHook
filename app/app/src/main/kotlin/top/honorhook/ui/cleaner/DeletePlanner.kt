package top.honorhook.ui.cleaner

/**
 * 选中项 → 删除批次（纯函数）。
 *
 * 两点约束：
 * 1. **去嵌套**：同时选中 `/a/b` 与其父目录 `/a` 时只删父目录，否则父目录先删会让子项报错。
 * 2. 每批 ≤ [BATCH]，显式列出路径（`rm -rf -- <路径…>`），不做通配、不做递归拼接。
 */
object DeletePlanner {

    const val BATCH = 50

    fun normalize(items: List<CleanItem>): List<CleanItem> {
        // 按路径长度升序：父目录一定先于子项出现，之后只需查「祖先是否已被保留」。
        // 旧实现 kept.any 两层嵌套在 1.2 万项时是 O(n²)（实测拖慢删除计划生成）。
        val sorted = items.distinctBy { it.path }.sortedBy { it.path.length }
        val keptDirs = HashSet<String>(sorted.size)
        val kept = ArrayList<CleanItem>(sorted.size)
        for (item in sorted) {
            if (hasKeptAncestor(item.path, keptDirs)) continue
            kept.add(item)
            if (item.isDir) keptDirs.add(item.path)
        }
        return kept
    }

    private fun hasKeptAncestor(path: String, keptDirs: Set<String>): Boolean {
        if (keptDirs.isEmpty()) return false
        var cur = path
        while (true) {
            val slash = cur.lastIndexOf('/')
            if (slash <= 0) return false
            cur = cur.substring(0, slash)
            if (cur in keptDirs) return true
        }
    }

    fun batches(items: List<CleanItem>, size: Int = BATCH): List<List<CleanItem>> {
        require(size > 0) { "batch size must be positive" }
        return normalize(items).chunked(size)
    }

    fun plannedBytes(items: Collection<CleanItem>): Long = items.sumOf { it.bytes }
}
