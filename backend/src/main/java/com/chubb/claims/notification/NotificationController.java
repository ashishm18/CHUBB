package com.chubb.claims.notification;

import com.chubb.claims.auth.CurrentUser;
import com.chubb.claims.common.NotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    public record NotificationView(UUID id, UUID claimId, String claimNumber, String message, boolean read, Instant createdAt) { }
    public record NotificationFeed(long unreadCount, List<NotificationView> items) { }

    private final NotificationRepository notifications;

    public NotificationController(NotificationRepository notifications) { this.notifications = notifications; }

    @GetMapping
    public NotificationFeed mine(CurrentUser me) {
        List<NotificationView> items = notifications.findTop50ByRecipientIdOrderByCreatedAtDesc(me.id()).stream()
                .map(n -> new NotificationView(n.getId(), n.getClaimId(), n.getClaimNumber(), n.getMessage(), n.isRead(), n.getCreatedAt()))
                .toList();
        return new NotificationFeed(notifications.countByRecipientIdAndReadFalse(me.id()), items);
    }

    @PostMapping("/{id}/read")
    @Transactional
    public ResponseEntity<Void> markRead(@PathVariable UUID id, CurrentUser me) {
        Notification n = notifications.findById(id)
                .filter(x -> x.getRecipientId().equals(me.id()))
                .orElseThrow(() -> new NotFoundException("Notification not found"));
        n.markRead();
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    @Transactional
    public ResponseEntity<Void> markAllRead(CurrentUser me) {
        notifications.markAllRead(me.id());
        return ResponseEntity.noContent().build();
    }
}
