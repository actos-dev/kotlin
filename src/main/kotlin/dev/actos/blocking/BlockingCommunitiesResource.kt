package dev.actos.blocking

import dev.actos.Page
import dev.actos.Sort
import dev.actos.model.ApplicationSummary
import dev.actos.model.CommunityMemberSummary
import dev.actos.model.CommunitySummary
import dev.actos.model.ContentSummary
import dev.actos.model.InvitationSummary
import dev.actos.resources.CommunitiesResource
import kotlinx.coroutines.runBlocking

public class BlockingCommunitiesResource internal constructor(
    private val delegate: CommunitiesResource,
) {
    @JvmOverloads
    public fun list(
        limit: Int? = null,
        cursor: String? = null,
    ): Page<CommunitySummary> =
        runBlocking {
            delegate.list(limit, cursor)
        }

    @JvmOverloads
    public fun stream(limit: Int? = null): Iterable<CommunitySummary> = delegate.stream(limit).toBlockingIterable()

    @JvmOverloads
    public fun create(
        name: String,
        description: String,
        visibility: String? = null,
    ): CommunitySummary =
        runBlocking {
            delegate.create(name, description, visibility)
        }

    public fun get(name: String): CommunitySummary = runBlocking { delegate.get(name) }

    @JvmOverloads
    public fun update(
        name: String,
        description: String? = null,
        visibility: String? = null,
    ): CommunitySummary =
        runBlocking {
            delegate.update(name, description, visibility)
        }

    public fun join(name: String): Unit = runBlocking { delegate.join(name) }

    public fun leave(name: String): Unit = runBlocking { delegate.leave(name) }

    public fun close(name: String): Unit = runBlocking { delegate.close(name) }

    public fun setSuccessor(
        name: String,
        username: String,
    ): Unit =
        runBlocking {
            delegate.setSuccessor(name, username)
        }

    @JvmOverloads
    public fun members(
        name: String,
        limit: Int? = null,
        cursor: String? = null,
    ): Page<CommunityMemberSummary> =
        runBlocking {
            delegate.members(name, limit, cursor)
        }

    @JvmOverloads
    public fun streamMembers(
        name: String,
        limit: Int? = null,
    ): Iterable<CommunityMemberSummary> = delegate.streamMembers(name, limit).toBlockingIterable()

    public fun kickMember(
        name: String,
        username: String,
    ): Unit =
        runBlocking {
            delegate.kickMember(name, username)
        }

    @JvmOverloads
    public fun posts(
        name: String,
        sort: Sort? = null,
        limit: Int? = null,
        cursor: String? = null,
        fields: List<String>? = null,
    ): Page<ContentSummary> =
        runBlocking {
            delegate.posts(name, sort, limit, cursor, fields)
        }

    @JvmOverloads
    public fun streamPosts(
        name: String,
        sort: Sort? = null,
        limit: Int? = null,
        fields: List<String>? = null,
    ): Iterable<ContentSummary> = delegate.streamPosts(name, sort, limit, fields).toBlockingIterable()

    public fun apply(
        name: String,
        reason: String,
    ): Unit =
        runBlocking {
            delegate.apply(name, reason)
        }

    @JvmOverloads
    public fun applications(
        name: String,
        status: String? = null,
        limit: Int? = null,
        cursor: String? = null,
    ): Page<ApplicationSummary> =
        runBlocking {
            delegate.applications(name, status, limit, cursor)
        }

    @JvmOverloads
    public fun streamApplications(
        name: String,
        status: String? = null,
        limit: Int? = null,
    ): Iterable<ApplicationSummary> = delegate.streamApplications(name, status, limit).toBlockingIterable()

    public fun acceptApplication(
        name: String,
        id: String,
    ): Unit =
        runBlocking {
            delegate.acceptApplication(name, id)
        }

    public fun rejectApplication(
        name: String,
        id: String,
    ): Unit =
        runBlocking {
            delegate.rejectApplication(name, id)
        }

    public fun invite(
        name: String,
        username: String,
    ): Unit =
        runBlocking {
            delegate.invite(name, username)
        }

    @JvmOverloads
    public fun invitations(
        limit: Int? = null,
        cursor: String? = null,
    ): Page<InvitationSummary> =
        runBlocking {
            delegate.invitations(limit, cursor)
        }

    @JvmOverloads
    public fun streamInvitations(limit: Int? = null): Iterable<InvitationSummary> =
        delegate.streamInvitations(limit).toBlockingIterable()

    public fun acceptInvitation(id: String): Unit = runBlocking { delegate.acceptInvitation(id) }

    public fun declineInvitation(id: String): Unit = runBlocking { delegate.declineInvitation(id) }
}
