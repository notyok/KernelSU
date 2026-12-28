package me.weishu.kernelsu.ui.screen.tycoontools

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.ui.util.getKsuDaemonPath
import me.weishu.kernelsu.ui.util.getRootShell
import me.weishu.kernelsu.ui.util.reboot
import java.io.File

data class SoftRebootDiagnostics(
    val ksudAvailable: Boolean,
    val bootCompleted: String,
    val zygoteState: String,
    val zygotePid: String,
    val systemServerPid: String,
    val kernelUptime: String,
    val bootReason: String,
    val roBootReason: String,
    val zygoteBootTime: String,
    val systemBootTime: String,
)

data class ToolRunResult(
    val success: Boolean,
    val log: String,
)

object SoftRebootHelper {

    suspend fun collectDiagnostics(): SoftRebootDiagnostics = withContext(Dispatchers.IO) {
        val shell = getRootShell(globalMnt = true)
        fun prop(name: String): String =
            runCatching { ShellUtils.fastCmd(shell, "getprop $name").trim() }.getOrDefault("")
        fun cmd(command: String): String =
            runCatching { ShellUtils.fastCmd(shell, command).trim() }.getOrDefault("")

        val ksudPath = getKsuDaemonPath()
        val ksudOk = cmd("[ -x '$ksudPath' ] && echo ok").equals("ok", ignoreCase = true)
        val rawUptime = cmd("cat /proc/uptime").substringBefore(' ')
        val uptimeFormatted = rawUptime.toDoubleOrNull()?.let { secs ->
            val total = secs.toLong()
            val h = total / 3600
            val m = (total % 3600) / 60
            val s = total % 60
            "${h}h ${m}m ${s}s (${rawUptime}s)"
        } ?: rawUptime.ifBlank { "unavailable" }

        SoftRebootDiagnostics(
            ksudAvailable = ksudOk,
            bootCompleted = prop("sys.boot_completed").ifBlank { "unknown" },
            zygoteState = prop("init.svc.zygote").ifBlank { "unknown" },
            zygotePid = cmd("pidof zygote64 || pidof zygote").ifBlank { "unknown" },
            systemServerPid = cmd("pidof system_server").ifBlank { "unknown" },
            kernelUptime = uptimeFormatted,
            bootReason = prop("sys.boot.reason").ifBlank { "none" },
            roBootReason = prop("ro.boot.bootreason").ifBlank { "none" },
            zygoteBootTime = prop("ro.boottime.zygote").ifBlank { "none" },
            systemBootTime = prop("ro.boottime.system").ifBlank { "none" },
        )
    }

    suspend fun triggerSoftReboot(): ToolRunResult = withContext(Dispatchers.IO) {
        val shell = getRootShell(globalMnt = true)
        if (!shell.isRoot) return@withContext ToolRunResult(false, "Root shell unavailable.")
        val ksudPath = getKsuDaemonPath()
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val res = shell.newJob().add("$ksudPath soft-reboot").to(out, err).exec()
        val combined = (out + err).joinToString("\n").trim()
        if (res.isSuccess) {
            ToolRunResult(true, combined.ifBlank { "Soft reboot requested via ksud." })
        } else {
            ToolRunResult(
                false,
                buildString {
                    appendLine("ksud soft-reboot failed (exit ${res.code}).")
                    if (combined.isNotEmpty()) appendLine(combined)
                    append("Consider using a full reboot for clean system state.")
                }.trim()
            )
        }
    }

    fun triggerFullReboot() {
        reboot("")
    }

    suspend fun extractBundledCleanerZip(context: Context): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = File(context.cacheDir, "tycoon_cleaner.zip")
            context.assets.open("tycoon_cleaner.zip").use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            Uri.fromFile(outFile)
        }
    }

    /**
     * Runs the TycoOn Cleaner cleanup steps directly via root shell.
     * Fixes the original $PKG2$PKG3 missing-space typo from run_purge.sh and
     * keeps reboot optional so the user can choose full or soft reboot cleanly.
     */
    suspend fun runCleanerScript(): ToolRunResult = withContext(Dispatchers.IO) {
        val shell = getRootShell(globalMnt = true)
        if (!shell.isRoot) return@withContext ToolRunResult(false, "Root shell unavailable.")
        val script = """
            PKGS="com.audit.appinspector com.burockgames.timeclocker com.mindefy.phoneaddiction.mobilepe"
            for pkg in ${'$'}PKGS; do
                echo "[clean] ${'$'}pkg"
                am force-stop "${'$'}pkg" >/dev/null 2>&1
                pm clear "${'$'}pkg" >/dev/null 2>&1
                pm uninstall --user 0 "${'$'}pkg" >/dev/null 2>&1
                rm -rf /data/user/*/"${'$'}pkg" /data/user_de/*/"${'$'}pkg" /data/data/"${'$'}pkg" 2>/dev/null
                rm -rf /storage/emulated/*/Android/data/"${'$'}pkg" /storage/emulated/*/Android/media/"${'$'}pkg" 2>/dev/null
                settings delete ssaid "${'$'}pkg" >/dev/null 2>&1
            done
            for trk in com.innoxapps.stayfree com.stayfree com.google.android.apps.wellbeing; do
                echo "[trim] ${'$'}trk"
                am force-stop "${'$'}trk" >/dev/null 2>&1
                pm clear "${'$'}trk" >/dev/null 2>&1
                rm -rf /data/user/*/"${'$'}trk"/databases/* 2>/dev/null
            done
            echo "[clean] storage & system usage artifacts"
            find /storage/emulated/0/ /sdcard/ \( -iname "*audit*" -o -iname "*inspector*" -o -iname "*timeclock*" -o -iname "*toxy*" \) -exec rm -rf {} + 2>/dev/null
            find /data/system* -type d -name "usagestats" -exec rm -rf {} + 2>/dev/null
            rm -rf /data/system/batterystats.bin /data/system/appops.xml 2>/dev/null
            settings delete secure android_id >/dev/null 2>&1
            sync
            echo "[done] Cleanup completed. Reboot when ready."
        """.trimIndent()
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val res = shell.newJob().add(script).to(out, err).exec()
        val text = (out + err).joinToString("\n").trim()
        ToolRunResult(res.isSuccess, text.ifBlank { "Exit code: ${res.code}" })
    }

    fun launchNpManager(context: Context): Boolean {
        val pm = context.packageManager
        val knownPackages = listOf("player.normal.np", "com.np.manager")
        for (pkg in knownPackages) {
            val intent: Intent? = pm.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            }
        }
        return false
    }
}
