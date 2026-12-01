package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QrPayloadParserTest {

    @Test
    fun parse_validPayload_returnsValid() {
        val raw = """{"v":1,"s":"https://parentguard.example.com","c":"ABCD-EFGH-JKLM"}"""
        val res = QrPayloadParser.parse(raw)
        assertTrue(res is QrPayloadParser.Result.Valid)
        val valid = res as QrPayloadParser.Result.Valid
        assertEquals("https://parentguard.example.com", valid.serverUrl)
        assertEquals("ABCDEFGHJKLM", valid.code)
    }

    @Test
    fun parse_validPayloadWithPort_preservesPort() {
        val raw = """{"v":1,"s":"https://pg.example.com:8443/api","c":"A2B3C4D5E6F7"}"""
        val res = QrPayloadParser.parse(raw)
        assertTrue(res is QrPayloadParser.Result.Valid)
        val valid = res as QrPayloadParser.Result.Valid
        assertEquals("https://pg.example.com:8443", valid.serverUrl)
        assertEquals("A2B3C4D5E6F7", valid.code)
    }

    @Test
    fun parse_wrongVersion_returnsInvalid() {
        val raw = """{"v":2,"s":"https://parentguard.example.com","c":"ABCDEFGHJKLM"}"""
        assertTrue(QrPayloadParser.parse(raw) is QrPayloadParser.Result.Invalid)
    }

    @Test
    fun parse_httpScheme_returnsInvalid() {
        val raw = """{"v":1,"s":"http://parentguard.example.com","c":"ABCDEFGHJKLM"}"""
        assertTrue(QrPayloadParser.parse(raw) is QrPayloadParser.Result.Invalid)
    }

    @Test
    fun parse_weirdHostOrCredentials_returnsInvalid() {
        val withCreds = """{"v":1,"s":"https://user:pass@evil.com","c":"ABCDEFGHJKLM"}"""
        val emptyHost = """{"v":1,"s":"https:///path","c":"ABCDEFGHJKLM"}"""
        val badHost = """{"v":1,"s":"https://.invalid.","c":"ABCDEFGHJKLM"}"""

        assertTrue(QrPayloadParser.parse(withCreds) is QrPayloadParser.Result.Invalid)
        assertTrue(QrPayloadParser.parse(emptyHost) is QrPayloadParser.Result.Invalid)
        assertTrue(QrPayloadParser.parse(badHost) is QrPayloadParser.Result.Invalid)
    }

    @Test
    fun parse_nonJson_returnsInvalid() {
        assertTrue(QrPayloadParser.parse("bukan-json-sama-sekali") is QrPayloadParser.Result.Invalid)
        assertTrue(QrPayloadParser.parse("") is QrPayloadParser.Result.Invalid)
        assertTrue(QrPayloadParser.parse(null) is QrPayloadParser.Result.Invalid)
    }

    @Test
    fun parse_shortCode_returnsInvalid() {
        val raw = """{"v":1,"s":"https://parentguard.example.com","c":"ABC123"}"""
        assertTrue(QrPayloadParser.parse(raw) is QrPayloadParser.Result.Invalid)
    }
}
