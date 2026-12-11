# Remediation Conventions

These rules make sure many agents across many sessions fix things **the same way**. If a task's
instructions conflict with this file, this file wins unless the task explicitly says otherwise. To change
a convention, add a row to the *Decisions log* at the bottom. Don't diverge quietly.

Stack constraints: **Java 8 source level**, Servlet 3.1 / JSP / JSTL 1.2, Tomcat, SQL Server, NetBeans Ant
project (no Maven). Keep new code in the existing packages and naming style: `Controller`, `Model.DAO`,
`Model.DTO`, `Model.Service`, `Utils`, `Filter`.

---

## 1. Configuration and secrets (T0.2)

- All secrets and environment-dependent values come from **`Utils.AppConfig`**. Nothing else reads env vars or literals.
- Lookup order: environment variable → JVM system property → properties file at
  `%USERPROFILE%\.aistudyhub\app.properties` (overridable with the env var `AISTUDYHUB_CONFIG`).
  The properties file lives **outside the repo**. `docs/remediation/app.properties.example` lists every key.
- Key naming: `UPPER_SNAKE` (e.g. `DB_URL`, `DB_USER`, `DB_PASSWORD`, `SMTP_USER`, `SMTP_PASSWORD`,
  `GEMINI_API_KEY`, `STORAGE_DIR`).
- `AppConfig.require("KEY")` throws `IllegalStateException("Missing required config: KEY")` → **fail closed**.
  `AppConfig.get("KEY", "default")` is only for non-secret values with a documented safe default.
- Booleans are parsed by **one** method, `AppConfig.getBoolean(key, default)` (accepts `true/false` only, case-insensitive; anything else throws).
- Required keys are validated once at startup (in a `ServletContextListener`), and the failure message names the key.

## 2. Authentication and authorization (Phase 1)

### 2.1 One gate, default-deny
- `Filter.AuthFilter` is the **only** place that decides "must be logged in" / "must be admin" per path.
- It must be registered in `web.xml`, not by annotation, so its order is defined:
  `SessionSyncFilter` first, then `AuthFilter`, then `CsrfFilter`.
- Dispatcher types are `REQUEST` **and** `FORWARD`. `MainController` forwards to other servlets, so a REQUEST-only filter
  would see `/MainController` and miss the real target. On FORWARD, `request.getServletPath()` returns the forward target.
- Paths are classified in three explicit lists (public, admin-only, authenticated), kept in one constants class.
  **Anything not listed counts as "authenticated".** The default is never "public".
- When access is denied:
  - Page request, not logged in: redirect to `login.jsp`.
  - Page request, logged in but not admin: respond `403`.
  - JSON/AJAX endpoint: respond `401` or `403` with the JSON envelope (§6).

### 2.2 One permission module
- `Utils.Access` holds the helpers. Controllers use these and never re-implement them:
  - `Integer Access.currentUserId(HttpServletRequest)` returns `null` if there is no session.
  - `boolean Access.isAdmin(HttpServletRequest)`
- `Model.Service.DocumentAccess` holds document-level decisions **in one place**:
  - `canView(Document d, Integer viewerId)`: owner, PUBLIC, or FRIENDS_ONLY **with** an ACCEPTED friendship. Admins can view everything.
  - `canEdit(Document d, Integer userId)`: owner only. Admins edit through admin endpoints.
  - Every place that serves or acts on a document calls these: `viewDoc`, `viewPublicPage`, `downloadDoc`,
    `toggleBookmark`, the ChatBot `VIEW/` command, and `createReport`.
- Never trust a user id, owner id or role from the request. The acting user comes **only** from `session.userId`.

### 2.3 Ownership enforced in SQL
- Every UPDATE or DELETE on user-owned rows includes the owner in the WHERE clause, and the code checks the affected row count:
  ```java
  String sql = "UPDATE documents SET title = ?, ... WHERE document_id = ? AND user_id = ?";
  int rows = ps.executeUpdate();
  return rows == 1;   // 0 => not found OR not yours; treat both as not-found
  ```
- Add a new owner-scoped DAO method, e.g. `updateDocumentInfoForOwner(docId, userId, ...)`, instead of changing the
  signature of an unscoped one that admin code still uses. Then remove the unscoped one when nothing calls it.
- Respond to "exists but isn't yours" exactly like "doesn't exist": the existing `error=not_found` redirect or a 404.
  Never say "forbidden" for another user's private resource, because that leaks that it exists.

