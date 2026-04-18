package com.collab.editor.ws;

import com.collab.editor.service.CollaborationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Collection;
import java.util.Map;

@Component
public class CollaborativeWebSocketHandler extends TextWebSocketHandler {

    private final ObjectMapper objectMapper;
    private final CollaborationService collaborationService;

    public CollaborativeWebSocketHandler(ObjectMapper objectMapper, CollaborationService collaborationService) {
        this.objectMapper = objectMapper;
        this.collaborationService = collaborationService;
    }

    @Override
    public void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        JsonNode root;
        try {
            root = objectMapper.readTree(message.getPayload());
        } catch (Exception ex) {
            sendError(session, "Malformed JSON message");
            return;
        }

        String type = text(root, "type");
        if (type == null) {
            sendError(session, "Message type is required");
            return;
        }

        try {
            switch (type) {
                case "JOIN" -> handleJoin(session, root);
                case "OPERATION" -> handleOperation(session, root);
                case "CURSOR" -> handleCursor(session, root);
                case "LEAVE" -> handleLeave(session);
                default -> sendError(session, "Unsupported message type: " + type);
            }
        } catch (IllegalArgumentException ex) {
            sendError(session, ex.getMessage());
        }
    }

    private void handleJoin(WebSocketSession session, JsonNode root) throws IOException {
        String documentId = required(root, "documentId");
        String userId = required(root, "userId");
        String username = required(root, "username");

        CollaborationService.JoinResult result = collaborationService.joinDocument(session, documentId, userId, username);
        send(session, result.initMessage());
        broadcast(result.broadcastTargets(), result.userJoinedMessage());
    }

    private void handleOperation(WebSocketSession session, JsonNode root) throws IOException {
        String documentId = required(root, "documentId");
        String userId = required(root, "userId");
        long clientVersion = requiredLong(root, "clientVersion");

        JsonNode operationNode = root.get("operation");
        if (operationNode == null || operationNode.isNull()) {
            throw new IllegalArgumentException("operation is required");
        }

        Operation operation = new Operation();
        operation.setType(required(operationNode, "type"));
        operation.setPosition(requiredInt(operationNode, "position"));
        if ("insert".equals(operation.getType())) {
            operation.setText(text(operationNode, "text"));
        }
        if ("delete".equals(operation.getType())) {
            operation.setLength(requiredInt(operationNode, "length"));
        }

        CollaborationService.OperationResult result = collaborationService.processOperation(
            session, documentId, userId, operation, clientVersion
        );
        broadcast(result.broadcastTargets(), result.operationMessage());
    }

    private void handleCursor(WebSocketSession session, JsonNode root) throws IOException {
        String documentId = required(root, "documentId");
        String userId = required(root, "userId");
        int position = requiredInt(root, "position");

        CollaborationService.CursorResult result = collaborationService.processCursor(session, documentId, userId, position);
        if (!result.broadcastTargets().isEmpty()) {
            broadcast(result.broadcastTargets(), result.cursorMessage());
        }
    }

    private void handleLeave(WebSocketSession session) throws IOException {
        CollaborationService.LeaveResult result = collaborationService.leaveDocument(session);
        if (!result.broadcastTargets().isEmpty()) {
            broadcast(result.broadcastTargets(), result.userLeftMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        CollaborationService.LeaveResult result = collaborationService.leaveDocument(session);
        if (!result.broadcastTargets().isEmpty()) {
            broadcast(result.broadcastTargets(), result.userLeftMessage());
        }
        super.afterConnectionClosed(session, status);
    }

    private void broadcast(Collection<WebSocketSession> targets, Map<String, Object> payload) throws IOException {
        String json = objectMapper.writeValueAsString(payload);
        TextMessage msg = new TextMessage(json);
        for (WebSocketSession target : targets) {
            if (target.isOpen()) {
                target.sendMessage(msg);
            }
        }
    }

    private void send(WebSocketSession target, Map<String, Object> payload) throws IOException {
        target.sendMessage(new TextMessage(objectMapper.writeValueAsString(payload)));
    }

    private void sendError(WebSocketSession target, String error) throws IOException {
        send(target, Map.of("type", "ERROR", "message", error));
    }

    private String text(JsonNode root, String fieldName) {
        JsonNode value = root.get(fieldName);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.asText();
    }

    private String required(JsonNode root, String fieldName) {
        String value = text(root, fieldName);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required");
        }
        return value;
    }

    private int requiredInt(JsonNode root, String fieldName) {
        JsonNode value = root.get(fieldName);
        if (value == null || !value.isInt()) {
            throw new IllegalArgumentException(fieldName + " must be an integer");
        }
        return value.asInt();
    }

    private long requiredLong(JsonNode root, String fieldName) {
        JsonNode value = root.get(fieldName);
        if (value == null || !value.canConvertToLong()) {
            throw new IllegalArgumentException(fieldName + " must be an integer");
        }
        return value.asLong();
    }
}
