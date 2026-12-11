# AIStudyHub Codebase Map

Snapshot as of **2026-11-26**, commit `a36e969`. It's meant to let an agent work without reading the whole codebase.
Line numbers drift. Search for names if they don't match. **Update this file when you change structure.**

## 1. What the product is

AIStudyHub is a student study-material hub. This is the SWP391 project at FPT University, and the UI text is in Vietnamese.
Users can:
- upload documents (pdf/docx/xlsx/pptx/txt/md/images) into folders;
- share documents as PRIVATE / FRIENDS_ONLY / PUBLIC;
- browse public and friends' documents ("Explore"), bookmark and download them;
- chat with a Gemini-powered AI that can search and read their documents;
- manage friends (request / accept / block);
- report documents (a score-based auto-flag);
- buy Premium with an internal coin wallet (admins approve deposits).

Admins manage users, transactions, reported documents, report-reason config and tier config.

## 2. Stack, build, run

| Item | Value |
|---|---|
| Language | Java, `javac.source=1.8` |
| Web | Servlet 3.1 + JSP + JSTL 1.2 (`web/WEB-INF/lib/jstl-1.2.jar`). No framework |
| Server | Apache Tomcat (`j2ee.server.type=Tomcat`). Context path **`/AIStudyHub`** (`web/META-INF/context.xml`) |
| Build | NetBeans Ant web project (`build.xml`, `nbproject/`). Build/run from NetBeans. `build/` and `dist/` are gitignored |
| DB | Microsoft SQL Server, database `ai_study_hub`. Schema + seed in **`ASH_Database.sql`**, the only schema source; there are no migrations yet |
| JDBC | `sqljdbc4` through a `tomcat-jdbc` connection pool built in `Utils.DBUtils` from `AppConfig` (T6.1) |
| Libraries | gson 2.14, jbcrypt 0.4, pdfbox-app 3.0.3, poi/poi-ooxml 5.3.0, javax.mail 1.6.2 + activation, commons-compress/collections4, xmlbeans, log4j-api (unused) |
| Library paths | Every jar is in `web/WEB-INF/lib` and `nbproject/project.properties` refers to it by a relative path (T6.7); `bash docs/remediation/verify/build-check.sh` checks that and compiles `src/java` against exactly that classpath. After pulling the T6 branch run Clean and Build once in NetBeans |
| Front end | Server-rendered JSP with Tailwind-style classes, inline `<script>`, `fetch` in chat/explore pages, `marked` from CDN for bot markdown |
| Tests | JUnit 4 unit tests in `test/` (jars in `lib/test/`); `docs/remediation/verify/security-regression.sh` checks a running instance; `docs/remediation/verify/offline/` runs the real code against in-memory H2; since T3.1a `T31Test` also runs the real `web.xml` + JSPs in an embedded Tomcat 9 and checks the rendered HTML |
| External | Google Gemini REST (`Utils.GeminiService`), Gmail SMTP (`Utils.EmailUtil`) |

`nbproject/*` files show as modified in git because NetBeans rewrites them per machine. Don't commit those changes unless intended.

## 3. Directory layout

