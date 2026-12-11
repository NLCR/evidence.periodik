package cz.incad.nkp.inprove.permonikidentitygateway.realtime

import cz.incad.nkp.inprove.permonikidentitygateway.gateway.GatewayProperties
import cz.incad.nkp.inprove.permonikidentitygateway.identity.IdentityPrincipal
import cz.incad.nkp.inprove.permonikidentitygateway.identity.Permission
import cz.incad.nkp.inprove.permonikidentitygateway.security.JwtService
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.springframework.context.annotation.Lazy
import org.springframework.context.event.EventListener
import org.springframework.dao.DataAccessException
import org.springframework.data.redis.connection.RedisHashCommands.HashFieldSetOption.UPSERT
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.types.Expiration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.messaging.Message
import org.springframework.messaging.handler.annotation.DestinationVariable
import org.springframework.messaging.handler.annotation.Header
import org.springframework.messaging.handler.annotation.MessageMapping
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.SimpMessageType.MESSAGE
import org.springframework.messaging.simp.SimpMessageType.SUBSCRIBE
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.security.access.AccessDeniedException
import org.springframework.session.SessionRepository
import org.springframework.stereotype.Controller
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import org.springframework.web.socket.messaging.SessionDisconnectEvent
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor.HTTP_SESSION_ID_ATTR_NAME
import tools.jackson.databind.ObjectMapper

internal val PRESENCE_TOPIC = Regex("/topic/volumes/([a-zA-Z0-9_-]{1,128})/presence")
private val PRESENCE_COMMAND = Regex("/app/volumes/([a-zA-Z0-9_-]{1,128})/presence")
private const val LEASE_SECONDS = 45L

enum class PresenceMode {
    VIEWING,
    EDITING,
}

data class VolumeParticipant(val userId: UUID, val name: String, val mode: PresenceMode)

data class VolumePresenceUpdate(
    val mode: PresenceMode,
    val subscriptionId: String,
    val sequence: Long,
)

