package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {

    @Test
    fun parse_lockApp_validPackage_returnsLockAppCommand() {
        val data = mapOf("cmd" to "lock_app", "package" to "com.example.youtube")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.LockApp)
        assertEquals("com.example.youtube", (result as RemoteCommand.LockApp).packageName)
    }

    @Test
    fun parse_lockApp_missingPackage_returnsUnknown() {
        val data = mapOf("cmd" to "lock_app")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.Unknown)
    }

    @Test
    fun parse_unlockApp_validPackage_returnsUnlockAppCommand() {
        val data = mapOf("cmd" to "unlock_app", "package" to "com.example.game")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.UnlockApp)
        assertEquals("com.example.game", (result as RemoteCommand.UnlockApp).packageName)
    }

    @Test
    fun parse_unlockApp_emptyPackage_returnsUnknown() {
        val data = mapOf("cmd" to "unlock_app", "package" to "   ")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.Unknown)
    }

    @Test
    fun parse_lockDevice_returnsLockDeviceCommand() {
        val data = mapOf("cmd" to "lock_device")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.LockDevice)
    }

    @Test
    fun parse_reportNow_returnsReportNowCommand() {
        val data = mapOf("cmd" to "report_now")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.ReportNow)
    }

    @Test
    fun parse_syncRules_returnsSyncRulesCommand() {
        val data = mapOf("cmd" to "sync_rules")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.SyncRules)
    }

    @Test
    fun parse_locateNow_returnsLocateNowCommand() {
        val data = mapOf("cmd" to "locate_now")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.LocateNow)
    }

    @Test
    fun parse_hideApp_validPackage_returnsHideAppCommand() {
        val data = mapOf("cmd" to "hide_app", "package" to "com.game.tiktok")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.HideApp)
        assertEquals("com.game.tiktok", (result as RemoteCommand.HideApp).packageName)
    }

    @Test
    fun parse_unhideApp_validPackage_returnsUnhideAppCommand() {
        val data = mapOf("cmd" to "unhide_app", "package" to "com.game.tiktok")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.UnhideApp)
        assertEquals("com.game.tiktok", (result as RemoteCommand.UnhideApp).packageName)
    }

    @Test
    fun parse_uninstallApp_validPackage_returnsUninstallAppCommand() {
        val data = mapOf("cmd" to "uninstall_app", "package" to "com.toxic.app")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.UninstallApp)
        assertEquals("com.toxic.app", (result as RemoteCommand.UninstallApp).packageName)
    }

    @Test
    fun parse_setDns_withHostAndMode_returnsSetDnsCommand() {
        val data = mapOf(
            "cmd" to "set_dns",
            "dns_host" to "family.cloudflare-dns.com",
            "dns_mode" to "specified"
        )
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.SetDns)
        val setDns = result as RemoteCommand.SetDns
        assertEquals("family.cloudflare-dns.com", setDns.host)
        assertEquals("specified", setDns.mode)
    }

    @Test
    fun parse_setDns_resetOpportunistic_returnsSetDnsCommand() {
        val data = mapOf(
            "cmd" to "set_dns",
            "dns_mode" to "opportunistic"
        )
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.SetDns)
        val setDns = result as RemoteCommand.SetDns
        assertEquals(null, setDns.host)
        assertEquals("opportunistic", setDns.mode)
    }

    @Test
    fun parse_usbDebuggingCommands_returnCorrectCommand() {
        val lockCmd = CommandParser.parse(mapOf("cmd" to "lock_usb_debugging"))
        assertTrue(lockCmd is RemoteCommand.SetUsbDebuggingLocked)
        assertTrue((lockCmd as RemoteCommand.SetUsbDebuggingLocked).locked)

        val unlockCmd = CommandParser.parse(mapOf("cmd" to "unlock_usb_debugging"))
        assertTrue(unlockCmd is RemoteCommand.SetUsbDebuggingLocked)
        org.junit.Assert.assertFalse((unlockCmd as RemoteCommand.SetUsbDebuggingLocked).locked)

        val setCmdTrue = CommandParser.parse(mapOf("cmd" to "set_usb_debugging", "locked" to "true"))
        assertTrue((setCmdTrue as RemoteCommand.SetUsbDebuggingLocked).locked)

        val setCmdFalse = CommandParser.parse(mapOf("cmd" to "set_usb_debugging", "locked" to "0"))
        org.junit.Assert.assertFalse((setCmdFalse as RemoteCommand.SetUsbDebuggingLocked).locked)
    }

    @Test
    fun parse_unpair_returnsUnpairCommand() {
        val cmd1 = CommandParser.parse(mapOf("cmd" to "unpair"))
        assertTrue(cmd1 is RemoteCommand.Unpair)

        val cmd2 = CommandParser.parse(mapOf("cmd" to "reset_pairing"))
        assertTrue(cmd2 is RemoteCommand.Unpair)
    }

    @Test
    fun parse_unknownCommand_returnsUnknown() {
        val data = mapOf("cmd" to "wipe_device_secretly")
        val result = CommandParser.parse(data)

        assertTrue(result is RemoteCommand.Unknown)
        assertEquals("wipe_device_secretly", (result as RemoteCommand.Unknown).rawCmd)
    }

    @Test
    fun parse_emptyData_returnsUnknown() {
        val result = CommandParser.parse(emptyMap())
        assertTrue(result is RemoteCommand.Unknown)
    }

    @Test
    fun parse_beaconCommands_returnRingAndStopBeacon() {
        assertTrue(CommandParser.parse(mapOf("cmd" to "ring_beacon")) is RemoteCommand.RingBeacon)
        assertTrue(CommandParser.parse(mapOf("cmd" to "stop_beacon")) is RemoteCommand.StopBeacon)
    }
}