```
ASH_Database.sql          schema + seed data
src/java/
  Controller/             17 servlets (one per feature area)
  Filter/                 package `Filter` (directory renamed from the "FIlter" typo in T0.4)
    RequestIdFilter.java     first filter: X-Request-Id in/out, ThreadLocal for the log lines, logs an uncaught exception (T5.2, T5.3)
    SecurityHeadersFilter.java   nosniff, X-Frame-Options SAMEORIGIN, Referrer-Policy; runs first, also on error pages (T3.3)
    RememberMeFilter.java    signs the user in from the remember_token cookie when there is no session (T3.4)
    SessionSyncFilter.java   registered in web.xml (no longer @WebFilter)
    AuthFilter.java          default-deny gate (T1.1), REQUEST + FORWARD
    CsrfFilter.java          POST needs the session token (403), GET on a mutating action = 405 (T3.2); runs last
  Listener/AppStartupListener.java   seeds dev test users only when DEV_SEED_TEST_USERS=true (T0.3)
  Listener/LoggingListener.java   attaches Utils.RequestLogFormatter to the five package roots; level from LOG_LEVEL (T5.2)
  Listener/ConfigValidationListener.java   logs which required config keys are present/missing (T0.2)
  Model/DAO/              12 DAOs, plain JDBC (+ `DataAccessException`, `DuplicateNameException`)
  Model/DTO/              10 POJOs
  Model/Service/SubscriptionRenewalService.java   scheduler passes (warnings, renew-or-downgrade); renewals go through PremiumService
  Model/Service/AuditLog.java       one audit_log row per admin/money action, never throws (T5.6); AuditLogDAO writes it
  Model/Service/Tx.java             the one place that owns commit/rollback for a service (T4.1)
  Model/Service/WalletService.java  deposit approval: conditional status change + credit in one transaction (T4.2)
  Model/Service/PremiumService.java purchase / renew Premium atomically (T4.3)
  Model/Service/ReportService.java  report create/change/delete + document score and flag in one transaction (T4.7)
  Model/Service/DocumentAccess.java   canView / canEdit: the one place that decides document visibility (T1.3)
  Utils/                  AppConfig, Access (who is calling), FileStorage + FileTypes (where uploads live, allowed types, T2), StorageMigration (one-off CLI, T2.2), AccessRules (public/admin/authenticated path lists), Html (`esc`, output escaping for scriptlets, T3.1),
                          Validation (whitelists, ranged numbers incl. `parseLongInRange`), DbErrors (`isDuplicateKey`, T4.6), Csrf (token + the list of mutating actions), RateLimiter + AuthLimits (login/OTP limits), DBUtils, PasswordUtil, EmailUtil, GeminiService,
                          RequestContext + RequestLogFormatter (request id in log lines), Errors (the one way to answer an unexpected failure), ApiResponse (the JSON envelope), AuditActions (audit action names),
                          LinkUtil, SubscriptionScheduler
web/
  js/security.js          escapeHtml + renderMarkdown (DOMPurify) for pages that build HTML in the browser; loaded by pages as T3.1b-d convert them (none yet after T3.1a); public in AccessRules
  js/csrf.js              adds the CSRF token to fetch/forms/data-post links (T3.2); public
  js/dialog.js            focus management for every [role="dialog"], loaded by csrf_head.jspf (T8.2a); public
  js/ui.js                request-state helpers: guard, deadline, JSON envelope (T8.1a); public
  js/chat-history.js      history drawer and new-chat dialog of both chat pages (T8.1b)
  *.jsp                   30 pages (no WEB-INF protection: all directly reachable)
  error.jsp               the generic error page (web.xml error-page for 400/401/403/404/405/500 and Throwable): fixed text + request id only (T5.3)
  WEB-INF/web.xml         maps SystemConfigController, declares LoggingListener and the filter order (RequestIdFilter, SecurityHeadersFilter, RememberMeFilter, SessionSyncFilter, AuthFilter, CsrfFilter), session timeout 30 min
  WEB-INF/jspf/admin_error_banner.jspf   shared error banner included by admin_manageUser / admin_manageTrans / admin_report_config
  WEB-INF/jspf/chat_history.jspf   history drawer markup shared by chat_main / chat_session (T8.1b)
  WEB-INF/lib/            runtime jars
  (no uploads/ folder any more: files live in STORAGE_DIR outside the webapp, T2.1; /uploads/** answers 404)
docs/remediation/         these docs
docs/standards/           review checklist
```

## 4. Request flow

```
Browser
  └─> RequestIdFilter (web.xml, REQUEST + ERROR)           X-Request-Id (honours a valid one, else UUID) -> request attribute `requestId` + ThreadLocal + response header
  └─> SecurityHeadersFilter (web.xml, REQUEST + ERROR)   nosniff / X-Frame-Options SAMEORIGIN / Referrer-Policy on every response
  └─> RememberMeFilter (web.xml, REQUEST)    no session but a remember_token cookie: validate (selector/validator), rotate the cookie, sign in
  └─> SessionSyncFilter (web.xml, REQUEST)   every 60 s re-reads user from DB: refreshes role/tier/balance,
  │                                          invalidates the session if the user is BANNED or deleted
  └─> AuthFilter (web.xml, REQUEST + FORWARD) classifies the path with Utils.AccessRules: PUBLIC / AUTHENTICATED / ADMIN.
  │                                          Not logged in -> redirect login.jsp (401 JSON/text for AJAX endpoints);
  │                                          logged in but not admin on an ADMIN path -> 403. Anything unlisted = AUTHENTICATED.
  └─> CsrfFilter (web.xml, REQUEST)          POST/PUT/DELETE: token must match the session (header X-CSRF-Token or field _csrf) else 403;
  │                                          GET/HEAD on an action in Utils.Csrf.MUTATING_ACTIONS -> 405
  ├─> /MainController?action=X  ── switch(action) ──> forward to /XController   (most JSP links/forms use this)
  └─> /XController?action=Y     (many JSPs and JS fetch calls hit controllers directly)
         └─> DAO (new DAO() per request, new Connection per method) ──> SQL Server
         └─> request.setAttribute(...) + forward to some.jsp   OR   sendRedirect(...?error=code)
```

Key facts:
- **`MainController` is public but is not the gate.** It only forwards; `AuthFilter` runs again on the FORWARD to the real controller
  (`getServletPath()` is then the target), so `/MainController?action=listUsers` is checked as `/AdminController`.
- Controllers mostly use `processRequest` for both GET and POST, so mutations are GET-able.
- Controllers keep their own login/role check as a second layer (`Utils.Access`), but the filter is what decides. The acting user always comes from the session.
- Errors travel as `?error=<code>` query params that the JSPs turn into Vietnamese messages.

