package com.chubb.claims.exposure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ClaimExposureViewRepository extends JpaRepository<ClaimExposureView, UUID> { }
