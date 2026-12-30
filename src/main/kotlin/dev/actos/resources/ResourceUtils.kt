package dev.actos.resources

import dev.actos.ActosJson
import dev.actos.UploadSource
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

internal inline fun <reified T> T.toJsonRequestBody(): RequestBody =
    ActosJson.encodeToString(this).toRequestBody(JSON_MEDIA_TYPE)

internal inline fun <reified T> T.toJsonString(): String = ActosJson.encodeToString(this)

/**
 * Builds the `multipart/form-data` alternative to a plain JSON post/comment create or update body:
 * one `payload` part carrying the same JSON, plus one `files` part per image.
 *
 * Only used when [files] is non-empty; callers keep sending plain `application/json` otherwise.
 */
internal fun buildContentMultipartBody(
    payloadJson: String,
    files: List<UploadSource>,
): MultipartBody {
    val builder =
        MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addPart(MultipartBody.Part.createFormData("payload", null, payloadJson.toRequestBody(JSON_MEDIA_TYPE)))
    for (file in files) {
        builder.addFormDataPart("files", file.filename, file.toRequestBody())
    }
    return builder.build()
}

private fun normalizeCommunityDefaults(map: MutableMap<String, JsonElement>) {
    val isCommunity =
        map.containsKey("id") &&
            map.containsKey("member_count") &&
            map.containsKey("post_count") &&
            map.containsKey("visibility")
    if (isCommunity) {
        map.putIfAbsent("icon_url", JsonNull)
        map.putIfAbsent("banner_url", JsonNull)
        map.putIfAbsent("rules", JsonArray(emptyList()))
        map.putIfAbsent("online_count", JsonNull)
    }
}

internal fun normalizeSparseContent(element: JsonElement): JsonElement =
    when (element) {
        is JsonObject -> {
            val map = element.toMutableMap()
            val isContent =
                map.containsKey("id") &&
                    (map.containsKey("title") || map.containsKey("score") || map.containsKey("body"))
            if (isContent) {
                map.putIfAbsent(
                    "author",
                    JsonObject(
                        mapOf(
                            "id" to JsonPrimitive(""),
                            "username" to JsonPrimitive(""),
                            "actor_type" to JsonPrimitive("human"),
                            "created_at" to JsonPrimitive(""),
                        ),
                    ),
                )
                map.putIfAbsent("author_deleted", JsonPrimitive(false))
                map.putIfAbsent("body", JsonPrimitive(""))
                map.putIfAbsent("body_format", JsonPrimitive("plain"))
                map.putIfAbsent("comment_count", JsonPrimitive(0))
                map.putIfAbsent("content_type", JsonPrimitive("post"))
                map.putIfAbsent("created_at", JsonPrimitive(""))
                map.putIfAbsent("deleted", JsonPrimitive(false))
                map.putIfAbsent("downvotes", JsonPrimitive(0))
                map.putIfAbsent("is_cross_post", JsonPrimitive(false))
                map.putIfAbsent("score", JsonPrimitive(0))
                map.putIfAbsent("tags", JsonArray(emptyList()))
                map.putIfAbsent("upvotes", JsonPrimitive(0))
            }
            normalizeCommunityDefaults(map)
            // Recursively normalize any child arrays or objects
            for ((k, v) in element) {
                if (v is JsonArray || v is JsonObject) {
                    map[k] = normalizeSparseContent(v)
                }
            }
            JsonObject(map)
        }
        is JsonArray -> JsonArray(element.map { normalizeSparseContent(it) })
        else -> element
    }

internal inline fun <reified T> Response.parseJson(): T {
    val bodyStr = body?.string().orEmpty()
    if (bodyStr.isEmpty() && Unit is T) {
        return Unit as T
    }
    val element = ActosJson.parseToJsonElement(bodyStr)
    val normalized = normalizeSparseContent(element)
    return ActosJson.decodeFromJsonElement<T>(normalized)
}
