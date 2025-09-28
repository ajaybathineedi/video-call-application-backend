package com.example.video_call.handler;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Very small signaling forwarder:
 * - clients send: { type: "join", from: "<id>" }
 * - signaling messages forwarded: { type:"offer"|"answer"|"candidate", from:"<id>", to:"<peerId>", sdp?, candidate? }
 */
public class SignalingHandler extends TextWebSocketHandler {
    private static final Logger logger = LoggerFactory.getLogger(SignalingHandler.class);
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        logger.info("WS connected: " + session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        JsonNode node = mapper.readTree(message.getPayload());
        String type = node.has("type") ? node.get("type").asText() : null;
        String from = node.has("from") ? node.get("from").asText() : null;

        logger.info("Received message: type={} from={}", type, from);

        if ("join".equals(type) && from != null) {
            sessions.put(from, session);
            // ack
            session.sendMessage(new TextMessage("{\"type\":\"joined\",\"from\":\"server\"}"));
            return;
        }

        String to = node.has("to") ? node.get("to").asText() : null;
        if (to != null && sessions.containsKey(to)) {
            WebSocketSession target = sessions.get(to);
            target.sendMessage(new TextMessage(message.getPayload()));
            logger.info("Forwarded message type={} from={} to={}", type, from, to);
        } else {
            // send error back to sender (or ignore)
            String err = String.format("{\"type\":\"error\",\"message\":\"target-not-found\",\"to\":\"%s\"}", to);
            session.sendMessage(new TextMessage(err));
            logger.warn("Target not found: {}", to);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        // remove any mapping that references this session
        sessions.entrySet().removeIf(e -> e.getValue().equals(session));
        logger.info("WS closed: " + session.getId());
    }
}

