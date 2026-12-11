package com.sarkarifit.notification;

import com.sarkarifit.common.api.PageResponse;
import com.sarkarifit.common.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    public record ReadState(@NotNull Boolean read) {}
    public record UnreadCount(long unreadCount) {}
    public record Updated(int updated) {}
    private final NotificationInbox inbox;

    public NotificationController(NotificationInbox inbox) { this.inbox=inbox; }

    @GetMapping
    public ResponseEntity<PageResponse<NotificationInbox.Item>> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        return response(inbox.list(user.userId(),PageRequest.of(Math.max(page,0),Math.clamp(size,1,100))));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCount> count(@AuthenticationPrincipal AuthenticatedUser user) {
        return response(new UnreadCount(inbox.unread(user.userId())));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<NotificationInbox.Item> mark(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id, @Valid @RequestBody ReadState state) {
        return response(inbox.mark(user.userId(),id,state.read()));
    }

    @PostMapping("/read-all")
    public ResponseEntity<Updated> readAll(@AuthenticationPrincipal AuthenticatedUser user) {
        return response(new Updated(inbox.readAll(user.userId())));
    }

    private static <T> ResponseEntity<T> response(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
