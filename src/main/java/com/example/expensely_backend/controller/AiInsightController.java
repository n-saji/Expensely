package com.example.expensely_backend.controller;

import com.example.expensely_backend.service.AiInsightService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/ai/insights")
public class AiInsightController {
    private final AiInsightService aiInsightService;

    public AiInsightController(AiInsightService aiInsightService) {
        this.aiInsightService = aiInsightService;
    }

    @GetMapping
    public ResponseEntity<?> getInsights(Authentication authentication) {
        UUID userId = authenticatedUser(authentication);
        if (userId == null) {
            return ResponseEntity.status(401).body("Unauthorized");
        }
        return ResponseEntity.ok(aiInsightService.getCurrent(userId));
    }

    @GetMapping("/status")
    public ResponseEntity<?> getStatus(Authentication authentication) {
        UUID userId = authenticatedUser(authentication);
        if (userId == null) {
            return ResponseEntity.status(401).body("Unauthorized");
        }
        return ResponseEntity.ok(aiInsightService.getStatus(userId));
    }

    public record FeedbackRequest(String action) {}

    @PutMapping("/{id}/feedback")
    public ResponseEntity<?> setFeedback(Authentication authentication, @PathVariable UUID id,
                                         @RequestBody FeedbackRequest request) {
        UUID userId = authenticatedUser(authentication);
        if (userId == null) return ResponseEntity.status(401).build();
        try {
            aiInsightService.setFeedback(userId, id, request.action());
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(exception.getMessage());
        }
    }

    @DeleteMapping("/{id}/feedback")
    public ResponseEntity<?> clearFeedback(Authentication authentication, @PathVariable UUID id) {
        UUID userId = authenticatedUser(authentication);
        if (userId == null) return ResponseEntity.status(401).build();
        aiInsightService.clearFeedback(userId, id);
        return ResponseEntity.noContent().build();
    }

    private UUID authenticatedUser(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof String principal)) {
            return null;
        }
        try {
            return UUID.fromString(principal);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
