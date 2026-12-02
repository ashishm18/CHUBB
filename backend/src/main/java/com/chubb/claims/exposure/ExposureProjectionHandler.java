package com.chubb.claims.exposure;

import com.chubb.claims.events.ClaimEvent;
import com.chubb.claims.events.ClaimEventHandler;
import org.springframework.stereotype.Component;

/**
 * Maintains the exposure read model. Deliberately does NOT read the claim table: it is built
 * purely from the event stream, so it could move to a separate reporting service/database
 * (or be rebuilt by replaying the topic) without touching the claims service.
 */
@Component
public class ExposureProjectionHandler implements ClaimEventHandler {
    public static final String CONSUMER = "claims-exposure-projection";

    private final ClaimExposureViewRepository views;

    public ExposureProjectionHandler(ClaimExposureViewRepository views) { this.views = views; }

    @Override
    public String consumerName() { return CONSUMER; }

    @Override
    public void handle(ClaimEvent event) {
        views.findById(event.claimId()).ifPresentOrElse(
                existing -> existing.apply(event),           // dirty-checked; ignored if stale
                () -> views.save(ClaimExposureView.from(event)));
    }
}
