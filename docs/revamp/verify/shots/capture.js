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
    if (page.hide !== undefined && (!Array.isArray(page.hide) || !page.hide.every((s) => typeof s === 'string'))) {
      throw new Error(`bad hide list for ${page.name}: expected an array of CSS selectors`);
    }
  }
  return pages;
}

function addressOf(url) {
  const parsed = new URL(url);
  return parsed.pathname + parsed.search;
}

function judge(entry, result) {
  const expected = entry.expectStatus || 200;
  if (result.status !== expected) {
    return `status ${result.status}, expected ${expected}`;
  }
  const actualAddress = addressOf(result.finalUrl);
  if (entry.role !== 'guest' && /\/login\.jsp$/.test(new URL(result.finalUrl).pathname)) {
    return 'ended on the login page (session lost?)';
  }
  const expectedAddress = addressOf(result.base + (entry.expectFinal || entry.path));
  if (actualAddress !== expectedAddress) {
    return `ended on ${actualAddress}, expected ${expectedAddress}`;
  }
  if (!entry.skipStyleCheck && !result.styled) {
    return 'page has no style (CDN or app.css did not load; offline?)';
  }
  if (!entry.skipStyleCheck && !result.fontsOk) {
    return 'web fonts did not load (fonts blocked or offline?)';
  }
  return null;
}

function shotPath(outDir, name, problem) {
  return problem ? path.join(outDir, 'problems', `${name}.png`) : path.join(outDir, `${name}.png`);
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

const WELCOME_BLOCK_USER_IDS = { student: 1, admin: 2 };

async function blockWelcomeModal(page, role) {
  const userId = WELCOME_BLOCK_USER_IDS[role];
  await page.eval(`localStorage.setItem('blockWelcomeModalForever_User_${userId}', 'true')`);
}

async function hideElements(page, selectors) {
  if (!selectors || selectors.length === 0) {
    return;
  }
  const css = selectors.map((s) => `${s}{visibility:hidden!important}`).join('');
  await page.eval(`(function () { var style = document.createElement('style'); style.textContent = ${JSON.stringify(css)}; document.head.appendChild(style); return true; })()`);
}

const FONTS_OK = `(function () { var faces = Array.from(document.fonts); return faces.some(function (f) { return f.status === 'loaded'; }) && !faces.some(function (f) { return f.status === 'error'; }); })()`;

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
        await blockWelcomeModal(page, role);
      }
      sessions[role] = page;
    }
    for (const entry of pages) {
      const page = sessions[entry.role];
      await page.goto(options.base + entry.path);
      const finalUrl = await page.eval('location.href');
      const styled = await page.eval(STYLED);
      const fontsOk = await page.eval(FONTS_OK);
      const problem = judge(entry, { status: page.docStatus, finalUrl, styled, fontsOk, base: options.base });
      await hideElements(page, entry.hide);
      const image = await page.screenshot(VIEWPORT.height, MAX_HEIGHT);
      const target = shotPath(options.outDir, entry.name, problem);
      fs.mkdirSync(path.dirname(target), { recursive: true });
      fs.writeFileSync(target, image);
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

module.exports = { assertLocal, loadPages, judge, shotPath, capture };
