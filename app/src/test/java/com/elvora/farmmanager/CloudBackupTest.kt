package com.elvora.farmmanager

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.elvora.farmmanager.data.cloud.CloudBackupPreferences
import com.elvora.farmmanager.data.cloud.GoogleDriveBackupClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CloudBackupTest {

    @Test
    fun cloudBackupPreferences_persistsAccountAndBackupMetadataWithoutSecrets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = CloudBackupPreferences(context)
        prefs.clearAccount()

        assertFalse(prefs.state.value.isSignedIn)
        prefs.saveSignedInAccount("farmer@example.com", "Rahul Elvora")
        assertTrue(prefs.state.value.isSignedIn)
        assertEquals("farmer@example.com", prefs.state.value.signedInEmail)
        assertEquals("Rahul Elvora", prefs.state.value.displayName)

        prefs.setAutoBackupEnabled(true)
        assertTrue(prefs.state.value.autoBackupEnabled)

        prefs.recordBackupSuccess("elvora_backup_test.json", 4096L, timestampMillis = 123456789L)
        assertEquals("elvora_backup_test.json", prefs.state.value.lastBackupFileName)
        assertEquals(4096L, prefs.state.value.lastBackupSizeBytes)
        assertEquals(123456789L, prefs.state.value.lastBackupMillis)

        prefs.saveWebClientId("123-abc.apps.googleusercontent.com")
        assertEquals("123-abc.apps.googleusercontent.com", prefs.effectiveWebClientId())

        prefs.clearAccount()
        assertFalse(prefs.state.value.isSignedIn)
        assertFalse(prefs.state.value.autoBackupEnabled)
    }

    @Test
    fun driveMultipartBody_targetsAppDataFolderWithJsonPayload() {
        val bodyBytes = GoogleDriveBackupClient.buildMultipartBody(
            boundary = "TestBoundary",
            fileName = "elvora_backup_20261226.json",
            jsonContent = """{"formatVersion":1}""",
        )
        val text = bodyBytes.toString(Charsets.UTF_8)
        assertTrue(text.contains("--TestBoundary"))
        assertTrue(text.contains(""""name":"elvora_backup_20261226.json""""))
        assertTrue(text.contains(""""parents":["appDataFolder"]"""))
        assertTrue(text.contains("""{"formatVersion":1}"""))
        assertTrue(text.contains("--TestBoundary--"))
    }
}
