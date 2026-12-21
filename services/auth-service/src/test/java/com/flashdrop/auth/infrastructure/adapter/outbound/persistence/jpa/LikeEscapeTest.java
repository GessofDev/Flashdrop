package com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Lo que escribe el usuario se busca literal: % y _ no deben actuar como comodines. */
class LikeEscapeTest {

    @Test
    void escapeLike_wildcardsAndBackslash_areEscaped() {
        assertEquals("100\\% real\\_ok\\\\x", JpaUserRepositoryAdapter.escapeLike("100% real_ok\\x"));
        assertEquals("josé pérez", JpaUserRepositoryAdapter.escapeLike("josé pérez"));
    }
}
