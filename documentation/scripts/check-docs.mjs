import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

// Ngôn ngữ của bộ tài liệu và file navigation tương ứng trong _data/.
// Tiếng Việt dùng URL gốc, tiếng Anh dùng URL /en/.
const LANGUAGES = { vi: 'navigation.yml', en: 'navigation_en.yml' };

function files(directory) {
    if (!fs.existsSync(directory)) return [];
    return fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
        const location = path.join(directory, entry.name);
        return entry.isDirectory() ? files(location) : [location];
    });
}

function field(text, name) {
    const frontmatter = text.match(/^---\r?\n([\s\S]*?)\r?\n---(?:\r?\n|$)/)?.[1];
    return frontmatter?.match(new RegExp(`^${name}:\\s*(.+)$`, 'm'))?.[1].trim().replace(/^["']|["']$/g, '');
}

export function checkDocs(repository) {
    const problems = [];
    const documentation = path.join(repository, 'documentation');
    const pages = [path.join(documentation, 'index.md'), ...files(path.join(documentation, 'docs')).filter((file) => file.endsWith('.md'))];
    const routes = new Map();
    const languageOf = new Map();
    const content = new Map();
    const translations = new Map();
    for (const file of pages) {
        if (!fs.existsSync(file)) {
            problems.push(`Missing page: ${file}`);
            continue;
        }
        const text = fs.readFileSync(file, 'utf8');
        content.set(file, text);
        const route = field(text, 'permalink');
        const lang = field(text, 'lang');
        const ref = field(text, 'ref');
        if (!route || !route.startsWith('/') || (!route.endsWith('/') && !route.endsWith('.html'))) problems.push(`Invalid permalink: ${file}`);
        else if (routes.has(route)) problems.push(`Duplicate permalink: ${route}`);
        else routes.set(route, file);
        if (!field(text, 'title') || field(text, 'layout') !== 'default') problems.push(`Missing title/default layout: ${file}`);
        if ((text.match(/^```/gm) || []).length % 2 !== 0) problems.push(`Unclosed code fence: ${file}`);
        if (!(lang in LANGUAGES) || !ref) {
            problems.push(`Missing lang/ref: ${file}`);
            continue;
        }
        if (route && (lang === 'en') !== route.startsWith('/en/')) problems.push(`Permalink does not match lang ${lang}: ${route}`);
        if (route) languageOf.set(route, lang);
        const pair = translations.get(ref) ?? {};
        if (pair[lang]) problems.push(`Duplicate ref ${ref} for ${lang}`);
        pair[lang] = file;
        translations.set(ref, pair);
    }
    for (const [ref, pair] of translations) {
        for (const lang of Object.keys(LANGUAGES)) if (!pair[lang]) problems.push(`Missing translation: ${ref} (${lang})`);
    }

    let sidebars = 0;
    const linked = new Set();
    for (const [lang, navigationName] of Object.entries(LANGUAGES)) {
        const navigationFile = path.join(documentation, '_data', navigationName);
        const navigation = fs.existsSync(navigationFile) ? fs.readFileSync(navigationFile, 'utf8') : '';
        const names = [...navigation.matchAll(/^\s*- sidebar:\s*(\w+)\s*$/gm)].map((match) => match[1]);
        if (!names.length) problems.push(`No audience sidebars configured for ${lang}`);
        for (const sidebar of names) {
            const file = path.join(documentation, '_data', `${sidebar}.yml`);
            if (!fs.existsSync(file)) {
                problems.push(`Missing sidebar: ${sidebar}`);
                continue;
            }
            sidebars++;
            for (const match of fs.readFileSync(file, 'utf8').matchAll(/^\s*url:\s*(\S+)\s*$/gm)) {
                if (!routes.has(match[1])) problems.push(`Sidebar points to missing page: ${match[1]}`);
                else if (languageOf.has(match[1]) && languageOf.get(match[1]) !== lang) problems.push(`Sidebar language mismatch: ${match[1]} in ${sidebar}`);
                if (linked.has(match[1])) problems.push(`Duplicate sidebar entry: ${match[1]}`);
                linked.add(match[1]);
            }
        }
    }
    for (const route of routes.keys()) if (!linked.has(route)) problems.push(`Page missing from sidebar: ${route}`);

    let links = 0;
    for (const [file, raw] of content) {
        const lang = field(raw, 'lang');
        // Liên kết trong khối code là ví dụ minh hoạ, không phải điều hướng thật.
        const text = raw.replace(/^```[\s\S]*?^```/gm, '');
        for (const match of text.matchAll(/\]\(\{\{ '([^']+)' \| relative_url \}\}(?:#[^)]*)?\)/g)) {
            links++;
            // Ảnh và file tĩnh khác: Jekyll giữ nguyên đường dẫn nguồn, nên kiểm file có tồn tại.
            const isAsset = !match[1].endsWith('/') && !match[1].endsWith('.html');
            if (isAsset) {
                if (!fs.existsSync(path.join(documentation, match[1]))) problems.push(`Missing linked file ${match[1]} in ${file}`);
                continue;
            }
            if (!routes.has(match[1])) problems.push(`Missing linked page ${match[1]} in ${file}`);
            else if (lang && languageOf.get(match[1]) !== lang) problems.push(`Cross-language link ${match[1]} in ${file}`);
        }
        for (const match of text.matchAll(/\]\((?!https?:|mailto:|#|\{\{)([^)]+)\)/g)) {
            if (!fs.existsSync(path.resolve(path.dirname(file), match[1].split('#')[0]))) problems.push(`Missing relative link ${match[1]} in ${file}`);
            links++;
        }
    }
    for (const name of ['README.md', 'README.en.md']) {
        const readme = path.join(repository, name);
        if (fs.existsSync(readme)) for (const match of fs.readFileSync(readme, 'utf8').matchAll(/\]\((?!https?:|mailto:|#)([^)]+)\)/g)) {
            if (!fs.existsSync(path.resolve(repository, match[1].split('#')[0]))) problems.push(`Missing ${name} link: ${match[1]}`);
            links++;
        }
    }

    const redirectRoutes = new Set();
    for (const file of files(path.join(documentation, 'redirects')).filter((file) => file.endsWith('.html'))) {
        const text = fs.readFileSync(file, 'utf8');
        const oldRoute = field(text, 'permalink');
        const target = field(text, 'redirect_target');
        if (!oldRoute || routes.has(oldRoute) || redirectRoutes.has(oldRoute)) problems.push(`Invalid/duplicate redirect: ${file}`);
        if (!routes.has(target)) problems.push(`Missing redirect target: ${target}`);
        redirectRoutes.add(oldRoute);
    }
    return { problems, pages: pages.length, translations: translations.size, sidebars, links, redirects: redirectRoutes.size };
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
    const result = checkDocs(process.argv[2] || fileURLToPath(new URL('../../', import.meta.url)));
    for (const problem of result.problems) process.stderr.write(`${problem}\n`);
    process.stdout.write(`${JSON.stringify(result, null, 2)}\n`);
    process.exitCode = result.problems.length ? 1 : 0;
}
