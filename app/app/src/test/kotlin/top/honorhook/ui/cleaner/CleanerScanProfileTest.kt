package top.honorhook.ui.cleaner

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 真机扫描剖析：用户 2026-12-03 反馈「一次扫描 10 分钟」，要弄清时间是挂在 find 上还是挂在 Java 侧的解析/匹配上。
 *
 * 这里跑的是**真机同一条 find 命令**（`nsenter -t 1 -m -- find /data /cache -xdev -type f …`），
 * 把一次读取切成三段计时：
 *   ① read  = 阻塞在管道上等 find 吐字节（这段时间是 find 的 I/O 与遍历成本，消费者再快也压不下去）
 *   ② parse = 从字节流切出记录、解析 `F\t<size>\t<mtime>\t<path>`（不含匹配）
 *   ③ match = 用真资产里的规则跑一遍 [CleanerScanner.matchRule]
 * 三段占比就是优化优先级。判据文件 `/data/local/tmp/scan-profile`（CI 与日常跑测没有它，自动跳过）；
 * 要跑：`su -c 'touch /data/local/tmp/scan-profile' && bash tools/dev.sh test --tests '*CleanerScanProfileTest*'`。
 */
class CleanerScanProfileTest {

    private val source: String by lazy {
        File("src/main/assets/clean_rules.json").takeIf { it.isFile }?.readText()
            ?: File("app/src/main/assets/clean_rules.json").readText()
    }

    @Test
    fun `一次真机 find 的三段耗时`() {
        assumeTrue("需要 /data/local/tmp/scan-profile 才跑（真机专用，约 2~3 分钟）", File("/data/local/tmp/scan-profile").isFile)
        val compiled = CleanerScanner.compile(CleanRules.parse(source).rules)
        val cmd = "nsenter -t 1 -m -- /system/bin/find /data /cache -xdev -type f " +
            "-printf 'F\\t%s\\t%T@\\t%p\\0' 2>/dev/null"
        val process = ProcessBuilder("su", "-c", cmd).redirectErrorStream(false).start()
        val errDrain = Thread { runCatching { process.errorStream.use { it.readBytes() } } }
            .apply { isDaemon = true; start() }

        var readNs = 0L
        var parseNs = 0L
        var matchNs = 0L
        var records = 0L
        var bytes = 0L
        var hits = 0L
        val buf = ByteArray(1 shl 16)
        val cur = ByteArrayOutputStream(256)
        val started = System.nanoTime()
        val deadline = started + TimeUnit.SECONDS.toNanos(600)

        fun onRecord(text: String) {
            // 与 CleanerScanner.handleRecord 同格式：kind \t size \t mtime \t path
            val t1 = text.indexOf('\t')
            if (t1 != 1) return
            val t2 = text.indexOf('\t', t1 + 1)
            val t3 = if (t2 > 0) text.indexOf('\t', t2 + 1) else -1
            if (t2 < 0 || t3 < 0) return
            val size = text.substring(t1 + 1, t2).toLongOrNull() ?: return
            val mtime = text.substring(t2 + 1, t3).toDoubleOrNull()?.let { (it * 1000).toLong() } ?: 0L
            val path = text.substring(t3 + 1)
            val tMatch = System.nanoTime()
            val pkg = CleanerScanner.packageOf(path)
            val unit = ScanUnit(pkg ?: "sys", UnitKind.APP_EXTERNAL, pkg, pkg ?: "", emptyList())
            if (CleanerScanner.matchRule(compiled, path, false, false, size, mtime, unit, 0L) != null) hits++
            matchNs += System.nanoTime() - tMatch
        }

        try {
            process.inputStream.use { input ->
                while (true) {
                    if (System.nanoTime() > deadline) break
                    val t0 = System.nanoTime()
                    val n = input.read(buf)
                    readNs += System.nanoTime() - t0
                    if (n < 0) break
                    bytes += n
                    var start = 0
                    var i = 0
                    while (i < n) {
                        if (buf[i].toInt() == 0) {
                            // 跨块记录：cur 里是上一块没写完的尾巴，先拼上再解码。
                            cur.write(buf, start, i - start)
                            if (cur.size() > (1 shl 20)) cur.reset() else {
                                val tParse = System.nanoTime()
                                onRecord(cur.toString("UTF-8"))
                                parseNs += System.nanoTime() - tParse
                                records++
                                cur.reset()
                            }
                            start = i + 1
                        }
                        i++
                    }
                    if (start < n && cur.size() + (n - start) < (1 shl 20)) cur.write(buf, start, n - start)
                }
            }
        } finally {
            runCatching { process.destroyForcibly() }
            runCatching { errDrain.join(500L) }
        }

        val totalNs = System.nanoTime() - started
        fun pct(x: Long) = "%.1f%%".format(x * 100.0 / totalNs)
        val mb = bytes / 1024.0 / 1024.0
        println(
            "文件 $records 条 · ${"%.1f".format(mb)}MB · 总 ${totalNs / 1_000_000}ms " +
                "(${"%.1f".format(mb * 1000 / (totalNs / 1_000_000.0))}MB/s)\n" +
                "  ① 等 find 吐数据 read  ${readNs / 1_000_000}ms ${pct(readNs)}\n" +
                "  ② 切记录 + 解析     parse ${parseNs / 1_000_000}ms ${pct(parseNs)}\n" +
                "  ③ 规则匹配         match ${matchNs / 1_000_000}ms ${pct(matchNs)}（命中 $hits 条）\n" +
                "  单文件均摊：read ${"%.1f".format(readNs / 1000.0 / records)}µs · " +
                "parse ${"%.1f".format(parseNs / 1000.0 / records)}µs · match ${"%.1f".format(matchNs / 1000.0 / records)}µs"
        )
        assertTrue("一条记录都没读到：su/nsenter 在测试进程里不可用", records > 0)
    }
}
