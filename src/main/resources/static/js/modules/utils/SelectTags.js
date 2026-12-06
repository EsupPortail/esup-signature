import {createSlimSelect, decorateSlimSelectValues} from "./SlimSelect.js?version=@resource.version@";
import {cloneTemplate} from "./DomTemplates.js?version=@resource.version@";

export function initTagColorPicker(input) {
    if (document.getElementById(`${input.id}-picker`)) return;
    const parentSelect = input.form.elements.namedItem('parentId');
    const inheritedColor = document.getElementById(input.dataset.esInheritedColorId);
    const modal = input.closest('.modal');
    const container = document.createElement('div');
    container.id = `${input.id}-picker`;
    input.after(container);
    input.hidden = true;
    const showPicker = () => {
        if (input.disabled || !modal.classList.contains('show')) return;
        Coloris({
            parent: container,
            el: '.tag-color',
            wrap: false,
            format: 'hex',
            formatToggle: false,
            alpha: false,
            swatches: [],
            a11y: Object.fromEntries(['open', 'close', 'clear', 'marker', 'hueSlider', 'alphaSlider', 'input', 'format', 'swatch', 'instruction']
                .map(key => [key, globalThis.esupMessage(`colorPicker.${key}`)])),
            defaultColor: input.value || '#000000',
            inline: true,
            onChange: color => {
                if (input.disabled || !modal.classList.contains('show')) return;
                input.value = color;
                input.dispatchEvent(new Event('input', {bubbles: true}));
                input.dispatchEvent(new Event('change', {bubbles: true}));
            }
        });
    };
    const updateColorPicker = () => {
        const inherited = Boolean(parentSelect.value);
        input.disabled = inherited;
        container.hidden = inherited;
        inheritedColor.hidden = !inherited;
        inheritedColor.firstElementChild.style.backgroundColor = parentSelect.selectedOptions[0]?.dataset.color ?? '';
        showPicker();
    };
    parentSelect.addEventListener('change', updateColorPicker);
    modal.addEventListener('shown.bs.modal', showPicker);
    updateColorPicker();
}

export function initSelectTags(select, {settings = {}, afterChange, removeLabel} = {}) {
    if (select.slim) return select.slim;
    const data = Array.from(select.options, option => {
        const badge = cloneTemplate('es-id-select-tag-template').firstElementChild;
        badge.textContent = option.text;
        badge.style.backgroundColor = option.dataset.color;
        return {value: option.value, text: option.text, selected: option.selected, disabled: option.disabled, html: badge.outerHTML};
    });
    const renderSelectedTags = () => {
        // Multiple selected values use plain text; retain the colored badges.
        const options = slim.getData();
        slim.render.main.values.querySelectorAll('.ss-value').forEach(value => {
            const option = options.find(option => option.id === value.dataset.id);
            if (option == null) return;
            value.id = `${select.id}-value-${option.value}`;
            value.classList.add('bg-transparent');
            value.querySelector('.ss-value-text').innerHTML = option.html;
            const remove = value.querySelector('.ss-value-delete');
            remove.id = `${select.id}-remove-${option.value}`;
            remove.classList.add('text-danger', 'justify-content-center', 'align-self-stretch', 'px-2', 'py-1');
            remove.replaceChildren(cloneTemplate('es-id-icon-trash-template'));
            remove.classList.toggle('d-none', select.disabled);
            const label = removeLabel ? removeLabel(option.text) : select.dataset.removeLabel + ' : ' + option.text;
            remove.setAttribute('aria-label', label);
            remove.title = label;
        });
    };
    const slim = createSlimSelect({
        select,
        data,
        settings: {
            placeholderText: select.dataset.placeholder,
            searchPlaceholder: globalThis.esupMessage('common.search.placeholder'),
            searchText: globalThis.esupMessage('common.search.noResult'),
            searchHighlight: false,
            closeOnSelect: true,
            maxValuesShown: data.length,
            ...settings
        },
        events: {
            afterChange: selected => {
                afterChange?.(selected);
            }
        }
    });
    slim.render.main.main.id = `${select.id}-selected`;
    slim.render.main.main.classList.add('es-select-tags');
    slim.render.content.main.id = `${select.id}-options`;
    decorateSlimSelectValues(slim, renderSelectedTags);
    return slim;
}