### 2.4 Stateful flows
- Check both "does this row exist for this caller?" **and** "is this the expected next transition?" in the SQL itself.
  Example: `UPDATE friendships SET status='ACCEPTED' WHERE requester_id=? AND addressee_id=? AND status='PENDING'`,
  where the caller is the **addressee**.

## 3. Output encoding (T3.1)

| Context | Do this |
|---|---|
| JSP EL in HTML body/attribute | `${fn:escapeXml(doc.title)}` with `<%@taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions"%>` (or `<c:out value="${...}"/>`) |
| Scriptlet in HTML | `<%= Utils.Html.esc(doc.getTitle()) %>`. `Html.esc` escapes `& < > " '` |
| Value needed by JavaScript | Put it in an escaped `data-*` attribute and read `el.dataset.x`. **Never** interpolate into `onclick='...'` or `<script>` |
| Server → JS JSON | Build with Gson (`new Gson().toJson(obj)`), never string concatenation |
| Client-side DOM building | Use `textContent` / `createElement`. If a template must use `innerHTML`, wrap every value with `escapeHtml()` from `web/js/security.js`, which is defined once |
| Markdown from the bot | `DOMPurify.sanitize(marked.parse(text))`. Pin exact CDN versions and add SRI hashes |
| HTML email | Pass interpolated user values through `Html.esc` |

Escape on **output**. Don't HTML-escape before storing in the DB.

Pinned browser libraries (T3.1a; both SRI hashes were computed from the jsDelivr files, `sha384`). DOMPurify is 3.5.0 on purpose: 3.1.x–3.3.x carry published XSS advisories that affect the default `sanitize(string)` call. Re-check the advisories before bumping either pin:

```html
<script src="${pageContext.request.contextPath}/js/security.js"></script>   <%-- escapeHtml(), renderMarkdown() --%>
<script src="https://cdn.jsdelivr.net/npm/marked@12.0.2/marked.min.js"
        integrity="sha384-/TQbtLCAerC3jgaim+N78RZSDYV7ryeoBCVqTuzRrFec2akfBkHS7ACQ3PQhvMVi" crossorigin="anonymous"></script>
<script src="https://cdn.jsdelivr.net/npm/dompurify@3.5.0/dist/purify.min.js"
        integrity="sha384-DOUwTXbuiiQxlONuue5N42674XXDfjIJ/LTPtJMZ2ZV1Ir4NRQ3OnM/yM505YQAc" crossorigin="anonymous"></script>
```

`renderMarkdown(text)` (in `security.js`) returns `DOMPurify.sanitize(marked.parse(text))`, and falls back to escaped plain text if either library failed to load. Never call `marked` on its own.

## 4. CSRF and HTTP methods (T3.2)

- Use a synchronizer token: `session.csrfToken` (32 random bytes from `SecureRandom`, Base64url), created on first use (`Utils.Csrf.token(session)`), renewed at login.
- Every page includes `<%@ include file="/WEB-INF/jspf/csrf_head.jspf" %>` before `</head>`: it prints `<meta name="csrf-token" content="...">` and loads `web/js/csrf.js`. **The script, not each form, adds the token** (decision D-20): a hidden `_csrf` input to every `method="post"` form at submit time (and `_csrf` on the action URL of multipart forms), the header `X-CSRF-Token` to every non-GET `fetch`, and it turns `<a data-post [data-confirm="..."]>` into a POST. A form written by hand without that script would not work, so do not remove the include.
- `Filter.CsrfFilter` rejects any POST without a valid token (constant-time compare) with **403** (JSON envelope for AJAX, plain text for the chat endpoint).
- **GET must never change state.** `Utils.Csrf.MUTATING_ACTIONS` is the one list of state-changing actions; a GET/HEAD to one of them answers `405` with `Allow: POST`. Add every new write action to it. (`downloadDoc` still bumps a counter on GET; that is a statistic, not a state change that matters, and is left.)

## 5. Logging (T5.1)

- Use `java.util.logging`, which needs no new dependency. One logger per class:
  `private static final Logger LOG = Logger.getLogger(DocumentController.class.getName());`
- Keep the message constant and pass values as parameters:
  `LOG.log(Level.WARNING, "upload rejected reason={0} userId={1} sizeMb={2} limitMb={3}", new Object[]{"quota", userId, size, limit});`
