// The docs in the repository's docs/ are plain Markdown that reads on GitHub: links between files, GitHub's
// alerts. On the site the links become page URLs, files outside the docs link to the repository, and alerts
// become Starlight's asides.
import { dirname, relative, resolve } from 'node:path';
import { existsSync, readFileSync, realpathSync } from 'node:fs';
import { FILES, pageId } from './pages.mjs';

const REPOSITORY = 'https://github.com/julian-piehl/avertly/blob/main/';
const ROOT = resolve(import.meta.dirname, '../../..');
const DOCS = resolve(ROOT, 'docs');

/** Drops a leading `# ` heading: Starlight shows the title itself. */
export function remarkDropTitle() {
	return (tree) => {
		const first = tree.children.findIndex((node) => node.type !== 'yaml');
		if (tree.children[first]?.type === 'heading' && tree.children[first].depth === 1) tree.children.splice(first, 1);
	};
}

// GitHub's alerts: the title GitHub shows and the Starlight aside each becomes
const ALERTS = {
	NOTE: ['Note', 'note'],
	TIP: ['Tip', 'tip'],
	IMPORTANT: ['Important', 'note'],
	WARNING: ['Warning', 'caution'],
	CAUTION: ['Caution', 'danger'],
};
// Starlight's icons for its asides (MIT); it does not export them
const ICONS = {
	"note": "<path d=\"M12 11a1 1 0 0 0-1 1v4a1 1 0 0 0 2 0v-4a1 1 0 0 0-1-1Zm.38-3.92a1 1 0 0 0-.76 0 1 1 0 0 0-.33.21 1.15 1.15 0 0 0-.21.33 1 1 0 0 0 .21 1.09c.097.088.209.16.33.21A1 1 0 0 0 13 8a1.05 1.05 0 0 0-.29-.71 1 1 0 0 0-.33-.21ZM12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20Zm0 18a8 8 0 1 1 0-16.001A8 8 0 0 1 12 20Z\"/>",
	"tip": "<path fill-rule=\"evenodd\" d=\"M1.44 8.855v-.001l3.527-3.516c.34-.344.802-.541 1.285-.548h6.649l.947-.947c3.07-3.07 6.207-3.072 7.62-2.868a1.821 1.821 0 0 1 1.557 1.557c.204 1.413.203 4.55-2.868 7.62l-.946.946v6.649a1.845 1.845 0 0 1-.549 1.286l-3.516 3.528a1.844 1.844 0 0 1-3.11-.944l-.858-4.275-4.52-4.52-2.31-.463-1.964-.394A1.847 1.847 0 0 1 .98 10.693a1.843 1.843 0 0 1 .46-1.838Zm5.379 2.017-3.873-.776L6.32 6.733h4.638l-4.14 4.14Zm8.403-5.655c2.459-2.46 4.856-2.463 5.89-2.33.134 1.035.13 3.432-2.329 5.891l-6.71 6.71-3.561-3.56 6.71-6.711Zm-1.318 15.837-.776-3.873 4.14-4.14v4.639l-3.364 3.374Z\" clip-rule=\"evenodd\"/><path d=\"M9.318 18.345a.972.972 0 0 0-1.86-.561c-.482 1.435-1.687 2.204-2.934 2.619a8.22 8.22 0 0 1-1.23.302c.062-.365.157-.79.303-1.229.415-1.247 1.184-2.452 2.62-2.935a.971.971 0 1 0-.62-1.842c-.12.04-.236.084-.35.13-2.02.828-3.012 2.588-3.493 4.033a10.383 10.383 0 0 0-.51 2.845l-.001.016v.063c0 .536.434.972.97.972H2.24a7.21 7.21 0 0 0 .878-.065c.527-.063 1.248-.19 2.02-.447 1.445-.48 3.205-1.472 4.033-3.494a5.828 5.828 0 0 0 .147-.407Z\"/>",
	"caution": "<path d=\"M12 16a1 1 0 1 0 0 2 1 1 0 0 0 0-2Zm10.67 1.47-8.05-14a3 3 0 0 0-5.24 0l-8 14A3 3 0 0 0 3.94 22h16.12a3 3 0 0 0 2.61-4.53Zm-1.73 2a1 1 0 0 1-.88.51H3.94a1 1 0 0 1-.88-.51 1 1 0 0 1 0-1l8-14a1 1 0 0 1 1.78 0l8.05 14a1 1 0 0 1 .05 1.02v-.02ZM12 8a1 1 0 0 0-1 1v4a1 1 0 0 0 2 0V9a1 1 0 0 0-1-1Z\"/>",
	"danger": "<path d=\"M12 7a1 1 0 0 0-1 1v4a1 1 0 0 0 2 0V8a1 1 0 0 0-1-1Zm0 8a1 1 0 1 0 0 2 1 1 0 0 0 0-2Zm9.71-7.44-5.27-5.27a1.05 1.05 0 0 0-.71-.29H8.27a1.05 1.05 0 0 0-.71.29L2.29 7.56a1.05 1.05 0 0 0-.29.71v7.46c.004.265.107.518.29.71l5.27 5.27c.192.183.445.286.71.29h7.46a1.05 1.05 0 0 0 .71-.29l5.27-5.27a1.05 1.05 0 0 0 .29-.71V8.27a1.05 1.05 0 0 0-.29-.71ZM20 15.31 15.31 20H8.69L4 15.31V8.69L8.69 4h6.62L20 8.69v6.62Z\"/>"
};

