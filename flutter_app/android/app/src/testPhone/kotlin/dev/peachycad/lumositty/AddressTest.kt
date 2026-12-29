package dev.peachycad.lumositty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddressTest {
    @Test fun qrAndManualAddressesAreEquivalent() {
        for (host in listOf("10.0.2.2", "192.168.1.7", "172.16.0.5", "172.31.255.254")) {
            val qr = "http://$host:8787/#01234567"
            assertEquals(qr, normalizeAddress(qr))
            assertEquals(qr, normalizeAddress("  $host:8787#01234567  "))
            assertEquals(qr, normalizeAddress("$host:8787/#01234567"))
        }
    }

    @Test fun onlyCanonicalHomeNetworkAddressesAreAccepted() {
        for (host in listOf("localhost", "0.0.0.0", "127.0.0.1", "192.168.256.1",
            "192.168.01.2", "172.15.0.1", "172.32.0.1", "8.8.8.8", "user@10.0.2.2")) {
            assertNull(host, normalizeAddress("http://$host:8787/#01234567"))
        }
    }

    @Test fun rejectWrongSchemePortPathAndMalformedCodes() {
        for (raw in listOf("", "https://10.0.2.2:8787/#01234567",
            "10.0.2.2:8788/#01234567", "10.0.2.2:8787/extra#01234567",
            "10.0.2.2:8787/", "10.0.2.2:8787/#1234567", "10.0.2.2:8787/#012345678",
            "10.0.2.2:8787/#0123456X", "10.0.2.2:8787/#01234567?extra")) {
            assertNull(raw, normalizeAddress(raw))
        }
    }
}
