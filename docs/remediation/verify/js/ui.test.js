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
