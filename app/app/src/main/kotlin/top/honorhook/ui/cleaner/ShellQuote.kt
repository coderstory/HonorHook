package top.honorhook.ui.cleaner

/**
 * shell 单引号转义。路径直接进 `su -c` 的字符串，任何未转义的引号/分号都会变成命令注入
 * 或截断路径（Android 应用目录/下载文件名带空格、括号、引号很常见）。
 */
object ShellQuote {

    fun q(raw: String): String = "'" + raw.replace("'", "'\\''") + "'"

    fun join(paths: Iterable<String>): String = paths.joinToString(" ") { q(it) }
}
