import {createSlimSelect} from "../utils/SlimSelect.js?version=@resource.version@";

const initializedThemeSelectors = new WeakSet();

document.addEventListener('htmx:before:request', event => {
    const ctx = event.detail.ctx;
    if (!ctx.sourceElement.closest('#es-rgaa-matrix')) return;
    const template = document.getElementById('es-rgaa-cell-loading');
    if (template) ctx.target.replaceChildren(template.content.cloneNode(true));
});

export function initRgaaPages() {
    const auditOnly = document.getElementById('es-rgaa-audit-only');
    if (auditOnly && !initializedThemeSelectors.has(auditOnly)) {
        initializedThemeSelectors.add(auditOnly);
        auditOnly.addEventListener('change', () => auditOnly.form.requestSubmit());
    }
    const themes = document.getElementById('es-rgaa-theme');
    // Updating native options while the user is choosing can close the browser's popup.
    if (themes && document.activeElement !== themes && !themes.slim?.settings.isOpen) {
        const prefix = status => themes.dataset[status] || '';
        themes.querySelectorAll('option[data-criterion]').forEach(option => {
            const badge = document.getElementById('es-rgaa-criterion-status-' + option.value.replaceAll('.', '-'));
            if (badge && option.dataset.status !== badge.dataset.rgaaStatus) option.dataset.status = badge.dataset.rgaaStatus;
            const label = prefix(option.dataset.status) + option.dataset.label;
            if (option.textContent !== label) option.textContent = label;
        });
        themes.querySelectorAll('optgroup').forEach(group => {
            const statuses = Array.from(group.querySelectorAll('option[data-criterion]'), option => option.dataset.status);
            let status = '';
            if (statuses.includes('nonconform')) {
                status = 'nonconform';
            } else if (statuses.includes('pending')) {
                status = 'pending';
            } else if (statuses.includes('conform') && statuses.every(value => value === 'conform' || value === 'inapplicable')) {
                status = 'conform';
            }
            const label = prefix(status) + group.dataset.label;
            if (group.label !== label) group.label = label;
            const wholeTheme = group.querySelector('option[data-whole-theme]');
            if (wholeTheme) {
                const text = prefix(status) + wholeTheme.dataset.label;
                if (wholeTheme.textContent !== text) wholeTheme.textContent = text;
            }
        });
    }
    if (themes && !themes.slim) {
        const slim = createSlimSelect({
            select: themes,
            settings: {contentPosition: 'fixed', openPosition: 'auto'},
            events: {afterClose: initRgaaPages}
        });
        slim.render.content.main.style.setProperty('--ss-content-height', 'min(20rem, 45vh)');
        slim.render.main.main.style.maxWidth = '100%';
    }
    if (themes && !initializedThemeSelectors.has(themes)) {
        initializedThemeSelectors.add(themes);
        let selectedTheme = themes.value;
        themes.addEventListener('change', () => {
            if (themes.value === selectedTheme) return;
            selectedTheme = themes.value;
            themes.form.requestSubmit();
        });
        themes.addEventListener('blur', initRgaaPages);
    }
    const focused = document.querySelector('[data-es-rgaa-focus]');
    if (focused) {
        focused.removeAttribute('data-es-rgaa-focus');
        focused.scrollIntoView({block: 'start'});
    }
    document.querySelectorAll('select.es-rgaa-pages').forEach(select => {
        if (select.slim) return;
        createSlimSelect({
            select,
            settings: {
                closeOnSelect: false,
                placeholderText: select.dataset.placeholder
            }
        });
    });
}
