package com.chubb.claims.claim.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ClaimRepository extends JpaRepository<Claim, UUID>, JpaSpecificationExecutor<Claim> {

    List<Claim> findByClaimantIdOrderBySubmittedAtDesc(UUID claimantId);

    /** Unassigned work, most urgent (earliest SLA) first. */
    Page<Claim> findByStatusAndAssignedHandlerIdIsNullOrderBySlaDueAtAsc(ClaimStatus status, Pageable pageable);

    List<Claim> findByStatusIn(Collection<ClaimStatus> statuses);

    List<Claim> findByClosedAtAfter(Instant since);

    @Query(value = "select nextval('claim_number_seq')", nativeQuery = true)
    long nextClaimSequence();
}
