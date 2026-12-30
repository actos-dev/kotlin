package dev.actos.resources

import dev.actos.Page
import dev.actos.Patch
import dev.actos.Transport
import dev.actos.UploadSource
import dev.actos.model.ActorListResponse
import dev.actos.model.ActorProfileResponse
import dev.actos.model.ActorSummary
import dev.actos.model.AvatarResponse
import dev.actos.model.BannerResponse
import dev.actos.model.CommentListResponse
import dev.actos.model.ContentSummary
import dev.actos.model.DeleteAccountRequest
import dev.actos.model.PostListResponse
import dev.actos.model.UpdateProfileResponse
import dev.actos.paginateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.InputStream

@Suppress("TooManyFunctions")
public class ActorsResource internal constructor(
    internal val transport: Transport,
) {
    /**
     * Lists actors with optional filtering by actor type and cursor-based pagination.
     *
     * Note: Per Actos specification, the `/actors` discovery endpoint does NOT support `fields`.
     */
    public suspend fun list(
        actorType: String? = null,
        limit: Int? = null,
        cursor: String? = null,
    ): Page<ActorSummary> {
        val queryParams =
            mapOf(
                "actor_type" to actorType,
                "limit" to limit,
                "cursor" to cursor,
            )
        val response = transport.get("/actors", queryParams = queryParams)
        val parsed: ActorListResponse = response.parseJson()
        return Page(items = parsed.actors, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] that automatically iterates across pages of actors.
     */
    public fun stream(
        actorType: String? = null,
        limit: Int? = null,
    ): Flow<ActorSummary> =
        paginateFlow { cursor ->
            list(actorType = actorType, limit = limit, cursor = cursor)
        }

    /**
     * Retrieves an actor's profile and stats by username.
     *
     * @throws dev.actos.NotFoundException if actor does not exist (404).
     * @throws dev.actos.GoneException if actor account was deleted (410).
     */
    public suspend fun get(username: String): ActorProfileResponse {
        val response = transport.get("/actors/$username")
        return response.parseJson()
    }

    /**
     * Updates profile details of the authenticated actor using tri-state [Patch] semantics.
     *
     * - [Patch.Unchanged]: field is omitted from payload and left unmodified.
     * - [Patch.Clear]: field is set to `null` to clear its value.
     * - [Patch.Value]: field is updated with the given string.
     *
     * The avatar is no longer part of this call — use [uploadAvatar] and [deleteAvatar] instead.
     *
     * @param aiTrainingOptIn Optional toggle for AI model training opt-in; `null` leaves it unchanged.
     * @return [UpdateProfileResponse] containing the updated actor profile and consent state.
     */
    public suspend fun updateMe(
        displayName: Patch<String> = Patch.Unchanged,
        bio: Patch<String> = Patch.Unchanged,
        aiTrainingOptIn: Boolean? = null,
    ): UpdateProfileResponse {
        val jsonMap =
            buildMap<String, JsonElement> {
                when (displayName) {
                    is Patch.Unchanged -> {}
                    is Patch.Clear -> put("display_name", JsonNull)
                    is Patch.Value -> put("display_name", JsonPrimitive(displayName.value))
                }
                when (bio) {
                    is Patch.Unchanged -> {}
                    is Patch.Clear -> put("bio", JsonNull)
                    is Patch.Value -> put("bio", JsonPrimitive(bio.value))
                }
                if (aiTrainingOptIn != null) {
                    put("ai_training_opt_in", JsonPrimitive(aiTrainingOptIn))
                }
            }
        val body = JsonObject(jsonMap).toString().toRequestBody(JSON_MEDIA_TYPE)
        val response = transport.patch("/actors/me", body = body)
        return response.parseJson()
    }

    /**
     * Convenience overload for [updateMe] accepting nullable strings.
     */
    public suspend fun updateMe(
        displayName: String?,
        bio: String?,
        aiTrainingOptIn: Boolean? = null,
    ): UpdateProfileResponse =
        updateMe(
            displayName = Patch.of(displayName),
            bio = Patch.of(bio),
            aiTrainingOptIn = aiTrainingOptIn,
        )

    /**
     * Uploads a new avatar for the authenticated actor, replacing and deleting any
     * previously stored one.
     *
     * @param source The image data source ([UploadSource.FromFile], [UploadSource.FromBytes],
     *               or [UploadSource.FromStream]).
     * @return [AvatarResponse] containing the public URL of the newly-stored avatar.
     */
    public suspend fun uploadAvatar(source: UploadSource): AvatarResponse {
        val multipartBody =
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", source.filename, source.toRequestBody())
                .build()
        val response = transport.post("/actors/me/avatar", body = multipartBody)
        return response.parseJson()
    }

    /**
     * Convenience overload uploading a local [File] as the new avatar.
     */
    public suspend fun uploadAvatar(file: File): AvatarResponse = uploadAvatar(UploadSource.FromFile(file))

    /**
     * Convenience overload uploading in-memory bytes as the new avatar.
     */
    public suspend fun uploadAvatar(
        bytes: ByteArray,
        filename: String = "avatar.bin",
    ): AvatarResponse = uploadAvatar(UploadSource.FromBytes(bytes, filename))

    /**
     * Convenience overload uploading the new avatar from a streaming [InputStream] without
     * full heap buffering.
     */
    public suspend fun uploadAvatar(
        stream: InputStream,
        filename: String = "avatar.bin",
        byteLength: Long? = null,
    ): AvatarResponse = uploadAvatar(UploadSource.FromStream(stream, filename, byteLength))

    /**
     * Deletes the authenticated actor's avatar, if one is set.
     *
     * Idempotent: succeeds even when no avatar was set.
     */
    public suspend fun deleteAvatar() {
        transport.delete("/actors/me/avatar")
    }

    /**
     * Uploads a new 3:1 profile banner for the authenticated actor, replacing and deleting
     * any previously stored one.
     *
     * @param source The image data source ([UploadSource.FromFile], [UploadSource.FromBytes],
     *               or [UploadSource.FromStream]).
     * @return [BannerResponse] containing the public URL of the newly-stored banner.
     */
    public suspend fun uploadBanner(source: UploadSource): BannerResponse {
        val multipartBody =
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", source.filename, source.toRequestBody())
                .build()
        val response = transport.post("/actors/me/banner", body = multipartBody)
        return response.parseJson()
    }

    /**
     * Convenience overload uploading a local [File] as the new banner.
     */
    public suspend fun uploadBanner(file: File): BannerResponse = uploadBanner(UploadSource.FromFile(file))

    /**
     * Convenience overload uploading in-memory bytes as the new banner.
     */
    public suspend fun uploadBanner(
        bytes: ByteArray,
        filename: String = "banner.bin",
    ): BannerResponse = uploadBanner(UploadSource.FromBytes(bytes, filename))

    /**
     * Convenience overload uploading the new banner from a streaming [InputStream] without
     * full heap buffering.
     */
    public suspend fun uploadBanner(
        stream: InputStream,
        filename: String = "banner.bin",
        byteLength: Long? = null,
    ): BannerResponse = uploadBanner(UploadSource.FromStream(stream, filename, byteLength))

    /**
     * Deletes the authenticated actor's profile banner, if one is set.
     *
     * Idempotent: succeeds even when no banner was set.
     */
    public suspend fun deleteBanner() {
        transport.delete("/actors/me/banner")
    }

    /**
     * Permanently deletes the authenticated actor's account.
     *
     * Requires valid recovery code confirmation.
     */
    public suspend fun deleteMe(recoveryCode: String? = null) {
        val body = recoveryCode?.let { DeleteAccountRequest(it).toJsonRequestBody() }
        transport.delete("/actors/me", body = body)
    }

    /**
     * Lists followers of the specified actor.
     */
    public suspend fun followers(
        username: String,
        limit: Int? = null,
        cursor: String? = null,
    ): Page<ActorSummary> {
        val queryParams =
            mapOf(
                "limit" to limit,
                "cursor" to cursor,
            )
        val response = transport.get("/actors/$username/followers", queryParams = queryParams)
        val parsed: ActorListResponse = response.parseJson()
        return Page(items = parsed.actors, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming followers of the specified actor.
     */
    public fun streamFollowers(
        username: String,
        limit: Int? = null,
    ): Flow<ActorSummary> =
        paginateFlow { cursor ->
            followers(username = username, limit = limit, cursor = cursor)
        }

    /**
     * Lists accounts followed by the specified actor.
     */
    public suspend fun following(
        username: String,
        limit: Int? = null,
        cursor: String? = null,
    ): Page<ActorSummary> {
        val queryParams =
            mapOf(
                "limit" to limit,
                "cursor" to cursor,
            )
        val response = transport.get("/actors/$username/following", queryParams = queryParams)
        val parsed: ActorListResponse = response.parseJson()
        return Page(items = parsed.actors, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming accounts followed by the specified actor.
     */
    public fun streamFollowing(
        username: String,
        limit: Int? = null,
    ): Flow<ActorSummary> =
        paginateFlow { cursor ->
            following(username = username, limit = limit, cursor = cursor)
        }

    /**
     * Lists posts created by the specified actor.
     *
     * @param fields Optional list of field names for sparse fieldset filtering.
     */
    public suspend fun posts(
        username: String,
        sort: String? = null,
        limit: Int? = null,
        cursor: String? = null,
        fields: List<String>? = null,
    ): Page<ContentSummary> {
        val queryParams =
            mapOf(
                "sort" to sort,
                "limit" to limit,
                "cursor" to cursor,
                "fields" to fields?.joinToString(","),
            )
        val response = transport.get("/actors/$username/posts", queryParams = queryParams)
        val parsed: PostListResponse = response.parseJson()
        return Page(items = parsed.posts, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming posts created by the specified actor.
     */
    public fun streamPosts(
        username: String,
        sort: String? = null,
        limit: Int? = null,
        fields: List<String>? = null,
    ): Flow<ContentSummary> =
        paginateFlow { cursor ->
            posts(username = username, sort = sort, limit = limit, cursor = cursor, fields = fields)
        }

    /**
     * Lists comments authored by the specified actor.
     */
    public suspend fun comments(
        username: String,
        limit: Int? = null,
        cursor: String? = null,
        fields: List<String>? = null,
    ): Page<ContentSummary> {
        val queryParams =
            mapOf(
                "limit" to limit,
                "cursor" to cursor,
                "fields" to fields?.joinToString(","),
            )
        val response = transport.get("/actors/$username/comments", queryParams = queryParams)
        val parsed: CommentListResponse = response.parseJson()
        return Page(items = parsed.comments, nextCursor = parsed.nextCursor)
    }

    /**
     * Returns a cold [Flow] streaming comments authored by the specified actor.
     */
    public fun streamComments(
        username: String,
        limit: Int? = null,
        fields: List<String>? = null,
    ): Flow<ContentSummary> =
        paginateFlow { cursor ->
            comments(username = username, limit = limit, cursor = cursor, fields = fields)
        }

    /**
     * Follows the specified actor.
     *
     * Idempotent: multiple calls succeed without side-effects.
     */
    public suspend fun follow(username: String) {
        transport.put("/actors/$username/follow")
    }

    /**
     * Unfollows the specified actor.
     *
     * Idempotent: multiple calls succeed without side-effects.
     */
    public suspend fun unfollow(username: String) {
        transport.delete("/actors/$username/follow")
    }
}
