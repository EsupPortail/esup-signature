policy => {
    // Fingerprints are change detectors, not security hashes. Hash incrementally so
    // neither the browser nor the Java bridge holds repeated DOM/style snapshots.
    const accumulator = () => {
        let left = 2166136261;
        let right = 5381;
        return {
            add(value) {
                const text = JSON.stringify(value);
                for (let index = 0; index < text.length; index++) {
                    const code = text.charCodeAt(index);
                    left = Math.imul(left ^ code, 16777619);
                    right = Math.imul(right, 33) ^ code;
                }
                left = Math.imul(left ^ 0, 16777619);
            },
            value() { return (left >>> 0).toString(16).padStart(8, '0') + (right >>> 0).toString(16).padStart(8, '0'); }
        };
    };
    // A profile describes evidence for a criterion, not a complete DOM snapshot.
    // In particular classes, arbitrary IDs, input values and geometry do not name a link.
    const profiles = {
        '1': {selector: 'img, svg, canvas, area, object, embed, input[type="image"], [role="img"]', attributes: ['alt', 'role', 'aria-label', 'title', 'src', 'type'], text: true},
        '2': {selector: 'iframe, frame', attributes: ['title', 'src', 'aria-label']},
        '3': {selector: 'body', attributes: ['role', 'aria-label', 'alt'], text: true, styles: ['color', 'background-color', 'background-image', 'font-size', 'font-weight', 'opacity', 'border-color', 'fill', 'stroke'], descendants: true},
        '4': {selector: 'audio, video, track, object, embed, [role="application"]', attributes: ['src', 'kind', 'srclang', 'label', 'controls', 'autoplay', 'muted', 'loop', 'aria-label'], text: true},
        '5': {selector: 'table, [role="table"], [role="grid"], [role="treegrid"]', attributes: ['role', 'scope', 'headers', 'colspan', 'rowspan', 'aria-label', 'summary'], text: true, descendants: true},
        '6': {selector: 'a[href], area[href], [role~="link"]', attributes: ['href', 'alt', 'title', 'aria-label', 'role'], text: true, descendants: true},
        '7': {selector: 'button, input:not([type="hidden"]), select, textarea, [role], [tabindex], script[src]', attributes: ['role', 'type', 'tabindex', 'aria-label', 'aria-haspopup', 'aria-expanded', 'aria-checked', 'aria-selected', 'aria-disabled', 'disabled', 'src'], text: true, descendants: true},
        '8': {selector: 'html, [lang], [dir], [role]', attributes: ['lang', 'dir', 'role']},
        '9': {selector: 'h1, h2, h3, h4, h5, h6, [role="heading"], ul, ol, dl, blockquote, q', attributes: ['role', 'aria-level', 'cite'], text: true, descendants: true},
        '10': {selector: 'body', attributes: ['hidden', 'role', 'aria-hidden', 'tabindex'], text: true, descendants: true},
        '11': {selector: 'input:not([type="hidden"]), select, textarea, button, label, legend, fieldset, option, optgroup, [role="textbox"], [role="combobox"]', attributes: ['type', 'name', 'role', 'aria-label', 'required', 'aria-required', 'aria-invalid', 'autocomplete', 'placeholder', 'title', 'disabled', 'multiple'], text: true, descendants: true},
        '12': {selector: 'nav, main, header, footer, aside, [role], a[href], button, [tabindex]', attributes: ['role', 'href', 'tabindex', 'aria-label', 'title', 'accesskey'], text: true},
        '13': {selector: 'audio, video, canvas, object, embed, [role="application"]', attributes: ['role', 'src', 'type', 'autoplay', 'loop', 'aria-label'], text: true}
    };
    const specific = {
        '3.2': {selector: 'body', attributes: [], text: true, descendants: true, styles: ['color', 'background-color', 'background-image', 'font-size', 'font-weight', 'opacity']},
        '3.3': {selector: 'button, input:not([type="hidden"]), select, textarea, svg, canvas, [role]', attributes: ['role', 'type', 'aria-label'], styles: ['color', 'background-color', 'background-image', 'border-color', 'fill', 'stroke', 'opacity'], descendants: true},
        '8.1': {selector: '@doctype'},
        '8.2': {selector: '[id]', attributes: ['id']},
        '8.3': {selector: 'html', attributes: ['lang']},
        '8.4': {selector: 'html', attributes: ['lang'], text: true, descendants: true},
        '8.5': {selector: 'title', text: true},
        '8.6': {selector: 'title', text: true},
        '8.7': {selector: '[lang]', attributes: ['lang'], text: true},
        '8.8': {selector: '[lang]:not(html)', attributes: ['lang'], text: true},
        '8.9': {selector: 'font, center, big, strike, tt, [align], [bgcolor]', attributes: ['align', 'bgcolor'], text: true},
        '8.10': {selector: '[dir]', attributes: ['dir'], text: true},
        '10.7': {selector: 'a[href], button, input:not([type="hidden"]), select, textarea, [tabindex]', attributes: ['role', 'type', 'tabindex'], styles: ['outline-style', 'outline-width', 'outline-color', 'box-shadow', 'border-color', 'background-color']},
        '13.1.1': {selector: 'meta[http-equiv="refresh"]', attributes: ['http-equiv', 'content']},
        '13.1.2': {selector: 'meta[http-equiv="refresh"]', attributes: ['http-equiv', 'content']},
        '13.1.3': {selector: 'meta[http-equiv="refresh"], script[src]', attributes: ['http-equiv', 'content', 'src']},
        '13.1.4': {selector: '[data-session-timeout], [data-timeout]', attributes: ['data-session-timeout', 'data-timeout']},
        '13.2': {selector: 'a[target], form[target], [onclick]', attributes: ['href', 'target', 'onclick', 'title', 'aria-label'], text: true},
        '13.3': {selector: 'a[href]', attributes: ['href', 'type', 'download', 'aria-label'], text: true},
        '13.4': {selector: 'a[href]', attributes: ['href', 'type', 'download', 'aria-label'], text: true},
        '13.5': {selector: 'abbr, [title]', attributes: ['title', 'aria-label'], text: true},
        '13.6': {selector: 'abbr, [title]', attributes: ['title', 'aria-label'], text: true},
        '13.7': {selector: 'video, canvas, svg, img, [role="application"]', attributes: ['src', 'autoplay', 'loop'], styles: ['animation-name', 'animation-duration']},
        '13.8': {selector: 'video, marquee, [role="application"]', attributes: ['autoplay', 'loop'], styles: ['animation-name', 'animation-duration']},
        '13.9': {selector: 'body', styles: ['display', 'visibility', 'overflow-x', 'overflow-y'], descendants: true},
        '13.10': {selector: 'canvas, [role="application"], button, input', attributes: ['role', 'type', 'ontouchstart', 'ontouchmove', 'onpointerdown', 'onpointermove']},
        '13.11': {selector: 'button, input, a[href], [role="button"]', attributes: ['role', 'type', 'onmousedown', 'onpointerdown', 'onclick']},
        '13.12': {selector: '[ondevicemotion], [ondeviceorientation], [role="application"]', attributes: ['ondevicemotion', 'ondeviceorientation', 'role']}
    };
    const layoutStyles = ['display', 'visibility', 'white-space', 'overflow-x', 'overflow-y', 'position'];
    const stylesByCriterion = {
        '10.1': [], '10.2': ['display', 'visibility'], '10.3': layoutStyles,
        '10.4': ['font-size', 'line-height', 'overflow-x', 'overflow-y'],
        '10.5': ['background-image'], '10.6': ['color', 'text-decoration-line'],
        '10.8': ['display', 'visibility', 'clip', 'clip-path'], '10.9': layoutStyles,
        '10.10': layoutStyles, '10.11': layoutStyles,
        '10.12': ['line-height', 'letter-spacing', 'word-spacing', 'overflow-x', 'overflow-y'],
        '10.13': ['display', 'visibility', 'position'], '10.14': ['display', 'visibility', 'position']
    };
    const scopes = new Map();
    const result = {};
    for (const [test, rule] of Object.entries(policy.tests)) {
        const criterion = test.substring(0, test.lastIndexOf('.'));
        const chapter = test.split('.')[0];
        const profile = {...profiles[chapter], ...specific[criterion], ...specific[test]};
        if (stylesByCriterion[criterion]) profile.styles = stylesByCriterion[criterion];
        let selector = rule.reviewSelector || rule.selector || policy.subjects[rule.inventory] || profile.selector;
        // Legacy @language includes all body text even for presence of the root language.
        if (selector === '@language' || specific[criterion] || specific[test]) selector = profile.selector;
        const key = JSON.stringify([selector, profile]);
        if (!scopes.has(key)) {
            const hash = accumulator();
            hash.add('semantic-v1');
            if (selector === '@doctype') {
                hash.add(document.doctype?.name || '');
            } else {
                const elements = new Set();
                for (const root of document.querySelectorAll(selector)) {
                    elements.add(root);
                    if (profile.descendants) for (const child of root.querySelectorAll('*')) elements.add(child);
                }
                for (const element of elements) {
                    if (element.matches('input[type="hidden"], script, style') && chapter !== '7' && test !== '13.1.3') continue;
                    hash.add(element.tagName);
                    for (const attribute of profile.attributes || []) hash.add([attribute, element.getAttribute(attribute)]);
                    if (profile.text) {
                        for (const child of element.childNodes) {
                            if (child.nodeType === Node.TEXT_NODE) hash.add(child.textContent.replace(/\s+/g, ' ').trim());
                        }
                        for (const attribute of ['aria-labelledby', 'aria-describedby']) {
                            for (const id of (element.getAttribute(attribute) || '').split(/\s+/).filter(Boolean)) {
                                hash.add([attribute, document.getElementById(id)?.textContent.replace(/\s+/g, ' ').trim()]);
                            }
                        }
                    }
                    if (profile.styles?.length) {
                        const style = getComputedStyle(element);
                        hash.add(profile.styles.map(property => style.getPropertyValue(property)));
                    }
                }
            }
            scopes.set(key, hash.value());
        }
        result[test] = scopes.get(key);
    }
    return result;
}
