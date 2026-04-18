package com.collab.editor.config;

import com.collab.editor.ws.CollaborativeWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final CollaborativeWebSocketHandler collaborativeWebSocketHandler;

    public WebSocketConfig(CollaborativeWebSocketHandler collaborativeWebSocketHandler) {
        this.collaborativeWebSocketHandler = collaborativeWebSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(collaborativeWebSocketHandler, "/ws").setAllowedOriginPatterns("*");
    }
}
