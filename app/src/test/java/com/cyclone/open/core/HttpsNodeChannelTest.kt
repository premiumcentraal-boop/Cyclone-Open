package com.cyclone.open.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.URI
import java.time.Instant
import java.util.UUID

class HttpsNodeChannelTest {
    private val scope = NodeScope(UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64))
    private val endpoint = NodeEndpoint(URI("https://node.example/v1/switch"), "b".repeat(64))
    private val now = Instant.parse("2026-11-29T01:00:00Z")
    private val lease = GenerationLease(PhoneTarget(UUID.randomUUID().toString(), RuntimeKind.REMOTE_VM), 5)
    private val request = NodeSwitchRequest(scope, lease, SwitchStage.CONFIRM, UUID.randomUUID())

    @Test
    fun wrongTenantAndExpiredGrantsFailBeforeSending() = runBlocking {
        for (grant in listOf(
            NodeGrant(scope, now, "fixture-secret-000"),
            NodeGrant(scope.copy(tenant = UUID.randomUUID()), now.plusSeconds(20), "fixture-secret-000")
        )) {
            val channel = HttpsNodeChannel(endpoint, scope, { grant }, { now }) { _, _, _ -> error("Unexpected network request") }
            assertTrue(runCatching { channel.exchange(request) }.exceptionOrNull() is IOException)
        }
    }

    @Test
    fun responseMustEchoTheExactRequestAndCarryDisplayProof() = runBlocking {
        val grant = NodeGrant(scope, now.plusSeconds(20), "fixture-secret-000")
        val session = UUID.randomUUID()
        val good = HttpsNodeChannel(endpoint, scope, { grant }, { now }) { peer, secret, body ->
            assertEquals(endpoint, peer)
            assertEquals(grant.secret, secret)
            assertTrue(!body.toString(Charsets.US_ASCII).contains(secret))
            body + "DISPLAY_ATTACHED\n$session\n1\n".toByteArray()
        }
        assertEquals(DisplayProof(lease, session, 1), good.exchange(request).display)
        val wrong = HttpsNodeChannel(endpoint, scope, { grant }, { now }) { _, _, _ -> "DISPLAY_ATTACHED\n$session\n1\n".toByteArray() }
        assertTrue(runCatching { wrong.exchange(request) }.exceptionOrNull() is IOException)
    }
}
