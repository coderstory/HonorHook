package top.honorhook.ui.cleaner

import org.junit.Test
import java.util.zip.GZIPInputStream

/** 临时诊断：找出 matchRule 的慢条目（跑完即删）。 */
class CleanerSlowPathTest {

    private fun asset(): String {
        val f = java.io.File("src/main/assets/clean_rules.json")
        return if (f.exists()) f.readText() else java.io.File("app/src/main/assets/clean_rules.json").readText()
    }

    @Test
    fun slowest() {
        val rules = CleanRules.parse(asset()).rules
        val compiled = CleanerScanner.compile(RuleMatcher.ordered(rules))
        val unit = ScanUnit("u", UnitKind.APP_EXTERNAL, null, "", emptyList())
        val now = System.currentTimeMillis()
        val slow = ArrayList<Triple<Long, Long, String>>(20)
        var n = 0
        java.io.File("/storage/emulated/0/project/HonorHook/.scratch/data-data-sample.txt").bufferedReader().useLines { lines ->
                for (line in lines) {
                    val parts = line.split('\t')
                    if (parts.size < 2) continue
                    val size = parts[0].toLongOrNull() ?: 0L
                    val p = parts[parts.size - 1]
                    val t0 = System.nanoTime()
                    CleanerScanner.matchRule(compiled, p, false, false, size, 0L, unit, now)
                    val us = (System.nanoTime() - t0) / 1000
                    if (us > 2000) slow.add(Triple(us, n.toLong(), p))
                    n++
                }
            }
        println("SLOW entries=$n over2ms=${slow.size}")
        slow.sortedByDescending { it.first }.take(10).forEach { println("SLOW ${it.first}us #${it.second} ${it.third.take(160)}") }
    }
}