@Controller
class VolumePresence(
    gateway: GatewayProperties,
    private val jwt: JwtService,
    redis: StringRedisTemplate,
    private val mapper: ObjectMapper,
    private val sessions: SessionRepository<*>,
    @Lazy private val messages: SimpMessagingTemplate,
) {
    private val core =
        RestClient.builder()
            .baseUrl(gateway.coreUrl)
            .requestFactory(
                SimpleClientHttpRequestFactory().apply {
                    setConnectTimeout(2_000)
                    setReadTimeout(3_000)
                }
            )
            .build()
    private val leases = redis.opsForHash<String, String>()
    private val subscriptions = ConcurrentHashMap<String, Subscription>()
    private val published = mutableMapOf<String, List<VolumeParticipant>>()

    fun subscribe(message: Message<*>, identity: Any?): Boolean {
        val headers = SimpMessageHeaderAccessor.wrap(message)
        val volumeId = volumeId(PRESENCE_TOPIC, headers) ?: return false
        val user = identity as? IdentityPrincipal ?: return false
        val sessionId = headers.sessionId ?: return false
        val subscriptionId = headers.subscriptionId ?: return false
        val httpSession =
            headers.sessionAttributes?.get(HTTP_SESSION_ID_ATTR_NAME) as? String ?: return false
        if (
            !user.active ||
                subscriptionId.length !in 1..128 ||
                sessions.findById(httpSession) == null ||
                subscriptions.containsKey(sessionId)
        ) {
            return false
        }

        val ownerId =
            try {
                core
                    .get()
                    .uri("/api/volume/{id}/owner-id", volumeId)
                    .headers { it.setBearerAuth(jwt.create(user, "permonik-core")) }
                    .retrieve()
                    .body<String>()
            } catch (_: RestClientException) {
                return false
            } ?: return false
        val subscription =
            Subscription(
                id = subscriptionId,
                httpSession = httpSession,
                volumeId = volumeId,
                participant =
                    VolumeParticipant(
                        user.id,
                        "${user.firstName} ${user.lastName}".trim(),
                        PresenceMode.VIEWING,
                    ),
                canEdit =
                    Permission.VOLUME_WRITE.name in user.authorityNames && ownerId in user.owners,
            )
        return subscriptions.putIfAbsent(sessionId, subscription) == null
    }

    fun canRenew(message: Message<*>): Boolean {
        val headers = SimpMessageHeaderAccessor.wrap(message)
        val subscription = headers.sessionId?.let(subscriptions::get) ?: return false
        return headers.messageType == MESSAGE &&
            subscription.volumeId == volumeId(PRESENCE_COMMAND, headers) &&
            sessions.findById(subscription.httpSession) != null
    }

    fun canReceive(sessionId: String?): Boolean =
        try {
            sessionId?.let(subscriptions::get)?.let { sessions.findById(it.httpSession) != null } ==
                true
        } catch (_: DataAccessException) {
            false
        }

    @Synchronized
    fun sendInitialSnapshot(message: Message<*>) {
        val headers = SimpMessageHeaderAccessor.wrap(message)
        if (headers.messageType != SUBSCRIBE) {
            return
        }
        val subscription = headers.sessionId?.let(subscriptions::get) ?: return
        if (
            headers.subscriptionId == subscription.id &&
                volumeId(PRESENCE_TOPIC, headers) == subscription.volumeId
        ) {
            // The broker must finish registering the subscription before it can receive a snapshot.
            publish(subscription.volumeId, force = true)
        }
    }

    @Synchronized
    @MessageMapping("/volumes/{volumeId}/presence")
    fun renew(
        @DestinationVariable volumeId: String,
        @Header("simpSessionId") sessionId: String,
        update: VolumePresenceUpdate,
    ) {
        val subscription = subscriptions[sessionId] ?: return
        if (
            update.subscriptionId != subscription.id || update.sequence <= subscription.lastSequence
        ) {
            return
        }
        if (
            volumeId != subscription.volumeId ||
                (update.mode == PresenceMode.EDITING && !subscription.canEdit)
        ) {
            throw AccessDeniedException("Volume presence mode is not permitted")
        }
        val participant = subscription.participant.copy(mode = update.mode)
        leases.putAndExpire(
            key(volumeId),
            mapOf(sessionId to mapper.writeValueAsString(participant)),
            UPSERT,
            Expiration.seconds(LEASE_SECONDS),
        )
        subscription.lastSequence = update.sequence
        publish(volumeId)
    }

    @Synchronized
    fun unsubscribe(message: Message<*>) {
        val headers = SimpMessageHeaderAccessor.wrap(message)
        val sessionId = headers.sessionId ?: return
        if (subscriptions[sessionId]?.id == headers.subscriptionId) {
            remove(sessionId)
        }
    }

    @Synchronized
    @EventListener
    fun disconnect(event: SessionDisconnectEvent) = remove(event.sessionId)

    @Synchronized
    @Scheduled(fixedDelay = 5_000)
    fun expire() {
        val abandonedBefore = Instant.now().minusSeconds(LEASE_SECONDS)
        subscriptions.forEach { (id, subscription) ->
            if (
                (subscription.lastSequence == 0L &&
                    subscription.createdAt.isBefore(abandonedBefore)) ||
                    sessions.findById(subscription.httpSession) == null
            ) {
                remove(id)
            }
        }
        subscriptions.values.map { it.volumeId }.distinct().forEach { publish(it) }
    }

    private fun remove(sessionId: String) {
        val subscription = subscriptions.remove(sessionId) ?: return
        val volumeId = subscription.volumeId
        leases.delete(key(volumeId), sessionId)
        if (subscriptions.values.any { it.volumeId == volumeId }) {
            publish(volumeId)
        } else {
            published.remove(volumeId)
        }
    }

    private fun publish(volumeId: String, force: Boolean = false) {
        val participants =
            aggregateParticipants(
                leases.values(key(volumeId)).map {
                    mapper.readValue(it, VolumeParticipant::class.java)
                }
            )
        if (published[volumeId] != participants || force) {
            messages.convertAndSend("/topic/volumes/$volumeId/presence", participants)
            published[volumeId] = participants
        }
    }

    private fun volumeId(pattern: Regex, headers: SimpMessageHeaderAccessor): String? =
        headers.destination?.let(pattern::matchEntire)?.groupValues?.get(1)

    private fun key(volumeId: String) = "permonik:presence:volume:$volumeId"

    private data class Subscription(
        val id: String,
        val httpSession: String,
        val volumeId: String,
        val participant: VolumeParticipant,
        val canEdit: Boolean,
        val createdAt: Instant = Instant.now(),
        var lastSequence: Long = 0,
    )
}

internal fun aggregateParticipants(tabs: List<VolumeParticipant>): List<VolumeParticipant> =
    tabs
        .groupBy { it.userId }
        .values
        .map { entries ->
            entries.firstOrNull { it.mode == PresenceMode.EDITING } ?: entries.first()
        }
        .sortedWith(compareBy<VolumeParticipant> { it.name }.thenBy { it.userId })
