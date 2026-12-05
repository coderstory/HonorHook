package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 用户白名单契约（用户 m02043）：加入/移除都立即生效，目录条目覆盖整棵子树，
 * 白名单与规则资产、保护区互不影响。
 */
class CleanerUserKeepTest {

    @Test
    fun `加入白名单会归一化去重并保序`() {
        var keep = UserKeep.add(emptyList(), listOf("/data/media/0/Pictures/小红书/", "/data/a/b"))
        assertEquals(listOf("/data/media/0/Pictures/小红书", "/data/a/b"), keep)
        keep = UserKeep.add(keep, listOf("/data/a/b", "/data/a/b/"))
        assertEquals(2, keep.size)
    }

    @Test
    fun `目录条目覆盖整棵子树 文件条目只覆盖自身`() {
        val keep = listOf("/data/media/0/Android/data/com.x/cache")
        assertTrue(UserKeep.isKept("/data/media/0/Android/data/com.x/cache", keep))
        assertTrue(UserKeep.isKept("/data/media/0/Android/data/com.x/cache/abc.bin", keep))
        assertFalse(UserKeep.isKept("/data/media/0/Android/data/com.x/cache2/abc.bin", keep))
        assertFalse(UserKeep.isKept("/data/media/0/Android/data/com.y/cache/abc.bin", keep))

        val fileKeep = listOf("/data/local/tmp/patch.apk")
        assertTrue(UserKeep.isKept("/data/local/tmp/patch.apk", fileKeep))
        assertFalse(UserKeep.isKept("/data/local/tmp/patch.apk.1", fileKeep))
    }

    @Test
    fun `白名单支持 Glob 条目`() {
        val keep = listOf("/data/media/0/Android/data/*/files/backup/**")
        assertTrue(UserKeep.isKept("/data/media/0/Android/data/com.x/files/backup/a.txt", keep))
        assertFalse(UserKeep.isKept("/data/media/0/Android/data/com.x/files/other/a.txt", keep))
    }

    @Test
    fun `移除只删指定条目 且立即可再命中`() {
        val keep = listOf("/data/a", "/data/b")
        val left = UserKeep.remove(keep, "/data/a/")
        assertEquals(listOf("/data/b"), left)
        assertFalse(UserKeep.isKept("/data/a/x", left))
        assertTrue(UserKeep.isKept("/data/b/x", left))
    }

    @Test
    fun `落盘与读回一致 且损坏文件不炸`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "hh-userkeep-${System.nanoTime()}")
        try {
            UserKeep.saveTo(dir, listOf("/data/a", "/data/b"))
            assertEquals(listOf("/data/a", "/data/b"), UserKeep.loadFrom(dir))
            File(dir, "user_keep.json").writeText("{not json")
            assertEquals(emptyList<String>(), UserKeep.loadFrom(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `白名单不影响硬保护区`() {
        val keep = listOf("/data/system/packages.xml")
        assertTrue(UserKeep.isKept("/data/system/packages.xml", keep))
        // 白名单只是「不展示/不删」，不会把保护区变成可删区
        assertTrue(CleanRules.isProtected("/data/system/packages.xml"))
    }
}
