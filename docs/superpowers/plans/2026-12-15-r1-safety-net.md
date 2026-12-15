# Revamp Step 1: Safety Net Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Before any refactor, add a repeatable screenshot baseline of every page, a written coding standard, and the `docs/revamp/` tracking folder, so later steps can prove they did not change what users see.

**Architecture:** A dependency-free Node tool (`docs/revamp/verify/shots/`) drives headless Edge over the DevTools protocol. It logs in as guest, student and admin on a throw-away Tomcat plus SQL Server instance, captures one PNG per page listed in `pages.json`, and compares two capture folders pixel by pixel. A bash script builds and tears down the throw-away instance. No application code changes in this step.

**Tech Stack:** Node 24 built-ins only (`fs`, `zlib`, `child_process`, global `fetch` and `WebSocket`, `node:test`), bash (Git Bash), `sqlcmd`, Tomcat 9, JDK 17 with `javac --release 8`, headless Microsoft Edge.

**Spec:** `docs/superpowers/specs/2026-12-11-codebase-revamp-design.md` (sections 4, 5.1, 8, 9).

## Global Constraints

- Java 8 source level, Servlet 3.1, JSP, Ant, Tomcat, SQL Server, no framework, no Maven (spec section 2).
- Node is used only to run checks: no `package.json`, no packages (decision D-40).
- Never touch the real `ai_study_hub` database. The throw-away database is `ash_shots` and nothing else.
- Screenshot images are not committed. The script and seed data are.
- `main` is frozen. Branches are `revamp/fix/f_r<step>_<slug>`, PRs target `revamp/d_dev`, and the user approves every merge. Do not push without being asked.
- No comments in new code. Usage goes in README files.
- UI text stays Vietnamese. Do not change application code in this step.
- Commit messages start with `R1:` and end with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.
- Never commit secrets or machine-specific `nbproject/*` changes.

## Review Focus

1. A page that bounces to the login page (lost session) must fail the capture, not become a "baseline" login screenshot. Pinned by `judge` tests in Task 5 and the run in Task 7.
2. Two captures of the same build must be identical, otherwise every later comparison is noise. Pinned by the determinism gate in Task 7.
3. A size mismatch or a missing file between two capture folders must be reported as a failure, never crash or pass. Pinned by Task 4 tests.
4. The tool must refuse a non-local base URL, and `instance.sh` must never touch a database other than `ash_shots`. Pinned by Task 5 tests and the grep gate in Task 6.
5. Pages captured while the Tailwind CDN or fonts failed to load (offline machine) must be rejected as unstyled. Pinned by `judge` tests in Task 5.

---

### Task 1: Branch and `docs/revamp/` scaffold

**Files:**
- Create: `docs/revamp/README.md`, `docs/revamp/STATUS.md`, `docs/revamp/TASKS.md`
- Modify: `CLAUDE.md`

**Interfaces:**
- Produces: the tracking folder that every later step updates (`STATUS.md`, `TASKS.md`).

- [ ] **Step 1: Create the branch**

The spec lives on `revamp/fix/f_r0_revamp_spec` and is not merged. Branch from it so the spec travels with this step.

```bash
git fetch origin
git switch revamp/fix/f_r0_revamp_spec
git switch -c revamp/fix/f_r1_safety_net
git status -sb
```

Expected: `## revamp/fix/f_r1_safety_net`, clean tree. If the spec PR was merged meanwhile, branch from `origin/revamp/d_dev` instead.

- [ ] **Step 2: Write `docs/revamp/README.md`**

```markdown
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
```

- [ ] **Step 3: Write `docs/revamp/STATUS.md`**

```markdown
# Revamp Status

**Last updated:** 2026-12-15.
**Current step:** 1, safety net, on `revamp/fix/f_r1_safety_net` (in progress).
**Base commit of the visual baseline:** the commit this branch was cut from; the capture writes it to `meta.json`.

## Steps

| Step | State |
|---|---|
| 0 Design spec | written, `revamp/fix/f_r0_revamp_spec`, waiting for the user's review and merge |
| 1 Safety net | in progress |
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

## Session log

| Date | Did | Left for next |
|---|---|---|
| 2026-12-15 | Wrote the step 1 plan | Execute it |
```

- [ ] **Step 4: Write `docs/revamp/TASKS.md`**

