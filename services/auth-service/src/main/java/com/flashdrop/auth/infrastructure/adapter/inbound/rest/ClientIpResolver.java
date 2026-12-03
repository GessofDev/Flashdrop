package com.flashdrop.auth.infrastructure.adapter.inbound.rest;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Resolves the trusted client IP from proxy headers without trusting
 * client-spoofed leftmost entries in {@code X-Forwarded-For}.
 */
final class ClientIpResolver {

    private ClientIpResolver() {
    }

    static String resolve(HttpServletRequest http) {
        String realIp = http.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        String forwarded = http.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] hops = forwarded.split(",");
            return hops[hops.length - 1].trim();
        }
        return http.getRemoteAddr();
    }
}
