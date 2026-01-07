package com.jcm.mcp.controller;

import com.jcm.mcp.service.McpChatService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/mcp")
public class McpClientController {

    private final McpChatService chatService;

    public McpClientController(McpChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/ai")
    public ResponseEntity<?> generation(@RequestParam String userInput, @RequestParam(required = false) String sessionId) {
        try {
            return ResponseEntity.ok(chatService.chat(userInput, sessionId));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/session")
    public Map<String, String> createSession() {
        return Map.of("sessionId", UUID.randomUUID().toString());
    }
}
