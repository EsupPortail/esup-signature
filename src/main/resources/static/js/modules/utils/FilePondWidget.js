import {defineFilePond, createStoreExtension, createValidatorExtension, ClipboardSource,
    frenchLocale, englishLocale} from '/vendor/filepond/filepond.js?version=@resource.version@';

// Keep the application's upload contract independent of FilePond's entry tree.
export const FileOrigin = {INPUT: 'input', LOCAL: 'remote'};
export const FileStatus = {IDLE: 'idle', PROCESSING: 'processing', PROCESSING_QUEUED: 'queued', PROCESSING_COMPLETE: 'complete'};
defineFilePond();
const widgets = new WeakMap();

export function destroy(element) {
    widgets.get(element)?.restoreInput();
}

export function create(input, options) {
    return new FilePondWidget(input, options);
}

class FilePondWidget {
    constructor(input, options) {
        this.input = input;
        this.options = options;
        this.items = new Map();
        this.pending = new Map();
        this.subscriptions = [];
        this.element = document.createElement('file-pond');
        this.element.id = 'es-filepond-' + input.id;
        this.locale = frenchLocale;
        if (globalThis.esupLocale === 'en') {
            this.locale = englishLocale;
        }
        this.element.locale = this.locale;
        this.element.name = options.name;
        this.element.multiple = options.allowMultiple;
        this.element.readOnly = !options.allowRemove;
        this.element.noBrowse = !options.allowBrowse;
        this.element.noDrop = !options.allowDrop;
        this.element.noAttribution = true;
        const beforeRenderNode = this.element.EntryListView.beforeRenderNode;
        this.element.EntryListView = {
            drag: options.allowReorder,
            dragSafetyMargin: Infinity,
            beforeRenderNode: (node, data) => {
                const rendered = this.renderNode(node, data);
                if (rendered === false) return false;
                return beforeRenderNode(rendered, data);
            }
        };
        const UploadStore = createStoreExtension({
            name: 'EsupUploadStore',
            props: {parallel: 1, valueKey: ''},
            factory: () => ({
                storeEntry: (entry, task) => this.storeEntry(entry, task),
                releaseEntry: (value, entry) => this.releaseEntry(value, entry)
            })
        });
        const FileValidator = createValidatorExtension({
            name: 'EsupFileValidator', props: {},
            factory: () => ({validateEntry: entry => {
                if (entry.file && options.beforeAddFile(entry) === false) {
                    queueMicrotask(() => this.element.removeEntries(entry.id));
                }
                return null;
            }})
        });
        const extensions = [FileValidator];
        if (options.allowPaste) extensions.push(ClipboardSource);
        if (options.server) extensions.push(UploadStore);
        this.element.extensions = extensions;
        this.element.addEventListener('invalid', () => {
            queueMicrotask(() => this.element.shadowRoot.querySelector('button[data-browse]')?.focus());
        });
        this.loading = document.getElementById('es-filepond-loading-' + input.id);
        if (this.loading) {
            this.element.classList.add('d-none');
            input.classList.remove('d-none');
        }
        input.before(this.element);
        this.element.append(input);
        // Shadow DOM needs its own icon rules; reuse the application's existing icon font.
        const iconStyles = document.createElement('link');
        iconStyles.rel = 'stylesheet';
        iconStyles.href = '/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css' + new URL(import.meta.url).search;
        this.element.shadowRoot.querySelector('file-pond-entry-list').shadowRoot.append(iconStyles);
        this.initBrowseArea();
        const browser = this.element.shadowRoot.querySelector('input[type=file]');
        browser.id = 'es-filepond-browser-' + input.id;
        this.element.setAttribute('aria-labelledby', Array.from(input.labels || []).map(label => label.id).filter(Boolean).join(' '));
        this.subscriptions.push(this.element.on('insertEntry', entry => {
            const item = this.item(entry);
            options.onaddfile(null, item);
        }));
        this.subscriptions.push(this.element.on('removeEntry', ({entry}) => {
            const item = this.item(entry);
            options.onremovefile(null, item);
            this.items.delete(entry.id);
        }));
        this.subscriptions.push(this.element.on('updateEntries', entries => options.onupdatefiles(entries)));
        widgets.set(this.element, this);
        // Initial documents carry metadata and a storage value; they must never be downloaded or uploaded here.
        this.element.entries = options.files.map(source => ({
            src: source.source,
            name: source.options.file.name,
            size: source.options.file.size,
            type: source.options.file.type,
            origin: 'remote',
            meta: source.options.metadata,
            state: {'': source.source}
        }));
        queueMicrotask(() => options.oninit?.());
        if (this.loading) {
            requestAnimationFrame(() => {
                if (this.element.isConnected) this.reveal();
            });
        }
        this.destroy = this.destroy.bind(this);
    }

    reveal() {
        this.loading?.remove();
        this.loading = null;
        this.element.classList.remove('d-none');
    }

