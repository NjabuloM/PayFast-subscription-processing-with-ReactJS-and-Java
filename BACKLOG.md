# Modernization Backlog — PayFast Subscription Processing with React and Java

> **Status:** Proposed · **Last reviewed:** 2026-12-21  
> **Repository:** [NjabuloM/PayFast-subscription-processing-with-ReactJS-and-Java](https://github.com/NjabuloM/PayFast-subscription-processing-with-ReactJS-and-Java)  
> **Related article:** [Accept PayFast Subscription Payment with ReactJS and Java](https://njabulo.hashnode.dev/accept-payfast-subscription-payment-with-reactjs-and-java) (originally published in 2022)

## Purpose and scope

Modernize the existing educational demo so a reader can follow a **correct, secure, reproducible subscription checkout and payment-notification flow** using a maintained Java/Spring backend, React frontend, and PayFast. This is a reference implementation, **not** a production-ready billing platform.

PR #1 established the baseline: server-generated payment references, passphrase-safe checkout forms, monthly/annual plans, local and server-side ITN checks, persistence of notification history, and duplicate/replay protections for the demonstrated flow. The baseline CI passed **37 backend tests** and a **frontend production build**. These checks do **not** establish a successful real PayFast sandbox transaction or production security readiness.

### Guiding principles

- **Payment truth lives on the server.** A return URL or browser-side success message never activates a subscription; only independently validated PayFast notifications can do so.
- **Keep the domain small.** A modular monolith and hosted payment checkout are sufficient. No microservices, message broker, Kubernetes, or event-sourcing platform is required.
- **Secure by default.** Sandbox-first, no committed secrets, no exposed database console, and no configurable bypass of security checks in a public deployment.
- **Prefer explicit contracts and testable behaviour.** Prices, state transitions, API payloads, and error cases must be unambiguous.
- **Make the tutorial reproducible.** A reader should be able to clone, configure, build, test, run, and understand it without undocumented setup.
- **Keep upgrades reviewable.** Make one conceptual change per PR; preserve a working checkout contract and passing CI between steps.

### Priority and sizing legend

| Label | Meaning |
| --- | --- |
| **P0** | Required before recommending the updated demo as a current payment-integration reference |
| **P1** | Strongly recommended for the modernization release / updated article |
| **P2** | Useful improvement, may be deferred without misrepresenting the demo |
| **S / M / L** | Relative change size: small / medium / large; not a time estimate |

### Release gates

- **Gate A — secure and testable baseline:** PR #2 merged, all checks green, and a real sandbox checkout/ITN round-trip documented (or a clearly tracked blocker if PayFast credentials/infrastructure are unavailable).
- **Gate B — modern, reproducible sample:** PRs #3–#6 merged, both container builds verified, documented startup works from a clean clone, and persistence survives restart.
- **Gate C — publish:** PR #7 complete; article examples match `master`, sandbox evidence is current, and limitations are disclosed. **Do not present the integration as fully verified until the real sandbox test passes.**

---

## PR #2 — Harden checkout contracts and payment lifecycle (P0 · M)

**Goal:** Make the API and user journey honest, predictable, and safe before major framework migrations.

**Likely files:** `SpazaShopController.java`, `SubscriptionDTO.java`, `ShopService.java`, `PayFastProperties.java`, `frontend/src/routes/checkout/order-confirm.js`, `frontend/src/routes/payment/*`, `backend/src/test/**`.

### PAY-01 — Introduce explicit, validated checkout DTOs (P0 · M)

**Problem:** `/shop/newsstand/checkout` currently accepts `SubscriptionDTO`, which also declares server-owned fields (`reference`, `payFastToken`, `createDate`). `@CrossOrigin(origins = "*")` is applied at controller level.

**Work:**
- Introduce `CheckoutRequest` with only `magazineId`, `paymentFrequency`, `emailAddress`, and optional `firstName` / `lastName`.
- Use Bean Validation (`@Valid`, `@NotBlank`, `@Email`, positive ID, allowed frequency), with clear, stable 400 error bodies.
- Map accepted fields explicitly; never bind client input directly to payment/token/reference/status fields.
- Separate response types for checkout forms and subscription status; do not expose PayFast tokens.
- Remove or explicitly secure the legacy unauthenticated `/shop/newsstand/subscribe` endpoint, which can create subscriptions without initiating payment.
- Restrict CORS to configured frontend origins; avoid wildcard origins as the default.

**Acceptance criteria:**
- [ ] A valid checkout request returns the documented signed form without any merchant passphrase or PayFast token.
- [ ] Missing/invalid email, magazine ID, or frequency returns HTTP 400 with actionable field errors; nonexistent magazines return HTTP 404.
- [ ] Client-supplied `reference`, `payFastToken`, `status`, `amount`, or other server-owned fields cannot influence the persisted subscription or signed PayFast payload.
- [ ] The unauthenticated legacy subscribe route is removed, disabled, or protected; a regression test proves it cannot bypass normal checkout.
- [ ] CORS is controlled by environment-specific configuration; local frontend access works without permitting arbitrary origins by default.
- [ ] API contract tests cover success, validation errors, and tampering attempts.

### PAY-02 — Make payment confirmation an explicit stateful UI (P0 · M)

**Problem:** `frontend/src/routes/payment/success.js` and `failure.js` are placeholders. A browser redirect is not authoritative evidence of payment.

**Work:**
- Define a **read-only** subscription status lookup keyed by an opaque, unguessable identifier; return minimal public information without email, token, or other PII. Prefer a short-lived, scoped checkout status token if access restrictions are needed.
- Show `PENDING` / *Awaiting payment confirmation* after returning from PayFast; only show *Active* after the backend has processed a verified ITN.
- Clearly distinguish `FAILED`, `CANCELLED`, timeout/unknown, and network-error states. Allow a manual refresh; bounded polling is optional.
- Ensure a customer cannot cause activation by visiting or modifying a success URL.

**Acceptance criteria:**
- [ ] Visiting `/payment-success` without a verified ITN never displays a confirmed-paid/active state.
- [ ] A verified `COMPLETE` ITN makes the corresponding checkout show `ACTIVE` through the status API.
- [ ] Unknown or inaccessible checkout IDs do not disclose personal data or another customer's PayFast token.
- [ ] Delayed ITNs, failed requests, cancellation, and retry behaviour are visibly distinct and tested.
- [ ] React tests cover pending, active, failed, cancelled, and error UI states.

### PAY-03 — Fail safely on invalid merchant configuration and signing errors (P0 · S)

**Problem:** Missing PayFast settings can result in malformed forms; `generateCheckoutForm()` currently catches a signature exception and returns an empty field list.

**Work:**
- Validate all required PayFast settings for the active environment at startup or before checkout.
- Use a typed failure rather than returning an accepted response with empty checkout fields.
- Ensure secrets and complete signed payloads are not logged or returned to clients.

**Acceptance criteria:**
- [ ] Missing/invalid merchant configuration cannot yield HTTP 202 with an unusable form.
- [ ] Configuration failure is reported clearly to operators while client errors remain safe.
- [ ] Tests exercise absent settings and a simulated signing failure.
- [ ] No passphrase, token, or credential is written to application logs or API error responses.

### PAY-04 — Bound and validate inbound ITN requests (P1 · S)

**Problem:** The endpoint parses the raw form body into an ordered map but has no explicit request-size or field-count guardrails.

**Work:**
- Enforce a reasonable body-size limit, expected form content type, and maximum field count/length.
- Reject ambiguous duplicate parameter names rather than silently accepting the first value.
- Preserve required PayFast field ordering and encoding semantics; do not re-introduce `getParameterMap()` ordering assumptions.
- Review public-endpoint rate limiting without making legitimate PayFast retries fail unnecessarily.

**Acceptance criteria:**
- [ ] Malformed, oversized, duplicate-key, and incorrectly encoded ITN requests fail safely without unbounded allocation.
- [ ] A representative signed, URL-encoded fixture (including empty fields and special characters) still validates.
- [ ] Rejections do not log sensitive raw notification bodies.

**PR #2 definition of done:** contract and UI tests green, original checkout/ITN tests green, README documents updated API contracts, and no change relies on unverified browser-side payment status.

---

## Baseline validation — Real PayFast sandbox smoke test (P0 · M)

**Do this before large refactors, then repeat before publishing.** This is a manual/integration verification task, not an unconditional CI job requiring real credentials.

### PAY-05 — Verify an actual hosted checkout and ITN round-trip

**Work:**
- Obtain sandbox merchant credentials and a publicly reachable **HTTPS** `NOTIFY_URL` pointing at `/shop/payment/notification`.
- Keep signature, merchant-ID, source-IP, and PayFast server-validation checks enabled; if an external tunnel causes an IP-check problem, document and fix proxy trust rather than silently disabling verification in the published path.
- Exercise monthly and annual plans, initial successful payment, and the state visible in the UI.
- Where supported by sandbox behaviour, exercise cancellation and a subsequent or simulated recurring notification. Distinguish real PayFast events from local signed fixtures.
- Capture reproducible evidence **without** publishing credentials, customer information, tokens, or sensitive raw callbacks.

**Acceptance criteria:**
- [ ] PayFast accepts a signed checkout produced by this backend; the browser is redirected to the configured sandbox host.
- [ ] A real PayFast `COMPLETE` ITN passes all enabled validation steps, creates exactly one payment-history entry, and activates the correct subscription.
- [ ] Monthly and annual checkout parameters and displayed prices match what PayFast presents.
- [ ] The browser return alone leaves payment unconfirmed until verified server-side processing occurs.
- [ ] A repeated/late notification cannot duplicate a payment or re-activate a cancelled subscription in tested scenarios.
- [ ] A redacted test record lists configuration, steps, observable results, tested limitations, and date.

---

## PR #3 — Upgrade Java, Spring Boot, and backend conventions (P1 · L)

**Goal:** Replace Spring Boot 2.6.6 / Java 17-era dependencies and deprecated APIs without altering payment semantics.

### MOD-01 — Migrate to a supported Spring Boot release (P1 · L)

**Work:**
- Choose an explicitly documented target: a current supported Spring Boot **4.x** release with Java **21 or 25 LTS** (or justify a supported 3.x intermediate/final target based on dependency compatibility). Pin actual versions when implementing, not in this backlog.
- Follow official migration notes and use a working intermediate 3.x checkpoint when needed.
- Update `javax.persistence` / `javax.servlet` imports and dependencies to `jakarta.*`.
- Confirm JPA mappings, schema initialization, configuration binding, and request-body handling under the new runtime.
- Upgrade/replace incompatible test and utility libraries; remove obsolete direct dependencies where possible (e.g., Apache HttpClient 4.x if used only by tests).

**Acceptance criteria:**
- [ ] Backend builds from a clean checkout using the documented supported JDK and Maven versions.
- [ ] All existing checkout, signing, validation, billing-plan, and ITN tests pass without weakened assertions.
- [ ] Tests cover application startup and configuration properties with the new Spring Boot version.
- [ ] No `javax.persistence` / `javax.servlet` dependencies remain in application code after the migration.
- [ ] Migration decisions and breaking changes are recorded in the PR and README.

### MOD-02 — Strengthen backend coding and operational defaults (P1 · M)

**Work:**
- Use explicit injection and focused DTO mapping instead of broad reflection-based domain mapping for payment requests.
- Set `spring.jpa.open-in-view=false`; limit SQL logging to an opt-in local development profile.
- Keep the H2 console disabled by default, and disable HTTP debugging of credential-bearing requests.
- Use structured application errors and correlation IDs where helpful, without logging secrets.

**Acceptance criteria:**
- [ ] Startup has no unaddressed configuration/deprecation warnings relevant to correctness or security.
- [ ] Normal execution does not log SQL values, tokens, passphrases, or raw ITNs.
- [ ] A local development profile can enable explicitly documented debugging without changing safe defaults.
- [ ] Existing endpoints preserve their documented HTTP contracts.

**PR #3 definition of done:** backend CI runs on the chosen JDK, the Docker runtime can start the migrated application, and PayFast signatures/ITN validation retain regression coverage.

---

## PR #4 — Replace Create React App and simplify the UI (P1 · M)

**Goal:** Use a maintained frontend toolchain and make the payment journey easier to read and test.

### WEB-01 — Move to Vite and a supported React release (P1 · M)

**Work:**
- Replace `react-scripts` / Create React App with Vite and a supported React version (React 19 is the proposed target).
- Update JSX entry points, test setup, build scripts, asset references, and environment-variable conventions (`REACT_APP_*` → `VITE_*`, where applicable).
- Pin compatible Node/npm versions in local setup, CI, and Docker; do not rely on a floating `node:lts` tag for reproducibility.
- Preserve routing, catalogue browsing, plan selection, and checkout form submission.

**Acceptance criteria:**
- [ ] `npm ci`, `npm run dev`, `npm run build`, and the frontend test command work from a clean clone.
- [ ] API base URL is configurable for development and deployment without rebuilding server secrets into the client.
- [ ] The browser submits the backend-signed PayFast form unchanged; passphrases/tokens never enter the client bundle.
- [ ] Build output is served successfully by the documented production container or static hosting configuration.

### WEB-02 — Simplify asynchronous state and add meaningful tests (P1 · M)

**Work:**
- Prefer component state and a small data-fetching abstraction, or RTK Query if Redux is intentionally retained; remove Redux Saga if it provides no tutorial value.
- Convert remaining class components to function components when practical.
- Replace the scaffolded `renders learn react link` test with user-visible checkout behaviour tests.
- Cover loading, empty catalogue, error, billing-choice, submission, and status-confirmation states.

**Acceptance criteria:**
- [ ] No unused Redux/Saga providers, reducers, actions, or dependencies remain.
- [ ] Tests assert the monthly and annual amounts shown are backend-provided values; no client-side authoritative repricing occurs.
- [ ] Double-clicking checkout cannot initiate duplicate submissions from the same UI interaction.
- [ ] Failed API calls show usable recovery messages rather than leaving a spinner indefinitely.
- [ ] Frontend tests and production build pass on CI.

**PR #4 definition of done:** feature parity with the old frontend, all user paths tested at component level, and README includes Vite development instructions.

---

## PR #5 — Durable persistence and concurrency-safe payments (P0 for realistic deployment; P1 for article release · L)

**Goal:** Persist subscriptions across restarts and handle simultaneous or repeated notifications safely.

### DATA-01 — Introduce PostgreSQL and versioned migrations (P1 · L)

**Problem:** The current H2 URL is `jdbc:h2:mem:spazadb`; payment state disappears when the application stops.

**Work:**
- Add PostgreSQL to the development Compose stack and configure persistence through environment variables.
- Use Flyway for schema migrations; stop relying on `schema.sql`/`data.sql` to create or reset the live schema at startup.
- Use `DECIMAL` / `BigDecimal` for **all** currency values, including `Magazine.price` (currently `double` / SQL `DOUBLE`).
- Model uniqueness/indexes for subscription references and payment identifiers; store timestamps in a well-defined time zone (prefer UTC at the persistence boundary).
- Keep demo catalogue seed data repeatable and separate from real customer/payment data.
- If H2 is retained, isolate it as an explicitly ephemeral local profile.

**Acceptance criteria:**
- [ ] After checkout/ITN processing, restarting the backend and database containers preserves subscriptions and payment history.
- [ ] Running Flyway migrations repeatedly on a clean and existing development database succeeds without data loss.
- [ ] Schema contains precise monetary columns and unique/indexed identifiers suitable for the demonstrated queries.
- [ ] Tests include prices with decimals and confirm no floating-point conversion/rounding regression.
- [ ] CI can create a fresh database and run the same migrations used by the application.
- [ ] The README clearly labels H2 as ephemeral if it remains supported.

### DATA-02 — Make ITN recording idempotent under concurrency (P1 · M)

**Problem:** `existsByPfPaymentIdAndPaymentStatus()` runs before insert. Two simultaneous valid deliveries may both pass that check; the database unique constraint then rejects one.

**Work:**
- Treat the database uniqueness constraint as authoritative; handle duplicate-key conflicts as successful acknowledgments **after** verifying that the event belongs to the expected subscription and is consistent with already stored data.
- Preserve full validation for new events; don't let a deduplication shortcut skip mandatory trust checks for unrelated notification data.
- Define behaviour for missing `pf_payment_id`, unknown statuses, out-of-order recurring events, and late payments after cancellation.
- Separate payment-event history from subscription entitlement/status if the latter needs more nuanced semantics.

**Acceptance criteria:**
- [ ] Two concurrently delivered identical valid ITNs create one event and both result in an appropriate acknowledgment; neither yields an unhandled HTTP 500.
- [ ] A duplicate payment ID with an inconsistent reference or payload is not silently accepted as a legitimate event.
- [ ] An old `COMPLETE` event after `CANCELLED` cannot reactivate the subscription.
- [ ] Invalid signatures/amounts never create payment history or change subscription status.
- [ ] Integration tests exercise these cases against PostgreSQL (Testcontainers recommended), not just mocked repositories.

### DATA-03 — Make failure/recovery behaviour explicit (P2 · M)

**Work:**
- Document why a first-payment failure becomes `FAILED`, while a failed recurring charge does not immediately deactivate an `ACTIVE` subscription in the demo.
- Record malformed/rejected callbacks as safe, redacted operational signals without storing sensitive request bodies.
- Add an explicit strategy for transient PayFast validation outages (e.g., non-2xx response for retry, with monitoring) and persistent retry failures.

**Acceptance criteria:**
- [ ] Tests cover `PENDING → ACTIVE`, `PENDING → FAILED`, cancellation, recurring-payment failure, duplicate delivery, and validation-service timeout.
- [ ] Callback retries do not create duplicate payment records or corrupt status.
- [ ] Documented rules match what a customer sees; unsupported subscription lifecycle features are not implied to exist.

**PR #5 definition of done:** persistence survives restart, migrations and concurrency tests pass, and the database is private to the Compose network unless local inspection is deliberately enabled.

---

## PR #6 — Containers, CI, and supply-chain security (P1 · M)

**Goal:** Make builds reproducible and surface dependency or deployment hazards early.

### OPS-01 — Refresh and harden container images (P1 · M)

**Work:**
- Replace `openjdk:17.0.1-jdk-slim` and `nginx:1.13-alpine` with maintained Java runtime / web-server images.
- Pin image versions (and optionally digests) instead of floating `node:lts` for CI reproducibility; provide a routine for updates.
- Keep build and runtime stages separate; run the Java application without root privileges where supported.
- Fix `frontend` volume paths (`/code` vs `/project/node_modules`), remove unrelated exposed MySQL ports, and expose only required ports.
- Add health checks and a useful `.dockerignore`; avoid copying development credentials into images.

**Acceptance criteria:**
- [ ] `docker compose build` and `docker compose up --build` work from a clean clone with documented local settings.
- [ ] Both development and production frontend builds are exercised or intentionally documented as separate targets.
- [ ] Java and frontend runtime images are supported, updated, and explicitly versioned.
- [ ] Container inspection shows no embedded PayFast secrets, unnecessary privileged access, or irrelevant exposed ports.
- [ ] The startup guide explains network ports, database volume, health checks, and teardown behaviour.

### OPS-02 — Add dependency and security automation (P1 · M)

**Work:**
- Configure Dependabot or Renovate for Maven, npm, Docker base images, and GitHub Actions.
- Add reasonable automated dependency-vulnerability checks and secret scanning; consider container scanning for published images.
- Keep backend tests and frontend build mandatory in CI, and add frontend unit tests and PostgreSQL integration tests as they land.
- Grant workflow tokens the minimum required permissions and pin third-party actions to trusted versions or commit SHAs.

**Acceptance criteria:**
- [ ] Dependency-update PRs can be created automatically with predictable grouping and cadence.
- [ ] CI detects an intentionally introduced test failure, build failure, and a known vulnerable dependency in a controlled check/test setup.
- [ ] No secrets or payment credentials are required for normal PR CI.
- [ ] CI runs on pull requests and reports failures unambiguously; security exceptions, if any, are documented and scoped.
- [ ] The README documents how to execute applicable checks locally.

**PR #6 definition of done:** clean rebuild verified, runtime configuration reviewed, and dependency maintenance has an owner or automated cadence.

---

## PR #7 — Documentation, architecture, and article refresh (P0 for publishing · M)

**Goal:** Turn the improved implementation into an accurate, reproducible learning resource.

### DOC-01 — Rewrite the README as a runbook (P1 · M)

**Work:**
- Include prerequisites; supported Java/Node/Docker versions; an `.env.example`; required vs optional PayFast settings; and step-by-step startup, testing, and teardown commands.
- Clearly differentiate sandbox credentials, publicly reachable callback URLs, frontend return URLs, local H2 mode (if retained), and PostgreSQL storage.
- Explain how to configure a tunnel/reverse proxy *without* bypassing signature, merchant, source-IP, or server validation in the recommended path.
- Add a troubleshooting section for invalid signatures, unreachable notifications, wrong `merchant_id`, missing callbacks, and database migration failures.

**Acceptance criteria:**
- [ ] A reader with only the README and sandbox credentials can build and start the demo from a clean clone.
- [ ] No required setting is undocumented and no example contains a real secret.
- [ ] All commands and referenced paths are checked against the merged codebase.
- [ ] Running the sample and shutting it down does not unexpectedly erase persistent payment data; any reset command is explicit.

### DOC-02 — Add a C4/sequence view of the payment integration (P1 · S)

**Work:**
- Add a simple system-context/container diagram and a checkout-to-ITN sequence diagram (Mermaid is sufficient).
- Identify the browser, Java API, database, PayFast checkout, PayFast ITN callback, and external validation request.
- Make the trust boundaries and the source of truth for subscription status visible.

**Acceptance criteria:**
- [ ] Diagram arrows correspond to actual HTTP requests and callbacks in the repository.
- [ ] Browser redirect and PayFast-to-backend ITN are shown as separate paths.
- [ ] The diagram explains pending, active, failed, and cancelled states without claiming the browser can verify payment.

### DOC-03 — Revise the 2022 Hashnode article (P0 for publishing · M)

**Work:**
- Update the article to reflect the merged implementation and current, supported stack; include a dated update note and link to an appropriate repository tag/commit.
- Replace the original no-op ITN callback and hardcoded checkout URL examples with current patterns.
- Explain server-calculated subscription plans, signed hidden fields, ITN security checks, idempotency, persistence, and browser-return-vs-confirmation semantics.
- Show a **redacted, real sandbox** verification walkthrough; distinguish sandbox observations from locally simulated tests.
- Include a concise *demo limitations* section (no authentication/account management, refunds, proration, reconciliation service, customer-facing cancellation management, etc.).

**Acceptance criteria:**
- [ ] Every published code snippet compiles or corresponds to tested source on the linked commit/tag.
- [ ] The article never advises disabling security validation as a default workaround.
- [ ] Annual/monthly billing examples match server-side amount, frequency, and cycle semantics.
- [ ] The tutorial explicitly states that return URLs are not authoritative payment confirmation.
- [ ] The updated article links to the README and the sandbox test evidence (redacted).
- [ ] A final editorial pass checks provider terminology, API URLs, images/screenshots, and publication/update dates.

**PR #7 definition of done:** repo docs are merged, diagrams render, publication-ready article is reviewed, and Gate C is met.

---

## Optional follow-ups — Deliberately outside the core tutorial

| ID | Item | When it becomes worthwhile | Acceptance criteria / boundary |
| --- | --- | --- | --- |
| **OPT-01 (P2)** | Subscription management using PayFast's recurring API | If the article becomes a multi-part tutorial | Demonstrate a securely authenticated fetch/cancel flow; tests mock external API and clearly distinguish merchant-initiated cancellation from incoming ITN. |
| **OPT-02 (P2)** | Authenticated “My subscriptions” page | If customer accounts are introduced | A customer can only access their own subscription; no token/PII exposed through untrusted IDs. |
| **OPT-03 (P2)** | Reconciliation and operational monitoring | If readers deploy beyond a sandbox | Missing/failed ITNs can be detected and investigated with redacted logs, IDs, metrics, and a documented replay/reconciliation policy. |
| **OPT-04 (P2)** | Additional payment scenarios | If expanding billing features | Explicitly scope refunds, prorations, cancellations, expiries and charge disputes; avoid presenting unimplemented behaviour as supported. |
| **OPT-05 (P2)** | Accessibility and usability polish | After core checkout is trustworthy | Keyboard-only plan selection and error handling work; forms use labels, meaningful feedback and accessible status updates. |

**Non-goals for this modernization:** Kafka/Redpanda/RabbitMQ, distributed transactions, separate microservices, multi-merchant billing, production identity infrastructure, full invoicing/tax support, and custom card handling. Payment details should continue to be handled through PayFast's hosted flow.

---

## Cross-cutting test matrix

The items above should collectively cover the following scenarios; this table is a checklist for the modernization release, not a claim that they all pass today.

| Scenario | Expected result | Primary owner |
| --- | --- | --- |
| Valid monthly/annual checkout | Correct signed amount, frequency, cycle count, reference; passphrase absent | PR #2 / #3 |
| Missing/invalid customer input | 400 with stable field errors; no subscription or payment side effects | PR #2 |
| Client tries to set price/token/reference/status | Server ignores or rejects tampered fields | PR #2 |
| Browser returns before ITN | UI remains pending, not paid | PR #2 / #4 |
| Forged ITN / wrong merchant / wrong amount | Rejected; no history/status update | PR #2 / #5 |
| ITN with unusual encoding or empty fields | Signature verified against correct field order and encoding | PR #2 |
| Valid `CANCELLED` ITN with no amount | Cancellation recorded without requiring a payment amount | PR #5 |
| Identical ITN sent twice or concurrently | One persisted event, appropriate acknowledgement for both deliveries | PR #5 |
| Old `COMPLETE` ITN after cancellation | History/rules preserved; not reactivated | PR #5 |
| External PayFast validation timeout | Safe error, retry path, no false activation | PR #5 |
| Backend/database restart | Persisted payment and subscription records remain intact | PR #5 |
| Fresh clone and container startup | Both services and database start with documented configuration | PR #6 / #7 |
| Real PayFast sandbox checkout + ITN | Complete and documented end-to-end flow with security checks enabled | PAY-05 / PR #7 |

## Definition of done for every PR

- [ ] Linked backlog IDs and the scope of the PR are identified; unplanned work is either explicitly justified or split out.
- [ ] At least one test proves the intended change and one negative/edge case covers its failure mode where appropriate.
- [ ] CI is green for backend tests, frontend tests/build, and any new integration/security checks relevant to the change.
- [ ] Configuration changes have safe defaults, an updated `.env.example`/README, and no committed secrets.
- [ ] Public API and payment semantics are backward-compatible or the breaking change is documented with a migration path.
- [ ] Error paths avoid silent success, sensitive-data leakage, and inconsistent subscription state.
- [ ] Documentation and diagrams affected by the change are updated; the PR explicitly lists what was **not** tested.
- [ ] Changes are reviewed with particular attention to payment amount, signature generation, ITN validation, idempotency and status transitions.

## Suggested execution order

1. **PAY-05 (baseline sandbox smoke test)** and **PR #2** — establish real behaviour, close API/security gaps.
2. **PR #3** — migrate the backend while the existing tests still provide a stable reference.
3. **PR #4** — replace CRA and improve UI/test coverage without changing payment semantics.
4. **PR #5** — introduce durable persistence and concurrency-safe event processing; promote this earlier if deploying beyond local development.
5. **PR #6** — harden containers and CI; lightweight dependency scanning can start earlier in parallel.
6. **Repeat PAY-05**, then **PR #7** — capture accurate evidence and publish documentation that matches `master`.

> **Publication rule:** The sample is not described as *end-to-end PayFast verified* until a successful real sandbox ITN has been observed and the evidence recorded. An all-green local/mock test suite is necessary but not sufficient.