```markdown
# Revamp Tasks

One branch and one PR per step. `[ ]` open, `[~]` in progress, `[x]` done and verified.

- [~] **R1 Safety net.** Screenshot tool, seed data, `STANDARD.md`, this folder, `CLAUDE.md` pointer.
  Verify: `node --test docs/revamp/verify/shots/*.test.js` passes; two baseline captures compare with 0 changed pixels.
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
```

- [ ] **Step 5: Add the pointer to `CLAUDE.md`**

Append after the "Ongoing remediation" section's file list (before `## Hard rules`):

```markdown
## Codebase revamp (multi-session)

A structural revamp follows the remediation: one set of shared view components, no comments, one naming scheme, clean URLs.
**Read `docs/revamp/README.md` first** when the task is part of it. Design: `docs/superpowers/specs/2026-12-11-codebase-revamp-design.md`.
```

- [ ] **Step 6: Commit**

```bash
git add docs/revamp/README.md docs/revamp/STATUS.md docs/revamp/TASKS.md CLAUDE.md
git commit -m "R1: add docs/revamp tracking folder and CLAUDE.md pointer

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Coding standard

**Files:**
- Create: `docs/revamp/STANDARD.md`

**Interfaces:**
- Produces: the rules every later step follows and every PR is reviewed against.

- [ ] **Step 1: Write `docs/revamp/STANDARD.md`**

````markdown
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
````

- [ ] **Step 2: Commit**

```bash
git add docs/revamp/STANDARD.md
git commit -m "R1: add the revamp coding standard

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 3: PNG codec

**Files:**
- Create: `docs/revamp/verify/shots/png.js`
- Test: `docs/revamp/verify/shots/png.test.js`

**Interfaces:**
- Produces: `decode(buf: Buffer) -> { width: number, height: number, data: Buffer }` where `data` is RGBA, 4 bytes per pixel, row-major. `encode(width: number, height: number, rgba: Buffer) -> Buffer` (PNG file bytes). `chunk(type: string, data: Buffer) -> Buffer` and `SIGNATURE: Buffer` (used by tests to build hand-made PNGs).
- Supports 8-bit RGB and RGBA, non-interlaced, all five filter types. Edge writes this format.

- [ ] **Step 1: Write the failing test**

```js
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const zlib = require('node:zlib');
const png = require('./png');

function handmade(width, height, colorType, raw) {
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8;
  header[9] = colorType;
  return Buffer.concat([
    png.SIGNATURE,
    png.chunk('IHDR', header),
    png.chunk('IDAT', zlib.deflateSync(raw)),
    png.chunk('IEND', Buffer.alloc(0)),
  ]);
}

test('encode then decode returns the same pixels', () => {
  const rgba = Buffer.from([10, 20, 30, 255, 40, 50, 60, 255, 70, 80, 90, 128, 1, 2, 3, 0, 4, 5, 6, 7, 8, 9, 10, 11]);
  const decoded = png.decode(png.encode(3, 2, rgba));
  assert.strictEqual(decoded.width, 3);
  assert.strictEqual(decoded.height, 2);
  assert.deepStrictEqual([...decoded.data], [...rgba]);
});

test('decodes Sub and Up filtered rows', () => {
  const raw = Buffer.from([
    1, 10, 20, 30, 255, 5, 5, 5, 0,
    2, 1, 1, 1, 0, 1, 1, 1, 0,
  ]);
  const decoded = png.decode(handmade(2, 2, 6, raw));
  assert.deepStrictEqual([...decoded.data], [
    10, 20, 30, 255, 15, 25, 35, 255,
    11, 21, 31, 255, 16, 26, 36, 255,
  ]);
});

test('decodes Average and Paeth filtered rows', () => {
  const raw = Buffer.from([
    0, 100, 100, 100, 255, 50, 50, 50, 255,
    3, 10, 10, 10, 0, 0, 0, 0, 0,
    4, 1, 1, 1, 0, 2, 2, 2, 0,
  ]);
  const decoded = png.decode(handmade(2, 3, 6, raw));
  const row = (y) => [...decoded.data.subarray(y * 8, y * 8 + 8)];
  assert.deepStrictEqual(row(0), [100, 100, 100, 255, 50, 50, 50, 255]);
  assert.deepStrictEqual(row(1), [60, 60, 60, 127, 55, 55, 55, 191]);
  assert.deepStrictEqual(row(2), [61, 61, 61, 127, 57, 57, 57, 191]);
});

test('decodes RGB without alpha as opaque', () => {
  const raw = Buffer.from([0, 1, 2, 3, 4, 5, 6]);
  const decoded = png.decode(handmade(2, 1, 2, raw));
  assert.deepStrictEqual([...decoded.data], [1, 2, 3, 255, 4, 5, 6, 255]);
});

test('rejects data that is not a PNG', () => {
  assert.throws(() => png.decode(Buffer.from('not a png at all')), /not a PNG/);
});
```

How the Average and Paeth expectations were derived, by hand from the PNG specification (so the test is not circular). Row 1 uses Average, `value = raw + floor((left + up) / 2)`, where `left` is the byte four positions earlier in the same row and `up` is the byte above: byte 0 is `10 + floor((0 + 100) / 2) = 60`; byte 3 is `0 + floor((0 + 255) / 2) = 127`; byte 4 is `0 + floor((60 + 50) / 2) = 55`; byte 7 is `0 + floor((127 + 255) / 2) = 191`. Row 2 uses Paeth: byte 0 has `left = 0, up = 60, upLeft = 0`, the predictor picks `up`, so `1 + 60 = 61`; byte 3 picks `up = 127`, giving `127`; byte 4 has `left = 61, up = 55, upLeft = 60`, `p = 56`, distances 5, 1, 4, so it picks `up = 55`, giving `2 + 55 = 57`; byte 7 has `left = 127, up = 191, upLeft = 127`, picks `up`, giving `191`.

- [ ] **Step 2: Run the test to verify it fails**

Run: `node --test docs/revamp/verify/shots/png.test.js`
Expected: FAIL, `Cannot find module './png'`.

- [ ] **Step 3: Write `png.js`**

```js
'use strict';
const zlib = require('node:zlib');

const SIGNATURE = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);

function chunk(type, data) {
  const head = Buffer.alloc(8);
  head.writeUInt32BE(data.length, 0);
  head.write(type, 4, 'latin1');
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(zlib.crc32(Buffer.concat([head.subarray(4), data])) >>> 0, 0);
  return Buffer.concat([head, data, crc]);
}

function paeth(a, b, c) {
  const p = a + b - c;
  const pa = Math.abs(p - a);
  const pb = Math.abs(p - b);
  const pc = Math.abs(p - c);
  if (pa <= pb && pa <= pc) {
    return a;
  }
  return pb <= pc ? b : c;
}

function decode(buf) {
  if (buf.length < 8 || !buf.subarray(0, 8).equals(SIGNATURE)) {
    throw new Error('not a PNG');
  }
  let pos = 8;
  let width = 0;
  let height = 0;
  let bitDepth = 0;
  let colorType = 0;
  let interlace = 0;
  const idat = [];
  while (pos + 8 <= buf.length) {
    const length = buf.readUInt32BE(pos);
    const type = buf.toString('latin1', pos + 4, pos + 8);
    const data = buf.subarray(pos + 8, pos + 8 + length);
    if (type === 'IHDR') {
      width = data.readUInt32BE(0);
      height = data.readUInt32BE(4);
      bitDepth = data[8];
      colorType = data[9];
      interlace = data[12];
    } else if (type === 'IDAT') {
      idat.push(data);
    } else if (type === 'IEND') {
      break;
    }
    pos += 12 + length;
  }
  if (bitDepth !== 8 || (colorType !== 6 && colorType !== 2) || interlace !== 0) {
    throw new Error(`unsupported PNG (bitDepth=${bitDepth} colorType=${colorType} interlace=${interlace})`);
  }
  const channels = colorType === 6 ? 4 : 3;
  const stride = width * channels;
  const raw = zlib.inflateSync(Buffer.concat(idat));
  if (raw.length < height * (stride + 1)) {
    throw new Error('truncated PNG data');
  }
  const out = Buffer.alloc(width * height * 4);
  let prev = Buffer.alloc(stride);
  let cur = Buffer.alloc(stride);
  for (let y = 0; y < height; y++) {
    const rowStart = y * (stride + 1);
    const filter = raw[rowStart];
    for (let x = 0; x < stride; x++) {
      const left = x >= channels ? cur[x - channels] : 0;
      const up = prev[x];
      const upLeft = x >= channels ? prev[x - channels] : 0;
      let value = raw[rowStart + 1 + x];
      if (filter === 1) {
        value += left;
      } else if (filter === 2) {
        value += up;
      } else if (filter === 3) {
        value += (left + up) >> 1;
      } else if (filter === 4) {
        value += paeth(left, up, upLeft);
      } else if (filter !== 0) {
        throw new Error(`bad PNG filter ${filter}`);
      }
      cur[x] = value & 255;
    }
    for (let x = 0; x < width; x++) {
      const o = (y * width + x) * 4;
      out[o] = cur[x * channels];
      out[o + 1] = cur[x * channels + 1];
      out[o + 2] = cur[x * channels + 2];
      out[o + 3] = channels === 4 ? cur[x * channels + 3] : 255;
    }
    const swap = prev;
    prev = cur;
    cur = swap;
  }
  return { width, height, data: out };
}

function encode(width, height, rgba) {
  const stride = width * 4;
  const raw = Buffer.alloc(height * (stride + 1));
  for (let y = 0; y < height; y++) {
    raw[y * (stride + 1)] = 0;
    rgba.copy(raw, y * (stride + 1) + 1, y * stride, (y + 1) * stride);
  }
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8;
  header[9] = 6;
  return Buffer.concat([
    SIGNATURE,
    chunk('IHDR', header),
    chunk('IDAT', zlib.deflateSync(raw)),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

module.exports = { SIGNATURE, chunk, decode, encode };
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `node --test docs/revamp/verify/shots/png.test.js`
Expected: 5 tests, all pass. If the Average or Paeth test fails, the decoder is wrong: the expectations above were derived independently from the specification.

- [ ] **Step 5: Commit**

```bash
git add docs/revamp/verify/shots/png.js docs/revamp/verify/shots/png.test.js
git commit -m "R1: add a dependency-free PNG codec for screenshot comparison

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Image and folder comparison

**Files:**
- Create: `docs/revamp/verify/shots/compare.js`
- Test: `docs/revamp/verify/shots/compare.test.js`

**Interfaces:**
- Consumes: `png.decode`, `png.encode` from Task 3.
- Produces: `comparePixels(a, b, tolerance) -> { sameSize, width, height, total, diffPixels, ratio, diffImage }` where `a` and `b` are `{ width, height, data }`; `diffImage` is an RGBA Buffer (changed pixels red, others washed out) or `null` when sizes differ. `compareDirs(dirA, dirB, { tolerance = 0, diffDir = null }) -> Array<{ name, status, ratio, diffPixels }>` with `status` one of `same`, `changed`, `size-differs`, `missing-in-a`, `missing-in-b`. A pixel differs when any channel differs by more than `tolerance`.

- [ ] **Step 1: Write the failing test**

```js
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const png = require('./png');
const { comparePixels, compareDirs } = require('./compare');

function solid(width, height, r, g, b) {
  const data = Buffer.alloc(width * height * 4);
  for (let i = 0; i < width * height; i++) {
    data[i * 4] = r;
    data[i * 4 + 1] = g;
    data[i * 4 + 2] = b;
    data[i * 4 + 3] = 255;
  }
  return { width, height, data };
}

function tempDir() {
  return fs.mkdtempSync(path.join(os.tmpdir(), 'ash-compare-'));
}

function write(dir, name, image) {
  fs.writeFileSync(path.join(dir, name), png.encode(image.width, image.height, image.data));
}

test('identical images have ratio 0', () => {
  const r = comparePixels(solid(4, 4, 1, 2, 3), solid(4, 4, 1, 2, 3), 0);
  assert.strictEqual(r.diffPixels, 0);
  assert.strictEqual(r.ratio, 0);
});

test('one changed pixel out of sixteen', () => {
  const a = solid(4, 4, 1, 2, 3);
  const b = solid(4, 4, 1, 2, 3);
  b.data[0] = 200;
  const r = comparePixels(a, b, 0);
  assert.strictEqual(r.diffPixels, 1);
  assert.strictEqual(r.ratio, 1 / 16);
  assert.deepStrictEqual([...r.diffImage.subarray(0, 4)], [255, 0, 0, 255]);
});

test('tolerance ignores small channel differences', () => {
  const a = solid(2, 2, 100, 100, 100);
  const b = solid(2, 2, 105, 100, 100);
  assert.strictEqual(comparePixels(a, b, 0).diffPixels, 4);
  assert.strictEqual(comparePixels(a, b, 5).diffPixels, 0);
});

test('different sizes are reported, not thrown', () => {
  const r = comparePixels(solid(2, 2, 0, 0, 0), solid(3, 2, 0, 0, 0), 0);
  assert.strictEqual(r.sameSize, false);
  assert.strictEqual(r.ratio, 1);
  assert.strictEqual(r.diffImage, null);
});

test('compareDirs reports same, changed, size-differs and missing files', () => {
  const a = tempDir();
  const b = tempDir();
  write(a, 'same.png', solid(2, 2, 1, 1, 1));
  write(b, 'same.png', solid(2, 2, 1, 1, 1));
  write(a, 'changed.png', solid(2, 2, 1, 1, 1));
  write(b, 'changed.png', solid(2, 2, 9, 9, 9));
  write(a, 'size.png', solid(2, 2, 1, 1, 1));
  write(b, 'size.png', solid(2, 3, 1, 1, 1));
  write(a, 'only-a.png', solid(2, 2, 1, 1, 1));
  write(b, 'only-b.png', solid(2, 2, 1, 1, 1));
  const diffDir = tempDir();
  const rows = compareDirs(a, b, { diffDir });
  const byName = Object.fromEntries(rows.map((r) => [r.name, r]));
  assert.strictEqual(byName['same.png'].status, 'same');
  assert.strictEqual(byName['changed.png'].status, 'changed');
  assert.strictEqual(byName['size.png'].status, 'size-differs');
  assert.strictEqual(byName['only-a.png'].status, 'missing-in-b');
  assert.strictEqual(byName['only-b.png'].status, 'missing-in-a');
  assert.ok(fs.existsSync(path.join(diffDir, 'changed.png')));
  assert.ok(!fs.existsSync(path.join(diffDir, 'same.png')));
});
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `node --test docs/revamp/verify/shots/compare.test.js`
Expected: FAIL, `Cannot find module './compare'`.

- [ ] **Step 3: Write `compare.js`**

```js
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const png = require('./png');

function comparePixels(a, b, tolerance) {
  const total = a.width * a.height;
  if (a.width !== b.width || a.height !== b.height) {
    return { sameSize: false, width: a.width, height: a.height, total, diffPixels: total, ratio: 1, diffImage: null };
  }
  const diffImage = Buffer.alloc(total * 4);
  let diffPixels = 0;
  for (let i = 0; i < total; i++) {
    const o = i * 4;
    const delta = Math.max(
      Math.abs(a.data[o] - b.data[o]),
      Math.abs(a.data[o + 1] - b.data[o + 1]),
      Math.abs(a.data[o + 2] - b.data[o + 2]),
      Math.abs(a.data[o + 3] - b.data[o + 3]),
    );
    if (delta > tolerance) {
      diffPixels++;
      diffImage[o] = 255;
      diffImage[o + 1] = 0;
      diffImage[o + 2] = 0;
      diffImage[o + 3] = 255;
    } else {
      diffImage[o] = 170 + (a.data[o] >> 2);
      diffImage[o + 1] = 170 + (a.data[o + 1] >> 2);
      diffImage[o + 2] = 170 + (a.data[o + 2] >> 2);
      diffImage[o + 3] = 255;
    }
  }
  return { sameSize: true, width: a.width, height: a.height, total, diffPixels, ratio: total === 0 ? 0 : diffPixels / total, diffImage };
}

function listPngs(dir) {
  return fs.readdirSync(dir).filter((f) => f.endsWith('.png')).sort();
}

function compareDirs(dirA, dirB, options) {
  const tolerance = (options && options.tolerance) || 0;
  const diffDir = (options && options.diffDir) || null;
  const namesA = listPngs(dirA);
  const namesB = listPngs(dirB);
  const inB = new Set(namesB);
  const inA = new Set(namesA);
  const rows = [];
  for (const name of namesA) {
    if (!inB.has(name)) {
      rows.push({ name, status: 'missing-in-b', ratio: 1, diffPixels: 0 });
      continue;
    }
    const result = comparePixels(
      png.decode(fs.readFileSync(path.join(dirA, name))),
      png.decode(fs.readFileSync(path.join(dirB, name))),
      tolerance,
    );
    if (diffDir && result.diffImage && result.diffPixels > 0) {
      fs.mkdirSync(diffDir, { recursive: true });
      fs.writeFileSync(path.join(diffDir, name), png.encode(result.width, result.height, result.diffImage));
    }
    let status = 'same';
    if (!result.sameSize) {
      status = 'size-differs';
    } else if (result.diffPixels > 0) {
      status = 'changed';
    }
    rows.push({ name, status, ratio: result.ratio, diffPixels: result.diffPixels });
  }
  for (const name of namesB) {
    if (!inA.has(name)) {
      rows.push({ name, status: 'missing-in-a', ratio: 1, diffPixels: 0 });
    }
  }
  return rows;
}

module.exports = { comparePixels, compareDirs };
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `node --test docs/revamp/verify/shots/compare.test.js`
Expected: 5 tests pass.

- [ ] **Step 5: Commit**

```bash
git add docs/revamp/verify/shots/compare.js docs/revamp/verify/shots/compare.test.js
git commit -m "R1: add pixel and folder comparison for screenshots

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Capture library, browser driver and CLI

**Files:**
- Create: `docs/revamp/verify/shots/capture.js`, `docs/revamp/verify/shots/cdp.js`, `docs/revamp/verify/shots/cli.js`
- Test: `docs/revamp/verify/shots/capture.test.js`

**Interfaces:**
- Consumes: `compareDirs` from Task 4.
- Produces from `capture.js`: `assertLocal(base: string) -> void` (throws unless `^https?://(localhost|127\.0\.0\.1)(:[0-9]+)?(/|$)`), `loadPages(file: string) -> Array<Page>` where `Page = { name, role: 'guest'|'student'|'admin', path, expectStatus?, skipStyleCheck? }`, `judge(entry, { status, finalUrl, styled }) -> string | null` (a problem text or null), `capture({ base, pagesFile, outDir, only, credentials, edgePath }) -> Promise<Array<{ name, url, finalUrl, status, problem }>>`, where `credentials = { student: { email, password }, admin: { email, password } }`.
- Produces from `cdp.js`: `launchBrowser({ edgePath, port }) -> Promise<{ connection, close }>`, `createPage(connection, browserContextId, viewport) -> Promise<Page>` where the returned object has `goto(url)`, `eval(expression)`, `screenshot(minHeight, maxHeight) -> Buffer`, and the fields `docStatus`.
- CLI: `node cli.js capture --out <dir> [--base <url>] [--pages <file>] [--only a,b]` and `node cli.js compare <dirA> <dirB> [--diff <dir>] [--tolerance <n>] [--max-ratio <x>]`. Exit 0 when clean, 1 on any problem or difference.
- Environment: `SHOTS_BASE` (default `http://localhost:8089/AIStudyHub`), `SHOTS_PASSWORD` (required for capture), `SHOTS_STUDENT_EMAIL` (default `user@gmail.com`), `SHOTS_ADMIN_EMAIL` (default `admin@gmail.com`), `EDGE_PATH`.

- [ ] **Step 1: Write the failing test**

```js
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { assertLocal, loadPages, judge } = require('./capture');

function pagesFile(content) {
  const file = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'ash-pages-')), 'pages.json');
  fs.writeFileSync(file, typeof content === 'string' ? content : JSON.stringify(content));
  return file;
}

test('assertLocal accepts localhost and 127.0.0.1 with or without a port', () => {
  assertLocal('http://localhost:8089/AIStudyHub');
  assertLocal('http://127.0.0.1/AIStudyHub');
  assertLocal('https://localhost');
});

test('assertLocal refuses other hosts, including look-alikes', () => {
  assert.throws(() => assertLocal('http://example.com/AIStudyHub'), /local/);
  assert.throws(() => assertLocal('http://localhost.evil.com/AIStudyHub'), /local/);
  assert.throws(() => assertLocal('ftp://localhost/x'), /local/);
});

test('loadPages accepts a valid list', () => {
  const pages = loadPages(pagesFile([{ name: 'guest-login', role: 'guest', path: '/login.jsp' }]));
  assert.strictEqual(pages.length, 1);
});

test('loadPages rejects duplicates, bad roles and absolute URLs', () => {
  const dup = [{ name: 'a', role: 'guest', path: '/x' }, { name: 'a', role: 'guest', path: '/y' }];
  assert.throws(() => loadPages(pagesFile(dup)), /duplicate/);
  assert.throws(() => loadPages(pagesFile([{ name: 'a', role: 'root', path: '/x' }])), /role/);
  assert.throws(() => loadPages(pagesFile([{ name: 'a', role: 'guest', path: 'http://evil.test/' }])), /path/);
  assert.throws(() => loadPages(pagesFile([{ name: 'bad name', role: 'guest', path: '/x' }])), /name/);
  assert.throws(() => loadPages(pagesFile('not json')), /JSON|Unexpected/);
});

test('judge accepts a normal page', () => {
  const entry = { name: 'student-wallet', role: 'student', path: '/x' };
  assert.strictEqual(judge(entry, { status: 200, finalUrl: 'http://localhost:8089/AIStudyHub/x', styled: true }), null);
});

test('judge flags a signed-in page that ended on the login page', () => {
  const entry = { name: 'student-wallet', role: 'student', path: '/x' };
  const problem = judge(entry, { status: 200, finalUrl: 'http://localhost:8089/AIStudyHub/login.jsp?error=session_expired', styled: true });
  assert.match(problem, /login/);
});

test('judge allows the login page for guests', () => {
  const entry = { name: 'guest-login', role: 'guest', path: '/login.jsp' };
  assert.strictEqual(judge(entry, { status: 200, finalUrl: 'http://localhost:8089/AIStudyHub/login.jsp', styled: true }), null);
});

test('judge flags an unexpected status and honours expectStatus', () => {
  const entry = { name: 'x', role: 'guest', path: '/nope.jsp' };
  assert.match(judge(entry, { status: 404, finalUrl: 'http://localhost:8089/AIStudyHub/nope.jsp', styled: true }), /404/);
  const expected = { name: 'x', role: 'guest', path: '/nope.jsp', expectStatus: 404 };
  assert.strictEqual(judge(expected, { status: 404, finalUrl: 'http://localhost:8089/AIStudyHub/nope.jsp', styled: true }), null);
});

test('judge flags an unstyled page unless the entry skips the style check', () => {
  const entry = { name: 'x', role: 'guest', path: '/x' };
  assert.match(judge(entry, { status: 200, finalUrl: 'http://localhost:8089/AIStudyHub/x', styled: false }), /style/);
  const skip = { name: 'x', role: 'guest', path: '/x', skipStyleCheck: true };
  assert.strictEqual(judge(skip, { status: 200, finalUrl: 'http://localhost:8089/AIStudyHub/x', styled: false }), null);
});
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `node --test docs/revamp/verify/shots/capture.test.js`
Expected: FAIL, `Cannot find module './capture'`.

- [ ] **Step 3: Write `cdp.js`**

```js
'use strict';
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const FREEZE_SCRIPT = `
document.addEventListener('DOMContentLoaded', function () {
  var style = document.createElement('style');
  style.textContent = '*,*::before,*::after{animation:none!important;transition:none!important;caret-color:transparent!important;scroll-behavior:auto!important}';
  document.head.appendChild(style);
});
`;

const FULL_HEIGHT = `Math.max.apply(null, [document.documentElement, document.body].concat(Array.from(document.querySelectorAll('main,aside,div'))).map(function (e) { return e.scrollHeight; }))`;

class Connection {
  constructor(ws) {
    this.ws = ws;
    this.nextId = 1;
    this.pending = new Map();
    this.listeners = [];
    ws.addEventListener('message', (event) => {
      const message = JSON.parse(event.data);
      if (message.id) {
        const entry = this.pending.get(message.id);
        if (!entry) {
          return;
        }
        this.pending.delete(message.id);
        if (message.error) {
          entry.reject(new Error(`${entry.method}: ${message.error.message}`));
        } else {
          entry.resolve(message.result);
        }
      } else {
        for (const listener of this.listeners) {
          listener(message);
        }
      }
    });
  }

  send(method, params, sessionId) {
    const id = this.nextId++;
    const payload = { id, method, params: params || {} };
    if (sessionId) {
      payload.sessionId = sessionId;
    }
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject, method });
      this.ws.send(JSON.stringify(payload));
    });
  }

  onEvent(listener) {
    this.listeners.push(listener);
  }

  close() {
    this.ws.close();
  }
}

async function connect(url) {
  const ws = new WebSocket(url);
  await new Promise((resolve, reject) => {
    ws.addEventListener('open', resolve, { once: true });
    ws.addEventListener('error', () => reject(new Error('cannot connect to the browser')), { once: true });
  });
  return new Connection(ws);
}

async function launchBrowser(options) {
  const port = options.port || 9333;
  const userDataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'ash-edge-'));
  const child = spawn(options.edgePath, [
    '--headless=new',
    '--disable-gpu',
    '--hide-scrollbars',
    '--no-first-run',
    '--no-default-browser-check',
    '--force-device-scale-factor=1',
    `--remote-debugging-port=${port}`,
    `--user-data-dir=${userDataDir}`,
    'about:blank',
  ], { stdio: 'ignore' });
  let wsUrl = null;
  for (let i = 0; i < 60 && !wsUrl; i++) {
    await sleep(250);
    try {
      const response = await fetch(`http://127.0.0.1:${port}/json/version`);
      wsUrl = (await response.json()).webSocketDebuggerUrl;
    } catch (e) {
      wsUrl = null;
    }
  }
  if (!wsUrl) {
    child.kill();
    throw new Error('the browser did not start; check EDGE_PATH');
  }
  const connection = await connect(wsUrl);
  const close = async () => {
    try {
      await connection.send('Browser.close');
    } catch (e) {
      child.kill();
    }
    try {
      connection.close();
    } catch (e) {
      child.kill();
    }
    await sleep(500);
    try {
      fs.rmSync(userDataDir, { recursive: true, force: true });
    } catch (e) {
      child.kill();
    }
  };
  return { connection, close };
}

class Page {
  constructor(connection, sessionId, viewport) {
    this.connection = connection;
    this.sessionId = sessionId;
    this.width = viewport.width;
    this.height = viewport.height;
    this.mainFrameId = null;
    this.inflight = new Set();
    this.lastChange = Date.now();
    this.loaded = false;
    this.docStatus = null;
    connection.onEvent((message) => this.handle(message));
  }

  handle(message) {
    if (message.sessionId !== this.sessionId) {
      return;
    }
    const params = message.params || {};
    if (message.method === 'Network.requestWillBeSent') {
      this.inflight.add(params.requestId);
      this.lastChange = Date.now();
    } else if (message.method === 'Network.loadingFinished' || message.method === 'Network.loadingFailed') {
      this.inflight.delete(params.requestId);
      this.lastChange = Date.now();
    } else if (message.method === 'Network.responseReceived') {
      if (params.type === 'Document' && params.frameId === this.mainFrameId) {
        this.docStatus = params.response.status;
      }
    } else if (message.method === 'Page.loadEventFired') {
      this.loaded = true;
    }
  }

  send(method, params) {
    return this.connection.send(method, params, this.sessionId);
  }

  async eval(expression) {
    const result = await this.send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
    if (result.exceptionDetails) {
      throw new Error(`page script failed: ${result.exceptionDetails.text} ${expression.slice(0, 80)}`);
    }
    return result.result.value;
  }

  async goto(url) {
    this.loaded = false;
    this.docStatus = null;
    await this.send('Emulation.setDeviceMetricsOverride', { width: this.width, height: this.height, deviceScaleFactor: 1, mobile: false });
    await this.send('Page.navigate', { url });
    const started = Date.now();
    while (!this.loaded) {
      if (Date.now() - started > 30000) {
        throw new Error(`timeout loading ${url}`);
      }
      await sleep(50);
    }
    while (this.inflight.size > 0 || Date.now() - this.lastChange < 700) {
      if (Date.now() - started > 45000) {
        throw new Error(`network did not go idle for ${url}`);
      }
      await sleep(50);
    }
    await this.eval('document.fonts.ready.then(function () { return true; })');
    await sleep(300);
  }

  async screenshot(minHeight, maxHeight) {
    const content = await this.eval(FULL_HEIGHT);
    const height = Math.min(maxHeight, Math.max(minHeight, Math.ceil(content)));
    await this.send('Emulation.setDeviceMetricsOverride', { width: this.width, height, deviceScaleFactor: 1, mobile: false });
    await sleep(300);
    const shot = await this.send('Page.captureScreenshot', { format: 'png', fromSurface: true });
    return Buffer.from(shot.data, 'base64');
  }
}

async function createPage(connection, browserContextId, viewport) {
  const target = await connection.send('Target.createTarget', { url: 'about:blank', browserContextId });
  const attached = await connection.send('Target.attachToTarget', { targetId: target.targetId, flatten: true });
  const page = new Page(connection, attached.sessionId, viewport);
  await page.send('Page.enable');
  await page.send('Network.enable');
  await page.send('Runtime.enable');
  const tree = await page.send('Page.getFrameTree');
  page.mainFrameId = tree.frameTree.frame.id;
  await page.send('Page.addScriptToEvaluateOnNewDocument', { source: FREEZE_SCRIPT });
  return page;
}

module.exports = { launchBrowser, createPage };
```

- [ ] **Step 4: Write `capture.js`**

```js
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const { execSync } = require('node:child_process');
const { launchBrowser, createPage } = require('./cdp');

const VIEWPORT = { width: 1440, height: 900 };
const MAX_HEIGHT = 6000;
const ROLES = ['guest', 'student', 'admin'];

function assertLocal(base) {
  if (!/^https?:\/\/(localhost|127\.0\.0\.1)(:[0-9]+)?(\/|$)/.test(base)) {
    throw new Error(`refusing to run against a non-local address: ${base}`);
  }
}

function loadPages(file) {
  const pages = JSON.parse(fs.readFileSync(file, 'utf8'));
  if (!Array.isArray(pages)) {
    throw new Error('pages file must hold a JSON array');
  }
  const seen = new Set();
  for (const page of pages) {
    if (typeof page.name !== 'string' || !/^[a-z0-9-]+$/.test(page.name)) {
      throw new Error(`bad name: ${JSON.stringify(page.name)}`);
    }
    if (seen.has(page.name)) {
      throw new Error(`duplicate name: ${page.name}`);
    }
    seen.add(page.name);
    if (!ROLES.includes(page.role)) {
      throw new Error(`bad role for ${page.name}: ${page.role}`);
    }
    if (typeof page.path !== 'string' || !page.path.startsWith('/') || page.path.startsWith('//')) {
      throw new Error(`bad path for ${page.name}: ${page.path}`);
    }
  }
  return pages;
}

function judge(entry, result) {
  const expected = entry.expectStatus || 200;
  if (result.status !== expected) {
    return `status ${result.status}, expected ${expected}`;
  }
  if (entry.role !== 'guest' && /\/login\.jsp$/.test(new URL(result.finalUrl).pathname)) {
    return 'ended on the login page (session lost?)';
  }
  if (!entry.skipStyleCheck && !result.styled) {
    return 'page has no style (CDN or app.css did not load; offline?)';
  }
  return null;
}

async function login(page, base, credential) {
  await page.goto(`${base}/login.jsp`);
  const script = `fetch(${JSON.stringify(`${base}/AuthController`)}, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ action: 'login', email: ${JSON.stringify(credential.email)}, password: ${JSON.stringify(credential.password)} })
  }).then(function (r) { return r.url; })`;
  const finalUrl = await page.eval(script);
  if (/login\.jsp/.test(finalUrl)) {
    throw new Error(`login failed for ${credential.email}`);
  }
}

const STYLED = `Boolean(window.tailwind) || Array.from(document.styleSheets).some(function (s) { return s.href && /\\/css\\/app\\.css/.test(s.href); })`;

async function capture(options) {
  assertLocal(options.base);
  const all = loadPages(options.pagesFile);
  const pages = options.only ? all.filter((p) => options.only.includes(p.name)) : all;
  fs.mkdirSync(options.outDir, { recursive: true });
  const { connection, close } = await launchBrowser({ edgePath: options.edgePath });
  const report = [];
  try {
    const roles = [...new Set(pages.map((p) => p.role))];
    const sessions = {};
    for (const role of roles) {
      const context = await connection.send('Target.createBrowserContext');
      const page = await createPage(connection, context.browserContextId, VIEWPORT);
      if (role !== 'guest') {
        await login(page, options.base, options.credentials[role]);
      }
      sessions[role] = page;
    }
    for (const entry of pages) {
      const page = sessions[entry.role];
      await page.goto(options.base + entry.path);
      const finalUrl = await page.eval('location.href');
      const styled = await page.eval(STYLED);
      const problem = judge(entry, { status: page.docStatus, finalUrl, styled });
      const image = await page.screenshot(VIEWPORT.height, MAX_HEIGHT);
      fs.writeFileSync(path.join(options.outDir, `${entry.name}.png`), image);
      report.push({ name: entry.name, url: entry.path, finalUrl, status: page.docStatus, problem });
    }
  } finally {
    await close();
  }
  let commit = 'unknown';
  try {
    commit = execSync('git rev-parse HEAD', { encoding: 'utf8' }).trim();
  } catch (e) {
    commit = 'unknown';
  }
  fs.writeFileSync(path.join(options.outDir, 'report.json'), JSON.stringify(report, null, 2));
  fs.writeFileSync(path.join(options.outDir, 'meta.json'), JSON.stringify({ commit, base: options.base, capturedAt: new Date().toISOString() }, null, 2));
  return report;
}

module.exports = { assertLocal, loadPages, judge, capture };
```

- [ ] **Step 5: Write `cli.js`**

```js
'use strict';
const path = require('node:path');
const { capture } = require('./capture');
const { compareDirs } = require('./compare');

function parseArgs(args) {
  const positional = [];
  const flags = {};
  for (let i = 0; i < args.length; i++) {
    if (args[i].startsWith('--')) {
      flags[args[i].slice(2)] = args[i + 1];
      i++;
    } else {
      positional.push(args[i]);
    }
  }
  return { positional, flags };
}

async function runCapture(flags) {
  const password = process.env.SHOTS_PASSWORD;
  if (!password) {
    throw new Error('set SHOTS_PASSWORD (source the env.sh that instance.sh up printed)');
  }
  if (!flags.out) {
    throw new Error('--out <dir> is required');
  }
  const report = await capture({
    base: (flags.base || process.env.SHOTS_BASE || 'http://localhost:8089/AIStudyHub').replace(/\/$/, ''),
    pagesFile: flags.pages || path.join(__dirname, 'pages.json'),
    outDir: flags.out,
    only: flags.only ? flags.only.split(',') : null,
    edgePath: process.env.EDGE_PATH || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    credentials: {
      student: { email: process.env.SHOTS_STUDENT_EMAIL || 'user@gmail.com', password },
      admin: { email: process.env.SHOTS_ADMIN_EMAIL || 'admin@gmail.com', password },
    },
  });
  let bad = 0;
  for (const row of report) {
    console.log(`${row.problem ? 'PROBLEM' : 'ok     '} ${row.name} ${row.status} ${row.problem || ''}`);
    if (row.problem) {
      bad++;
    }
  }
  console.log(`${report.length} pages, ${bad} problems`);
  return bad === 0 ? 0 : 1;
}

function runCompare(positional, flags) {
  if (positional.length !== 2) {
    throw new Error('usage: compare <dirA> <dirB> [--diff <dir>] [--tolerance <n>] [--max-ratio <x>]');
  }
  const maxRatio = Number(flags['max-ratio'] || 0);
  const rows = compareDirs(positional[0], positional[1], {
    tolerance: Number(flags.tolerance || 0),
    diffDir: flags.diff || null,
  });
  let bad = 0;
  for (const row of rows) {
    const failing = row.status !== 'same' && (row.status !== 'changed' || row.ratio > maxRatio);
    console.log(`${failing ? 'FAIL' : 'ok  '} ${row.name} ${row.status} ${(row.ratio * 100).toFixed(3)}%`);
    if (failing) {
      bad++;
    }
  }
  console.log(`${rows.length} pages, ${bad} failing`);
  return bad === 0 ? 0 : 1;
}

async function main() {
  const [command, ...rest] = process.argv.slice(2);
  const { positional, flags } = parseArgs(rest);
  if (command === 'capture') {
    return runCapture(flags);
  }
  if (command === 'compare') {
    return runCompare(positional, flags);
  }
  throw new Error('usage: node cli.js capture --out <dir> | compare <dirA> <dirB>');
}

main().then((code) => process.exit(code), (error) => {
  console.error(error.message);
  process.exit(2);
});
```

- [ ] **Step 6: Run the tests to verify they pass**

Run: `node --test docs/revamp/verify/shots/*.test.js`
Expected: all tests in `png`, `compare` and `capture` pass (5 + 5 + 9).

- [ ] **Step 7: Commit**

```bash
git add docs/revamp/verify/shots/capture.js docs/revamp/verify/shots/cdp.js docs/revamp/verify/shots/cli.js docs/revamp/verify/shots/capture.test.js
git commit -m "R1: add the headless Edge capture driver and CLI

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Page list, seed data and the throw-away instance

**Files:**
- Create: `docs/revamp/verify/shots/pages.json`, `docs/revamp/verify/shots/seed.sql`, `docs/revamp/verify/shots/instance.sh`, `docs/revamp/verify/shots/fixtures/sample.txt`, `docs/revamp/verify/shots/fixtures/sample.md`, `docs/revamp/verify/shots/fixtures/files.txt`, `docs/revamp/verify/shots/README.md`

**Interfaces:**
- Consumes: the CLI and environment variables from Task 5.
- Produces: `bash instance.sh up` (builds the app, creates database `ash_shots` and login `ash_shots_app`, starts Tomcat on port 8089, seeds data, writes `$STATE/env.sh` with `SHOTS_BASE` and `SHOTS_PASSWORD`), `bash instance.sh down` (stops Tomcat, drops the database and login, deletes `$STATE`). `STATE` is `${SHOTS_HOME:-${TMPDIR:-/tmp}/ash-shots}`. Fixed ids after seeding: users 1 student (`user@gmail.com`), 2 admin (`admin@gmail.com`), 3 `friend_one`, 4 `stranger`, 5 `requester`, 6 `blocked_one`, 7 `banned_user`, 8 `premium_user`; folders 1 to 3 (student); documents 1 to 8; chat sessions 1 and 2 (student); one pending report by the student on document 6.

- [ ] **Step 1: Write `pages.json`**

```json
[
  { "name": "guest-login", "role": "guest", "path": "/login.jsp" },
  { "name": "guest-forgot-password", "role": "guest", "path": "/forgot_password.jsp" },
  { "name": "guest-dashboard", "role": "guest", "path": "/MainController?action=guest" },
  { "name": "guest-public-document", "role": "guest", "path": "/DocumentController?action=viewPublicPage&docId=6" },
  { "name": "guest-error-404", "role": "guest", "path": "/nope.jsp", "expectStatus": 404, "skipStyleCheck": true },

  { "name": "student-my-files", "role": "student", "path": "/FolderController?action=viewFolder" },
  { "name": "student-folder", "role": "student", "path": "/FolderController?action=viewFolder&folderId=1" },
  { "name": "student-folder-edit", "role": "student", "path": "/FolderController?action=editFolder&folderId=1" },
  { "name": "student-explore", "role": "student", "path": "/MainController?action=explore" },
  { "name": "student-explore-friends", "role": "student", "path": "/MainController?action=explore&view=friends" },
  { "name": "student-search", "role": "student", "path": "/SearchController?keyword=Java" },
  { "name": "student-document-manage", "role": "student", "path": "/DocumentController?action=viewPage&docId=1" },
  { "name": "student-document-edit", "role": "student", "path": "/DocumentController?action=editDoc&docId=1" },
  { "name": "student-document-public", "role": "student", "path": "/DocumentController?action=viewPublicPage&docId=5" },
  { "name": "student-upload", "role": "student", "path": "/document_upload.jsp" },
  { "name": "student-report-create", "role": "student", "path": "/ReportController?action=report&documentId=5" },
  { "name": "student-report-edit", "role": "student", "path": "/ReportController?action=report&documentId=6" },
  { "name": "student-wallet", "role": "student", "path": "/MainController?action=listTransactions" },
  { "name": "student-wallet-direct", "role": "student", "path": "/CreditWallet.jsp" },
  { "name": "student-membership", "role": "student", "path": "/Membership.jsp" },
  { "name": "student-profile", "role": "student", "path": "/MainController?action=profile" },
  { "name": "student-friends", "role": "student", "path": "/MainController?action=friendList" },
  { "name": "student-friends-pending", "role": "student", "path": "/MainController?action=pendingList" },
  { "name": "student-friends-blocked", "role": "student", "path": "/MainController?action=blockedList" },
  { "name": "student-chat", "role": "student", "path": "/SessionController?action=chatMain" },
  { "name": "student-chat-session", "role": "student", "path": "/SessionController?action=viewSession&sessionId=1" },

  { "name": "admin-dashboard", "role": "admin", "path": "/MainController?action=listDashboard" },
  { "name": "admin-users", "role": "admin", "path": "/MainController?action=listUsers" },
  { "name": "admin-documents", "role": "admin", "path": "/AdminController?action=listPublicDocs" },
  { "name": "admin-document", "role": "admin", "path": "/AdminController?action=adminViewDoc&docId=6" },
  { "name": "admin-document-reports", "role": "admin", "path": "/AdminReportController?action=adminReportList&documentId=6" },
  { "name": "admin-transactions", "role": "admin", "path": "/MainController?action=adminListTransactions" },
  { "name": "admin-system-config", "role": "admin", "path": "/admin/system-config" },
  { "name": "admin-report-config", "role": "admin", "path": "/MainController?action=reportConfigList" },
  { "name": "admin-profile", "role": "admin", "path": "/AdminController?action=profile" }
]
```

The `student-wallet-direct` entry captures the known bug (sidebar link to `CreditWallet.jsp` without data). It is expected to change when step 4 fixes the sidebar.

- [ ] **Step 2: Write the fixtures**

`fixtures/sample.txt`:
```
Ghi chú mẫu cho ảnh chụp màn hình.
Dòng thứ hai của tài liệu.
```

`fixtures/sample.md`:
```
# Tóm tắt mẫu

- Ý thứ nhất
- Ý thứ hai

Đoạn văn bản dùng để kiểm tra giao diện xem tài liệu.
```

`fixtures/files.txt` (storage key, fixture file; the key is `<ownerUserId>/<uuid>.<ext>`):
```
1/00000000-0000-4000-8000-000000000001.txt sample.txt
1/00000000-0000-4000-8000-000000000002.md sample.md
1/00000000-0000-4000-8000-000000000003.txt sample.txt
1/00000000-0000-4000-8000-000000000004.txt sample.txt
3/00000000-0000-4000-8000-000000000005.md sample.md
4/00000000-0000-4000-8000-000000000006.txt sample.txt
3/00000000-0000-4000-8000-000000000007.txt sample.txt
4/00000000-0000-4000-8000-000000000008.md sample.md
```

- [ ] **Step 3: Write `seed.sql`**

All dates are fixed so two runs render the same. The two dev-seeded users already exist when this runs.

```sql
SET NOCOUNT ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_NULLS ON;

IF (SELECT COUNT(*) FROM users) <> 2
    THROW 50000, 'expected exactly the two dev-seeded users', 1;

DECLARE @student INT = (SELECT user_id FROM users WHERE email = 'user@gmail.com');
DECLARE @admin INT = (SELECT user_id FROM users WHERE email = 'admin@gmail.com');
DECLARE @hash NVARCHAR(255) = (SELECT password_hash FROM users WHERE email = 'user@gmail.com');

IF @student <> 1 OR @admin <> 2
    THROW 50000, 'expected student id 1 and admin id 2', 1;

UPDATE users SET balance = 250000, created_at = '2026-01-10T08:00:00' WHERE user_id = @student;
UPDATE users SET created_at = '2026-01-05T08:00:00' WHERE user_id = @admin;

INSERT INTO users (username, email, password_hash, role, tier_id, balance, status, expires_at, created_at) VALUES
(N'friend_one', 'friend@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-12T08:00:00'),
(N'stranger', 'stranger@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-13T08:00:00'),
(N'requester', 'requester@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-14T08:00:00'),
(N'blocked_one', 'blocked@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-15T08:00:00'),
(N'banned_user', 'banned@example.test', @hash, 'STUDENT', 2, 0, 'BANNED', NULL, '2026-01-16T08:00:00'),
(N'premium_user', 'premium@example.test', @hash, 'STUDENT', 3, 500000, 'ACTIVE', '2027-06-01T00:00:00', '2026-01-17T08:00:00');

INSERT INTO folders (user_id, parent_folder_id, folder_name, sharing_permission, created_at) VALUES
(1, NULL, N'Toán cao cấp', 'PRIVATE', '2026-02-01T09:00:00');
INSERT INTO folders (user_id, parent_folder_id, folder_name, sharing_permission, created_at) VALUES
(1, 1, N'Chương 1 - Giới hạn', 'PRIVATE', '2026-02-02T09:00:00');
INSERT INTO folders (user_id, parent_folder_id, folder_name, sharing_permission, created_at) VALUES
(1, NULL, N'Lập trình Java', 'PRIVATE', '2026-02-03T09:00:00');

INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(1, 1, N'Ghi chú giải tích', 'txt', '1/00000000-0000-4000-8000-000000000001.txt', 0.01, 'READY', 'PRIVATE', '2026-03-01T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(1, 2, N'Tóm tắt giới hạn', 'md', '1/00000000-0000-4000-8000-000000000002.md', 0.01, 'READY', 'PUBLIC', '2026-03-02T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(1, 3, N'Bài tập Java', 'txt', '1/00000000-0000-4000-8000-000000000003.txt', 0.01, 'READY', 'FRIENDS_ONLY', '2026-03-03T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(1, NULL, N'Danh sách việc cần làm', 'txt', '1/00000000-0000-4000-8000-000000000004.txt', 0.01, 'READY', 'PRIVATE', '2026-03-04T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(3, NULL, N'Đề cương Cơ sở dữ liệu', 'md', '3/00000000-0000-4000-8000-000000000005.md', 0.01, 'READY', 'PUBLIC', '2026-03-05T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(4, NULL, N'Slide Mạng máy tính', 'txt', '4/00000000-0000-4000-8000-000000000006.txt', 0.01, 'READY', 'PUBLIC', '2026-03-06T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(3, NULL, N'Tài liệu chỉ bạn bè', 'txt', '3/00000000-0000-4000-8000-000000000007.txt', 0.01, 'READY', 'FRIENDS_ONLY', '2026-03-07T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, created_at) VALUES
(4, NULL, N'Tài liệu thứ hai', 'md', '4/00000000-0000-4000-8000-000000000008.md', 0.01, 'READY', 'PUBLIC', '2026-03-08T09:30:00');

IF (SELECT title FROM documents WHERE document_id = 6) <> N'Slide Mạng máy tính'
    THROW 50000, 'document ids are not in the expected order', 1;
IF (SELECT folder_name FROM folders WHERE folder_id = 3) <> N'Lập trình Java'
    THROW 50000, 'folder ids are not in the expected order', 1;

INSERT INTO document_extracted_text (document_id, extracted_text, created_at) VALUES
(1, N'Ghi chú mẫu cho ảnh chụp màn hình.', '2026-03-01T09:31:00'),
(2, N'Tóm tắt mẫu về giới hạn của hàm số.', '2026-03-02T09:31:00');

INSERT INTO bookmarks (user_id, document_id, created_at) VALUES (1, 5, '2026-03-09T10:00:00');
UPDATE documents SET bookmark_count = 1 WHERE document_id = 5;

INSERT INTO friendships (requester_id, addressee_id, status, blocker_id, created_at) VALUES
(3, 1, 'ACCEPTED', NULL, '2026-02-10T10:00:00'),
(5, 1, 'PENDING', NULL, '2026-02-11T10:00:00'),
(1, 6, 'BLOCKED', 1, '2026-02-12T10:00:00');

INSERT INTO chat_sessions (session_name, user_id, created_at, is_pinned) VALUES
(N'Ôn tập giải tích', 1, '2026-03-10T11:00:00', 1);
INSERT INTO chat_sessions (session_name, user_id, created_at, is_pinned) VALUES
(N'Câu hỏi về Java', 1, '2026-03-11T11:00:00', 0);

INSERT INTO chat_messages (session_id, sender, message_content, display, created_at) VALUES
(1, 'USER', N'Giải thích giới hạn của hàm số.', 1, '2026-03-10T11:01:00'),
(1, 'BOT', N'**Giới hạn** của hàm số mô tả giá trị mà hàm tiến tới.' + CHAR(10) + CHAR(10) + N'- Giới hạn trái' + CHAR(10) + N'- Giới hạn phải', 1, '2026-03-10T11:01:30');

INSERT INTO transactions (user_id, amount, type, status, started_at, completed_at) VALUES
(1, 100000, 'DEPOSIT', 'SUCCESS', '2026-02-20T10:00:00', '2026-02-20T10:05:00'),
(1, 50000, 'DEPOSIT', 'PENDING', '2026-03-12T10:00:00', NULL),
(1, -99000, 'WITHDRAW', 'SUCCESS', '2026-02-25T10:00:00', '2026-02-25T10:00:00'),
(8, 200000, 'DEPOSIT', 'PROCESSING', '2026-03-13T10:00:00', NULL);

INSERT INTO document_reports (document_id, reporter_id, reason_code, additional_details, status, created_at) VALUES
(6, 1, 'SPAM', N'Nội dung quảng cáo', 'PENDING', '2026-03-14T10:00:00');
UPDATE documents SET total_report_score = 1.0 WHERE document_id = 6;
```

- [ ] **Step 4: Write `instance.sh`**

```bash
#!/usr/bin/env bash
set -euo pipefail
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../../../.." && pwd)"
DB="ash_shots"
DB_LOGIN="ash_shots_app"
PORT=8089
SHUTDOWN_PORT=8006
STATE="${SHOTS_HOME:-${TMPDIR:-/tmp}/ash-shots}"

die() { echo "instance.sh: $1" >&2; exit 1; }
win() { cygpath -m "$1"; }
winb() { cygpath -w "$1"; }
sqlq() { sqlcmd -E -C -b -I -f 65001 -Q "$1"; }
sqlf() { sqlcmd -E -C -b -I -f 65001 -d "$DB" -i "$(winb "$1")"; }

case "$STATE" in
  */ash-shots) ;;
  *) die "SHOTS_HOME must end with /ash-shots (got $STATE)" ;;
