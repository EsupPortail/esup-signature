/* Keep the existing input and submitted value; autoComplete.js only supplies suggestions. */
(() => {
    const instances = new WeakMap();
    let sequence = 0;
    globalThis.esAutocomplete = (input, options) => {
        const previous = instances.get(input);
        if (previous != null) {
            previous.instance.unInit();
            previous.instance.list.remove();
            previous.controller.abort();
        }
        const controller = new AbortController();
        const instance = new autoComplete({
            selector: () => input,
            wrapper: false,
            threshold: options.minLength ?? 1,
            debounce: options.delay ?? 500,
            data: {
                keys: ['label'],
                src: async query => {
                    let values = options.source;
                    if (typeof options.source === 'function') {
                        values = await new Promise(resolve => options.source({term: query}, resolve));
                    }
                    return (values ?? []).map(item => {
                        if (typeof item === 'string') return {label: item, value: item};
                        return item;
                    });
                }
            },
            searchEngine: (query, label) => {
                if (typeof options.source === 'function' || label.toLocaleLowerCase().includes(query.toLocaleLowerCase())) return ' ';
                return false;
            },
            resultsList: {
                id: `es-autocomplete-list-${++sequence}`,
                destination: options.appendTo ?? (() => input.parentElement),
                position: 'beforeend',
                maxResults: Number.MAX_SAFE_INTEGER,
                class: 'es-autocomplete-list list-group position-absolute shadow overflow-auto',
                element: list => {
                    if (options.appendTo == null) input.insertAdjacentElement('afterend', list);
                }
            },
            resultItem: {
                class: 'list-group-item list-group-item-action',
                element: (item, data) => item.textContent = data.value.label
            },
            events: {
                input: {
                    selection: event => {
                        input.value = event.detail.selection.value.value;
                        input.dispatchEvent(new Event('input', {bubbles: true}));
                        input.dispatchEvent(new Event('change', {bubbles: true}));
                    }
                }
            }
        });
        if (options.minLength === 0) {
            input.addEventListener('focus', () => instance.start(), {signal: controller.signal});
        }
        instances.set(input, {instance, controller});
        return instance;
    };
})();
