package com.theveloper.pixelplay.data.backup.model

import com.google.gson.GsonBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** credentials 模块的空载荷契约：用户取消勾选时不得写入任何凭据。 */
class CredentialsPayloadTest {

    private val gson = GsonBuilder().create()

    @Test
    fun `default payload is empty`() {
        val payload = CredentialsPayload()

        assertTrue(payload.isEmpty())
        assertTrue(payload.aiKeys.isEmpty())
        assertTrue(payload.netease.cookies.isBlank())
        assertTrue(payload.research.licenseKey.isBlank())
        assertTrue(payload.webdav.password.isBlank())
        assertTrue(payload.nas.token.isBlank())
    }

    @Test
    fun `any secret makes the payload non empty`() {
        assertFalse(CredentialsPayload(aiKeys = mapOf("openai" to "sk-test")).isEmpty())
        assertFalse(CredentialsPayload(netease = CookieEntry("MUSIC_U=abc")).isEmpty())
        assertFalse(CredentialsPayload(research = ResearchCredentialEntry(signKey = "k")).isEmpty())
        assertFalse(CredentialsPayload(nas = TokenEntry(token = "t")).isEmpty())
        assertFalse(CredentialsPayload(telegram = TelegramCredentialEntry(session = "s")).isEmpty())
    }

    @Test
    fun `serialized empty payload carries no secret values`() {
        val json = gson.toJson(CredentialsPayload())

        assertTrue(json.contains("\"cookies\":\"\""))
        assertFalse(json.contains("MUSIC_U"))
        assertFalse(json.contains("\"password\":\"" + "x"))
    }

    @Test
    fun `credentials sensitive flag never enters the no credential selection`() {
        assertTrue(BackupSection.CREDENTIALS.sensitive)
        assertFalse(BackupSection.CREDENTIALS in BackupSection.withoutCredentials)

        val exportedKeys = BackupSection.withoutCredentials.map { it.key }
        assertFalse(BackupSection.CREDENTIALS.key in exportedKeys)
        assertEquals(17, exportedKeys.size)
    }
}