esac

tomcat_source() {
  if [ -n "${CATALINA_HOME:-}" ]; then
    echo "$CATALINA_HOME"
    return
  fi
  local props="$ROOT/nbproject/private/private.properties"
  [ -f "$props" ] || die "set CATALINA_HOME to a Tomcat 9 directory"
  node -e 'const fs=require("fs");const l=fs.readFileSync(process.argv[1],"utf8").split(/\r?\n/).find(x=>x.startsWith("j2ee.server.home="));if(!l)process.exit(1);process.stdout.write(JSON.parse("\""+l.slice(17)+"\""))' "$props" \
    || die "no j2ee.server.home in $props; set CATALINA_HOME"
}

tomcat_env() {
  if [ -z "${JAVA_HOME:-}" ]; then
    JAVA_HOME="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.home = //p' | tr -d '\r')"
  fi
  export JAVA_HOME
  export CATALINA_HOME="$(winb "$STATE/tomcat")"
  export CATALINA_BASE="$CATALINA_HOME"
  export AISTUDYHUB_CONFIG="$(winb "$STATE/app.properties")"
}

random_hex() { node -e 'process.stdout.write(require("crypto").randomBytes(9).toString("hex"))'; }

drop_db() {
  sqlq "IF DB_ID('$DB') IS NOT NULL BEGIN ALTER DATABASE [$DB] SET SINGLE_USER WITH ROLLBACK IMMEDIATE; DROP DATABASE [$DB]; END; IF EXISTS (SELECT 1 FROM sys.server_principals WHERE name = '$DB_LOGIN') DROP LOGIN [$DB_LOGIN];" >/dev/null
}

