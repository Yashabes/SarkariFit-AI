package com.sarkarifit.ai.rag.controller;

import com.sarkarifit.ai.rag.model.Chat.*;
import com.sarkarifit.ai.rag.service.ChatService;
import com.sarkarifit.common.security.AuthenticatedUser;
import com.sarkarifit.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chat/sessions")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Citation chat")
public class ChatController {

    private final ChatService chat;

    public ChatController(ChatService chat) {
        this.chat = chat;
    }

    @PostMapping
    public ResponseEntity<Session> create(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody Create request) {
        Session session = chat.create(user.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/chat/sessions/" + session.id()))
                .cacheControl(CacheControl.noStore()).body(session);
    }

    @GetMapping("/{id}")
    public ResponseEntity<History> history(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(chat.history(user.userId(), id));
    }

    @PostMapping("/{id}/messages")
    public ResponseEntity<Answer> ask(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody Ask request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(chat.ask(user.userId(), id, request));
    }
}
