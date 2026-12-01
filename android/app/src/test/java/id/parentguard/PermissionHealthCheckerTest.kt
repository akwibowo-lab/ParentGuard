package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionHealthCheckerTest {

    @Test
    fun allCorePermissionsHealthy_reportsFullCount() {
        val status = PermissionHealthStatus(
            deviceOwner = true,
            usageStats = true,
            location = true,
            batteryOptimizationIgnored = true,
            alwaysOnVpn = false,
        )
        assertEquals(4, status.coreHealthyCount)
        assertEquals(4, status.coreTotalCount)
        assertTrue(status.allCoreHealthy)

        val map = status.toMap()
        assertEquals(true, map["device_owner"])
        assertEquals(true, map["usage_stats"])
        assertEquals(true, map["location"])
        assertEquals(true, map["battery_optimization"])
        assertEquals(false, map["always_on_vpn"])
    }

    @Test
    fun missingCorePermission_reportsDegradedHealth() {
        val status = PermissionHealthStatus(
            deviceOwner = true,
            usageStats = false,
            location = true,
            batteryOptimizationIgnored = false,
            alwaysOnVpn = true,
        )
        assertEquals(2, status.coreHealthyCount)
        assertFalse(status.allCoreHealthy)
    }
}
