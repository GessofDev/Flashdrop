package com.flashdrop.auth.application;

import com.flashdrop.auth.application.dto.InternalUserSummary;
import com.flashdrop.auth.application.port.outbound.RoleRepository;
import com.flashdrop.auth.application.port.outbound.UserRepository;
import com.flashdrop.auth.application.usecase.SearchUsersService;
import com.flashdrop.auth.domain.exception.InvalidRoleException;
import com.flashdrop.auth.domain.exception.InvalidUserException;
import com.flashdrop.auth.domain.model.Role;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class SearchUsersServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final SearchUsersService service = new SearchUsersService(users, roles);

    @Test
    void search_nameAndRole_usesCanonicalRoleAndReturnsOnlyNames() {
        when(roles.findByName("repartidor")).thenReturn(Optional.of(new Role(3L, "Repartidor", "/delivery")));
        when(users.searchByName("pedro so", "Repartidor", 20))
                .thenReturn(List.of(new UserRepository.NameMatch(8L, "Pedro", "Soto")));

        List<InternalUserSummary> result = service.search("  pedro   so ", "repartidor", null);

        assertEquals(List.of(new InternalUserSummary(8L, "Pedro", "Soto")), result);
    }

    @Test
    void search_blankRole_doesNotFilterAndKeepsLimit() {
        when(users.searchByName("ana", null, 50)).thenReturn(List.of());
        assertEquals(List.of(), service.search("ana", "  ", 50));
        verify(users).searchByName("ana", null, 50);
        verifyNoInteractions(roles);
    }

    @Test
    void search_invalidTextLimitOrRole_throwsWithoutQuerying() {
        for (String q : new String[] {null, "", " a ", "x".repeat(61), "pe\u0000dro", "pedro\nsoto",
                "pe" + " ".repeat(5000) + "dro"}) {
            assertThrows(InvalidUserException.class, () -> service.search(q, null, null), String.valueOf(q));
        }
        assertThrows(InvalidUserException.class, () -> service.search("pedro", null, 0));
        assertThrows(InvalidUserException.class, () -> service.search("pedro", null, 51));
        when(roles.findByName("Chef")).thenReturn(Optional.empty());
        assertThrows(InvalidRoleException.class, () -> service.search("pedro", "Chef", null));
        verify(users, never()).searchByName(anyString(), any(), anyInt());
    }
}