    initBrowseArea() {
        this.browseAbortController = new AbortController();
        const options = {signal: this.browseAbortController.signal};
        let pointerOrigin;
        let dragged = false;
        this.element.addEventListener('pointerdown', event => {
            pointerOrigin = {x: event.clientX, y: event.clientY};
            dragged = false;
        }, {...options, capture: true});
        this.element.shadowRoot.querySelector('file-pond-entry-list')
            .addEventListener('entrydragstart', () => { dragged = true; }, options);
        this.element.addEventListener('click', event => {
            if (this.element.noBrowse || this.element.readOnly || this.element.disabled || event.defaultPrevented || dragged) return;
            if (pointerOrigin && Math.hypot(event.clientX - pointerOrigin.x, event.clientY - pointerOrigin.y) > 5) return;
            const interactive = event.composedPath().some(node => node instanceof Element
                && node.matches('button, a, input, select, textarea, label, [data-browse], [role="button"], [contenteditable="true"]'));
            if (!interactive) this.element.browse();
        }, options);
    }

    item(entry) {
        let item = this.items.get(entry.id);
        if (!item) {
            item = {
                id: entry.id,
                origin: FileOrigin.INPUT,
                status: FileStatus.IDLE,
                getMetadata: key => this.element.findEntries(entry.id)?.meta?.[key],
                setMetadata: (key, value) => {
                    const current = this.element.findEntries(entry.id);
                    this.element.updateEntry(entry.id, {meta: {...current?.meta, [key]: value}});
                },
                abortProcessing: () => {
                    if (item.status === FileStatus.PROCESSING_QUEUED) item.status = FileStatus.IDLE;
                    this.updateState(entry.id, {abort: true});
                }
            };
            if (entry.origin === 'remote') item.origin = FileOrigin.LOCAL;
            this.items.set(entry.id, item);
        }
        item.file = entry.file;
        item.filename = entry.name;
        item.fileSize = entry.size;
        item.fileType = entry.type;
        item.serverId = entry.state[''];
        return item;
    }

    getFiles() {
        return this.element.currentEntries.map(entry => this.item(entry));
    }

    getFile(id) {
        if (id == null) return this.getFiles()[0];
        return this.getFiles().find(item => item.id === id);
    }

    async addFile(file, options = {}) {
        if (this.options.beforeAddFile({file}) === false) throw new Error();
        const ids = new Set(this.getFiles().map(item => item.id));
        this.element.insertEntries({src: file, file}, options.index);
        return this.getFiles().find(item => !ids.has(item.id));
    }

    addFiles(files) {
        return Promise.all(Array.from(files).map(file => this.addFile(file)));
    }

    async removeFile(id, options = {}) {
        const item = this.getFile(id);
        if (!item) return;
        if (options.revert !== false && await this.options.beforeRemoveFile(item) === false) return;
        const modal = this.element.closest('.modal.show');
        const restoreModalFocus = modal != null && document.activeElement === this.element;
        item.abortProcessing();
        this.element.removeEntries(item.id);
        if (restoreModalFocus && modal.isConnected && modal.classList.contains('show')) {
            modal.focus({preventScroll: true});
        }
    }

    removeFiles() {
        return Promise.all(this.getFiles().map(item => this.removeFile(item.id)));
    }

    async processFiles(files) {
        for (const item of files) item.status = FileStatus.PROCESSING_QUEUED;
        const processed = [];
        for (const item of files) {
            if (item.status !== FileStatus.PROCESSING_QUEUED) throw {aborted: true};
            await this.readyToStore(item.id);
            if (item.status !== FileStatus.PROCESSING_QUEUED) throw {aborted: true};
            await new Promise((resolve, reject) => {
                this.pending.set(item.id, {resolve, reject});
                this.updateState(item.id, {abort: false, store: null});
                this.updateState(item.id, {store: true});
            });
            processed.push(item);
        }
        return processed;
    }

    updateState(id, state) {
        this.element.updateEntry(id, {state});
    }

    readyToStore(id) {
        return new Promise((resolve, reject) => {
            let unsubscribe;
            const check = () => {
                const entry = this.element.findEntries(id);
                if (!entry) {
                    unsubscribe?.();
                    reject({aborted: true});
                    return;
                }
                const state = entry.extensionState.EsupUploadStore;
                if (state?.canStore === true && ['STORE_READY', 'STORE_ERROR', 'STORE_ABORT'].includes(state.status?.code)) {
                    unsubscribe?.();
                    resolve();
                }
            };
            unsubscribe = this.element.on('updateEntries', check);
            check();
        });
    }

