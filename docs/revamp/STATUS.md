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

## Session log

| Date | Did | Left for next |
|---|---|---|
| 2026-12-15 | Wrote the step 1 plan | Execute it |
| 2026-12-15 | Executed step 1: docs folder, standard, PNG codec, comparison, capture tool, seed, instance script; baseline captured twice with 0 differing pixels; whole-branch review | Open the PR after the review; then step 2 (remove comments) |