- Log an exception **once**, at the layer that handles it, with the exception object: `LOG.log(Level.SEVERE, "document delete failed docId=" + id, e);`
- Levels: expected rejections (validation, permission, not found) → `WARNING`; unexpected failures → `SEVERE`; start/end of significant work → `INFO`.
- **Never log** passwords, OTPs, tokens, cookies, API keys, file contents, chat message contents, or full request bodies.
  Log `userId`, not email.
- Every line carries the request id (§7): `Listener.LoggingListener` attaches `Utils.RequestLogFormatter`. Do not format the id into the message yourself.
- No `System.out` / `System.err` / `printStackTrace()` anywhere (T5.1 is done). A DAO does not log: it throws `DataAccessException` and the layer that handles it logs once.
- Admin and money actions also write an audit row (§12).

## 6. Errors and status codes (T5.3–T5.5)

- **Page flows** (form POST → redirect) keep the existing pattern of redirecting with `?error=<code>`. The `<code>` is a
  stable lowercase token already used by the JSPs. Never put exception text in the URL or page.
- **JSON endpoints** return a real status code (400/401/403/404/409/429/500) and one envelope:
  `{"ok": false, "code": "NOT_FOUND", "message": "<Vietnamese user-facing text>"}`, or `{"ok": true, ...data}`.
  Build it with Gson.
- **DAO convention (new and modified methods):** throw `Model.DAO.DataAccessException` (an unchecked exception that wraps the
  `SQLException`) on failure. Return `null`/empty **only** for "not found". Return `boolean` only to mean "a row matched".
  Migrate old methods when you touch them; there's no big-bang rewrite.
- Users see a generic message for unexpected errors: "Đã xảy ra lỗi hệ thống. Vui lòng thử lại." plus the request id. **Always through `Utils.Errors.systemError(request, response, LOG, "what failed", e)`**: it logs once and answers with the error page (HTML), the envelope (JSON endpoints, `AccessRules.isJsonEndpoint`) or `text/plain` (chat). Never put `e.getMessage()` in a response.
- JSON endpoints answer through `Utils.ApiResponse` (`ok` / `error`), never by concatenating a string. New JSON endpoint: add it to `AccessRules.isJsonEndpoint`, and make its JS read `data.ok` (the body is JSON for every status).
- A DAO method whose SQL error is a normal outcome (a UNIQUE or FK violation the user can cause) translates it with `Utils.DbErrors` and returns `false` / throws `DuplicateNameException`; every other `SQLException` becomes `DataAccessException`.

## 7. Request id (T5.2)

- `Filter.RequestIdFilter`, the first filter: honour an inbound `X-Request-Id` if it matches `[A-Za-z0-9-]{8,64}`, otherwise
  generate a UUID. Store it in a request attribute and a `ThreadLocal`, echo it in the response header, and include it in log
  lines and error pages.

## 8. Money and concurrency (Phase 4)

- Money is in **integer coins** (`int`/`long`), matching `users.balance INT`. Parse user amounts with
  `Long.parseLong` and validate range (min 1, max set by config `MAX_DEPOSIT`). Never use `double` for money.
- Balance changes are a single conditional statement, and the code checks the row count:
  ```sql
  UPDATE users SET balance = balance + ? WHERE user_id = ? AND balance + ? >= 0
  ```
- Status transitions are conditional:
  ```sql
  UPDATE transactions SET status = ? WHERE transaction_id = ? AND status = 'PENDING'
  ```
  Zero rows → someone else already acted → page flow `error=already_completed`, or 409 for JSON.
- Writes that must happen together (deduct + insert transaction + set tier + set expiry) happen in **one DB transaction**
  in a `Model.Service` method. The service owns the `Connection` (`setAutoCommit(false)`, `commit`, `rollback` in catch,
  close in `finally`) and passes it to DAO overloads `method(Connection conn, ...)`.
- Uniqueness rules get a named DB constraint (`UQ_<table>_<cols>`). The Java pre-check stays only to produce a friendly message.
  A violation surfaces as `Model.DAO.DuplicateNameException` (translated once by `Utils.DbErrors.isDuplicateKey`, SQL Server 2601/2627); controllers catch it and answer with the same message as the pre-check.
