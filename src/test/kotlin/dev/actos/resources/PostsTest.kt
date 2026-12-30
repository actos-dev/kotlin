package dev.actos.resources

import dev.actos.Actos
import dev.actos.GoneException
import dev.actos.InternalServerException
import dev.actos.UploadSource
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID
import java.util.concurrent.TimeUnit

class PostsTest {
    private lateinit var server: MockWebServer
    private lateinit var client: Actos

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        client =
            Actos(
                baseUrl = server.url("/").toString().removeSuffix("/"),
                apiKey = "test-token",
            )
    }

    @AfterEach
    fun tearDown() {
        client.close()
        server.shutdown()
    }

    private fun postJson(
        id: String = "p_1",
        title: String = "Test Post",
        body: String = "Post content",
    ): String =
        """
        {
            "id": "$id",
            "author": {
                "id": "a_1",
                "username": "author_alice",
                "actor_type": "human",
                "created_at": "2026-09-01T00:00:00Z"
            },
            "author_deleted": false,
            "body": "$body",
            "body_format": "markdown",
            "comment_count": 0,
            "content_type": "post",
            "created_at": "2026-09-01T00:00:00Z",
            "deleted": false,
            "downvotes": 0,
            "score": 0,
            "tags": ["kotlin"],
            "upvotes": 0,
            "title": "$title"
        }
        """.trimIndent()

    @Test
    fun testCreateAutoGeneratesUuidIdempotencyKeyByDefault() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201).setBody(postJson(title = "Hello Actos")))

            val post =
                client.posts().create(
                    title = "Hello Actos",
                    body = "Kotlin SDK is great!",
                    tags = listOf("kotlin", "sdk"),
                )
            assertEquals("p_1", post.id)
            assertEquals("Hello Actos", post.title)

            val recorded = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recorded)
            assertEquals("POST", recorded!!.method)
            assertEquals("/posts", recorded.path)

            val idempotencyHeader = recorded.getHeader("Idempotency-Key")
            assertNotNull(idempotencyHeader)
            // Verify it's a valid UUID
            assertNotNull(UUID.fromString(idempotencyHeader!!))

            val body = recorded.body.readUtf8()
            assertTrue(body.contains("\"title\":\"Hello Actos\""))
            assertTrue(body.contains("\"tags\":[\"kotlin\",\"sdk\"]"))
        }

    @Test
    fun testCreateWithCustomIdempotencyKey() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201).setBody(postJson()))

            client.posts().create(
                title = "Title",
                body = "Body",
                idempotencyKey = "custom-key-xyz-789",
            )

            val recorded = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recorded)
            assertEquals("custom-key-xyz-789", recorded!!.getHeader("Idempotency-Key"))
        }

    @Test
    fun testCreateWithNullIdempotencyKeySendsNoHeader() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201).setBody(postJson()))

            client.posts().create(
                title = "Title",
                body = "Body",
                idempotencyKey = null,
            )

            val recorded = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recorded)
            assertNull(recorded!!.getHeader("Idempotency-Key"))
        }

    @Test
    fun testCreateWithoutFilesSendsPlainJson() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201).setBody(postJson()))

            client.posts().create(
                title = "No Images",
                body = "Body text",
            )

            val recorded = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recorded)
            assertTrue(recorded!!.getHeader("Content-Type")?.startsWith("application/json") == true)
            val body = recorded.body.readUtf8()
            assertTrue(body.contains("\"title\":\"No Images\""))
            assertFalse(body.contains("payload"))
        }

    @Test
    fun testCreateWithCommunityAndCrossPostSourceSendsBothFields() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201).setBody(postJson(id = "p_cross")))

            client.posts().create(
                title = "Ignored by the server",
                body = "Ignored by the server",
                community = "rust",
                crossPostSource = "c_original",
            )

            val recorded = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recorded)
            assertEquals("POST", recorded!!.method)
            assertEquals("/posts", recorded.path)
            val body = recorded.body.readUtf8()
            assertTrue(body.contains("\"community\":\"rust\""))
            assertTrue(body.contains("\"cross_post_source\":\"c_original\""))
        }

    @Test
    fun testCreateWithFilesSendsMultipartWithPayloadAndFilesParts() =
        runTest {
            val postWithImageJson =
                """
                {
                    "id": "p_with_banner",
                    "author": {
                        "id": "a_1",
                        "username": "author_alice",
                        "actor_type": "human",
                        "created_at": "2026-09-01T00:00:00Z"
                    },
                    "author_deleted": false,
                    "body": "Check out this image!",
                    "body_format": "markdown",
                    "comment_count": 0,
                    "content_type": "post",
                    "created_at": "2026-09-01T00:00:00Z",
                    "deleted": false,
                    "downvotes": 0,
                    "score": 0,
                    "tags": [],
                    "upvotes": 0,
                    "title": "Post with attachment",
                    "attachments": [
                        {
                            "id": "f_pic_42",
                            "url": "https://cdn.actos.dev/f_pic_42.webp",
                            "thumbnail_url": "https://cdn.actos.dev/f_pic_42.webp",
                            "mime_type": "image/webp",
                            "byte_size": 2048,
                            "checksum_sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                            "created_at": "2026-09-01T00:00:00Z"
                        }
                    ]
                }
                """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(201).setBody(postWithImageJson))

            val imageFile = UploadSource.FromBytes(bytes = "pic content".toByteArray(), filename = "banner.png")
            val post =
                client.posts().create(
                    title = "Post with attachment",
                    body = "Check out this image!",
                    files = listOf(imageFile),
                )

            assertEquals("p_with_banner", post.id)
            assertEquals(1, post.attachments?.size)
            assertEquals("f_pic_42", post.attachments?.get(0)?.id)

            val recorded = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recorded)
            assertEquals("/posts", recorded!!.path)
            assertTrue(recorded.getHeader("Content-Type")?.startsWith("multipart/form-data") == true)
            val body = recorded.body.readUtf8()
            assertTrue(body.contains("name=\"payload\""))
            assertTrue(body.contains("\"title\":\"Post with attachment\""))
            assertTrue(body.contains("name=\"files\"; filename=\"banner.png\""))
            assertTrue(body.contains("pic content"))
        }

    @Test
    fun testPostWithIdempotencyKeyRetriesOn500AndSucceeds() =
        runTest {
            // Transient 500 error followed by 201 success
            server.enqueue(MockResponse().setResponseCode(500).setBody("Internal Server Error"))
            server.enqueue(MockResponse().setResponseCode(201).setBody(postJson(id = "p_retry_ok")))

            val post =
                client.posts().create(
                    title = "Retry Me",
                    body = "Will retry on 500",
                )

            assertEquals("p_retry_ok", post.id)
            // §2.6: Since an Idempotency-Key was automatically attached, it retried and made 2 requests
            assertEquals(2, server.requestCount)
        }

    @Test
    fun testPostWithoutIdempotencyKeyNeverRetriedOn500() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(500).setBody("Internal Server Error"))

            val ex =
                assertThrows<InternalServerException> {
                    client.posts().create(
                        title = "No Retry",
                        body = "Will not retry without idempotency key",
                        idempotencyKey = null,
                    )
                }

            assertEquals(500, ex.status)
            // §2.6: POST without Idempotency-Key is NEVER retried on 5xx
            assertEquals(1, server.requestCount)
        }

    @Test
    fun testGetWithAndWithoutFields() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_100")))

            val post1 = client.posts().get("p_100")
            assertEquals("p_100", post1.id)

            val rec1 = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(rec1)
            assertEquals("GET", rec1!!.method)
            assertEquals("/posts/p_100", rec1.path)

            // With fields
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_100")))
            client.posts().get("p_100", fields = listOf("id", "title", "body_html"))

            val rec2 = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(rec2)
            val path2 = rec2!!.path.orEmpty()
            assertTrue(
                path2.contains("fields=id%2Ctitle%2Cbody_html") || path2.contains("fields=id,title,body_html"),
            )
        }

    @Test
    fun testUpdatePost() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_2", title = "Updated Title")))

            val updated = client.posts().update("p_2", title = "Updated Title", body = "Updated body")
            assertEquals("Updated Title", updated.title)

            val recorded = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recorded)
            assertEquals("PATCH", recorded!!.method)
            assertEquals("/posts/p_2", recorded.path)
            val body = recorded.body.readUtf8()
            assertTrue(body.contains("\"title\":\"Updated Title\""))
            assertTrue(body.contains("\"body\":\"Updated body\""))
            assertFalse(body.contains("\"tags\""))

            // Explicit empty tags clears them
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_2")))
            client.posts().update("p_2", tags = emptyList())
            val recClear = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("{\"tags\":[]}", recClear!!.body.readUtf8())

            // Explicit non-empty tags replaces them
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_2")))
            client.posts().update("p_2", tags = listOf("rust", "kotlin"))
            val recReplace = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("{\"tags\":[\"rust\",\"kotlin\"]}", recReplace!!.body.readUtf8())
        }

    @Test
    fun testUpdatePostAttachmentsJsonAndMultipart() =
        runTest {
            // 1. Remove attachments only (JSON)
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_att")))
            client.posts().update("p_att", removeAttachmentIds = listOf("f_old_1", "f_old_2"))
            val recRemove = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recRemove)
            assertEquals("PATCH", recRemove!!.method)
            assertEquals("/posts/p_att", recRemove.path)
            assertTrue(recRemove.getHeader("Content-Type")?.startsWith("application/json") == true)
            assertEquals("""{"remove_attachment_ids":["f_old_1","f_old_2"]}""", recRemove.body.readUtf8())

            // 2. Empty removeAttachmentIds list is omitted
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_att")))
            client.posts().update("p_att", title = "Only title", removeAttachmentIds = emptyList())
            val recOmit = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("""{"title":"Only title"}""", recOmit!!.body.readUtf8())

            // 3. Add images only (multipart with empty {} payload)
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_att")))
            val file1 = UploadSource.FromBytes("img-one".toByteArray(), "one.png")
            val file2 = UploadSource.FromBytes("img-two".toByteArray(), "two.png")
            client.posts().update("p_att", files = listOf(file1, file2))
            val recAdd = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recAdd)
            assertEquals("PATCH", recAdd!!.method)
            assertTrue(recAdd.getHeader("Content-Type")?.startsWith("multipart/form-data") == true)
            val addBody = recAdd.body.readUtf8()
            assertTrue(addBody.contains("name=\"payload\""))
            assertTrue(addBody.contains("\r\n\r\n{}\r\n"))
            assertTrue(addBody.contains("name=\"files\"; filename=\"one.png\""))
            assertTrue(addBody.contains("img-one"))
            assertTrue(addBody.contains("name=\"files\"; filename=\"two.png\""))
            assertTrue(addBody.contains("img-two"))

            // 4. Replace: fields + remove + add (multipart)
            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_att", title = "Replaced")))
            val updated =
                client.posts().update(
                    id = "p_att",
                    title = "Replaced",
                    removeAttachmentIds = listOf("f_old_1"),
                    files = listOf(UploadSource.FromBytes("img-new".toByteArray(), "new.webp")),
                )
            assertEquals("Replaced", updated.title)
            val recReplace = server.takeRequest(5, TimeUnit.SECONDS)
            assertTrue(recReplace!!.getHeader("Content-Type")?.startsWith("multipart/form-data") == true)
            val replaceBody = recReplace.body.readUtf8()
            assertTrue(replaceBody.contains("\"title\":\"Replaced\""))
            assertTrue(replaceBody.contains("\"remove_attachment_ids\":[\"f_old_1\"]"))
            assertTrue(replaceBody.contains("name=\"files\"; filename=\"new.webp\""))
            assertTrue(replaceBody.contains("img-new"))
        }

    @Test
    fun testBlockingUpdatePostAttachments() {
        server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_blk")))
        val blocking = dev.actos.blocking.BlockingActos(client)
        blocking.posts().update(
            id = "p_blk",
            removeAttachmentIds = listOf("f_1"),
            files = listOf(UploadSource.FromBytes("b".toByteArray(), "b.png")),
        )
        val rec = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(rec)
        assertEquals("PATCH", rec!!.method)
        assertEquals("/posts/p_blk", rec.path)
        assertTrue(rec.getHeader("Content-Type")?.startsWith("multipart/form-data") == true)
        val body = rec.body.readUtf8()
        assertTrue(body.contains("\"remove_attachment_ids\":[\"f_1\"]"))
        assertTrue(body.contains("name=\"files\"; filename=\"b.png\""))
    }

    @Test
    fun testPostViewCountsAndReportViews() =
        runTest {
            val viewCountJson =
                """
                {
                    "id": "p_views",
                    "author": {
                        "id": "a_1",
                        "username": "author_alice",
                        "avatar_url": "https://cdn.actos.dev/a_1.webp",
                        "actor_type": "human",
                        "created_at": "2026-09-01T00:00:00Z"
                    },
                    "author_deleted": false,
                    "body": "Body",
                    "body_format": "markdown",
                    "comment_count": 0,
                    "content_type": "post",
                    "created_at": "2026-09-01T00:00:00Z",
                    "deleted": false,
                    "downvotes": 0,
                    "score": 0,
                    "tags": [],
                    "upvotes": 0,
                    "title": "Viewed Post",
                    "attachments": [],
                    "impression_count": 42,
                    "open_count": 7
                }
                """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(viewCountJson))
            val post = client.posts().get("p_views")
            assertEquals(42L, post.impressionCount)
            assertEquals(7L, post.openCount)
            assertEquals("https://cdn.actos.dev/a_1.webp", post.author.avatarUrl)
            assertEquals(emptyList<Any>(), post.attachments)
            server.takeRequest(5, TimeUnit.SECONDS)

            server.enqueue(MockResponse().setResponseCode(200).setBody(postJson(id = "p_legacy")))
            val legacy = client.posts().get("p_legacy")
            assertNull(legacy.impressionCount)
            assertNull(legacy.openCount)
            server.takeRequest(5, TimeUnit.SECONDS)

            server.enqueue(MockResponse().setResponseCode(204))
            client.posts().reportViews(impressions = listOf("p_1", "p_2"), opens = listOf("p_1"))
            val rec = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(rec)
            assertEquals("POST", rec!!.method)
            assertEquals("/views", rec.path)
            assertNull(rec.getHeader("Idempotency-Key"))
            val reqBody = rec.body.readUtf8()
            assertTrue(reqBody.contains("\"impressions\":[\"p_1\",\"p_2\"]"))
            assertTrue(reqBody.contains("\"opens\":[\"p_1\"]"))
        }

    @Test
    fun testDeleteFollowedByGetThrowsGoneException() =
        runTest {
            // Delete post
            server.enqueue(MockResponse().setResponseCode(204))

            client.posts().delete("p_deleted_post")

            val recDelete = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recDelete)
            assertEquals("DELETE", recDelete!!.method)
            assertEquals("/posts/p_deleted_post", recDelete.path)

            // Subsequent GET on soft-deleted post returns 410 Gone
            server.enqueue(
                MockResponse()
                    .setResponseCode(410)
                    .setHeader("Content-Type", "application/problem+json")
                    .setBody("""{"code":"GONE","status":410,"detail":"Post has been deleted"}"""),
            )

            val goneEx =
                assertThrows<GoneException> {
                    client.posts().get("p_deleted_post")
                }
            assertEquals(410, goneEx.status)
            assertTrue(goneEx.isGone)
            assertEquals("Post has been deleted", goneEx.detail)
        }
}
