package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository;

import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.SupportMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

@Repository
public interface SpringDataSupportMessageRepository extends JpaRepository<SupportMessageEntity, Long> {

    List<SupportMessageEntity> findByTicketIdOrderByIdAsc(Long ticketId);

    long countByTicketIdAndAuthorTypeAndCreatedAtAfter(Long ticketId, String authorType, OffsetDateTime since);

    /** Mensajes que escribio el usuario (author = su userId) en sus propios tickets. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE SupportMessageEntity m SET m.body = :placeholder WHERE m.authorType = 'USUARIO' "
            + "AND m.author = :author AND m.body <> :placeholder")
    int anonymizeUserMessages(@Param("author") String author, @Param("placeholder") String placeholder);

    /** Retencion: todo el texto de esos tickets, tambien el de soporte (puede citar datos del usuario). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE SupportMessageEntity m SET m.body = :placeholder WHERE m.ticketId IN :ticketIds")
    int anonymizeByTicketIds(@Param("ticketIds") List<Long> ticketIds, @Param("placeholder") String placeholder);
}
