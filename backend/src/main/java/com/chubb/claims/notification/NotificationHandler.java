package com.chubb.claims.notification;

import com.chubb.claims.events.ClaimEvent;
import com.chubb.claims.events.ClaimEventHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Turns claim events into in-app notifications. In production this consumer would also fan out
 * to email/SMS/push; it is async precisely so a slow mail gateway never blocks a claim decision.
 */
@Component
public class NotificationHandler implements ClaimEventHandler {
    public static final String CONSUMER = "claims-notifications";

    private final NotificationRepository notifications;

    public NotificationHandler(NotificationRepository notifications) { this.notifications = notifications; }

    @Override
    public String consumerName() { return CONSUMER; }

    @Override
    public void handle(ClaimEvent e) {
        String n = e.claimNumber();
        switch (e.eventType()) {
            case CLAIM_SUBMITTED -> toClaimant(e, "We have received claim " + n + ". A claims officer will pick it up shortly.");
            case CLAIM_ASSIGNED -> {
                if (e.previousStatus() == com.chubb.claims.claim.domain.ClaimStatus.SUBMITTED) {
                    toClaimant(e, "Claim " + n + " is now being reviewed by a claims officer.");
                }
                // Tell the new handler they own it - unless they picked it up themselves.
                if (e.assignedHandlerId() != null && !e.assignedHandlerId().equals(e.actorId())) {
                    to(e.assignedHandlerId(), e, "Claim " + n + " has been assigned to you.");
                }
            }
            case CLAIM_INFO_REQUESTED -> toClaimant(e, "More information is needed for claim " + n + ": " + e.message());
            case CLAIM_INFO_PROVIDED -> toHandler(e, "The claimant responded on claim " + n + ".");
            case CLAIM_APPROVED -> toClaimant(e, "Claim " + n + " has been approved for " + e.currency() + " " + e.approvedAmount() + ".");
            case CLAIM_REJECTED -> toClaimant(e, "Claim " + n + " has been declined. Reason: " + e.message());
            case CLAIM_SETTLED -> toClaimant(e, "Payment of " + e.currency() + " " + e.paidAmount() + " for claim " + n + " has been issued.");
            case CLAIM_WITHDRAWN -> toHandler(e, "Claim " + n + " was withdrawn by the claimant.");
            case CLAIM_RESERVE_CHANGED -> { /* internal only - no notification */ }
        }
    }

    private void toClaimant(ClaimEvent e, String message) { to(e.claimantId(), e, message); }

    private void toHandler(ClaimEvent e, String message) {
        if (e.assignedHandlerId() != null) {
            to(e.assignedHandlerId(), e, message);
        }
    }

    private void to(UUID recipient, ClaimEvent e, String message) {
        notifications.save(new Notification(recipient, e.claimId(), e.claimNumber(), message, e.occurredAt()));
    }
}
