# Revamp Tasks

One branch and one PR per step. `[ ]` open, `[~]` in progress, `[x]` done and verified.

- [x] **R1 Safety net.** Screenshot tool, seed data, `STANDARD.md`, this folder, `CLAUDE.md` pointer.
  Verify: `node --test docs/revamp/verify/shots/*.test.js` passes (20 tests); two baseline captures compare with 0 changed pixels (done).
  Not verified by the baseline: open dialogs, hover and focus states, upload wizard steps, the reset-password page, narrow screens, other browsers.
- [ ] **R2 Remove all comments** from `src/java`, `test/`, `web/`, `ASH_Database.sql`, `db/migrations/`. Move operator instructions and any rule recorded only in a comment into `docs/` first.
  Verify: Java compiled with `javac -g:none` is byte-identical before and after; rendered HTML matches ignoring HTML comments; all checks pass.
- [ ] **R3 `.editorconfig`, `.gitattributes`, packages to `com.aistudyhub.*`.**
  Verify: build check, harness, security script; update `web.xml`, JSP imports, logger roots, harness, docs commands.
- [ ] **R4 Foundations.** Tailwind CLI build, layout and UI tags, EL functions, `BaseServlet`, `a11y-check.js` update.
- [ ] **R5 Admin slice (pilot).**
- [ ] **R6 Documents, folders, upload, search.**
- [ ] **R7 Chat.**
- [ ] **R8 Wallet and membership.**
- [ ] **R9 Friends, profile, reports.**
- [ ] **R10 Login, register, password reset, guest.**
- [ ] **R11 Cleanup.** Remove `MainController`, `MUTATING_ACTIONS`, old access entries, dead code; turn on `scripting-invalid`; rewrite `CODEBASE.md`.

Every slice step (R5 to R10) also: new servlets and clean URLs, JSPs moved under `WEB-INF/views`, data loading moved into controllers, large classes split, shared tags used, page scripts in `web/js/pages`, old URLs removed, tests and `pages.json` updated, screenshots compared with the baseline.
