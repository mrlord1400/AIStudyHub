# Codebase Revamp: Start Here

Design: [`../superpowers/specs/2026-12-11-codebase-revamp-design.md`](../superpowers/specs/2026-12-11-codebase-revamp-design.md).
This folder tracks the work. The remediation docs in `docs/remediation/` still hold the security rules.

## Read order

| # | File | When |
|---|---|---|
| 1 | [STATUS.md](./STATUS.md) | Always, first |
| 2 | [TASKS.md](./TASKS.md) | Pick the next step |
| 3 | [STANDARD.md](./STANDARD.md) | Before writing any code |
| 4 | [verify/shots/README.md](./verify/shots/README.md) | Before and after every step that changes a page |

## Session protocol

1. Branch from the latest `origin/revamp/d_dev` as `revamp/fix/f_r<step>_<slug>`. Never touch `main`.
2. Do one step of `TASKS.md` per branch. Mark it `[~]` while working.
3. Run the checks listed under *Verification* in the design spec (section 9) before opening a PR.
4. Update `STATUS.md` and `TASKS.md` before ending the session.
5. Do not merge into `revamp/d_dev` without the user's approval.
