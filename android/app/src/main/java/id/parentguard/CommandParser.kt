package id.parentguard

sealed class RemoteCommand {
    data class LockApp(val packageName: String) : RemoteCommand()
    data class UnlockApp(val packageName: String) : RemoteCommand()
    data class HideApp(val packageName: String) : RemoteCommand()
    data class UnhideApp(val packageName: String) : RemoteCommand()
    data class UninstallApp(val packageName: String) : RemoteCommand()
    object LockDevice : RemoteCommand()
    object UnlockDevice : RemoteCommand()
    object ReportNow : RemoteCommand()
    object SyncRules : RemoteCommand()
    object LocateNow : RemoteCommand()
    data class SetDns(val host: String?, val mode: String? = null) : RemoteCommand()
    data class SetUsbDebuggingLocked(val locked: Boolean) : RemoteCommand()
    object CheckUpdate : RemoteCommand()
    object EndSchoolTime : RemoteCommand()
    object RingBeacon : RemoteCommand()
    object StopBeacon : RemoteCommand()
    object Unpair : RemoteCommand()
    data class Unknown(val rawCmd: String?) : RemoteCommand()
}

/**
 * Parser untuk pesan perintah dari FCM backend ke perangkat anak.
 */
object CommandParser {
    fun parse(data: Map<String, String>): RemoteCommand {
        return when (val cmd = data["cmd"]) {
            "lock_app" -> {
                val pkg = data["package"]?.trim()
                if (!pkg.isNullOrEmpty()) RemoteCommand.LockApp(pkg)
                else RemoteCommand.Unknown("lock_app missing package")
            }
            "unlock_app" -> {
                val pkg = data["package"]?.trim()
                if (!pkg.isNullOrEmpty()) RemoteCommand.UnlockApp(pkg)
                else RemoteCommand.Unknown("unlock_app missing package")
            }
            "hide_app" -> {
                val pkg = data["package"]?.trim()
                if (!pkg.isNullOrEmpty()) RemoteCommand.HideApp(pkg)
                else RemoteCommand.Unknown("hide_app missing package")
            }
            "unhide_app" -> {
                val pkg = data["package"]?.trim()
                if (!pkg.isNullOrEmpty()) RemoteCommand.UnhideApp(pkg)
                else RemoteCommand.Unknown("unhide_app missing package")
            }
            "uninstall_app" -> {
                val pkg = data["package"]?.trim()
                if (!pkg.isNullOrEmpty()) RemoteCommand.UninstallApp(pkg)
                else RemoteCommand.Unknown("uninstall_app missing package")
            }
            "lock_device" -> RemoteCommand.LockDevice
            "unlock_device" -> RemoteCommand.UnlockDevice
            "report_now" -> RemoteCommand.ReportNow
            "sync_rules" -> RemoteCommand.SyncRules
            "locate_now" -> RemoteCommand.LocateNow
            "set_dns" -> {
                val host = (data["dns_host"] ?: data["host"] ?: data["package"])?.trim()
                val mode = (data["dns_mode"] ?: data["mode"])?.trim()
                RemoteCommand.SetDns(
                    host = if (host.isNullOrEmpty()) null else host,
                    mode = if (mode.isNullOrEmpty()) null else mode
                )
            }
            "lock_usb_debugging" -> RemoteCommand.SetUsbDebuggingLocked(true)
            "unlock_usb_debugging" -> RemoteCommand.SetUsbDebuggingLocked(false)
            "set_usb_debugging" -> {
                val lockedStr = data["locked"]?.trim()
                val locked = lockedStr == null || lockedStr.equals("true", ignoreCase = true) || lockedStr == "1"
                RemoteCommand.SetUsbDebuggingLocked(locked)
            }
            "check_update" -> RemoteCommand.CheckUpdate
            "end_school_time" -> RemoteCommand.EndSchoolTime
            "ring_beacon" -> RemoteCommand.RingBeacon
            "stop_beacon" -> RemoteCommand.StopBeacon
            "unpair", "reset_pairing" -> RemoteCommand.Unpair
            else -> RemoteCommand.Unknown(cmd)
        }
    }
}
