import type { APIRoute, GetStaticPaths } from 'astro';
import { unlisted } from '../sidebar.mjs';
import { getCollection, type CollectionEntry } from 'astro:content';
import { forAgents } from '../plugins/agents.mjs';

/** Every docs page, user and technical, as Markdown at its URL plus `.md`; the home and 404 pages have none. */
export const getStaticPaths = (async () => {
	const pages = await getCollection('docs', ({ id, filePath }) => filePath?.endsWith('.md') && !unlisted(id));
	return pages.map((entry) => ({ params: { slug: entry.id }, props: { entry } }));
}) satisfies GetStaticPaths;

export const GET: APIRoute<{ entry: CollectionEntry<'docs'> }> = ({ props: { entry } }) =>
	new Response(forAgents(entry.body ?? '', entry.filePath!), { headers: { 'Content-Type': 'text/markdown; charset=utf-8' } });
