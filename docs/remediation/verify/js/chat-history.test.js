// Runs the real web/js/chat-history.js (with ui.js) against a tiny fake DOM and a fake server.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const web = path.join(__dirname, '..', '..', '..', '..', 'web');

function element(attrs = {}) {
    return {
        attrs: Object.assign({}, attrs), dataset: {}, value: '', textContent: '',
        classList: {toggle() {}, add() {}, remove() {}},
        setAttribute(name, value) { this.attrs[name] = value; },
        getAttribute(name) { return this.attrs[name]; },
        focus() {}
    };
}

test('after a rename the row buttons and the delete question use the new name', async () => {
    const pin = element({'aria-label': 'Ghim Cu'});
    const rename = element({'aria-label': 'Đổi tên Cu'});
    const remove = element({'aria-label': 'Xóa Cu', 'data-name': 'Cu'});
    const row = element({'data-name': 'cu'});
    row.querySelector = selector => ({'[data-pin]': pin, 'button[data-name]': remove})[selector] || null;
    const display = element();
    display.closest = () => row;
    const drawer = element();
    drawer.dataset = {ctx: '/ctx', current: '9'};
    const input = element();
    input.value = 'Ten moi';
    const byId = {historyDrawer: drawer, 'edit-input-5': input, 'title-text-5': element(), 'display-area-5': display,
        'action-area-5': element(), 'edit-area-5': element(), 'rename-btn-5': rename};

    const context = {
        document: {getElementById: id => byId[id] || null},
        fetch: () => Promise.resolve({ok: true, status: 200, headers: {get: () => null}, text: () => Promise.resolve('{"ok":true}')}),
        alert() {},
        URLSearchParams, AbortController, setTimeout, clearTimeout
    };
    context.window = context;
    vm.createContext(context);
    vm.runInContext(fs.readFileSync(path.join(web, 'js', 'ui.js'), 'utf8'), context);
    vm.runInContext(fs.readFileSync(path.join(web, 'js', 'chat-history.js'), 'utf8'), context);

    context.confirmEditSession(5);
    await new Promise(resolve => setTimeout(resolve, 30));

    assert.deepStrictEqual(
            [pin.attrs['aria-label'], rename.attrs['aria-label'], remove.attrs['aria-label'], remove.attrs['data-name']],
            ['Ghim Ten moi', 'Đổi tên Ten moi', 'Xóa Ten moi', 'Ten moi']);
});
