package com.pocketllm.app

import com.pocketllm.app.system.DeviceMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceParsingTest {
    @Test fun parsesVmRss() {
        val status = "Name:\tpocketllm\nVmPeak:\t 9000 kB\nVmRSS:\t  123456 kB\nThreads:\t12\n"
        assertEquals(123456L * 1024, DeviceMonitor.parseVmRss(status))
        assertNull(DeviceMonitor.parseVmRss("Name: x\n"))
    }

    @Test fun thermalLabels() {
        assertEquals("Normal", DeviceMonitor.thermalLabel(0))
        assertEquals("Severe", DeviceMonitor.thermalLabel(DeviceMonitor.THERMAL_SEVERE))
        assertEquals("Unknown", DeviceMonitor.thermalLabel(-1))
    }
}
