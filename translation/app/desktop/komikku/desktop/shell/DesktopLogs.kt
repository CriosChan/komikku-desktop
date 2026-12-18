package komikku.desktop.shell

import java.io.File

/** The app's log files (logback, see desktop-resources/logback.xml): what logcat is for Android's crash logs. */
object DesktopLogs {
    private val logDir: File? get() = System.getProperty("komikku.desktop.logDir")?.let(::File)

    /**
     * Appends the warnings and errors (with their stack traces) of the current and previous log files to [target],
     * oldest first, like `logcat *:E -d`.
     */
    fun appendErrors(target: File, maxLines: Int = 5000) {
        val dir = logDir ?: return
        val files = (3 downTo 1).map { File(dir, "komikku.$it.log") } + File(dir, "komikku.log")
        val lines = ArrayDeque<String>()
        var keep = false
        files.filter { it.isFile }.forEach { file ->
            file.useLines { all ->
                all.forEach { line ->
                    // a new entry starts with its timestamp; continuation lines (stack traces) follow their entry
                    if (line.length > 10 && line[4] == '-' && line[7] == '-' && line[10] == ' ') {
                        keep = line.contains(" WARN ") || line.contains(" ERROR ")
                    }
                    if (keep) {
                        lines.addLast(line)
                        if (lines.size > maxLines) lines.removeFirst()
                    }
                }
            }
        }
        if (lines.isNotEmpty()) target.appendText(lines.joinToString("\n", postfix = "\n"))
    }
}
