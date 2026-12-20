import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { defineCollection } from 'astro:content';
import { glob } from 'astro/loaders';
import { docsSchema } from '@astrojs/starlight/schema';
import { FILES, pageId, SOURCES } from './plugins/pages.mjs';

/**
 * Astro's glob loader, but a page without a `title` in its frontmatter takes its first `# ` heading: the docs
 * are plain Markdown that also has to read well on GitHub.
 */
function docsLoader(): ReturnType<typeof glob> {
	const loader = glob({ base: '..', pattern: [...SOURCES.map(({ folder, pattern }) => `${folder}/${pattern}`), ...Object.keys(FILES)], generateId: ({ entry }) => pageId(entry)! });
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
	docs: defineCollection({ loader: docsLoader(), schema: docsSchema() }),
};
