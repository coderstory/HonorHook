package top.honorhook.ui.toolbox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.honorhook.ui.toolbox.FileOrganizer.ActionType
import top.honorhook.ui.toolbox.FileOrganizer.Rule

/**
 * 扫描期目标目录排除（2026-12-12 用户指令）的契约：规则的落点目录不再当源。
 * 关键回归点：R2 的 dirPattern 字面前缀就是自己的作用域 "DCIM/Camera"，
 * 排除必须是「模板解析后的目录」，不能是字面前缀（否则 R2 顶层源文件被一起排掉）。
 */
class FileOrganizerTargetSkipTest {

    private fun archive(dirPattern: String, mergeDir: String = "") = Rule(
        id = "t-archive", name = "archive", builtin = false, scopeDirs = listOf("DCIM/Camera"),
        action = ActionType.ARCHIVE, dirPattern = dirPattern, mergeDir = mergeDir,
    )

    private fun merge(mergeDir: String) = Rule(
        id = "t-merge", name = "merge", builtin = false, scopeDirs = listOf("Pictures/xhsdn"),
        action = ActionType.MERGE, mergeDir = mergeDir,
    )

    private fun skipper(vararg rules: Rule): (String) -> Boolean {
        val preds = FileOrganizer.targetDirSkips(rules.toList())
        return { rel -> preds.any { it(rel) } }
    }

    @Test
    fun `R2 只排除月份目录，不排除作用域顶层源文件`() {
        val skip = skipper(archive("DCIM/Camera/{YYYYMM}"))
        assertTrue(skip("DCIM/Camera/202601/IMG_0001.jpg"))
        assertTrue(skip("DCIM/Camera/202601/sub/IMG_0001.jpg"))
        assertFalse(skip("DCIM/Camera/IMG_0001.jpg"))
        // 4 位年份目录不是 {YYYYMM} 的落点
        assertFalse(skip("DCIM/Camera/2026/IMG_0001.jpg"))
    }

    @Test
    fun `MERGE 排除整棵 mergeDir 子树`() {
        val skip = skipper(merge("Pictures/小红书"))
        assertTrue(skip("Pictures/小红书/a.jpg"))
        assertTrue(skip("Pictures/小红书/a/b.jpg"))
        assertFalse(skip("Pictures/xhsdn/a.jpg"))
        // 前缀相同但不是同一目录
        assertFalse(skip("Pictures/小红书备份/a.jpg"))
        // 编辑器里粘贴绝对路径也要能排除
        assertTrue(skipper(merge("/storage/emulated/0/Pictures/小红书"))("Pictures/小红书/a.jpg"))
    }

    @Test
    fun `多级占位符与 EXT 占位符`() {
        val ym = skipper(archive("Pictures/归档/{YYYY}/{MM}"))
        assertTrue(ym("Pictures/归档/2026/12/a.jpg"))
        assertFalse(ym("Pictures/归档/2026/a.jpg"))

        val ext = skipper(archive("Pictures/Shots/{EXT}"))
        assertTrue(ext("Pictures/Shots/png/a.png"))
        assertFalse(ext("Pictures/Shots/a.png"))
    }

    @Test
    fun `无占位符模板按精确目录排除`() {
        val skip = skipper(archive("Pictures/Archive"))
        assertTrue(skip("Pictures/Archive/a.jpg"))
        assertFalse(skip("Pictures/ArchiveOld/a.jpg"))
        assertFalse(skip("Pictures/Archive"))
    }

    @Test
    fun `未知占位符与删除类规则不产生排除`() {
        assertFalse(skipper(archive("Pictures/{FOO}/a")).invoke("Pictures/x/a.jpg"))
        assertFalse(skipper(archive("")).invoke("Pictures/x/a.jpg"))
        assertFalse(skipper(merge("")).invoke("Pictures/x/a.jpg"))
        val del = Rule("t-del", "del", builtin = false, scopeDirs = emptyList(),
            action = ActionType.DELETE, dirPattern = "Pictures/{YYYYMM}")
        assertFalse(skipper(del).invoke("Pictures/202601/a.jpg"))
    }

    @Test
    fun `规则目标的并集全部生效`() {
        val skip = skipper(
            archive("DCIM/Camera/{YYYYMM}"),
            merge("Pictures/小红书"),
            merge("Movies/小红书"),
        )
        assertTrue(skip("DCIM/Camera/202512/VID_1.mp4"))
        assertTrue(skip("Pictures/小红书/a.jpg"))
        assertTrue(skip("Movies/小红书/a.mp4"))
        assertFalse(skip("Pictures/WeiXin/a.jpg"))
    }
}