    storeEntry(entry, {signal, onprogress}) {
        const item = this.item(entry);
        item.status = FileStatus.PROCESSING;
        this.options.onprocessfilestart(item);
        return new Promise((resolve, reject) => {
            let settled = false;
            const finish = (error, value) => {
                if (settled) return;
                settled = true;
                signal.removeEventListener('abort', abort);
                const pending = this.pending.get(item.id);
                this.pending.delete(item.id);
                if (error) {
                    item.status = FileStatus.IDLE;
                    if (error.aborted) this.options.onprocessfileabort(item);
                    else this.options.onprocessfile(error, item);
                    pending?.reject(error);
                    reject(error);
                } else {
                    item.status = FileStatus.PROCESSING_COMPLETE;
                    // Expose the result before the store extension writes it to entry.state.value.
                    item.serverId = value;
                    this.options.onprocessfile(null, item);
                    pending?.resolve(item);
                    resolve(value);
                }
            };
            const abort = () => {
                request?.abort();
                finish({aborted: true});
            };
            let request;
            signal.addEventListener('abort', abort, {once: true});
            request = this.options.server.process(this.options.name, entry.file, entry.meta,
                value => finish(null, value), error => finish(error),
                (lengthComputable, loaded, total) => onprogress({lengthComputable, loaded, total}),
                () => finish({aborted: true}));
        });
    }

    releaseEntry(value, entry) {
        return new Promise((resolve, reject) => {
            this.options.server.revert(value, () => {
                const item = this.item(entry);
                item.status = FileStatus.IDLE;
                this.options.onprocessfilerevert(item);
                resolve(true);
            }, reject);
        });
    }

    renderNode(node, data) {
        if (node.key === 'entry-info') {
            const iconClass = this.options.fileIconClass(this.item(data.entry));
            const color = iconClass.match(/text-([a-z]+)/)[1];
            return {...node, props: {...node.props,
                subattrs: {...node.props.subattrs, layout: 'row', style: 'align-items:center;gap:.5em'}
            }, children: [
                {key: 'es-file-type-icon', tag: 'i', attrs: {
                    class: iconClass, part: 'es-file-type-icon', 'aria-hidden': 'true',
                    style: 'flex-shrink:0;color:var(--bs-' + color + ',var(--bs-secondary-color))'
                }},
                {key: 'es-file-details', tag: 'element-stack', attrs: {
                    layout: 'split', style: 'flex:1;min-width:0'
                }, children: node.children}
            ]};
        }
        if (!['entry-load-state', 'entry-store-state'].includes(node.key)) return node;
        if (this.element.readOnly && node.key === 'entry-load-state') return false;
        const properties = {...node.props, states: node.props.states.map(state => ({...state,
            codes: [...state.codes], button: {...state.button, props: {...state.button.props}}
        }))};
        if (node.key === 'entry-load-state') {
            // Application entries are already loaded; retain the native remove control.
            const removable = properties.states.find(state => state.codes.includes(null));
            removable.codes.push('VALIDATION_IDLE', 'VALIDATION_COMPLETE', 'STORE_READY', 'STORE_IDLE', 'STORE_COMPLETE');
            removable.button.props.onclick = () => this.removeFile(data.entry.id);
            properties.states[0].button.props.onclick = () => this.updateState(data.entry.id, {abort: true});
        } else {
            for (const state of properties.states) {
                if (state.codes.includes('STORE_BUSY') || state.codes.includes('STORE_QUEUED')) {
                    state.button.props.onclick = () => this.updateState(data.entry.id, {abort: true});
                } else if (state.codes.includes('STORE_COMPLETE')) {
                    state.button.props.onclick = () => this.updateState(data.entry.id, {store: false});
                } else {
                    state.button.props.onclick = () => this.updateState(data.entry.id, {store: true});
                }
            }
            const uploadStatus = data.entry.extensionState.EsupUploadStore?.status?.code;
            if (!['STORE_BUSY', 'STORE_QUEUED'].includes(uploadStatus)) {
                // The wizard triggers uploads; the native idle control opens the application preview.
                const idle = properties.states[0];
                const item = this.item(data.entry);
                properties.states.unshift({
                    codes: [null, 'VALIDATION_IDLE', 'VALIDATION_COMPLETE', 'STORE_READY', 'STORE_IDLE', 'STORE_COMPLETE'],
                    button: {...idle.button, key: 'es-preview', props: {...idle.button.props,
                        icon: 'mediaFullscreen', title: this.options.previewLabel(item),
                        label: this.options.previewLabel(item),
                        onclick: () => this.options.onactivatefile(item)
                    }}
                });
            }
        }
        return {...node, props: properties};
    }

    restoreInput() {
        if (this.element.isConnected) this.element.before(this.input);
    }

    destroy() {
        this.browseAbortController.abort();
        this.getFiles().forEach(item => item.abortProcessing());
        this.pending.forEach(pending => pending.reject({aborted: true}));
        this.pending.clear();
        this.subscriptions.forEach(unsubscribe => unsubscribe());
        this.restoreInput();
        this.element.remove();
        widgets.delete(this.element);
    }
}
