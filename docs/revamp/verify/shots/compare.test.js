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
