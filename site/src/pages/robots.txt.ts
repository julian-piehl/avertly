import type { APIRoute } from 'astro';

/**
 * robots.txt: every crawler may read every page, and finds them all in the sitemap. Pages that should not be found
 * (planning) say so themselves with `noindex`: a crawler blocked here could not read that, and would still list the
 * page from links pointing to it.
 */
export const GET: APIRoute = ({ site }) =>
	new Response(`User-agent: *\nAllow: /\n\nSitemap: ${new URL('sitemap-index.xml', site).href}\n`, {
		headers: { 'Content-Type': 'text/plain; charset=utf-8' },
	});
