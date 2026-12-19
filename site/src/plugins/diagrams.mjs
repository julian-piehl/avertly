// Mermaid diagrams drawn at build time, so pages show them at once and need no script.
import { parseMermaid, renderMermaidSVG } from 'beautiful-mermaid';

// Colors follow the site's theme through its variables, so one SVG serves light and dark
const COLORS = {
	bg: 'var(--sl-color-black)',
	fg: 'var(--sl-color-white)',
	line: 'var(--sl-color-gray-3)',
	accent: 'var(--sl-color-accent)',
	muted: 'var(--sl-color-gray-2)',
	surface: 'var(--sl-color-accent-low)',
	border: 'var(--sl-color-accent)',
	transparent: true,
};

/** Replaces ```mermaid blocks with their SVG. */
export function remarkDiagrams() {
	return (tree, file) => {
		const visit = (node) => {
			node.children?.forEach((child, index) => {
				if (child.type === 'code' && child.lang === 'mermaid') {
					node.children[index] = { type: 'html', value: `<figure class="diagram">${render(child.value, file)}</figure>` };
				} else visit(child);
			});
		};
		visit(tree);
	};
}

function render(code, file) {
	const svg = renderMermaidSVG(code, COLORS)
		// No font from Google: the site's own applies
		.replace(/@import url\([^)]*\);\s*/, '')
		.replace(/text \{ font-family: [^}]*\}/, 'text { font-family: var(--sl-font); }');
	// The renderer drops what it does not understand without an error; a diagram must never lose a part
	const missing = texts(code, file).filter((text) => text && !svg.includes(escape(text)));
	if (missing.length) throw new Error(`${file.path}: diagram lost ${missing.map((text) => `"${text}"`).join(', ')}`);
	return svg;
}

/** The texts a diagram shows, read from its source. */
function texts(code, file) {
	const type = code.trim().split(/\s/)[0];
	// Read from the source, not the renderer's parser: it is the parser that drops parts
	if (type === 'flowchart' || type === 'graph') {
		const label = /\w+\s*(?:\[\[|\[\(|\(\(|\[\/|\[|\(|\{\{|\{|>)\s*"?([^\]\)\}"]+?)"?\s*(?:\]\]|\)\]|\)\)|\/\]|\]|\)|\}\}|\})/g;
		const edge = /\|\s*([^|]+?)\s*\||--\s+([^->|].*?)\s+-->|-\.\s*([^.>-].*?)\s*\.->|==\s+([^=>].*?)\s+==>/g;
		return [...code.matchAll(label)].map((match) => match[1]).concat([...code.matchAll(edge)].map((match) => match.slice(1).find(Boolean)));
	}
	if (type === 'stateDiagram' || type === 'stateDiagram-v2') {
		const graph = parseMermaid(code);
		return [...graph.nodes.values()].map((node) => node.label).concat(graph.edges.map((edge) => edge.label));
	}
	if (type === 'sequenceDiagram') {
		return code.split('\n').flatMap((line) => {
			const participant = line.match(/^\s*(?:participant|actor)\s+(\S+)(?:\s+as\s+(.+))?$/);
			if (participant) return [(participant[2] ?? participant[1]).trim()];
			const text = line.match(/^\s*(?:Note\s+\w+\s+[^:]+|[^:]+?(?:->>|-->>|->|-->|-x|--x|-\)|--\))[^:]+):\s*(.+)$/);
			return text ? [text[1].trim()] : [];
		});
	}
	throw new Error(`${file.path}: no check for "${type}" diagrams yet; add one in diagrams.mjs`);
}

const escape = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
