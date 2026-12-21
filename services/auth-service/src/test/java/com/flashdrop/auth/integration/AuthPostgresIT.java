package com.flashdrop.auth.integration;

import com.flashdrop.auth.application.dto.AssignUserRolesCommand;
import com.flashdrop.auth.application.port.inbound.AssignUserRolesUseCase;
import com.flashdrop.auth.application.port.outbound.CredentialStore;
import com.flashdrop.auth.application.port.outbound.PasswordResetTokenStore;
import com.flashdrop.auth.application.port.outbound.RefreshTokenStore;
import com.flashdrop.auth.application.port.outbound.RoleRepository;
import com.flashdrop.auth.application.port.outbound.UserRepository;
import com.flashdrop.auth.domain.model.PasswordResetToken;
import com.flashdrop.auth.domain.model.RefreshToken;
import com.flashdrop.auth.domain.valueobject.Email;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifica el perfil `postgres` contra un PostgreSQL real y efimero.
 *
 * <p>Es el unico test que toca la base. Los otros 46 mockean los puertos de
 * salida, y por eso no detectaron dos defectos reales de la ruta de registro
 * que solo apareciron al ejecutar contra un motor de verdad. Este cubre esa
 * frontera: migraciones, mapeo de entidades y el flujo completo de alta.
 *
 * <p>Se desactiva solo si no hay Docker, asi que no rompe el build en
 * entornos que no pueden levantar contenedores.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("postgres")
class AuthPostgresIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        // El seed vive fuera de db/migration para que ningun entorno lo aplique
        // sin pedirlo. Aca se pide a proposito: varios de estos tests verifican
        // justamente los datos demo y la sincronizacion de las secuencias.
        registry.add("spring.flyway.locations",
                () -> "classpath:db/migration,classpath:db/seed");
        registry.add("jwt.allow-ephemeral-key", () -> true);
        registry.add("services.internal-api-key", () -> "clave-interna-de-prueba");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired CredentialStore credentials;
    @Autowired RoleRepository roles;
    @Autowired AssignUserRolesUseCase assignUserRoles;
    @Autowired RefreshTokenStore refreshTokens;
    @Autowired PasswordResetTokenStore resetTokens;

    // ------------------------------------------------------------ migraciones

    @Test
    void flywayCreaLasTablasPropietarias() {
        List<String> tablas = jdbc.queryForList(
                "select table_name from information_schema.tables "
                        + "where table_schema = 'public' and table_name <> 'flyway_schema_history' "
                        + "order by table_name", String.class);

        assertEquals(List.of("account_deletions", "account_suspension_events", "email_change_tokens", "login", "password_reset_tokens", "refresh_tokens", "roles",
                "user_has_roles", "users"), tablas);
    }

    @Test
    void ningunaTablaDeOtroMicroservicioViveEnEstaBase() {
        List<String> ajenas = jdbc.queryForList(
                "select table_name from information_schema.tables "
                        + "where table_schema = 'public' and table_name in "
                        + "('orders','order_items','client','categories','products',"
                        + "'restaurant','delivery','delivery_routes')", String.class);

        assertTrue(ajenas.isEmpty(),
                "La base de auth no debe contener tablas de otros servicios: " + ajenas);
    }

    @Test
    void elSeedCargaLosDatosDemoConSusIdsFijos() {
        assertEquals(5, jdbc.queryForObject("select count(*) from users", Integer.class));
        // Los tres roles demo más `Soporte`, agregado por la migración V4.
        assertEquals(4, jdbc.queryForObject("select count(*) from roles", Integer.class));
        assertEquals(7, jdbc.queryForObject("select count(*) from user_has_roles", Integer.class));
        assertEquals("cliente@demo.cl",
                jdbc.queryForObject("select email from users where id = 1", String.class));
    }

    @Test
    void elRolSoporteExisteYPuedeAsignarse() {
        var usuario = users.save(new com.flashdrop.auth.domain.model.User(
                null, new Email("soporte-asignable@test.cl"), null, "Soporte", "Prueba",
                "+56988887777", null, List.of(), Instant.now()));

        var resultado = assignUserRoles.assign(new AssignUserRolesCommand(
                usuario.id(), List.of("Soporte"), "127.0.0.1"));

        assertEquals(List.of("Soporte"),
                resultado.roles().stream().map(r -> r.name()).toList());
        assertEquals(List.of("Soporte"),
                users.findById(usuario.id()).orElseThrow().roleNames());
    }

    /**
     * Los INSERT del seed llevan id explicito y no avanzan la secuencia. Sin
     * el bloque setval, el primer alta chocaria con 23505.
     */
    @Test
    void lasSecuenciasQuedanSincronizadasConElSeed() {
        assertEquals(5, jdbc.queryForObject("select last_value from users_id_seq", Long.class));
    }

    // -------------------------------------------------------------- adaptadores

    @Test
    void elAdaptadorResuelveLosRolesPorLaTablaPuente() {
        var admin = users.findById(4L).orElseThrow();

        assertEquals(List.of("Cliente", "Restaurante", "Repartidor"),
                admin.roleNames().stream().sorted(
                        java.util.Comparator.comparing(
                                n -> List.of("Cliente", "Restaurante", "Repartidor").indexOf(n))).toList());
    }

    @Test
    void elBatchNoTraeRolesYRespetaElOrdenDeIds() {
        var encontrados = users.findAllByIds(List.of(3L, 1L, 999L));

        assertEquals(2, encontrados.size());
        assertEquals(1L, encontrados.get(0).id());
        assertEquals(3L, encontrados.get(1).id());
        assertTrue(encontrados.get(0).roles().isEmpty());
    }

    @Test
    void lasCredencialesSeGuardanYRecuperanConSuEstado() {
        var rol = roles.findByName("Cliente").orElseThrow();
        assertNotNull(rol.id());

        var creado = users.save(new com.flashdrop.auth.domain.model.User(
                null, new Email("adaptador@test.cl"), null, "Adaptador", "Test",
                "+56900001111", null, List.of(rol), Instant.now()));
        assertNotNull(creado.id());

        credentials.save(new com.flashdrop.auth.domain.model.Credentials(
                null, creado.id(), "adaptador@test.cl", "$2b$10$hash", "ACTIVE"));

        var leidas = credentials.findByLogin("adaptador@test.cl").orElseThrow();
        assertEquals(creado.id(), leidas.userId());
        assertTrue(leidas.isActive());
    }

    @Test
    void elRefreshTokenSeGuardaYSeRevoca() {
        refreshTokens.save(new RefreshToken(null, 1L, "hash-de-prueba",
                Instant.now().plusSeconds(3600), false));

        var guardado = refreshTokens.findByTokenHash("hash-de-prueba").orElseThrow();
        assertTrue(guardado.isUsable(Instant.now()));

        refreshTokens.revoke(guardado);
        assertTrue(refreshTokens.findByTokenHash("hash-de-prueba").orElseThrow().revoked());
    }

    // ------------------------------------------------------------------- flujo

    /**
     * El alta escribe en users, login y user_has_roles de una pasada. Es el
     * camino que estaba roto dos veces contra PostgREST y el que ningun test
     * con mocks podia cubrir.
     */
    @Test
    void registroYLoginFuncionanDePuntaAPunta() throws Exception {
        var alta = """
                {"email":"e2e@flashdrop.cl","password":"Segura1234",
                 "name":"E2E","lastName":"Test","phone":"+56922223333"}
                """;

        mvc.perform(post("/auth/register").contentType("application/json").content(alta))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").isNumber());

        mvc.perform(post("/auth/login").contentType("application/json")
                        .content("""
                                {"login":"e2e@flashdrop.cl","password":"Segura1234"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.roles[0]").value("Cliente"));
    }

    /** El usuario nuevo no puede reutilizar un id del seed. */
    @Test
    void elUsuarioNuevoTomaUnIdPosteriorAlSeed() {
        var rol = roles.findByName("Cliente").orElseThrow();
        var creado = users.save(new com.flashdrop.auth.domain.model.User(
                null, new Email("secuencia@test.cl"), null, "Sec", "Uencia",
                "+56900002222", null, List.of(rol), Instant.now()));

        assertTrue(creado.id() > 5,
                "El id deberia venir despues del seed, vino " + creado.id());
    }

    // ------------------------------------------------------------------ perfil

    /**
     * PUT /auth/profile contra la base real: cambia los cuatro campos, deja el
     * email como estaba aunque venga en el cuerpo, conserva el rol y mueve
     * updated_at, que la V1 declara pero nada actualizaba.
     *
     * <p>El alta de este mismo test es ademas la prueba de que mapear
     * updated_at no rompio el INSERT: si la columna fuera insertable, Hibernate
     * mandaria NULL y el alta chocaria contra el NOT NULL.
     */
    @Test
    void editarPerfilActualizaLaFilaYMueveUpdatedAt() throws Exception {
        String token = altaYLogin("perfil@flashdrop.cl", "+56944445555");
        Long id = jdbc.queryForObject(
                "select id from users where email = 'perfil@flashdrop.cl'", Long.class);
        // Se lleva a una fecha vieja para no depender de la resolucion del
        // reloj entre la JVM y el contenedor.
        jdbc.update("update users set updated_at = timestamptz '2020-01-01 00:00:00+00' where id = ?", id);

        mvc.perform(put("/auth/profile").header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("""
                                {"name":"Nico","lastName":"Leiva","phone":"+56 9 4444 6666",
                                 "photo":"https://img.flashdrop.cl/perfil.png",
                                 "email":"otro@flashdrop.cl"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nico"))
                .andExpect(jsonPath("$.phone").value("+56944446666"))
                .andExpect(jsonPath("$.email").value("perfil@flashdrop.cl"));

        var fila = jdbc.queryForMap("select name, last_name, phone, photo, email, "
                + "updated_at > timestamptz '2021-01-01 00:00:00+00' as movio "
                + "from users where id = ?", id);
        assertEquals("Nico", fila.get("name"));
        assertEquals("Leiva", fila.get("last_name"));
        assertEquals("+56944446666", fila.get("phone"));
        // F10: la foto ya no se cambia por PUT; un "photo" en el cuerpo se ignora.
        assertNull(fila.get("photo"));
        assertEquals("perfil@flashdrop.cl", fila.get("email"));
        assertEquals(true, fila.get("movio"), "updated_at no se actualizo");
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from user_has_roles where id_user = ?", Integer.class, id));
    }

    /** El telefono choca con el del usuario 1 del seed. La base lo rechaza, la
     *  respuesta es el 409 generico y la fila queda como estaba. */
    @Test
    void editarPerfilConElTelefonoDeOtroUsuarioDevuelve409() throws Exception {
        String token = altaYLogin("choque@flashdrop.cl", "+56955556666");

        mvc.perform(put("/auth/profile").header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("""
                                {"name":"Choque","lastName":"Test","phone":"+56911111111"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_ALREADY_EXISTS"));

        assertEquals("+56955556666", jdbc.queryForObject(
                "select phone from users where email = 'choque@flashdrop.cl'", String.class));
    }

    // ------------------------------------------------- recuperación de clave

    /** El UPDATE condicional es lo que hace de un solo uso al enlace. */
    @Test
    void elTokenDeRecuperacionSirveUnaSolaVezYRespetaElVencimiento() throws Exception {
        altaYLogin("recupera@flashdrop.cl", "+56977778888");
        Long id = jdbc.queryForObject(
                "select id from users where email = 'recupera@flashdrop.cl'", Long.class);
        Instant ahora = Instant.now();

        resetTokens.save(new PasswordResetToken(id, "hash-vigente", ahora.plus(Duration.ofMinutes(30))));
        resetTokens.save(new PasswordResetToken(id, "hash-vencido", ahora.minus(Duration.ofMinutes(1))));

        assertTrue(resetTokens.consume("hash-vencido", ahora).isEmpty());
        assertEquals(id, resetTokens.consume("hash-vigente", ahora).orElseThrow());
        assertTrue(resetTokens.consume("hash-vigente", ahora).isEmpty());
    }

    @Test
    void cambiarLaClaveReemplazaElHashYCierraLasSesiones() throws Exception {
        altaYLogin("cambia@flashdrop.cl", "+56966667777");
        Long id = jdbc.queryForObject(
                "select id from users where email = 'cambia@flashdrop.cl'", Long.class);

        credentials.updatePassword(id, "hash-nuevo");
        refreshTokens.revokeAllForUser(id);

        assertEquals("hash-nuevo", jdbc.queryForObject(
                "select password from login where id_users = ?", String.class, id));
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from refresh_tokens where user_id = ? and revoked = false",
                Integer.class, id));
    }

    private String altaYLogin(String email, String phone) throws Exception {
        mvc.perform(post("/auth/register").contentType("application/json")
                        .content("""
                                {"email":"%s","password":"Segura1234",
                                 "name":"Alta","lastName":"Test","phone":"%s"}
                                """.formatted(email, phone)))
                .andExpect(status().isCreated());

        String respuesta = mvc.perform(post("/auth/login").contentType("application/json")
                        .content("""
                                {"login":"%s","password":"Segura1234"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(respuesta, "$.accessToken");
    }
}