## 5. Controllers, actions and current guards

Reviewed in T1.8 (2026-11-27). "Path gate" is `AuthFilter`/`AccessRules`. "In-controller" is the second layer plus SQL scoping.
✅ = closed in Phase 1. ⚠ = known gap, with the task that closes it. Nothing is left unaccounted for.

| Controller (URL) | Actions | Path gate | In-controller / SQL scoping |
|---|---|---|---|
| `MainController` | router; `guest` renders `guest_dashboard.jsp` | public (the forward target is re-checked) | ✅ nothing sensitive of its own |
| `AuthController` | POST `register`, `login`, `logout`, `processResetPassword` (GET answers 405 for these) | public | ✅ reset needs session flag `ALLOW_RESET_<email>`; login is rate limited, changes the session id, answers BANNED before checking the password (T3.3, T3.5) |
| `ForgotPasswordController` | `sendOTP`, `verifyOTP` (JSON) | public | ✅ SecureRandom OTP, send limits per (IP,email)/email/IP, wrong guesses counted per issued code in the requester's session, no email-wide lock (T3.5) |
| `UserController` | `profile`, `updateProfile`, `deleteAccount` | authenticated | ✅ acts only on `session.userId`; `updateProfile` needs the current password and validates name/email. ⚠ `deleteAccount` and other mutations are GET-able: T3.2 |
| `DocumentController` | `explore` | authenticated | ✅ SQL limits to PUBLIC (non-flagged) / accepted-friends' FRIENDS_ONLY |
| | `viewPublicPage`, `viewDoc` | **public** (guests allowed, only these two actions) | ✅ `DocumentAccess.canView`; invisible = 404 / `not_found` |
| | `downloadDoc`, `toggleBookmark` | authenticated | ✅ `DocumentAccess.canView` (bookmark answers a 404 JSON) |
| | `viewPage`, `editDoc`, `updateDoc`, `deleteDoc`, `updatePermission` | authenticated | ✅ owner only (`canEdit`) + SQL `AND user_id = ?` (`*ForOwner` DAO methods); file deleted only after the DB delete matched 1 row; foreign `folderId` rejected. |
| `UploadController` (multipart, 100 MB) | `upload`, `confirm`, `replace`, `keepBoth`, `cancel` | authenticated | ✅ ids come from the session wizard, DB writes are owner-scoped, `folderId` must be the caller's. ✅ (T2) file saved to `STORAGE_DIR/<uid>/<uuid>.<ext>`, extension allow-list + magic bytes, per-file cap from the tier. ⚠ total-quota literal: T6.4 |
| `FolderController` | `createFolder`, `deleteFolder`, `viewFolder`, `editFolder`, `updateFolder` | authenticated | ✅ DAO SQL owner-scoped; parent/current/edit folder ids must be the caller's (T1.6); a folder cannot be its own parent. ⚠ deeper cycles (A under its own descendant): not prevented |
| `ChatBotController` | POST message (text/plain) | authenticated (401 text) | ✅ session must belong to the caller before quota/storage; `VIEW/<id>` uses `canView`; `GETLINK/<id>` needs an owned folder; the daily quota is one conditional UPDATE and is refunded when the answer fails (T4.5). ⚠ error text, Gemini hardening: T5.3, T6.2 |
| `SessionController` | `chatMain`, `createSession`, `viewSession`, `deleteSession` | authenticated | ✅ owner-checked (as before) |
| | `updateSessionName`, `pinSession`, `deleteMessagesFrom`, `findSessionByName` (JSON) | authenticated (401 JSON) | ✅ SQL scoped to the session owner (messages via sub-select); not-yours = 404. ⚠ JSON envelope/status codes: T5.5 |
| `SearchController` | search own docs/folders | authenticated | ✅ both queries filter `user_id`. ⚠ LIKE wildcards: T6.5 |
| `FriendController` | `createFriendship`, `updateFriendshipStatus`, `deleteFriendship`, lists, `findUserByEmail` | authenticated | ✅ state machine in SQL (`acceptRequest` addressee-only on PENDING; `block` never overwrites a block; BLOCKED rows deletable only by the blocker); reverse-duplicate request refused; `returnPath` whitelisted. ⚠ DB-level unique for the pair: T4.6 |
| `ReportController` | `report`, `createReport`, `updateReport` | authenticated | ✅ reporting needs `canView`; one PENDING report per user per document (also under a race); update scoped to the reporter; score/flag changed in SQL inside the report's transaction (`ReportService`, T4.7) |
| `TransactionController` | `createTransaction`, `listTransactions`, `buyPremium` | authenticated | ✅ `listTransactions` scoped to the caller; `createTransaction` = DEPOSIT only, integer coins in `[1, MAX_DEPOSIT]`; `buyPremium` = `PremiumService.purchase` (atomic, refused while Premium is active, no price fallback) |
| | `adminListTransactions`, `adminUpdateTransaction` | **admin** (any `admin*` action on this URL) | ✅ also `Access.isAdmin`; status whitelist `PROCESSING/SUCCESS/CANCELLED`; `WalletService.updateStatus` makes the transition conditional and credits once |
| `AdminController` | all (`listUsers`, `listDashboard`, `listTransactions`, `profile`, `listPublicDocs`, `adminViewDoc`, `updateAdminProfile`, `createUser`, `updateUser`, `deleteUser`) | **admin** | ✅ also `Access.isAdmin`; role/status/tier/balance/name/email/password validated; an admin cannot demote, ban or delete themself |
| `AdminReportController` | `adminReportList`, `adminUpdateReportStatus`, `adminDeleteReport`, `adminDeleteDocument` | **admin** | ✅ also `Access.isAdmin`; status whitelisted; `adminDeleteDocument` removes the physical file after the DB delete (`Utils.FileStorage`). ⚠ mutations are GET-able: T3.2 |
| `ReportConfigController` (`/admin/report-config`, `/ReportConfigController`) | GET `reportConfigList`; POST `reportConfigAdd/Update/Delete` | **admin** | ✅ also `Access.isAdmin`; code/severity/scores validated; delete is POST-only (GET answers 405) |
| `SystemConfigController` (`/admin/system-config`, mapped in web.xml **and** by annotation) | GET list tiers; POST update tiers | **admin** | ✅ also `Access.isAdmin`; every row validated first, then one DB transaction |
| `/uploads/**` (legacy folder) | any URL | everyone | ✅ `AuthFilter` answers 404 for all callers (`AccessRules.isRetiredUploadsPath`); files are no longer stored there (T2.1) |

