package me.weishu.kernelsu.ui.screen.filemanager

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.ui.util.getRootShell

data class FileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val isExecutable: Boolean,
    val permissions: String,
    val sizeBytes: Long,
    val owner: String,
    val group: String,
)

data class OpResult(
    val success: Boolean,
    val output: String,
)

object FileManagerOps {

    fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun parentOf(path: String): String {
        val clean = path.trimEnd('/')
        if (clean.isEmpty()) return "/"
        val idx = clean.lastIndexOf('/')
        return if (idx <= 0) "/" else clean.substring(0, idx)
    }

    fun childOf(parent: String, name: String): String {
        val base = if (parent == "/") "" else parent.trimEnd('/')
        return "$base/$name"
    }

    fun formatSize(bytes: Long): String {
        if (bytes < 0) return ""
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    private fun rootShell(): Shell = getRootShell(globalMnt = true)

    suspend fun listDirectory(path: String): Result<List<FileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val shell = rootShell()
            if (!shell.isRoot) error("Root shell unavailable")
            val q = shQuote(path)
            // Use stat per entry for reliable parsing across Android toybox versions
            val script = """
                cd $q || exit 1
                for e in .* *; do
                    [ "${'$'}e" = "." ] && continue
                    [ "${'$'}e" = ".." ] && continue
                    [ -e "${'$'}e" ] || [ -L "${'$'}e" ] || continue
                    stat -c '%F|%A|%s|%U|%G|%n' "${'$'}e" 2>/dev/null
                done
            """.trimIndent()
            val out = ArrayList<String>()
            val err = ArrayList<String>()
            val res = shell.newJob().add(script).to(out, err).exec()
            if (!res.isSuccess && out.isEmpty()) {
                error(err.joinToString("\n").ifBlank { "Cannot read $path" })
            }
            out.mapNotNull { line ->
                val parts = line.split('|', limit = 6)
                if (parts.size < 6) return@mapNotNull null
                val fileType = parts[0].lowercase()
                val perms = parts[1]
                val size = parts[2].toLongOrNull() ?: 0L
                val owner = parts[3]
                val group = parts[4]
                val name = parts[5]
                val isDir = fileType.contains("directory") || perms.startsWith('d')
                val isLink = fileType.contains("symbolic") || perms.startsWith('l')
                val isExec = !isDir && perms.contains('x')
                FileEntry(
                    name = name,
                    fullPath = childOf(path, name),
                    isDirectory = isDir,
                    isSymlink = isLink,
                    isExecutable = isExec,
                    permissions = perms,
                    sizeBytes = if (isDir) -1L else size,
                    owner = owner,
                    group = group,
                )
            }.sortedWith(compareByDescending<FileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val shell = rootShell()
        val res = shell.newJob().add("[ -e ${shQuote(path)} ] || [ -L ${shQuote(path)} ]").exec()
        res.isSuccess
    }

    suspend fun createFile(path: String): OpResult = runRoot("touch ${shQuote(path)}")

    suspend fun createFolder(path: String): OpResult = runRoot("mkdir -p ${shQuote(path)}")

    suspend fun rename(oldPath: String, newPath: String): OpResult =
        runRoot("mv -f ${shQuote(oldPath)} ${shQuote(newPath)}")

    suspend fun delete(path: String): OpResult =
        runRoot("rm -rf ${shQuote(path)}")

    suspend fun copy(srcPath: String, dstPath: String, overwrite: Boolean): OpResult {
        val cmd = if (overwrite) {
            "rm -rf ${shQuote(dstPath)} && cp -a ${shQuote(srcPath)} ${shQuote(dstPath)}"
        } else {
            "cp -a ${shQuote(srcPath)} ${shQuote(dstPath)}"
        }
        return runRoot(cmd)
    }

    suspend fun move(srcPath: String, dstPath: String, overwrite: Boolean): OpResult {
        val cmd = if (overwrite) {
            "rm -rf ${shQuote(dstPath)} && mv -f ${shQuote(srcPath)} ${shQuote(dstPath)}"
        } else {
            "mv ${shQuote(srcPath)} ${shQuote(dstPath)}"
        }
        return runRoot(cmd)
    }

    suspend fun chmod(path: String, mode: String): OpResult {
        val clean = mode.trim()
        if (!Regex("^[0-7]{3,4}$").matches(clean)) {
            return OpResult(false, "Mode must be 3 or 4 octal digits (e.g. 0755)")
        }
        return runRoot("chmod $clean ${shQuote(path)}")
    }

    suspend fun readText(path: String, maxBytes: Int = 262_144): OpResult = withContext(Dispatchers.IO) {
        val shell = rootShell()
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val res = shell.newJob().add("head -c $maxBytes ${shQuote(path)}").to(out, err).exec()
        if (res.isSuccess) {
            OpResult(true, out.joinToString("\n"))
        } else {
            OpResult(false, err.joinToString("\n").ifBlank { "Failed to read file" })
        }
    }

    suspend fun writeText(path: String, content: String): OpResult = withContext(Dispatchers.IO) {
        val shell = rootShell()
        val delim = "TYCOON_EOF_${System.nanoTime()}"
        val cmd = "cat <<'$delim' > ${shQuote(path)}\n$content\n$delim"
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val res = shell.newJob().add(cmd).to(out, err).exec()
        OpResult(res.isSuccess, (out + err).joinToString("\n").trim())
    }

    suspend fun execute(entry: FileEntry): OpResult = withContext(Dispatchers.IO) {
        val shell = rootShell()
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val q = shQuote(entry.fullPath)
        val cmd = if (entry.name.endsWith(".sh", ignoreCase = true)) {
            "/system/bin/sh $q"
        } else {
            "$q"
        }
        val res = shell.newJob().add(cmd).to(out, err).exec()
        val text = buildString {
            if (out.isNotEmpty()) appendLine(out.joinToString("\n"))
            if (err.isNotEmpty()) {
                if (isNotEmpty()) appendLine()
                appendLine("[stderr]")
                appendLine(err.joinToString("\n"))
            }
            append("Exit code: ${res.code}")
        }
        OpResult(res.isSuccess, text.trim())
    }

    private suspend fun runRoot(cmd: String): OpResult = withContext(Dispatchers.IO) {
        val shell = rootShell()
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val res = shell.newJob().add(cmd).to(out, err).exec()
        val msg = (out + err).joinToString("\n").trim()
        OpResult(res.isSuccess, msg.ifBlank { if (res.isSuccess) "OK" else "Exit code ${res.code}" })
    }
}
