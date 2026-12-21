package com.flashdrop.auth;

import org.junit.jupiter.api.Test;
import com.flashdrop.auth.application.dto.TokenClaims;
import com.flashdrop.auth.application.port.inbound.ConfirmEmailChangeUseCase;
import com.flashdrop.auth.application.port.inbound.RequestEmailChangeUseCase;
import com.flashdrop.auth.application.port.outbound.AccountDeletionStore;
import com.flashdrop.auth.application.port.outbound.AccountSuspensionLog;
import com.flashdrop.auth.application.port.outbound.CredentialStore;
import com.flashdrop.auth.application.port.outbound.EmailChangeTokenStore;
import com.flashdrop.auth.application.port.outbound.PasswordResetTokenStore;
import com.flashdrop.auth.application.port.outbound.RefreshTokenStore;
import com.flashdrop.auth.application.port.outbound.RoleRepository;
import com.flashdrop.auth.application.port.outbound.TokenService;
import com.flashdrop.auth.application.port.outbound.TransactionalRunner;
import com.flashdrop.auth.application.port.outbound.UserRepository;
import com.flashdrop.auth.domain.model.User;
import com.flashdrop.auth.domain.valueobject.Email;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Arranca el contexto completo de Spring y verifica la cadena de filtros real.
 *
 * <p>Es el único test que ejercita el wiring de verdad: {@code UseCaseConfiguration},
 * {@code SecurityConfig} y el registro de {@code InternalApiKeyFilter}. Los demás
 * tests montan los controladores con {@code standaloneSetup}, que se saltea
 * Spring Security por completo — con ellos solos, un error de configuración de
 * rutas pasa desapercibido hasta que alguien levanta el servicio.
 *
 * <p>No abre conexiones: las propiedades de Supabase apuntan a un puerto muerto
 * y ningún caso de prueba llega a la capa de persistencia. Solo se verifican
 * rutas que resuelven dentro de los filtros.
 */
@SpringBootTest(properties = {
        "services.internal-api-key=clave-interna-de-prueba",
        "jwt.allow-ephemeral-key=true",
        // Este test verifica el cableado y la cadena de filtros, no la
        // persistencia: se desactiva el acceso a datos para que no necesite
        // ni base ni Docker. La persistencia real la cubre
        // AuthPostgresIntegrationTest.
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration,"
                // Las propiedades declaradas aca reemplazan a las de
                // application.yml, no se suman: hay que repetir la exclusion de
                // la autoconfiguracion de observabilidad (ver ObservabilityConfig).
                + "com.flashdrop.observability.config.ObservabilityAutoConfiguration"
})
@AutoConfigureMockMvc
@MockBean({UserRepository.class, CredentialStore.class, AccountSuspensionLog.class,
           RoleRepository.class, RefreshTokenStore.class, PasswordResetTokenStore.class,
           AccountDeletionStore.class, EmailChangeTokenStore.class, TransactionalRunner.class,
           RequestEmailChangeUseCase.class, ConfirmEmailChangeUseCase.class})
class ApplicationStartupTest {

    @Autowired
    MockMvc mvc;

    /** Emisor real de JWT, para no validar contra un caso de uso simulado. */
    @Autowired
    TokenService tokens;

    /** El @MockBean de la clase: sin base, lo que llega a persistencia se
     *  resuelve contra este doble. */
    @Autowired
    UserRepository users;

    /** Doble del puerto de credenciales: el validador de tokens consulta si la cuenta sigue activa (F5). */
    @Autowired
    CredentialStore credentials;

    /** Si algún bean no resuelve, este test falla antes que ningún otro. */
    @Test
    void elContextoArranca() {
        // El fallo se manifiesta en la inicializacion del contexto.
    }