`MainController` action → controller routing is the `switch` in `MainController.processRequest` (~line 42). Notable entries:
`listUsers/createUser/updateUser/deleteUser/listDashboard` → AdminController; `reportConfig*` → ReportConfigController;
`adminReport*`, `adminDeleteDocument` → AdminReportController; `wallet` → `CreditWallet.jsp` directly.

## 6. Session attributes (the de-facto "auth context")

| Attribute | Type | Set by | Meaning |
|---|---|---|---|
| `userId` | Integer | AuthController login, `login.jsp` remember-me | the acting user. **The only trusted identity** |
| `username`, `role` (`STUDENT`/`ADMIN`), `tierId`, `balance` | String/Integer | login; refreshed by SessionSyncFilter every 60 s | `balance`/`tierId` in the session can be ~60 s stale; re-read the DB for decisions |
| `lastSessionSync` | Long | SessionSyncFilter | sync throttle |
| `pendingDocumentId`, `pendingDocumentTitle`, `pendingFileExtension` | | UploadController | the upload wizard between steps |
| `conflictTitle`, `conflictFolderId`, `conflictSharingPermission`, `duplicateDocId` | | UploadController.confirm | duplicate-title resolution step |
| `returnChatSessionId`, `newAttachedDocTitle` | String | UploadController | return to chat after uploading from chat |
| `RECOVERY_OTP_<email>`, `RECOVERY_TIME_<email>`, `RECOVERY_ATTEMPTS_<email>`, `ALLOW_RESET_<email>` | | ForgotPasswordController | password-reset flow (the OTP and its attempt counter live and die with that browser session) |
| `csrfToken` | String | `Utils.Csrf.token(session)` (printed by `csrf_head.jspf`) | renewed at login and after a completed reset |

Cookie `remember_token` = `<selector>.<validator>` (T3.4). `remember_tokens` stores `selector`, `SHA-256(validator)`, `expires_at` (30 days, `REMEMBER_ME_DAYS`).
`RememberMeFilter` consumes it and rotates the validator on every use; `RememberMeService` also issues it (login with the checkbox) and forgets it (logout).
Rows are deleted on logout, on `UserDAO.updatePassword` (change and reset), on `UserDAO.updateUser` when the status is not ACTIVE, and when the user is deleted (FK cascade).
The cookie is HttpOnly, SameSite=Lax (Tomcat `CookieProcessor` in `META-INF/context.xml`), Secure when `APP_HTTPS=true`. The old stateless HMAC cookie and `REMEMBER_ME_SECRET` are gone.

## 7. Data model (`ASH_Database.sql`)

