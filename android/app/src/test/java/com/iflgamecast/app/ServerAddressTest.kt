package com.iflgamecast.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which server addresses the app accepts: https anywhere, plain http only for a server on this device or network. */
class ServerAddressTest {
    @Test fun localAddressesAreRecognised() {
        for (h in listOf("localhost", "127.0.0.1", "10.0.2.2", "192.168.1.20", "172.16.0.5", "172.31.255.1", "10.1.2.3", "gamecast.local", "::1", "169.254.1.1"))
            assertTrue(h, Api.isLocalHost(h))
        for (h in listOf("iflgamecast.colebolebole.xyz", "8.8.8.8", "172.32.0.1", "192.169.1.1", "1.2.3", "localhost.example.com", "300.1.1.1"))
            assertFalse(h, Api.isLocalHost(h))
    }

    @Test fun bareLocalHostsGetHttp() {
        assertEquals("http://localhost:3000", Api.normalize("localhost:3000"))
        assertEquals("http://192.168.1.20:3000", Api.normalize(" 192.168.1.20:3000/ "))
        assertEquals("http://10.0.2.2:3000", Api.normalize("10.0.2.2:3000/api/v1"))
        assertEquals("http://127.0.0.1:3055", Api.normalize("127.0.0.1:3055"))
    }

    @Test fun bareOtherHostsGetHttps() {
        assertEquals("https://iflgamecast.colebolebole.xyz", Api.normalize("iflgamecast.colebolebole.xyz"))
        assertEquals("https://example.com:8443", Api.normalize("example.com:8443/"))
    }

    @Test fun explicitSchemesAreKept() {
        assertEquals("http://localhost:3000", Api.normalize("http://localhost:3000/"))
        assertEquals("https://localhost:3000", Api.normalize("https://localhost:3000"))
    }

    @Test fun httpOnlyAllowedForLocalServers() {
        assertNull(Api.problemWith("http://localhost:3000"))
        assertNull(Api.problemWith("http://192.168.1.20:3000"))
        assertNull(Api.problemWith("http://[::1]:3000"))
        assertNull(Api.problemWith("https://iflgamecast.colebolebole.xyz"))
        assertNotNull(Api.problemWith("http://iflgamecast.colebolebole.xyz"))
        assertNotNull(Api.problemWith("http://8.8.8.8"))
        assertNotNull(Api.problemWith(""))
    }

    @Test fun credentialsInTheAddressDontFoolTheCheck() {
        assertNotNull(Api.problemWith("http://localhost@evil.example.com"))
    }
}