    /**
     * El gateway consulta /health en cada ciclo de agregacion de estado.
     * Estaba cayendo en el denyAll de SecurityConfig y devolvia 403.
     */
    @Test
    void healthEsPublicoYResponde200() throws Exception {
        mvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("auth-service"))
                .andExpect(jsonPath("$.status").value("ok"));
    }

    /**
     * Verifica que InternalApiKeyFilter esté efectivamente montado en la cadena
     * real, no solo en el test de MockMvc standalone. Sin la cabecera no se
     * llega al controlador, asi que no se consulta la base.
     */
    @Test
    void endpointsInternosRechazanSinApiKey() throws Exception {
        mvc.perform(get("/api/internal/users/1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    /** Mismo control sobre la variante batch. */
    @Test
    void batchInternoRechazaSinApiKey() throws Exception {
        mvc.perform(get("/api/internal/users").param("ids", "1,2"))
                .andExpect(status().isForbidden());
    }

    /** Ruta no declarada en SecurityConfig: debe caer en el denyAll. */
    @Test
    void rutaDesconocidaQuedaDenegadaPorDefecto() throws Exception {
        mvc.perform(get("/una-ruta-que-no-existe"))
                .andExpect(status().is4xxClientError());
    }

    /**
     * Gap QA: comprobar sobre la cadena real que las rutas declaradas publicas
     * efectivamente lo son. Un permitAll mal escrito no se nota hasta que el
     * gateway o la app dejan de poder entrar.
     */
    @Test
    void lasRutasPublicasDeclaradasSonAlcanzables() throws Exception {
        // No se comprueba el codigo exacto sino que la peticion atraviese la
        // cadena de seguridad: lo que importa es que no responda 401 ni 403.
        for (String ruta : List.of("/auth/.well-known/jwks.json", "/health",
                                   "/actuator/health")) {
            mvc.perform(get(ruta))
                    .andExpect(result -> {
                        int codigo = result.getResponse().getStatus();
                        if (codigo == 401 || codigo == 403) {
                            throw new AssertionError(
                                    "La ruta publica " + ruta + " respondio " + codigo);
                        }
                    });
        }
    }

    /** Sin sesión: si faltaran en SecurityConfig, caerían en el denyAll. */
    @Test
    void lasRutasDeRecuperacionDeClaveSonPublicas() throws Exception {
        mvc.perform(post("/auth/password/forgot").contentType(APPLICATION_JSON)
                        .content("{\"email\":\"quien-sea@flashdrop.cl\"}"))
                .andExpect(status().isAccepted());
        mvc.perform(post("/auth/password/reset").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    /** El cambio de email recorre la cadena real: con JWT valido responde 202,
     *  sin token responde el controlador (401) y no el denyAll (403). */
    @Test
    void solicitarCambioDeEmailAtraviesaLaCadenaDeSeguridadConUnJwtReal() throws Exception {
        when(credentials.isUsable(1L)).thenReturn(true);
        String jwt = tokens.issue(new TokenClaims(1L, "cliente@demo.cl", List.of("Cliente")));

        mvc.perform(post("/auth/email/change-request").header("Authorization", "Bearer " + jwt)
                        .contentType(APPLICATION_JSON)
                        .content("{\"password\":\"Secret123\",\"newEmail\":\"nuevo@demo.cl\"}"))
                .andExpect(status().isAccepted());
    }

    @Test
    void solicitarCambioDeEmailSinTokenDevuelve401YNo403() throws Exception {
        mvc.perform(post("/auth/email/change-request").contentType(APPLICATION_JSON)
                        .content("{\"password\":\"Secret123\",\"newEmail\":\"nuevo@demo.cl\"}"))
                .andExpect(status().isUnauthorized());
    }

    /** El enlace llega por correo, sin sesion: la ruta tiene que ser publica
     *  o el usuario no podria confirmar el cambio. */
    @Test
    void confirmarCambioDeEmailEsPublicoYNo403() throws Exception {
        mvc.perform(post("/auth/email/confirm").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    /**
     * Gap QA: /auth/validate ejercitado con un JWT real emitido por el propio
     * servicio, no con un caso de uso simulado. Recorre la firma, el issuer y
     * la extraccion de claims de punta a punta.
     */
    @Test
    void validateAceptaUnJwtRealYDevuelveSusClaims() throws Exception {
        when(credentials.isUsable(42L)).thenReturn(true);
        String jwt = tokens.issue(new TokenClaims(42L, "real@flashdrop.cl", List.of("Cliente")));

        mvc.perform(get("/auth/validate").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(42))
                .andExpect(jsonPath("$.email").value("real@flashdrop.cl"))
                .andExpect(jsonPath("$.roles[0]").value("Cliente"));
    }

    /** F5: una cuenta inhabilitada o eliminada no valida aunque el token tenga firma vigente. */
    @Test
    void validateRechazaElTokenDeUnaCuentaInhabilitada() throws Exception {
        when(credentials.isUsable(43L)).thenReturn(false);
        String jwt = tokens.issue(new TokenClaims(43L, "baja@flashdrop.cl", List.of("Cliente")));

        mvc.perform(get("/auth/validate").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_INVALID"));
    }

    @Test
    void validateRechazaUnJwtManipulado() throws Exception {
        String jwt = tokens.issue(new TokenClaims(42L, "real@flashdrop.cl", List.of("Cliente")));
        String[] partes = jwt.split("\\.");
        char primero = partes[2].charAt(0);
        String manipulado = partes[0] + "." + partes[1] + "."
                + (primero == 'A' ? 'B' : 'A') + partes[2].substring(1);

        mvc.perform(get("/auth/validate").header("Authorization", "Bearer " + manipulado))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_INVALID"));
    }

    @Test
    void validateSinCabeceraDevuelve401() throws Exception {
        mvc.perform(get("/auth/validate"))
                .andExpect(status().isUnauthorized());
    }

    /**
     * PUT /auth/profile sobre la cadena real y con un JWT real. Es la prueba
     * de que SecurityConfig lo deja pasar: sin su permitAll, la peticion cae en
     * el denyAll del final con un 403 que no pasa por GlobalExceptionHandler.
     * Los tests del controlador no lo verian, porque usan standaloneSetup.
     */
    @Test
    void editarPerfilAtraviesaLaCadenaDeSeguridadConUnJwtReal() throws Exception {
        when(users.findById(1L)).thenReturn(Optional.of(new User(
                1L, new Email("cliente@demo.cl"), null, "Cliente", "Demo",
                "+56911111111", null, List.of(), Instant.now())));
        when(users.save(any())).thenAnswer(invocacion -> invocacion.getArgument(0));
        when(credentials.isUsable(1L)).thenReturn(true);
        String jwt = tokens.issue(new TokenClaims(1L, "cliente@demo.cl", List.of("Cliente")));

        mvc.perform(put("/auth/profile").header("Authorization", "Bearer " + jwt)
                        .contentType("application/json")
                        .content("""
                                {"name":"Nico","lastName":"Leiva","phone":"+56999998888"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nico"))
                .andExpect(jsonPath("$.email").value("cliente@demo.cl"));
    }

    /** Sin token responde el controlador (401), no el denyAll (403). */
    @Test
    void editarPerfilSinTokenDevuelve401YNo403() throws Exception {
        mvc.perform(put("/auth/profile").contentType("application/json")
                        .content("""
                                {"name":"Nico","lastName":"Leiva"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    /** Token real con la firma alterada: el PUT lo rechaza con 401 antes de
     *  tocar el perfil. Mismo control que ya cubre /auth/validate. */
    @Test
    void editarPerfilConJwtManipuladoDevuelve401() throws Exception {
        String jwt = tokens.issue(new TokenClaims(1L, "cliente@demo.cl", List.of("Cliente")));
        String[] partes = jwt.split("\\.");
        char primero = partes[2].charAt(0);
        String manipulado = partes[0] + "." + partes[1] + "."
                + (primero == 'A' ? 'B' : 'A') + partes[2].substring(1);

        mvc.perform(put("/auth/profile").header("Authorization", "Bearer " + manipulado)
                        .contentType("application/json")
                        .content("""
                                {"name":"Nico","lastName":"Leiva"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_INVALID"));
    }

    // ------------------------------------------------------------------ foto de perfil (F10)

    /** Sin token responde el controlador (401), no el denyAll (403), en los tres metodos. */
    @Test
    void fotoDePerfilSinTokenDevuelve401YNo403() throws Exception {
        mvc.perform(get("/auth/profile/photo")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/auth/profile/photo")).andExpect(status().isUnauthorized());
        mvc.perform(multipart("/auth/profile/photo")
                        .file(new MockMultipartFile("file", "f.jpg", "image/jpeg", new byte[] {1})))
                .andExpect(status().isUnauthorized());
    }

    /**
     * Con un JWT real la subida atraviesa la seguridad, el multipart y el procesador de
     * imagenes. Sin AUTH_PHOTO_STORAGE_ENABLED el almacenamiento no esta configurado: 503,
     * y el usuario no se toca.
     */
    @Test
    void subirFotoSinAlmacenamientoConfiguradoDevuelve503() throws Exception {
        when(users.findById(1L)).thenReturn(Optional.of(new User(
                1L, new Email("cliente@demo.cl"), null, "Cliente", "Demo",
                "+56911111111", null, List.of(), Instant.now())));
        when(credentials.isUsable(1L)).thenReturn(true);
        String jwt = tokens.issue(new TokenClaims(1L, "cliente@demo.cl", List.of("Cliente")));

        java.awt.image.BufferedImage image =
                new java.awt.image.BufferedImage(40, 40, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "jpeg", jpeg);

        mvc.perform(multipart("/auth/profile/photo")
                        .file(new MockMultipartFile("file", "f.jpg", "image/jpeg", jpeg.toByteArray()))
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        org.mockito.Mockito.verify(users, org.mockito.Mockito.never()).save(any());
    }

    /** Usuario sin foto: 404 a traves de la cadena real. */
    @Test
    void leerFotoDeUnUsuarioSinFotoDevuelve404() throws Exception {
        when(users.findById(1L)).thenReturn(Optional.of(new User(
                1L, new Email("cliente@demo.cl"), null, "Cliente", "Demo",
                "+56911111111", null, List.of(), Instant.now())));
        when(credentials.isUsable(1L)).thenReturn(true);
        String jwt = tokens.issue(new TokenClaims(1L, "cliente@demo.cl", List.of("Cliente")));

        mvc.perform(get("/auth/profile/photo").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AUTH_PHOTO_NOT_FOUND"));
    }
}