/**
 * Turns `> [!NOTE]` and the other GitHub alerts into Starlight's aside, with the markup Starlight makes for
 * `:::note`; built here, as Starlight's own plugins may run before this one.
 */
export function remarkGitHubAlerts() {
	const element = (hName, hProperties, children) => ({ type: 'paragraph', data: { hName, hProperties }, children });
	return (tree) => {
		const visit = (node) =>
			node.children?.forEach((child, index) => {
				const paragraph = child.type === 'blockquote' && child.children[0]?.type === 'paragraph' ? child.children[0] : undefined;
				const first = paragraph?.children[0];
				const match = first?.type === 'text' && first.value.match(/^\[!(\w+)\]\s*/);
				const alert = match && ALERTS[match[1]];
				if (!alert) return visit(child);
				const [title, variant] = alert;
				first.value = first.value.slice(match[0].length);
				if (!first.value) paragraph.children.shift();
				if (paragraph.children[0]?.type === 'break') paragraph.children.shift();
				if (!paragraph.children.length) child.children.shift();
				const icon = `<svg viewBox="0 0 24 24" width="16" height="16" fill="currentColor" class="starlight-aside__icon" aria-hidden="true">${ICONS[variant]}</svg>`;
				node.children[index] = element('aside', { ariaLabel: title, className: ['starlight-aside', `starlight-aside--${variant}`] }, [
					element('p', { className: ['starlight-aside__title'], ariaHidden: 'true' }, [{ type: 'html', value: icon }, { type: 'text', value: title }]),
					element('div', { className: ['starlight-aside__content'] }, child.children),
				]);
			});
		visit(tree);
	};
}

/** Rewrites relative links of the docs and of the single files shown as pages. */
export function rehypeRepositoryLinks() {
	return (tree, file) => {
		if (!file.path) return;
		const source = realpathSync(file.path);
		if (!source.startsWith(DOCS) && !(relative(ROOT, source) in FILES)) return;
		const visit = (node) => {
			if (node.tagName === 'a' && typeof node.properties?.href === 'string') {
				node.properties.href = rewrite(node.properties.href, dirname(source));
			}
			node.children?.forEach(visit);
		};
		visit(tree);
	};
}

function rewrite(href, from) {
	if (/^[a-z]+:|^#|^\//.test(href)) return href;
	const [path, anchor] = href.split('#');
	const target = resolve(from, path);
	const hash = anchor ? `#${anchor}` : '';
	const id = target.endsWith('.md') ? pageId(relative(ROOT, target)) : undefined;
	if (id) return `/${id}/${hash}`;
	return REPOSITORY + relative(ROOT, target) + hash;
}

// GitHub's markers for an image shown only in its light or dark mode, and the class each becomes
const THEME_ONLY = { 'gh-light-mode-only': 'light-only', 'gh-dark-mode-only': 'dark-only' };

/** An image's width and height from its header, for PNG and WebP (lossy, lossless and extended); else null. */
function imageSize(path) {
	const data = readFileSync(path);
	if (path.endsWith('.png')) return [data.readUInt32BE(16), data.readUInt32BE(20)];
	if (!path.endsWith('.webp')) return null;
	switch (data.toString('latin1', 12, 16)) {
		case 'VP8 ':
			return [data.readUInt16LE(26) & 0x3fff, data.readUInt16LE(28) & 0x3fff];
		case 'VP8L': {
			const bits = data.readUInt32LE(21);
			return [(bits & 0x3fff) + 1, ((bits >> 14) & 0x3fff) + 1];
		}
		case 'VP8X':
			return [data.readUIntLE(24, 3) + 1, data.readUIntLE(27, 3) + 1];
		default:
			return null;
	}
}

/** Whether an image is a screenshot of one device screen: taller than 1.5 times its width. */
function portraitScreen(path) {
	const size = existsSync(path) && imageSize(path);
	return !!size && size[1] > 1.5 * size[0];
}

// Screenshots cut out of a larger page, e.g. Home Assistant's, whose background would blend into the site's
const CUTOUTS = '/screenshots/ha/';

/**
 * Turns GitHub's `#gh-light-mode-only` and `#gh-dark-mode-only` on an image into a class the site's theme
 * shows or hides; screenshots of one device screen get the class `portrait`, which frames them like a phone, and
 * cut-out ones the class `cutout`, which outlines them.
 */
export function remarkImages() {
	return (tree, file) => {
		const visit = (node) => {
			if (node.type === 'image') {
				const [url, marker] = node.url.split('#');
				const classes = [];
				if (THEME_ONLY[marker]) {
					node.url = url;
					classes.push(THEME_ONLY[marker]);
				}
				if (file.path && portraitScreen(resolve(dirname(file.path), url))) classes.push('portrait');
				if (url.includes(CUTOUTS)) classes.push('cutout');
				if (classes.length) node.data = { ...node.data, hProperties: { ...node.data?.hProperties, className: classes } };
			}
			node.children?.forEach(visit);
		};
		visit(tree);
	};
}
