// @ts-check
import { defineConfig } from 'astro/config';
import { unified } from '@astrojs/markdown-remark';
import starlight from '@astrojs/starlight';
import starlightImageZoom from 'starlight-image-zoom';
import starlightLinksValidator from 'starlight-links-validator';
import starlightSidebarTopics from 'starlight-sidebar-topics';
import { remarkDiagrams } from './src/plugins/diagrams.mjs';
import { remarkPageSlug } from './src/plugins/pages.mjs';
import { rehypeRepositoryLinks, remarkDropTitle, remarkGitHubAlerts, remarkImages } from './src/plugins/markdown.mjs';

export default defineConfig({
	site: 'https://avertly.rimuru.de',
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
		starlight({
			title: 'Avertly',
			description: 'Real full-screen alarms for Home Assistant on Android',
			logo: { src: './src/assets/logo.svg' },
			favicon: '/favicon.svg',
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
						// Collapsed but Getting started; Starlight opens the group of the current page itself
						items: [
							{ slug: 'docs', label: 'Overview' },
							{ label: 'Getting started', items: ['docs/start/installation', 'docs/start/app', 'docs/start/first-alarm'] },
							{ label: 'How Avertly works', collapsed: true, items: ['docs/how-it-works/levels', 'docs/how-it-works/acknowledge-and-end', 'docs/how-it-works/delivery', 'docs/how-it-works/reliability', 'docs/how-it-works/privacy'] },
							{ label: 'Setup in detail', collapsed: true, items: ['docs/setup/alarm-types', 'docs/setup/people-and-devices', 'docs/setup/addresses', 'docs/setup/app'] },
							{ label: 'Make it yours', collapsed: true, items: [
									'docs/customize/icons-and-texts',
									'docs/customize/colors',
									'docs/customize/sounds',
									'docs/customize/per-alarm',
								] },
							{ label: 'Automations', collapsed: true, items: ['docs/automations/trigger-and-end', 'docs/automations/react', 'docs/automations/wait'] },
							{ label: 'Blueprints', collapsed: true, items: [{ slug: 'docs/blueprints', label: 'Overview' }, 'docs/blueprints/escalation'] },
							{ label: 'Reference', collapsed: true, items: ['docs/reference/actions', 'docs/reference/triggers', 'docs/reference/entities', 'docs/reference/repairs'] },
							{ label: 'Help', collapsed: true, items: ['docs/help/troubleshooting', 'docs/help/manufacturers', 'docs/help/faq', 'docs/help/report'] },
						],
					},
					{
						label: 'Technical',
						link: '/technical/',
						icon: 'seti:config',
						// Starlight matches folders by file path from site/ here, as the docs are outside src/content/docs/
						items: [{ autogenerate: { directory: '../docs/technical' } }],
					},
				]),
			],
		}),
	],
});