up() {
  command -v sqlcmd >/dev/null || die "sqlcmd not found"
  command -v javac >/dev/null || die "javac not found"
  command -v node >/dev/null || die "node not found"
  local mixed
  mixed="$(sqlcmd -E -C -h -1 -W -Q "SET NOCOUNT ON; SELECT CAST(SERVERPROPERTY('IsIntegratedSecurityOnly') AS INT)" | head -1 | tr -d '\r ')"
  [ "$mixed" = "0" ] || die "SQL Server accepts Windows logins only; enable mixed mode authentication first"
  [ ! -e "$STATE" ] || die "$STATE exists; run 'instance.sh down' first"

  local source
  source="$(tomcat_source)"
  [ -f "$source/bin/catalina.bat" ] || die "no Tomcat at $source"

  mkdir -p "$STATE/tomcat" "$STATE/webapp/WEB-INF/classes" "$STATE/storage"
  for d in bin lib conf; do cp -r "$source/$d" "$STATE/tomcat/$d"; done
  rm -rf "$STATE/tomcat/conf/Catalina"
  mkdir -p "$STATE/tomcat/logs" "$STATE/tomcat/temp" "$STATE/tomcat/work" "$STATE/tomcat/webapps"
  sed -i "s/port=\"8080\"/port=\"$PORT\"/; s/port=\"8005\"/port=\"$SHUTDOWN_PORT\"/" "$STATE/tomcat/conf/server.xml"

  local cp="$(win "$ROOT/web/WEB-INF/lib")/*;$(win "$STATE/tomcat/lib")/*;$(win "$STATE/tomcat/bin/tomcat-juli.jar")"
  find "$ROOT/src/java" -name '*.java' | while read -r f; do win "$f"; done > "$STATE/srcs.txt"
  javac --release 8 -encoding UTF-8 -nowarn -cp "$cp" -d "$(win "$STATE/webapp/WEB-INF/classes")" "@$(win "$STATE/srcs.txt")"
  cp -r "$ROOT/web/." "$STATE/webapp/"
  mv "$STATE/webapp" "$STATE/tomcat/webapps/AIStudyHub"

  drop_db
  sed "s/ai_study_hub/$DB/g" "$ROOT/ASH_Database.sql" > "$STATE/schema.sql"
  sqlcmd -E -C -b -I -f 65001 -i "$(winb "$STATE/schema.sql")" >/dev/null

  local db_password app_password
  db_password="$(random_hex)"
  app_password="Ash-$(random_hex)"
  sqlq "CREATE LOGIN [$DB_LOGIN] WITH PASSWORD = '$db_password', CHECK_POLICY = OFF; USE [$DB]; CREATE USER [$DB_LOGIN] FOR LOGIN [$DB_LOGIN]; ALTER ROLE db_owner ADD MEMBER [$DB_LOGIN];" >/dev/null

  cat > "$STATE/app.properties" <<EOF
DB_URL=jdbc:sqlserver://localhost:1433;databaseName=$DB;${SHOTS_DB_OPTS:-encrypt=true;trustServerCertificate=true;}
DB_USER=$DB_LOGIN
DB_PASSWORD=$db_password
SMTP_USER=unused@example.invalid
SMTP_PASSWORD=unused
AI_ENABLED=false
STORAGE_DIR=$(win "$STATE/storage")
DEV_SEED_TEST_USERS=true
DEV_SEED_PASSWORD=$app_password
APP_HTTPS=false
EOF

  (
    tomcat_env
    nohup cmd /c "$(winb "$STATE/tomcat/bin/catalina.bat") run" > "$STATE/tomcat.log" 2>&1 &
  )

  local code=""
  for _ in $(seq 1 90); do
    code="$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$PORT/AIStudyHub/login.jsp" || true)"
    [ "$code" = "200" ] && break
    sleep 2
  done
  if [ "$code" != "200" ]; then
    tail -60 "$STATE/tomcat.log" >&2
    die "the application did not start; log above"
  fi

  while read -r key fixture; do
    mkdir -p "$STATE/storage/$(dirname "$key")"
    cp "$HERE/fixtures/$fixture" "$STATE/storage/$key"
  done < "$HERE/fixtures/files.txt"
  sqlf "$HERE/seed.sql" >/dev/null

  cat > "$STATE/env.sh" <<EOF
