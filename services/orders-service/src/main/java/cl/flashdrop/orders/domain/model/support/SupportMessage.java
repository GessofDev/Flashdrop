package cl.flashdrop.orders.domain.model.support;

import java.time.OffsetDateTime;

/** Un mensaje de la conversacion de un ticket. {@code author} es el userId (usuario) o el correo del agente. */
public record SupportMessage(Long id, Long ticketId, AuthorType authorType, String author, String body,
                             OffsetDateTime createdAt) {

    public enum AuthorType {
        USUARIO,
        SOPORTE
    }

    public static SupportMessage fromUser(Long ticketId, String userId, String body, OffsetDateTime now) {
        return new SupportMessage(null, ticketId, AuthorType.USUARIO, userId, body, now);
    }

    public static SupportMessage fromSupport(Long ticketId, String agent, String body, OffsetDateTime now) {
        return new SupportMessage(null, ticketId, AuthorType.SOPORTE, agent, body, now);
    }
}