| Table | Key columns / notes |
|---|---|
| `subscriptions` | `tier_id` IDENTITY: **1 Guest, 2 Free, 3 Premium** (seed order). `max_storage_mb`, `ai_prompt_limit_per_day`, `price DECIMAL(10,2)`, `total_storage_mb` (Free 5120, Premium 51200) |
| `users` | `role` CHECK GUEST/STUDENT/ADMIN; `status` CHECK ACTIVE/SUSPENDED/BANNED; `tier_id` FK, default 2; **`balance INT`**; `ai_prompts_today`, `last_prompt_reset`; `expires_at` (Premium expiry), `expiry_notified`, `downgrade_notice_pending`; `email` UNIQUE NULL |
| `folders` | `user_id`, self-FK `parent_folder_id`, `folder_name`, `sharing_permission`. `UQ_folders_user_parent_name (user_id, parent_folder_id, folder_name)` (T4.6; NULL parent counts as equal in SQL Server) |
| `documents` | `user_id`, `folder_id`, `title`, `file_extension`, **`cloud_storage_url`** (a **storage key** `<uid>/<uuid>.<ext>` since T2; rows not yet migrated by T2.2 still hold `/AIStudyHub/uploads/...` and answer 404), `file_size_mb DECIMAL(5,2)`, `ai_parsing_status` PENDING/PROCESSING/READY/FAILED, `sharing_permission`, `share_link_token` UNIQUE, `total_report_score`, `is_flagged`, `bookmark_count`, `download_count`. `UQ_documents_user_folder_title (user_id, folder_id, title)` (T4.6): an unconfirmed upload carries the placeholder title `<name> [đang tải lên xxxxxxxx]` until confirm/keepBoth/replace |
| `bookmarks` | `UQ_user_document (user_id, document_id)` |
| `chat_sessions` | `session_id`, `session_name`, `user_id`, `is_pinned` |
| `chat_messages` | `session_id`, `sender` USER/BOT, `message_content NVARCHAR(MAX)`, `display` bit (hidden system/tool messages have `display=0`) |
| `transactions` | `amount DECIMAL(10,2)` (negative for WITHDRAW), `type` DEPOSIT/WITHDRAW, `status` PENDING/PROCESSING/SUCCESS/CANCELLED, `started_at`, `completed_at` |
| `document_extracted_text` | one row per document (UNIQUE `document_id`), used by the chatbot |
| `friendships` | `requester_id`, `addressee_id`, `status` PENDING/ACCEPTED/BLOCKED, `blocker_id`. `UQ_friendship(requester_id, addressee_id)` plus `UQ_friendships_pair` on the persisted computed `pair_low`/`pair_high` (T4.6, migration 002) stop the reverse pair (B,A) |
| `report_reason_configs` | PK `reason_code`; `severity_level`, `base_score`, `auto_flag_threshold` |
| `audit_log` | T5.6, migration 003: `audit_id BIGINT`, `occurred_at`, `actor_user_id` (no FK; NULL = system), `action`, `target_type`, `target_id VARCHAR`, `outcome` SUCCESS/FAILED (default FAILED), `request_id`, `metadata` JSON. Insert-only |
| `document_reports` | `document_id`, `reporter_id`, `reason_code`, `status` PENDING/REVIEWED/DISMISSED/ACTION_TAKEN, `resolved_by_admin_id` |

Triggers maintain `updated_at` on `users`, `documents` and `friendships`.

## 8. DAOs and helpers

