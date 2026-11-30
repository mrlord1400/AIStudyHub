# Remediation Status

**Last updated:** 2026-11-30 — Phase 3 merged to `revamp/d_dev` (PR #133). **Phase 4 (T4.1-T4.7) implemented** on `revamp/fix/f_t4_money_concurrency` and checked offline (`T4Test`, 100 checks, real threads on H2; whole harness 621 checks green; an independent Opus review found one blocker (account deletion vs the new folder constraint) and several should-fix items, all fixed and re-checked). Not run against a real Tomcat + SQL Server or a browser, and migration 002 has never run on SQL Server.
**Current phase:** 4 — Money & concurrency (code done; awaiting independent review, the user's migration, runtime checks and PR approval)
**Next task:** Phase 5 (T5.1 logging first); T5.3-T5.5 also finish the error text the Phase 4 paths still show.

> Update this file at the end of every session (see README → Session protocol). Keep it short. History goes
> in the *Session log*; detail goes in TASKS.md.

## Snapshot

| Phase | Done / total | State |
|---|---|---|
| 0 Containment | 4 / 4 | **done**, approved by the user 2026-11-27 |
| 1 Authorization | 8 / 8 | **done**, approved by the user 2026-11-27 (PR #131) |
| 2 File storage | 0 / 3 (3 implemented, `[~]`, awaiting runtime verification) | merged (PR #132); runtime checks + T2.2 migration pending |
| 3 Browser security | 0 / 5 (all implemented, `[~]`, awaiting runtime verification) | merged (PR #133); runtime checks + migration 001 pending |
| 4 Money & concurrency | 0 / 7 (all implemented, `[~]`, awaiting runtime verification) | in review |
| 5 Failure & observability | 0 / 6 | not started |
| 6 Data, config, ops | 0 / 8 | not started |
| 7 Tests | 0 / 3 | not started |
| 8 UI & accessibility | 0 / 3 | not started |

## Risk right now (what is still exploitable)

Every critical finding is still open. The worst, in order:
1. ~~Anyone can create an admin or change any user via `/AdminController` (F-01).~~ Closed in code by T1.1 (path gate + in-controller check); needs the curl check on a real instance.
2. ~~Every deployment has `admin@gmail.com` / `123` (F-02).~~ Closed with Phase 0 (no seeding by default; cleaning existing databases was the user's T0.3 step 4, covered by the Phase 0 approval).
3. ~~Uploading a `.jsp` gives remote code execution, and private files are downloadable by URL (F-05).~~ Closed in code by T2.1-T2.3 (files outside the web root, allow-list + content check, `/uploads/**` = 404). Needs the checks on a real instance **and the T2.2 migration run**, otherwise old documents answer 404.
4. ~~Any user can edit or delete any document, or read any chat (F-03, F-06).~~ Closed in code by T1.2-T1.4 (F-04 FRIENDS_ONLY and F-10 friendship too). The "any logged-in user can read any file by URL" gap is closed by T2.1.
5. Stored XSS (F-07) and the session/CSRF/brute-force gaps (F-09): closed in code by T3.1-T3.5; need the click-through on a real instance. Secrets are no longer in the source tree (F-08); they remain in git history, which is acceptable once rotated (D-05, T0.1 closed).

## In progress

- **Phase 4 (T4.1-T4.7)** on branch `revamp/fix/f_t4_money_concurrency` (one branch, from `origin/revamp/d_dev` @ `3b9ee65`, the merge of PR #133; commits: T4.7, T4.1-T4.5, T4.6, docs). All are `[~]`: implemented and checked offline; the per-task notes in `TASKS.md` say what was **not** verified.
- Phase 3 is merged (PR #133); its runtime checks below are still the user's.

## Blocked / waiting on the user

- **Before the first run of the Phase 4 branch: run the T4.6 migration** on your SQL Server database. First `db/migrations/002_unique_names_report.sql` (read-only: lists the folders/documents it would rename and the reverse-duplicate friendships it would **delete**), then `db/migrations/002_unique_names.sql` (rollback: `002_unique_names.rollback.sql`), and record it under *Migrations*. It has only been reviewed by reading (the harness is H2). Without it nothing breaks: the code works with or without the constraints, but the races stay open. **If you run the new code first and the migration later**, abandoned unconfirmed uploads already carry a placeholder title (`<name> [đang tải lên xxxxxxxx]`); they are harmless.
- **Runtime verification of Phase 4** (Conv §11), highest value first: (1) wallet: create a 50.000 deposit as a user, approve it from the admin page in **two tabs at once**: the balance rises once, the other tab says it is already completed; (2) `amount=1.5`, `-5`, `1e12` and `type=WITHDRAW` posted by hand to `createTransaction` are rejected; (3) with enough coins double-click Buy Premium: one deduction, one WITHDRAW row; with too few: nothing changes; (4) with the daily limit set to 3, send 10 chat messages in quick succession (e.g. the browser console): exactly 3 reach Gemini, the rest get 429; unplug the API key: a failed answer does not use a prompt; (5) report the same document from several accounts at once and delete one report as admin: the score is the exact sum; (6) create the same folder name twice quickly, and rename a document onto an existing title: a friendly message, no error page; upload the same file name twice and finish the wizard (duplicate step still appears).
- **Rolling the code back after migration 002** needs `002_unique_names.rollback.sql` too: the old upload code stores the plain title for unconfirmed uploads, so every second upload of the same file name would hit the constraint.
- **Please confirm D-23** (buying Premium while it is still active is refused, not extended; Q-2) and answer the earlier open questions.
- **Before the first run of the Phase 3 branch: run `db/migrations/001_remember_tokens.sql`** on your SQL Server database (creates `remember_tokens`; the rollback script undoes it) and record it under *Migrations*. Without it "remember me" fails closed (login with a password still works). **Every existing remember-me cookie stops working** (the 10-year unrevocable cookie is gone): users sign in once more. `REMEMBER_ME_SECRET` is no longer read; you can delete it from your `app.properties`.
- **Runtime verification of Phase 3** (Conv §11), highest value first: (1) log in, upload, delete a document and a folder, log out, and use the chat, friend buttons and the admin edit modals: all must still work now that every write is a POST with a token (`csrf.js`); (2) a hostile name (`"><img src=x onerror=alert(1)>`) in a username, folder, document, chat session and report reason shows as text on every page; (3) tick "remember me", close the browser, reopen: you are in; then log out and replay: you are not; (4) the 6th wrong password within a minute is throttled; "forgot password" sends one code per minute; (5) with HTTPS set `APP_HTTPS=true` and check the cookies carry `Secure`.
- Behind a reverse proxy the login/OTP limits key on the proxy's address unless Tomcat's `RemoteIpValve` is set up (T3.5 notes).
- **Before the first run of this branch: add `STORAGE_DIR` to your `app.properties`** (absolute path outside the web app, e.g. `C:/aistudyhub-data/uploads`; see the example file). Without it uploads fail closed and the startup log says `Missing required config: STORAGE_DIR`.
- **Run the T2.2 migration** (commands in the T2.2 notes in `TASKS.md`): dry run first, read the counts, the per-extension list of documents that will NOT be migrated (decision D-17) and the "needs a human look" list, then `--apply`. Until then, existing documents answer 404 (their rows still hold `/AIStudyHub/uploads/...`). Record the run under *Migrations* below. The old `uploads/` folder is dead (404) but still on disk: delete it after you have opened a sample of old documents.
- **Runtime verification of Phase 2** with Tomcat and SQL Server (Conv §11), highest value first:
  (1) upload one file of each allowed type, then `x.jsp`, `x.html`, `x.exe` and a `.pdf` that is really HTML: the last three must be rejected with a message and leave nothing in `STORAGE_DIR`;
  (2) `GET /AIStudyHub/uploads/<anything>` must be 404 (for anonymous and logged-in);
  (3) view, download, replace, keep-both, cancel and delete a document; delete a folder with nested documents (this is the one path whose success branch H2 cannot run: the recursive CTE delete) and confirm the files vanish;
  (4) delete an account (own and via admin): `<STORAGE_DIR>/<uid>/` is gone;
  (5) a Free user uploading above 50 MB is refused (D-15 / Q-1: please confirm `max_storage_mb` is the per-file cap).
- The `app.properties` file (template: `docs/remediation/app.properties.example`) is still required to start the app; see `CODEBASE.md` §11.
- If your DB/Tomcat start still reads old values from somewhere (a `-D` flag, a service env var), those override the properties file.
- **Uncommitted working copy** on the user's local branch `fix-folder-error`: `GeminiService.java` contains a **live API key**. Don't commit it.
  Other uncommitted edits there (`UploadController`, `SubscriptionScheduler` period 60 s→60 min, `report_create.jsp`,
  `nbproject/*`) belong to the user's in-flight work and aren't on `revamp/d_dev`. The user decides whether to bring
  any of them over via a `revamp/fix/` branch. The scheduler period change is probably wanted.

## Open decisions (need the user's answer; the proposed default applies until answered)

| Id | Question | Proposed default |
|---|---|---|
| D-01 | Stay on NetBeans Ant + Tomcat? | Yes |
| D-02 | Where do secrets live locally? | `%USERPROFILE%\.aistudyhub\app.properties`, env vars override |
| D-04 | Money unit | Integer coins (matches `users.balance INT`) |
| D-05 | Rewrite git history to purge the old Gmail password? | No; rotation is enough |
| D-08 | Missing config key: log at startup and fail closed on use, rather than aborting deployment | Adopted in T0.2 (see CONVENTIONS) |
| D-12 | Admin may set a transaction to `PROCESSING` in addition to `SUCCESS`/`CANCELLED` (T1.7 text listed only the last two) | Adopted because the UI offers it; **please confirm** |
| D-13 | Flagged documents are visible only to their owner and admins on every access path | Adopted in T1.3 (matches Explore) |
| F-76 | The create-user form labels the `STUDENT` option "Premium (VIP)" but creates a Free account | Left as is; T8.3. **Which is intended?** |
| D-14 | `/uploads/**` answers 404 for everyone | Adopted in T2.1 |
| D-15 | Per-file upload cap = tier's `max_storage_mb` (read from the DB), at most 100 MB; 0 = no uploads | Adopted in T2.3, **please confirm** (this is Q-1) |
| D-16 | The T2.2 migration copies and never deletes unless `--delete-old`; suspicious rows are reported, not migrated | Adopted in T2.2 |
| D-17 | Documents with a file type outside the new allow-list (old `.doc`, `.xls`, `.zip`, ...) are not migrated and answer 404; alternative: migrate them as download-only attachments | **Open, please decide**; the T2.2 dry run prints how many per extension |
| Q-1 | Meaning of `subscriptions.max_storage_mb` vs `total_storage_mb` | `max_storage_mb` = per-file cap (now enforced, D-15), `total_storage_mb` = total quota (to confirm before T6.4) |
| Q-2 | Buying Premium while already Premium: extend or refuse? | **Refuse** (D-23, adopted in T4.3; the proposed default was extend; please confirm) |
| Q-3 | Refund the AI prompt when Gemini fails? | Yes (D-24, adopted in T4.5) |
| D-23..D-26 | See the Decisions log in `CONVENTIONS.md` (Premium refused while active, AI prompt refund, one unique constraint per table + placeholder upload titles, report flag semantics) | Adopted in Phase 4 |

## Migrations applied

| # | File | Applied to | Date | By |
|---|---|---|---|---|
| T2.2 | `Utils.StorageMigration` (CLI, commands in TASKS T2.2). Not a SQL file: it rewrites `documents.cloud_storage_url` | not run yet | | |
| T3.4 | `db/migrations/001_remember_tokens.sql` (rollback: `001_remember_tokens.rollback.sql`) | not run yet | | |
| T4.6 | `db/migrations/002_unique_names.sql` (dry run: `002_unique_names_report.sql`; rollback: `002_unique_names.rollback.sql`). Renames duplicate folders/documents, deletes reverse-duplicate friendships | not run yet | | |

## Branches

Model: [`docs/BRANCHING.md`](../BRANCHING.md). `main` is frozen. All work branches from and merges into `revamp/d_dev`.

| Branch | Purpose | State |
|---|---|---|
| `main` | pre-revamp archive | frozen at `09176ec`. Never touch |
| `revamp/d_dev` | integration branch (the new main) | created from `origin/main` @ `09176ec`; holds these docs |
| `fix-folder-error` | user's pre-revamp work | has uncommitted local changes (see Blocked); not part of the revamp |
| `revamp/fix/f_t0_containment` | T0.1–T0.4 (Phase 0) | merged to `revamp/d_dev` (PR #130) and approved by the user 2026-11-27 |
| `revamp/fix/f_t1_authorization` | T1.1–T1.8 (Phase 1) | merged to `revamp/d_dev` (PR #131) and approved by the user 2026-11-27 |
| `revamp/fix/f_t2_file_storage` | T2.1–T2.3 (Phase 2) | merged to `revamp/d_dev` (PR #132) |
| `revamp/fix/f_t3_1a_escape_admin_pages` | T3.1a-d, T3.2-T3.5 (all of Phase 3, one branch) | merged to `revamp/d_dev` (PR #133) |
| `revamp/fix/f_t4_money_concurrency` | T4.1-T4.7 (all of Phase 4, one branch) | implemented, checked offline; independent review: see the session log |

## Session log

| Date | Agent/session | Did | Left for next |
|---|---|---|---|
| 2026-11-26 | audit | Audited the codebase against the review checklist. Wrote `docs/remediation/*` (README, STATUS, TASKS, FINDINGS, CONVENTIONS, CODEBASE, app.properties.example), `docs/standards/review-checklist.md` and the root `CLAUDE.md` pointer. Added `docs/BRANCHING.md`; created `revamp/d_dev` from `origin/main` and committed the docs there | Start T0.1/T0.2 on `revamp/fix/f_t0_2_app_config`. User to answer the open decisions |
| 2026-11-26 | Phase 0 | Created `revamp/fix/f_t0_containment`. T0.4 renamed `FIlter`→`Filter`. T0.2 added `AppConfig` and `ConfigValidationListener` and moved the DB, SMTP, Gemini and remember-me secrets into config. T0.3 gated seeding behind `DEV_SEED_TEST_USERS` and removed the stored-hash password fallback. Updated CODEBASE (§3, §8, §10, new §11), CONVENTIONS (D-08) and the example properties | User: rotate secrets, create `app.properties`, delete seeded admin rows, run runtime checks, then tick T0.1–T0.4. Next code task: T1.1 |
| 2026-11-27 | Phase 1 | Closed Phase 0 in the docs. Created `revamp/fix/f_t1_authorization` from `origin/revamp/d_dev` (17f4bde). T1.1 `Access`/`AccessRules`/`AuthFilter` + `web.xml` filter order; T1.2 owner-scoped document mutations; T1.3 `DocumentAccess` + friendship check; T1.4 chat scoping; T1.5 friendship state machine in SQL; T1.6 folder-id ownership (also `FolderController`); T1.7 `Validation` + admin input checks; T1.8 sweep and the rewritten CODEBASE §5. Added `docs/remediation/verify/offline/` (229 checks). New findings F-74..F-76, new tasks T4.7 and T8.3, decisions D-09..D-13 | User: run the curl/click-through checks (see *Blocked*), answer D-12 / F-76, approve the PR. Next: T2.1 |
| 2026-11-27 | Phase 1 review | Independent review of the branch by a separate Opus agent: no authorization bypass found; harness re-run (229 then, 230 now). Four fixes made from it: (1) the admin error banner fragment was read as ISO-8859-1 (garbled Vietnamese; confirmed with Tomcat's Jasper) -> `pageEncoding` + a `*.jspf` property group in `web.xml`; (2) admin delete from `document_view.jsp` no longer removed the file -> `AdminReportController.adminDeleteDocument` deletes it after the DB delete via `Utils.StoredFiles`; (3) the new email regex rejected addresses registration accepts (`o'neil@x.com`, `dev@localhost`) -> made deliberately loose; (4) `FileExplore.jsp` bookmark JS now checks `response.ok`. Three doc inaccuracies corrected. Left as the reviewer noted: `createFriendship`'s `INSERT ... SELECT ... WHERE NOT EXISTS` is valid T-SQL by inspection but only ran on H2 | User: runtime checks (see *Blocked*), D-12 / F-76 answers, PR approval |
| 2026-11-27 | Phase 2 | Closed Phase 1 in the docs. Created `revamp/fix/f_t2_file_storage` from `origin/revamp/d_dev` (6110934). T2.1 `Utils.FileStorage` + `FileTypes`: uploads in `STORAGE_DIR/<uid>/<uuid>.<ext>`, `cloud_storage_url` holds the key, served only by `DocumentController` with `nosniff`, `/uploads/**` = 404 in `AuthFilter`, every delete path deletes the DB row before the file, account deletion removes the user's directory, `STORAGE_DIR` now required and validated at startup, `StoredFiles` removed. T2.2 `Utils.StorageMigration` (dry run default, copy not move). T2.3 extension allow-list, magic-byte checks, per-file cap from the tier, generic error text instead of exception messages in `UploadController`. Added `T2Test` (76 checks) and extended `Http` (shared session, multipart part) and `Db.str`. Decisions D-14..D-16; F-05 marked fixed in code | User: add `STORAGE_DIR`, run the T2.2 migration, run the checks in *Blocked*, confirm D-15/Q-1, approve the PR. Next: T3.1a (or T4.1 in parallel). Note: the user's `fix-folder-error` has uncommitted edits to `UploadController` that will conflict with this branch |
| 2026-11-27 | Phase 2 review | Independent review by a separate Opus agent: no blocker, three should-fix items, all fixed: (1) the migration tool advised `--delete-old` after a plain `--apply`, which cannot work (old paths are gone) -> advice corrected, `--delete-old` now deletes after all rows and only files no unmigrated row needs; (2) old files with types outside the allow-list silently become unreachable -> reported per extension, recorded as open decision D-17; (3) `confirm`/`keepBoth`/`cancel` used a file key kept in the session, so overlapping uploads could make two rows share a file -> the key now comes from the owner-checked DB row (session attribute removed), `replace` no longer deletes the old file when the pending row could not be removed. Also from the review: `0` in `max_storage_mb` now means "no uploads", stray files are cleaned up if an upload fails after saving, configuration errors are no longer reported as "file too large", `STORAGE_DIR` under Tomcat `webapps/` is flagged at startup. Known and left: `FolderController.deleteFolder` reads the tree's documents and deletes in two steps (a failed listing would orphan files); the Office preview in `viewDoc` writes document text unescaped (already T3.1d) | Re-review, then push |
| 2026-11-27 | Phase 3 (T3.1a) | Created `revamp/fix/f_t3_1a_escape_admin_pages` from `origin/revamp/d_dev` (c56f587). Added `Utils.Html`, `web/js/security.js`, pinned marked/DOMPurify tags with SRI (Conv §3), `/js/security.js` public (D-18). Escaped every dynamic value on the eight `admin_*.jsp` pages and `AdminLayout.tag`; the inline `onclick` handlers that interpolated values now read `data-*`. New harness piece `Web.java` + `T31Test`: the real `web.xml` and JSPs on embedded Tomcat 9 (the first JSP compile/render in the offline harness), 17 checks; all 8 page checks fail on the pre-change JSPs | Review, then push. Next: T3.1b (chat). `profile.jsp` and other user pages still render hostile names raw (T3.1d) |
| 2026-11-27 | Phase 3 (T3.1b-T3.5) | Continued on the same branch, one commit per step. **T3.1b-d**: Gson for server data in JS, `escapeHtml`/`renderMarkdown` in templates, `c:out`/`Html.esc` everywhere, `data-*` instead of interpolated `onclick`, preview CSP, `EmailUtil` escapes; `T31Test` renders 25 pages and compiles every JSP. **T3.2**: `Csrf` + `CsrfFilter` + `csrf.js` + `csrf_head.jspf`, POST-only logout/delete links (`data-post`), GET on mutating actions = 405; found and fixed `logout` existing only in `doGet`. **T3.3**: `SecurityHeadersFilter`, session cookie flags, new session id and token at login, banned-before-password. **T3.4**: `remember_tokens` migration, selector/validator service + `RememberMeFilter`, `CookieUtil`/`REMEMBER_ME_SECRET` removed. **T3.5**: `RateLimiter`/`AuthLimits`, login throttle, OTP with `SecureRandom`, per-code attempts, no email-wide lock. New harness pieces `Web` (embedded Tomcat) and `T31Test`-`T35Test`; decisions D-18..D-22. The T3.1a reviewer's fixes were applied before the rest (DOMPurify 3.5.0 instead of 3.1.6 which has published advisories) | Independent review of the whole phase, then push. User: run the migration, the runtime checks above, answer the open decisions, approve the PR. Next: Phase 4 |
| 2026-11-30 | Phase 4 (T4.1-T4.7) | Created `revamp/fix/f_t4_money_concurrency` from `origin/revamp/d_dev` (3b9ee65, Phase 3 already merged). **T4.1** `UserDAO.adjustBalance` (one conditional UPDATE), `Model.DAO.DataAccessException`, `Model.Service.Tx`. **T4.2** `WalletService` (conditional status transition + credit in one transaction). **T4.3** `PremiumService.purchase/renew` (claim tier, deduct, record, rollback on any failure; scheduler uses `renew`; D-23). **T4.4** DEPOSIT-only, integer coins in `[1, MAX_DEPOSIT]`, no price fallback. **T4.5** `tryConsumeAiPrompt` + refund on failure (D-24). **T4.6** migration 002 (report, apply, rollback), `UQ_folders_user_parent_name` / `UQ_documents_user_folder_title` / `UQ_friendships_pair`, `DbErrors` + `DuplicateNameException`, placeholder titles for unconfirmed uploads (D-25). **T4.7** `ReportService` (score adjusted in SQL, D-26). New `T4Test` (100 checks); `T2Test` expectations updated for the placeholder title. F-20..F-25 and F-75 marked fixed in code | Independent review of the branch, then push. User: run migration 002 (report first), the runtime checks above, confirm D-23. Next: Phase 5 |
| 2026-11-30 | Phase 4 review | Independent review by a separate Opus agent. **Blocker (fixed):** `deleteUserAndAssociatedData` NULLed every folder's parent, which violates `UQ_folders_user_parent_name` for same-named sub-folders under different parents, so deleting such an account (own or admin) always rolled back -> leaves-first delete. **Should-fix (fixed):** `UserDAO.updateUser` wrote stale `balance`/`tier_id` back (profile save vs deposit/purchase/renewal) -> `updateProfile`, `setBalanceIfUnchanged`, `setTier`; the flag was recomputed from one reason's threshold only -> `recomputeFlag` from the remaining reports (D-26 changed); TASKS notes had landed under T7.3. Nits fixed: scheduler runs warnings and renewals in separate try blocks, NULL `tier_id` / NULL score, `keepBoth` failure reported and title kept within 255, cooldown text from the DB clock, `TransactionController` errors no longer land on the login page, `002` sets QUOTED_IDENTIFIER, repairs the friendships trigger and adds a report index. Not done: case-insensitive collation and SQL Server deadlock behaviour remain unverified | User: migration 002, runtime checks, D-23. Next: Phase 5 |
