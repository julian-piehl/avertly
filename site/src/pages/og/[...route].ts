import { getCollection } from 'astro:content';
import { OGImageRoute } from 'astro-og-canvas';
import { ogImageKey, summary } from '../../plugins/agents.mjs';

// The preview image of every page when its link is shared, built with the site: logo, title, first sentence
const entries = await getCollection('docs', ({ id }) => id !== '404');
const pages = Object.fromEntries(
	entries.map((entry) => [
		ogImageKey(entry.id),
		{ title: entry.data.title, description: entry.data.description ?? summary(entry.body ?? '') },
	]),
);

const FONTS = './node_modules/@fontsource-variable';

export const { getStaticPaths, GET } = await OGImageRoute({
	param: 'route',
	pages,
	getImageOptions: (_, page: { title: string; description: string }) => ({
		title: page.title,
		description: page.description,
		logo: { path: '../custom_components/avertly/brand/icon@2x.png', size: [96] },
		// The site's dark palette (palette.css): surface to its container, the primary color as accent
		bgGradient: [[18, 19, 24], [30, 31, 37]],
		border: { color: [177, 198, 255], width: 12, side: 'inline-start' },
		padding: 72,
		fonts: [
			`${FONTS}/schibsted-grotesk/files/schibsted-grotesk-latin-wght-normal.woff2`,
			`${FONTS}/inter/files/inter-latin-standard-normal.woff2`,
		],
		font: {
			title: { families: ['Schibsted Grotesk'], weight: 'Bold', size: 72, lineHeight: 1.1, color: [226, 226, 233] },
			description: { families: ['Inter'], size: 34, lineHeight: 1.4, color: [197, 198, 208] },
		},
	}),
});
