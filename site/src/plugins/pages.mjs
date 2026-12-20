// Where each page comes from and the URL it gets. The docs live in the repository's docs/, readable on GitHub;
// the site only shows them.
import { relative, resolve } from 'node:path';

const ROOT = resolve(import.meta.dirname, '../../..');

/** Paths from the repository root, and the start of the page ids (= URLs) of what is in them. */
export const SOURCES = [
	{ folder: 'site/src/content/home', pattern: '**/*.mdx', id: '' },
	{ folder: 'docs/user', pattern: '**/*.md', id: 'docs/' },
	{ folder: 'docs/technical', pattern: '**/*.md', id: 'technical/' },
];

/** Single files outside docs/ that are pages too: CONTRIBUTING.md stays where GitHub looks for it. */
export const FILES = { 'CONTRIBUTING.md': 'technical/contributing' };

/** The page id of a file, from the repository root; README.md is a folder's start page, as on GitHub. */
export function pageId(path) {
	if (path in FILES) return FILES[path];
	const source = SOURCES.find(({ folder }) => path.startsWith(folder + '/'));
	if (!source) return undefined;
	const name = path.slice(source.folder.length + 1).replace(/\.mdx?$/, '').toLowerCase();
	return (source.id + name).replace(/\/readme$/, '');
}

/**
 * Tells the links validator each page's URL: it reckons them from paths below src/content/docs/, where the
 * docs are not. The home page needs none, no Markdown links to it.
 */
export function remarkPageSlug() {
	return (_, file) => {
		const id = file.path && pageId(relative(ROOT, file.path));
		if (!id || id === 'index') return;
		file.data.astro ??= {};
		file.data.astro.frontmatter = { ...file.data.astro.frontmatter, slug: id };
	};
}
