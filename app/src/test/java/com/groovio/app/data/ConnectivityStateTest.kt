package com.groovio.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectivityStateTest {
    private fun caps(internet: Boolean = true, notMetered: Boolean = false, wifi: Boolean = false, vpn: Boolean = false) =
        ConnectivityState.Caps(internet, notMetered, wifi, vpn)

    @Test fun `no network or no internet capability is offline`() {
        assertEquals(ConnectivityState(false, false), ConnectivityState.from(null))
        assertEquals(ConnectivityState(false, false), ConnectivityState.from(caps(internet = false, notMetered = true, wifi = true)))
    }

    @Test fun `mobile data is online but metered`() {
        assertEquals(ConnectivityState(true, false), ConnectivityState.from(caps()))
    }

    @Test fun `wifi and a vpn over wifi are online and unmetered`() {
        assertEquals(ConnectivityState(true, true), ConnectivityState.from(caps(notMetered = true, wifi = true)))
        assertEquals(ConnectivityState(true, true), ConnectivityState.from(caps(notMetered = true, vpn = true)))
    }

    @Test fun `a vpn over mobile data is online but metered`() {
        assertEquals(ConnectivityState(true, false), ConnectivityState.from(caps(vpn = true)))
    }
}
