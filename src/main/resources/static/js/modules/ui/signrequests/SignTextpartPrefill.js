import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";

export function insertPrefillLine(textarea, value) {
    if (!value || textarea.readOnly || textarea.matches(':disabled')) return;
    const start = textarea.selectionStart;
    const end = textarea.selectionEnd;
    const before = textarea.value.slice(0, start);
    const after = textarea.value.slice(end);
    let insertion = value;
    if (before.length && !before.endsWith('\n')) insertion = '\n' + insertion;
    if (after.length && !after.startsWith('\n')) insertion += '\n';
    textarea.setRangeText(insertion, start, end, 'end');
    textarea.dispatchEvent(new Event('input', {bubbles: true}));
    textarea.focus();
}

export function createPrefillSelect(targetId, suffix, beforeInsert) {
    if (!document.getElementById('es-sign-textpart-prefill-template')) return null;
    const container = cloneTemplate('es-sign-textpart-prefill-template').firstElementChild;
    container.id = 'es-sign-textpart-prefill-' + suffix;
    const select = container.querySelector('select');
    const label = container.querySelector('label');
    select.id = container.id + '-select';
    label.htmlFor = select.id;
    if (document.getElementById(targetId)) select.setAttribute('aria-controls', targetId);
    container.addEventListener('mousedown', event => event.stopPropagation());
    select.addEventListener('change', event => {
        event.stopPropagation();
        const option = select.selectedOptions[0];
        if (!option?.value) return;
        select.value = '';
        if (beforeInsert() === false) return;
        const textarea = document.getElementById(targetId);
        if (textarea) {
            select.setAttribute('aria-controls', targetId);
            insertPrefillLine(textarea, option.dataset.prefillValue);
        }
    });
    return container;
}
