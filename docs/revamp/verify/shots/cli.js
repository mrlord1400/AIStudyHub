'use strict';
const path = require('node:path');
const { capture } = require('./capture');
const { compareDirs, parseFraction } = require('./compare');

function parseArgs(args) {
  const positional = [];
  const flags = {};
  for (let i = 0; i < args.length; i++) {
    if (args[i].startsWith('--')) {
      flags[args[i].slice(2)] = args[i + 1];
      i++;
    } else {
      positional.push(args[i]);
    }
  }
  return { positional, flags };
}

async function runCapture(flags) {
  const password = process.env.SHOTS_PASSWORD;
  if (!password) {
    throw new Error('set SHOTS_PASSWORD (source the env.sh that instance.sh up printed)');
  }
  if (!flags.out) {
    throw new Error('--out <dir> is required');
  }
  const report = await capture({
    base: (flags.base || process.env.SHOTS_BASE || 'http://localhost:8089/AIStudyHub').replace(/\/$/, ''),
    pagesFile: flags.pages || path.join(__dirname, 'pages.json'),
    outDir: flags.out,
    only: flags.only ? flags.only.split(',') : null,
    edgePath: process.env.EDGE_PATH || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    credentials: {
      student: { email: process.env.SHOTS_STUDENT_EMAIL || 'user@gmail.com', password },
      admin: { email: process.env.SHOTS_ADMIN_EMAIL || 'admin@gmail.com', password },
    },
  });
  let bad = 0;
  for (const row of report) {
    console.log(`${row.problem ? 'PROBLEM' : 'ok     '} ${row.name} ${row.status} ${row.problem || ''}`);
    if (row.problem) {
      bad++;
    }
  }
  console.log(`${report.length} pages, ${bad} problems`);
  return bad === 0 ? 0 : 1;
}

function runCompare(positional, flags) {
  if (positional.length !== 2) {
    throw new Error('usage: compare <dirA> <dirB> [--diff <dir>] [--tolerance <0-255>] [--max-ratio <fraction 0-1, 0.01 = 1%>]');
  }
  const maxRatio = parseFraction(flags['max-ratio'], 'max-ratio', 0, 1);
  const tolerance = parseFraction(flags.tolerance, 'tolerance', 0, 255);
  const rows = compareDirs(positional[0], positional[1], {
    tolerance,
    diffDir: flags.diff || null,
  });
  let bad = 0;
  for (const row of rows) {
    const failing = row.status !== 'same' && (row.status !== 'changed' || row.ratio > maxRatio);
    console.log(`${failing ? 'FAIL' : 'ok  '} ${row.name} ${row.status} ${(row.ratio * 100).toFixed(3)}%`);
    if (failing) {
      bad++;
    }
  }
  console.log(`${rows.length} pages, ${bad} failing`);
  return bad === 0 ? 0 : 1;
}

async function main() {
  const [command, ...rest] = process.argv.slice(2);
  const { positional, flags } = parseArgs(rest);
  if (command === 'capture') {
    return runCapture(flags);
  }
  if (command === 'compare') {
    return runCompare(positional, flags);
  }
  throw new Error('usage: node cli.js capture --out <dir> | compare <dirA> <dirB>');
}

main().then((code) => process.exit(code), (error) => {
  console.error(error.message);
  process.exit(2);
});
