# Delivery claim timeout (FD-157)

## Failure and cause

The 2026-12-10 B01 run returned nine 409s and one 503 for ten couriers
claiming FD-157. Delivery timed out reading Orders at 15:09:58.129 UTC;
Orders logged an assignment at 15:09:58.604 UTC, after that timeout.

Delivery holds a route transaction/row lock while delegating the claim to
Orders. Orders previously called Delivery again to resolve the courier.
Concurrent claim transactions can occupy the delivery connection pool,
including callers waiting for the same route lock. The callback then needs
a connection that the outer claims cannot release until Orders responds.
The local PostgreSQL integration test reproduces this resource wait; logs
alone do not establish the deployed pool size or exclude other delays.

## Change

- Delivery resolves the courier from the JWT and sends both `userId` (audit)
  and `deliveryPersonId` (resolved profile) to the existing internal endpoint.
- Orders uses the resolved profile without calling back into Delivery. The
  public endpoint is unchanged; callers cannot supply their own courier ID.
- The internal endpoint is still protected by `X-Internal-Api-Key`. Older
  internal callers without `deliveryPersonId` retain the legacy lookup.
- Route locks and the batch transaction remain in place. Route locks are
  acquired in order-ID order to avoid opposite-order batch locking.
- A replay by the same courier succeeds only for its complete, still-ready
  active batch. Other couriers, incomplete batches and already-picked-up
  orders remain conflicts. Replaying an already-assigned local route does
  not reopen completed/cancelled routes or reset its state/timestamp.

A timeout remains an uncertain result, not proof that Orders rolled back.
If Orders commits late but Delivery rolls back, replaying the original claim
repairs the local assignment. There is no new automatic reconciliation job
or blind retry loop: unresolved timeouts still require a retry/check. This
does not make two independent databases a distributed atomic transaction.

## Local verification

Use JDK 21. These commands use mocks and disposable local Testcontainers;
they do not access the deployed server or its databases.

```powershell
cd services
.\gradlew.bat :delivery-service:test
cd orders-service
.\mvnw.cmd verify
```

Focused regressions:

- `DeliveryClaimControllerTest`: resolved courier avoids the callback,
  legacy request remains supported, invalid resolved ID returns 400.
- `ClaimDeliveryOrdersUseCaseTest`: replay of the same ready batch, rejection
  of a subset or a replay after pickup, rejection of another courier.
- `ResolvedClaimConcurrencyIT`: real PostgreSQL, ten callers, one winner and nine
  conflicts, then replay without a Delivery lookup.
- `ClaimDeliveryCoordinationIT`: reproduces callback connection starvation;
  verifies ten claims with only two connections; verifies actual local
  transaction rollback and recovery after lost response/late remote commit.
  Orders itself is simulated in these Delivery integration tests.
- Adapter/HTTP contract tests verify both IDs on the wire, authentication
  header and preservation of upstream conflict/unavailability responses.

## Review and deployment

No migrations, gateway changes, server configuration changes or APK update
are required. Deploy **Orders first, then Delivery**: old Orders ignores the
new JSON field and would still perform the callback. A single PR containing
both services does not by itself guarantee workflow deployment order.

After reviewer approval and coordinated deployment, run a single normal
claim, then the three B01 rounds with new test orders. Each round must have
one confirmed winner, nine controlled conflicts, no 503 and matching order
and route ownership. Only then resume B02-B10. Local tests do not approve
the deployed server and are not the pending 100-user load test.
