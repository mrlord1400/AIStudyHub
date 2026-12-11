# Phase 8 (UI state and accessibility) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the AJAX pages handle loading, failure, timeout and repeat clicks correctly, make the app usable with a keyboard and a screen reader, and fix the misleading admin account-type form.

**Architecture:** Two small shared browser scripts (`web/js/ui.js` for request state, `web/js/dialog.js` for dialog focus), one shared chat-history fragment instead of two copies, and a static checker that fails on accessibility violations in the JSP sources. No framework, no build step, no new runtime dependency.

**Tech Stack:** Java 8 servlets, JSP/JSTL, vanilla JavaScript, Tailwind CDN. Node 18+ only to run checks (`node --test`, no `package.json`).

**Spec:** `docs/remediation/TASKS.md` (T8.1-T8.3), `docs/standards/review-checklist.md` §01 and §10, `docs/remediation/FINDINGS.md` (F-76). Read `docs/remediation/CONVENTIONS.md` before writing code.

Line numbers are those of `origin/revamp/d_dev` @ `894820a` (merge of PR #137). Search for the quoted code if they have drifted.

## Global Constraints

- Java source level 8. No new jar, npm package or CDN library.
- UI text is Vietnamese. Page flow and visible text stay the same unless a task says otherwise.
- Never print a server value into `<script>` or `onclick` (Conv §3). Pass it through an escaped `data-*` attribute.
- Inside a JSP `<script>`, a JavaScript template placeholder is `\${...}`. In a `.js` file it is `${...}`.
- A new `.js` file that a public page loads goes into `AccessRules.PUBLIC_PATHS` and `AccessRulesTest`.
- Every page keeps `<%@ include file="/WEB-INF/jspf/csrf_head.jspf" %>`.
- Branch `revamp/fix/f_t8_ui_accessibility` from `origin/revamp/d_dev`. PR targets `revamp/d_dev`. Do not merge. Never touch `main`. Do not commit `nbproject/*`.
- Commit messages start with the task id (`T8.1a: ...`).

## Check commands

| Name | Command |
|---|---|
| A11Y | `node docs/remediation/verify/a11y-check.js` (options `--page=a.jsp,b.jsp`, `--rule=label,name`) |
| JS | `node --test docs/remediation/verify/js/*.test.js` |
| UNIT | `bash docs/remediation/verify/build-check.sh` |
| OFFLINE | `bash docs/remediation/verify/offline/run.sh` (one class: append its name) |

Baseline of A11Y at `894820a`: **193 violations** (label 74, name 51, current 17, dialog 16, main 13, clickable 10, hover 9, alt 3). The phase ends at `ALL PASS`.

## Review Focus

1. Enter pressed twice (or Enter plus click) while an edited chat message is being replaced: one delete, one send, one AI prompt used. (Task 4)
2. The AI fails after the user's message was stored: sending again replaces that message instead of storing it twice. (Task 4)
3. A browser with a `vi-VN` locale shows `1.235` downloads: the next download must show 1.236, not 2. (Task 2 test, Task 6 use)
4. A chat session or user name full of quotes and markup placed into a new `aria-label` stays text. (Tasks 3 and 9, `T31Test`)
5. Keyboard only: a dialog keeps Tab inside, Escape closes the top one only, and focus returns to the button that opened it, including stacked wallet dialogs. (Task 1, Task 11)

## Order

| Task | TASKS id | Deliverable |
|---|---|---|
| 0 | bookkeeping | branch, split T8 in TASKS, new findings |
| 1 | T8.2a | checker in repo, dialog focus manager, focus ring, reduced motion |
| 2 | T8.1a | `ui.js` request-state helpers |
| 3 | T8.1b | shared chat history: states and accessibility |
| 4 | T8.1c | chat send: guard, timeout, failed send keeps input |
| 5 | T8.1d | forgot password states, SMTP timeouts |
| 6 | T8.1e | Explore states and accessibility |
| 7 | T8.2b | user dashboard |
| 8 | T8.3 | admin account type |
| 9 | T8.2c | admin pages |
| 10 | T8.2d | remaining pages |
| 11 | T8.4 | runtime verification, docs, PR |

---

### Task 0: Branch and bookkeeping

The planning session already updated `TASKS.md` (split of T8.1/T8.2, T8.4), `FINDINGS.md` (F-78, F-79) and `STATUS.md`, but did not commit.

- [ ] **Step 1:** `git fetch origin && git switch -c revamp/fix/f_t8_ui_accessibility origin/revamp/d_dev`. The uncommitted doc edits, this plan and `verify/a11y-check.js` travel with the switch.
- [ ] **Step 2:** In `STATUS.md`, set the `revamp/fix/f_t8_ui_accessibility` row to "in progress".
- [ ] **Step 3:** `git add docs/remediation/*.md && git commit -m "T8: Phase 8 plan, task split, findings F-78 and F-79"` (the checker is committed in Task 1)

---

### Task 1: Checker, dialog focus, focus ring (T8.2a)

**Files:**
- Add: `docs/remediation/verify/a11y-check.js` (already written, in the working tree)
- Create: `web/js/dialog.js`, `docs/remediation/verify/js/dialog.test.js`
- Modify: `web/WEB-INF/jspf/csrf_head.jspf`, `src/java/Utils/AccessRules.java:26`, `test/Utils/AccessRulesTest.java:19`

**Interfaces:**
- Produces: any element with `role="dialog" aria-modal="true"` gets focus handling; `data-dialog-close` marks the button Escape presses. Existing open/close functions (toggling the `hidden` class) stay as they are.

- [ ] **Step 1: Failing tests.** Add `"/js/dialog.js"` to the list in `AccessRulesTest.publicPages`, and create `docs/remediation/verify/js/dialog.test.js`:

```js
const test = require('node:test');
const assert = require('node:assert');
const {nextIndex} = require('../../../../web/js/dialog.js');

test('Tab wraps inside the dialog', () => {
    assert.strictEqual(nextIndex(0, 3, false), 1);
    assert.strictEqual(nextIndex(2, 3, false), 0);
    assert.strictEqual(nextIndex(0, 3, true), 2);
});

test('focus outside the dialog enters at the first or last control', () => {
    assert.strictEqual(nextIndex(-1, 3, false), 0);
    assert.strictEqual(nextIndex(-1, 3, true), 2);
});

test('a dialog with nothing focusable', () => {
    assert.strictEqual(nextIndex(-1, 0, false), -1);
});
```

- [ ] **Step 2:** Run JS and UNIT. Expected: JS fails with `Cannot find module`, `AccessRulesTest` fails on `/js/dialog.js`.
- [ ] **Step 3:** Create `web/js/dialog.js`:

```js
/*
 * Focus cho mọi [role="dialog"] (checklist §10): đưa focus vào hộp khi mở, giữ Tab bên trong, Esc bấm nút
 * [data-dialog-close] của hộp trên cùng, đóng xong trả focus về nơi đã mở. Trang không cần đổi hàm mở/đóng:
 * file này theo dõi class/style của hộp.
 */
(function (root) {
    'use strict';

    var FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]),'
            + ' select:not([disabled]), textarea:not([disabled]), iframe, [tabindex]:not([tabindex="-1"])';

    function nextIndex(current, count, backwards) {
        if (count === 0) {
            return -1;
        }
        if (current < 0) {
            return backwards ? count - 1 : 0;
        }
        return (current + (backwards ? count - 1 : 1)) % count;
    }

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = {nextIndex: nextIndex};
        return;
    }

    var stack = [];

    function visible(el) {
        return !el.classList.contains('hidden') && root.getComputedStyle(el).display !== 'none';
    }

    function items(el) {
        return Array.prototype.filter.call(el.querySelectorAll(FOCUSABLE), function (x) {
            return x.getClientRects().length > 0;
        });
    }

    function sync(el) {
        var at = -1;
        stack.forEach(function (entry, i) {
            if (entry.el === el) {
                at = i;
            }
        });
        if (visible(el) && at < 0) {
            stack.push({el: el, returnTo: document.activeElement});
            var first = el.querySelector('[autofocus]') || items(el)[0];
            if (first) {
                first.focus({preventScroll: true});
            }
        } else if (!visible(el) && at >= 0) {
            var back = stack.splice(at, 1)[0].returnTo;
            if (back && back.isConnected && back !== document.body) {
                back.focus();
            }
        }
    }

    document.addEventListener('keydown', function (e) {
        var top = stack[stack.length - 1];
        if (!top || e.defaultPrevented) {
            return;
        }
        if (e.key === 'Escape') {
            var close = top.el.querySelector('[data-dialog-close]');
            if (close) {
                e.preventDefault();
                close.click();
            }
        } else if (e.key === 'Tab') {
            var list = items(top.el);
            var i = nextIndex(list.indexOf(document.activeElement), list.length, e.shiftKey);
            if (i >= 0) {
                e.preventDefault();
                list[i].focus();
            }
        }
    });

    Array.prototype.forEach.call(document.querySelectorAll('[role="dialog"]'), function (el) {
        new MutationObserver(function () {
            sync(el);
        }).observe(el, {attributes: true, attributeFilter: ['class', 'style']});
        sync(el);
    });
})(typeof window !== 'undefined' ? window : this);
```

- [ ] **Step 4:** Append to `csrf_head.jspf` (`defer` makes the script run after the page is parsed):

```jsp
<%-- Dùng chung mọi trang (checklist §10): focus của hộp thoại, viền focus nhìn thấy được, giảm chuyển động. --%>
<script src="<%= request.getContextPath() %>/js/dialog.js" defer></script>
<style>
    :focus-visible { outline: 2px solid #818cf8 !important; outline-offset: 2px; }
    @media (prefers-reduced-motion: reduce) {
        *, *::before, *::after { animation-duration: .01ms !important; animation-iteration-count: 1 !important; transition-duration: .01ms !important; }
    }
</style>
```

- [ ] **Step 5:** In `AccessRules.java` change the JS line to `"/js/security.js", "/js/csrf.js", "/js/dialog.js",`.
- [ ] **Step 6:** Run JS, UNIT, OFFLINE `T31Test`, `T32Test`. Expected: all pass. Run A11Y: 193 violations (unchanged baseline).
- [ ] **Step 7:** `git add docs/remediation/verify web/js/dialog.js web/WEB-INF/jspf/csrf_head.jspf src/java/Utils/AccessRules.java test/Utils/AccessRulesTest.java && git commit -m "T8.2a: dialog focus manager, focus ring, reduced motion, a11y checker"`

---

### Task 2: Request-state helpers (T8.1a)

**Files:**
- Create: `web/js/ui.js`, `docs/remediation/verify/js/ui.test.js`
- Modify: `AccessRules.java:26`, `AccessRulesTest.java:19`

**Interfaces (global `UI`, used by Tasks 3-6):**
- `UI.createGuard()` returns `{run(key, work) -> Promise}`. While `key` is running, `run` does nothing and resolves `undefined`.
- `UI.fetchWithDeadline(url, options, ms[, fetchImpl]) -> Promise<{ok, status, headers, body}>`. Rejects with `name === 'TimeoutError'` after `ms`.
- `UI.postJson(url, params, ms[, fetchImpl]) -> Promise<envelope>`. **Never rejects.** Failures are `{ok:false, code:'TIMEOUT'|'NETWORK'|'NO_RESPONSE', message}`.
- `UI.secondsLeft(deadlineMs, nowMs)`, `UI.mmss(seconds)`, `UI.bump(element)` (adds 1 to `element.dataset.value`, returns the number).
- `UI.MSG.offline`, `UI.MSG.timeout`.

- [ ] **Step 1: Failing tests** `docs/remediation/verify/js/ui.test.js`:

```js
const test = require('node:test');
const assert = require('node:assert');
const UI = require('../../../../web/js/ui.js');

const reply = (status, body) => () => Promise.resolve(
        {ok: status < 300, status, headers: new Map(), text: () => Promise.resolve(body)});
const hang = (url, init) => new Promise((resolve, reject) => init.signal.addEventListener('abort',
        () => reject(Object.assign(new Error('aborted'), {name: 'AbortError'}))));

test('guard runs one call per key and frees the key after success and failure', async () => {
    const guard = UI.createGuard();
    let calls = 0, finish;
    const work = () => { calls++; return new Promise(r => { finish = r; }); };
    const first = guard.run('a', work);
    await guard.run('a', work);
    assert.strictEqual(calls, 1);
    finish();
    await first;
    await assert.rejects(guard.run('a', () => { throw new Error('boom'); }));
    await guard.run('a', () => { calls++; });
    assert.strictEqual(calls, 2);
});

test('a slow server is a TIMEOUT, not a network failure', async () => {
    await assert.rejects(UI.fetchWithDeadline('/x', {}, 20, hang), {name: 'TimeoutError'});
    const d = await UI.postJson('/x', {}, 20, hang);
    assert.deepStrictEqual([d.ok, d.code, d.message], [false, 'TIMEOUT', UI.MSG.timeout]);
});

test('postJson keeps the server envelope, also for error statuses', async () => {
    const d = await UI.postJson('/x', {a: 1}, 1000, reply(429, '{"ok":false,"code":"TOO_MANY_REQUESTS","message":"Đợi"}'));
    assert.deepStrictEqual([d.code, d.message], ['TOO_MANY_REQUESTS', 'Đợi']);
});

test('an HTML error page and a dropped connection are not shown to the user', async () => {
    const html = await UI.postJson('/x', {}, 1000, reply(502, '<html>Bad gateway</html>'));
    assert.deepStrictEqual([html.code, html.message], ['NO_RESPONSE', UI.MSG.offline]);
    const down = await UI.postJson('/x', {}, 1000, () => Promise.reject(new TypeError('Failed to fetch')));
    assert.deepStrictEqual([down.code, down.message], ['NETWORK', UI.MSG.offline]);
});

test('countdown comes from elapsed time', () => {
    assert.strictEqual(UI.secondsLeft(120000, 0), 120);
    assert.strictEqual(UI.secondsLeft(120000, 119001), 1);
    assert.strictEqual(UI.secondsLeft(120000, 500000), 0);
    assert.strictEqual(UI.mmss(65), '01:05');
});

test('counters add to the raw number, never to the formatted text', () => {
    const el = {dataset: {value: '1234'}};
    assert.strictEqual(UI.bump(el), 1235);
    assert.strictEqual(UI.bump(el), 1236);
});
```

- [ ] **Step 2:** Run JS. Expected: FAIL, `Cannot find module '../../../../web/js/ui.js'`.
- [ ] **Step 3:** Create `web/js/ui.js`:

```js
/* Trạng thái request dùng chung (checklist §01). Chạy trong trình duyệt (window.UI) và trong `node --test`. */
(function (root) {
    'use strict';

    var MSG = {
        offline: 'Không thể kết nối máy chủ. Vui lòng thử lại.',
        timeout: 'Máy chủ phản hồi quá chậm. Chưa rõ thao tác đã được thực hiện hay chưa, hãy tải lại trang để kiểm tra.'
    };

    function createGuard() {
        var busy = Object.create(null);
        return {
            run: function (key, work) {
                if (busy[key]) {
                    return Promise.resolve(undefined);
                }
                busy[key] = true;
                return new Promise(function (resolve) {
                    resolve(work());
                }).then(function (value) {
                    delete busy[key];
                    return value;
                }, function (error) {
                    delete busy[key];
                    throw error;
                });
            }
        };
    }

    function fetchWithDeadline(url, options, ms, fetchImpl) {
        var controller = new AbortController();
        var timedOut = false;
        var timer = setTimeout(function () {
            timedOut = true;
            controller.abort();
        }, ms);
        var init = Object.assign({}, options, {signal: controller.signal});
        // fetch được đọc lúc gọi để vẫn đi qua bản csrf.js đã bọc.
        return (fetchImpl || root.fetch)(url, init).then(function (res) {
            return res.text().then(function (body) {
                clearTimeout(timer);
                return {ok: res.ok, status: res.status, headers: res.headers, body: body};
            });
        }).catch(function (error) {
            clearTimeout(timer);
            if (timedOut) {
                var timeout = new Error('timeout');
                timeout.name = 'TimeoutError';
                throw timeout;
            }
            throw error;
        });
    }

    function envelope(body) {
        try {
            var data = JSON.parse(body);
            return data && typeof data.ok === 'boolean' ? data : null;
        } catch (e) {
            return null;
        }
    }

    function postJson(url, params, ms, fetchImpl) {
        var options = {
            method: 'POST',
            headers: {'Content-Type': 'application/x-www-form-urlencoded'},
            body: new URLSearchParams(params).toString()
        };
        return fetchWithDeadline(url, options, ms, fetchImpl).then(function (res) {
            return envelope(res.body) || {ok: false, code: 'NO_RESPONSE', message: MSG.offline};
        }, function (error) {
            return error.name === 'TimeoutError'
                    ? {ok: false, code: 'TIMEOUT', message: MSG.timeout}
                    : {ok: false, code: 'NETWORK', message: MSG.offline};
        });
    }

    function secondsLeft(deadlineMs, nowMs) {
        return Math.max(0, Math.ceil((deadlineMs - nowMs) / 1000));
    }

    function mmss(seconds) {
        return String(Math.floor(seconds / 60)).padStart(2, '0') + ':' + String(seconds % 60).padStart(2, '0');
    }

    function bump(element) {
        var next = Number(element.dataset.value) + 1;
        element.dataset.value = String(next);
        return next;
    }

    var UI = {MSG: MSG, createGuard: createGuard, fetchWithDeadline: fetchWithDeadline, postJson: postJson,
        secondsLeft: secondsLeft, mmss: mmss, bump: bump};

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = UI;
    } else {
        root.UI = UI;
    }
})(typeof window !== 'undefined' ? window : globalThis);
```

- [ ] **Step 4:** Add `"/js/ui.js"` to `AccessRules.PUBLIC_PATHS` and to `AccessRulesTest.publicPages` (`forgot_password.jsp` is public).
- [ ] **Step 5:** Run JS and UNIT. Expected: pass.
- [ ] **Step 6:** `git add web/js/ui.js docs/remediation/verify/js src/java/Utils/AccessRules.java test/Utils/AccessRulesTest.java && git commit -m "T8.1a: shared request-state helpers (guard, deadline, envelope)"`

---

### Task 3: Shared chat history (T8.1b, fixes F-79)

**Files:**
- Create: `web/WEB-INF/jspf/chat_history.jspf`, `web/js/chat-history.js`
- Modify: `web/chat_main.jsp` (remove 311-433 and 435-658), `web/chat_session.jsp` (remove 521-640, 643-797, 1032-1094)
- Test: `docs/remediation/verify/offline/T31Test.java`

**Interfaces:**
- Consumes: `UI` (Task 2), `data-dialog-close` (Task 1).
- Produces globals used by inline handlers in both pages: `toggleCreateModal(bool)`, `toggleHistoryDrawer(bool)`.

- [ ] **Step 1: Failing check.** In `T31Test`, after the `"chat main page"` call:

```java
            page("chat main shows the error it was redirected with", "/SessionController?action=chatMain&error=create_failed",
                    "Không tạo được cuộc trò chuyện");
```

Run OFFLINE `T31Test` (expected: this check FAILs) and A11Y `--page=chat_main.jsp` (expected: violations).

- [ ] **Step 2:** Create `chat_history.jspf`. Start it with `<%@ page pageEncoding="UTF-8" %>`, then move `chat_session.jsp` lines 521-640 (create modal and drawer) into it. That copy is the base because it highlights the active session; `currentChat` is empty on `chat_main`. Then apply:

| Element | Change |
|---|---|
| `#createSessionModal` | add `role="dialog" aria-modal="true" aria-labelledby="createSessionTitle"` |
| its `<h3>` | `id="createSessionTitle"` |
| its `<label>` / input | `for="newSessionName"` / `id="newSessionName"` |
| its Hủy button | add `data-dialog-close` |
| `#historyDrawer` | add `role="dialog" aria-modal="true" aria-label="Lịch sử hội thoại" data-ctx="${pageContext.request.contextPath}" data-current="${currentChat.sessionId}"` |
| backdrop `<div onclick="toggleHistoryDrawer(false)">` | add `aria-hidden="true"` |
| panel (second child) | add `id="historyPanel"` |
| drawer close button | add `aria-label="Đóng lịch sử" data-dialog-close` |
| `#searchSessionInput` | add `aria-label="Tìm kiếm cuộc trò chuyện"`; `oninput` instead of `onkeyup` |
| `#display-area-*` | the `<div ... onclick>` becomes `<button type="button" ... onclick>` with `text-left` added; inner `<div>`/`<p>` become `<span class="... block">` |
| active row's button | add `${isActive ? 'aria-current="page"' : ''}` |
| two pin badge `c:if` blocks | replace by the single `<span>` of `chat_main.jsp` lines 380-388 |
| `#edit-input-*` | add `aria-label="Tên mới"` |
| save button | `onmousedown="event.preventDefault()" onclick="confirmEditSession(...)"`, `aria-label="Lưu tên mới"` |
| `#action-area-*` | add `group-focus-within:flex` |
| pin button | add `data-pin aria-pressed="${sessionItem.pinned}"` and `aria-label="Ghim <c:out value="${sessionItem.sessionName}"/>"` |
| rename button | add `id="rename-btn-${sessionItem.sessionId}"` and `aria-label="Đổi tên <c:out value="${sessionItem.sessionName}"/>"` |
| delete button | add `aria-label="Xóa <c:out value="${sessionItem.sessionName}"/>"` |
| after `</c:choose>` in `#historyItemsContainer` | `<p id="historyNoMatch" role="status" class="hidden text-xs text-gray-500 text-center py-4">Không có cuộc trò chuyện nào khớp.</p>` |

- [ ] **Step 3:** Create `web/js/chat-history.js`:

```js
/* Ngăn lịch sử và hộp "cuộc trò chuyện mới" của chat_main.jsp / chat_session.jsp (fragment chat_history.jspf). Cần ui.js. */
var drawer = document.getElementById('historyDrawer');
var historyUrl = drawer.dataset.ctx + '/SessionController';
var historyGuard = UI.createGuard();
var byId = function (id) {
    return document.getElementById(id);
};

function toggleCreateModal(open) {
    byId('createSessionModal').classList.toggle('hidden', !open);
}

function toggleHistoryDrawer(open) {
    var panel = byId('historyPanel');
    if (open) {
        drawer.classList.remove('hidden');
        setTimeout(function () {
            panel.classList.remove('translate-x-full');
        }, 10);
    } else {
        panel.classList.add('translate-x-full');
        setTimeout(function () {
            drawer.classList.add('hidden');
        }, 300);
    }
}

function selectHistorySession(id) {
    window.location.href = historyUrl + '?action=viewSession&sessionId=' + id;
}

function filterSessions() {
    var needle = byId('searchSessionInput').value.toLowerCase();
    var rows = document.querySelectorAll('.session-row');
    var shown = 0;
    rows.forEach(function (row) {
        var match = row.getAttribute('data-name').indexOf(needle) >= 0;
        row.classList.toggle('hidden', !match);
        row.classList.toggle('flex', match);
        shown += match ? 1 : 0;
    });
    byId('historyNoMatch').classList.toggle('hidden', rows.length === 0 || shown > 0);
}

function showEdit(id, editing) {
    byId('display-area-' + id).classList.toggle('hidden', editing);
    byId('action-area-' + id).classList.toggle('group-hover:flex', !editing);
    byId('action-area-' + id).classList.toggle('group-focus-within:flex', !editing);
    byId('edit-area-' + id).classList.toggle('hidden', !editing);
    byId('edit-area-' + id).classList.toggle('flex', editing);
}

function startEditSession(id) {
    showEdit(id, true);
    var input = byId('edit-input-' + id);
    input.focus();
    input.setSelectionRange(input.value.length, input.value.length);
}

function cancelEditSession(id) {
    showEdit(id, false);
}

function handleBlurEdit(id) {
    setTimeout(function () {
        if (!byId('edit-area-' + id).contains(document.activeElement)) {
            cancelEditSession(id);
        }
    }, 150);
}

function handleKeyEdit(event, id) {
    if (event.key !== 'Enter' && event.key !== 'Escape') {
        return;
    }
    // Esc ở đây chỉ hủy việc đổi tên, không đóng cả ngăn lịch sử (dialog.js bỏ qua phím đã xử lý).
    event.preventDefault();
    if (event.key === 'Enter') {
        confirmEditSession(id);
    } else {
        cancelEditSession(id);
        byId('rename-btn-' + id).focus();
    }
}

function confirmEditSession(id) {
    var name = byId('edit-input-' + id).value.trim();
    if (!name) {
        cancelEditSession(id);
        return;
    }
    historyGuard.run('rename-' + id, function () {
        return UI.postJson(historyUrl + '?action=updateSessionName', {sessionId: id, sessionNewName: name}, 15000).then(function (data) {
            if (!data.ok) {
                alert(data.message);
                byId('edit-input-' + id).focus(); // giữ ô đang sửa và nội dung đã gõ
                return;
            }
            byId('title-text-' + id).textContent = name;
            byId('display-area-' + id).closest('.session-row').setAttribute('data-name', name.toLowerCase());
            if (String(id) === drawer.dataset.current) {
                byId('currentSessionTitle').textContent = name;
            }
            cancelEditSession(id);
            byId('rename-btn-' + id).focus();
        });
    });
}

function deleteSession(id, name) {
    if (!confirm("Tất cả dữ liệu của cuộc trò chuyện '" + name + "' sẽ bị xóa vĩnh viễn. Bạn có chắc chắn không?")) {
        return;
    }
    historyGuard.run('delete-' + id, function () {
        return UI.postJson(historyUrl + '?action=deleteSession', {sessionId: id, sessionName: name}, 15000).then(function (data) {
            if (!data.ok) {
                alert(data.message);
            } else if (String(id) === drawer.dataset.current) {
                window.location.href = historyUrl + '?action=chatMain';
            } else {
                window.location.reload();
            }
        });
    });
}

function togglePinSession(id, button) {
    var pinned = button.getAttribute('aria-pressed') !== 'true';
    historyGuard.run('pin-' + id, function () {
        return UI.postJson(historyUrl + '?action=pinSession', {sessionId: id, isPinned: pinned}, 15000).then(function (data) {
            if (!data.ok) {
                alert(data.message);
                return;
            }
            var icon = button.querySelector('svg');
            icon.setAttribute('fill', pinned ? 'currentColor' : 'none');
            icon.classList.toggle('text-yellow-400', pinned);
            button.setAttribute('aria-pressed', String(pinned));
            button.setAttribute('title', pinned ? 'Bỏ ghim' : 'Ghim');
            byId('pin-badge-' + id).classList.toggle('hidden', !pinned);
            byId('pin-badge-' + id).classList.toggle('inline-flex', pinned);

            var row = button.closest('.session-row');
            var list = byId('historyItemsContainer');
            var others = Array.prototype.filter.call(list.querySelectorAll('[data-pin][aria-pressed="true"]'),
                    function (b) { return b !== button; });
            if (pinned || others.length === 0) {
                list.prepend(row);
            } else {
                others[others.length - 1].closest('.session-row').after(row);
            }
            button.focus();
        });
    });
}
```

(This also fixes a bug: the old unpin code matched the pin badge icon of every row and moved the row to the bottom.)

- [ ] **Step 4:** In both pages, replace the removed markup with `<%@ include file="/WEB-INF/jspf/chat_history.jspf" %>`, and put these two lines before the page's own `<script>`:

```jsp
<script src="${pageContext.request.contextPath}/js/ui.js"></script>
<script src="${pageContext.request.contextPath}/js/chat-history.js"></script>
```

Delete from the page scripts every function now in `chat-history.js`. `chat_main.jsp` keeps no inline script.

- [ ] **Step 5:** `chat_main.jsp`: `<div class="chat-container">` becomes `<main class="chat-container">` (and its closing tag); the friends link gets `aria-label="Danh sách bạn bè"`; the "AI Chatbot" nav link gets `aria-current="page"`. As the first child of the centred column add (F-79):

```jsp
<c:if test="${not empty param.error}">
    <div role="alert" class="mb-6 px-4 py-3 rounded-xl border border-red-500/30 bg-red-500/10 text-red-400 text-sm font-medium">
        <c:choose>
            <c:when test="${param.error == 'unauthorized'}">Không tìm thấy cuộc trò chuyện này.</c:when>
            <c:when test="${param.error == 'create_failed'}">Không tạo được cuộc trò chuyện. Vui lòng thử lại.</c:when>
            <c:otherwise>Liên kết cuộc trò chuyện không hợp lệ.</c:otherwise>
        </c:choose>
    </div>
</c:if>
```

- [ ] **Step 6:** Run OFFLINE `T31Test`, `T32Test`, `T5Test` and A11Y `--page=chat_main.jsp,chat_history.jspf`. Expected: all pass. The history search stays a client-side filter, so it needs no debounce.
- [ ] **Step 7:** `git add web docs/remediation/verify/offline/T31Test.java && git commit -m "T8.1b: one chat-history fragment with guarded actions, errors and keyboard access"`

---

### Task 4: Chat send (T8.1c)

**Files:**
- Modify: `src/java/Controller/ChatBotController.java:150-167,321-324`, `src/java/Utils/GeminiService.java`, `web/chat_session.jsp`
- Test: `test/Utils/GeminiServiceTest.java`, `docs/remediation/verify/offline/T6Test.java:423`

**Interfaces:**
- `ChatBotController` sends `X-Message-Id` whenever the user's message was stored, **also on a failed answer**.
- `public static int GeminiService.clientDeadlineSeconds(int calls)`, `static int deadlineSeconds(int calls, int connectMs, int readMs)`, `public static int ChatBotController.clientDeadlineSeconds()`.

- [ ] **Step 1: Failing tests.** In `GeminiServiceTest`:

```java
    @Test
    public void clientDeadlineCoversEveryCallOfOneChatTurn() {
        assertEquals(225, GeminiService.deadlineSeconds(6, 5_000, 30_000));
        assertEquals(16, GeminiService.deadlineSeconds(1, 1, 1));
    }
```

In `T6Test`, directly after the 504 check:

```java
        Db.check("T8.1 a failed answer still returns the stored message id", r.headers.get("X-Message-Id") != null);
```

- [ ] **Step 2:** Run UNIT (compile error: `deadlineSeconds` missing) and OFFLINE `T6Test` (new check FAILs).
- [ ] **Step 3:** `GeminiService`:

```java
    /** Thời gian trình duyệt nên chờ một lượt chat: mọi lần gọi Gemini đều hết hạn, cộng 15 giây xử lý. */
    public static int clientDeadlineSeconds(int calls) {
        return deadlineSeconds(calls,
                AppConfig.getIntInRange("GEMINI_CONNECT_TIMEOUT_MS", 5_000, 1, 60_000),
                AppConfig.getIntInRange("GEMINI_READ_TIMEOUT_MS", 30_000, 1, 300_000));
    }

    static int deadlineSeconds(int calls, int connectMs, int readMs) {
        return (int) (((long) calls * (connectMs + readMs) + 999) / 1000) + 15;
    }
```

`ChatBotController`:

```java
    /** Một lượt chat gọi Gemini tối đa 1 + MAX_AI_LOOP lần. */
    public static int clientDeadlineSeconds() {
        return GeminiService.clientDeadlineSeconds(MAX_AI_LOOP + 1);
    }
```

Delete the `X-Message-Id` block before `out.print(finalResponse)` and set the header as soon as a row exists, so a later failure (including the attachment insert) still reports it. Inside `if (hasMessage)`, after the `-1` check:

```java
                // ID thật của tin đã lưu, kể cả khi câu trả lời lỗi sau đó: trình duyệt gửi lại bằng cách thay tin này.
                response.setHeader("X-Message-Id", String.valueOf(firstInsertedId));
```

Inside `if (hasAttachment)`, in the existing `if (firstInsertedId == -1)` block:

```java
                    firstInsertedId = sysMsgId;
                    response.setHeader("X-Message-Id", String.valueOf(firstInsertedId));
```

- [ ] **Step 4:** Run UNIT and OFFLINE `T6Test`, `T4Test`. Expected: pass.
- [ ] **Step 5:** `chat_session.jsp` markup:
  - `#chatConfig`: add `data-deadline="<%= Controller.ChatBotController.clientDeadlineSeconds() %>"`.
  - `#chatLogsContainer`: add `role="log" aria-live="polite"`. The welcome bubble's outer `<div>` gets `id="welcomeBubble"`.
  - Above the input row: `<p id="editHint" class="hidden text-xs text-amber-400 mb-1">Đang sửa tin nhắn, gửi sẽ thay tin cũ. Nhấn Esc để hủy.</p>`.
  - Input: `aria-label="Câu hỏi cho AI"`. Send button: `id="sendBtn" aria-label="Gửi câu hỏi"`, add `disabled:opacity-50`. Attach button: `id="attachBtn" aria-label="Đính kèm tài liệu mới"`. File input: `aria-label="Chọn tệp đính kèm"`. Remove-chip button: `aria-label="Bỏ tệp đính kèm"`.
  - `<div class="chat-container">` becomes `<main class="chat-container">`; header `<h2>AI Chatbot</h2>` becomes `<h1>` (extend the `.chat-header h2` style to `h1`).
  - The decorative bell with "3" (lines 367-370): add `aria-hidden="true"`, remove `cursor-pointer hover:bg-gray-700`. It has no handler.
  - The three message action rows (lines 420, 446, and the two templates): add `group-focus-within:opacity-100`.
  - Friends link: `aria-label="Danh sách bạn bè"`. Nav link: `aria-current="page"`.
- [ ] **Step 6:** Replace `handleInputKeyDown`, `editPrompt` and `processSendMessage` with the code below. Move the existing user template (lines 912-932) into `userBubbleHtml(tempMsgId, displayMessage)` and the bot template (985-1001) into `botBubbleHtml(parsedHTML)`, each returning the same string. Move the error template (1014-1022) into `showChatError`, adding `role="alert"` to its outer `<div>`.

```js
            const sendGuard = UI.createGuard();
            const CHAT_URL = '<%= request.getContextPath()%>/ChatBotController';
            const DELETE_URL = '<%= request.getContextPath()%>/SessionController?action=deleteMessagesFrom';
            const CHAT_SESSION_ID = '${currentChat.sessionId}';
            const SYSTEM_ERROR = 'Đã xảy ra lỗi hệ thống. Vui lòng thử lại.';

            function handleInputKeyDown(event) {
                if (event.key === 'Enter') {
                    event.preventDefault();
                    processSendMessage();
                } else if (event.key === 'Escape' && editingContainer) {
                    event.preventDefault();
                    stopEditing();
                    document.getElementById('userChatInput').value = '';
                }
            }

            function startEditing(container) {
                stopEditing();
                editingContainer = container;
                editingMessageId = container.getAttribute('data-msg-id');
                container.style.opacity = '0.5';
                document.getElementById('editHint').classList.remove('hidden');
            }

            function stopEditing() {
                if (editingContainer) {
                    editingContainer.style.opacity = '';
                }
                editingContainer = null;
                editingMessageId = null;
                document.getElementById('editHint').classList.add('hidden');
            }

            function editPrompt(btnEl) {
                const container = btnEl.closest('.msg-container');
                if (container.getAttribute('data-msg-id').startsWith('temp-')) {
                    alert('Hãy tải lại trang trước khi sửa tin nhắn này.');
                    return;
                }
                let text = container.querySelector('.msg-content').innerText.trim();
                text = text.split('📎 Đã đính kèm:')[0].trim();
                const input = document.getElementById('userChatInput');
                input.value = text;
                input.focus();
                startEditing(container);
            }

            function setSending(sending) {
                ['userChatInput', 'sendBtn', 'attachBtn'].forEach(id => document.getElementById(id).disabled = sending);
            }

            function restoreInput(text, attachment) {
                document.getElementById('userChatInput').value = text;
                if (attachment) {
                    currentAttachment = attachment;
                    document.getElementById('filePreviewContainer').classList.remove('hidden');
                    const chip = document.getElementById('attachment-chip');
                    if (chip) {
                        chip.style.display = '';
                    }
                }
            }

            function appendHtml(html) {
                const logs = document.getElementById('chatLogsContainer');
                logs.insertAdjacentHTML('beforeend', html);
                scrollToBottom();
                return logs.lastElementChild;
            }

            // Một lượt gửi tại một thời điểm, kể cả bước xóa tin cũ.
            function processSendMessage() {
                return sendGuard.run('send', sendMessage);
            }

            async function sendMessage() {
                const input = document.getElementById('userChatInput');
                const text = input.value.trim();
                const attachment = currentAttachment;
                if (!text && !attachment) {
                    return;
                }
                setSending(true);
                try {
                    if (editingContainer) {
                        const del = await UI.postJson(DELETE_URL, {messageId: editingMessageId, sessionId: CHAT_SESSION_ID}, 15000);
                        if (!del.ok) {
                            showChatError(del.message);   // chưa gửi gì: ô nhập và trạng thái sửa giữ nguyên
                            return;
                        }
                        while (editingContainer.nextElementSibling) {
                            editingContainer.nextElementSibling.remove();
                        }
                        editingContainer.remove();
                        stopEditing();
                    }
                    await deliver(text, attachment);
                } finally {
                    setSending(false);
                    input.focus();
                }
            }

            async function deliver(text, attachment) {
                let shown = escapeHtml(text);
                if (attachment) {
                    shown += '<span class="text-indigo-300 text-xs block mt-1">📎 Đã đính kèm: ' + escapeHtml(attachment) + '</span>';
                }
                const tempId = 'temp-' + Date.now();
                const bubble = appendHtml(userBubbleHtml(tempId, shown));
                document.getElementById('userChatInput').value = '';
                removeAttachedFile();
                const typing = appendHtml('<p class="text-xs text-gray-400 animate-pulse">AI đang trả lời...</p>');

                const body = new URLSearchParams({message: text, sessionId: CHAT_SESSION_ID});
                if (attachment) {
                    body.append('attachment', attachment);
                }
                let res;
                try {
                    res = await UI.fetchWithDeadline(CHAT_URL, {method: 'POST',
                        headers: {'Content-Type': 'application/x-www-form-urlencoded'}, body: body.toString()},
                            Number(chatConfig.deadline) * 1000);
                } catch (error) {
                    // Không biết máy chủ đã lưu hay trả lời chưa: giữ tin trên màn hình, trả lại nội dung, yêu cầu kiểm tra.
                    showChatError(error.name === 'TimeoutError' ? UI.MSG.timeout
                            : UI.MSG.offline + ' Hãy tải lại trang để kiểm tra trước khi gửi lại.');
                    restoreInput(text, attachment);
                    return;
                } finally {
                    typing.remove();
                }

                const storedId = res.headers.get('X-Message-Id');
                if (storedId) {
                    bubble.id = 'msg-container-' + storedId;
                    bubble.setAttribute('data-msg-id', storedId);
                }
                if (res.ok) {
                    const welcome = document.getElementById('welcomeBubble');
                    if (welcome) {
                        welcome.remove();
                    }
                    appendHtml(botBubbleHtml(renderMarkdown(res.body)));
                    return;
                }
                // Chỉ hiện thân text/plain của chính ứng dụng; trang HTML của proxy/máy chủ không được lên màn hình.
                const isText = (res.headers.get('Content-Type') || '').startsWith('text/plain');
                showChatError(isText && res.body.trim() ? res.body.trim() : SYSTEM_ERROR);
                restoreInput(text, attachment);
                if (storedId) {
                    startEditing(bubble);   // gửi lại sẽ thay tin đã lưu, không nhân đôi
                } else {
                    bubble.remove();
                }
            }
```

`showChatError(message)` calls `appendHtml` with the error template, using `escapeHtml(message).replace(/\n/g, '<br>')` as its text. `copyMessageContent` does not change.

- [ ] **Step 7:** Run OFFLINE `T31Test` and A11Y `--page=chat_session.jsp`. Expected: pass.
- [ ] **Step 8:** `git add src test web docs/remediation/verify/offline/T6Test.java && git commit -m "T8.1c: chat send is single-flight, has a deadline, and a failed send keeps the input"`

---

### Task 5: Forgot password and SMTP timeouts (T8.1d, fixes F-78)

**Files:**
- Modify: `src/java/Utils/EmailUtil.java:26-37`, `web/forgot_password.jsp`, `docs/remediation/app.properties.example`
- Create: `test/Utils/EmailUtilTest.java`

- [ ] **Step 1: Failing test:**

```java
package Utils;

import static org.junit.Assert.assertTrue;

import java.util.Properties;
import org.junit.Test;

/** Mọi lời gọi SMTP phải có hạn chờ (F-78). */
public class EmailUtilTest {

    @Test
    public void everySmtpStepHasATimeout() {
        Properties p = EmailUtil.getMailProperties();
        for (String key : new String[]{"mail.smtp.connectiontimeout", "mail.smtp.timeout", "mail.smtp.writetimeout"}) {
            assertTrue(key, Integer.parseInt(p.getProperty(key, "0")) > 0);
        }
    }
}
```

- [ ] **Step 2:** Run UNIT. Expected: compile error, `getMailProperties() has private access`.
- [ ] **Step 3:** Make `getMailProperties()` package-private and add before `return props;`:

```java
        // Không có hạn chờ thì JavaMail chờ vô hạn và giữ luôn thread của request (F-78).
        String timeout = String.valueOf(AppConfig.getIntInRange("SMTP_TIMEOUT_MS", 10_000, 1_000, 60_000));
        props.put("mail.smtp.connectiontimeout", timeout);
        props.put("mail.smtp.timeout", timeout);
        props.put("mail.smtp.writetimeout", timeout);
```

Add `SMTP_TIMEOUT_MS=10000` next to the other `SMTP_` keys in `app.properties.example`. Run UNIT: pass.

- [ ] **Step 4:** `forgot_password.jsp` markup:
  - Delete the `#step-locked` block (lines 71-77). Nothing has called `goToLockedStep` since T3.5, and its "12 tiếng" text is wrong.
  - `#email-alert` and `#otp-alert`: add `role="alert"`.
  - Email label: `for="input-email"`.
  - OTP inputs: `inputmode="numeric" aria-label="Chữ số 1"` through `"Chữ số 6"`; the first also gets `autocomplete="one-time-code"`.
  - `#countdown`: `data-seconds="<%= Utils.AuthLimits.otpValidMs() / 1000 %>"` (the page hard-coded 120 while `OTP_VALID_SECONDS` is configurable).
  - Wrap the left column's content in `<main class="w-full max-w-md my-auto">` (replaces that `<div>`).
  - Add `<script src="<%= request.getContextPath()%>/js/ui.js"></script>` before the page script.
- [ ] **Step 5:** Delete `stepLocked`, `lockedMessage`, `goToLockedStep`, and replace everything from `let currentEmail` through the end of the `btnVerifyOtp` listener (keep `showAlert`, the `otpDigits` listeners and the Enter listener):

```js
            const OTP_SECONDS = Number(countdownEl.dataset.seconds);
            const API = '<%= request.getContextPath()%>/ForgotPasswordController';
            const guard = UI.createGuard();
            let currentEmail = '';
            let countdownTimer = null;
            let expiresAt = 0;

            function api(action, extra) {
                return UI.postJson(API, Object.assign({action: action, email: currentEmail}, extra), 30000);
            }

            // Một request tại một thời điểm cho cả ba nút: trả lời cũ không bao giờ đè lên mã mới.
            function once(button, busyLabel, work) {
                return guard.run('otp', async () => {
                    const label = button.innerText;
                    const buttons = [btnSendOtp, btnResendOtp, btnVerifyOtp];
                    buttons.forEach(b => b.disabled = true);
                    button.innerText = busyLabel;
                    let leaving = false;
                    try {
                        leaving = await work();
                    } finally {
                        button.innerText = label;
                        if (!leaving) {
                            buttons.forEach(b => b.disabled = false);
                            syncExpiry();
                        }
                    }
                });
            }

            function expired() {
                return expiresAt > 0 && UI.secondsLeft(expiresAt, Date.now()) === 0;
            }

            function syncExpiry() {
                btnVerifyOtp.classList.toggle('opacity-50', expired());
                if (expired()) {
                    btnVerifyOtp.disabled = true;
                }
            }

            function tick() {
                const left = UI.secondsLeft(expiresAt, Date.now());
                countdownEl.innerText = left > 0 ? UI.mmss(left) : 'Hết hạn';
                if (left === 0) {
                    clearInterval(countdownTimer);
                    syncExpiry();
                    showAlert(otpAlert, 'Mã OTP đã hết hạn. Vui lòng bấm "Gửi lại mã".', 'error');
                }
            }

            // Đếm theo đồng hồ, không theo số lần setInterval chạy (tab ẩn bị làm chậm).
            function startCountdown() {
                clearInterval(countdownTimer);
                expiresAt = Date.now() + OTP_SECONDS * 1000;
                btnVerifyOtp.disabled = false;
                syncExpiry();
                tick();
                countdownTimer = setInterval(tick, 1000);
            }

            function showOtpStep() {
                otpTargetEmail.innerText = currentEmail;
                stepEmail.classList.add('hidden');
                stepOtp.classList.remove('hidden');
                subtitle.innerText = 'Nhập mã xác nhận được gửi qua Email';
                otpAlert.classList.add('hidden');
                otpDigits.forEach(d => d.value = '');
                startCountdown();
                otpDigits[0].focus();
            }

            const SEND_TIMEOUT = 'Máy chủ phản hồi chậm. Mã có thể đã được gửi: hãy kiểm tra email trước khi bấm "Gửi lại mã".';

            async function send(alertBox) {
                const data = await api('sendOTP', {});
                if (data.ok) {
                    showOtpStep();
                } else if (data.code === 'TIMEOUT') {
                    showOtpStep();   // quá hạn chờ không phải là thất bại: cho nhập mã nếu nó đến
                    showAlert(otpAlert, SEND_TIMEOUT, 'error');
                } else {
                    showAlert(alertBox, data.message, 'error');
                }
                return false;
            }

            btnSendOtp.addEventListener('click', () => {
                const email = inputEmail.value.trim();
                if (!email) {
                    showAlert(emailAlert, 'Vui lòng nhập email.', 'error');
                    return;
                }
                currentEmail = email;
                once(btnSendOtp, 'Đang gửi...', () => send(emailAlert));
            });

            btnResendOtp.addEventListener('click', () => once(btnResendOtp, 'Đang gửi lại...', () => send(otpAlert)));

            btnVerifyOtp.addEventListener('click', () => {
                const otp = Array.from(otpDigits).map(d => d.value).join('');
                if (otp.length !== 6) {
                    showAlert(otpAlert, 'Vui lòng nhập đủ 6 số.', 'error');
                    return;
                }
                once(btnVerifyOtp, 'Đang xác nhận...', async () => {
                    const data = await api('verifyOTP', {otp: otp});
                    if (data.ok) {
                        clearInterval(countdownTimer);
                        window.location.href = 'reset_password.jsp?email=' + encodeURIComponent(currentEmail);
                        return true;   // đang rời trang: giữ nút bị khóa
                    }
                    showAlert(otpAlert, data.message, 'error');
                    if (data.code === 'OTP_INVALID') {
                        otpDigits.forEach(d => d.value = '');   // lỗi mạng thì giữ lại số đã nhập
                        otpDigits[0].focus();
                    }
                    return false;
                });
            });
```

- [ ] **Step 6:** Run OFFLINE `T31Test`, `T32Test`, `T35Test`, `T5Test` and A11Y `--page=forgot_password.jsp`. Expected: pass.
- [ ] **Step 7:** `git add src test web docs/remediation/app.properties.example && git commit -m "T8.1d: forgot-password states and deadlines, SMTP timeouts (F-78)"`

---

### Task 6: Explore (T8.1e)

**Files:** Modify `web/FileExplore.jsp`; test in `T31Test.java`.

- [ ] **Step 1: Failing check** after the `"explore page (Gson data)"` call:

```java
            page("explore says when a search matched nothing", "/DocumentController?action=explore&query=zzzz-none",
                    "Không tìm thấy tài liệu nào khớp", "Xóa tìm kiếm");
```

Run OFFLINE `T31Test`: FAIL. Run A11Y `--page=FileExplore.jsp`: violations.

- [ ] **Step 2:** Replace `<div id="documents-grid" ...></div>` with a grid plus a server-rendered empty state (three different cases, each with its own action):

```jsp
<div id="documents-grid" class="grid grid-cols-1 lg:grid-cols-2 gap-5"></div>
<% if (publicDocuments.isEmpty()) {
        String exploreUrl = request.getContextPath() + "/MainController?action=explore&view=" + (isFriendsView ? "friends" : "public");
        boolean searching = currentSearchQuery != null && !currentSearchQuery.trim().isEmpty(); %>
<div class="flex flex-col items-center gap-3 py-16 rounded-2xl border border-gray-700 bg-gray-800 text-sm text-gray-400">
    <% if (searching) { %>
    <p>Không tìm thấy tài liệu nào khớp "<%= Utils.Html.esc(currentSearchQuery) %>".</p>
    <a class="btn-secondary" href="<%= exploreUrl %>">Xóa tìm kiếm</a>
    <% } else if (isFriendsView) { %>
    <p>Bạn bè chưa chia sẻ tài liệu nào.</p>
    <a class="btn-secondary" href="<%= request.getContextPath() %>/MainController?action=friendList">Quản lý bạn bè</a>
    <% } else { %>
    <p>Chưa có tài liệu công khai nào.</p>
    <a class="btn-secondary" href="<%= request.getContextPath() %>/user_dashboard.jsp">Tải tài liệu của bạn lên</a>
    <% } %>
</div>
<% } %>
```

In `renderDocuments`, the empty branch becomes `loadMoreBtn.classList.add('hidden'); return;`.

- [ ] **Step 3:** Load `js/ui.js` after `security.js`. Replace `toggleBookmark`:

```js
            const guard = UI.createGuard();

            // Mỗi tài liệu một request: bấm đúp không lật bookmark hai lần.
            function toggleBookmark(docId) {
                return guard.run('bookmark-' + docId, () => UI.postJson(
                        '<%= request.getContextPath()%>/DocumentController?action=toggleBookmark&docId=' + encodeURIComponent(docId), {}, 15000)
                        .then(data => {
                            if (!data.ok) {
                                alert(data.message);
                                return;
                            }
                            const doc = internalDocs.find(d => d.id == docId);
                            if (doc) {
                                doc.isBookmarked = data.isBookmarked;
                                doc.bookmarks = data.newCount;
                                sortDocumentsArray();
                                renderDocuments();
                                const button = document.querySelector('[data-bookmark="' + doc.id + '"]');
                                if (button) {
                                    button.focus();   // thẻ đã đổi chỗ: giữ focus của người dùng bàn phím
                                }
                            }
                        }));
            }
```

- [ ] **Step 4:** Download total: on `#total-downloads-stat` add `data-value="<%= totalDownloads != null ? totalDownloads : 0 %>"`, and replace the parsing block in `handleDownload` with:

```js
                if (totalStatEl) {
                    totalStatEl.innerText = UI.bump(totalStatEl).toLocaleString() + " lượt";
                }
```

- [ ] **Step 5:** Accessibility:
  - Search input `aria-label="Từ khóa tìm tài liệu"`; friends link `aria-label="Danh sách bạn bè"`; nav link `aria-current="page"`.
  - Sort button: `aria-label="Sắp xếp tài liệu" aria-expanded="false" aria-controls="sort-menu"`. `toggleSortMenu` and `closeMenuOnClickOutside` set `aria-expanded` to match. Escape inside `#sort-menu` hides it and focuses the button.
  - The three sort `<li onclick>`: move `onclick`, the classes (plus `w-full`) to a `<button type="button">` inside the `<li>`; the selected one gets `aria-pressed="true"`.
  - Card templates: both `<img>` get `alt=""` (decorative avatar, the name follows). Bookmark button: `data-bookmark="\${escapeHtml(doc.id)}" aria-pressed="\${doc.isBookmarked}" aria-label="Lưu \${escapeHtml(doc.title)}"`. Report button: `aria-label="Báo cáo \${escapeHtml(doc.title)}"`.
- [ ] **Step 6:** Run OFFLINE `T31Test`, `T6WebTest`, `T5Test` and A11Y `--page=FileExplore.jsp`. Expected: pass.
- [ ] **Step 7:** `git add web docs/remediation/verify/offline/T31Test.java && git commit -m "T8.1e: Explore empty states, bookmark guard, download counter, keyboard sort"`

---

### Task 7: User dashboard (T8.2b)

**Files:** Modify `web/user_dashboard.jsp`.

- [ ] **Step 1:** Run A11Y `--page=user_dashboard.jsp`. Expected: violations (clickable, name, label, dialog, hover, current).
- [ ] **Step 2:** In `renderFileGrid`, both card templates:
  - Remove `onclick` from the card `<div>`; add `relative` to its classes.
  - The title becomes a stretched link. Folder: `<h3 ...><a class="after:absolute after:inset-0" href="<%= request.getContextPath()%>/FolderController?action=viewFolder&folderId=\${escapeHtml(item.id)}">\${escapeHtml(item.name)}</a></h3>`. File: the same with `DocumentController?action=viewPage&docId=...` and `target="_blank" rel="noopener"`.
  - Delete the first, duplicated folder delete block (lines 889-893): it sits under the second one and gives keyboard users two identical delete stops.
  - Action containers: add `z-10 group-focus-within:opacity-100`. Remove `onclick="event.stopPropagation();"`.
  - Names: `aria-label="Sửa thư mục \${escapeHtml(item.name)}"`, `"Xóa thư mục ..."`, `"Sửa tên \${escapeHtml(item.name)}"`, `"Xóa file ..."`.
- [ ] **Step 3:** Delete `#fileViewerModal` (lines 604-622). Nothing opens it and its close button calls `closeFileModal`, which does not exist.
- [ ] **Step 4:** Dialogs and fields:
  - `#createFolderModal`: `role="dialog" aria-modal="true" aria-labelledby="createFolderTitle"`; heading gets that id; folder name input `aria-label="Tên thư mục"`; Hủy gets `data-dialog-close`.
  - `#welcomeModal`: `role="dialog" aria-modal="true" aria-labelledby="welcomeTitle"`; heading gets the id; the start button gets `data-dialog-close`.
  - Search input `aria-label="Tìm tài liệu và thư mục"`; the unnamed link at line 531 and the friends link get `aria-label`; nav link `aria-current="page"`.
- [ ] **Step 5:** Error toasts must not vanish (§10). In `showToast`, set `toast.setAttribute('role', type === 'error' ? 'alert' : 'status')`. For `type === 'error'` append a button and skip the 4-second removal:

```js
                if (type === 'error') {
                    const close = document.createElement('button');
                    close.type = 'button';
                    close.textContent = '✕';
                    close.setAttribute('aria-label', 'Đóng thông báo');
                    close.onclick = () => toast.remove();
                    toast.appendChild(close);
                    return;
                }
```

Put this block after the line that animates the toast in (`setTimeout(..., 50)`) and before the 4000 ms timer.

- [ ] **Step 6:** Run A11Y `--page=user_dashboard.jsp` (pass) and OFFLINE `T31Test`, `T32Test` (pass).
- [ ] **Step 7:** `git add web/user_dashboard.jsp && git commit -m "T8.2b: dashboard cards and actions work with a keyboard; error toasts stay"`

---

### Task 8: Admin account type (T8.3, F-76)

**Decision to confirm with the user (D-39):** add a real Premium option. An admin-created Premium account has no `expires_at`, so it never expires and is never charged. That is what the existing `premium` value and the edit form's tier change already do.

**Files:** Modify `web/admin_manageUser.jsp:215-219`, `src/java/Controller/AdminController.java:251-270`, `docs/remediation/verify/offline/T17Test.java:41`, `T31Test.java`.

- [ ] **Step 1: Failing tests.** `T17Test`, after the STUDENT check:

```java
        r = Http.call(ac, "POST", Http.params("action", "createUser", "username", "vip", "email", "vip@x.com", "password", "Str0ng!pass", "role", "PREMIUM"), admin, "ADMIN");
        Db.check("T8.3 PREMIUM creates a STUDENT on tier 3", Db.count("SELECT COUNT(*) FROM users WHERE email='vip@x.com' AND role='STUDENT' AND tier_id=3") == 1);
        r = Http.call(ac, "POST", Http.params("action", "createUser", "username", "old", "email", "old@x.com", "password", "Str0ng!pass", "role", "free"), admin, "ADMIN");
        Db.check("T8.3 the stale alias 'free' is rejected", s(r).contains("error=invalid_input"));
```

`T31Test`, near the admin users page:

```java
            page("admin create form offers both student tiers", "/MainController?action=listUsers", "Học viên (Free)", "Học viên (Premium)");
```

- [ ] **Step 2:** Run OFFLINE `T17Test T31Test`. Expected: the alias check and the form check FAIL.
- [ ] **Step 3:** Form:

```jsp
<label class="form-label" for="newAccountType">Loại tài khoản</label>
<select name="role" id="newAccountType" class="form-input cursor-pointer">
    <option value="STUDENT">Học viên (Free)</option>
    <option value="PREMIUM">Học viên (Premium)</option>
    <option value="ADMIN">Admin (Quản trị viên)</option>
</select>
```

`AdminController`: whitelist becomes `Validation.isOneOf(accountKey, "student", "premium", "admin")`, delete only the label line `case "free":` (line 263, it shares the body of `case "student":`), and change the comment to `// Whitelist (F-11): đúng ba giá trị của form tạo tài khoản.`

- [ ] **Step 4:** Run OFFLINE `T17Test T31Test T5Test T32Test`. Expected: pass.
- [ ] **Step 5:** `git add web/admin_manageUser.jsp src/java/Controller/AdminController.java docs/remediation/verify/offline && git commit -m "T8.3: account type labels match what is created"`

---

### Task 9: Admin pages (T8.2c)

**Files:** `web/admin_*.jsp` (8 files); delete `web/WEB-INF/tags/AdminLayout.tag` (no page uses it; 3 violations).

- [ ] **Step 1:** Run A11Y `--page=admin_dashboard.jsp,admin_document_reports.jsp,admin_manageDocument.jsp,admin_manageTrans.jsp,admin_manageUser.jsp,admin_profile.jsp,admin_report_config.jsp,admin_system_config.jsp`. Expected: violations.
- [ ] **Step 2:** Apply these rules to every line the checker prints:

| Rule | Fix |
|---|---|
| `label` with a visible `<label>` | give the control an `id` and the label `for` |
| `label` in a table row | `aria-label` naming column and row, escaped: `aria-label="Giá của gói <%= Utils.Html.esc(tierName) %>"`; for the transaction status select, `aria-label="Trạng thái giao dịch #<id>"` |
| `name` | `aria-label` that names the item: `aria-label="Chỉnh sửa <%= Utils.Html.esc(u.getUsername())%>"`, `"Xóa tài khoản <name>"` |
| `current` | `aria-current="page"` |

  - `admin_manageUser.jsp` dialogs: `#createUserModal` and `#editUserModal` get `role="dialog" aria-modal="true" aria-labelledby="createUserTitle"` / `"editUserTitle"`, headings get those ids, Hủy buttons get `data-dialog-close`. Edit form ids already exist (`editUsername`, ...): only add `for`.
  - Pages with 0 `<h1>` (`admin_document_reports`, `admin_report_config`, `admin_system_config`): the visible page title element becomes `<h1>` with the same classes.
  - Banner fragment `admin_error_banner.jspf`: add `role="alert"` to its container.
- [ ] **Step 3:** `git rm web/WEB-INF/tags/AdminLayout.tag`
- [ ] **Step 4:** Run the same A11Y command (pass) and OFFLINE `T31Test T32Test T6WebTest` (pass; `T31Test` proves names with markup stay escaped in the new attributes).
- [ ] **Step 5:** `git add web && git commit -m "T8.2c: admin forms, dialogs and icon buttons have names"`

---

### Task 10: Remaining pages (T8.2d)

**Files:** every file A11Y still lists. Expected set: `CreditWallet`, `Membership`, `document_edit`, `document_upload`, `document_view`, `publicDocument_view`, `folder_edit`, `friendMain`, `guest_dashboard`, `index`, `login`, `profile`, `register`, `report_create`, `report_edit`, `reset_password`, `search_results`, `share_document`.

- [ ] **Step 1:** Run A11Y. Expected: only files from that set.
- [ ] **Step 2:** Apply the rules of Task 9's table, plus:

| Rule | Fix |
|---|---|
| `name` on the friends icon link (9 pages) | `aria-label="Danh sách bạn bè"` |
| `name` on `✕` / eye buttons | `aria-label="Đóng"`, `"Đóng tab"`, `"Hiện hoặc ẩn mật khẩu"` |
| `alt` | `alt=""` for avatars next to a name |
| `main` | turn the page's content wrapper `<div>` into `<main>` (same classes). `register.jsp` and `share_document.jsp` are "Hello World" stubs: wrap the `<h1>`. `index.jsp`: `<main class="loader" role="status">` |
| `dialog` | `role="dialog" aria-modal="true" aria-labelledby="<heading id>"` and `data-dialog-close` on the close button |

  Dialogs: `CreditWallet` `#deposit-modal`, `#qr-modal`, `#admin-pending-modal` (its "Đồng ý" button is the close button); `Membership` `#purchase-modal`; `friendMain` `#addFriendModal`, `#searchResultModal`; `document_view` `#deleteModal`.
  `document_view` / `publicDocument_view` side panels (`aside`) are not modal: only name their close buttons.
- [ ] **Step 3:** Run A11Y with no options. Expected: `ALL PASS`.
- [ ] **Step 4:** Run OFFLINE (everything) and UNIT, JS. Expected: pass.
- [ ] **Step 5:** `git add web && git commit -m "T8.2d: names, labels, landmarks and dialogs on the remaining pages"`

---

### Task 11: Runtime verification and close (T8.4)

**Files:** `docs/remediation/{TASKS,STATUS,FINDINGS,CONVENTIONS,CODEBASE,README}.md`

The checks above read source and server HTML. None of them runs the page in a browser, so nothing in T8.1 or T8.2 is `[x]` until this task passes.

- [ ] **Step 1:** Start a local Tomcat 9 + SQL Server instance on a throw-away database (as in T7.3). Run `security-regression.sh`: 0 failed.
- [ ] **Step 2:** In a browser, with the console open (no errors expected):

| Do | Expect |
|---|---|
| Chat: send, press Enter twice fast while editing a message | one request pair, one prompt used |
| Restart with `GEMINI_READ_TIMEOUT_MS=1`; send | AI-busy text, input restored, "đang sửa" hint; send again: one user message in `chat_messages` |
| DevTools offline; send | offline text, input restored |
| Chat history: rename, pin, unpin, delete; search for nonsense | row order stays right; "no match" line |
| Forgot password: double-click send; hide the tab for 30 s | one request; countdown correct |
| Explore: double-click bookmark; download twice with the browser language `vi-VN` | one toggle; total rises by 2 |

- [ ] **Step 3:** Mouse unplugged: (a) upload: dashboard, "Tải lên", file picker, wizard, save; (b) chat: new session, send, edit, rename, close the drawer with Escape; (c) admin: open the user edit dialog, Tab around it, save, reopen, Escape, focus is back on the same row's edit button; (d) wallet: deposit dialog to QR dialog and back. Record each result in the T8.4 notes, including anything that failed.
- [ ] **Step 4:** Docs: tick tasks (only what was verified), mark F-76, F-78, F-79 fixed, add to `CONVENTIONS.md` a short §14 (use `UI.postJson` / `createGuard`; `role="dialog"` + `data-dialog-close`; run A11Y and JS) and decisions D-39 (Premium option), D-40 (Node used for checks only), D-41 (rules not applied, below). Add `js/` and `chat_history.jspf` to `CODEBASE.md`, the two commands to `README.md`.
- [ ] **Step 5:** Commit, push the branch, open a PR to `revamp/d_dev` only when the user asks. Do not merge. PR description follows checklist Part 3:
  1. Requests: page load 1; chat send 1 (2 when editing); rename/pin/delete/bookmark 1 each; OTP actions 1 each.
  2. Failure: every AJAX action shows a Vietnamese message; timeout has its own message; failed input is kept.
  3. Concurrency: client guards stop double submits in one tab; the server rules of Phase 4 are unchanged.
  4. Configuration: new `SMTP_TIMEOUT_MS` (10000); the chat deadline follows the two `GEMINI_*_TIMEOUT_MS` keys.
  5. Not applied (D-41): server-rendered pages have no loading state; the sidebar stays copied per page and colours stay literal (no design tokens); narrow/mobile layout is not addressed (fixed `w-64` sidebar); `fetch` is not aborted on navigation beyond what the browser does.

---

## Spec coverage

| Requirement | Task |
|---|---|
| T8.1 loading / error / empty chain | 3, 4, 6 |
| T8.1 re-entry guards | 3, 4, 5, 6 |
| T8.1 stale responses | 4 (single flight), 5 (one request across buttons), 6 (per document) |
| T8.1 timeout vs failure | 2, 4, 5 |
| T8.2 clickable `div`s, icon names, labels | 1 (checker), 3, 6, 7, 9, 10 |
| T8.2 modal focus | 1, 3, 7, 9, 10 |
| T8.2 keyboard walkthrough | 11 |
| T8.3 | 8 |
| Phase goal "checklist §01 and §10 pass" | 11 step 5 lists the stated exceptions |
