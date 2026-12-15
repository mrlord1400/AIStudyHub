# Screenshot baseline

Proves a refactor step did not change what users see. Node built-ins only, no packages.

## Needs

- Windows, Git Bash, Node 22 or newer, JDK 17, headless Microsoft Edge (`EDGE_PATH`, default `C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe`).
- Local SQL Server with mixed mode authentication and Windows login for `sqlcmd -E`.
- A Tomcat 9 directory: `CATALINA_HOME`, or `j2ee.server.home` in `nbproject/private/private.properties`.
- Internet access while capturing: the pages load the Tailwind CDN and Google Fonts until step 4.

## Use

```bash
bash docs/revamp/verify/shots/instance.sh up
source "${TMPDIR:-/tmp}/ash-shots/env.sh"
node docs/revamp/verify/shots/cli.js capture --out "$HOME/.aistudyhub/revamp-baseline"
bash docs/revamp/verify/shots/instance.sh down
```

Later, capture into another folder and compare:

```bash
node docs/revamp/verify/shots/cli.js capture --out "$TMPDIR/after"
node docs/revamp/verify/shots/cli.js compare "$HOME/.aistudyhub/revamp-baseline" "$TMPDIR/after" --diff "$TMPDIR/diff"
```

`compare` exits 1 on any changed, missing, resized or unreadable page unless `--max-ratio` allows a changed page. `--max-ratio` is a fraction from 0 to 1 (`0.01` is 1%); `--tolerance` is a per-channel difference from 0 to 255. Red pixels in `--diff` images mark changes. Changes made on purpose go in the PR description with the page name.

## What it covers

35 pages in `pages.json`, one PNG each at 1440 px wide, as guest, student and admin, on seeded data (users 1 to 8, folders 1 to 3, documents 1 to 8, chat sessions 1 and 2, one report on document 6). Each page entry has a `name`; after a URL changes in a later step, update the entry's `path` and keep the `name`, so the baseline still pairs with it.

`student-wallet-direct` captures a known bug (sidebar link to `CreditWallet.jsp` shows no transactions). It is expected to change in step 4.

A page fails the capture (exit 1, `PROBLEM` line, image saved under `problems/` instead of the baseline folder) when its status is not the expected one, it ends on another address than its `path`, it ended on the login page while signed in, no stylesheet loaded, or any stylesheet, font or script request failed. An entry whose address legitimately changes (a redirect to a cleaner URL) declares `"expectFinal"`; an entry that needs no styles (the error page) sets `"skipStyleCheck"`.

An entry may carry `"hide": ["<css selector>"]`. The matching elements are made invisible before the screenshot, for values that change on every run (the 404 page prints a request id, hidden with `code`).

The capture sets the `blockWelcomeModalForever_User_<id>` key in `localStorage` for the student (id 1) and the admin (id 2), so the first-visit welcome dialog does not cover the pages. If a later step renames that key, update `WELCOME_BLOCK_USER_IDS` and `blockWelcomeModal` in `capture.js`. The 404 page is captured as the student, because the access filter sends an unauthenticated guest to the login page for any unknown path.

`seed.sql` gives every document a fixed `share_link_token`: the schema declares that column plain `UNIQUE`, which SQL Server limits to one NULL row.

## What it does not cover

Open dialogs, hover and focus states, upload wizard steps, the reset-password page (needs an OTP session), narrow screens, other browsers, real AI answers and e-mail.

## Files

| File | Role |
|---|---|
| `pages.json` | the pages and who views them |
| `seed.sql`, `fixtures/` | deterministic data and document files |
| `instance.sh` | builds and removes the throw-away database `ash_shots`, Tomcat copy and app on port 8089 |
| `capture.js`, `cdp.js` | headless Edge driver |
| `compare.js`, `png.js` | pixel comparison |
| `cli.js` | `capture` and `compare` commands |

Run the unit tests with `node --test docs/revamp/verify/shots/*.test.js`.
