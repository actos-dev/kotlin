package dev.actos.resources

import dev.actos.ActosVersion
import dev.actos.Transport
import dev.actos.model.LegalDocumentResponse
import dev.actos.model.LegalIndexResponse
import dev.actos.model.LimitsResponse
import kotlinx.serialization.json.JsonElement
import okhttp3.Headers

/**
 * Combined SDK and server version information.
 */
public data class MetaVersion(
    public val sdk: String,
    public val server: JsonElement,
)

public class MetaResource internal constructor(
    internal val transport: Transport,
) {
    /**
     * Performs a lightweight liveness health check.
     *
     * Exempt from rate limits.
     *
     * @return [JsonElement] containing `{"status": "ok"}`.
     */
    public suspend fun health(): JsonElement {
        val response = transport.get("/health")
        return response.parseJson()
    }

    /**
     * Performs a readiness check verifying database and storage connectivity.
     *
     * Exempt from rate limits.
     *
     * @return [JsonElement] containing status details.
     */
    public suspend fun ready(): JsonElement {
        val response = transport.get("/health/ready")
        return response.parseJson()
    }

    /**
     * Returns the Actos Kotlin SDK version and the remote server's version payload.
     *
     * @return [MetaVersion] combining SDK and server version info.
     */
    public suspend fun version(): MetaVersion {
        val response = transport.get("/version")
        val serverJson: JsonElement = response.parseJson()
        return MetaVersion(
            sdk = ActosVersion.VERSION,
            server = serverJson,
        )
    }

    /**
     * Retrieves the raw OpenAPI 3.1 schema of the server.
     *
     * Exempt from rate limits.
     *
     * @return [JsonElement] representing the OpenAPI specification document.
     */
    public suspend fun openapi(): JsonElement {
        val response = transport.get("/openapi.json")
        return response.parseJson()
    }

    /**
     * Retrieves the compact plain-text API reference for agents (`GET /docs/agent`).
     *
     * Exempt from authentication and rate limits.
     */
    public suspend fun agentDocs(): String {
        val response =
            transport.get(
                path = "/docs/agent",
                headers = Headers.headersOf("Accept", "text/plain"),
            )
        return response.use { it.body?.string().orEmpty() }
    }

    /**
     * Lists published legal documents and the current legal version (`GET /legal`).
     *
     * No authentication required.
     */
    public suspend fun legal(): LegalIndexResponse {
        val response = transport.get("/legal")
        return response.parseJson()
    }

    /**
     * Reads a published legal document (`GET /legal/{doc}`).
     *
     * No authentication required. Valid `doc` values are `"terms"`, `"privacy"`,
     * `"cookies"`, and `"rules"`.
     *
     * @param doc Legal document identifier (`terms`, `privacy`, `cookies`, or `rules`).
     * @param lang Optional language code (`tr` or `en`). When omitted, the server selects
     *             based on `Accept-Language`, defaulting to `en`.
     */
    public suspend fun legalDocument(
        doc: String,
        lang: String? = null,
    ): LegalDocumentResponse {
        val queryParams = mapOf("lang" to lang)
        val response = transport.get("/legal/$doc", queryParams = queryParams)
        return response.parseJson()
    }

    /**
     * Retrieves active validation and upload limits published by the server (`GET /limits`).
     *
     * Public, cacheable source of truth for text lengths, tag rules, community limits, image
     * counts, max bytes per image, and accepted MIME types. Exempt from authentication and
     * rate limits.
     */
    public suspend fun limits(): LimitsResponse {
        val response = transport.get("/limits")
        return response.parseJson()
    }
}
