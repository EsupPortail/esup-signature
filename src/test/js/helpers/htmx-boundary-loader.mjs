// Node has no browser resource URLs or browser document. HTMX integration is covered by
// HtmxFragmentsBrowserIT; these unit tests must fail if they invoke that boundary.
export async function resolve(specifier, context, nextResolve) {
    const resolved = await nextResolve(specifier, context);
    const url = new URL(resolved.url);
    if (url.protocol === 'file:' && url.pathname.endsWith('/modules/utils/Htmx.js')) {
        return {url: 'data:text/javascript,' + encodeURIComponent(`
            export const htmx = new Proxy({}, {get(target, property) {
                throw new Error('Unexpected HTMX call in a Node unit test: ' + String(property));
            }});
        `), shortCircuit: true};
    }
    // A browser uses the same version for every import. Preserve class identity
    // when a test imports the source without the build-time version placeholder.
    if (url.protocol === 'file:' && url.searchParams.get('version') === '@resource.version@') {
        url.searchParams.delete('version');
        return {...resolved, url: url.href};
    }
    return resolved;
}
