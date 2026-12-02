package com.chubb.claims.claim.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ClaimActivityRepository extends JpaRepository<ClaimActivity, UUID> {
    List<ClaimActivity> findByClaimIdOrderByCreatedAtAsc(UUID claimId);
    List<ClaimActivity> findByClaimIdAndInternalFalseOrderByCreatedAtAsc(UUID claimId);
}
