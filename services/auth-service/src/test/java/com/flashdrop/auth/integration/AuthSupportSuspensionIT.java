package com.flashdrop.auth.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Suspensión desde el portal de soporte y búsqueda de usuarios, contra PostgreSQL real
 * (migración V8, consultas nativas y transacción de suspend).
 *
 * <p>Clase y contenedor propios por la misma razón que {@link AuthRoleAssignmentIT}: crea usuarios.
 * La clave interna y las contraseñas se generan en cada corrida: no hay credenciales fijas en el repo.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("postgres")
class AuthSupportSuspensionIT {

    private static final String INTERNAL_KEY = UUID.randomUUID().toString();
    private static final String ACTOR = "supervision@gessof.cl";
    /** Cumple la política: 10+ caracteres con mayúscula, minúscula y número. */
    private static final String PASS = "Qa9" + UUID.randomUUID();
    private static final String WRONG_PASS = "Qa8" + UUID.randomUUID();

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/seed");
        registry.add("jwt.allow-ephemeral-key", () -> true);
        registry.add("services.internal-api-key", () -> INTERNAL_KEY);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void suspendAndReactivate_existingAccount_cutsAndRestoresAccess() throws Exception {
        long id = alta("suspendido@flashdrop.cl", "Pedro", "Suspendido");
        JsonNode sesion = login("suspendido@flashdrop.cl", PASS);

        mvc.perform(post("/api/internal/support/users/" + id + "/suspend")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .header("X-Support-Actor", ACTOR)
                        .contentType("application/json")
                        .content("{\"reason\":\"Tres entregas fallidas sin justificar\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspended").value(true))
                .andExpect(jsonPath("$.actor").value(ACTOR))
                .andExpect(jsonPath("$.suspendedAt").isNotEmpty());

        // Con la contraseña correcta se le dice que está suspendida; con la incorrecta, el error genérico de siempre.
        mvc.perform(post("/auth/login").contentType("application/json").content(loginBody("suspendido@flashdrop.cl", PASS)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        mvc.perform(post("/auth/login").contentType("application/json").content(loginBody("suspendido@flashdrop.cl", WRONG_PASS)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));

        // El access token vigente ya no valida (Orders corta al instante) y el refresh quedó revocado.
        mvc.perform(get("/auth/validate").header("Authorization", "Bearer " + sesion.get("accessToken").asText()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/refresh").contentType("application/json")
                        .content("{\"refreshToken\":\"" + sesion.get("refreshToken").asText() + "\"}"))
                .andExpect(status().isUnauthorized());
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from refresh_tokens where user_id = ? and revoked = false", Integer.class, id));

        // Suspender dos veces es un conflicto, y el estado de eliminación (status) no se tocó.
        mvc.perform(post("/api/internal/support/users/" + id + "/suspend")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .header("X-Support-Actor", ACTOR)
                        .contentType("application/json")
                        .content("{\"reason\":\"Segundo intento de suspensión\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ACCOUNT_ALREADY_SUSPENDED"));
        assertEquals(1, jdbc.queryForObject("select status from login where id_users = ?", Integer.class, id));

        mvc.perform(get("/api/internal/support/users/" + id + "/suspension").header("X-Internal-Api-Key", INTERNAL_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspended").value(true))
                .andExpect(jsonPath("$.reason").value("Tres entregas fallidas sin justificar"));

        mvc.perform(post("/api/internal/support/users/" + id + "/reactivate")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .header("X-Support-Actor", ACTOR)
                        .contentType("application/json")
                        .content("{\"reason\":\"Revisado con el repartidor, vuelve a operar\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspended").value(false));

        login("suspendido@flashdrop.cl", PASS);
        assertNull(jdbc.queryForObject("select suspended_at from login where id_users = ?", Object.class, id));

        List<Map<String, Object>> bitacora = jdbc.queryForList(
                "select action, actor, reason from account_suspension_events where user_id = ? order by id", id);
        assertEquals(List.of("SUSPEND", "REACTIVATE"), bitacora.stream().map(r -> r.get("action")).toList());
        assertEquals(ACTOR, bitacora.get(0).get("actor"));
        assertEquals("Tres entregas fallidas sin justificar", bitacora.get(0).get("reason"));
    }

    @Test
    void login_suspendedAccountAfterCancelledDeletion_staysSuspended() throws Exception {
        long id = alta("doble@flashdrop.cl", "Doble", "Estado");
        mvc.perform(post("/api/internal/support/users/" + id + "/suspend")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .header("X-Support-Actor", ACTOR)
                        .contentType("application/json")
                        .content("{\"reason\":\"Suspensión previa a la eliminación\"}"))
                .andExpect(status().isOk());

        // Lo que hace pedir y cancelar una eliminación: status pasa a 0 y vuelve a 1.
        jdbc.update("update login set status = 0 where id_users = ?", id);
        jdbc.update("update login set status = 1 where id_users = ?", id);

        mvc.perform(post("/auth/login").contentType("application/json").content(loginBody("doble@flashdrop.cl", PASS)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
    }

    @Test
    void search_roleAndWildcards_filtersByRoleAndMatchesLiterally() throws Exception {
        long repartidor = alta("rodrigo.reparto@flashdrop.cl", "Rodrigo", "Muñoz");
        alta("rodrigo.cliente@flashdrop.cl", "Rodrigo", "Cliente");
        alta("porciento@flashdrop.cl", "Cien%", "Real");
        mvc.perform(put("/api/internal/users/" + repartidor + "/roles")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .contentType("application/json")
                        .content("{\"roles\":[\"Repartidor\"]}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/internal/users/search").param("q", "RODRIGO mu").param("role", "repartidor")
                        .header("X-Internal-Api-Key", INTERNAL_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(repartidor))
                .andExpect(jsonPath("$[0].lastName").value("Muñoz"))
                .andExpect(jsonPath("$[0].email").doesNotExist());

        mvc.perform(get("/api/internal/users/search").param("q", "rodrigo")
                        .header("X-Internal-Api-Key", INTERNAL_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // "%" se busca literal: no trae a todos.
        mvc.perform(get("/api/internal/users/search").param("q", "n%")
                        .header("X-Internal-Api-Key", INTERNAL_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Cien%"));

        mvc.perform(get("/api/internal/users/search").param("q", "rodrigo").param("role", "Chef")
                        .header("X-Internal-Api-Key", INTERNAL_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void suspend_accountWithoutCredentials_returnsNotFoundInsteadOfConflict() throws Exception {
        long id = alta("sincredenciales@flashdrop.cl", "Sin", "Credenciales");
        jdbc.update("delete from login where id_users = ?", id);

        for (String accion : List.of("suspend", "reactivate")) {
            mvc.perform(post("/api/internal/support/users/" + id + "/" + accion)
                            .header("X-Internal-Api-Key", INTERNAL_KEY)
                            .header("X-Support-Actor", ACTOR)
                            .contentType("application/json")
                            .content("{\"reason\":\"Cuenta eliminada en paralelo\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("NOT_FOUND"));
        }
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from account_suspension_events where user_id = ?", Integer.class, id));
    }

    @Test
    void loginTable_incompleteSuspension_isRejectedByConstraint() throws Exception {
        long id = alta("incompleta@flashdrop.cl", "Fila", "Incompleta");
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("update login set suspended_at = now() where id_users = ?", id));
    }

    private long alta(String email, String nombre, String apellido) throws Exception {
        mvc.perform(post("/auth/register").contentType("application/json")
                        .content("""
                                {"email":"%s","password":"%s","name":"%s","lastName":"%s"}
                                """.formatted(email, PASS, nombre, apellido)))
                .andExpect(status().isCreated());
        return jdbc.queryForObject("select id from users where email = ?", Long.class, email);
    }

    private static String loginBody(String email, String pass) {
        return "{\"login\":\"" + email + "\",\"password\":\"" + pass + "\"}";
    }

    private JsonNode login(String email, String pass) throws Exception {
        String body = mvc.perform(post("/auth/login").contentType("application/json").content(loginBody(email, pass)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }
}
