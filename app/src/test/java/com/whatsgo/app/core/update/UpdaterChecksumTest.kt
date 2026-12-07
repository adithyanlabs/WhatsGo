package com.whatsgo.app.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class UpdaterChecksumTest {
    @Test fun checksumMustMatchExactApkName() {
        val hash = "a".repeat(64)
        assertEquals(hash, Updater.checksumFor("$hash  WhatsGo-nightly.apk", "WhatsGo-nightly.apk"))
        assertThrows(IOException::class.java) {
            Updater.checksumFor("$hash  other.apk", "WhatsGo-nightly.apk")
        }
    }

    @Test fun eachDevicePicksItsOwnApk() {
        val arm64 = arrayOf("arm64-v8a", "armeabi-v7a")
        val arm32 = arrayOf("armeabi-v7a", "armeabi")
        assertEquals(true, Updater.isApkFor("WhatsGo.apk", arm64))
        assertEquals(false, Updater.isApkFor("WhatsGo_armv7.apk", arm64))
        assertEquals(true, Updater.isApkFor("WhatsGo-nightly_armv7.apk", arm32))
        assertEquals(false, Updater.isApkFor("WhatsGo-nightly.apk", arm32))
        assertEquals(false, Updater.isApkFor("SHA256SUMS", arm64))
    }
}