export SHOTS_BASE=http://localhost:$PORT/AIStudyHub
export SHOTS_PASSWORD=$app_password
EOF
  echo "up: source $STATE/env.sh, then run the capture"
}

down() {
  if [ -d "$STATE/tomcat" ] && [ -f "$STATE/app.properties" ]; then
    (tomcat_env; cmd /c "$(winb "$STATE/tomcat/bin/catalina.bat") stop" >/dev/null 2>&1 || true)
    sleep 5
  fi
  drop_db || true
  rm -rf "$STATE" || echo "could not remove $STATE completely; delete it by hand" >&2
  echo "down: done"
}

case "${1:-}" in
  up) up ;;
  down) down ;;
  *) die "usage: instance.sh up|down" ;;
esac
```

- [ ] **Step 5: Write `README.md`**

````markdown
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

`compare` exits 1 on any changed page unless `--max-ratio` allows it. Red pixels in `--diff` images mark changes. Changes made on purpose go in the PR description with the page name.

## What it covers

36 pages in `pages.json`, one PNG each at 1440 px wide, as guest, student and admin, on seeded data (users 1 to 8, folders 1 to 3, documents 1 to 8, chat sessions 1 and 2, one report on document 6). Each page entry has a `name`; after a URL changes in a later step, update the entry's `path` and keep the `name`, so the baseline still pairs with it.

`student-wallet-direct` captures a known bug (sidebar link to `CreditWallet.jsp` shows no transactions). It is expected to change in step 4.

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
````

- [ ] **Step 6: Run the static gates**

Run:
```bash
node --test docs/revamp/verify/shots/*.test.js
node -e "JSON.parse(require('fs').readFileSync('docs/revamp/verify/shots/pages.json','utf8')); console.log('pages.json ok')"
bash -n docs/revamp/verify/shots/instance.sh && echo "instance.sh syntax ok"
grep -n "ai_study_hub" docs/revamp/verify/shots/instance.sh docs/revamp/verify/shots/seed.sql
```
Expected: all unit tests pass; `pages.json ok`; `instance.sh syntax ok`; the grep prints exactly one line, the `sed "s/ai_study_hub/$DB/g"` line in `instance.sh` (the script never names the real database anywhere else). Any other hit means a bug: fix it before continuing.

- [ ] **Step 7: Commit**

```bash
git add docs/revamp/verify/shots
git commit -m "R1: add page list, seed data and the throw-away instance script

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Capture the baseline and prove it is stable

**Files:**
- Modify: `docs/revamp/STATUS.md`, `docs/revamp/TASKS.md`, `docs/revamp/verify/shots/README.md` (only if a command needed correcting)

**Interfaces:**
- Consumes: everything from Tasks 3 to 6.
- Produces: a baseline folder at `$HOME/.aistudyhub/revamp-baseline` (outside the repo, not committed) holding 36 PNGs, `report.json` and `meta.json`.

This task runs real software. If a step fails, fix the cause in the file that owns it (`instance.sh`, `capture.js`, `cdp.js`, `seed.sql`, `pages.json`), re-run the unit tests, commit the fix as its own `R1:` commit, and repeat from the failing step. Do not lower a check to make it pass.

- [ ] **Step 1: Confirm the app code is untouched**

Run: `git diff --stat origin/revamp/d_dev -- src web test ASH_Database.sql db`
Expected: no output. The baseline must describe the unchanged application.

- [ ] **Step 2: Start the instance**

Run: `bash docs/revamp/verify/shots/instance.sh up`
Expected: ends with `up: source .../env.sh, then run the capture`. Likely failures and fixes:
- `SQL Server accepts Windows logins only`: stop and ask the user to enable mixed mode. Do not change the check.
- Login failed or TLS error in `$STATE/tomcat.log`: re-run `down`, then `up` with `SHOTS_DB_OPTS="encrypt=false;"` and record that in `README.md`.
- `Missing required config` in the log: add the key to the properties block in `instance.sh`.
- Port in use: free 8089 and 8006 or change `PORT` and `SHUTDOWN_PORT`, and fix the defaults in `cli.js` and the README.

- [ ] **Step 3: Check the seed ids**

```bash
sqlcmd -E -C -d ash_shots -h -1 -W -Q "SET NOCOUNT ON; SELECT (SELECT COUNT(*) FROM users), (SELECT COUNT(*) FROM folders), (SELECT COUNT(*) FROM documents), (SELECT COUNT(*) FROM chat_sessions)"
```
Expected: four numbers, `8 3 8 2` (users, folders, documents, chat sessions).

- [ ] **Step 4: Capture the first run**

```bash
source "${TMPDIR:-/tmp}/ash-shots/env.sh"
node docs/revamp/verify/shots/cli.js capture --out "${TMPDIR:-/tmp}/ash-run-a"
```
Expected: `36 pages, 0 problems`. For each `PROBLEM` line decide: a wrong URL or id in `pages.json` (fix it), a page that really redirects (set `expectStatus` only if the redirect is the page's normal behaviour, otherwise fix the URL), or a style failure (check internet access). Re-run until clean.

- [ ] **Step 5: Look at the screenshots**

Open at least these with the Read tool and check they show real content, not an error or an empty shell: `student-my-files.png`, `student-wallet.png`, `student-wallet-direct.png`, `student-chat-session.png`, `admin-users.png`, `guest-error-404.png`, `student-document-manage.png`.
Expected: `student-wallet` lists three transactions; `student-wallet-direct` shows the empty-history state (this confirms the sidebar bug found in the sweep; note it in `STATUS.md`); `student-document-manage` shows the file preview, not a 404 inside the frame.

- [ ] **Step 6: Determinism gate**

```bash
node docs/revamp/verify/shots/cli.js capture --out "${TMPDIR:-/tmp}/ash-run-b"
node docs/revamp/verify/shots/cli.js compare "${TMPDIR:-/tmp}/ash-run-a" "${TMPDIR:-/tmp}/ash-run-b" --diff "${TMPDIR:-/tmp}/ash-diff"
```
Expected: `36 pages, 0 failing`, every row `same 0.000%`. If a page differs, open its image in `ash-diff` and find the cause: a time-dependent value on the page (fix by seeding a fixed date, or if the value is rendered from the server clock and cannot be seeded, record the page and the changing region in the README and give that page `--max-ratio` handling in the README instructions), animation or caret (extend `FREEZE_SCRIPT`), or lazy content (raise the idle wait in `cdp.js`). Re-run both captures after each fix. The gate passes only with zero failing rows, or with every remaining difference documented in the README with its cause.

- [ ] **Step 7: Keep the baseline**

```bash
mkdir -p "$HOME/.aistudyhub"
rm -rf "$HOME/.aistudyhub/revamp-baseline"
cp -r "${TMPDIR:-/tmp}/ash-run-a" "$HOME/.aistudyhub/revamp-baseline"
cat "$HOME/.aistudyhub/revamp-baseline/meta.json"
```
Expected: `meta.json` shows the current commit.

- [ ] **Step 8: Tear down and confirm nothing is left**

```bash
bash docs/revamp/verify/shots/instance.sh down
sqlcmd -E -C -h -1 -W -Q "SET NOCOUNT ON; SELECT COUNT(*) FROM sys.databases WHERE name = 'ash_shots'"
git status --short
```
Expected: `down: done`; the count is `0`; `git status` shows only the docs edits of this task (no PNG files, nothing under `src`, `web`, `nbproject`).

- [ ] **Step 9: Update the tracking docs**

In `docs/revamp/STATUS.md` set step 1 to `implemented and verified; waiting for the PR`, record the baseline location (`$HOME/.aistudyhub/revamp-baseline`, taken at the commit in `meta.json`), the sidebar bug seen in `student-wallet-direct`, any README caveats from Step 6, and a session log line. In `docs/revamp/TASKS.md` tick R1 `[x]` and list what was not verified (other browsers, dialogs, mobile widths, reset-password page).

- [ ] **Step 10: Run every check once more and commit**

```bash
node --test docs/revamp/verify/shots/*.test.js
bash docs/remediation/verify/build-check.sh
git add docs/revamp
git commit -m "R1: record the screenshot baseline run in STATUS and TASKS

Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>"
git log --oneline -8
```
Expected: shots tests pass; the build check ends with `BUILD CHECK PASSED` (nothing in `src` changed). Do not push; wait for the user.

---

## Self-review

- **Spec coverage:** section 5.1 (screenshot script and seed data, throw-away database, images not committed): Tasks 3 to 7. Section 8 (coding standard in `docs/revamp/STANDARD.md`): Task 2. Section 4 step 1 (`docs/revamp/`, `CLAUDE.md` pointer): Task 1. Section 9 (screenshots compared with the baseline): comparison tool in Tasks 4 and 5, README in Task 6. Nothing in the spec assigned to step 1 is missing.
- **Placeholders:** none. Task 3 Step 1 deliberately asks the implementer to derive two arrays by hand and says how; the rest of the code is complete.
- **Type consistency:** `decode`, `encode`, `chunk`, `SIGNATURE` (Task 3) are used with the same names in Tasks 4 and 5. `comparePixels` and `compareDirs` signatures match their use in `cli.js`. `judge`, `loadPages`, `assertLocal`, `capture` match between `capture.js`, its tests and `cli.js`. Environment names (`SHOTS_BASE`, `SHOTS_PASSWORD`, `SHOTS_HOME`, `SHOTS_DB_OPTS`, `EDGE_PATH`) are the same in the CLI, `instance.sh` and the README.
- **Review Focus mapping:** item 1 (`judge` login test, Task 5; Task 7 Step 4), item 2 (Task 7 Step 6), item 3 (Task 4 tests), item 4 (`assertLocal` tests; Task 6 Step 6 grep), item 5 (`judge` style tests).
