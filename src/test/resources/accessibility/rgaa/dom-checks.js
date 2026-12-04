() => {
    window.axe.setup(document);
    try {
        // These observations deliberately stop short of assessing relevance or full conformance.
        const observations = [];
        const selectorCache = new Map();
        const all = selector => {
            if (!selectorCache.has(selector)) selectorCache.set(selector, Array.from(document.querySelectorAll(selector)));
            return selectorCache.get(selector);
        };
        const visible = element => element.getClientRects().length > 0 && getComputedStyle(element).visibility !== 'hidden';
        const rendered = selector => all(selector).filter(visible);
        const hasName = element => Boolean(window.axe.commons.text.accessibleText(element).trim());
        const hasFieldLabel = element => {
            if (!hasName(element)) return false;
            if (element.getAttribute('aria-label')?.trim() || element.getAttribute('title')?.trim()) return true;
            const ids = (element.getAttribute('aria-labelledby') || '').trim().split(/\s+/).filter(Boolean);
            if (ids.some(id => {
                const reference = document.getElementById(id);
                return reference && window.axe.commons.text.accessibleText(reference, { inLabelledByContext: true }).trim();
            })) return true;
            return Array.from(element.labels || []).some(label =>
                window.axe.commons.text.accessibleText(label, { inLabelledByContext: true }).trim());
        };
        const observe = (criterion, id, elements, suspect, complete = false) => {
            let matches = [];
            if (suspect) matches = elements.filter(suspect);
            const documentElements = all('*');
            const observation = { criterion, id, complete, observed: elements.length, suspect: matches.length,
                targets: matches.map(element => documentElements.indexOf(element)) };
            if (!suspect) observation.candidates = elements.map(element => documentElements.indexOf(element));
            observations.push(observation);
            return observation;
        };
        const proof = (criterion, id, elements, suspect, complete) => {
            const observation = observe(criterion, id, elements, suspect, complete);
            observation.failureComplete = true;
            return observation;
        };
        const exposed = element => window.axe.commons.dom.isVisibleToScreenReaders(element);
        const vectorImages = all('svg').filter(element => !element.parentElement?.closest('svg') && visible(element)
            && exposed(element) && !['presentation', 'none'].includes(element.getAttribute('role')));
        const vectorEvidence = [];
        const vectorIssues = new Set();
        for (const svg of vectorImages) {
            const name = window.axe.commons.text.accessibleText(svg).trim();
            if (svg.getAttribute('role') === 'img' && name) continue;
            vectorIssues.add(svg);
            let reason = 'svg-unqualified';
            let confidence = 'medium';
            if (svg.getAttribute('role') === 'img') { reason = 'svg-alternative-missing'; confidence = 'high'; }
            else if (name) { reason = 'svg-role-missing'; confidence = 'high'; }
            const container = svg.closest('button, a[href], [role="button"], [role="link"], [role="combobox"]') || svg.parentElement || svg;
            vectorEvidence.push({ target: all('*').indexOf(svg), html: svg.outerHTML.slice(0, 700), reason, confidence,
                accessibleName: name, parentHtml: container.outerHTML.slice(0, 900),
                controlName: window.axe.commons.text.accessibleText(container).trim().slice(0, 200),
                visibleLabel: (container.innerText || '').trim().slice(0, 200) });
        }
        const vectorProof = proof('1.1', 'svg-qualification', vectorImages, element => vectorIssues.has(element), true);
        vectorProof.evidence = vectorEvidence;
        const words = value => (value || '').trim().split(/\s+/).filter(Boolean);
        const uniqueId = element => element.id && all('[id]').filter(candidate => candidate.id === element.id).length === 1;
        const referenceText = element => words(element.getAttribute('aria-describedby'))
            .some(id => document.getElementById(id)?.textContent.trim());
        const root = [document.documentElement];
        const images = rendered('img, svg, canvas, [role="img"], input[type="image"], area');
        const frames = all('iframe, frame');
        const media = rendered('audio, video');
        const tables = rendered('table');
        const fields = rendered('input:not([type="hidden"]), select, textarea, [role="textbox"], [role="combobox"]');
        const links = rendered('a[href], [role="link"]');
        const scripts = rendered('button, input, select, textarea, a[href], [role="button"], [role="tab"], [role="combobox"], [role="dialog"], [role="switch"], [role="menuitem"]');
        observe('1.1', 'image-name', images, e => !e.matches('[aria-hidden="true"], [role="presentation"], [role="none"], img[alt=""]') && !hasName(e));
        const namedImageTypes = {
            native: 'img, [role="img"], [role="image"]', area: 'area', button: 'input[type="image"]', svg: 'svg', canvas: 'canvas'
        };
        for (const [type, selector] of Object.entries(namedImageTypes)) {
            observe('1.3', 'named-image-' + type, all(selector).filter(element => exposed(element) && hasName(element)), null, true);
        }
        observe('1.3', 'named-image-canvas-fallback', all('canvas').filter(element => exposed(element) && element.textContent.trim()), null, true);
        observe('1.2', 'decorative-image', images.filter(e => e.matches('[aria-hidden="true"], [role="presentation"], [role="none"], img[alt=""]')), e => e.tabIndex >= 0);
        observe('1.9', 'image-caption', rendered('figure'));
        observe('2.1', 'frame-title', frames, e => !e.title.trim());
        observe('2.2', 'frame-title-review', frames);
        observe('3.1', 'color-information-review', rendered('[aria-invalid="true"], .text-danger, .text-success, .badge'));
        observe('3.2', 'text-contrast-review', rendered('p, span, label, button, a, input'));
        observe('3.3', 'nontext-contrast-review', scripts.concat(images));
        const opaqueColor = value => {
            if (!/^rgba?\(/.test(value)) return null;
            const parts = value.match(/[\d.]+/g);
            if (!parts || parts.length < 3 || (parts.length > 3 && Number(parts[3]) !== 1)) return null;
            return parts.slice(0, 3).map(Number);
        };
        const luminance = color => color.map(value => {
            const channel = value / 255;
            if (channel <= .04045) return channel / 12.92;
            return Math.pow((channel + .055) / 1.055, 2.4);
        }).reduce((sum, value, index) => sum + value * [.2126, .7152, .0722][index], 0);
        const borders = [];
        const borderMeasurements = new Map();
        for (const control of scripts.filter(e => e.matches('button, input, select, textarea, [role="button"], [role="textbox"]') && !e.disabled)) {
            let ancestor = control;
            let background = null;
            let complex = false;
            while (ancestor) {
                const style = getComputedStyle(ancestor);
                if (style.backgroundImage !== 'none' || Number(style.opacity) !== 1 || style.filter !== 'none') complex = true;
                const channels = style.backgroundColor.match(/[\d.]+/g);
                if (channels && channels.length > 3 && Number(channels[3]) > 0 && Number(channels[3]) < 1) complex = true;
                if (!background) background = opaqueColor(style.backgroundColor);
                ancestor = ancestor.parentElement;
            }
            if (complex || !background) continue;
            const style = getComputedStyle(control);
            const ratios = [];
            for (const side of ['Top', 'Right', 'Bottom', 'Left']) {
                const foreground = opaqueColor(style['border' + side + 'Color']);
                if (foreground && parseFloat(style['border' + side + 'Width']) > 0 && style['border' + side + 'Style'] === 'solid') {
                    const a = luminance(foreground);
                    const b = luminance(background);
                    ratios.push((Math.max(a, b) + .05) / (Math.min(a, b) + .05));
                }
            }
            if (ratios.length) {
                borders.push(control);
                borderMeasurements.set(control, { ratios, suspect: ratios.every(ratio => ratio < 3) });
            }
        }
        const borderObservation = observe('3.3', 'interface-border-contrast', borders, element => borderMeasurements.get(element).suspect);
        borderObservation.measurements = borders.map(element => ({ target: all('*').indexOf(element), ...borderMeasurements.get(element) }));
        observe('4.3', 'video-caption-track', media.filter(e => e.tagName === 'VIDEO'), e => !e.querySelector('track[kind="captions"][src]'));
        observe('4.10', 'autoplay-sound', media.filter(e => e.autoplay), e => !e.muted);
        observe('4.11', 'media-controls', media, e => !e.controls);
        observe('4.12', 'embedded-media-keyboard-review', rendered('canvas, svg, object, embed'));
        observe('5.6', 'table-headers', tables.filter(e => e.getAttribute('role') !== 'presentation'));
        const nativeTables = all('table').filter(exposed);
        const tableModels = nativeTables.map(table => {
            const role = table.getAttribute('role');
            const layout = ['presentation', 'none'].includes(role);
            const headers = Array.from(table.querySelectorAll('th, [role="rowheader"], [role="columnheader"]'))
                .filter(header => header.closest('table') === table && exposed(header));
            const data = !layout && (headers.length > 0 || ['table', 'grid', 'treegrid'].includes(role));
            const rawRows = Array.from(table.rows);
            const rows = rawRows.filter(exposed);
            const positions = new Map();
            const grid = [];
            const hiddenGeometry = rawRows.some(row => !exposed(row) || Array.from(row.cells).some(cell => !exposed(cell)));
            const spans = rawRows.some(row => Array.from(row.cells).some(cell => cell.rowSpan !== 1 || cell.colSpan !== 1));
            let geometry = rows.length <= 200 && rows.length > 0 && !(hiddenGeometry && spans);
            for (const [rowIndex, row] of rows.entries()) {
                if (!geometry) break;
                if (!grid[rowIndex]) grid[rowIndex] = [];
                let column = 0;
                for (const cell of Array.from(row.cells).filter(exposed)) {
                    while (grid[rowIndex][column]) column++;
                    if (cell.rowSpan === 0 || cell.rowSpan > 200 || cell.colSpan > 200 || column + cell.colSpan > 200) {
                        geometry = false;
                        break;
                    }
                    positions.set(cell, { row: rowIndex, column });
                    for (let r = rowIndex; r < rowIndex + cell.rowSpan; r++) {
                        if (!grid[r]) grid[r] = [];
                        for (let c = column; c < column + cell.colSpan; c++) grid[r][c] = cell;
                    }
                    column += cell.colSpan;
                }
            }
            const complex = data && geometry && headers.some(header => {
                const position = positions.get(header);
                return ['rowgroup', 'colgroup'].includes(header.getAttribute('scope'))
                    || (position && position.row > 0 && position.column > 0);
            });
            const topHeaders = rows.length > 0 && Array.from(rows[0].cells).filter(exposed)
                .every(cell => headers.includes(cell));
            const leftHeaders = rows.length > 0 && rows.every(row => headers.includes(Array.from(row.cells).filter(exposed)[0]));
            const simple = data && geometry && headers.length > 0 && headers.every(header => positions.has(header)) && !complex
                && Array.from(positions.keys()).every(cell => cell.rowSpan === 1 && cell.colSpan === 1)
                && grid.every(row => row.length === grid[0].length && row.every(Boolean)) && (topHeaders || leftHeaders);
            const singleAxis = simple && (headers.every(header => positions.get(header)?.row === 0)
                || headers.every(header => positions.get(header)?.column === 0));
            const summary = Boolean(table.caption && exposed(table.caption) && table.caption.textContent.trim()) || referenceText(table)
                || (document.doctype?.publicId && table.getAttribute('summary')?.trim());
            const declaredTitle = Boolean((table.caption && exposed(table.caption) && table.caption.textContent.trim()) || table.getAttribute('title')?.trim()
                || table.getAttribute('aria-label')?.trim() || table.hasAttribute('aria-labelledby'));
            const adjacentTitle = !declaredTitle && Boolean(table.previousElementSibling?.textContent.trim()
                || table.nextElementSibling?.textContent.trim());
            return { table, layout, data, headers, positions, complex, simple, singleAxis, summary, declaredTitle, adjacentTitle };
        });
        const otherTables = all('[role="table"], [role="grid"], [role="treegrid"]').filter(element => exposed(element) && element.tagName !== 'TABLE');
        const classified = otherTables.length === 0 && tableModels.every(model => model.layout || model.simple || model.complex);
        const unknownTables = new Set(tableModels.filter(model => !model.layout && !model.simple && !model.complex).map(model => model.table));
        for (const table of otherTables) unknownTables.add(table);
        observe('5.1', 'table-classification', [...nativeTables, ...otherTables], table => unknownTables.has(table));
        const complexTables = tableModels.filter(model => model.complex);
        proof('5.1', 'complex-table-summary', complexTables.map(model => model.table),
            table => !complexTables.find(model => model.table === table).summary, classified);
        observe('5.2', 'complex-table-summary-exists', complexTables.filter(model => model.summary).map(model => model.table), null, classified);
        const titleCoverage = classified && tableModels.every(model => model.layout || !model.adjacentTitle);
        const titledTables = tableModels.filter(model => model.data && model.declaredTitle).map(model => model.table);
        proof('5.4', 'table-title-association', titledTables, table => !hasName(table), titleCoverage);
        observe('5.5', 'table-title-exists', titledTables, null, titleCoverage);
        const wholeHeaders = [];
        const partialHeaders = [];
        const headerModels = new Map();
        for (const model of tableModels.filter(model => model.data)) {
            for (const header of model.headers) {
                headerModels.set(header, model);
                const scope = header.getAttribute('scope');
                if (model.simple || ['row', 'col'].includes(scope)) wholeHeaders.push(header);
                else if (model.complex && ['rowgroup', 'colgroup'].includes(scope)) partialHeaders.push(header);
            }
        }
        const headerCoverage = classified && tableModels.every(model => model.layout || model.simple);
        const noNativeHeaders = all('table th').filter(exposed).length === 0;
        proof('5.7', 'whole-table-header', wholeHeaders.filter(header => header.tagName === 'TH'), header =>
            !headerModels.get(header).singleAxis && !uniqueId(header) && !header.hasAttribute('scope')
            && !['rowheader', 'columnheader'].includes(header.getAttribute('role')), headerCoverage || noNativeHeaders);
        const scopeHeaders = wholeHeaders.filter(header => header.tagName === 'TH' && header.hasAttribute('scope'));
        const scopeMatchesPosition = header => {
            const position = headerModels.get(header).positions.get(header);
            return position && ((header.scope === 'col' && position.row === 0) || (header.scope === 'row' && position.column === 0));
        };
        proof('5.7', 'table-header-scope', scopeHeaders, header => {
            const scope = header.getAttribute('scope');
            const model = headerModels.get(header);
            const position = model.positions.get(header);
            return !['row', 'col'].includes(scope) || (model.simple && position
                && ((position.row > 0 && position.column === 0 && scope !== 'row')
                    || (position.row === 0 && position.column > 0 && scope !== 'col')));
        }, (headerCoverage && scopeHeaders.every(scopeMatchesPosition)) || all('table th[scope]').filter(exposed).length === 0);
        proof('5.7', 'partial-table-header', partialHeaders.filter(header => header.tagName === 'TH'), header =>
            !uniqueId(header) || header.hasAttribute('scope') || ['rowheader', 'columnheader'].includes(header.getAttribute('role')), headerCoverage || noNativeHeaders);
        const requiredCells = [];
        const incorrectCells = new Set();
        for (const model of tableModels.filter(model => model.data)) {
            const cells = Array.from(model.table.querySelectorAll('td, th')).filter(cell => cell.closest('table') === model.table && exposed(cell));
            for (const cell of cells) {
                const ids = words(cell.getAttribute('headers'));
                const position = model.positions.get(cell);
                let expected = [];
                if (model.simple && position) {
                    expected = model.headers.filter(header => {
                        const h = model.positions.get(header);
                        return header !== cell && header.id && h
                            && ((h.row === 0 && h.column === position.column && header.getAttribute('scope') !== 'row'
                                && header.getAttribute('role') !== 'rowheader')
                                || (h.column === 0 && h.row === position.row
                                    && (h.row > 0 || header.getAttribute('scope') === 'row' || header.getAttribute('role') === 'rowheader')
                                    && header.getAttribute('scope') !== 'col' && header.getAttribute('role') !== 'columnheader'))
                            && (cell.hasAttribute('headers') || (!model.singleAxis
                                && !['row', 'col'].includes(header.getAttribute('scope'))
                                && !['rowheader', 'columnheader'].includes(header.getAttribute('role'))));
                    }).map(header => header.id);
                }
                if (cell.hasAttribute('headers') || expected.length > 0) requiredCells.push(cell);
                if (ids.some(id => {
                    const header = document.getElementById(id);
                    return !header || header === cell || !uniqueId(header) || header.closest('table') !== model.table
                        || !header.matches('th, [role="rowheader"], [role="columnheader"]');
                }) || expected.some(id => !ids.includes(id)) || (cell.hasAttribute('headers') && ids.length === 0)) incorrectCells.add(cell);
            }
        }
        proof('5.7', 'table-cell-headers', requiredCells, cell => incorrectCells.has(cell),
            headerCoverage || all('table td, table th').filter(exposed).length === 0);
        const ariaHeaders = wholeHeaders.filter(header => ['rowheader', 'columnheader'].includes(header.getAttribute('role')));
        proof('5.7', 'table-header-role', ariaHeaders, header => {
            const role = header.getAttribute('role');
            const model = headerModels.get(header);
            const position = model.positions.get(header);
            return model.simple && position && ((position.row > 0 && position.column === 0 && role !== 'rowheader')
                || (position.row === 0 && position.column > 0 && role !== 'columnheader'));
        }, (headerCoverage && ariaHeaders.every(header => {
            const position = headerModels.get(header).positions.get(header);
            return position && ((header.getAttribute('role') === 'columnheader' && position.row === 0)
                || (header.getAttribute('role') === 'rowheader' && position.column === 0));
        })) || all('[role="rowheader"], [role="columnheader"]').filter(exposed).length === 0);
        const layoutTables = tableModels.filter(model => model.layout).map(model => model.table);
        proof('5.8', 'layout-table-markup', layoutTables, table => Boolean(table.getAttribute('summary')?.trim()
            || table.querySelector('caption, th, thead, tfoot, [role="rowheader"], [role="columnheader"], td[scope], td[headers], td[axis]')), classified);
        observe('6.1', 'link-purpose-review', links);
        observe('6.2', 'link-name', links, e => !hasName(e));
        observe('7.1', 'interactive-semantics', scripts, e => !hasName(e) && !e.labels?.length && !e.matches('input[type="submit"], input[type="reset"], select, textarea'));
        observe('7.2', 'alternative-script-review', rendered('noscript'));
        observe('7.3', 'mouse-only-handler', rendered('[onclick], [onmousedown], [onmouseup], [onmouseover]'), e => !e.matches('button, a[href], input, select, textarea, summary') && e.tabIndex < 0);
        observe('7.4', 'context-change-review', rendered('[onchange], [onfocus], [autofocus]'));
        observe('7.5', 'status-message-review', rendered('[role="status"], [role="alert"], [aria-live]'));
        observe('8.1', 'html-doctype', root, () => !document.doctype || document.doctype.name.toLowerCase() !== 'html');
        const duplicates = new Set();
        const ids = new Set();
        for (const e of all('[id]')) {
            if (ids.has(e.id)) duplicates.add(e.id);
            ids.add(e.id);
        }
        observe('8.2', 'duplicate-id', all('[id]'), e => duplicates.has(e.id));
        observe('8.3', 'document-language', root, e => !e.lang.trim());
        observe('8.5', 'document-title', root, () => !document.title.trim());
        observe('8.7', 'language-change-review', rendered('[lang]'));
        observe('8.9', 'presentation-markup', rendered('font, center, big, tt, strike, [align], [bgcolor]'));
        proof('8.9', 'presentation-only-elements', rendered('font, center, big, tt, strike'), () => true, false);
        observe('8.10', 'text-direction', rendered('[dir]'), e => !['ltr', 'rtl', 'auto'].includes(e.dir));
        proof('8.10', 'invalid-text-direction', rendered('[dir]').filter(element => element.textContent.trim()),
            element => !['ltr', 'rtl', 'auto'].includes(element.dir), false);
        const headings = rendered('h1, h2, h3, h4, h5, h6, [role="heading"]');
        proof('9.1', 'heading-name', headings.filter(exposed), e => !hasName(e), false);
        observe('9.2', 'landmark-structure', root, () => rendered('main, [role="main"]').length !== 1);
        const regionElements = all('header, nav, main, footer, [role="banner"], [role="navigation"], [role="main"], [role="contentinfo"], [role="search"], search')
            .filter(exposed).filter(element => !element.matches('header, footer') || !element.parentElement?.closest('article, section, aside, nav, main'));
        const unclassifiedText = all('body, body *').filter(exposed).some(element =>
            !element.closest('script, style, template, noscript')
            && (Array.from(element.childNodes).some(node => node.nodeType === Node.TEXT_NODE && node.textContent.trim())
                || (element.matches('img, svg, input, button, select, textarea, [role]') && hasName(element)))
            && !regionElements.some(region => region.contains(element)));
        const roleMatchesRegion = element => {
            const expected = { HEADER: 'banner', NAV: 'navigation', MAIN: 'main', FOOTER: 'contentinfo', SEARCH: 'search' };
            return !expected[element.tagName] || window.axe.commons.aria.getRole(element) === expected[element.tagName];
        };
        const unknownSearch = all('input[type="search"]').filter(exposed)
            .some(element => !element.closest('search, [role="search"]'));
        const unknownNavigation = all('header ul, header ol, main ul, main ol').filter(exposed)
            .some(element => !element.closest('nav, [role="navigation"]') && Array.from(element.querySelectorAll('a[href]')).filter(exposed).length > 1);
        observe('12.6', 'region-access', regionElements, null,
            regionElements.length > 0 && !unclassifiedText && !unknownSearch && !unknownNavigation && regionElements.every(roleMatchesRegion));
        const nativeStructure = regionElements.every(element => !element.hasAttribute('role')
            || !['banner', 'navigation', 'main', 'contentinfo'].includes(element.getAttribute('role'))
            || ['HEADER', 'NAV', 'MAIN', 'FOOTER'].includes(element.tagName));
        const visibleMainCount = rendered('main').length;
        const legacyStructure = Boolean(document.doctype?.publicId);
        let structureElements = root;
        if (legacyStructure) structureElements = [];
        proof('9.2', 'document-region-structure', structureElements, () => !legacyStructure && visibleMainCount > 1,
            legacyStructure || (document.doctype?.name.toLowerCase() === 'html' && !document.doctype.publicId
            && visibleMainCount === 1 && !unclassifiedText && nativeStructure && regionElements.every(roleMatchesRegion)
            && regionElements.some(element => element.tagName === 'HEADER') && regionElements.some(element => element.tagName === 'FOOTER')));
        observe('9.3', 'list-structure', rendered('ul, ol'), e => Array.from(e.children).some(c => !['LI', 'SCRIPT', 'TEMPLATE'].includes(c.tagName)));
        observe('9.4', 'quotation-review', rendered('blockquote, q'));
        observe('10.1', 'presentation-attributes', rendered('[style], [width], [height], [color], [size]'));
        const htmlElements = all('*').filter(element => element.namespaceURI === 'http://www.w3.org/1999/xhtml');
        const html5 = document.doctype && document.doctype.name.toLowerCase() === 'html'
            && !document.doctype.publicId && (!document.doctype.systemId || document.doctype.systemId === 'about:legacy-compat');
        const presentationTags = htmlElements.filter(element =>
            element.matches('basefont, big, blink, center, font, marquee, s, strike, tt') || (!html5 && element.matches('u')));
        observe('10.1', 'presentation-tags-complete', presentationTags, () => true, true);
        const presentationAttributes = ['align', 'alink', 'background', 'bgcolor', 'border', 'cellpadding',
            'cellspacing', 'char', 'charoff', 'clear', 'compact', 'color', 'frameborder', 'hspace', 'link',
            'marginheight', 'marginwidth', 'text', 'valign', 'vlink', 'vspace'];
        const presentationElements = htmlElements.filter(element =>
            presentationAttributes.some(attribute => element.hasAttribute(attribute))
            || ((element.hasAttribute('width') || element.hasAttribute('height')) && !element.matches('img, object, embed, canvas'))
            || (element.hasAttribute('size') && !element.matches('select')));
        observe('10.1', 'presentation-attributes-complete', presentationElements, () => true, true);

        observe('10.2', 'css-generated-content', rendered('body *').filter(e => ['::before', '::after'].some(p => !['none', 'normal', '""'].includes(getComputedStyle(e, p).content))));
        observe('10.3', 'reading-order-review', rendered('[style*="order"], [style*="position"]'));
        observe('10.5', 'foreground-background-review', rendered('[style*="color"]'));
        const colorRules = [];
        let colorsInspectable = true;
        let colorsComplete = true;
        const readColorRules = rules => {
            for (const rule of rules) {
                if (rule.type === CSSRule.IMPORT_RULE) {
                    try { readColorRules(rule.styleSheet.cssRules); } catch (error) { colorsInspectable = false; }
                } else if (rule.type === CSSRule.MEDIA_RULE) {
                    if (matchMedia(rule.conditionText).matches) readColorRules(rule.cssRules);
                } else if (rule.type === CSSRule.SUPPORTS_RULE) {
                    if (CSS.supports(rule.conditionText)) readColorRules(rule.cssRules);
                } else if (rule.selectorText && rule.style) {
                    if (['color', 'background-color', 'background-image'].some(property => rule.style.getPropertyValue(property))) {
                        if (/:(before|after|hover|focus|active|visited)|::/.test(rule.selectorText)) colorsComplete = false;
                        colorRules.push(rule);
                    }
                } else if (rule.cssRules) {
                    colorsComplete = false;
                }
            }
        };
        for (const sheet of document.styleSheets) {
            if (sheet.disabled || (sheet.media.length && !matchMedia(sheet.media.mediaText).matches)) continue;
            try { readColorRules(sheet.cssRules); } catch (error) { colorsInspectable = false; }
        }
        const declaredColors = new Map();
        const mergeColors = (element, style) => {
            const explicit = value => value && !['inherit', 'initial', 'unset', 'revert', 'revert-layer', 'transparent', 'currentcolor'].includes(value.trim().toLowerCase());
            const transparent = value => /^rgba\([^)]*,\s*0(?:\.0+)?\s*\)$/i.test(value)
                || /\/\s*0(?:\.0+)?%?\s*\)$/i.test(value);
            if (['color', 'background-color', 'background-image'].some(property => style.getPropertyValue(property).includes('var('))) {
                colorsComplete = false;
            }
            let values = declaredColors.get(element);
            if (!values) {
                values = { foreground: false, background: false, image: false };
                declaredColors.set(element, values);
            }
            values.foreground ||= Boolean(explicit(style.getPropertyValue('color')));
            values.background ||= Boolean(explicit(style.getPropertyValue('background-color'))
                && !transparent(style.getPropertyValue('background-color')));
            values.image ||= Boolean(style.getPropertyValue('background-image') && style.getPropertyValue('background-image') !== 'none');
        };
        for (const element of all('*')) if (element.style) mergeColors(element, element.style);
        for (const rule of colorRules) {
            try { for (const element of all(rule.selectorText)) mergeColors(element, rule.style); }
            catch (error) { colorsInspectable = false; }
        }
        const hasDeclaredColor = (element, property) => {
            let ancestor = element;
            while (ancestor) {
                if (declaredColors.get(ancestor)?.[property]) return true;
                ancestor = ancestor.parentElement;
            }
            return false;
        };
        const textElements = all('body, body *').filter(element => exposed(element)
            && !element.closest('script, style, template, noscript')
            && Array.from(element.childNodes).some(node => node.nodeType === Node.TEXT_NODE && node.textContent.trim()));
        for (const [id, trigger, required] of [['declared-text-background', 'foreground', 'background'],
            ['declared-background-text', 'background', 'foreground'], ['declared-image-background', 'image', 'background']]) {
            const elements = textElements.filter(element => hasDeclaredColor(element, trigger));
            const observation = observe('10.5', id, elements, element => !hasDeclaredColor(element, required),
                colorsInspectable && colorsComplete);
            observation.failureComplete = colorsInspectable && colorsComplete;
        }
        observe('10.6', 'inline-link-distinction', rendered('p a[href]'), e => getComputedStyle(e).textDecorationLine === 'none');
        observe('10.8', 'hidden-focusable', all('[aria-hidden="true"] a[href], [aria-hidden="true"] button, [aria-hidden="true"] input, [aria-hidden="true"] [tabindex]'), e => e.tabIndex >= 0 && visible(e));
        observe('10.9', 'position-dependent-instructions-review', rendered('label, p, legend'));
        observe('10.10', 'shape-dependent-instructions-review', rendered('label, p, legend'));
        observe('10.13', 'hover-content-review', rendered('[title], [data-bs-toggle="tooltip"], [data-bs-toggle="popover"]'));
        observe('10.14', 'hover-keyboard-review', rendered('[onmouseover], [onmouseenter]'), e => e.tabIndex < 0);
        const namedFields = all('input:not([type="hidden"]):not([type="submit"]):not([type="reset"]):not([type="button"]):not([type="image"]), select, textarea, [role~="textbox"], [role~="searchbox"], [role~="combobox"], [role~="listbox"], [role~="checkbox"], [role~="radio"], [role~="switch"], [role~="slider"], [role~="spinbutton"]')
            .filter(element => window.axe.commons.dom.isVisibleToScreenReaders(element));
        const otherFields = all('output, progress, meter, datalist, optgroup, option, [role~="progressbar"], [role~="option"]')
            .filter(element => window.axe.commons.dom.isVisibleToScreenReaders(element));
        observe('11.1', 'field-label', namedFields, element => !hasFieldLabel(element), otherFields.length === 0);
        const explicitLabels = all('label[for]').filter(label => {
            const field = document.getElementById(label.htmlFor);
            return window.axe.commons.dom.isVisibleToScreenReaders(label)
                || (field && window.axe.commons.dom.isVisibleToScreenReaders(field));
        });
        const nonLabelableLabels = explicitLabels.filter(label => {
            const field = document.getElementById(label.htmlFor);
            return field && label.control !== field
                && !field.matches('button, input:not([type="hidden"]), meter, output, progress, select, textarea');
        });
        observe('11.1', 'label-target-review', nonLabelableLabels, () => true);
        observe('11.1', 'label-association', explicitLabels.filter(label => !nonLabelableLabels.includes(label)), label => {
            const field = document.getElementById(label.htmlFor);
            return !field || !field.id || label.control !== field;
        }, true);
        observe('11.8', 'option-group-label', all('select optgroup'), group => !group.hasAttribute('label'), true);
        observe('11.2', 'field-label-purpose-review', fields);
        observe('11.3', 'repeated-field-label-review', fields);
        observe('11.4', 'label-proximity-review', fields.filter(e => !!e.labels?.length));
        observe('11.5', 'related-fields-review', fields.filter(e => e.matches('[type="radio"], [type="checkbox"]')));
        observe('11.6', 'fieldset-legend', rendered('fieldset'), e => !e.querySelector(':scope > legend'));
        const choiceGroups = new Map();
        for (const input of all('input[type="radio"]').filter(exposed)) {
            if (!input.name) continue;
            const key = JSON.stringify([all('form').indexOf(input.form), input.name]);
            if (!choiceGroups.has(key)) choiceGroups.set(key, []);
            choiceGroups.get(key).push(input);
        }
        const radioGroups = [...choiceGroups.values()].filter(group => group.length > 1);
        const groupContainer = group => {
            const container = group[0].closest('fieldset, [role="group"], [role="radiogroup"]');
            if (container && group.every(input => container.contains(input))) return container;
            return null;
        };
        proof('11.5', 'radio-grouping', radioGroups.map(group => group[0]),
            element => !groupContainer(choiceGroups.get(JSON.stringify([all('form').indexOf(element.form), element.name]))),
            all('input[type="checkbox"], [role="radio"], [role="checkbox"]').filter(exposed).length === 0);
        const declaredGroups = all('fieldset, [role="group"], [role="radiogroup"]').filter(element => exposed(element)
            && element.querySelector('input, select, textarea, [role="radio"], [role="checkbox"]'));
        proof('11.6', 'group-legend-name', declaredGroups, element => {
            if (element.tagName !== 'FIELDSET') return !hasName(element);
            const legend = element.querySelector(':scope > legend');
            return !legend || !hasName(legend);
        }, true);
        observe('11.7', 'fieldset-legend-purpose-review', rendered('fieldset'));
        observe('11.8', 'select-option-groups-review', rendered('select'));
        observe('11.9', 'button-purpose-review', rendered('button, input[type="submit"], input[type="button"]'));
        observe('11.10', 'invalid-field-feedback', fields.filter(e => e.getAttribute('aria-invalid') === 'true'), e => !e.getAttribute('aria-describedby') && !e.getAttribute('aria-errormessage'));
        observe('11.11', 'error-suggestion-review', fields.filter(e => e.getAttribute('aria-invalid') === 'true'));
        observe('11.12', 'destructive-form-review', rendered('form'));
        observe('11.13', 'autocomplete-purpose', fields.filter(e => e.matches('input[type="email"], input[type="tel"], input[type="password"]')), e => !e.autocomplete || e.autocomplete === 'off');
        observe('12.1', 'navigation-systems-review', rendered('nav, [role="navigation"], [role="search"], input[type="search"]'));
        observe('12.2', 'navigation-consistency-review', rendered('nav, [role="navigation"]'));
        observe('12.3', 'sitemap-review', rendered('a[href*="sitemap"], a[href*="plan-du-site"]'));
        observe('12.4', 'sitemap-access-review', rendered('a[href*="sitemap"], a[href*="plan-du-site"]'));
        observe('12.5', 'search-access-review', rendered('[role="search"], input[type="search"]'));
        observe('12.6', 'landmark-regions', rendered('header, nav, main, footer, [role="banner"], [role="navigation"], [role="main"], [role="contentinfo"]'));
        observe('12.7', 'skip-link-target', links.filter(e => e.getAttribute('href')?.startsWith('#')), e => e.getAttribute('href').length > 1 && !document.getElementById(e.getAttribute('href').slice(1)));
        observe('12.8', 'positive-tabindex', rendered('[tabindex]'), e => e.tabIndex > 0);
        observe('12.10', 'keyboard-shortcut-review', rendered('[accesskey], [aria-keyshortcuts], [onkeydown], [onkeypress]'));
        observe('12.11', 'additional-content-controls-review', rendered('details, [role="dialog"], [aria-expanded], [data-bs-toggle="tooltip"], [data-bs-toggle="popover"]'));
        observe('13.1', 'timed-refresh', all('meta[http-equiv]'), e => e.httpEquiv.toLowerCase() === 'refresh');
        const refresh = all('meta[http-equiv]').filter(element => element.httpEquiv.toLowerCase() === 'refresh');
        observe('13.1', 'refresh-delay', refresh, element => !/^\s*\d+(?:\.\d+)?(?:\s*;.*)?\s*$/.test(element.content)
            || Number.parseFloat(element.content) < 72000, all('object, embed, svg, canvas').length === 0);
        const normalized = value => value.normalize('NFKC').replace(/[\p{P}\p{S}]/gu, ' ').replace(/\s+/g, ' ').trim().toLowerCase();
        // Read visible text separately from the accessible name, including labels hidden with CSS.
        const visibleText = element => {
            const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
            const parts = [];
            while (walker.nextNode()) {
                const node = walker.currentNode;
                const parent = node.parentElement;
                if (!parent || !visible(parent) || parent.closest('script, style, template')) continue;
                let ancestor = parent;
                let hidden = false;
                while (ancestor && element.contains(ancestor)) {
                    const rect = ancestor.getBoundingClientRect();
                    const style = getComputedStyle(ancestor);
                    if (rect.width <= 1 || rect.height <= 1 || style.opacity === '0'
                        || style.clip.startsWith('rect(0') || style.clipPath === 'inset(50%)') hidden = true;
                    ancestor = ancestor.parentElement;
                }
                if (hidden) continue;
                parts.push(node.textContent);
            }
            return normalized(parts.join(' '));
        };
        const namedLinks = all('a[href], area[href], [role~="link"]').filter(exposed);
        let visibleLabelsComplete = true;
        const textLinks = [];
        for (const link of namedLinks) {
            if (!visible(link)) continue;
            const descendants = [link, ...link.querySelectorAll('*')];
            if (link.matches('area') || link.querySelector('img, svg, canvas, object, embed')
                || descendants.some(element => ['::before', '::after'].some(pseudo =>
                    !['none', 'normal', '""'].includes(getComputedStyle(element, pseudo).content)))) {
                visibleLabelsComplete = false;
            }
            if (visibleText(link)) textLinks.push(link);
        }
        const linkNameMismatch = element => !normalized(window.axe.commons.text.accessibleText(element)).includes(visibleText(element));
        const linkNameProof = observe('6.1', 'visible-link-name', textLinks, linkNameMismatch, visibleLabelsComplete);
        linkNameProof.failureComplete = textLinks.filter(linkNameMismatch).every(element => visibleText(element).length <= 60
            && !element.querySelector('img, svg, canvas, object, embed')
            && [element, ...element.querySelectorAll('*')].every(child => ['::before', '::after'].every(pseudo =>
                ['none', 'normal', '""'].includes(getComputedStyle(child, pseudo).content))));
        const fieldNames = fields.filter(element => exposed(element) && visible(element));
        proof('11.2', 'visible-field-name', fieldNames.filter(element => Array.from(element.labels || []).some(label => visibleText(label))),
            element => !normalized(window.axe.commons.text.accessibleText(element)).includes(
                normalized(Array.from(element.labels || []).map(visibleText).filter(Boolean).join(' '))), true);
        const namedButtons = all('button, input[type="submit"], input[type="reset"], input[type="button"], [role="button"]')
            .filter(element => exposed(element) && visible(element));
        const buttonText = element => {
            if (element.tagName === 'INPUT') return normalized(element.value);
            return visibleText(element);
        };
        proof('11.9', 'visible-button-name', namedButtons.filter(element => buttonText(element)),
            element => !normalized(window.axe.commons.text.accessibleText(element)).includes(buttonText(element)), true);
        const inlineLinks = all('p a[href], li a[href], td a[href], dd a[href], blockquote a[href]').filter(element =>
            exposed(element) && visible(element) && visibleText(element)
            && !element.closest('nav, [role="navigation"], [role="menu"], [role="tablist"]'));
        const inlineMeasurements = new Map();
        for (const link of inlineLinks) {
            const style = getComputedStyle(link);
            const surrounding = getComputedStyle(link.parentElement);
            const foreground = opaqueColor(style.color);
            const neighbour = opaqueColor(surrounding.color);
            let ratio = null;
            if (foreground && neighbour) ratio = (Math.max(luminance(foreground), luminance(neighbour)) + .05)
                / (Math.min(luminance(foreground), luminance(neighbour)) + .05);
            const marked = style.textDecorationLine.includes('underline')
                || (parseFloat(style.borderBottomWidth) > 0 && !['none', 'hidden'].includes(style.borderBottomStyle));
            inlineMeasurements.set(link, { marked, ratio });
        }
        const inlineProof = observe('10.6', 'inline-link-appearance', inlineLinks, element => !inlineMeasurements.get(element).marked,
            inlineLinks.every(element => inlineMeasurements.get(element).marked) && (inlineLinks.length > 0 || namedLinks.length === 0));
        inlineProof.measurements = inlineLinks.map(element => ({ target: all('*').indexOf(element), ...inlineMeasurements.get(element) }));
        const iconMeasurements = new Map();
        const iconControls = [];
        for (const svg of all('button svg, a[href] svg, [role="button"] svg, [role="link"] svg')) {
            const control = svg.closest('button, a[href], [role="button"], [role="link"]');
            if (!control || !exposed(control) || !visible(svg) || visibleText(control)
                || control.matches(':disabled, [aria-disabled="true"]') || control.querySelectorAll('svg').length !== 1
                || control.querySelector('img, canvas, object, embed')
                || [control, ...control.querySelectorAll('*')].some(element => ['::before', '::after'].some(pseudo =>
                    !['none', 'normal', '""'].includes(getComputedStyle(element, pseudo).content)))) continue;
            let ancestor = svg;
            let background = null;
            let measurable = true;
            while (ancestor) {
                const style = getComputedStyle(ancestor);
                if (style.backgroundImage !== 'none' || Number(style.opacity) !== 1 || style.filter !== 'none') measurable = false;
                if (!background) background = opaqueColor(style.backgroundColor);
                ancestor = ancestor.parentElement;
            }
            if (!measurable || !background) continue;
            const ratios = [];
            for (const shape of svg.querySelectorAll('path, circle, rect, ellipse, polygon, polyline, line, use')) {
                const style = getComputedStyle(shape);
                if (!visible(shape)) continue;
                if (Number(style.opacity) !== 1 || Number(style.fillOpacity) !== 1 || Number(style.strokeOpacity) !== 1) measurable = false;
                const paints = [style.fill];
                if (parseFloat(style.strokeWidth) > 0) paints.push(style.stroke);
                for (const paint of paints) {
                    if (paint === 'none') continue;
                    const color = opaqueColor(paint);
                    if (!color) { measurable = false; continue; }
                    ratios.push((Math.max(luminance(color), luminance(background)) + .05)
                        / (Math.min(luminance(color), luminance(background)) + .05));
                }
            }
            if (!measurable || !ratios.length) continue;
            iconControls.push(control);
            iconMeasurements.set(control, { bestRatio: Math.max(...ratios), required: 3 });
        }
        const iconProof = proof('3.3', 'icon-control-contrast', iconControls,
            element => iconMeasurements.get(element).bestRatio < 3, false);
        iconProof.measurements = iconControls.map(element => ({ target: all('*').indexOf(element), ...iconMeasurements.get(element) }));
        observe('10.1', 'spacing-layout-review', textElements.filter(element => /\S(?:[\u00a0 ]{2,})\S/.test(element.textContent)));
        observe('10.4', 'text-resize-review', textElements);
        observe('13.1', 'session-timeout-review', root);
        observe('13.1', 'script-redirect-review', root);
        observe('13.4', 'document-alternative-review', links);
        // Cryptic content is not a document download. This is a candidate inventory,
        // not proof of absence: ASCII art and domain-specific syntax need judgment.
        const crypticContent = rendered('body *').filter(element => !element.closest('script, style, template')
            && (element.matches('pre, code') || Array.from(element.childNodes).some(node => node.nodeType === Node.TEXT_NODE
                && (/\p{Extended_Pictographic}/u.test(node.textContent) || /(?:^|\s)[:;=8][-^]?[)(/DPp](?:\s|$)/.test(node.textContent)))));
        observe('13.5', 'cryptic-content-review', crypticContent);
        observe('13.6', 'cryptic-alternative-review', crypticContent);
        observe('13.2', 'automatic-window-review', rendered('a[target="_blank"], form[target="_blank"]'));
        observe('13.3', 'download-document-review', links.filter(e => e.hasAttribute('download') || /\.(pdf|docx?|xlsx?|pptx?|odt|ods|odp)(?:[?#]|$)/i.test(e.getAttribute('href'))));
        observe('13.7', 'flash-animation-review', rendered('video, canvas, svg, img[src*=".gif"]'));
        observe('13.8', 'moving-content-review', rendered('marquee, blink, video[autoplay], [data-bs-ride="carousel"]'));
        observe('13.9', 'orientation-review', root);
        observe('13.10', 'complex-gesture-review', rendered('canvas, [draggable="true"], [ontouchmove]'));
        observe('13.11', 'pointer-cancellation-review', rendered('[onmousedown], [onpointerdown], [ontouchstart]'));
        observe('13.12', 'device-motion-review', rendered('[ondevicemotion], [ondeviceorientation]'));
        return observations;
    } finally {
        window.axe.teardown();
    }
}
