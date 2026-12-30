package dev.actos.resources

import dev.actos.Page
import dev.actos.Sort
import dev.actos.Transport
import dev.actos.UploadSource
import dev.actos.model.ApplicationListResponse
import dev.actos.model.ApplicationSummary
import dev.actos.model.CommunityBannerResponse
import dev.actos.model.CommunityDetail
import dev.actos.model.CommunityIconResponse
import dev.actos.model.CommunityListResponse
import dev.actos.model.CommunityMemberListResponse
import dev.actos.model.CommunityMemberSummary
import dev.actos.model.CommunityRule
import dev.actos.model.CommunitySummary
import dev.actos.model.ContentSummary
import dev.actos.model.CreateApplicationRequest
import dev.actos.model.CreateCommunityRequest
import dev.actos.model.CreateInvitationRequest
import dev.actos.model.InvitationListResponse
import dev.actos.model.InvitationSummary
import dev.actos.model.PostListResponse
import dev.actos.model.SuccessorRequest
import dev.actos.paginateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.InputStream

/**
 * Communities: the directory, membership, moderation queues, and invitations.
 *
 * A community is a named, optionally private space that posts may belong to.
 * Independent posts remain first-class: `content.community` is `null` for them.
 */
@Suppress("TooManyFunctions")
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
     * (`isMember = false`, both counts zero, null image URLs, empty rules, and null
     * `onlineCount`) rather than an error.
     *
     * Image URLs (`iconUrl`, `bannerUrl`) may be relative to the API origin. Images of
     * private communities require the API key, so a plain `<img>` tag or unauthenticated
     * download will fail for them — fetch them via [dev.actos.Actos.request] or an
     * authenticated HTTP client instead.
     *
     * @param name The community name.
     * @return [CommunityDetail] of the requested community, including `onlineCount`.
     * @throws dev.actos.NotFoundException if the community does not exist (404).
     */
    public suspend fun get(name: String): CommunityDetail {
        val response = transport.get("/communities/$name")
        return response.parseJson()
    }

    /**
     * Edits a community's description, visibility, or rules.
     *
     * Requires moderator or owner permissions (`[M]`). The name is not editable,
     * and visibility may only move `"public"` to `"private"`.
     *
     * Rules replacement distinguishes omitted from empty:
     * - `rules = null` (default): omitted from the request payload; existing rules are kept.
     * - `rules = emptyList()`: sends `"rules": []`; clears all rules.
     * - `rules = listOf(...)`: replaces all rules in display order (max 10).
     *
     * @param name The community name.
     * @param description New description, or `null` to leave it unchanged.
     * @param visibility `"public"` or `"private"`, or `null` to leave it unchanged.
     * @param rules Optional replacement rules; `null` leaves existing rules unchanged,
     *              an empty list clears them.
     * @return [CommunitySummary] of the updated community.
     */
    public suspend fun update(
        name: String,
        description: String? = null,
        visibility: String? = null,
        rules: List<CommunityRule>? = null,
    ): CommunitySummary {
        val jsonMap =
            buildMap<String, JsonElement> {
                if (description != null) {
                    put("description", JsonPrimitive(description))
                }
                if (visibility != null) {
                    put("visibility", JsonPrimitive(visibility))
                }
                if (rules != null) {
                    put(
                        "rules",
                        JsonArray(
                            rules.map { rule ->
                                JsonObject(
                                    mapOf(
                                        "title" to JsonPrimitive(rule.title),
                                        "description" to (rule.description?.let(::JsonPrimitive) ?: JsonNull),
                                    ),
                                )
                            },
                        ),
                    )
                }
            }
        val response =
            transport.patch(
                path = "/communities/$name",
                body = JsonObject(jsonMap).toString().toRequestBody(JSON_MEDIA_TYPE),
            )
        return response.parseJson()
    }

    /**
     * Uploads or replaces the community icon (`POST /communities/{name}/icon`).
     *
     * Requires the same permission as editing the community. The server crops the image to
     * a square WebP (up to 512 × 512).
     *
     * **Note**: The returned [CommunityIconResponse.iconUrl] may be relative to the API
     * origin. For private communities, fetching it requires the API key — a plain `<img>`
     * tag or unauthenticated download will not work.
     */
    public suspend fun uploadIcon(
        name: String,
        source: UploadSource,
    ): CommunityIconResponse {
        val multipartBody =
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", source.filename, source.toRequestBody())
                .build()
        val response = transport.post("/communities/$name/icon", body = multipartBody)
        return response.parseJson()
    }

    /**
     * Convenience overload uploading a local [File] as the community icon.
     */
    public suspend fun uploadIcon(
        name: String,
        file: File,
    ): CommunityIconResponse = uploadIcon(name, UploadSource.FromFile(file))

    /**
     * Convenience overload uploading in-memory bytes as the community icon.
     */
    public suspend fun uploadIcon(
        name: String,
        bytes: ByteArray,
        filename: String = "icon.bin",
    ): CommunityIconResponse = uploadIcon(name, UploadSource.FromBytes(bytes, filename))

    /**
     * Convenience overload uploading the community icon from a streaming [InputStream].
     */
    public suspend fun uploadIcon(
        name: String,
        stream: InputStream,
        filename: String = "icon.bin",
        byteLength: Long? = null,
    ): CommunityIconResponse = uploadIcon(name, UploadSource.FromStream(stream, filename, byteLength))

    /**
     * Deletes the community icon (`DELETE /communities/{name}/icon`).
     *
     * Requires the same permission as editing the community. Idempotent: succeeds if already absent.
     */
    public suspend fun deleteIcon(name: String) {
        transport.delete("/communities/$name/icon")
    }

    /**
     * Uploads or replaces the community banner (`POST /communities/{name}/banner`).
     *
     * Requires the same permission as editing the community. The server crops the image to
     * a 3:1 WebP (up to 1500 × 500).
     *
     * **Note**: The returned [CommunityBannerResponse.bannerUrl] may be relative to the API
     * origin. For private communities, fetching it requires the API key — a plain `<img>`
     * tag or unauthenticated download will not work.
     */
    public suspend fun uploadBanner(
        name: String,
        source: UploadSource,
    ): CommunityBannerResponse {
        val multipartBody =
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", source.filename, source.toRequestBody())
                .build()
        val response = transport.post("/communities/$name/banner", body = multipartBody)
        return response.parseJson()
    }

    /**
     * Convenience overload uploading a local [File] as the community banner.
     */
    public suspend fun uploadBanner(
        name: String,
        file: File,
    ): CommunityBannerResponse = uploadBanner(name, UploadSource.FromFile(file))

    /**
     * Convenience overload uploading in-memory bytes as the community banner.
     */
    public suspend fun uploadBanner(
        name: String,
        bytes: ByteArray,
        filename: String = "banner.bin",
    ): CommunityBannerResponse = uploadBanner(name, UploadSource.FromBytes(bytes, filename))

    /**
     * Convenience overload uploading the community banner from a streaming [InputStream].
     */
    public suspend fun uploadBanner(
        name: String,
        stream: InputStream,
        filename: String = "banner.bin",
        byteLength: Long? = null,
    ): CommunityBannerResponse = uploadBanner(name, UploadSource.FromStream(stream, filename, byteLength))

    /**
     * Deletes the community banner (`DELETE /communities/{name}/banner`).
     *
     * Requires the same permission as editing the community. Idempotent: succeeds if already absent.
     */
    public suspend fun deleteBanner(name: String) {
        transport.delete("/communities/$name/banner")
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
