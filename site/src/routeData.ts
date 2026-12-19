import { defineRouteMiddleware } from '@astrojs/starlight/route-data';
import { markdownUrl, ogImageKey, summary } from './plugins/agents.mjs';

/**
 * Per page: its preview image for shared links, its first sentence as description where the page sets none, and a
 * link to its Markdown version for AI tools.
 */
export const onRequest = defineRouteMiddleware(({ locals, site }) => {
	const route = locals.starlightRoute;
	const { entry, head } = route;
	if (entry.id === '404') return;
	const image = new URL(`/og/${ogImageKey(entry.id)}.png`, site).href;
	head.push(
		{ tag: 'meta', attrs: { property: 'og:image', content: image } },
		{ tag: 'meta', attrs: { property: 'og:image:width', content: '1200' } },
		{ tag: 'meta', attrs: { property: 'og:image:height', content: '630' } },
		{ tag: 'meta', attrs: { name: 'twitter:image', content: image } },
	);
	if (!entry.data.description) {
		const description = summary(entry.body ?? '');
		for (const tag of head) {
			if (tag.attrs?.name === 'description' || tag.attrs?.property === 'og:description') tag.attrs.content = description;
		}
	}
	if (entry.filePath?.endsWith('.md')) {
		head.push({ tag: 'link', attrs: { rel: 'alternate', type: 'text/markdown', href: markdownUrl(entry.id) } });
	}
});