| Class | Notes |
|---|---|
| DAO convention (T5.4) | Every DAO throws `DataAccessException` on a SQL failure (`RememberTokenDAO`: only `find`, D-31; its write methods log and return `false`). `null` / empty / `false` mean "not found / no row matched" only. A UNIQUE or FK violation the user can cause is translated with `Utils.DbErrors` into `false` or `DuplicateNameException`. A DAO never logs: the layer that handles the exception does, once |
| `Utils.AppConfig` | All secrets/env settings: env var → system property → `~/.aistudyhub/app.properties`. `require(key)` fails closed with `Missing required config: KEY` |
| `Utils.DBUtils` | `getConnection()` borrows from a tomcat-jdbc pool (credentials from `AppConfig`: `DB_URL`, `DB_USER`, `DB_PASSWORD`; `DB_POOL_MAX`, `DB_POOL_MIN_IDLE`, `DB_POOL_MAX_WAIT_MS`), `closeConnection()`, `poolStats()`, `shutdown()` (called from `AppStartupListener`). The pool is rebuilt when the three DB settings change |
| `Utils.Page`, `Utils.Like`, `web/WEB-INF/jspf/pager.jspf` | `Page.of(rawPage, total, size)` clamps the page number, `offset()`; `Like.contains(text)` escapes and caps a `LIKE` search; the pager fragment renders Trước / Sau from the request attributes `pager` and `pagerBase` (T6.3, T6.5; CONVENTIONS §13) |
| `Model.DTO.Tier` | `GUEST` 1, `FREE` 2, `PREMIUM` 3: the only place the tier ids are named (T6.4) |
| `UserDAO` | register/login/get/update user, `adjustBalance(conn, id, delta)` (the only way a balance changes), `updatePassword(email,…)`, `tryConsumeAiPrompt`/`refundAiPrompt`, premium helpers (`activatePremium`, `renewIfDue`, conditional `downgradeToFree`), friend lists, `deleteUserAndAssociatedData` (**the one place that uses a real transaction**, a good pattern to copy), `seedTestUsers(password)` (dev only, T0.3) |
| `DocumentDAO` | ~780 lines: CRUD (mutations are `*ForOwner`: `updateDocumentInfoForOwner`, `updateSharingPermissionForOwner`, `replaceDocumentFileForOwner`, `deleteDocumentForOwner`; admin deletes via `deleteDocumentAndDependencies`), explore query (`getExploreDocuments`, builds ORDER BY from a whitelist, so it's safe), duplicates, bookmarks, storage totals, admin listing, `privatizePublicDocumentsByUserId` |
| `DocumentTextDAO` | extracted text CRUD |
| `FolderDAO` | owner-scoped CRUD, recursive CTE delete, `buildFolderTree` (text tree for the chatbot), `isOwnedBy(folderId, userId)` for ids that come from a request. `getFolderById` is **unscoped**: compare `getUserId()` or use `isOwnedBy` |
| `ChatSessionDAO` / `ChatMessageDAO` | sessions and messages (`updateSessionNameForOwner`, `pinSessionForOwner`, `findSessionByName(userId, ...)`, `deleteMessagesFromId(msg, session, userId)` are owner-scoped); `ChatMessageDAO` also builds the **system prompt** (~line 28) and attachment messages |
| `FriendshipDAO` | status by user pair, `areFriends`, `createFriendship` (refuses an existing pair in either direction), `acceptRequest`, `block`, guarded `deleteFriendshipByUsers` |
| `ReportDAO`, `ReportReasonDAO` | reports and reason configs |
| `TransactionDAO` | create, list, get, and the `Connection` overloads `insert`, `getById`, `transitionStatus` (conditional on PENDING/PROCESSING) used by the services |
| `SubscriptionDAO` | tiers, `getPremiumPriceCoins` (whole coins, throws `DataAccessException` when missing: no fallback) |
| `AdminDAO` | `countUsers`, `getUsersPage(offset, size)`, `createUser` |
| `Utils.PasswordUtil` | BCrypt hash/verify ✅ |
| `Model.Service.RememberMeService` + `RememberTokenDAO` | remember-me issue / authenticate+rotate / forget (T3.4) |
| `Utils.EmailUtil` | OTP email, premium warning/downgrade emails (HTML built by string concat) |
| `Utils.GeminiService` | `getGeminiResponse(history, userId)`: timeouts, capped history and answer, typed `GeminiException` (`TIMEOUT`, `UPSTREAM_ERROR`, `BLOCKED`, `EMPTY`, `DISABLED`), one usage log line per call, `AI_ENABLED` kill switch (T6.2) |
| `Utils.SubscriptionScheduler` | `@WebListener`, every `SCHEDULER_PERIOD_SECONDS` (3600) after the previous pass: `runOnce` logs counts + duration of `processExpiryWarnings()` (72 h before expiry) and `processExpiredSubscriptions()` (renew if balance ≥ price, else downgrade to FREE). **One application instance only** (see section 13) |

## 9. Feature flows worth knowing

**Upload wizard** (`UploadController` + `document_upload.jsp`):
1. `upload` checks the extension (allow-list) and the per-file cap, saves the file as `STORAGE_DIR/<uid>/<uuid>.<ext>`, checks the magic bytes (deletes it again on a mismatch), and inserts a `documents` row (PRIVATE, PENDING) whose `cloud_storage_url` is that key. It extracts text inline (PDFBox/POI) into `document_extracted_text` and marks READY, then redirects to `?step=edit`.
2. `confirm` sets the title/folder/sharing. If a same-title document exists in that folder it goes to `?step=duplicate`.
3. `replace` points the old document at the new file (DB first), removes the pending row, and only then deletes the old file. `keepBoth` renames the title to `"Title (n)"`. `cancel` deletes the pending row, then its file. The file is never renamed: only the title changes.
4. Suspended users can't set PUBLIC (they're silently downgraded to PRIVATE).

**Chatbot** (`ChatBotController`):
- It checks the daily quota (`subscriptions.ai_prompt_limit_per_day`, reset 24 h after `last_prompt_reset`), stores the user message, sends the **whole session history** to Gemini, then loops up to `MAX_AI_LOOP` times:
  - `RESPONSE:<text>` → final answer;
  - `SEARCH…` → injects the user's folder/document tree as a system message and asks again;
  - `VIEW/<docId>` → injects that document's extracted text and asks again (no ownership check, F-06).
- Tool messages are stored with `display=0`. Bot replies are rendered client-side with `marked`.

**Reports**: the reporter picks a `reason_code`; the document's `total_report_score += base_score`. When the score is ≥ `auto_flag_threshold`, `is_flagged = 1`. Flagged documents sort last and are hidden from others in Explore. Admins resolve reports in `AdminReportController`.

**Wallet / Premium**: the user creates a DEPOSIT (PENDING, integer coins). An admin sets SUCCESS → `WalletService` flips the status conditionally and adds the amount in the same transaction. `buyPremium` → `PremiumService.purchase`: claim tier 3 (refused if already active), deduct the price, record the WITHDRAW row, all or nothing. The scheduler calls `PremiumService.renew` for expired users and downgrades when the balance is short.