- Services run their `Connection` through `Model.Service.Tx.run(work, commitWhen)` and pass it to DAO overloads that take a `Connection` and throw `SQLException`. Do not hand-roll `setAutoCommit` in a new service.
- Money moves only through `UserDAO.adjustBalance`; a status or tier change that must happen "exactly once" is a conditional UPDATE whose row count decides (claim first, then pay, then record).

## 9. File storage (Phase 2)

- Files live under `AppConfig.require("STORAGE_DIR")`, which is **outside** the webapp, in `<STORAGE_DIR>/<userId>/<uuid>.<ext>`.
  The on-disk name never contains user input.
- `documents.cloud_storage_url` stores the **storage key** `<userId>/<uuid>.<ext>`, not a URL. The display title stays in `title`.
- Files are only ever served through `DocumentController` (`viewDoc` / `downloadDoc`), after `DocumentAccess.canView`, with
  `X-Content-Type-Options: nosniff`.
- Allowed extensions (one constant): `pdf, docx, xlsx, pptx, txt, md, png, jpg, jpeg, gif`. Check the magic bytes
  for binary types.

## 10. Database schema changes

- `ASH_Database.sql` builds a **fresh** database. Every schema change also needs a migration so that existing databases
  can catch up:
  - `db/migrations/NNN_<slug>.sql`: idempotent, guarded with `IF NOT EXISTS` / `IF COL_LENGTH(...) IS NULL`.
  - `db/migrations/NNN_<slug>.rollback.sql`: undoes it.
- Apply the same change to `ASH_Database.sql` in the same commit.
- Data backfills print counts before and after, and must be safe to run twice.
- Record each applied migration in `STATUS.md` → *Migrations*.

## 11. Verifying a fix manually

Automated checks first (Phase 7):

- `bash docs/remediation/verify/build-check.sh`: build plus the JUnit tests in `test/` (NetBeans "Test Project" runs the same classes). New decision logic gets a unit test there: no database, network or config.
- `bash docs/remediation/verify/offline/run.sh`: real controllers, filters and DAOs on H2.
- `bash docs/remediation/verify/security-regression.sh`: the Phase 1-3 security rules against a running local instance. Add a check when you add a rule.

For anything those do not cover, use curl against a running instance:

```bash
BASE=http://localhost:8080/AIStudyHub
# log in as user A, keep cookies
curl -s -c a.txt -b a.txt -d "action=login&email=A@x.com&password=..." "$BASE/AuthController" -o /dev/null -w "%{http_code} %{redirect_url}\n"
# try to act on user B's resource with A's cookies
curl -s -b a.txt -d "action=deleteDoc&docId=<B's doc id>" "$BASE/DocumentController" -o /dev/null -w "%{http_code} %{redirect_url}\n"
# then confirm in the DB that B's row is untouched
```

After T3.2 (CSRF) lands, first GET a page to obtain `csrfToken`, then send `_csrf=` with each POST.
Record the exact commands and results in the task's notes in `TASKS.md`.

## 12. Audit trail (T5.6)

- `Model.Service.AuditLog.record(actorUserId, AuditActions.X, AuditActions.T_Y, targetId, success, metadataMap)` after the action: one row per admin or money action. Action names and target types are constants in `Utils.AuditActions`; add yours there.
- `success` is the real outcome: `false` when the action was attempted and refused or not applied (already completed, duplicate, not found). A request rejected by validation attempted nothing and writes nothing.
- Metadata: ids, field names, old->new values of non-personal data. Never passwords, tokens, e-mails, names or file/chat content.
- It never throws. Do not wrap it in your own try/catch and do not put it inside the action's DB transaction.

## 13. Data access, lists, search, tiers, external calls (Phase 6)

