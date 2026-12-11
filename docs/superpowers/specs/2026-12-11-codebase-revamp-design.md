# Codebase revamp: design

Date: 2026-12-11. Base: `origin/revamp/d_dev` @ `a6fe368` (merge of PR #138). Design approved in conversation; this document awaits the user's review.

## 1. Goal

The same features, in a codebase the team can read and change without copying code.

Success means:

- The shell (head, sidebar, `<main>`) and each UI component exist in one place.
- No JSP holds Java code, a DAO call, an inline `<script>`, an inline `<style>` or an `onclick`.
- No comments in application code.
- One naming scheme and standard Java package names.
- Clean URLs, with one way to reach each action.
- Every security rule from the remediation still holds.

## 2. Decisions taken

| Topic | Decision |
|---|---|
| Look | Same design. Where pages differ, the most common version wins. |
| Comments | All comments are removed, and new code gets none. |
| CSS | Tailwind v3 standalone CLI. The built `web/css/app.css` is committed. The Play CDN goes. |
| Naming | Internal renames everywhere, and clean URLs. Old URLs stop working, except one redirect (section 6.4). |
| Delivery | Mechanical whole-repo changes first, then foundations, then one feature at a time. |
| Theme | Pages are always dark today, so unused light styles are deleted. |

Unchanged: Java 8, Servlet 3.1, JSP, Ant, Tomcat, SQL Server, no framework, Vietnamese UI text, database schema.

Out of scope: new features, schema changes, Maven or a framework, mobile layout.

Assumption: nobody else changes these files while the revamp runs.

## 3. Problems this addresses

Measured by reading code and pattern counts on the base commit; counts are approximate.

- 23 pages carry their own `<aside>`; `.sidebar` is defined in 21 pages; `.btn-primary` has several versions.
- 342 inline `<svg>`; the brand colour `#5c3cf5` is typed 45 times.
- About 760 Vietnamese comment lines in Java and 210 in web files.
- `DocumentController.processRequest` is one method of about 545 lines; `UserDAO` and `DocumentDAO` are about 870 lines each.
- Mixed naming: `FileExplore.jsp`, `friendMain.jsp`, `admin_manageUser.jsp`; `user_list` and `publicDocuments`; `docId` and `documentId`.
- 13 JSPs create DAOs; 24 JSPs repeat the login redirect that `AuthFilter` already does.
- Links go through `MainController`, straight to a controller, or straight to a JSP.
- The "Ví xu" link on 6 pages points at `CreditWallet.jsp`, which needs data from the controller, so history and totals should show empty. Not verified at run time. Fixed by the shared sidebar.
- `register.jsp` and `share_document.jsp` are stubs, and about 12 DAO and utility methods have no caller in `src/` or `web/`.
- No `.editorconfig` or `.gitattributes`; `nbproject/` is both tracked and ignored.

## 4. Order of work

One branch and one PR per step, named `revamp/fix/f_r<step>_<slug>`, from `origin/revamp/d_dev`. The user approves every merge. Each step gets its own implementation plan. The app works after every step.

| Step | Content |
|---|---|
| 1 | Safety net: screenshot script and seed data, coding standard, `docs/revamp/`, `CLAUDE.md` pointer |
| 2 | Remove all comments |
| 3 | `.editorconfig`, `.gitattributes`, move packages to `com.aistudyhub.*` |
| 4 | Foundations: CSS build, layout and UI tags, EL functions, `BaseServlet`, `a11y-check.js` update |
| 5 | Admin slice (pilot) |
| 6 | Documents, folders, upload, search |
| 7 | Chat |
| 8 | Wallet and membership |
| 9 | Friends, profile, reports |
| 10 | Login, register, password reset, guest |
| 11 | Remove `MainController`, `MUTATING_ACTIONS`, old access entries and dead code; turn on `scripting-invalid`; rewrite `CODEBASE.md` |

A feature slice (steps 5 to 10) does all of this for its feature: new servlets and URLs, JSPs renamed and moved under `WEB-INF/views`, data loading moved out of views, large classes split, shared tags used, page scripts moved to `web/js/pages`, names aligned, old URLs removed, tests updated.

## 5. Step notes

### 5.1 Safety net

The screenshot script drives headless Edge over every page, as each role, on a throw-away database built from `ASH_Database.sql` plus seed data. It never touches `ai_study_hub`. The script and seed are committed; the images are not, since they can be regenerated from the base commit.

### 5.2 Comment removal

- In scope: `src/java`, `test/`, `web/` (JSP, JSPF, JS, XML), `ASH_Database.sql`, `db/migrations/`.
- Not touched: NetBeans generated files (`build.xml`, `nbproject/`), `app.properties.example`, `docs/`.
- Use a tool that tokenizes each language, not a regular expression, so `//` inside strings and URLs survives.
- Proof for Java: class files compiled with `javac -g:none` are identical before and after.
- Proof for views: rendered HTML matches once HTML comments are ignored. JS tests and the harness pass.
- Before deleting, move operator instructions found in migration script headers, and any rule recorded only in a comment, into `docs/`.

### 5.3 Package move

```
com.aistudyhub.web        servlets
com.aistudyhub.filter
com.aistudyhub.listener
com.aistudyhub.service
com.aistudyhub.dao        UserDao, DocumentDao, ...
com.aistudyhub.model      former DTOs
com.aistudyhub.util
```

Also update `web.xml`, JSP imports, the logger roots in `LoggingListener`, the offline harness, `build-check.sh`, `security-regression.sh` and the `StorageMigration` commands in the docs.

## 6. Backend and routes

### 6.1 BaseServlet

Each servlet extends `BaseServlet` and registers `get(path, handler)` and `post(path, handler)`. An unknown path answers 404 and a wrong method answers 405. This replaces the `action` switches and, in step 11, the `MUTATING_ACTIONS` list. `BaseServlet` also loads the current user for page renders, so the sidebar balance and tier are fresh.

Business logic moves from large servlets into `service`. Each DAO has one row mapper per entity.

`Errors`, `ApiResponse`, the `?error=<code>` messages, audit logging and CSRF tokens behave as today.

### 6.2 Routes

`{id}` is numeric. `{code}` is a report reason code.

| Area | Route | Replaces (action) |
|---|---|---|
| Auth | `GET, POST /login` | `login.jsp`, `login` |
| | `POST /register`, `POST /logout` | `register`, `logout` |
| | `GET /password/forgot` | `forgot_password.jsp` |
| | `POST /password/otp`, `POST /password/otp/verify` | `sendOTP`, `verifyOTP` |
| | `GET, POST /password/reset` | `reset_password.jsp`, `processResetPassword` |
| | `GET /guest` | `guest` |
| Documents | `GET /explore`, `GET /search` | `explore`, `SearchController` |
| | `GET /documents/{id}` | `viewPublicPage` |
| | `GET /documents/{id}/file` | `viewDoc` |
| | `GET /documents/{id}/manage` | `viewPage` |
| | `GET /documents/{id}/download` | `downloadDoc` |
| | `GET, POST /documents/{id}/edit` | `editDoc`, `updateDoc` |
| | `POST /documents/{id}/delete`, `/sharing`, `/bookmark` | `deleteDoc`, `updatePermission`, `toggleBookmark` |
| | `GET, POST /documents/{id}/report` | `report`, `createReport` |
| | `POST /reports/{id}` | `updateReport` |
| Upload | `GET, POST /documents/upload` | `document_upload.jsp`, `upload` |
| | `POST /documents/upload/confirm`, `/replace`, `/keep-both`, `/cancel` | `confirm`, `replace`, `keepBoth`, `cancel` |
| Folders | `GET /folders`, `GET /folders/{id}`, `POST /folders` | `viewFolder`, `createFolder` |
| | `GET, POST /folders/{id}/edit`, `POST /folders/{id}/delete` | `editFolder`, `updateFolder`, `deleteFolder` |
| Chat | `GET, POST /chat`, `GET /chat/{id}` | `chatMain`, `createSession`, `viewSession` |
| | `POST /chat/{id}/messages` | `ChatBotController` |
| | `POST /chat/{id}/rename`, `/pin`, `/delete`, `/messages/delete` | `updateSessionName`, `pinSession`, `deleteSession`, `deleteMessagesFrom` |
| | `GET /chat/search` | `findSessionByName` |
| Wallet | `GET /wallet`, `POST /wallet/deposits` | `listTransactions`, `wallet`, `createTransaction` |
| | `GET /membership`, `POST /membership/purchase` | `Membership.jsp`, `buyPremium` |
| Friends | `GET /friends`, `/friends/pending`, `/friends/blocked`, `/friends/search` | `friendList`, `pendingList`, `blockedList`, `findUserByEmail` |
| | `POST /friends/requests`, `/friends/{id}/status`, `/friends/{id}/delete` | `createFriendship`, `updateFriendshipStatus`, `deleteFriendship` |
| Profile | `GET, POST /profile`, `POST /profile/delete` | `profile`, `updateProfile`, `deleteAccount` |
| Admin | `GET /admin` | `listDashboard` |
| | `GET, POST /admin/users` | `listUsers`, `createUser` |
| | `POST /admin/users/{id}`, `/admin/users/{id}/delete` | `updateUser`, `deleteUser` |
| | `GET /admin/documents`, `/admin/documents/{id}` | `listPublicDocs`, `adminViewDoc` |
| | `GET /admin/documents/{id}/reports`, `POST /admin/documents/{id}/delete` | `adminReportList`, `adminDeleteDocument` |
| | `POST /admin/reports/{id}/status`, `/admin/reports/{id}/delete` | `adminUpdateReportStatus`, `adminDeleteReport` |
| | `GET /admin/transactions`, `POST /admin/transactions/{id}` | `adminListTransactions`, `adminUpdateTransaction` |
| | `GET, POST /admin/report-reasons`, `POST /admin/report-reasons/{code}`, `/{code}/delete` | `reportConfig*` |
| | `GET, POST /admin/tiers` | `/admin/system-config` |
| | `GET, POST /admin/profile` | `admin_profile.jsp`, `updateAdminProfile` |

### 6.3 Access rules

- Default deny stays: anything not listed needs a signed-in user.
- Everything under `/admin` needs an admin. Matching stays case-insensitive.
- Public: an explicit list (the auth routes, `/guest`, `/`, `/index.jsp`, `/css/app.css`, and each script a public page loads) plus `GET /documents/{id}` and `GET /documents/{id}/file`.
- `AuthFilter` also runs on FORWARD today. A forward to `/WEB-INF/views/` must pass through, or public pages would send guests to the login page. The container already blocks direct requests under `/WEB-INF`. Step 11 removes the FORWARD mapping if no servlet forwards to another servlet.
- A unit test lists every registered route and asserts its access level.

### 6.4 The one legacy redirect

The AI chat stores folder links in the database. `/FolderController?action=viewFolder[&folderId=N]` therefore redirects to `/folders[/N]`.

## 7. Views

```
web/WEB-INF/views/<area>/<kebab-name>.jsp
web/WEB-INF/tags/layout/   app.tag  admin.tag  public.tag
web/WEB-INF/tags/ui/       sidebar  icon  page-header  dialog  alert  toast
                           badge  stat-card  empty-state  pager
web/css/src/app.css        shared component classes
web/css/app.css            built and committed
web/js/                    shared helpers
web/js/pages/              one file per page that needs one
```

- A page picks a layout and fills in its content. Head, CSRF include, sidebar and `<main>` live only in the layout.
- Markup with structure becomes a tag file. Plain styling such as buttons and inputs stays a CSS class.
- JSPs and tags use JSTL and EL. Output stays escaped with `<c:out>` or `fn:escapeXml`.
- Scripts read values from `data-*` attributes.
- Two EL functions format dates and coins.
- Brand and surface colours get names in `tailwind.config.js`. Class names are written whole, so the CSS build can find them. A build script is committed; the Tailwind binary is not.
- Each PR that unifies differences lists them with before and after screenshots.

## 8. Coding standard

Written in full in `docs/revamp/STANDARD.md` during step 1.

- No comments. Names and small methods carry the meaning; reasons behind rules go in docs.
- `PascalCase` classes (`UserDao`, `DocumentServlet`), `camelCase` members, parameters and attributes (`docId`, `users`), `kebab-case` URLs, JSP and JS files.
- English identifiers, Vietnamese UI text.
- UTF-8, 4 spaces, consistent line endings.
- The security rules in `docs/remediation/CONVENTIONS.md` still apply.

## 9. Verification for every PR

- `build-check.sh`, unit tests, the offline harness, JS tests, `a11y-check.js` and `security-regression.sh` pass.
- Harness checks change their URLs and names only. No assertion is removed or weakened without telling the user.
- Screenshots of touched pages are compared with the baseline.
- Anything not verified is stated in the PR.

## 10. Risks

| Risk | Handling |
|---|---|
| A URL change opens an access hole | Default deny, route access test, security script updated in the same PR |
| A link or form still points at an old URL | Search for the old name before removing it; click through the slice |
| Removed comments held a non-obvious reason | Move it to `docs/` in step 2; git history keeps the rest |
| A class is missing from the built CSS | Screenshot comparison; no assembled class names |
| Runtime checks and migrations from remediation phases 2 to 6 are still listed as pending | A bug found during the revamp may predate it; compare against the base commit |
