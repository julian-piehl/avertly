import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { defineCollection } from 'astro:content';
import { docsLoader } from '@astrojs/starlight/loaders';
import { docsSchema } from '@astrojs/starlight/schema';

/**
 * Starlight's loader, but a page without a `title` in its frontmatter takes its first `# ` heading:
 * the technical docs are plain Markdown that also has to read well on GitHub.
 */
function withHeadingTitles(loader: ReturnType<typeof docsLoader>): ReturnType<typeof docsLoader> {
	return {
		...loader,
		load: (context) =>
			loader.load({
				...context,
				parseData: async (entry) => {
					if (!entry.data.title && entry.filePath) {
						const heading = readFileSync(resolve(entry.filePath), 'utf8').match(/^# (.+)$/m);
						if (heading) entry = { ...entry, data: { ...entry.data, title: heading[1] } };
					}
					return context.parseData(entry);
				},
			}),
	};
}

export const collections = {
	docs: defineCollection({ loader: withHeadingTitles(
			// README.md is a folder's start page, as on GitHub
			docsLoader({ generateId: ({ entry }) => entry.replace(/\.mdx?$/, '').toLowerCase().replace(/\/readme$/, '') }),
		), schema: docsSchema() }),
};
