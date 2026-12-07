package ch.coachdave.tchutchu

import org.springframework.context.annotation.Configuration
import org.springframework.messaging.simp.config.MessageBrokerRegistry
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler
import org.springframework.web.socket.config.annotation.{EnableWebSocketMessageBroker, StompEndpointRegistry, WebSocketMessageBrokerConfigurer}

@Configuration
@EnableWebSocketMessageBroker
class WebSocketConfig extends WebSocketMessageBrokerConfigurer {

  override def configureMessageBroker(registry: MessageBrokerRegistry): Unit =
    // heartbeats (we send every 10 s, expect one every 20 s) keep proxies from closing a quiet socket mid-game
    val heartbeats = new ThreadPoolTaskScheduler
    heartbeats.setPoolSize(1)
    heartbeats.setThreadNamePrefix("ws-heartbeat-")
    heartbeats.initialize()
    registry.enableSimpleBroker("/topic", "/queue").setTaskScheduler(heartbeats).setHeartbeatValue(Array(10000L, 20000L))
    registry.setApplicationDestinationPrefixes("/app")
    //registry.setUserDestinationPrefix("/user")

  override def registerStompEndpoints(registry: StompEndpointRegistry): Unit =
    // Native WebSocket endpoint (preferred - no deprecated unload events)
    registry.addEndpoint("/game-ws").setAllowedOriginPatterns("*")
      .setHandshakeHandler(new UserHandshakeHandler)
    // SockJS fallback endpoint for older browsers
    registry.addEndpoint("/game-ws-sockjs").setAllowedOriginPatterns("*")
      .setHandshakeHandler(new UserHandshakeHandler)
      .withSockJS()
}

