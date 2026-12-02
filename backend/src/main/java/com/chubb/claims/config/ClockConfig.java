package com.chubb.claims.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** All "now" calls go through an injectable Clock so SLA logic is testable. */
@Configuration
public class ClockConfig {
    @Bean
    Clock clock() { return Clock.systemUTC(); }
}
