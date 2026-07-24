# Secure Ticketing & Reservation API

Event platform: organizers publish events, customers reserve seats. Built to satisfy
three hard constraints from the case: **no overselling**, **idempotent reservation
requests**, **JWT-based RBAC**. Spring Boot 4.1 / Java 21, H2 in-memory (no external
services to stand up — see "Going to production" at the bottom for what changes there).

## Run it

```bash
mvn spring-boot:run
```
API on `http://localhost:8080`. Swagger UI: `http://localhost:8080/swagger-ui.html`
(use "Authorize" with `Bearer <accessToken>` after logging in). H2 console:
`http://localhost:8080/h2-console` (JDBC URL `jdbc:h2:mem:ticketing`).

```bash
mvn test
```
Unit test (JWT), integration tests (MockMvc + H2) per resource, an RBAC test suite,
and a concurrency test that fires 100 simultaneous reservation requests at a 50-seat
event and asserts exactly 50 succeed.

Import into IntelliJ by opening the folder directly — it detects the Maven `pom.xml`.

## Seed accounts

| Email | Password | Role |
|---|---|---|
| `admin@ticketing.dev` | `Admin123!` | ADMIN |
| `organizer@ticketing.dev` | `Organizer123!` | ORGANIZER |
| `customer@ticketing.dev` | `Customer123!` | CUSTOMER |

Recreated on every restart since H2 is in-memory. Log in via `POST /api/auth/login`.

## Auth flow

Two tokens: a 15-minute **access token** for API calls, a 7-day **refresh token** to
get a new one without logging in again.

```
POST /api/auth/register  {email, password, roles:["CUSTOMER"]}  -> tokens
POST /api/auth/login     {email, password}                      -> tokens
POST /api/auth/refresh   {refreshToken}                         -> new tokens
Authorization: Bearer <accessToken>   on every other request
```

Self-registration only accepts `CUSTOMER` — requesting `ADMIN`/`ORGANIZER` returns
`400`. Those accounts are provisioned out-of-band (seeded here for the case). This is
the one guard that exists specifically to stop the register endpoint from being a
privilege-escalation path.

## The three decisions that actually mattered

Everything else in this codebase is standard Spring Boot plumbing. These three are
where a wrong call would have broken a rubric requirement, so they're worth explaining
directly instead of leaving them to be reverse-engineered from the code.

**1. Oversell prevention: pessimistic lock, not optimistic.**
`Event` has `@Version` for lost-update protection on `PUT /events/{id}` (fine there —
two organizers editing the same event is rare and a retry is an acceptable response).
Reservation creation is different: it's a *check-then-act* sequence (sum active seats,
compare to capacity, insert), and optimistic locking only catches that race after the
fact, which under real concurrent load turns into a wall of client-visible retries.
`EventRepository.lockById` takes `SELECT ... FOR UPDATE` on the event row before
counting seats, so the whole sequence is serialized per event. `ReservationConcurrencyIT`
proves it: 100 concurrent requests, 50 seats, exactly 50 succeed. Cost: reservation
writes for the same event queue up under load — acceptable, because reservations are
rare relative to reads, and there's exactly one write pattern to protect (not many).

**2. Idempotency: one table, driven by a unique constraint — not a generic filter.**
`Idempotency-Key` semantics only apply to reservation creation per the spec, and what
"same request" means is genuinely business-specific (same key + same body = replay;
same key + different body = client error). A servlet filter intercepting all POSTs
would've had to special-case this endpoint anyway, so it's just a service called
explicitly from the controller. The unique constraint on `(key, endpoint)` does the
real work: two concurrent requests with the same brand-new key race to insert, one
wins, the other gets a clean `409` instead of the reservation being created twice.

**3. Where authorization logic lives.** *Role* checks (can a CUSTOMER hit this endpoint
at all) sit in `SecurityConfig` — declarative, one place to audit. *Ownership* checks
(is this organizer's event actually theirs) sit in the service layer, because they
need the loaded entity to compare `ownerId` against the caller — that doesn't fit
cleanly into a `@PreAuthorize` expression without a redundant lookup. Coarse-grained
authorization at the edge, fine-grained authorization where the data already is.

## What's intentionally minimal

- **Rate limiting** is an in-memory per-IP counter (`RateLimitFilter`). It satisfies
  the requirement for a single-instance deployment and nothing more — it does not
  coordinate across multiple app instances. Behind a load balancer, this becomes a
  Redis-backed counter; the interface (a servlet filter) wouldn't need to change.
- **Audit log** records actor, action, resource, and IP — not full request/response
  payloads. Enough to answer "who did what, when" without turning the audit table into
  a second copy of every request body.
- **No idempotency-key cleanup job.** Keys accumulate; a `@Scheduled` deletion by age
  would be a five-minute addition, left out because it's not exercised by anything in
  the case and I'd rather flag the gap than add an unrequested background job.
- **`User implements UserDetails` directly** rather than through an adapter class —
  there's only one identity source here, so the adapter would be indirection with
  no behavior of its own.

## API surface

| Method | Path | Access |
|---|---|---|
| POST | `/api/auth/register` \| `/login` \| `/refresh` | Public |
| POST | `/api/events` | ORGANIZER, ADMIN |
| PUT | `/api/events/{id}` | Owner or ADMIN |
| POST | `/api/events/{id}/publish` | Owner or ADMIN |
| GET | `/api/events?ownerId=` | ORGANIZER (own only), ADMIN (any) |
| GET | `/api/events/public?from=&to=&q=` | Public |
| POST | `/api/events/{id}/reservations` | CUSTOMER, ADMIN — requires `Idempotency-Key` |
| POST | `/api/reservations/{id}/confirm` \| `/cancel` | Reservation owner or ADMIN |
| GET | `/actuator/health` | Public |
| GET | `/actuator/**` | ADMIN |

All errors share one shape: `{timestamp, status, code, message, details[]}`.

## Going to production

Three things in this codebase are explicitly case-study shortcuts, not oversights:

1. **Database**: swap H2 for Postgres by changing `spring.datasource.*` and adding the
   Postgres driver — nothing else in the code depends on H2.
2. **Rate limiting**: move `RateLimitFilter`'s counter to Redis once there's more than
   one app instance.
3. **Refresh tokens aren't revocable.** A stolen refresh token is valid until it
   expires (7 days). A production version would track issued token IDs and support
   revoke-on-logout.

No pagination on event listing either — fine at case-study scale, would need
`Pageable` before real event volumes.
