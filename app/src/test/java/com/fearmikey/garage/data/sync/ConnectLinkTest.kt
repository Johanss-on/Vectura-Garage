package com.fearmikey.garage.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectLinkTest {

    private fun ok(text: String): ConnectLink.Payload {
        val r = ConnectLink.parse(text)
        assertTrue("expected Ok for $text but got $r", r is ConnectLink.Result.Ok)
        return (r as ConnectLink.Result.Ok).payload
    }

    private fun invalid(text: String?): ConnectLink.Reason {
        val r = ConnectLink.parse(text)
        assertTrue("expected Invalid for $text but got $r", r is ConnectLink.Result.Invalid)
        return (r as ConnectLink.Result.Invalid).reason
    }

    @Test
    fun parsesTheServerLink() {
        // Exactly what Vectura Garage Server's ConnectLink.uri produces.
        val p = ok("vecturagarage://connect?v=1&url=https%3A%2F%2Fgarage.example.com&user=mike&pass=abc-DEF_123")
        assertEquals("https://garage.example.com", p.serverUrl)
        assertEquals("mike", p.username)
        assertEquals("abc-DEF_123", p.password)
        assertEquals("https://garage.example.com/dav/", p.webDavUrl)
    }

    @Test
    fun decodesEscapedCharactersInEveryField() {
        // Server side: "a b&c=d+e%f/g?h#i'ü" for the password, "anna marie+1@home" for the user.
        val p = ok(
            "vecturagarage://connect?v=1&url=http%3A%2F%2F192.168.1.5%3A8080%2Fgarage" +
                "&user=anna%20marie%2B1%40home&pass=a%20b%26c%3Dd%2Be%25f%2Fg%3Fh%23i%27%C3%BC",
        )
        assertEquals("http://192.168.1.5:8080/garage", p.serverUrl)
        assertEquals("anna marie+1@home", p.username)
        assertEquals("a b&c=d+e%f/g?h#i'ü", p.password)
    }

    @Test
    fun toleratesCaseTrailingSlashesWhitespaceAndUnknownParameters() {
        val p = ok("  VecturaGarage://Connect/?v=1&url=http%3A%2F%2Fgarage.lan%2F&user=mike&pass=pw&future=1  ")
        assertEquals("http://garage.lan", p.serverUrl)
        assertEquals("pw", p.password)
    }

    @Test
    fun firstValueWinsWhenAKeyRepeats() {
        val p = ok("vecturagarage://connect?v=1&url=https%3A%2F%2Fa.example&url=https%3A%2F%2Fevil.example&user=mike&pass=pw")
        assertEquals("https://a.example", p.serverUrl)
    }

    @Test
    fun rejectsOtherSchemesAndCodes() {
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid(null))
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid(""))
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid("1FTFW1E50MFA00000")) // a VIN
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid("https://garage.example.com/?v=1&url=x&user=a&pass=b"))
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid("otpauth://totp/x?secret=ABC"))
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid("vecturagarage://pair?v=1&url=https%3A%2F%2Fa.example&user=a&pass=b"))
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid("vecturagarage://connect"))
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid("vecturagarage://connect?url=https%3A%2F%2Fa.example&user=a&pass=b")) // no version
        assertEquals(ConnectLink.Reason.NOT_A_CONNECT_CODE, invalid("vecturagarage://connect?v=1&url=%ZZ&user=a&pass=b")) // broken escape
        assertFalse(ConnectLink.looksLikeConnectLink("https://example.com"))
        assertTrue(ConnectLink.looksLikeConnectLink("VECTURAGARAGE://connect?v=1"))
    }

    @Test
    fun rejectsOtherVersions() {
        assertEquals(ConnectLink.Reason.UNSUPPORTED_VERSION, invalid("vecturagarage://connect?v=2&url=https%3A%2F%2Fa.example&user=a&pass=b"))
        assertEquals(ConnectLink.Reason.UNSUPPORTED_VERSION, invalid("vecturagarage://connect?v=0&url=https%3A%2F%2Fa.example&user=a&pass=b"))
    }

    @Test
    fun rejectsUrlsThatArentHttpServers() {
        for (url in listOf(
            "javascript%3Aalert(1)",
            "file%3A%2F%2F%2Fsdcard%2Fx",
            "content%3A%2F%2Fcom.example%2Fx",
            "ftp%3A%2F%2Fgarage.lan",
            "garage.lan", // no scheme
            "http%3A%2F%2F", // no host
            "https%3A%2F%2Fuser%3Apw%40garage.lan", // credentials in the URL
            "https%3A%2F%2Fgarage.lan%2F%3Fx%3D1", // query
            "https%3A%2F%2Fgarage%20lan", // whitespace
            "",
        )) {
            assertEquals(url, ConnectLink.Reason.BAD_URL, invalid("vecturagarage://connect?v=1&url=$url&user=a&pass=b"))
        }
        assertEquals(ConnectLink.Reason.BAD_URL, invalid("vecturagarage://connect?v=1&user=a&pass=b"))
    }

    @Test
    fun rejectsMissingUsernameOrPassword() {
        val u = "https%3A%2F%2Fgarage.example.com"
        assertEquals(ConnectLink.Reason.MISSING_FIELDS, invalid("vecturagarage://connect?v=1&url=$u&pass=pw"))
        assertEquals(ConnectLink.Reason.MISSING_FIELDS, invalid("vecturagarage://connect?v=1&url=$u&user=mike"))
        assertEquals(ConnectLink.Reason.MISSING_FIELDS, invalid("vecturagarage://connect?v=1&url=$u&user=%20&pass=pw"))
        assertEquals(ConnectLink.Reason.MISSING_FIELDS, invalid("vecturagarage://connect?v=1&url=$u&user=mike&pass="))
    }

    @Test
    fun payloadNeverPrintsThePassword() {
        assertFalse("secret" in ConnectLink.Payload("https://a.example", "mike", "secret").toString())
    }

    @Test
    fun inboxHandsOutALinkOnce() {
        ConnectLinkInbox.offer("vecturagarage://connect?v=1")
        assertEquals("vecturagarage://connect?v=1", ConnectLinkInbox.take())
        assertEquals(null, ConnectLinkInbox.take())
    }
}
