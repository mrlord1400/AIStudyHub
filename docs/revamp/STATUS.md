# Revamp Status

**Last updated:** 2026-12-15.
**Current step:** 1, safety net, on `revamp/fix/f_r1_safety_net` (implemented and verified; waiting for the review and the PR).
**Visual baseline:** `$HOME/.aistudyhub/revamp-baseline` (35 PNGs, `report.json`, `meta.json`), captured 2026-12-15 on the unchanged application. Not in the repo. Two captures of it compare with 0 differing pixels.

## Steps

| Step | State |
|---|---|
| 0 Design spec | written, `revamp/fix/f_r0_revamp_spec`, waiting for the user's review and merge |
| 1 Safety net | implemented and verified; waiting for the PR |
| 2 Remove comments | not started |
| 3 Format config and packages | not started |
| 4 Foundations | not started |
| 5 Admin slice | not started |
| 6 Documents, folders, upload, search | not started |
| 7 Chat | not started |
| 8 Wallet and membership | not started |
| 9 Friends, profile, reports | not started |
| 10 Auth, password reset, guest | not started |
| 11 Cleanup | not started |

## Blocked or waiting on the user

- Review and merge the spec PR.
- The baseline needs a local SQL Server in mixed mode, Tomcat 9 and headless Edge (see `verify/shots/README.md`).
- Decide whether to fix a schema defect found while seeding: `ASH_Database.sql:113` declares `documents.share_link_token` as plain `UNIQUE`, and `DocumentDAO.insertDocument` stores NULL when no token is set, so on a database built from that script only one such document can exist. Not touched in the revamp.

## Findings from the baseline run

- `student-wallet-direct` shows the empty history while `student-wallet` lists three transactions: the sidebar link to `CreditWallet.jsp` has no data (known bug, step 4 fixes it).
- A guest asking for an unknown path is redirected to the login page, not shown the 404 page.
- Pages show a welcome dialog on first visit; the capture blocks it through `localStorage`.

## Known gaps in the screenshot tool (review minors, not fixed)

- `compare` of two empty folders passes; unknown `--only` names capture nothing and exit 0; `--out` is not cleaned first, so old PNGs can linger.
- The browser uses fixed debug port 9333; a bad `EDGE_PATH` gives an uncaught spawn error; pending browser calls are not rejected if Edge dies; pages taller than 6000 px are cut without notice.
- `instance.sh`: no hint to run `down` after a failed `up`; `down` trusts the directory name only and waits a fixed 5 seconds for Tomcat to stop.
- README says Node 22, `zlib.crc32` needs 22.2. STANDARD.md lacks the spec rule on UTF-8, 4-space indent and line endings, and the tool's JS uses 2 spaces. Tests leave temp folders behind.

## Session log

| Date | Did | Left for next |
|---|---|---|
| 2026-12-15 | Wrote the step 1 plan | Execute it |
| 2026-12-15 | Executed step 1: docs folder, standard, PNG codec, comparison, capture tool, seed, instance script; baseline captured twice with 0 differing pixels; whole-branch review (Opus subagent: 0 critical, 7 important fixed, 13 minor listed above) | Open the PR; then step 2 (remove comments) |
