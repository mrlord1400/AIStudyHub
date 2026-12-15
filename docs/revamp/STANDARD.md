# Coding Standard

Applies to everything written or changed in the revamp. The security rules in `docs/remediation/CONVENTIONS.md` still apply; where this file and that one differ on naming or layout, this file wins.

## 1. Comments

- No comments in new or changed code: Java, JSP, tags, JS, CSS, SQL, XML.
- Names and small methods carry the meaning. If a line needs an explanation, rename or extract.
- The reason behind a rule goes in `docs/`, not in code.

## 2. Language

- Identifiers, logs and exception messages are English.
- User-visible text is Vietnamese and lives in the JSP, tag or servlet that shows it.

## 3. Naming

| Thing | Style | Example |
|---|---|---|
| Package | lowercase, under `com.aistudyhub` | `com.aistudyhub.dao` |
| Class | `PascalCase` with a role suffix | `DocumentServlet`, `UserDao`, `WalletService` |
| Model class | `PascalCase`, no suffix | `Document`, `Tier` |
| Method, field, parameter, local | `camelCase`, a verb for methods | `findById`, `docId` |
| Constant | `UPPER_SNAKE` | `MAX_DEPOSIT` |
| URL | `kebab-case`, plural nouns, ids as path segments | `/documents/12/edit` |
| JSP, tag, JS, CSS file | `kebab-case` | `document-edit.jsp`, `page-header.tag` |
| Request attribute | `camelCase`, same name as the model it carries | `users`, `document`, `pager` |
| Request parameter | `camelCase` | `docId`, `folderId`, `sessionId` |
| Database table and column | unchanged (`snake_case`) | `document_reports` |

One concept has one name everywhere. A document id is `docId` in parameters and variables, never `documentId` or `id` in one place and `docId` in another.

## 4. Layers

- **Servlet** (`web`): reads the request, calls a service or DAO, sets request attributes, forwards to a view or redirects. No SQL, no HTML, no business rules.
- **Service**: business rules and transactions (`Tx`). No servlet types.
- **DAO**: SQL only. One row mapper per entity. Throws `DataAccessException`.
- **View** (`WEB-INF/views`): JSTL and EL only. No scriptlets, no DAO calls, no login redirects (the filters decide access).
- A class over about 300 lines or a method over about 50 lines is a sign to split it.

## 5. Views

- A page chooses a layout tag and fills in its content. Head, CSRF include, sidebar and `<main>` live only in the layout.
- Structured markup that appears twice becomes a tag file under `WEB-INF/tags/ui`. Plain styling becomes a class in `web/css/src/app.css`.
- No inline `<script>`, `<style>`, `style=""` or `onclick`. A page script lives in `web/js/pages/<page>.js` and reads values from `data-*` attributes.
- Escape every printed value (`<c:out>`, `fn:escapeXml`). Never put user data in a script block.
- Tailwind class names are written whole in the source, never assembled from strings, so the CSS build can see them.
- Colours and spacing that appear more than once get a name in `tailwind.config.js`.

## 6. URLs and methods

- GET never changes state. Every write is POST with the CSRF token.
- Registering a route is the only way to expose an action. An unknown path is 404, a wrong method is 405.
- Access is decided in `AccessRules` by path and written down in one place. A new route is authenticated by default.

## 7. Tests and checks

- New decision logic gets a unit test in `test/`. New behaviour a user can reach gets a check in the offline harness or the security script.
- A harness check changes its URLs and names only. Never remove or weaken an assertion without saying so in the PR.
- Every PR that touches a page runs the screenshot comparison (`docs/revamp/verify/shots/README.md`) and lists what changed on purpose.

## 8. Git

- One step per branch, named `revamp/fix/f_r<step>_<slug>`, from `origin/revamp/d_dev`.
- Commit messages start with the step id (`R5:`). One logical change per commit.
- Never commit secrets, screenshots or machine-specific `nbproject/*` changes.
