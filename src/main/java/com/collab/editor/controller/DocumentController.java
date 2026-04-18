package com.collab.editor.controller;

import com.collab.editor.dto.CreateDocumentRequest;
import com.collab.editor.dto.DocumentResponse;
import com.collab.editor.dto.DocumentSummaryResponse;
import com.collab.editor.dto.UserPresenceResponse;
import com.collab.editor.service.CollaborationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final CollaborationService collaborationService;

    public DocumentController(CollaborationService collaborationService) {
        this.collaborationService = collaborationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentResponse create(@Valid @RequestBody CreateDocumentRequest request) {
        return collaborationService.createDocument(request.getTitle(), request.getContent());
    }

    @GetMapping
    public List<DocumentSummaryResponse> list() {
        return collaborationService.listDocuments();
    }

    @GetMapping("/{documentId}")
    public DocumentResponse get(@PathVariable String documentId) {
        return collaborationService.getDocument(documentId);
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String documentId) {
        collaborationService.deleteDocument(documentId);
    }

    @GetMapping("/{documentId}/users")
    public List<UserPresenceResponse> users(@PathVariable String documentId) {
        return collaborationService.getActiveUsers(documentId);
    }
}
