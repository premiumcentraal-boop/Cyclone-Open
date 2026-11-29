package com.cyclone.open.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URI
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.time.Instant
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

internal data class NodeEndpoint(val uri: URI, val certificateSha256: String) {
    init {
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.rawQuery == null &&
            uri.rawFragment == null && uri.rawPath == "/v1/switch")
        require(Rules.digest(certificateSha256) == certificateSha256)
    }
}

internal class NodeGrant(val scope: NodeScope, val expiresAt: Instant, val secret: String) {
    init { require(secret.matches(Regex("[A-Za-z0-9._~-]{16,4096}"))) }
}

/** The host must pair and approve a node before supplying a channel or a short-lived grant. */
internal class HttpsNodeChannel(
    private val endpoint: NodeEndpoint,
    private val scope: NodeScope,
    private val grant: () -> NodeGrant?,
    private val now: () -> Instant = Instant::now,
    private val post: (NodeEndpoint, String, ByteArray) -> ByteArray = ::postToPinnedNode
) : AuthorizedNodeChannel {
    override suspend fun exchange(request: NodeSwitchRequest): NodeSwitchReply = withContext(Dispatchers.IO) {
        val access = grant() ?: throw IOException("Node authorization is unavailable.")
        val time = now()
        if (request.lease.target.kind != RuntimeKind.REMOTE_VM || request.scope != scope || access.scope != scope || !time.isBefore(access.expiresAt) ||
            access.expiresAt.isAfter(time.plusSeconds(300))) throw IOException("Node authorization is outside its permitted scope.")
        val prefix = request.run {
            listOf("cyclone-node-v1", scope.tenant, scope.node, scope.backendDigest, lease.target.id,
                lease.generation, stage, requestId).joinToString("\n", postfix = "\n")
        }
        val response = post(endpoint, access.secret, prefix.toByteArray(Charsets.US_ASCII))
        if (response.size > 4096 || response.any { it !in 10..126 }) throw IOException("Invalid node reply encoding.")
        val text = response.toString(Charsets.US_ASCII)
        if (!text.startsWith(prefix) || !text.endsWith('\n')) throw IOException("Node reply scope does not match the request.")
        val fields = text.removePrefix(prefix).dropLast(1).split('\n')
        val outcome = NodeSwitchOutcome.entries.firstOrNull { it.name == fields[0] }
            ?: throw IOException("Unrecognized node outcome.")
        val expectedFields = if (outcome == NodeSwitchOutcome.DISPLAY_ATTACHED) 3 else 1
        if (fields.size != expectedFields) throw IOException("Unexpected node fields.")
        val display = if (expectedFields == 3) {
            val sequence = fields[2].toLongOrNull()
            if (!Rules.validId(fields[1]) || sequence == null || sequence <= 0) throw IOException("Invalid display proof.")
            DisplayProof(request.lease, UUID.fromString(fields[1]), sequence)
        } else null
        NodeSwitchReply(request, outcome, display)
    }
}

private fun postToPinnedNode(endpoint: NodeEndpoint, token: String, request: ByteArray): ByteArray {
    val connection = endpoint.uri.toURL().openConnection() as HttpsURLConnection
    try {
        connection.sslSocketFactory = try { pinnedTls(endpoint.certificateSha256).socketFactory }
        catch (error: GeneralSecurityException) { throw IOException("Node TLS could not be initialized.", error) }
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setFixedLengthStreamingMode(request.size)
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "application/vnd.cyclone.node-v1")
        connection.outputStream.use { it.write(request) }
        if (connection.responseCode != 200) throw IOException("The authorized node rejected the request.")
        return connection.inputStream.use { it.readNBytes(4097) }
    } finally {
        connection.disconnect()
    }
}

private fun pinnedTls(pin: String): SSLContext {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    val platform = factory.trustManagers.filterIsInstance<X509TrustManager>().single()
    val pinned = object : X509TrustManager by platform {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            platform.checkServerTrusted(chain, authType)
            val leaf = chain.firstOrNull() ?: throw CertificateException("Node certificate is missing.")
            val actual = MessageDigest.getInstance("SHA-256").digest(leaf.encoded).joinToString("") { "%02x".format(it) }
            if (!MessageDigest.isEqual(actual.toByteArray(Charsets.US_ASCII), pin.toByteArray(Charsets.US_ASCII))) {
                throw CertificateException("Node certificate pin does not match.")
            }
        }
    }
    return SSLContext.getInstance("TLS").apply { init(null, arrayOf(pinned), null) }
}
