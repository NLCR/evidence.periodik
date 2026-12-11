package cz.incad.nkp.inprove.permonikidentitygateway.realtime

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Lazy
import org.springframework.messaging.Message
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.MessageHandler
import org.springframework.messaging.simp.SimpMessageHeaderAccessor
import org.springframework.messaging.simp.SimpMessageType.MESSAGE
import org.springframework.messaging.simp.SimpMessageType.SUBSCRIBE
import org.springframework.messaging.simp.SimpMessageType.UNSUBSCRIBE
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler
import org.springframework.messaging.simp.config.ChannelRegistration
import org.springframework.messaging.simp.config.MessageBrokerRegistry
import org.springframework.messaging.support.ChannelInterceptor
import org.springframework.messaging.support.ExecutorChannelInterceptor
import org.springframework.scheduling.TaskScheduler
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.authorization.AuthorizationManager
import org.springframework.security.config.annotation.web.socket.EnableWebSocketSecurity
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker
import org.springframework.web.socket.config.annotation.StompEndpointRegistry
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor

@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
@EnableWebSocketSecurity
@EnableScheduling
class RealtimeConfiguration(
    @Lazy @Qualifier("messageBrokerTaskScheduler") private val heartbeatScheduler: TaskScheduler
) : WebSocketMessageBrokerConfigurer {
    override fun registerStompEndpoints(registry: StompEndpointRegistry) {
        registry.setErrorHandler(
            object : StompSubProtocolErrorHandler() {
                override fun handleClientMessageProcessingError(
                    clientMessage: Message<ByteArray>?,
                    ex: Throwable,
                ): Message<ByteArray>? =
                    super.handleClientMessageProcessingError(
                        clientMessage,
                        IllegalArgumentException("STOMP request rejected"),
                    )
            }
        )
        registry
            .addEndpoint("/api/ws")
            .addInterceptors(HttpSessionHandshakeInterceptor(emptyList()))
    }

    override fun configureMessageBroker(registry: MessageBrokerRegistry) {
        registry.setApplicationDestinationPrefixes("/app")
        registry.setPreservePublishOrder(true)
        registry
            .enableSimpleBroker("/topic")
            .setTaskScheduler(heartbeatScheduler)
            .setHeartbeatValue(longArrayOf(10_000, 10_000))
    }

    @Bean
    fun messageAuthorizationManager(presence: VolumePresence): AuthorizationManager<Message<*>> =
        MessageMatcherDelegatingAuthorizationManager.builder()
            .simpSubscribeDestMatchers("/topic/volumes/*/presence")
            .access { auth, context ->
                AuthorizationDecision(presence.subscribe(context.message, auth.get().principal))
            }
            .simpDestMatchers("/app/volumes/*/presence")
            .access { _, context -> AuthorizationDecision(presence.canRenew(context.message)) }
            .simpTypeMatchers(UNSUBSCRIBE)
            .access { auth, context ->
                val allowed = auth.get().isAuthenticated
                if (allowed) {
                    presence.unsubscribe(context.message)
                }
                AuthorizationDecision(allowed)
            }
            .simpTypeMatchers(MESSAGE, SUBSCRIBE)
            .denyAll()
            .nullDestMatcher()
            .authenticated()
            .anyMessage()
            .denyAll()
            .build()
}

@Configuration(proxyBeanMethods = false)
class VolumePresenceChannels(private val presence: VolumePresence) :
    WebSocketMessageBrokerConfigurer {
    override fun configureClientInboundChannel(registration: ChannelRegistration) {
        registration.interceptors(
            object : ExecutorChannelInterceptor {
                override fun afterMessageHandled(
                    message: Message<*>,
                    channel: MessageChannel,
                    handler: MessageHandler,
                    ex: Exception?,
                ) {
                    if (ex == null && handler is SimpleBrokerMessageHandler) {
                        presence.sendInitialSnapshot(message)
                    }
                }
            }
        )
    }

    override fun configureClientOutboundChannel(registration: ChannelRegistration) {
        registration.interceptors(
            object : ChannelInterceptor {
                override fun preSend(message: Message<*>, channel: MessageChannel): Message<*>? {
                    val headers = SimpMessageHeaderAccessor.wrap(message)
                    if (
                        headers.messageType == MESSAGE &&
                            headers.destination?.let(PRESENCE_TOPIC::matches) == true &&
                            !presence.canReceive(headers.sessionId)
                    ) {
                        return null
                    }
                    return message
                }
            }
        )
    }
}
