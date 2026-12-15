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

test('loadPages accepts a hide list and rejects a malformed one', () => {
  const ok = [{ name: 'a', role: 'guest', path: '/x', hide: ['code', '.rid'] }];
  assert.strictEqual(loadPages(pagesFile(ok)).length, 1);
  assert.throws(() => loadPages(pagesFile([{ name: 'a', role: 'guest', path: '/x', hide: 'code' }])), /hide/);
  assert.throws(() => loadPages(pagesFile([{ name: 'a', role: 'guest', path: '/x', hide: [3] }])), /hide/);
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
