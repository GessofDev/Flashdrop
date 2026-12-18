package com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.entity;

import java.time.Instant;
import jakarta.persistence.*;

/** Tabla `login`. Credenciales de acceso: el password es siempre un hash
 *  bcrypt, nunca texto plano. */
@Entity
@Table(name = "login")
public class LoginEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "login", nullable = false, unique = true)
    private String login;

    @Column(nullable = false)
    private String password;

    @Column(name = "id_users", nullable = false, unique = true)
    private Long userId;

    /** 1 = ACTIVE, 0 = INACTIVE. Se conserva el entero del esquema original. */
    @Column(nullable = false)
    private Integer status;

    /** Suspensión por soporte. Solo se escribe con consultas puntuales (suspend/reactivate),
     *  nunca al guardar la entidad completa, para no borrar una suspensión por accidente. */
    @Column(name = "suspended_at", insertable = false, updatable = false)
    private Instant suspendedAt;

    @Column(name = "suspended_reason", insertable = false, updatable = false)
    private String suspendedReason;

    @Column(name = "suspended_by", insertable = false, updatable = false)
    private String suspendedBy;

    protected LoginEntity() { }

    public LoginEntity(Long id, String login, String password, Long userId, Integer status) {
        this.id = id;
        this.login = login;
        this.password = password;
        this.userId = userId;
        this.status = status;
    }

    public Long getId() { return id; }
    public String getLogin() { return login; }
    public String getPassword() { return password; }
    public Long getUserId() { return userId; }
    public Integer getStatus() { return status; }
    public Instant getSuspendedAt() { return suspendedAt; }
    public String getSuspendedReason() { return suspendedReason; }
    public String getSuspendedBy() { return suspendedBy; }
}
