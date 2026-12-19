import type { APIRoute } from 'astro';
import { getCollection } from 'astro:content';
import { markdownUrl, summary } from '../plugins/agents.mjs';
import { DOCS_SIDEBAR } from '../sidebar.mjs';

type Item = string | { slug: string; label?: string } | { label: string; items: Item[] };

/** llms.txt (llmstxt.org): the docs in the sidebar's sections and order, each page linked as Markdown with its description. */
export const GET: APIRoute = async ({ site }) => {
	const pages = new Map((await getCollection('docs', ({ filePath }) => filePath?.endsWith('.md'))).map((e) => [e.id, e]));
	const line = (id: string) => {
		const page = pages.get(id);
		if (!page) throw new Error(`llms.txt: no page ${id}`);
		const text = page.data.description ?? summary(page.body ?? '');
		return `- [${page.data.title}](${new URL(markdownUrl(id), site)})${text ? `: ${text}` : ''}`;
	};
	const section = (label: string, ids: string[]) => `## ${label}\n\n${ids.map(line).join('\n')}`;
	const sections: string[] = [];
	const loose: string[] = [];
	for (const item of DOCS_SIDEBAR as Item[]) {
		if (typeof item === 'string') loose.push(item);
		else if ('items' in item) sections.push(section(item.label, item.items.map((i) => (typeof i === 'string' ? i : 'slug' in i ? i.slug : ''))));
		else loose.push(item.slug);
	}
	const technical = [...pages.keys()].filter((id) => id === 'technical' || id.startsWith('technical/')).sort();
	const text = [
		'# Avertly',
		'> Avertly shows Home Assistant alarms as real alarms on Android: full screen above the lock screen, through silent mode, until someone answers, and Home Assistant learns who did.',
		'Every page below is Markdown. The user docs explain installing, setting up and using Avertly; the technical docs are for contributors.',
		section('Docs', loose),
		...sections,
		section('Technical', technical),
	].join('\n\n');
	return new Response(`${text}\n`, { headers: { 'Content-Type': 'text/plain; charset=utf-8' } });
};