- **Connections**: always `try (Connection c = DBUtils.getConnection(); ...)` (or close in a `finally`). The pool (`DB_POOL_MAX`, `DB_POOL_MIN_IDLE`, `DB_POOL_MAX_WAIT_MS`) is small on purpose: a connection held while waiting on something slow (HTTP, e-mail, file extraction) is a connection the next user cannot have. `DBUtils.poolStats()` shows active/idle.
- **Lists**: never load a whole table into a page. Count with `COUNT(*)`, then `Page.of(request.getParameter("page"), total, Page.size("KEY", default))`, query with `ORDER BY <what the user sees>, <id> OFFSET ? ROWS FETCH NEXT ? ROWS ONLY` (the id keeps the order total, so pages never repeat or lose rows), and give the JSP `pager` and `pagerBase` (path + `?action=...` + URL-encoded filters via `Page.enc`) before `<%@ include file="/WEB-INF/jspf/pager.jspf" %>`. Numbers on stat cards come from their own aggregate query, not from the rows on the page.
- **Search text** that goes into `LIKE`: bind `Like.contains(userText)` and write `LIKE ? ESCAPE '\\' ` in Java source (`ESCAPE '\'` in SQL). Never concatenate `"%" + text + "%"`.
- **Tiers**: use `Model.DTO.Tier.FREE` / `PREMIUM` instead of 2 / 3. Limits and prices are read from `subscriptions` by the user's current `users.tier_id` (`SubscriptionDAO.getByTier`), never from the session and never from a literal.
- **Tuning keys** go through `AppConfig.getIntInRange(key, default, min, max)`: a missing or garbled value gives the default and is logged by key name, a value out of range is clamped. List every new key in `app.properties.example`.
- **External HTTP calls** (Gemini today): explicit connect and read timeouts, read the error body of a non-2xx answer into the exception (log only), cap the size read, no redirects when a secret header is sent, one log line per call with duration and counts and no content. The caller maps a typed outcome (`GeminiException.Kind`) to a user message and refunds what it reserved.
- **Background jobs**: one pass = one log line with counts and duration, never throws out of the scheduled task, each independent step in its own try block, and every state change is a conditional UPDATE so a repeated or concurrent pass is harmless. The scheduler is for ONE application instance.
- **Libraries**: a jar the code compiles against lives in `web/WEB-INF/lib` (a test-only jar in `lib/test`), is referenced from `nbproject/project.properties` by a path relative to the project, and `bash docs/remediation/verify/build-check.sh` still passes. Never a path into a person's home or drive.

## 14. Browser state and accessibility (Phase 8)

- **AJAX**: load `js/ui.js`. Post with `UI.postJson` (it never rejects; show `data.message` when `!data.ok`). Wrap every action in a
  `UI.createGuard().run(key, work)` so a second click or Enter does nothing. A timeout is not a failure: say that the outcome is
  unknown. Keep what the user typed when a request fails.
- **Dialogs**: `role="dialog" aria-modal="true"` plus a name, open and close by toggling the `hidden` class (start with it in the
  markup), `data-dialog-close` on the button Escape should press. `js/dialog.js` does the focus work.
- **Controls**: a thing you click is a `<button>` or `<a>`; icon-only ones have an `aria-label` that names the item (escaped);
  every field has a label; anything revealed on hover is also revealed on `group-focus-within`; one `<main>` per page.
- **Check**: `node docs/remediation/verify/a11y-check.js` (`ALL PASS`) and `node --test docs/remediation/verify/js/*.test.js`.
  The checker reads source only: use the page with the keyboard too.

---

## Decisions log

