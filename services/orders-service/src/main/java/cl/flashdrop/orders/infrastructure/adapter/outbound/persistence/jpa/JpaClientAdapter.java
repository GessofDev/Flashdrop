package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.ClientInfo;
import cl.flashdrop.orders.domain.model.UserInfo;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.UserPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.ClientEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataClientRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Component
@Profile({"postgres", "default"})
@RequiredArgsConstructor
public class JpaClientAdapter implements ClientPort {

    private final SpringDataClientRepository clientRepository;
    private final UserPort userPort;

    @Override
    public Optional<UUID> findClientIdByUserId(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        long rawUserId = IdConverter.toLong(userId);
        log.debug("JpaClientAdapter: buscando client por userId={}", rawUserId);
        return clientRepository.findByUserId(rawUserId)
                .map(ClientEntity::getId)
                .map(IdConverter::toUuid);
    }

    @Override
    @Transactional
    public boolean anonymizeByUserId(UUID userId) {
        return clientRepository.anonymizeByUserId(IdConverter.toLong(userId)) > 0;
    }

    @Override
    @Transactional
    public UUID findOrCreateClientIdByUserId(UUID userId) {
        long rawUserId = IdConverter.toLong(userId);
        clientRepository.insertIfAbsent(rawUserId);
        return clientRepository.findByUserId(rawUserId)
                .map(ClientEntity::getId)
                .map(IdConverter::toUuid)
                .orElseThrow(() -> new IllegalStateException("No se pudo crear el perfil de cliente"));
    }

    @Override
    public Optional<UUID> findUserIdByClientId(UUID clientId) {
        if (clientId == null) {
            return Optional.empty();
        }
        return clientRepository.findById(IdConverter.toLong(clientId))
                .map(ClientEntity::getUserId)
                .map(IdConverter::toUuid);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UUID> findUserIdsByClientIds(Collection<UUID> clientIds) {
        if (clientIds == null || clientIds.isEmpty()) {
            return Map.of();
        }
        return clientRepository.findAllById(clientIds.stream().map(IdConverter::toLong).toList()).stream()
                .filter(client -> client.getUserId() != null)
                .collect(Collectors.toMap(client -> IdConverter.toUuid(client.getId()),
                        client -> IdConverter.toUuid(client.getUserId())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findClientIdsByUserIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        return clientRepository.findByUserIdIn(userIds.stream().map(IdConverter::toLong).toList()).stream()
                .map(client -> IdConverter.toUuid(client.getId())).toList();
    }

    @Override
    public Optional<ClientInfo> findClientById(UUID clientId) {
        if (clientId == null) {
            return Optional.empty();
        }
        long rawId = IdConverter.toLong(clientId);
        log.debug("JpaClientAdapter: buscando client por id={}", rawId);
        Optional<ClientEntity> clientOpt = clientRepository.findById(rawId);
        if (clientOpt.isEmpty()) {
            return Optional.empty();
        }
        ClientEntity entity = clientOpt.get();
        if (entity.getUserId() == null) {
            // Cliente anonimizado (cuenta eliminada): no hay datos personales que mostrar.
            return Optional.empty();
        }
        UUID userUuid = IdConverter.toUuid(entity.getUserId());
        Optional<UserInfo> user = userPort.findUserById(userUuid);

        return Optional.of(ClientInfo.builder()
                .clientId(clientId)
                .fullName(user.map(UserInfo::getFullName).orElse("Cliente"))
                .firstName(user.map(UserInfo::getFirstName).orElse(null))
                .lastName(user.map(UserInfo::getLastName).orElse(null))
                .email(user.map(UserInfo::getEmail).orElse(null))
                .phone(user.map(UserInfo::getPhone).orElse(null))
                .build());
    }
}
