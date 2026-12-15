'use strict';
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { assertLocal, loadPages, judge, shotPath } = require('./capture');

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

const BASE = 'http://localhost:8089/AIStudyHub';

function seen(overrides) {
  return Object.assign({ status: 200, finalUrl: `${BASE}/x`, styled: true, assetsOk: true, base: BASE }, overrides);
}

test('judge accepts a normal page', () => {
  const entry = { name: 'student-wallet', role: 'student', path: '/x' };
  assert.strictEqual(judge(entry, seen({})), null);
});

test('judge flags a signed-in page that ended on the login page', () => {
  const entry = { name: 'student-wallet', role: 'student', path: '/x' };
  const problem = judge(entry, seen({ finalUrl: `${BASE}/login.jsp?error=session_expired` }));
  assert.match(problem, /login/);
});

test('judge allows the login page for the guest login entry', () => {
  const entry = { name: 'guest-login', role: 'guest', path: '/login.jsp' };
  assert.strictEqual(judge(entry, seen({ finalUrl: `${BASE}/login.jsp` })), null);
});

test('judge flags a guest page that bounced to the login page', () => {
  const entry = { name: 'guest-public-document', role: 'guest', path: '/DocumentController?action=viewPublicPage&docId=6' };
  assert.match(judge(entry, seen({ finalUrl: `${BASE}/login.jsp` })), /ended on/);
});

test('judge flags a page that ended on a different address', () => {
  const entry = { name: 'student-folder', role: 'student', path: '/FolderController?action=viewFolder&folderId=1' };
  const problem = judge(entry, seen({ finalUrl: `${BASE}/FolderController?action=viewFolder` }));
  assert.match(problem, /ended on/);
});

test('judge accepts a different final address only when the entry declares it', () => {
  const entry = { name: 'x', role: 'student', path: '/old', expectFinal: '/new' };
  assert.strictEqual(judge(entry, seen({ finalUrl: `${BASE}/new` })), null);
  assert.match(judge(entry, seen({ finalUrl: `${BASE}/old` })), /ended on/);
});

test('judge ignores the hash when comparing the final address', () => {
  const entry = { name: 'x', role: 'student', path: '/x?a=1' };
  assert.strictEqual(judge(entry, seen({ finalUrl: `${BASE}/x?a=1#top` })), null);
});

test('judge flags an unexpected status and honours expectStatus', () => {
  const entry = { name: 'x', role: 'guest', path: '/nope.jsp' };
  assert.match(judge(entry, seen({ status: 404, finalUrl: `${BASE}/nope.jsp` })), /404/);
  const expected = { name: 'x', role: 'guest', path: '/nope.jsp', expectStatus: 404 };
  assert.strictEqual(judge(expected, seen({ status: 404, finalUrl: `${BASE}/nope.jsp` })), null);
});

test('judge flags an unstyled page unless the entry skips the style check', () => {
  const entry = { name: 'x', role: 'guest', path: '/x' };
  assert.match(judge(entry, seen({ styled: false })), /style/);
  const skip = { name: 'x', role: 'guest', path: '/x', skipStyleCheck: true };
  assert.strictEqual(judge(skip, seen({ styled: false })), null);
});

test('judge flags a page whose web fonts did not load unless the entry skips the style check', () => {
  const entry = { name: 'x', role: 'guest', path: '/x' };
  assert.match(judge(entry, seen({ assetsOk: false })), /font/);
  const skip = { name: 'x', role: 'guest', path: '/x', skipStyleCheck: true };
  assert.strictEqual(judge(skip, seen({ assetsOk: false })), null);
});

test('shotPath keeps a failed page out of the baseline folder', () => {
  assert.strictEqual(shotPath('out', 'a', null), path.join('out', 'a.png'));
  assert.strictEqual(shotPath('out', 'a', 'status 500'), path.join('out', 'problems', 'a.png'));
});