| Id | Date | Decision | Why | Status |
|---|---|---|---|---|
| D-01 | 2026-11-26 | Stay on NetBeans Ant + Tomcat; no Maven/Spring | Team toolchain; scope is fixing, not re-platforming | Proposed — confirm with user |
| D-02 | 2026-11-26 | Config via `AppConfig`: env → sysprop → `~/.aistudyhub/app.properties` | Works in NetBeans on Windows without editing system env; keeps secrets out of the repo | Proposed — confirm with user |
| D-03 | 2026-11-26 | `java.util.logging`, not log4j/slf4j | Zero new jars; `log4j-api` alone is unusable without `log4j-core` | Proposed |
| D-04 | 2026-11-26 | Money is integer coins | Matches `users.balance INT`; avoids a schema change to DECIMAL | Proposed — confirm with user |
| D-05 | 2026-11-26 | Rotate leaked secrets; git-history rewrite **optional** | Rotation is what removes the risk. A rewrite disrupts every teammate's clone | Proposed — user decides on rewrite |
| D-06 | 2026-11-26 | Other users' private resources answer as "not found" | Avoids leaking existence (checklist 403 vs 404) | Adopted |
| D-07 | 2026-11-26 | Rate limiting and lockouts stay in-memory | Single Tomcat instance; documented assumption. Revisit if scaled out | Proposed |
| D-08 | 2026-11-26 | A missing required config key is logged at startup (`ConfigValidationListener`) and fails closed on first use via `AppConfig.require`; it does not abort deployment | The app stays deployable so the admin can read the log, while DB/SMTP/Gemini/remember-me stay unusable. Keeps seeding and the scheduler from taking the context down | Adopted in T0.2 |
| D-09 | 2026-11-27 | `DocumentAccess.canView(doc, viewerId, viewerIsAdmin)` is the real signature; the 2-arg form is "not admin" | Conv §2.2 says admins can view everything, and the service must not depend on the servlet API, so the caller passes `Access.isAdmin(request)` | Adopted in T1.3 |
| D-10 | 2026-11-27 | `AccessRules` is stricter than the T1.1 text: `/DocumentController` is public only for `viewPublicPage`/`viewDoc`; any `admin*` action on `/TransactionController` is admin-only; admin paths match case-insensitively | Default deny; Windows file systems are case-insensitive, so a wrong guess toward "admin" is the safe direction | Adopted in T1.1 |
| D-11 | 2026-11-27 | A denial on a JSON endpoint carries both the legacy `"success": false` and the envelope fields `ok`/`code`/`message`; `ChatBotController` denials stay `text/plain` | The current client JS reads `data.success` / the response text; T5.5 converts the clients and drops the legacy flag | Adopted in T1.1, revisit in T5.5 |
| D-12 | 2026-11-27 | An admin may set a transaction to `PROCESSING` as well as `SUCCESS`/`CANCELLED`; nothing can be set back to `PENDING` | The admin UI exposes PROCESSING as a real intermediate state; T1.7's text listed only SUCCESS/CANCELLED | Adopted in T1.7 (confirm with the user) |
| D-13 | 2026-11-27 | A flagged document is visible only to its owner and admins, for every access path (view, download, bookmark, report, chat `VIEW/`) | Matches what Explore already did; before, a guest with a direct link could still open a flagged PUBLIC document | Adopted in T1.3 |
| D-14 | 2026-11-27 | Everything under `/uploads` answers **404 for every caller** (`AuthFilter` / `AccessRules.isRetiredUploadsPath`), even after files stop being stored there | Files that were not migrated (or a stale build folder) must never be reachable by URL; migration reads them from disk, not over HTTP | Adopted in T2.1 |
| D-15 | 2026-11-27 | Per-file upload cap = `subscriptions.max_storage_mb` of the user's tier read from the DB, at most 100 MB (the `@MultipartConfig` limit). A value `<= 0`, or no tier found, means uploads are not allowed | The dashboard already presents `max_storage_mb` as the per-file limit; this is the Q-1 default, enforced for the first time | Adopted in T2.3, confirm Q-1 with the user |
| D-16 | 2026-11-27 | T2.2 migration **copies** old files and only deletes them with an explicit `--delete-old`; rows with a disallowed extension or mismatching content are reported and left alone | A failed or wrong migration must be undoable; old dangerous files (an uploaded `.jsp`) need a human decision | Adopted in T2.2 |
| D-17 | 2026-11-27 | Documents whose file type is not in the new allow-list (old uploads such as `.doc`, `.xls`, `.zip`; the old code accepted anything) are **not migrated** by T2.2 and therefore answer 404 | Serving arbitrary types from the app's origin is the F-05 risk; whether to migrate some as download-only (`Content-Disposition: attachment`, `application/octet-stream`) is a product decision | **Open: the user decides.** The migration summary lists the counts per extension |
| D-18 | 2026-11-27 | `/js/security.js` is a PUBLIC path in `AccessRules` (exact match); every other static path keeps the default "authenticated" | Login, register and the guest dashboard need the escaping helper too (T3.1c/d). The file holds no data | Adopted in T3.1a |
| D-19 | 2026-11-27 | `X-Frame-Options` is `SAMEORIGIN`, not `DENY` as the T3.3 text says | The document page embeds its own preview with an iframe on the same origin (`DocumentController?action=viewDoc`); `DENY` would blank it. Other origins still cannot frame the app | Adopted in T3.3 |
| D-20 | 2026-11-27 | The CSRF token is added by `web/js/csrf.js` (forms, fetch, `data-post` links) instead of hand-written hidden inputs in every form | ~30 pages and every dynamically built form/`fetch` would otherwise each need an edit that is easy to forget; one script plus one include per page is checked by `T32Test` | Adopted in T3.2 |
| D-21 | 2026-11-27 | OTP and login limits: per (IP, email) cooldown and hourly cap, per-email hourly aggregate, per-IP cap; wrong guesses counted per issued OTP in the session; the per-email aggregate cap can still be used by someone with several IPs to delay a victim's reset for up to an hour (accepted as the price of stopping mail bombing); throttled answers stay HTTP 200 with `throttled:true` | Per-email-only limits let anyone lock a victim out of reset (the F-09 finding); the old client JS treats non-200 as "cannot connect", so status codes wait for T5.5. Limiters are in memory (D-07) and the IP is `getRemoteAddr()` | Adopted in T3.5 |
| D-22 | 2026-11-27 | Remember-me: selector/validator rows in `remember_tokens`, 30 days, rotated on use; a wrong validator for a known selector deletes that token; a refused or raced use never touches the user's other tokens, and a stale cookie presented within 60 s of the last rotation (two tabs restoring at once) is refused without deleting anything | A stolen-and-rotated pair dies together without logging the user out of their other devices; parallel requests carrying the same cookie must not wipe all tokens | Adopted in T3.4 |
| D-23 | 2026-11-30 | Buying Premium while Premium is still active (expiry in the future, or no expiry) is **refused** (`error=already_premium`), nothing is charged. Q-2's default was "extend by 30 days" | A double click must be exactly one deduction (T4.3 Verify); the scheduler already renews at expiry, so an early extension has no use. Extending would need a statement of intent from the user | Adopted in T4.3, **please confirm** |
| D-24 | 2026-11-30 | The AI prompt is refunded when the answer fails after the prompt was reserved (Q-3 default) | A Gemini outage should not use up the user's daily quota | Adopted in T4.5 |
| D-25 | 2026-11-30 | One UNIQUE constraint per table (`UQ_folders_user_parent_name`, `UQ_documents_user_folder_title`) instead of the filtered pair of indexes the task describes; unconfirmed uploads use a unique placeholder title `<name> [đang tải lên xxxxxxxx]` until confirm/keepBoth/replace | SQL Server treats NULL as equal in a unique constraint, so the NULL parent/folder case is covered; no filtered index (H2 cannot run those). Without the placeholder the upload wizard's duplicate step would hit the constraint at upload time | Adopted in T4.6 |
| D-26 | 2026-11-30 | After any report is added, changed or deleted, the document's flag is recomputed from the reports that remain: flagged when the score is > 0 and at least one remaining report's reason has `auto_flag_threshold <=` the score | Thresholds are per reason. The old Java compared against the threshold of the reason being changed only, so deleting a light report could clear a flag that a heavier one still justified (found in the Phase 4 review) | Adopted in T4.7 |
| D-27 | 2026-11-30 | The request id reaches the log through a `Handler` attached by `Listener.LoggingListener` (declared in `web.xml`), not through a `WEB-INF/classes/logging.properties` | Handlers created from a properties file load the formatter class with the system class loader, which cannot see a class of the web app, and silently use `SimpleFormatter`. Code cannot fail that way. Level via `LOG_LEVEL` | Adopted in T5.2 |
| D-28 | 2026-11-30 | `ChatBotController` keeps `text/plain` (answer text, errors as text) with meaningful status codes instead of the JSON envelope | The payload is markdown the client renders; the client already shows the body of any non-2xx answer; converting it adds nothing but a client rewrite | Adopted in T5.5 |
| D-29 | 2026-11-30 | `audit_log` has no foreign key on `actor_user_id`; the row is written after the action, separately from its transaction, and a failed write is only logged | The trail must outlive the account of the admin or the target; an audit outage must not stop an admin from banning someone. Cost: a crash between the action and the audit write loses that row | Adopted in T5.6 |
| D-30 | 2026-11-30 | One audit row per admin request; an edit that changes several user fields is named after the most important one (status > role > balance > tier) and lists all changes in the metadata. Metadata never holds passwords, tokens, e-mails or names (field names only) | Keeps "one action = one row" queryable and keeps personal data out of a table that is kept for a long time | Adopted in T5.6 |
| D-31 | 2026-11-30 | `RememberTokenDAO` is not converted to throw, **except `find`** (changed in the Phase 5 review) | Remember-me is a convenience; its write methods fail closed to "log in with a password" and already log once. But `find` returning `null` on a SQL error meant "no such token", so `RememberMeService.authenticate` deleted the user's cookie on a database blink (the F-30 class of bug). `find` now throws `DataAccessException`; `RememberMeFilter` catches it, treats the request as anonymous and keeps the cookie | Adopted in T5.4, narrowed in review |
| D-32 | 2026-12-09 | The connection pool is built in code (`org.apache.tomcat.jdbc.pool`) from `AppConfig`, not declared as a JNDI `Resource` in `context.xml` | `context.xml` is in the repo and cannot hold the password; a Tomcat-side override would make every developer edit their Tomcat and would need a JNDI stub in the offline harness. The pool is rebuilt if `DB_URL`/`DB_USER`/`DB_PASSWORD` change. `tomcat-jdbc-9.0.96.jar` is committed in `WEB-INF/lib`; where a Tomcat has its own `tomcat-jdbc.jar` on the server class path, that copy is used (same API) | Adopted in T6.1 |
| D-33 | 2026-12-09 | Lists are paged in SQL with an id tie-breaker; Explore shows 24 documents per page (`EXPLORE_PAGE_SIZE`) and keeps its client-side "Xem thêm" inside the page; admin lists show 20 (`PAGE_SIZE`); `PAGE_SIZE_MAX` (100) caps both. `FolderDAO.getPublicFolders` and the `publicFolders` attribute are deleted (no JSP used them); `AdminController?action=listTransactions` redirects to the real transactions page | Smallest change that bounds every response without rewriting the Explore client. The removed code loaded every public folder and every user for a page that showed neither | Adopted in T6.3 |
| D-34 | 2026-12-09 | `subscriptions.total_storage_mb` is the total quota of a tier and is enforced for **every** tier read from the user's current `users.tier_id` (0 or no row = no uploads); `max_storage_mb` stays the per-file cap (D-15). Premium is therefore no longer exempt from any quota (seed: 51200 MB). This is the proposed answer to Q-1 | The code and the admin config page already treat the two columns this way; keeping a hidden exemption for Premium meant the number the admin edits was not the number enforced | Adopted in T6.4, **please confirm** (Q-1) |
| D-35 | 2026-12-09 | The Premium scheduler runs every 3600 s by default (`SCHEDULER_PERIOD_SECONDS`, 10..86400) after the previous pass ends; the previous default in the code was a 60-second test value | The comment, F-72 and the docs all said hourly; a pass every minute sends warning e-mails and runs renewal queries 60 times more often than needed | Adopted in T6.6 |
| D-36 | 2026-12-09 | Gemini failures map to HTTP statuses on the `text/plain` chat endpoint: 504 timeout, 422 blocked, 502 empty answer, 503 AI switched off (checked before a prompt is used), 500 + request id for everything else; the prompt is refunded in all of them | Extends D-28 (chat stays `text/plain`): the client already shows the body of any non-2xx answer, so each case gets its own sentence without a client change | Adopted in T6.2 |
| D-37 | 2026-12-09 | `poi-ooxml-full-5.3.0.jar` (14 MB) is committed to `WEB-INF/lib`, together with `javax.mail`, `javax.activation` and `SparseBitSet`, so a fresh clone builds | The project's `web-module-libraries` already packaged the full POI schemas; switching to `poi-ooxml-lite` (6 MB) would be a behaviour change for DOCX/XLSX/PPTX text extraction that no check here covers. Revisit with T6.8 | Adopted in T6.7 |
| D-38 | 2026-12-11 | Unit tests (JUnit 4, `test/`) cover decision logic only; the offline harness stays as the integration suite. No `Clock` is injected beyond the `LongSupplier` that `RateLimiter` already had | Porting 847 checks would mean committing H2 and embedded Tomcat for no new coverage; no other T7.2 target depends on time | Adopted in T7.1 (user chose to keep the harness) |
| D-39 | 2026-12-11 | The create-user form offers Free and Premium students. An admin-created Premium account has no `expires_at`: it never expires and is never charged | Matches what the existing `premium` value and the edit form already did | Adopted (user: follow the recommendation) |
| D-40 | 2026-12-11 | Node is used only to run checks (`a11y-check.js`, `node --test`), with no `package.json` and no packages | The app has no build step and must not gain one | Adopted |
| D-41 | 2026-12-11 | Checklist items not applied: no loading state on server-rendered pages; sidebar stays copied per page and colours stay literal; narrow/mobile layout not addressed; `fetch` is not aborted on navigation beyond what the browser does | Outside the Phase 8 scope; each is a redesign | Adopted (user: follow the recommendation) |
