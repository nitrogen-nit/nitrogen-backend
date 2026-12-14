---
layout: default
permalink: /en/developer/guidelines/documentation.html
title: "Writing documentation"
last_reviewed: 2026-12-09
lang: en
ref: developer/guidelines/documentation
---

# Writing documentation

This page applies to every page under `documentation/`. The organization follows the Artemis documentation (split by audience, one sidebar per audience), but Nitrogen keeps Jekyll and Markdown instead of Docusaurus and MDX, and publishes two languages. Each rule states its reason, so that anyone changing it knows what they are trading off.

## Two languages

The documentation has a Vietnamese and an English version with the same structure:

| | Vietnamese | English |
|---|---|---|
| Folder | `docs/vi/` (home page: `documentation/index.md`) | `docs/en/` (home page: `docs/en/index.md`) |
| URL | Root, for example `/developer/setup.html` | `/en/` prefix, for example `/en/developer/setup.html` |
| Navigation | `_data/navigation.yml`, `sidebar_*.yml` | `_data/navigation_en.yml`, `sidebar_*_en.yml` |

The two versions of a page are paired by the same `ref` key in their frontmatter. The layout uses `ref` to show the language switch and the `hreflang` tags.

- Every page must exist in both languages. The checker fails on a missing translation, because a page in only one language loses its language switch and readers of the other language never learn it exists.
- When you change the content of one version, change the other in the same PR. Both versions must say the same thing; the wording may differ so that each reads naturally.
- Class, table, endpoint, command, configuration key and enum names stay in English in both versions.
- A page uses one language for its prose.

## Where a page belongs

| Folder (inside `docs/vi/` and `docs/en/`) | Audience | Content |
|---|---|---|
| `about/` | Everyone | What the product is and where it stands |
| `developer/` | People writing code | Setup, process, architecture, services, conventions, ADRs, testing |
| `admin/` | People operating the system | Configuration, secrets, monitoring, troubleshooting |

Write for the audience of the folder. When two audiences need to know about the same feature, write two pages and link them, rather than one page that mixes both. Create folders for students or teachers only when there are real guides for them; do not create empty pages to mirror the Artemis structure.

Inside `developer/`, each kind of content has its place:

| Kind | Location | Examples |
|---|---|---|
| How to do one task | `developer/` root | Setup, development process |
| Explaining structure | `architecture/` | System design, messaging |
| Reference for one service or module | `services/` | identity (learner), practice (delivery) |
| Rules to follow | `guidelines/` | Coding conventions, review checklist |
| Decisions and their reasons | `decisions/` | ADRs |

Do not commit draft design documents, plans or working notes. Those belong in the Jira task or the PR description; whatever has lasting value becomes a page for a named audience.

## Frontmatter and title

Every page has `layout: default`, `title`, `permalink`, `lang` (`vi` or `en`) and `ref`. `ref` is the Vietnamese permalink without the leading `/` and the `.html` suffix, for example `developer/setup`; the home page uses `home`.

The current Jekyll layout does not generate a title, so the content starts with exactly one H1 equal to `title`. This differs from Artemis, where Docusaurus renders the H1 from `title`.

Update `last_reviewed` only after checking the content against the code of the current branch. Fixing typos is not a review.

A page shows up on the website only when it is in the sidebar of its language. Add it to the sidebars of both languages and link it from related pages in the same change.

## Headings and anchors

A heading's anchor is generated from its text, and the table of contents on the right is built from H2 and H3 headings.

- **Do not number headings.** `### 2A. Run with Docker` creates an anchor containing the number. When a section is inserted, old links stay syntactically valid but point to the wrong place, and no tool notices. Let the heading say what the section is about and let the page order speak for itself. Sequential steps go in an ordered list.
- **Do not skip levels.** H2 follows H1; an H4 directly under an H2 breaks the table of contents.
- **Keep headings unique within a page**, because duplicates become `#name` and `#name-1`, which readers cannot tell apart.

## Current state and design

Readers must be able to tell what runs today from what is only designed. This is the most expensive documentation mistake: a flow without an endpoint described as finished sends integrators searching for something that does not exist.

- Pages under `developer/` describe the behavior of the code on the main branch, stated as fact: no Jira task keys and no progress narrative ("not done yet", "added in NIT-xxx"). Progress belongs in Jira; plans and designs without code belong in tasks or ADRs.
- Do not describe a feature without code as if it existed; when it must be mentioned, state what the code does today (for example "no API moves an attempt to another state").
- Domain terms without code in the glossary are marked *(planned)* (Vietnamese: *(dự kiến)*).
- Security limitations go in a `> **Security limitation:** ...` block right next to the affected API, not at the bottom of the page.
- When quoting figures (ports, database names, table counts), take them from the code and say where, for example "from each service's `application.yml`".

## Naming things

- Use backticks for anything that is code: paths, class, method, table and column names, configuration keys, commands, enum values.
- Use bold for labels on a user interface, spelled exactly as shown, for example **Start sprint** in Jira.
- Use the terms from the [glossary]({{ '/en/developer/glossary.html' | relative_url }}). Add a new term to both versions before using it on several pages.

## Diagrams and images

Sequence diagrams are written in Mermaid inside a ` ```mermaid ` block; `assets/site.js` renders them for the current theme. Architecture diagrams (components, deployment, data) are SVG files generated by `documentation/scripts/architecture-diagrams.py`: change the script and run it again, never edit the SVG by hand. Both are text and can be reviewed in a diff. Translate the labels inside a diagram into the page's language.

Architecture diagram conventions: square-cornered rectangles; connectors made only of horizontal and vertical segments, with no curves, no detours around other boxes and no loops; dashed lines for loose dependencies (JWKS, UUID references); UML stereotypes in `«»`; every figure has an italic caption right below it.

Images for a page go in an `assets/` folder next to it; website assets live in `documentation/assets/`. Screenshots must come from the real application with realistic data, never recreated or AI-generated images. Add an image only when it helps the reader get something done.

## Links

Internal links use the permalink through Liquid to keep the GitHub Pages `baseurl`, and point only to pages in the same language (English pages use the `/en/` prefix):

{% raw %}
```markdown
[Setup local]({{ '/developer/setup.html' | relative_url }})
[Local setup]({{ '/en/developer/setup.html' | relative_url }})
```
{% endraw %}

Refer to code by its path in backticks, for example `services/delivery/src/main/resources/db/migration/`, rather than a GitHub link to a branch: branch links break when files move, while a repository path can always be found in the IDE.

## Moving and renaming pages

When a permalink changes:

1. Add a file to `documentation/redirects/` with the old `permalink` and the new `redirect_target`, following the existing files, for both languages.
2. Update the sidebars, the links to the page and the root README if it points there.
3. Keep `ref` unchanged if it is still the same page.
4. Run the checks below.

## Maintenance and checks

Documentation changes in the same PR as the code whenever an endpoint, event, configuration, command or operating procedure changes. Reviewers reject behavior changes that do not update the related documentation in both languages.

Before merging, run from the repository root:

```bash
node --test documentation/scripts/check-docs.test.mjs
node documentation/scripts/check-docs.mjs
```

The checker verifies frontmatter, duplicate permalinks, `lang`/`ref`, missing translations, pages missing from sidebars, sidebars or links pointing to the other language, internal links and redirects. The Jekyll build is described in `documentation/README.md`; the **Documentation** workflow runs both on PRs.
