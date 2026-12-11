// Runs the real inline script of web/chat_session.jsp (with ui.js) against a tiny fake DOM and a fake server.
// Pins the send flow: one send at a time, a failed answer is replaced rather than duplicated, input is kept.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const web = path.join(__dirname, '..', '..', '..', '..', 'web');
const page = fs.readFileSync(process.env.CHAT_PAGE || path.join(web, 'chat_session.jsp'), 'utf8');
const inline = [...page.matchAll(/<script>([\s\S]*?)<\/script>/g)].pop()[1]
        .replace(/<%= request\.getContextPath\(\)%>/g, '/ctx')
        .replace(/\\\$\{/g, '\u0000{')
        .replace(/\$\{currentChat\.sessionId\}/g, '7')
        .replace(/\u0000\{/g, '${');

class El {
    constructor(id) {
        Object.assign(this, {id, children: [], parent: null, attrs: {}, style: {}, value: '', disabled: false, html: ''});
        const classes = new Set();
        this.classList = {add: c => classes.add(c), remove: c => classes.delete(c), contains: c => classes.has(c),
            toggle: (c, on) => on ? classes.add(c) : classes.delete(c)};
    }
    get lastElementChild() {
        return this.children[this.children.length - 1] || null;
    }
    get nextElementSibling() {
        return this.parent ? this.parent.children[this.parent.children.indexOf(this) + 1] || null : null;
    }
    append(el) {
        el.parent = this;
        this.children.push(el);
        return el;
    }
    insertAdjacentHTML(where, html) {
        const el = new El();
        el.html = html;
        const id = /data-msg-id="([^"]*)"/.exec(html);
        if (id) {
            el.attrs['data-msg-id'] = id[1];
        }
        this.append(el);
    }
    remove() {
        if (this.parent) {
            this.parent.children.splice(this.parent.children.indexOf(this), 1);
            this.parent = null;
        }
    }
    setAttribute(name, value) {
        this.attrs[name] = value;
    }
    getAttribute(name) {
        return this.attrs[name];
    }
    focus() {}
}

function reply(status, body, headers = {}) {
    return {ok: status < 300, status, text: () => Promise.resolve(body),
        headers: {get: name => headers[name] || null}};
}

/** chat(body) and remove(body) give the server's reply to each request. */
function load({chat, remove}) {
    const byId = {};
    ['userChatInput', 'sendBtn', 'attachBtn', 'editHint', 'chatLogsContainer', 'chatMessageLogs', 'chatConfig',
        'filePreviewContainer'].forEach(id => byId[id] = new El(id));
    byId.chatConfig.dataset = {attachment: '', initial: 'A', deadline: '5'};
    const calls = [];
    const context = {
        document: {getElementById: id => byId[id] || null, addEventListener() {}, querySelectorAll: () => []},
        fetch: (url, init) => {
            const kind = url.includes('ChatBotController') ? 'chat' : 'delete';
            const body = new URLSearchParams(init.body);
            calls.push({kind, body});
            return Promise.resolve((kind === 'chat' ? chat : remove)(body));
        },
        escapeHtml: s => String(s).replace(/</g, '&lt;'),
        renderMarkdown: s => s,
        alert() {},
        console: {log() {}, error() {}},
        URLSearchParams, AbortController, setTimeout, clearTimeout
    };
    context.window = context;
    vm.createContext(context);
    vm.runInContext(fs.readFileSync(path.join(web, 'js', 'ui.js'), 'utf8'), context);
    vm.runInContext(inline, context);

    const logs = byId.chatLogsContainer;
    const input = byId.userChatInput;
    return {
        calls, logs, input,
        kinds: () => calls.map(c => c.kind),
        enter: () => context.handleInputKeyDown({key: 'Enter', preventDefault() {}}),
        edit: (message, text) => context.editPrompt(
                {closest: () => Object.assign(message, {querySelector: () => ({innerText: text})})}),
        stored: id => {
            const el = new El('msg-container-' + id);
            el.attrs['data-msg-id'] = String(id);
            return logs.append(el);
        },
        shown: () => logs.children.map(c => c.html).join('')
    };
}

const settle = () => new Promise(resolve => setTimeout(resolve, 30));
const ok = () => reply(200, '{"ok":true}');

test('Enter twice while an edited message is replaced: one delete, one send', async () => {
    const chat = load({chat: () => reply(200, 'tra loi', {'X-Message-Id': '9'}), remove: ok});
    chat.edit(chat.stored(5), 'old');
    chat.input.value = 'new';
    chat.enter();
    chat.enter();
    await settle();
    assert.deepStrictEqual(chat.kinds(), ['delete', 'chat']);
});

test('after the AI fails, sending again replaces the stored message instead of storing it twice', async () => {
    let attempt = 0;
    const chat = load({
        chat: () => ++attempt === 1
                ? reply(504, 'AI đang bận', {'X-Message-Id': '42', 'Content-Type': 'text/plain;charset=UTF-8'})
                : reply(200, 'tra loi', {'X-Message-Id': '43'}),
        remove: ok
    });
    chat.input.value = 'hi';
    chat.enter();
    await settle();
    assert.strictEqual(chat.input.value, 'hi');
    assert.match(chat.shown(), /AI đang bận/);

    chat.enter();
    await settle();
    assert.deepStrictEqual(chat.kinds(), ['chat', 'delete', 'chat']);
    assert.strictEqual(chat.calls[1].body.get('messageId'), '42');
});

test('when the old message cannot be deleted nothing is sent and the input is kept', async () => {
    const chat = load({chat: () => reply(200, 'tra loi'),
        remove: () => reply(404, '{"ok":false,"code":"NOT_FOUND","message":"Khong tim thay"}')});
    chat.edit(chat.stored(5), 'old');
    chat.input.value = 'new';
    chat.enter();
    await settle();
    assert.deepStrictEqual(chat.kinds(), ['delete']);
    assert.strictEqual(chat.input.value, 'new');
    assert.strictEqual(chat.input.disabled, false);
});

test('a proxy error page is not shown, and a message that was never stored is removed', async () => {
    const chat = load({chat: () => reply(502, '<html>Bad gateway</html>', {'Content-Type': 'text/html'}), remove: ok});
    chat.input.value = 'hi';
    chat.enter();
    await settle();
    assert.doesNotMatch(chat.shown(), /Bad gateway/);
    assert.doesNotMatch(chat.shown(), /data-msg-id/);
    assert.strictEqual(chat.input.value, 'hi');
});

test('a message cannot be picked for editing while a send is running', async () => {
    let finish;
    const chat = load({chat: () => reply(200, 'x'), remove: () => new Promise(resolve => finish = resolve)});
    const first = chat.stored(5);
    const second = chat.stored(8);
    chat.edit(second, 'two');
    chat.input.value = 'two again';
    chat.enter();
    chat.edit(first, 'one');
    finish(ok());
    await settle();
    assert.ok(chat.logs.children.includes(first), 'the earlier message stays on screen');
});
