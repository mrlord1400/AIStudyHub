'use strict';
const fs = require('node:fs');
const path = require('node:path');
const png = require('./png');

function comparePixels(a, b, tolerance) {
  const total = a.width * a.height;
  if (a.width !== b.width || a.height !== b.height) {
    return { sameSize: false, width: a.width, height: a.height, total, diffPixels: total, ratio: 1, diffImage: null };
  }
  const diffImage = Buffer.alloc(total * 4);
  let diffPixels = 0;
  for (let i = 0; i < total; i++) {
    const o = i * 4;
    const delta = Math.max(
      Math.abs(a.data[o] - b.data[o]),
      Math.abs(a.data[o + 1] - b.data[o + 1]),
      Math.abs(a.data[o + 2] - b.data[o + 2]),
      Math.abs(a.data[o + 3] - b.data[o + 3]),
    );
    if (delta > tolerance) {
      diffPixels++;
      diffImage[o] = 255;
      diffImage[o + 1] = 0;
      diffImage[o + 2] = 0;
      diffImage[o + 3] = 255;
    } else {
      diffImage[o] = 170 + (a.data[o] >> 2);
      diffImage[o + 1] = 170 + (a.data[o + 1] >> 2);
      diffImage[o + 2] = 170 + (a.data[o + 2] >> 2);
      diffImage[o + 3] = 255;
    }
  }
  return { sameSize: true, width: a.width, height: a.height, total, diffPixels, ratio: total === 0 ? 0 : diffPixels / total, diffImage };
}

function listPngs(dir) {
  return fs.readdirSync(dir).filter((f) => f.endsWith('.png')).sort();
}

function compareDirs(dirA, dirB, options) {
  const tolerance = (options && options.tolerance) || 0;
  const diffDir = (options && options.diffDir) || null;
  const namesA = listPngs(dirA);
  const namesB = listPngs(dirB);
  const inB = new Set(namesB);
  const inA = new Set(namesA);
  const rows = [];
  for (const name of namesA) {
    if (!inB.has(name)) {
      rows.push({ name, status: 'missing-in-b', ratio: 1, diffPixels: 0 });
      continue;
    }
    let result;
    try {
      result = comparePixels(
        png.decode(fs.readFileSync(path.join(dirA, name))),
        png.decode(fs.readFileSync(path.join(dirB, name))),
        tolerance,
      );
    } catch (e) {
      rows.push({ name, status: 'unreadable', ratio: 1, diffPixels: 0 });
      continue;
    }
    if (diffDir && result.diffImage && result.diffPixels > 0) {
      fs.mkdirSync(diffDir, { recursive: true });
      fs.writeFileSync(path.join(diffDir, name), png.encode(result.width, result.height, result.diffImage));
    }
    let status = 'same';
    if (!result.sameSize) {
      status = 'size-differs';
    } else if (result.diffPixels > 0) {
      status = 'changed';
    }
    rows.push({ name, status, ratio: result.ratio, diffPixels: result.diffPixels });
  }
  for (const name of namesB) {
    if (!inA.has(name)) {
      rows.push({ name, status: 'missing-in-a', ratio: 1, diffPixels: 0 });
    }
  }
  return rows;
}

function parseFraction(text, name, min, max) {
  if (text === undefined) {
    return 0;
  }
  const value = Number(text);
  if (text === '' || !Number.isFinite(value) || value < min || value > max) {
    throw new Error(`--${name} must be a number from ${min} to ${max}, got "${text}"`);
  }
  return value;
}

module.exports = { comparePixels, compareDirs, parseFraction };
