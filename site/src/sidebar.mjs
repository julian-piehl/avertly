// The Docs sidebar, also the sections and order of llms.txt. Collapsed but Getting started; Starlight opens
// the group of the current page itself.
export const DOCS_SIDEBAR = [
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
];
