# Rate limit: token buckets per client (spec decision D8)

Spec: `docs/superpowers/specs/2026-12-13-analyse-sg-hdb-design.md`, section 10.1, D8.

## Settings

- `app.rate-limit.enabled` (default `true`)
- `app.rate-limit.requests-per-minute` (default `60`): capacity and refill for `/api/**` except `/api/ask`
- `app.rate-limit.ask-per-minute` (default `5`): capacity and refill for `POST /api/ask`

Bound by a `RateLimitProperties` record in the root package (same pattern as `SecurityProperties`).

## Tasks, each test first

1. **TokenBucket** (pure, takes a `Clock`): `tryConsume()` takes one token; refills at `perMinute / 60` tokens a second up
   to capacity; `secondsUntilToken()` for `Retry-After`. Tests: burst then refusal; refill after elapsed time; never above
   capacity; `Retry-After` is at least 1 second.
2. **ClientKey**: the client address from `X-Forwarded-For` (last entry) or the remote address. Tests: last entry wins
   over spoofed earlier entries; no header uses the remote address.
3. **RateLimitFilter** (`OncePerRequestFilter`, `/api/**`, exempts `/actuator/**`): two bucket sets (general and ask),
   keyed by client. Over the limit: `429`, `Retry-After`, problem JSON. Idle buckets removed when the map exceeds 10,000.
   Tests: 429 after the burst; `Retry-After` header; ask limit stricter than the general one; health exempt; disabled
   setting turns it off; a different client is not affected.
4. **Wiring and the cluster**: properties in `application.yml`; tests run with the default settings; then the usual
   build, deploy and live check.
