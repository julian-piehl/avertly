// The docs as Markdown for AI tools: each page's own file at its URL plus `.md`, and llms.txt listing them.
import { dirname, relative, resolve } from 'node:path';
import { pageId } from './pages.mjs';

const REPOSITORY = 'https://github.com/julian-piehl/avertly/blob/main/';
// Pages are built from site/, as `npm run build` and the dev server run there
const ROOT = resolve(process.cwd(), '..');

/** The URL of a page's Markdown version. */
export const markdownUrl = (id) => `/${id}.md`;

/**
 * A page's Markdown as AI tools read it best: links to other pages point to their Markdown version, files outside
 * the docs to the repository, and screenshots become their alt text; the dark copy of an image is left out.
 */
export function forAgents(body, filePath) {
	const from = dirname(resolve(ROOT, 'site', filePath));
	return body
		.split(/(^```[\s\S]*?^```)/m)
		.map((part, index) => (index % 2 ? part : prose(part, from)))
		.join('');
}

function prose(text, from) {
	return text
		.replace(/^[ \t]*!\[[^\]]*\]\([^)]*#gh-dark-mode-only\)\n/gm, '')
		.replace(/!\[([^\]]*)\]\([^)]*\)/g, (_, alt) => `_${alt}_`)
		.replace(/\]\(([^)\s]+)\)/g, (_, href) => `](${link(href, from)})`);
}

function link(href, from) {
	if (/^[a-z]+:|^#|^\//.test(href)) return href;
	const [path, anchor] = href.split('#');
	const target = resolve(from, path);
	const hash = anchor ? `#${anchor}` : '';
	const id = target.endsWith('.md') ? pageId(relative(ROOT, target)) : undefined;
	return id ? markdownUrl(id) + hash : REPOSITORY + relative(ROOT, target) + hash;
}

/** The key of a page's preview image under /og/, which becomes `/og/<key>.png`; the home page's id is empty. */
export const ogImageKey = (id) => id || 'index';

/** The first sentence of a page after its title, as plain text with UI names in quotes: its description and its line in llms.txt. */
export function summary(body) {
	const paragraph = body
		.split(/\n\s*\n/)
		.map((block) => block.trim())
		.find((block) => block && !/^(#|!\[|\||<|```|>|-|\d+\.)/.test(block));
	if (!paragraph) return '';
	const plain = paragraph.replace(/\[([^\]]*)\]\([^)]*\)/g, '$1').replace(/\*\*([^*]+)\*\*/g, '"$1"').replace(/[*_`]/g, '').replace(/\s+/g, ' ');
	// A question at the start ("Found a bug?") needs the sentence after it; a colon before a list ends the sentence
	const sentence = plain.match(/^.*?\?\s.*?[.!](?=\s|$)|^.*?[.!?](?=\s|$)/)?.[0] ?? plain;
	return sentence.replace(/:$/, '.');
}
