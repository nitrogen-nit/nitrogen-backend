import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { checkDocs } from './check-docs.mjs';

function page(title, permalink, lang, ref, body = '') {
    return `---\nlayout: default\ntitle: ${title}\npermalink: ${permalink}\nlang: ${lang}\nref: ${ref}\n---\n# ${title}\n${body}`;
}

function fixture(t) {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'nitrogen-docs-test-'));
    t.after(() => fs.rmSync(root, { recursive: true, force: true }));
    function write(file, value) {
        const location = path.join(root, file);
        fs.mkdirSync(path.dirname(location), { recursive: true });
        fs.writeFileSync(location, value);
    }
    write('documentation/index.md', page('Trang chủ', '/', 'vi', 'home'));
    write('documentation/docs/en/index.md', page('Home', '/en/', 'en', 'home'));
    write('documentation/_data/navigation.yml', '- sidebar: sidebar_about\n');
    write('documentation/_data/navigation_en.yml', '- sidebar: sidebar_about_en\n');
    write('documentation/_data/sidebar_about.yml', '- title: Giới thiệu\n  items:\n    - title: Trang chủ\n      url: /\n');
    write('documentation/_data/sidebar_about_en.yml', '- title: About\n  items:\n    - title: Home\n      url: /en/\n');
    return { root, write };
}

test('accepts complete sidebars in both languages', (t) => {
    const { root } = fixture(t);
    assert.deepEqual(checkDocs(root).problems, []);
});

test('rejects dangling navigation and markdown links', (t) => {
    const { root, write } = fixture(t);
    write('documentation/_data/sidebar_about.yml', '- title: Missing\n  url: /missing.html\n');
    write('README.md', '[Missing](documentation/docs/gone.md)\n');
    const errors = checkDocs(root).problems.join('\n');
    assert.match(errors, /Sidebar points to missing page/);
    assert.match(errors, /Page missing from sidebar/);
    assert.match(errors, /Missing README.md link/);
});

test('rejects linked pages that no longer exist', (t) => {
    const { root } = fixture(t);
    fs.appendFileSync(path.join(root, 'documentation/index.md'), "[Gone]({{ '/gone.html' | relative_url }})\n");
    assert.match(checkDocs(root).problems.join('\n'), /Missing linked page/);
});

test('detects permalink collisions', (t) => {
    const { root, write } = fixture(t);
    write('documentation/docs/vi/about/duplicate.md', page('Trùng', '/', 'vi', 'duplicate'));
    assert.match(checkDocs(root).problems.join('\n'), /Duplicate permalink/);
});

test('requires redirect destinations to be maintained pages', (t) => {
    const { root, write } = fixture(t);
    write('documentation/redirects/old.html', '---\npermalink: /old.html\nredirect_target: /\n---\n');
    assert.deepEqual(checkDocs(root).problems, []);
    write('documentation/redirects/old.html', '---\npermalink: /old.html\nredirect_target: /gone.html\n---\n');
    assert.match(checkDocs(root).problems.join('\n'), /Missing redirect target/);
});

test('rejects missing sidebars and malformed pages', (t) => {
    const { root, write } = fixture(t);
    write('documentation/_data/navigation.yml', '- sidebar: missing\n');
    write('documentation/docs/vi/about/broken.md', '---\ntitle: Broken\n---\n```text\n');
    const errors = checkDocs(root).problems.join('\n');
    assert.match(errors, /Missing sidebar/);
    assert.match(errors, /Invalid permalink/);
    assert.match(errors, /Missing title\/default layout/);
    assert.match(errors, /Unclosed code fence/);
    assert.match(errors, /Missing lang\/ref/);
});

test('requires every page to have a translation', (t) => {
    const { root, write } = fixture(t);
    write('documentation/docs/vi/about/only-vi.md', page('Chỉ tiếng Việt', '/about/only-vi.html', 'vi', 'about/only-vi'));
    write('documentation/_data/sidebar_about.yml', '- title: Giới thiệu\n  items:\n    - title: Trang chủ\n      url: /\n    - title: Chỉ tiếng Việt\n      url: /about/only-vi.html\n');
    assert.match(checkDocs(root).problems.join('\n'), /Missing translation: about\/only-vi \(en\)/);
});

test('keeps languages apart in permalinks, sidebars and links', (t) => {
    const { root, write } = fixture(t);
    write('documentation/docs/en/about/wrong.md', page('Wrong', '/about/wrong.html', 'en', 'about/wrong'));
    write('documentation/_data/sidebar_about_en.yml', '- title: About\n  items:\n    - title: Home\n      url: /en/\n    - title: Vietnamese home\n      url: /\n');
    fs.appendFileSync(path.join(root, 'documentation/docs/en/index.md'), "[Vi]({{ '/' | relative_url }})\n");
    const errors = checkDocs(root).problems.join('\n');
    assert.match(errors, /Permalink does not match lang en/);
    assert.match(errors, /Sidebar language mismatch/);
    assert.match(errors, /Cross-language link/);
});

test('ignores links inside code blocks', (t) => {
    const { root } = fixture(t);
    fs.appendFileSync(path.join(root, 'documentation/docs/en/index.md'), "```markdown\n[Vi]({{ '/' | relative_url }})\n[Gone]({{ '/gone.html' | relative_url }})\n```\n");
    assert.deepEqual(checkDocs(root).problems, []);
});

test('accepts links to existing static files and reports missing ones', (t) => {
    const { root, write } = fixture(t);
    write('documentation/docs/vi/assets/diagram.svg', '<svg xmlns="http://www.w3.org/2000/svg"/>');
    fs.appendFileSync(path.join(root, 'documentation/index.md'), "![Sơ đồ]({{ '/docs/vi/assets/diagram.svg' | relative_url }})\n");
    assert.deepEqual(checkDocs(root).problems, []);
    fs.appendFileSync(path.join(root, 'documentation/index.md'), "![Thiếu]({{ '/docs/vi/assets/missing.svg' | relative_url }})\n");
    assert.match(checkDocs(root).problems.join('\n'), /Missing linked file \/docs\/vi\/assets\/missing\.svg/);
});
