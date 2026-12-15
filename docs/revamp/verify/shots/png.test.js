'use strict';
const test = require('node:test');
const assert = require('node:assert');
const zlib = require('node:zlib');
const png = require('./png');

function handmade(width, height, colorType, raw) {
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8;
  header[9] = colorType;
  return Buffer.concat([
    png.SIGNATURE,
    png.chunk('IHDR', header),
    png.chunk('IDAT', zlib.deflateSync(raw)),
    png.chunk('IEND', Buffer.alloc(0)),
  ]);
}

test('encode then decode returns the same pixels', () => {
  const rgba = Buffer.from([10, 20, 30, 255, 40, 50, 60, 255, 70, 80, 90, 128, 1, 2, 3, 0, 4, 5, 6, 7, 8, 9, 10, 11]);
  const decoded = png.decode(png.encode(3, 2, rgba));
  assert.strictEqual(decoded.width, 3);
  assert.strictEqual(decoded.height, 2);
  assert.deepStrictEqual([...decoded.data], [...rgba]);
});

test('decodes Sub and Up filtered rows', () => {
  const raw = Buffer.from([
    1, 10, 20, 30, 255, 5, 5, 5, 0,
    2, 1, 1, 1, 0, 1, 1, 1, 0,
  ]);
  const decoded = png.decode(handmade(2, 2, 6, raw));
  assert.deepStrictEqual([...decoded.data], [
    10, 20, 30, 255, 15, 25, 35, 255,
    11, 21, 31, 255, 16, 26, 36, 255,
  ]);
});

test('decodes Average and Paeth filtered rows', () => {
  const raw = Buffer.from([
    0, 100, 100, 100, 255, 50, 50, 50, 255,
    3, 10, 10, 10, 0, 0, 0, 0, 0,
    4, 1, 1, 1, 0, 2, 2, 2, 0,
  ]);
  const decoded = png.decode(handmade(2, 3, 6, raw));
  const row = (y) => [...decoded.data.subarray(y * 8, y * 8 + 8)];
  assert.deepStrictEqual(row(0), [100, 100, 100, 255, 50, 50, 50, 255]);
  assert.deepStrictEqual(row(1), [60, 60, 60, 127, 55, 55, 55, 191]);
  assert.deepStrictEqual(row(2), [61, 61, 61, 127, 57, 57, 57, 191]);
});

test('decodes RGB without alpha as opaque', () => {
  const raw = Buffer.from([0, 1, 2, 3, 4, 5, 6]);
  const decoded = png.decode(handmade(2, 1, 2, raw));
  assert.deepStrictEqual([...decoded.data], [1, 2, 3, 255, 4, 5, 6, 255]);
});

test('rejects data that is not a PNG', () => {
  assert.throws(() => png.decode(Buffer.from('not a png at all')), /not a PNG/);
});
