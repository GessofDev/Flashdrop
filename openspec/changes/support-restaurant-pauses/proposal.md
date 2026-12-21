# Pausas de comercios por soporte

Implementa la parte de Javier del plan Portal de soporte 1.0, version 5
(17 de diciembre de 2026): catalog-service, contrato del dueno y comprobacion
del gateway. Flutter se entrega en un checkout separado.

La pausa es independiente de acceptingOrders. No modifica pedidos en curso,
pagos, usuarios, propietarios ni pantallas del portal. No anade comuna.
El portal sigue siendo responsable de autorizar a Supervision/Administracion;
el servicio exige la clave interna para todos estos endpoints.

Contrato completo en services/catalog-service/openapi.yaml. No se despliega
ni se ejecuta ninguna migracion en el servidor durante esta implementacion.