**Sessions**: the timeout is `SESSION_TIMEOUT_MINUTES` (default 30; `Listener.SessionTimeoutListener` sets it on each new session, `web.xml` keeps 30 as the container fallback). SessionSyncFilter refreshes role/tier/balance every 60 s and kicks banned or deleted users out.

## 10. Gotchas

- `src/java/Filter/` was once misspelled `FIlter` (fixed in T0.4). On a clone that still has the old directory name in an IDE cache, clean and rebuild.
- Annotated `@WebFilter`s have **no defined order**. Filters are declared in `web.xml` (SecurityHeadersFilter, RememberMeFilter, SessionSyncFilter, AuthFilter, CsrfFilter). Do not add `@WebFilter`.
- **A new mutating action must be added to `Utils.Csrf.MUTATING_ACTIONS`** (so GET answers 405) and invoked by POST: a `<form method="post">`, a `fetch` with `method: 'POST'`, or an `<a data-post data-confirm="...">` link. `web/js/csrf.js` (loaded by `WEB-INF/jspf/csrf_head.jspf`, which every page includes before `</head>`) adds the token to all of these. Never put the token in a GET URL.
- **A new page or controller is "authenticated" by default.** To make it public or admin-only add it to the lists in `Utils/AccessRules.java`. A missing public page shows up as a redirect loop to `login.jsp`.
- `AuthFilter` sets request encoding to UTF-8 before reading `action`. Do not read request parameters in a filter before that, or Vietnamese form values get mangled.
- On a FORWARD, `request.getServletPath()` is the forward target. The `action` parameter is the original one unless the forward URL has its own query string (e.g. `DocumentController` forwards to `/MainController?action=editDoc&docId=...`), in which case the forward's value wins; `AuthFilter` re-reads it on every dispatch, so it classifies what the target will actually see.
- `SystemConfigController` is mapped twice (annotation + `web.xml`). That works because the mappings are identical, but keep it in mind.
- `getFolderById`, `DocumentDAO.findById`, `ChatSessionDAO.getSessionById` are **unscoped lookups**. Always follow them with an ownership/`DocumentAccess` check.
- **Files are only touched through `Utils.FileStorage`** (`resolve`/`fileOrNull`/`delete`/`deleteUserFiles`). Never build a path from `cloud_storage_url` yourself, never call `getRealPath` for uploads. Delete the DB row first and the file after (`deleteDoc`, `adminDeleteDocument`, `deleteFolder`, account deletion all do). New code that stores a file must use `FileStorage.save` and `FileTypes` (extension allow-list + `contentMatches`).
- **Escape every value you print** (Conv §3): `<%= Utils.Html.esc(x) %>` in scriptlets, `<c:out>`/`fn:escapeXml` in EL, `data-*` attributes instead of `onclick='fn("...")'`. `T31Test` renders the admin pages with hostile data and fails on any raw payload; add the new page to it when you convert one.
- **Money and "exactly once" changes** (Conv §8): never read a value in Java and write it back. Use `UserDAO.adjustBalance`, a conditional UPDATE and its row count, and run multi-step changes through `Model.Service.Tx`. `ReportService` locks the document row first (score update) so reports on one document queue up.
- **Unique names** (T4.6): a DAO that writes a folder name, document title or friendship throws `DuplicateNameException` on a clash; the controller must catch it (the generic `catch (Exception)` would send the user to the system-error page). New upload code must not write the real title before `confirm`: the pending row keeps the placeholder from `UploadController.pendingTitle`.
- **Failures** (Conv §5-§7): a controller catch-all calls `Utils.Errors.systemError(request, response, LOG, "what", e)` (log once + error page / JSON envelope / text). Never `e.getMessage()` in a response, never redirect to the login page for an error, never `System.out`. A new JSON endpoint goes through `Utils.ApiResponse` and `AccessRules.isJsonEndpoint`, and its JS reads `data.ok`.
- **Audit** (Conv §12): an admin or money action ends with `AuditLog.record(...)`; names are in `Utils.AuditActions`. It never throws and is not part of the action's transaction.
- **DB down is an error, not an answer**: with DAOs that throw, code such as `getUserById(...) == null -> log the user out` must only see "not found" (`SessionSyncFilter` shows the pattern: catch `RuntimeException`, answer with `Errors`).
- Comments are a mix of Vietnamese and English. User-facing strings are Vietnamese, so keep them Vietnamese.
- Many JSPs contain scriptlets that call DAOs directly (e.g. `user_dashboard.jsp`, `login.jsp`). Grep JSPs too when you change a DAO signature.
- The seeded `user@gmail.com` uses tier 1 (Guest), but registration uses tier 2. The tier ids are magic numbers (F-70).

## 11. Configuration and the first admin (T0.2 / T0.3)

