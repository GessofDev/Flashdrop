package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.ClientInfo;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.UserInfo;
import cl.flashdrop.orders.domain.model.support.SupportOrderRow;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.SupportOrderSearchPort;
import cl.flashdrop.orders.domain.port.UserPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.exception.ExternalServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Buscador de pedidos del portal de soporte. {@code q} con la forma {@code FD-41} o {@code 41} busca por codigo;
 * cualquier otro texto busca por nombre del cliente en Auth. Los nombres de cliente y de comercio se piden por
 * pagina, no por fila, y si el servicio dueno no responde esos campos quedan en {@code null}: el agente igual ve
 * el pedido. La unica excepcion es buscar por nombre: sin Auth no hay forma de saber que pedidos buscar, y una
 * lista vacia pareceria "sin resultados" (503).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchSupportOrdersUseCase {

    public static final int MAX_SIZE = 50;
    static final int NAME_MIN = 2;
    static final int NAME_MAX = 60;
    /** Cuantos usuarios devuelve Auth para un nombre: el tope del contrato. */
    static final int USER_SEARCH_LIMIT = 50;
    private static final Pattern CODE = Pattern.compile("^(?:FD-)?(\\d{1,18})$", Pattern.CASE_INSENSITIVE);

    public record Criteria(String q, String status, OffsetDateTime from, OffsetDateTime to, Long restaurantId,
                           Long courierId, int page, int size) {
    }

    public record Item(SupportOrderRow row, String restaurantName, String clientName) {
    }

    public record Result(List<Item> items, int page, int size, long totalElements, int totalPages) {
    }

    private final SupportOrderSearchPort search;
    private final ClientPort clients;
    private final UserPort users;
    private final CatalogPort catalog;

    public Result execute(Criteria c) {
        if (c.size() < 1 || c.size() > MAX_SIZE) {
            throw new TicketValidationException("size debe estar entre 1 y " + MAX_SIZE);
        }
        if (c.page() < 0) {
            throw new TicketValidationException("page no puede ser negativa");
        }
        OrderStatus status = parseStatus(c.status());
        if (c.from() != null && c.to() != null && c.from().isAfter(c.to())) {
            throw new TicketValidationException("from no puede ser posterior a to");
        }
        requirePositive(c.restaurantId(), "restaurantId");
        requirePositive(c.courierId(), "courierId");

        UUID orderId = null;
        List<UUID> clientIds = null;
        String q = c.q() == null ? "" : c.q().strip();
        if (!q.isEmpty()) {
            Matcher code = CODE.matcher(q);
            if (code.matches()) {
                orderId = IdConverter.toUuid(parseCode(code.group(1)));
            } else {
                clientIds = clientsNamed(requireName(q));
                if (clientIds.isEmpty()) {
                    return new Result(List.of(), c.page(), c.size(), 0, 0);
                }
            }
        }

        var page = search.search(new SupportOrderSearchPort.Filter(orderId, status, c.from(), c.to(),
                c.restaurantId() == null ? null : IdConverter.toUuid(c.restaurantId()),
                c.courierId() == null ? null : IdConverter.toUuid(c.courierId()), clientIds), c.page(), c.size());

        Map<UUID, String> clientNames = clientNames(page.rows());
        Map<UUID, String> restaurantNames = restaurantNames(page.rows());
        List<Item> items = page.rows().stream().map(row -> new Item(row, restaurantNames.get(row.restaurantId()),
                clientNames.get(row.clientId()))).toList();
        long total = page.totalElements();
        return new Result(items, c.page(), c.size(), total, (int) Math.ceil((double) total / c.size()));
    }

    private List<UUID> clientsNamed(String name) {
        List<UUID> userIds;
        try {
            userIds = users.searchUserIdsByName(name, "Cliente", USER_SEARCH_LIMIT);
        } catch (ExternalServiceException e) {
            log.warn("Auth no respondio al buscar pedidos por nombre: {}", e.getMessage());
            throw new ExternalServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo buscar por nombre: Auth no responde. Intenta de nuevo.", e);
        }
        return userIds.isEmpty() ? List.of() : clients.findClientIdsByUserIds(userIds);
    }

    private Map<UUID, String> clientNames(List<SupportOrderRow> rows) {
        var clientIds = new LinkedHashSet<UUID>();
        rows.forEach(row -> clientIds.add(row.clientId()));
        Map<UUID, UUID> userByClient = clients.findUserIdsByClientIds(clientIds);
        if (userByClient.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UserInfo> found;
        try {
            found = users.findUsersByIds(userByClient.values());
        } catch (ExternalServiceException e) {
            log.warn("Auth no respondio con los nombres de los clientes: {}", e.getMessage());
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        userByClient.forEach((clientId, userId) -> {
            UserInfo user = found.get(userId);
            if (user != null) {
                String name = ClientInfo.builder().firstName(user.getFirstName()).lastName(user.getLastName()).build()
                        .supportName();
                if (name != null) {
                    names.put(clientId, name);
                }
            }
        });
        return names;
    }

    /** Un comercio por llamada. Si catalog falla no se insiste con los demas: cada intento puede esperar su plazo. */
    private Map<UUID, String> restaurantNames(List<SupportOrderRow> rows) {
        var restaurantIds = new LinkedHashSet<UUID>();
        rows.forEach(row -> restaurantIds.add(row.restaurantId()));
        Map<UUID, String> names = new HashMap<>();
        for (UUID id : restaurantIds) {
            try {
                catalog.findRestaurantById(id).ifPresent(restaurant -> names.put(id, restaurant.getName()));
            } catch (RuntimeException e) {
                log.warn("Catalog no respondio con el nombre de los comercios; quedan sin nombre: {}", e.getMessage());
                break;
            }
        }
        return names;
    }

    private static OrderStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OrderStatus.fromValue(raw.strip());
        } catch (IllegalArgumentException e) {
            throw new TicketValidationException("status no es un estado de pedido valido");
        }
    }

    private static long parseCode(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            throw new TicketValidationException("El codigo del pedido es demasiado largo");
        }
    }

    private static String requireName(String q) {
        if (q.length() < NAME_MIN || q.length() > NAME_MAX) {
            throw new TicketValidationException("q debe tener entre " + NAME_MIN + " y " + NAME_MAX + " caracteres");
        }
        for (int i = 0; i < q.length(); i++) {
            if (Character.isISOControl(q.charAt(i))) {
                throw new TicketValidationException("q contiene caracteres no permitidos");
            }
        }
        return q;
    }

    private static void requirePositive(Long id, String field) {
        if (id != null && id <= 0) {
            throw new TicketValidationException(field + " debe ser positivo");
        }
    }
}
