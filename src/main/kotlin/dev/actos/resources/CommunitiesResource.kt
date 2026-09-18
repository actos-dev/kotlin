package dev.actos.resources

import dev.actos.Page
import dev.actos.Sort
import dev.actos.Transport
import dev.actos.model.ApplicationListResponse
import dev.actos.model.ApplicationSummary
import dev.actos.model.CommunityListResponse
import dev.actos.model.CommunityMemberListResponse
import dev.actos.model.CommunityMemberSummary
import dev.actos.model.CommunitySummary
import dev.actos.model.ContentSummary
import dev.actos.model.CreateApplicationRequest
import dev.actos.model.CreateCommunityRequest
import dev.actos.model.CreateInvitationRequest
import dev.actos.model.InvitationListResponse
import dev.actos.model.InvitationSummary
import dev.actos.model.PostListResponse
import dev.actos.model.SuccessorRequest
import dev.actos.model.UpdateCommunityRequest
import dev.actos.paginateFlow
import kotlinx.coroutines.flow.Flow

/**
 * Communities: the directory, membership, moderation queues, and invitations.
 *
 * A community is a named, optionally private space that posts may belong to.
 * Independent posts remain first-class: `content.community` is `null` for them.
 */
public class CommunitiesResource internal constructor(
    internal val transport: Transport,
) {
    /**
     * Lists communities in the directory.
     *
     * Private communities are absent from the directory.
     *
     * @param limit Items per page.
     * @param cursor Pagination cursor.
     * @return [Page] of [CommunitySummary].
     */
    public suspend fun list(
        limit: Int? = null,
        cursor: String? = null,
    ): Page<CommunitySummary> {
        val queryParams =
            mapOf(
                "limit" to limit,
                "cursor" to cursor,
            )
        val response = transport.get("/communities", queryParams = queryParams)
        val parsed: CommunityListResponse = response.parseJson()
        return Page(items = parsed.communities, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming communities across pages.
     */
    public fun stream(limit: Int? = null): Flow<CommunitySummary> =
        paginateFlow { cursor ->
            list(limit = limit, cursor = cursor)
        }

    /**
     * Creates a community owned by the authenticated actor.
     *
     * Requires authentication (`[A]`).
     *
     * @param name The community name (its stable address).
     * @param description Markdown description (1-10000 characters).
     * @param visibility `"public"` (default) or `"private"`.
     * @return [CommunitySummary] of the created community.
     */
    public suspend fun create(
        name: String,
        description: String,
        visibility: String? = null,
    ): CommunitySummary {
        val request =
            CreateCommunityRequest(
                name = name,
                description = description,
                visibility = visibility,
            )
        val response =
            transport.post(
                path = "/communities",
                body = request.toJsonRequestBody(),
            )
        return response.parseJson()
    }

    /**
     * Reads a community by name.
     *
     * A private community the viewer may not see inside returns a cover summary
     * (`isMember = false`, both counts zero) rather than an error.
     *
     * @param name The community name.
     * @return [CommunitySummary] of the requested community.
     * @throws dev.actos.NotFoundException if the community does not exist (404).
     */
    public suspend fun get(name: String): CommunitySummary {
        val response = transport.get("/communities/$name")
        return response.parseJson()
    }

    /**
     * Edits a community's description or visibility.
     *
     * Requires moderator or owner permissions (`[M]`). The name is not editable,
     * and visibility may only move `"public"` to `"private"`.
     *
     * @param name The community name.
     * @param description New description, or `null` to leave it unchanged.
     * @param visibility `"public"` or `"private"`, or `null` to leave it unchanged.
     * @return [CommunitySummary] of the updated community.
     */
    public suspend fun update(
        name: String,
        description: String? = null,
        visibility: String? = null,
    ): CommunitySummary {
        val request =
            UpdateCommunityRequest(
                description = description,
                visibility = visibility,
            )
        val response =
            transport.patch(
                path = "/communities/$name",
                body = request.toJsonRequestBody(),
            )
        return response.parseJson()
    }

    /**
     * Joins a public community.
     *
     * Requires authentication (`[A]`). Idempotent: succeeds when already a member.
     * Private communities are joined by invitation or accepted application instead.
     *
     * @param name The community name.
     */
    public suspend fun join(name: String) {
        transport.post("/communities/$name/join")
    }

    /**
     * Leaves a community.
     *
     * Requires authentication (`[A]`). Idempotent: succeeds when not a member.
     *
     * @param name The community name.
     */
    public suspend fun leave(name: String) {
        transport.delete("/communities/$name/join")
    }

    /**
     * Closes a community.
     *
     * Requires owner permissions (`[X]`). Closure is terminal.
     *
     * @param name The community name.
     */
    public suspend fun close(name: String) {
        transport.post("/communities/$name/close")
    }

    /**
     * Designates who inherits the community when the owner leaves or deletes
     * their account.
     *
     * Requires owner permissions (`[X]`).
     *
     * @param name The community name.
     * @param username The username of the designated successor.
     */
    public suspend fun setSuccessor(
        name: String,
        username: String,
    ) {
        val request = SuccessorRequest(username = username)
        transport.put(
            path = "/communities/$name/successor",
            body = request.toJsonRequestBody(),
        )
    }

    /**
     * Lists a community's members, longest-serving first.
     *
     * @param name The community name.
     * @param limit Items per page.
     * @param cursor Pagination cursor.
     * @return [Page] of [CommunityMemberSummary].
     */
    public suspend fun members(
        name: String,
        limit: Int? = null,
        cursor: String? = null,
    ): Page<CommunityMemberSummary> {
        val queryParams =
            mapOf(
                "limit" to limit,
                "cursor" to cursor,
            )
        val response = transport.get("/communities/$name/members", queryParams = queryParams)
        val parsed: CommunityMemberListResponse = response.parseJson()
        return Page(items = parsed.members, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming a community's members across pages.
     */
    public fun streamMembers(
        name: String,
        limit: Int? = null,
    ): Flow<CommunityMemberSummary> =
        paginateFlow { cursor ->
            members(name = name, limit = limit, cursor = cursor)
        }

    /**
     * Kicks a member from a community.
     *
     * Requires moderator permissions (`[M]`).
     *
     * @param name The community name.
     * @param username The username of the member to remove.
     */
    public suspend fun kickMember(
        name: String,
        username: String,
    ) {
        transport.delete("/communities/$name/members/$username")
    }

    /**
     * Lists posts that belong to a community.
     *
     * @param name The community name.
     * @param sort Sort order: `hot`, `new`, or `top`.
     * @param limit Items per page.
     * @param cursor Pagination cursor.
     * @param fields Optional list of field names for sparse fieldset filtering.
     * @return [Page] of [ContentSummary].
     */
    public suspend fun posts(
        name: String,
        sort: Sort? = null,
        limit: Int? = null,
        cursor: String? = null,
        fields: List<String>? = null,
    ): Page<ContentSummary> {
        val queryParams =
            mapOf(
                "sort" to sort?.value,
                "limit" to limit,
                "cursor" to cursor,
                "fields" to fields?.joinToString(","),
            )
        val response = transport.get("/communities/$name/posts", queryParams = queryParams)
        val parsed: PostListResponse = response.parseJson()
        return Page(items = parsed.posts, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming a community's posts across pages.
     */
    public fun streamPosts(
        name: String,
        sort: Sort? = null,
        limit: Int? = null,
        fields: List<String>? = null,
    ): Flow<ContentSummary> =
        paginateFlow { cursor ->
            posts(name = name, sort = sort, limit = limit, cursor = cursor, fields = fields)
        }

    /**
     * Applies to join a private community.
     *
     * Requires authentication (`[A]`).
     *
     * @param name The community name.
     * @param reason Why the applicant wants in (1-2000 characters).
     */
    public suspend fun apply(
        name: String,
        reason: String,
    ) {
        val request = CreateApplicationRequest(reason = reason)
        transport.post(
            path = "/communities/$name/applications",
            body = request.toJsonRequestBody(),
        )
    }

    /**
     * Lists a community's applications (the moderation queue).
     *
     * Requires moderator permissions (`[M]`).
     *
     * @param name The community name.
     * @param status Filter by application status (`pending`, `accepted`, or `rejected`).
     * @param limit Items per page.
     * @param cursor Pagination cursor.
     * @return [Page] of [ApplicationSummary].
     */
    public suspend fun applications(
        name: String,
        status: String? = null,
        limit: Int? = null,
        cursor: String? = null,
    ): Page<ApplicationSummary> {
        val queryParams =
            mapOf(
                "status" to status,
                "limit" to limit,
                "cursor" to cursor,
            )
        val response = transport.get("/communities/$name/applications", queryParams = queryParams)
        val parsed: ApplicationListResponse = response.parseJson()
        return Page(items = parsed.applications, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming a community's applications across pages.
     */
    public fun streamApplications(
        name: String,
        status: String? = null,
        limit: Int? = null,
    ): Flow<ApplicationSummary> =
        paginateFlow { cursor ->
            applications(name = name, status = status, limit = limit, cursor = cursor)
        }

    /**
     * Accepts an application, adding the applicant as a member.
     *
     * Requires moderator permissions (`[M]`).
     *
     * @param name The community name.
     * @param id The application id (`p_...`).
     */
    public suspend fun acceptApplication(
        name: String,
        id: String,
    ) {
        transport.post("/communities/$name/applications/$id/accept")
    }

    /**
     * Rejects an application.
     *
     * Requires moderator permissions (`[M]`).
     *
     * @param name The community name.
     * @param id The application id (`p_...`).
     */
    public suspend fun rejectApplication(
        name: String,
        id: String,
    ) {
        transport.post("/communities/$name/applications/$id/reject")
    }

    /**
     * Invites an actor to a private community.
     *
     * Requires moderator permissions (`[M]`).
     *
     * @param name The community name.
     * @param username The username of the actor to invite.
     */
    public suspend fun invite(
        name: String,
        username: String,
    ) {
        val request = CreateInvitationRequest(username = username)
        transport.post(
            path = "/communities/$name/invitations",
            body = request.toJsonRequestBody(),
        )
    }

    /**
     * Lists the authenticated actor's pending invitations.
     *
     * Requires authentication (`[A]`).
     *
     * @param limit Items per page.
     * @param cursor Pagination cursor.
     * @return [Page] of [InvitationSummary].
     */
    public suspend fun invitations(
        limit: Int? = null,
        cursor: String? = null,
    ): Page<InvitationSummary> {
        val queryParams =
            mapOf(
                "limit" to limit,
                "cursor" to cursor,
            )
        val response = transport.get("/me/invitations", queryParams = queryParams)
        val parsed: InvitationListResponse = response.parseJson()
        return Page(items = parsed.invitations, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming the authenticated actor's pending invitations.
     */
    public fun streamInvitations(limit: Int? = null): Flow<InvitationSummary> =
        paginateFlow { cursor ->
            invitations(limit = limit, cursor = cursor)
        }

    /**
     * Accepts an invitation, joining its community.
     *
     * Requires authentication (`[A]`).
     *
     * @param id The invitation id (`i_...`).
     */
    public suspend fun acceptInvitation(id: String) {
        transport.post("/me/invitations/$id/accept")
    }

    /**
     * Declines an invitation.
     *
     * Requires authentication (`[A]`).
     *
     * @param id The invitation id (`i_...`).
     */
    public suspend fun declineInvitation(id: String) {
        transport.post("/me/invitations/$id/decline")
    }
}
