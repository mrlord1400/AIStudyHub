'use strict';
// Static accessibility check over the JSP sources (checklist §10). No dependencies.
// Usage: node docs/remediation/verify/a11y-check.js [webDir] [--rule=name[,name]] [--page=file.jsp[,file.jsp]]
const fs = require('fs');
const path = require('path');

const args = process.argv.slice(2);
const webDir = args.find(a => !a.startsWith('--')) || path.join(__dirname, '..', '..', '..', 'web');
const opt = name => {
    const a = args.find(x => x.startsWith('--' + name + '='));
    return a ? a.slice(name.length + 3).split(',') : null;
};
const onlyRules = opt('rule');
const onlyPages = opt('page');

// Blank out JSP / EL so that their '>' and quotes do not break tag matching. Newlines are kept for line numbers.
const keepLines = s => 'X' + '\n'.repeat((s.match(/\n/g) || []).length);

function stripEl(src) {
    let out = '';
    for (let i = 0; i < src.length; i++) {
        if (src[i] === '$' && src[i + 1] === '{') {
            let depth = 1, j = i + 2;
            for (; j < src.length && depth; j++) {
                if (src[j] === '{') depth++;
                else if (src[j] === '}') depth--;
            }
            if (out.endsWith('\\')) out = out.slice(0, -1);
            out += keepLines(src.slice(i, j));
            i = j - 1;
        } else {
            out += src[i];
        }
    }
    return out;
}

function clean(src) {
    let s = src.replace(/<%--[\s\S]*?--%>/g, keepLines).replace(/<!--[\s\S]*?-->/g, keepLines);
    s = s.replace(/<%[\s\S]*?%>/g, keepLines);
    s = stripEl(s);
    s = s.replace(/<c:out\b[^>]*\/>/g, 'X');
    s = s.replace(/<\/?(c|fmt|fn):[A-Za-z]+(\s+[\w-]+="[^"]*")*\s*\/?>/g, keepLines);
    return s;
}

// Linear scan for start tags (a regex for this backtracks badly): "<name", then up to the first '>' outside quotes.
function* tags(s) {
    const open = /<([a-zA-Z][\w-]*)(?=[\s\/>])/g;
    let m;
    while ((m = open.exec(s))) {
        let i = open.lastIndex, quote = null;
        for (; i < s.length; i++) {
            const c = s[i];
            if (quote) {
                if (c === quote) quote = null;
            } else if (c === '"' || c === "'") {
                quote = c;
            } else if (c === '>' || c === '<') {
                break;
            }
        }
        if (s[i] !== '>') continue;
        yield {index: m.index, end: i + 1, name: m[1].toLowerCase(), raw: s.slice(m.index, i + 1), body: s.slice(open.lastIndex, i)};
        open.lastIndex = i + 1;
    }
}

function attrs(text) {
    const map = {};
    const re = /([^\s"'>\/=]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+)))?/g;
    let m;
    while ((m = re.exec(text))) map[m[1].toLowerCase()] = m[2] !== undefined ? m[2] : m[3] !== undefined ? m[3] : m[4] !== undefined ? m[4] : '';
    return map;
}

// <style> and <script> bodies are not markup, but the templates inside scripts are: keep scripts, drop styles.
function check(file, src) {
    const s = clean(src).replace(/<style\b[\s\S]*?<\/style>/g, keepLines);
    const lineOf = i => s.slice(0, i).split('\n').length;
    const found = [];
    const add = (rule, index, detail) => found.push({file, rule, line: lineOf(index), detail});

    const labelFor = new Set();
    const labelRanges = [];
    let m;
    const labels = /<label\b[^>]*>[\s\S]*?<\/label>/g;
    while ((m = labels.exec(s))) {
        labelRanges.push([m.index, m.index + m[0].length]);
        const f = /\bfor\s*=\s*"([^"]*)"/.exec(m[0]);
        if (f) labelFor.add(f[1]);
    }

    for (const m of tags(s)) {
        const tag = m.name;
        const a = attrs(m.body);
        const named = a['aria-label'] !== undefined || a['aria-labelledby'] !== undefined;

        if (['div', 'li', 'span', 'tr', 'td', 'img', 'p', 'svg', 'section', 'h1', 'h2', 'h3'].includes(tag)
                && (a.onclick !== undefined || a.onmousedown !== undefined) && a['aria-hidden'] !== 'true') {
            add('clickable', m.index, '<' + tag + '> has a click handler');
        }
        if (tag === 'button' || (tag === 'a' && a.href !== undefined)) {
            const end = s.indexOf('</' + tag + '>', m.end);
            const inner = end < 0 ? '' : s.slice(m.end, end);
            const text = inner.replace(/<svg\b[\s\S]*?<\/svg>/g, '').replace(/<[^>]*>/g, '').trim();
            if (!text && !named) add('name', m.index, '<' + tag + '> without a name' + (a.title ? ' (title="' + a.title + '")' : ''));
        }
        if (tag === 'input' || tag === 'select' || tag === 'textarea') {
            const type = (a.type || 'text').toLowerCase();
            const exempt = ['hidden', 'submit', 'button', 'reset'].includes(type) || (type === 'file' && /\bhidden\b/.test(a.class || ''));
            const wrapped = labelRanges.some(r => m.index > r[0] && m.index < r[1]);
            if (!exempt && !named && !wrapped && !(a.id && labelFor.has(a.id))) {
                add('label', m.index, '<' + tag + '> ' + (a.name || a.id || type) + ' has no label');
            }
        }
        if (tag === 'img' && a.alt === undefined) add('alt', m.index, '<img> without alt');
        const cls = a.class || '';
        if (tag === 'a' && /\bnav-link-active\b/.test(cls) && a['aria-current'] === undefined) {
            add('current', m.index, 'current navigation link without aria-current');
        }
        if (/group-hover:(flex|opacity-100)/.test(cls) && !/group-focus-within:(flex|opacity-100)/.test(cls)) {
            add('hover', m.index, '<' + tag + '> is revealed by hover only');
        }
        if (a.id && /(Modal|-modal|Drawer)$/.test(a.id)
                && !(a.role === 'dialog' && a['aria-modal'] === 'true' && named)) {
            add('dialog', m.index, '#' + a.id + ' needs role="dialog" aria-modal="true" and a name');
        }
    }

    if (/<body\b/.test(s)) {
        const mains = (s.match(/<main\b/g) || []).length;
        if (mains !== 1) add('main', s.indexOf('<body'), 'page has ' + mains + ' <main>');
    }
    return found;
}

function files(dir) {
    return fs.readdirSync(dir, {withFileTypes: true}).flatMap(e => {
        const p = path.join(dir, e.name);
        if (e.isDirectory()) return e.name === 'lib' ? [] : files(p);
        return /\.(jsp|jspf|tag)$/.test(e.name) ? [p] : [];
    });
}

const all = files(webDir)
        .filter(f => !onlyPages || onlyPages.includes(path.basename(f)))
        .flatMap(f => check(path.relative(webDir, f).replace(/\\/g, '/'), fs.readFileSync(f, 'utf8')))
        .filter(v => !onlyRules || onlyRules.includes(v.rule));

for (const v of all) console.log('FAIL ' + v.rule + ' ' + v.file + ':' + v.line + ' ' + v.detail);
const by = {};
for (const v of all) by[v.rule] = (by[v.rule] || 0) + 1;
console.log(all.length ? all.length + ' violation(s) ' + JSON.stringify(by) : 'ALL PASS');
process.exit(all.length ? 1 : 0);
