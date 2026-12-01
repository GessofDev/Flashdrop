package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** V16: al desplegar no se cancelan ni se devuelven de golpe los pedidos antiguos. */
class StoreTimeoutMigrationTest {

    @Test
    void losPedidosAntiguosQuedanSinPlazoYSusCierresSinDevolucionAutomatica() throws Exception {
        try (PostgreSQLContainer<?> db = new PostgreSQLContainer<>(DockerImageName.parse("postgres:15-alpine"))
                .withDatabaseName("orders_v16").withUsername("orders_app").withPassword("orders_app_pass")) {
            db.start();
            flyway(db, "15").migrate();
            try (Connection c = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                 Statement s = c.createStatement()) {
                s.execute("INSERT INTO client(user_id) VALUES (1001)");
                for (String status : new String[] {"Nuevo pedido", "Cancelado", "Rechazado", "Listo para retiro"}) {
                    s.execute("INSERT INTO orders(client_id, restaurant_id, status, address, subtotal, delivery_fee, "
                            + "total, payment_method, store_response_due_at) VALUES (1, 7, '" + status
                            + "', 'Av. Antigua 1', 5000, 2500, 7500, 'Tarjeta', now() - interval '1 day')");
                }
                s.execute("INSERT INTO payments(order_id, provider, provider_tx_id, amount, status) "
                        + "SELECT id, 'fake', 'tx-' || id, 7500, 'APROBADO' FROM orders");
            }

            flyway(db, null).migrate();

            try (Connection c = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                 Statement s = c.createStatement()) {
                assertEquals(0, count(s, "SELECT count(*) FROM orders WHERE status = 'Nuevo pedido' "
                        + "AND store_response_due_at IS NOT NULL"));
                // Cerrados antes: fuera. Abiertos: entran si mas adelante se cancelan.
                assertEquals(0, count(s, "SELECT count(*) FROM payments p JOIN orders o ON o.id = p.order_id "
                        + "WHERE o.status IN ('Cancelado', 'Rechazado') AND p.auto_refund"));
                assertEquals(2, count(s, "SELECT count(*) FROM payments WHERE auto_refund"));
                s.execute("INSERT INTO payments(order_id, provider, provider_tx_id, amount, status) "
                        + "VALUES (1, 'fake', 'tx-nuevo', 7500, 'PENDIENTE')");
                assertEquals(3, count(s, "SELECT count(*) FROM payments WHERE auto_refund"));
            }
        }
    }

    private static Flyway flyway(PostgreSQLContainer<?> db, String target) {
        var cfg = Flyway.configure()
                .dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
                .locations("classpath:db/migration");
        if (target != null) {
            cfg.target(target);
        }
        return cfg.load();
    }

    private static int count(Statement s, String sql) throws Exception {
        try (ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
