// @ts-check
import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';
import starlightLinksValidator from 'starlight-links-validator';
import starlightSidebarTopics from 'starlight-sidebar-topics';
import { remarkDiagrams } from './src/plugins/diagrams.mjs';
import { rehypeRepositoryLinks, remarkDropTitle } from './src/plugins/markdown.mjs';

export default defineConfig({
	site: 'https://avertly.rimuru.de',
	// The technical docs are linked in from docs/technical/
	vite: { resolve: { preserveSymlinks: true } },
	markdown: { remarkPlugins: [remarkDropTitle, remarkDiagrams], rehypePlugins: [rehypeRepositoryLinks] },
	integrations: [
		starlight({
			title: 'Avertly',
			description: 'Real full-screen alarms for Home Assistant on Android',
			logo: { src: './src/assets/logo.svg' },
			favicon: '/favicon.svg',
			customCss: ['./src/styles/palette.css', './src/styles/avertly.css'],
			components: { SiteTitle: './src/components/SiteTitle.astro' },
			social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/julian-piehl/avertly' }],
			plugins: [
				starlightLinksValidator(),
				starlightSidebarTopics([
					{
						label: 'Docs',
						link: '/docs/start/installation/',
						icon: 'open-book',
						items: [
							{ label: 'Getting started', items: ['docs/start/installation'] },
							{ label: 'How Avertly works', items: ['docs/how-it-works/reliability'] },
							{ label: 'Make it yours', items: ['docs/customize/per-alarm'] },
						],
					},
					{
						label: 'Technical',
						link: '/technical/',
						icon: 'seti:config',
						items: [{ autogenerate: { directory: 'technical' } }],
					},
				]),
			],
		}),
	],
});
