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
