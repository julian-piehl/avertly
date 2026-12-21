import { getCollection } from 'astro:content';
import { OGImageRoute } from 'astro-og-canvas';
import sharp from 'sharp';
import { ogImageKey, summary } from '../../plugins/agents.mjs';

// The preview image of every page when its link is shared, built with the site in the alarm screen's style: the logo
// with the name, title, first sentence. Background and logo come from dev/og_images.py, which also writes the home
// page's image whole (public/og/index.png), so the home page is left out here.
const entries = await getCollection('docs', ({ id }) => id !== '404' && ogImageKey(id) !== 'index');
const pages = Object.fromEntries(
	entries.map((entry) => [
		ogImageKey(entry.id),
		{ title: entry.data.title, description: entry.data.description ?? summary(entry.body ?? '') },
	]),
);

const FONTS = './node_modules/@fontsource-variable';
// The logo with the name, drawn at twice the size; the name decides its width
const LOGO = './src/assets/og/logo.png';
const logo = await sharp(LOGO).metadata();

export const { getStaticPaths, GET } = await OGImageRoute({
	param: 'route',
	pages,
	getImageOptions: (_, page: { title: string; description: string }) => ({
		title: page.title,
		description: page.description,
		logo: { path: LOGO, size: [logo.width / 2, logo.height / 2] },
		bgImage: { path: './src/assets/og/background.png', fit: 'cover' },
		padding: 72,
		fonts: [
			`${FONTS}/schibsted-grotesk/files/schibsted-grotesk-latin-wght-normal.woff2`,
			`${FONTS}/inter/files/inter-latin-standard-normal.woff2`,
		],
		font: {
			title: { families: ['Schibsted Grotesk'], weight: 'Bold', size: 72, lineHeight: 1.1, color: [255, 255, 255] },
			// The red alarm screen's text color
			description: { families: ['Inter'], size: 34, lineHeight: 1.4, color: [251, 220, 215] },
		},
	}),
});
