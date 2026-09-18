package dev.actos.resources

import dev.actos.Actos
import dev.actos.Sort
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class CommunitiesTest {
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

    private val actorJson: String =
        """
        {
            "id": "a_1",
            "username": "owner",
            "actor_type": "human",
            "created_at": "2026-09-01T00:00:00Z"
        }
        """.trimIndent()

    private fun communityJson(
        name: String = "rust",
        isMember: Boolean = true,
    ): String =
        """
        {
            "id": "m_1",
            "name": "$name",
            "description": "A community for Rust",
            "visibility": "public",
            "owner": $actorJson,
            "member_count": 3,
            "post_count": 2,
            "is_member": $isMember,
            "created_at": "2026-09-01T00:00:00Z",
            "updated_at": "2026-09-02T00:00:00Z"
        }
        """.trimIndent()

    private fun postJson(id: String = "c_1"): String =
        """
        {
            "id": "$id",
            "author": $actorJson,
            "author_deleted": false,
            "body": "Hello community",
            "body_format": "markdown",
            "comment_count": 0,
            "content_type": "post",
            "created_at": "2026-09-01T00:00:00Z",
            "deleted": false,
            "downvotes": 0,
            "score": 0,
            "tags": [],
            "upvotes": 0,
            "title": "Community post",
            "is_cross_post": false,
            "community": {"id": "m_1", "name": "rust"}
        }
        """.trimIndent()

    private fun applicationJson(
        id: String = "p_1",
        status: String = "pending",
    ): String =
        """
        {
            "id": "$id",
            "community": {"id": "m_1", "name": "rust"},
            "applicant": $actorJson,
            "reason": "I want to join",
            "status": "$status",
            "created_at": "2026-09-01T00:00:00Z",
            "resolved_at": null
        }
        """.trimIndent()

    private fun invitationJson(id: String = "i_1"): String =
        """
        {
            "id": "$id",
            "community": {"id": "m_1", "name": "rust"},
            "invited_by": $actorJson,
            "created_at": "2026-09-01T00:00:00Z"
        }
        """.trimIndent()

    @Test
    fun testListAndStreamCommunities() =
        runTest {
            val listJson =
                """
                {
                    "communities": [${communityJson()}, ${communityJson(name = "kotlin", isMember = false)}],
                    "next_cursor": "cur_2"
                }
                """.trimIndent()

            server.enqueue(MockResponse().setResponseCode(200).setBody(listJson))
            val page = client.communities().list(limit = 10)
            assertEquals(2, page.items.size)
            assertEquals("rust", page.items[0].name)
            assertEquals("cur_2", page.nextCursor)

            val recList = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recList)
            assertEquals("GET", recList!!.method)
            assertEquals("/communities?limit=10", recList.path)

            val finalPageJson =
                """
                {
                    "communities": [${communityJson()}],
                    "next_cursor": null
                }
                """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(finalPageJson))
            val streamed = client.communities().stream().toList()
            assertEquals(1, streamed.size)
            assertEquals("rust", streamed[0].name)
        }

    @Test
    fun testCreateGetAndUpdateCommunity() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201).setBody(communityJson(name = "rust")))
            val created =
                client.communities().create(
                    name = "rust",
                    description = "A community for Rust",
                    visibility = "public",
                )
            assertEquals("rust", created.name)

            val recCreate = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recCreate)
            assertEquals("POST", recCreate!!.method)
            assertEquals("/communities", recCreate.path)
            val createBody = recCreate.body.readUtf8()
            assertTrue(createBody.contains("\"name\":\"rust\""))
            assertTrue(createBody.contains("\"description\":\"A community for Rust\""))
            assertTrue(createBody.contains("\"visibility\":\"public\""))

            server.enqueue(MockResponse().setResponseCode(200).setBody(communityJson(name = "rust")))
            val fetched = client.communities().get("rust")
            assertEquals("m_1", fetched.id)
            val recGet = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/communities/rust", recGet!!.path)

            server.enqueue(MockResponse().setResponseCode(200).setBody(communityJson(name = "rust")))
            client.communities().update("rust", description = "Updated", visibility = "private")
            val recUpdate = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(recUpdate)
            assertEquals("PATCH", recUpdate!!.method)
            assertEquals("/communities/rust", recUpdate.path)
            val updateBody = recUpdate.body.readUtf8()
            assertTrue(updateBody.contains("\"description\":\"Updated\""))
            assertTrue(updateBody.contains("\"visibility\":\"private\""))
        }

    @Test
    fun testMembershipLifecycle() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().join("rust")
            val recJoin = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("POST", recJoin!!.method)
            assertEquals("/communities/rust/join", recJoin.path)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().leave("rust")
            val recLeave = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("DELETE", recLeave!!.method)
            assertEquals("/communities/rust/join", recLeave.path)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().close("rust")
            val recClose = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("POST", recClose!!.method)
            assertEquals("/communities/rust/close", recClose.path)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().setSuccessor("rust", "heir")
            val recSuccessor = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("PUT", recSuccessor!!.method)
            assertEquals("/communities/rust/successor", recSuccessor.path)
            assertTrue(recSuccessor.body.readUtf8().contains("\"username\":\"heir\""))
        }

    @Test
    fun testMembersAndKick() =
        runTest {
            val membersJson =
                """
                {
                    "members": [
                        {"actor": $actorJson, "joined_at": "2026-09-01T00:00:00Z"}
                    ],
                    "next_cursor": null
                }
                """.trimIndent()

            server.enqueue(MockResponse().setResponseCode(200).setBody(membersJson))
            val page = client.communities().members("rust", limit = 5)
            assertEquals(1, page.items.size)
            assertEquals("owner", page.items[0].actor.username)

            val recList = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("GET", recList!!.method)
            assertEquals("/communities/rust/members?limit=5", recList.path)

            server.enqueue(MockResponse().setResponseCode(200).setBody(membersJson))
            val streamed = client.communities().streamMembers("rust").toList()
            assertEquals(1, streamed.size)
            server.takeRequest(5, TimeUnit.SECONDS)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().kickMember("rust", "spammer")
            val recKick = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("DELETE", recKick!!.method)
            assertEquals("/communities/rust/members/spammer", recKick.path)
        }

    @Test
    fun testCommunityPostsAndStream() =
        runTest {
            val listJson =
                """
                {
                    "posts": [${postJson()}],
                    "next_cursor": null
                }
                """.trimIndent()

            server.enqueue(MockResponse().setResponseCode(200).setBody(listJson))
            val page =
                client.communities().posts(
                    name = "rust",
                    sort = Sort.NEW,
                    limit = 20,
                    fields = listOf("id", "title"),
                )
            assertEquals(1, page.items.size)
            assertEquals("c_1", page.items[0].id)
            assertEquals("rust", page.items[0].community?.name)

            val rec = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull(rec)
            assertEquals("GET", rec!!.method)
            val path = rec.path.orEmpty()
            assertTrue(path.startsWith("/communities/rust/posts?"))
            assertTrue(path.contains("sort=new"))
            assertTrue(path.contains("limit=20"))
            assertTrue(path.contains("fields=id%2Ctitle") || path.contains("fields=id,title"))

            server.enqueue(MockResponse().setResponseCode(200).setBody(listJson))
            val streamed = client.communities().streamPosts("rust", sort = Sort.NEW).toList()
            assertEquals(1, streamed.size)
        }

    @Test
    fun testApplicationsQueueAndResolution() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201))
            client.communities().apply("rust", reason = "I want to join")
            val recApply = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("POST", recApply!!.method)
            assertEquals("/communities/rust/applications", recApply.path)
            assertTrue(recApply.body.readUtf8().contains("\"reason\":\"I want to join\""))

            val listJson =
                """
                {
                    "applications": [${applicationJson()}],
                    "next_cursor": null
                }
                """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(listJson))
            val page = client.communities().applications("rust", status = "pending")
            assertEquals(1, page.items.size)
            assertEquals("pending", page.items[0].status)

            val recList = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/communities/rust/applications?status=pending", recList!!.path)

            server.enqueue(MockResponse().setResponseCode(200).setBody(listJson))
            val streamed = client.communities().streamApplications("rust").toList()
            assertEquals(1, streamed.size)
            server.takeRequest(5, TimeUnit.SECONDS)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().acceptApplication("rust", "p_1")
            val recAccept = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("POST", recAccept!!.method)
            assertEquals("/communities/rust/applications/p_1/accept", recAccept.path)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().rejectApplication("rust", "p_2")
            val recReject = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/communities/rust/applications/p_2/reject", recReject!!.path)
        }

    @Test
    fun testInvitations() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(201))
            client.communities().invite("rust", username = "invitee")
            val recInvite = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("POST", recInvite!!.method)
            assertEquals("/communities/rust/invitations", recInvite.path)
            assertTrue(recInvite.body.readUtf8().contains("\"username\":\"invitee\""))

            val listJson =
                """
                {
                    "invitations": [${invitationJson()}],
                    "next_cursor": null
                }
                """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(listJson))
            val page = client.communities().invitations()
            assertEquals(1, page.items.size)
            assertEquals("i_1", page.items[0].id)
            assertEquals("rust", page.items[0].community.name)

            val recList = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/me/invitations", recList!!.path)

            server.enqueue(MockResponse().setResponseCode(200).setBody(listJson))
            val streamed = client.communities().streamInvitations().toList()
            assertEquals(1, streamed.size)
            server.takeRequest(5, TimeUnit.SECONDS)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().acceptInvitation("i_1")
            val recAccept = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/me/invitations/i_1/accept", recAccept!!.path)

            server.enqueue(MockResponse().setResponseCode(204))
            client.communities().declineInvitation("i_2")
            val recDecline = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/me/invitations/i_2/decline", recDecline!!.path)
        }
}