**Local setup.** Copy `docs/remediation/app.properties.example` to `%USERPROFILE%\.aistudyhub\app.properties` and fill in the
required keys (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `SMTP_USER`, `SMTP_PASSWORD`, `STORAGE_DIR`, and `GEMINI_API_KEY` while
`AI_ENABLED` is not `false`). Environment variables and `-D` system properties override the file. If Tomcat runs as a service its
`user.home` differs, so point `AISTUDYHUB_CONFIG` at the file instead. At startup `ConfigValidationListener` logs which required
key names are missing; any code path that needs a missing key throws `Missing required config: KEY`.

**There is no default admin.** The app no longer seeds `admin@gmail.com` / `user@gmail.com` unless `DEV_SEED_TEST_USERS=true`
(plus `DEV_SEED_PASSWORD`), which is for a local machine only and logs a WARNING.

**Creating the first admin on a real database:**

1. Generate a BCrypt hash locally (JDK 9+, run from the repo root; the password never leaves your machine):
   ```
   jshell --class-path web/WEB-INF/lib/jbcrypt-0.4.jar
   jshell> org.mindrot.jbcrypt.BCrypt.hashpw("<choose a strong password>", org.mindrot.jbcrypt.BCrypt.gensalt())
   ```
2. Insert the user (tier 3 matches what the old seed used; adjust to your tier ids):
   ```sql
   INSERT INTO users (username, email, password_hash, role, tier_id, status)
   VALUES (N'<admin name>', N'<admin email>', N'<bcrypt hash from step 1>', 'ADMIN', 3, 'ACTIVE');
   ```
3. Existing databases that were started with an older build still hold the seeded rows. Delete them or give them a new password:
   ```sql
   SELECT user_id, email, role FROM users WHERE email IN ('admin@gmail.com', 'user@gmail.com');
   -- then either DELETE them (check their documents first) or UPDATE users SET password_hash = '<new bcrypt hash>' WHERE email = '...';
   ```

## 12. Logging, request id, error pages, audit (Phase 5)

- **Logging**: `java.util.logging`, one `Logger` per class. `Listener.LoggingListener` (in `web.xml`) puts a console handler (stderr, i.e. `catalina.out`) with `Utils.RequestLogFormatter` on the loggers `Controller`, `Filter`, `Listener`, `Model`, `Utils` and sets their level from `LOG_LEVEL` (default `INFO`; `FINE` for more). Line format: `2026-11-30 11:23:04.716 SEVERE [<request id>] Controller.FooController - message`, stack trace below. `[-]` = outside a request (startup, scheduler). Tomcat's own log is untouched. To change the level set `LOG_LEVEL` in `app.properties` and restart/redeploy.
- **Request id**: `RequestIdFilter` sets `X-Request-Id` (a valid inbound one is reused, `[A-Za-z0-9-]{8,64}`), the `requestId` request attribute and `Utils.RequestContext`. The error page and `Errors.systemMessage` print it so a user can quote it; search the log for it to find the stack trace.
- **Error pages**: `web/error.jsp` via `web.xml` (400/401/403/404/405/500 + `Throwable`). Page flows with a *known* problem still redirect with `?error=<code>`; only unexpected failures go to the error page.
- **JSON endpoints** (ForgotPasswordController, SessionController JSON actions, `toggleBookmark`): `{"ok":true,...}` / `{"ok":false,"code","message"}` + a real status. The chat endpoint stays `text/plain` (D-28).
- **Audit**: see CONVENTIONS §12 and the TASKS T5.6 notes for the list of actions. Query example: `SELECT TOP 100 * FROM audit_log ORDER BY audit_id DESC;` and join on `request_id` with the application log.


## 13. Data, lists, quotas and background work (Phase 6)

- **Pool**: `Utils.DBUtils` (D-32). Every list page asks for one page at a time: Explore (24), admin users / transactions / public documents / the report list of a document (20), see CONVENTIONS §13 for the pattern. The guest page shows the first Explore page only.
- **Quota**: `UploadController` compares the user's used storage with `subscriptions.total_storage_mb` of the tier in `users.tier_id` (D-34), and the file size with `max_storage_mb`. Changing either on the admin config page applies to the next upload.
- **Scheduler**: `SubscriptionScheduler` is a single-thread job inside the web application. It assumes **one running instance** of the application per database. If two instances ran, renewals and downgrades would still happen once (each is a conditional UPDATE: `WHERE tier_id = PREMIUM AND expires_at <= now`, T4.3), but both would send the warning e-mails. Run one instance, or move the job out of the web application before scaling out.
- **AI calls**: `ChatBotController` -> `GeminiService`; failures reach the user as 504 / 422 / 502 / 503 / 500 with their own text (D-36) and the reserved prompt is refunded. Look for `gemini call userId=... outcome=... ms=... totalTokens=...` in `catalina.out` to see cost and latency per user.
- **Build check**: `bash docs/remediation/verify/build-check.sh` (T6.7).
