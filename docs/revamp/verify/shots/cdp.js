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
    this.failedAssets = [];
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
      if (message.method === 'Network.loadingFailed' && !params.canceled && ['Stylesheet', 'Font', 'Script'].includes(params.type)) {
        this.failedAssets.push(`${params.type}: ${params.errorText}`);
      }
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
    this.failedAssets = [];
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
