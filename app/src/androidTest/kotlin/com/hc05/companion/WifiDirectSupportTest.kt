package com.hc05.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.network.NetState
import com.hc05.companion.network.WifiDirectManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WifiDirectSupportTest {
    /** Reports hardware support; on a device without Wi-Fi Direct the manager must say UNSUPPORTED and refuse to start. */
    @Test fun unsupportedHardwareIsReportedNotCrashed() {
        val m = WifiDirectManager(InstrumentationRegistry.getInstrumentation().targetContext)
        android.util.Log.i("H5NET", "wifi-direct supported=${m.supported} state=${m.state.value}")
        if (!m.supported) { m.start(); m.discover(); assertEquals(NetState.UNSUPPORTED, m.state.value) }
        else assertEquals(NetState.IDLE, m.state.value)
    }
}
