// Plain Markdown in docs/technical/ links like on GitHub: `principles.md#tests`, `../../CONTRIBUTING.md`.
// On the site these become page URLs, and files outside the docs links to the repository.
import { dirname, relative, resolve } from 'node:path';
import { realpathSync } from 'node:fs';

const REPOSITORY = 'https://github.com/julian-piehl/avertly/blob/main/';
const ROOT = resolve(import.meta.dirname, '../../..');
const TECHNICAL = resolve(ROOT, 'docs/technical');

/** Drops a leading `# ` heading: Starlight shows the title itself. */
export function remarkDropTitle() {
	return (tree) => {
		const first = tree.children.findIndex((node) => node.type !== 'yaml');
		if (tree.children[first]?.type === 'heading' && tree.children[first].depth === 1) tree.children.splice(first, 1);
	};
}

/** Rewrites relative links of the technical docs. */
export function rehypeRepositoryLinks() {
	return (tree, file) => {
		if (!file.path) return;
		const source = realpathSync(file.path);
		if (!source.startsWith(TECHNICAL)) return;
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
	if (target.startsWith(TECHNICAL) && target.endsWith('.md')) {
		const name = relative(TECHNICAL, target).replace(/\.md$/, '').toLowerCase();
		return `/technical/${name === 'readme' ? '' : `${name}/`}${hash}`;
	}
	return REPOSITORY + relative(ROOT, target) + hash;
}
