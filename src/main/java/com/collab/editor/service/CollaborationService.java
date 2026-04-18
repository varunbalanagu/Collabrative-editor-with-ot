package com.collab.editor.service;

import com.collab.editor.dto.DocumentResponse;
import com.collab.editor.dto.DocumentSummaryResponse;
import com.collab.editor.dto.UserPresenceResponse;
import com.collab.editor.model.DocumentEntity;
import com.collab.editor.repo.DocumentRepository;
import com.collab.editor.ws.OTEngine;
import com.collab.editor.ws.Operation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class CollaborationService {

    private final DocumentRepository documentRepository;

    private final Map<String, RuntimeDocumentSession> runtimeSessions = new ConcurrentHashMap<>();
    private final Map<String, ConnectionInfo> wsConnections = new ConcurrentHashMap<>();

    public CollaborationService(DocumentRepository documentRepository) {
        this.documentRepository = documentRepository;
    }

    @Transactional
    public DocumentResponse createDocument(String title, String content) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTitle(title);
        entity.setContent(content == null ? "" : content);
        entity.setVersion(0);
        DocumentEntity saved = documentRepository.save(entity);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<DocumentSummaryResponse> listDocuments() {
        return documentRepository.findAll().stream()
            .map(d -> new DocumentSummaryResponse(d.getId(), d.getTitle()))
            .toList();
    }

    @Transactional(readOnly = true)
    public DocumentResponse getDocument(String documentId) {
        DocumentEntity entity = findDocument(documentId);
        return toResponse(entity);
    }

    @Transactional
    public void deleteDocument(String documentId) {
        if (!documentRepository.existsById(documentId)) {
            throw new ResponseStatusException(NOT_FOUND, "Document not found");
        }
        documentRepository.deleteById(documentId);
        runtimeSessions.remove(documentId);
    }

    public JoinResult joinDocument(WebSocketSession ws, String documentId, String userId, String username) {
        RuntimeDocumentSession runtime = runtimeSessions.computeIfAbsent(documentId, this::loadRuntimeSession);

        synchronized (runtime) {
            runtime.users.put(userId, new UserPresence(userId, username));
            runtime.webSockets.put(userId, ws);
            wsConnections.put(ws.getId(), new ConnectionInfo(documentId, userId, username));

            Map<String, Object> initMessage = new LinkedHashMap<>();
            initMessage.put("type", "INIT");
            initMessage.put("content", runtime.content.toString());
            initMessage.put("version", runtime.version);
            initMessage.put("users", runtime.users.values().stream()
                .map(u -> Map.of("userId", u.userId, "username", u.username))
                .toList());

            Map<String, Object> joinedMessage = new LinkedHashMap<>();
            joinedMessage.put("type", "USER_JOINED");
            joinedMessage.put("userId", userId);
            joinedMessage.put("username", username);

            List<WebSocketSession> targets = otherSockets(runtime, userId);
            return new JoinResult(initMessage, joinedMessage, targets);
        }
    }

    public LeaveResult leaveDocument(WebSocketSession ws) {
        ConnectionInfo info = wsConnections.remove(ws.getId());
        if (info == null) {
            return LeaveResult.empty();
        }

        RuntimeDocumentSession runtime = runtimeSessions.get(info.documentId());
        if (runtime == null) {
            return LeaveResult.empty();
        }

        synchronized (runtime) {
            runtime.users.remove(info.userId());
            runtime.webSockets.remove(info.userId());

            Map<String, Object> leftMessage = new LinkedHashMap<>();
            leftMessage.put("type", "USER_LEFT");
            leftMessage.put("userId", info.userId());
            leftMessage.put("username", info.username());

            List<WebSocketSession> targets = otherSockets(runtime, info.userId());
            return new LeaveResult(leftMessage, targets);
        }
    }

    @Transactional
    public OperationResult processOperation(WebSocketSession ws, String documentId, String userId, Operation incomingOperation, long clientVersion) {
        ConnectionInfo info = wsConnections.get(ws.getId());
        if (info == null || !info.documentId().equals(documentId) || !info.userId().equals(userId)) {
            throw new IllegalArgumentException("Connection is not joined to the specified document");
        }

        RuntimeDocumentSession runtime = runtimeSessions.computeIfAbsent(documentId, this::loadRuntimeSession);
        Operation transformed;
        long newVersion;

        synchronized (runtime) {
            transformed = incomingOperation.copy();
            for (HistoryEntry entry : runtime.history) {
                if (entry.version > clientVersion) {
                    transformed = OTEngine.transform(transformed, entry.operation, userId, entry.userId);
                }
            }

            applyOperation(runtime.content, transformed);
            runtime.version += 1;
            newVersion = runtime.version;
            runtime.history.add(new HistoryEntry(newVersion, transformed.copy(), userId));

            DocumentEntity entity = findDocument(documentId);
            entity.setContent(runtime.content.toString());
            entity.setVersion(runtime.version);
            documentRepository.save(entity);

            UserPresence userPresence = runtime.users.get(userId);
            String username = userPresence == null ? "unknown" : userPresence.username;

            Map<String, Object> operationMessage = new LinkedHashMap<>();
            operationMessage.put("type", "OPERATION");
            operationMessage.put("userId", userId);
            operationMessage.put("username", username);
            operationMessage.put("operation", opToMap(transformed));
            operationMessage.put("serverVersion", newVersion);

            List<WebSocketSession> targets = otherSockets(runtime, userId);
            return new OperationResult(operationMessage, targets);
        }
    }

    public CursorResult processCursor(WebSocketSession ws, String documentId, String userId, int position) {
        ConnectionInfo info = wsConnections.get(ws.getId());
        if (info == null || !info.documentId().equals(documentId) || !info.userId().equals(userId)) {
            throw new IllegalArgumentException("Connection is not joined to the specified document");
        }

        RuntimeDocumentSession runtime = runtimeSessions.get(documentId);
        if (runtime == null) {
            return CursorResult.empty();
        }

        synchronized (runtime) {
            UserPresence user = runtime.users.get(userId);
            if (user == null) {
                return CursorResult.empty();
            }
            Map<String, Object> cursorMessage = new LinkedHashMap<>();
            cursorMessage.put("type", "CURSOR");
            cursorMessage.put("userId", userId);
            cursorMessage.put("username", user.username);
            cursorMessage.put("position", position);

            List<WebSocketSession> targets = otherSockets(runtime, userId);
            return new CursorResult(cursorMessage, targets);
        }
    }

    public List<UserPresenceResponse> getActiveUsers(String documentId) {
        RuntimeDocumentSession runtime = runtimeSessions.get(documentId);
        if (runtime == null) {
            return List.of();
        }

        synchronized (runtime) {
            return runtime.users.values().stream()
                .map(u -> new UserPresenceResponse(u.userId, u.username))
                .toList();
        }
    }

    private RuntimeDocumentSession loadRuntimeSession(String documentId) {
        DocumentEntity entity = findDocument(documentId);
        RuntimeDocumentSession runtime = new RuntimeDocumentSession(documentId);
        runtime.content.append(entity.getContent() == null ? "" : entity.getContent());
        runtime.version = entity.getVersion();
        return runtime;
    }

    private DocumentEntity findDocument(String documentId) {
        return documentRepository.findById(documentId)
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Document not found"));
    }

    private DocumentResponse toResponse(DocumentEntity entity) {
        return new DocumentResponse(entity.getId(), entity.getTitle(), entity.getContent(), entity.getVersion());
    }

    private void applyOperation(StringBuilder content, Operation operation) {
        if (operation == null || operation.getType() == null) {
            throw new IllegalArgumentException("Invalid operation");
        }

        if ("insert".equals(operation.getType())) {
            int pos = clamp(operation.getPosition(), 0, content.length());
            String text = operation.getText() == null ? "" : operation.getText();
            content.insert(pos, text);
            return;
        }

        if ("delete".equals(operation.getType())) {
            int pos = clamp(operation.getPosition(), 0, content.length());
            int len = operation.getLength() == null ? 0 : Math.max(0, operation.getLength());
            int end = clamp(pos + len, pos, content.length());
            if (pos < end) {
                content.delete(pos, end);
            }
            return;
        }

        throw new IllegalArgumentException("Unsupported operation type");
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private Map<String, Object> opToMap(Operation op) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", op.getType());
        map.put("position", op.getPosition());
        if ("insert".equals(op.getType())) {
            map.put("text", op.getText() == null ? "" : op.getText());
        }
        if ("delete".equals(op.getType())) {
            map.put("length", op.getLength() == null ? 0 : op.getLength());
        }
        return map;
    }

    private List<WebSocketSession> otherSockets(RuntimeDocumentSession runtime, String excludeUserId) {
        List<WebSocketSession> targets = new ArrayList<>();
        for (Map.Entry<String, WebSocketSession> entry : runtime.webSockets.entrySet()) {
            if (!entry.getKey().equals(excludeUserId) && entry.getValue().isOpen()) {
                targets.add(entry.getValue());
            }
        }
        return targets;
    }

    public record JoinResult(Map<String, Object> initMessage,
                             Map<String, Object> userJoinedMessage,
                             Collection<WebSocketSession> broadcastTargets) {
    }

    public record LeaveResult(Map<String, Object> userLeftMessage,
                              Collection<WebSocketSession> broadcastTargets) {
        public static LeaveResult empty() {
            return new LeaveResult(Map.of(), List.of());
        }
    }

    public record OperationResult(Map<String, Object> operationMessage,
                                  Collection<WebSocketSession> broadcastTargets) {
    }

    public record CursorResult(Map<String, Object> cursorMessage,
                               Collection<WebSocketSession> broadcastTargets) {
        public static CursorResult empty() {
            return new CursorResult(Map.of(), List.of());
        }
    }

    private record ConnectionInfo(String documentId, String userId, String username) {
    }

    private static final class RuntimeDocumentSession {
        private final StringBuilder content = new StringBuilder();
        private long version;
        private final Map<String, UserPresence> users = new LinkedHashMap<>();
        private final Map<String, WebSocketSession> webSockets = new LinkedHashMap<>();
        private final List<HistoryEntry> history = new ArrayList<>();

        private RuntimeDocumentSession(String documentId) {
        }
    }

    private static final class UserPresence {
        private final String userId;
        private final String username;

        private UserPresence(String userId, String username) {
            this.userId = userId;
            this.username = username;
        }
    }

    private static final class HistoryEntry {
        private final long version;
        private final Operation operation;
        private final String userId;

        private HistoryEntry(long version, Operation operation, String userId) {
            this.version = version;
            this.operation = operation;
            this.userId = userId;
        }
    }
}
