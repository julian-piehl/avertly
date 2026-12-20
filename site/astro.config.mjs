// @ts-check
import { defineConfig } from 'astro/config';
import { unified } from '@astrojs/markdown-remark';
import sitemap from '@astrojs/sitemap';
import starlight from '@astrojs/starlight';
import starlightImageZoom from 'starlight-image-zoom';
import starlightLinksValidator from 'starlight-links-validator';
import starlightSidebarTopics from 'starlight-sidebar-topics';
import { DOCS_SIDEBAR, TECHNICAL_SIDEBAR, unlisted } from './src/sidebar.mjs';
import { remarkDiagrams } from './src/plugins/diagrams.mjs';
import { remarkPageSlug } from './src/plugins/pages.mjs';
import { rehypeRepositoryLinks, remarkDropTitle, remarkGitHubAlerts, remarkImages } from './src/plugins/markdown.mjs';

const CONSOLE_CAT = [
	' /\\_/\\',
	'( o.o )  Did the cat walk across the keyboard again?',
	' > ^ <   If not: found a bug? Issues are welcome: https://github.com/julian-piehl/avertly/issues',
].join('\n');

export default defineConfig({
	site: 'https://avertly.rimuru.de',
	// Built files (scripts, styles, images, fonts) in /assets/ instead of /_astro/; public/_headers
	// caches that folder
	build: { assets: 'assets' },
	// The docs are read from the repository's docs/, outside the site
	vite: { server: { fs: { allow: ['..'] } } },
	// Our Markdown plugins; Starlight adds its own to the same processor
	markdown: {
		processor: unified({
			remarkPlugins: [remarkPageSlug, remarkDropTitle, remarkGitHubAlerts, remarkImages, remarkDiagrams],
			rehypePlugins: [rehypeRepositoryLinks],
		}),
	},
	integrations: [
		// Starlight's own sitemap, but without the pages reachable by link only; Starlight then adds none of its own
		sitemap({ filter: (page) => !unlisted(new URL(page).pathname.slice(1)) }),
		starlight({
			title: 'Avertly',
			description: 'Real full-screen alarms for Home Assistant on Android',
			logo: { src: './src/assets/logo.svg' },
			// Preview images, descriptions and Markdown links per page
			routeMiddleware: './src/routeData.ts',
			favicon: '/favicon.svg',
			// For whoever opens the developer tools: F12 or Ctrl+Shift+I, which a cat walking across the keyboard hits too
			head: [
				{
					tag: 'script',
					content: `console.log(${JSON.stringify(CONSOLE_CAT)})`,
				},
			],
			customCss: [
				'@fontsource-variable/inter',
				'@fontsource-variable/jetbrains-mono',
				'@fontsource-variable/schibsted-grotesk',
				'./src/styles/palette.css',
				'./src/styles/avertly.css',
			],
			components: { Hero: './src/components/Hero.astro',
				Footer: './src/components/Footer.astro', SiteTitle: './src/components/SiteTitle.astro',
				PageTitle: './src/components/PageTitle.astro', MarkdownContent: './src/components/MarkdownContent.astro' },
			social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/julian-piehl/avertly' }],
			plugins: [
				// A tap or click shows an image full screen, so small screenshots stay readable
				starlightImageZoom({ showCaptions: false }),
				starlightLinksValidator(),
				starlightSidebarTopics([
					{
						label: 'Docs',
						link: '/docs/',
						icon: 'open-book',
						items: DOCS_SIDEBAR,
					},
					{
						label: 'Technical',
						id: 'technical',
						link: '/technical/',
						icon: 'seti:config',
						items: TECHNICAL_SIDEBAR,
					},
					],
					// Planning pages are in no sidebar, but show the Technical one
					{ topics: { technical: ['/technical/planning', '/technical/planning/**'] } },
				),
			],
		}),
	],
});
