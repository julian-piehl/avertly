// @ts-check
import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';
import mermaid from 'astro-mermaid';
import starlightLinksValidator from 'starlight-links-validator';
import starlightSidebarTopics from 'starlight-sidebar-topics';
import { rehypeRepositoryLinks, remarkDropTitle } from './src/plugins/markdown.mjs';

export default defineConfig({
	site: 'https://avertly.rimuru.de',
	// The technical docs are linked in from docs/technical/
	vite: { resolve: { preserveSymlinks: true } },
	markdown: { remarkPlugins: [remarkDropTitle], rehypePlugins: [rehypeRepositoryLinks] },
	integrations: [
		mermaid({ theme: 'neutral', autoTheme: true }),
		starlight({
			title: 'Avertly',
			description: 'Real full-screen alarms for Home Assistant on Android',
			logo: { src: './src/assets/logo.svg' },
			favicon: '/favicon.svg',
			customCss: ['./src/styles/avertly.css'],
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
