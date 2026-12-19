/**
 * Search weight of a page's title and content: the technical docs are for contributors, so for most readers they
 * should rank below the user docs (Pagefind's default weight is 1).
 */
export function searchWeight(id: string): string | undefined {
	return id.startsWith('technical/') || id === 'technical' ? '0.2' : undefined;
}
