import {setVisible, layoutSize} from "../../utils/DomGeometry.js?version=@resource.version@";
import {createSlimSelect} from "../../utils/SlimSelect.js?version=@resource.version@";
import {htmx} from "../../utils/Htmx.js?version=@resource.version@";
import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";
import {CsrfToken} from "../../../prototypes/CsrfToken.js?version=@resource.version@";
import {Nexu} from "../signrequests/Nexu.js?version=@resource.version@";

const MASS_SIGN_PREVIEW_DEBOUNCE_MS = 200;

// The first column in each list is the date to show at every screen width.
const filteredUserColumns = {
    toSign: ['updated', 'created', 'creator', 'workflow', 'participants'],
    signedByMe: ['ended', 'archive', 'creator', 'workflow'],
    refusedByMe: ['ended', 'creator', 'workflow'],
    pending: ['updated', 'participants', 'workflow', 'created'],
    completed: ['ended', 'archive', 'participants', 'workflow'],
    refused: ['ended', 'participants', 'workflow'],
    expired: ['ended', 'participants', 'workflow'],
    followByMe: ['updated', 'participants', 'creator', 'workflow'],
    sharedSign: ['updated', 'creator', 'participants', 'workflow'],
    hided: ['updated', 'creator', 'workflow'],
    empty: ['updated', 'created'],
    draft: ['updated', 'created', 'workflow', 'participants'],
    deleted: ['deleted', 'workflow']
};

const filteredColumnBreakpoints = {
    workflow: ['d-xxl-table-cell', 'd-lg-table-cell'],
    creator: ['es-d-xxxxl-table-cell', 'd-xl-table-cell'],
    archive: ['d-xxl-table-cell', 'd-lg-table-cell']
};

export class ListSignBooksUi {
    unviewedWarning(count) {
        const node = cloneTemplate('es-id-signbook-unviewed-template').firstElementChild;
        node.querySelector('[data-unviewed-count]').textContent = count;
        return node;
    }

    constructor(statusFilter, infiniteScrolling, csrf, mode, options = {}) {
        console.info("Starting list sign UI");
        this.mode = mode;
        this.signbooksPath = options.signbooksPath ?? `/${mode}/signbooks`;
        this.reportsDirtyStorageKey = `esup-signature.reports.unreadError.${document.body.dataset.esupUserId}`;
        try {
            if (window.sessionStorage.getItem(this.reportsDirtyStorageKey) === 'true') {
                this.markReportsDirty();
            }
        } catch { /* Storage is optional. */ }
        this.preferenceStorageKey = options.preferenceStorageKey ?? null;
        this.toggleSelector = options.toggleSelector ?? null;
        this.infiniteScrolling = Boolean(infiniteScrolling);
        this.infiniteScrolling = this.resolveInfiniteScrollingPreference();
        this.statusFilter = statusFilter ?? "";
        this.csrf = new CsrfToken(csrf);
        this.signRequestTable = document.querySelector("#es-id-sign-request-table");
        this.listSignRequestTable = document.querySelector('#es-id-list-sign-request-table');
        this.page = 0;
        this.launchMassSignButtonHide = true;
        this.rowHeight = null;
        this.certTypeInputs = Array.from(document.querySelectorAll("input[name='certType']"));
        this.isLoadingPage = false;
        this.initialLoadPending = true;
        this.massSignPreviewTimer = null;
        setVisible(document.querySelector("#es-id-password"), false);
        this.createNexuClient();
        const initialize = () => {
            this.initListeners();
            this.ensureSealCertificateSelection();
            if(this.infiniteScrolling) {
                this.detectEndDiv();
            } else {
                this.waitForHeaderStabilization().then(() => this.finishInitialLoading());
            }
        };
        if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', initialize, {once: true});
        else initialize();
        document.querySelector("#es-id-seal-choose")?.classList.add('d-none');
    }

    waitForHeaderStabilization() {
        return new Promise(resolve => {
            if (this.isHeaderReadyForDisplay()) {
                this.finishInitialLoadingAfterPaint(resolve);
                return;
            }

            let resolved = false;
            let intervalId = null;
            let timeoutId = null;

            const cleanup = () => {
                document.removeEventListener('globalUiReady', onGlobalUiReady);
                if (intervalId != null) {
                    window.clearInterval(intervalId);
                }
                if (timeoutId != null) {
                    window.clearTimeout(timeoutId);
                }
            };

            const finalize = () => {
                if (resolved) {
                    return;
                }
                resolved = true;
                cleanup();
                this.finishInitialLoadingAfterPaint(resolve);
            };

            const checkReadyState = () => {
                if (this.isHeaderReadyForDisplay()) {
                    finalize();
                }
            };

            const onGlobalUiReady = () => checkReadyState();

            document.addEventListener('globalUiReady', onGlobalUiReady);
            intervalId = window.setInterval(checkReadyState, 50);
            timeoutId = window.setTimeout(() => finalize(), 2500);
            checkReadyState();
        });
    }

    finishInitialLoadingAfterPaint(callback) {
        window.requestAnimationFrame(() => {
            window.requestAnimationFrame(() => callback());
        });
    }

    isHeaderReadyForDisplay() {
        return this.isGlobalUiReady() && this.areFilterWidgetsReady();
    }

    isGlobalUiReady() {
        return document.documentElement?.dataset.globalUiReady === 'true';
    }

    areFilterWidgetsReady() {
        return this.isFilterWidgetReady('#docTitleFilter')
            && this.isFilterWidgetReady('#workflowFilter')
            && this.isFilterWidgetReady('#es-id-creator-filter')
            && this.isFilterWidgetReady('#es-id-recipients-filter');
    }

    isFilterWidgetReady(selector) {
        const element = document.querySelector(selector);
        if (element == null) {
            return true;
        }

        if (element.classList.contains('auto-select-users')) {
            return element.slim != null;
        }

        if (element.classList.contains('es-slim-select-filter') || element.classList.contains('slim-select-filter-search') || element.classList.contains('es-slim-select')) {
            return element.slim != null || document.querySelector(selector + ' + .ss-main') != null;
        }

        return true;
    }

    finishInitialLoading() {
        if (!this.initialLoadPending) {
            return;
        }
        this.initialLoadPending = false;
        document.body?.classList.remove('signbooks-list-loading');
        this.listSignRequestTable?.setAttribute('aria-busy', 'false');
    }

    initListeners() {
        this.listenersController?.abort();
        this.listenersController = new AbortController();
        const options = {signal: this.listenersController.signal};
        this.initDisplayModeToggle();
        this.initTagColumns();
        document.querySelector("#refresh-certType")?.addEventListener('click', e => this.checkSignOptions(), options);
        this.certTypeInputs.forEach(input => input.addEventListener("change", e => this.checkAfterChangeSignType(), options));
        document.getElementById('es-id-mass-sign-modal-button')?.addEventListener('click', () => this.beginMassSign(), options);
        document.querySelector('#es-id-check-validate-sign-button-end')?.addEventListener('click', e => this.launchMassSign(), options);
        document.querySelector('#workflowFilter')?.addEventListener('change', e => this.buildUrlFilter(), options);
        this.initFilterSelect('#es-id-creator-filter');
        this.initFilterSelect('#es-id-recipients-filter', true);
        document.querySelector('#docTitleFilter')?.addEventListener('change', e => this.buildUrlFilter(), options);
        document.querySelector('#es-signbooks-status-filter')?.addEventListener('change', e => this.buildUrlFilter(), options);
        document.querySelector('#es-id-list-sign-request-table')?.addEventListener('change', event => {
            if (!event.target.matches('input[type="date"].es-sign-request-filter, [data-es-date-operator]')) return;
            if (event.target.hasAttribute('data-es-date-operator') && !event.target.closest('.input-group').querySelector('input[type="date"]').value) {
                return;
            }
            this.buildUrlFilter();
        }, options);
        document.querySelector('#es-id-delete-multiple-button')?.addEventListener("click", e => this.deleteMultiple(), options);
        document.querySelector('#es-id-restore-multiple-button')?.addEventListener("click", e => this.restoreMultiple(), options);
        document.querySelector('#es-id-menu-delete-multiple-button')?.addEventListener("click", e => this.deleteMultiple(), options);
        document.querySelector('#es-id-menu-restore-multiple-button')?.addEventListener("click", e => this.restoreMultiple(), options);
        document.querySelector('#es-id-download-multiple-button')?.addEventListener("click", e => this.downloadMultiple(), options);
        document.querySelector('#es-id-download-multiple-button-with-report')?.addEventListener("click", e => this.downloadMultipleWithReport(), options);
        document.querySelector('#es-id-menu-download-multiple-button')?.addEventListener("click", e => this.downloadMultiple(), options);
        document.querySelector('#es-id-menu-download-multiple-button-with-report')?.addEventListener("click", e => this.downloadMultipleWithReport(), options);
        this.bindInfiniteScrollListener();
        document.querySelector('#es-id-select-all-button')?.addEventListener("click", e => this.selectAllCheckboxes(), options);
        document.querySelector('#es-id-un-select-all-button')?.addEventListener("click", e => this.unSelectAllCheckboxes(), options);
        this.refreshListeners();
        document.addEventListener("massSign", e => this.updateWaitModal(e), options);
        document.addEventListener("sign", e => this.updateErrorWaitModal(e), options);
        const moreButton = document.getElementById("es-id-more-sign-request");
        if (moreButton) moreButton.esListSignBooksUi = this;
    }

    bindInfiniteScrollListener() {
        this.unbindInfiniteScrollListener();
        this.scrollController = new AbortController();
        this.listSignRequestTable?.addEventListener('scroll', e => this.detectEndDiv(e), {signal: this.scrollController.signal});
    }

    unbindInfiniteScrollListener() {
        this.scrollController?.abort();
    }

    initTagColumns() {
        const settings = document.getElementById('es-tag-columns-settings');
        if (settings == null) return;
        const userId = document.body.dataset.esupUserId;
        this.filteredUserView = this.mode === 'user' && Boolean(this.statusFilter) && this.statusFilter !== 'all';
        this.filteredColumns = null;
        this.tagColumnsStorageKey = `esup-signature.signbooks.tagColumns.${this.mode}.${userId}`;
        if (this.mode === 'user') {
            this.tagColumnsStorageKey = `esup-signature.signbooks.tagColumns.${userId}`;
            if (this.filteredUserView) {
                this.tagColumnsStorageKey += `.${this.statusFilter}`;
                if (Object.hasOwn(filteredUserColumns, this.statusFilter)) {
                    this.filteredColumns = filteredUserColumns[this.statusFilter];
                }
            }
        }
        this.columnVisibility = {};
        try {
            const stored = JSON.parse(window.localStorage.getItem(this.tagColumnsStorageKey));
            if (Array.isArray(stored)) {
                stored.forEach(id => this.columnVisibility[String(id)] = false);
            } else if (stored != null && typeof stored === 'object') {
                Object.entries(stored).forEach(([id, visible]) => {
                    if (typeof visible === 'boolean') this.columnVisibility[id] = visible;
                });
            }
        } catch { /* Storage is optional. */ }
        const columns = Array.from(settings.querySelectorAll('.es-column-visibility'), checkbox => {
            const id = checkbox.dataset.esColumnId;
            const header = document.getElementById(`es-column-header-${id}`);
            const filter = header?.querySelector('.es-sign-request-filter:enabled:not([data-es-date-operator])');
            return {checkbox, id, header, filter};
        });
        const syncCheckboxes = (reset = false) => {
            for (const {checkbox, id, header, filter} of columns) {
                if (this.filteredColumns && (id === 'title' || id === 'actions')) {
                    delete this.columnVisibility[id];
                    checkbox.checked = true;
                    checkbox.disabled = true;
                    continue;
                }
                header?.style.removeProperty('display');
                const defaultVisibility = this.getColumnDefaultVisibility(id, header)
                    ?? (header != null && window.getComputedStyle(header).display !== 'none');
                const showActiveFilter = !reset || !header?.hasAttribute('data-es-tag-column');
                checkbox.checked = (showActiveFilter && Boolean(filter?.value && filter.value !== 'all'))
                    || (this.columnVisibility[id] ?? defaultVisibility);
            }
        };
        syncCheckboxes();

        for (const {checkbox, id, filter} of columns) {
            if (checkbox.disabled) continue;
            checkbox.addEventListener('change', () => {
                this.columnVisibility[id] = checkbox.checked;
                try {
                    window.localStorage.setItem(this.tagColumnsStorageKey, JSON.stringify(this.columnVisibility));
                } catch { /* Storage is optional. */ }
                this.applyTagColumnVisibility();
                if (!checkbox.checked && filter?.value && filter.value !== 'all') {
                    if (filter.options != null) {
                        Array.from(filter.options).forEach(option => option.selected = false);
                    }
                    if (filter.name === 'statusFilter') {
                        filter.value = 'all';
                    } else {
                        filter.value = '';
                    }
                    this.buildUrlFilter();
                }
            });
        }
        document.getElementById('es-tag-columns-reset')?.addEventListener('click', () => {
            this.columnVisibility = {};
            try {
                window.localStorage.removeItem(this.tagColumnsStorageKey);
            } catch { /* Storage is optional. */ }
            syncCheckboxes(true);
            this.applyTagColumnVisibility();
        });
        document.querySelectorAll('select.es-tag-column-filter').forEach(select => {
            createSlimSelect({
                select: select,
                settings: {
                    placeholderText: select.dataset.placeholder,
                    allowDeselect: true,
                    closeOnSelect: true
                }
            });
            select.addEventListener('change', () => this.buildUrlFilter());
        });
        this.applyTagColumnVisibility();
    }

    getColumnDefaultVisibility(id, header) {
        if (!header) return null;
        if (header.hasAttribute('data-es-tag-column')) return false;
        if (!this.filteredColumns) return null;
        return ['selection', 'title', 'status', 'actions'].includes(id) || this.filteredColumns.includes(id);
    }

    applyTagColumnVisibility() {
        document.querySelectorAll('#es-tag-columns-settings .es-column-visibility').forEach(checkbox => {
            const id = checkbox.dataset.esColumnId;
            const header = document.getElementById(`es-column-header-${id}`);
            const defaultVisibility = this.getColumnDefaultVisibility(id, header);
            const hasPreference = Object.hasOwn(this.columnVisibility, id);
            const filter = header?.querySelector('.es-sign-request-filter:enabled:not([data-es-date-operator])');
            const activeFilter = filter?.value && filter.value !== 'all';
            document.querySelectorAll(`[data-es-column="${id}"]`).forEach(cell => {
                if (defaultVisibility && (id === this.filteredColumns[0] || id === 'status')) {
                    cell.classList.remove('d-none', 'd-md-table-cell', 'd-xxxl-table-cell');
                    cell.classList.add('d-table-cell');
                    if (cell === header) cell.classList.remove('text-nowrap');
                }
                if (defaultVisibility && Object.hasOwn(filteredColumnBreakpoints, id)) {
                    cell.classList.replace(...filteredColumnBreakpoints[id]);
                }
                if (!checkbox.checked && (hasPreference || defaultVisibility === false)) {
                    cell.style.setProperty('display', 'none', 'important');
                } else if (checkbox.checked && (activeFilter || (hasPreference && !defaultVisibility))) {
                    cell.style.setProperty('display', 'table-cell', 'important');
                } else {
                    cell.style.removeProperty('display');
                }
            });
        });
    }

    resolveInfiniteScrollingPreference() {
        const storedMode = this.getStoredDisplayMode();
        if (storedMode === 'infinite') {
            return true;
        }
        if (storedMode === 'pagination') {
            return false;
        }
        return this.infiniteScrolling;
    }

    getStoredDisplayMode() {
        if (this.preferenceStorageKey == null) {
            return null;
        }

        try {
            const storedMode = window.localStorage.getItem(this.preferenceStorageKey);
            if (storedMode === 'infinite' || storedMode === 'pagination') {
                return storedMode;
            }
        } catch (e) {
            console.debug('LocalStorage indisponible pour la préférence d’affichage des signbooks', e);
        }

        return null;
    }

    initDisplayModeToggle() {
        if (this.toggleSelector == null) {
            return;
        }

        const toggle = document.querySelector(this.toggleSelector);
        if (toggle == null) {
            return;
        }

        toggle.checked = this.infiniteScrolling;
        this.toggleController?.abort();
        this.toggleController = new AbortController();
        toggle.addEventListener('change', e => {
            this.changeDisplayMode(e.currentTarget.checked);
        }, {signal: this.toggleController.signal});
    }

    changeDisplayMode(infiniteScrolling) {
        this.persistDisplayModePreference(infiniteScrolling);
        this.navigateWithDisplayMode(infiniteScrolling);
    }

    persistDisplayModePreference(infiniteScrolling) {
        if (this.preferenceStorageKey == null) {
            return;
        }

        try {
            window.localStorage.setItem(this.preferenceStorageKey, infiniteScrolling ? 'infinite' : 'pagination');
        } catch (e) {
            console.debug('Impossible d’enregistrer la préférence d’affichage des signbooks', e);
        }
    }

    navigateWithDisplayMode(infiniteScrolling) {
        const currentParams = new URLSearchParams(window.location.search);
        currentParams.set('infiniteScrolling', String(infiniteScrolling));
        currentParams.delete('page');
        const queryString = currentParams.toString();
        const targetUrl = (this.signbooksPath ?? `/${this.mode}/signbooks`) + (queryString !== '' ? '?' + queryString : '');
        const currentUrl = window.location.pathname + window.location.search;

        if (targetUrl !== currentUrl) {
            window.location.href = targetUrl;
        }
    }

    bindFilterChange(select) {
        this.filterControllers ??= new Map();
        this.filterControllers.get(select)?.abort();
        const controller = new AbortController();
        this.filterControllers.set(select, controller);
        select.addEventListener('change', () => this.buildUrlFilter(), {signal: controller.signal});
    }

    initFilterSelect(selector, updatePlaceholder = false, remainingAttempts = 20) {
        let select = document.querySelector(selector);
        if (select == null) {
            return;
        }

        if (select.id === 'es-id-creator-filter' && select.dataset.esSearchUrl) {
            if (select.slim != null) return;
            let generation = 0;
            let creatorValue = select.value;
            const results = document.getElementById('es-creator-results');
            select.slim = createSlimSelect({
                select,
                settings: {
                    placeholderText: select.dataset.placeholder,
                    searchPlaceholder: select.dataset.esSearchPlaceholder,
                    closeOnSelect: true
                },
                events: {
                    afterChange: () => {
                        if (select.value !== creatorValue) {
                            creatorValue = select.value;
                            this.buildUrlFilter();
                        }
                    },
                    searchFilter: () => true,
                    search: async (search, selected, catalog) => {
                        const currentGeneration = ++generation;
                        if (search === '') return catalog;
                        if (search.trim().length < 3) throw globalThis.esupMessage('selectUser.minimumSearch');
                        await new Promise(resolve => window.setTimeout(resolve, 300));
                        if (generation !== currentGeneration) return [];
                        try {
                            await htmx.ajax('GET', select.dataset.esSearchUrl, {
                                source: results, target: results, swap: 'innerHTML',
                                values: {searchString: search, creatorFilter: select.value}
                            });
                        } catch (error) {
                            throw globalThis.esupMessage('selectUser.searching');
                        }
                        return Array.from(results.options, option => ({text: option.text, value: option.value, html: option.dataset.html}));
                    }
                }
            });
            return;
        }

        if (select.slim == null) {
            if (remainingAttempts > 0) {
                window.setTimeout(() => this.initFilterSelect(selector, updatePlaceholder, remainingAttempts - 1), 100);
            } else {
                this.bindFilterChange(select);
            }
            return;
        }

        this.bindFilterChange(select);

        const placeholder = select.getAttribute("data-placeholder");
        if (placeholder != null && select.slim.settings != null) {
            select.slim.settings.placeholderText = placeholder;
        }
        if (updatePlaceholder) {
            let placeholderElement = document.querySelector(selector + ' + div .ss-placeholder');
            if (placeholderElement != null && placeholder != null) {
                placeholderElement.textContent = placeholder;
            }
        }

        const previousAfterChange = select.slim.events?.afterChange;
        if (select.slim.events == null) {
            select.slim.events = {};
        }
        select.slim.events.afterChange = (...args) => {
            if (typeof previousAfterChange === 'function') {
                previousAfterChange(...args);
            }
            this.buildUrlFilter();
        };
    }

    checkSignOptions() {
        console.info("check sign options");
        this.ensureSealCertificateSelection();
        this.createNexuClient();
        this.certTypeInputs.find(input => input.checked || !input.matches(':disabled'))?.focus();
    }

    async createNexuClient() {
        const status = await Nexu.getDssClientStatus();
        if (status?.hasConnectedDssClient === true) {
            this.setNexuCertAvailability(true);
            return;
        }
        return new Nexu(null, null, null, null, null, null, null,
            available => this.setNexuCertAvailability(available));
    }

    setNexuCertAvailability(available) {
        this.certTypeInputs.filter(input => input.value === 'nexuCert').forEach(input => {
            input.dataset.modeAvailable = String(available);
            input.disabled = !available;
            const modeChoice = input.closest('.es-signature-mode-choice');
            modeChoice?.querySelectorAll('.es-signature-mode-level').forEach(level => level.hidden = !available);
            modeChoice?.querySelectorAll('.es-signature-mode-unavailable').forEach(label => label.hidden = available);
        });
    }

    ensureSealCertificateSelection() {
        const sealCertificatSelect = document.querySelector("#es-id-seal-certificat");
        if (sealCertificatSelect == null) {
            return;
        }

        const currentValue = sealCertificatSelect.value;
        if (currentValue != null && currentValue !== "") {
            return;
        }

        const firstOptionValue = sealCertificatSelect.options[0]?.value;
        if (firstOptionValue != null && firstOptionValue !== "") {
            sealCertificatSelect.value = firstOptionValue;
        }
    }

    checkAfterChangeSignType() {
        if (this.massSignIds) this.previewMassSign(this.massSignIds, MASS_SIGN_PREVIEW_DEBOUNCE_MS);
        let value = this.certTypeInputs.find(input => input.checked)?.value;
        setVisible(document.querySelector("#es-id-alert-sign-present"), false);
        if(value === "userCert") {
            setVisible(document.querySelector("#es-id-password"), true);
        } else {
            setVisible(document.querySelector("#es-id-password"), false);
        }
        if(value === "nexuCert") {
            document.querySelector("#nexuCheck")?.classList.remove('d-none');
        } else {
            document.querySelector("#nexuCheck")?.classList.add('d-none');
        }
        if(value === "imageStamp") {
            setVisible(document.querySelector("#es-id-alert-sign-present"), true);
        }
        if(value === "sealCert") {
            this.ensureSealCertificateSelection();
            document.querySelector("#es-id-seal-choose")?.classList.remove('d-none');
        } else {
            document.querySelector("#es-id-seal-choose")?.classList.add('d-none');
        }
    }

    refreshListeners() {
        this.rowsController?.abort();
        this.rowsController = new AbortController();
        const options = {signal: this.rowsController.signal};
        document.querySelectorAll('.sign-requests-ids').forEach(input =>
            input.addEventListener('change', () => this.checkNbCheckboxes(), options));
        this.listSignRequestTable?.querySelectorAll('.es-clickable-row').forEach(row => {
            row.addEventListener('click', e => {
                if (e.target.closest('.no-row-navigation, .es-participant-step-select, .es-participant-step-select-ui, .ss-main, .ss-content')) return;
                const url = row.closest('tr').getAttribute('data-href');
                if (e.ctrlKey || e.metaKey) window.open(url, '_blank');
                else window.location.href = url;
            }, options);
        });
        this.initParticipantStepSelects();
        document.querySelectorAll("button[id^='menu-toggle']").forEach(button => {
            button.addEventListener('click', () => {
                document.querySelectorAll("div[id^='menu-']").forEach(menu => {
                    bootstrap.Collapse.getOrCreateInstance(menu, {toggle: false}).hide();
                });
            }, options);
        });
        document.querySelectorAll("div[id^='menu-']").forEach(menu => {
            menu.addEventListener('shown.bs.collapse', () => {
                const id = menu.id.split('-')[1];
                const button = document.getElementById('menu-toggle_' + id);
                const container = this.listSignRequestTable;
                if (button && container && layoutSize(container, 'height') < button.getBoundingClientRect().top + window.scrollY) {
                    container.scrollTop += 150;
                }
            }, options);
        });
    }

    initParticipantStepSelects() {
        if (typeof SlimSelect === 'undefined') {
            return;
        }

        document.querySelectorAll('select.es-participant-step-select').forEach(select => {
            if (select.dataset.participantStepInit === 'true' || select.id == null || select.id === '') {
                return;
            }

            const initialSelectedValue = Array.from(select.options).find(option => option.selected)?.value
                || Array.from(select.options)[0]?.value
                || '';

            const slimData = Array.from(select.options).map(option => ({
                text: option.text,
                value: option.value,
                html: this.renderParticipantStepOption(option),
                selected: option.selected || false,
                disabled: option.disabled || false,
                placeholder: option.dataset.placeholder === 'true'
            }));

            const slim = createSlimSelect({
                select: '#' + select.id,
                data: slimData,
                settings: {
                    showSearch: false,
                    searchHighlight: false,
                    closeOnSelect: true,
                    allowDeselect: false,
                },
                events: {
                    afterChange: newValue => {
                        const selectedValue = Array.isArray(newValue) && newValue.length > 0
                            ? (typeof newValue[0] === 'string' ? newValue[0] : newValue[0]?.value)
                            : null;
                        if (selectedValue != null && selectedValue !== select.dataset.readonlyValue) {
                            window.requestAnimationFrame(() => {
                                slim.setSelected(select.dataset.readonlyValue);
                            });
                        }
                    }
                },
            });

            select.dataset.readonlyValue = initialSelectedValue;
            select.dataset.participantStepInit = 'true';
            const slimContainer = select.nextElementSibling;
            if (slimContainer?.matches('.ss-main')) {
                slimContainer.classList.add('es-participant-step-select-ui', 'participant-step-select-readonly');
            }
        });
    }

    renderParticipantStepOption(option) {
        const node = cloneTemplate('es-id-participant-step-template').firstElementChild;
        const current = option.dataset.currentStep === 'true';
        node.classList.toggle('es-participant-step-option-current', current);
        const badge = node.querySelector('.es-participant-step-badge');
        badge.classList.toggle('es-participant-step-badge-current', current);
        badge.textContent = option.dataset.stepNumber || option.value || '';
        node.querySelector('.es-participant-step-users').textContent = option.dataset.summary || option.text || '';
        const status = node.querySelector('.es-participant-step-status-icon');
        if (option.dataset.statusIcon) {
            status.className += ' ' + option.dataset.statusIcon;
            status.title = option.dataset.statusTitle || '';
        } else status.remove();
        const levelIcons = {
            simple: 'fi-rr-attribution-pencil',
            advanced: 'fi-rr-seal',
            digital: 'fi-rr-seal',
            qualified: 'fi-rr-badge-check'
        };
        for (const level of (option.dataset.signLevels || '').split(',')) {
            if (Object.hasOwn(levelIcons, level)) {
                const icon = document.createElement('i');
                icon.className = 'fi es-participant-step-level-icon text-success ' + levelIcons[level];
                icon.title = option.dataset['level' + level.charAt(0).toUpperCase() + level.slice(1)] || '';
                icon.setAttribute('role', 'img');
                icon.setAttribute('aria-label', icon.title);
                if (status.parentNode === node) {
                    node.insertBefore(icon, status);
                } else {
                    node.append(icon);
                }
            }
        }
        return node.outerHTML;
    }

    hasMassSignableSelection(checkboxes) {
        for (let i = 0; i < checkboxes.length; i++) {
            let checkbox = checkboxes[i];
            if (checkbox.getAttribute("data-es-signrequest-status") === 'pending' && checkbox.getAttribute("data-es-signrequest-deleted") !== 'true') {
                return true;
            }
        }

        return false;
    }

    hasRestorableSelection(checkboxes) {
        for (let i = 0; i < checkboxes.length; i++) {
            if (checkboxes[i].getAttribute("data-es-signrequest-deleted") === 'true') {
                return true;
            }
        }

        return false;
    }

    checkNbCheckboxes() {
        let idDom = document.querySelectorAll('.sign-requests-ids:checked');
        document.querySelector('#es-id-selection-actions-hint')?.classList.toggle('d-none', idDom.length > 0);
        if (idDom.length > 0) {
            document.querySelector('#es-id-delete-multiple-button')?.classList.remove('d-none');
            document.querySelector('#es-id-download-multiple-button')?.classList.remove('d-none');
            document.querySelector('#es-id-download-multiple-button-with-report')?.classList.remove('d-none');
            document.querySelector('#es-id-menu-delete-multiple-button')?.classList.remove('d-none');
            document.querySelector('#es-id-menu-download-multiple-button')?.classList.remove('d-none');
            document.querySelector('#es-id-menu-download-multiple-button-with-report')?.classList.remove('d-none');
        } else {
            document.querySelector('#es-id-delete-multiple-button')?.classList.add('d-none');
            document.querySelector('#es-id-download-multiple-button')?.classList.add('d-none');
            document.querySelector('#es-id-download-multiple-button-with-report')?.classList.add('d-none');
            document.querySelector('#es-id-menu-delete-multiple-button')?.classList.add('d-none');
            document.querySelector('#es-id-menu-download-multiple-button')?.classList.add('d-none');
            document.querySelector('#es-id-menu-download-multiple-button-with-report')?.classList.add('d-none');
        }

        if (this.hasRestorableSelection(idDom)) {
            document.querySelector('#es-id-restore-multiple-button')?.classList.remove('d-none');
            document.querySelector('#es-id-menu-restore-multiple-button')?.classList.remove('d-none');
        } else {
            document.querySelector('#es-id-restore-multiple-button')?.classList.add('d-none');
            document.querySelector('#es-id-menu-restore-multiple-button')?.classList.add('d-none');
        }

        const shouldShowMassSignButton = idDom.length > 1 && (this.statusFilter !== 'deleted' || this.hasMassSignableSelection(idDom));
        if (shouldShowMassSignButton && this.launchMassSignButtonHide) {
            document.querySelector('#es-id-mass-sign-modal-button')?.classList.remove('d-none');
            this.launchMassSignButtonHide = false;
        } else if (!shouldShowMassSignButton && !this.launchMassSignButtonHide) {
            document.querySelector('#es-id-mass-sign-modal-button')?.classList.add('d-none');
            this.launchMassSignButtonHide = true;
        }
    }

    selectAllCheckboxes() {
        document.querySelectorAll("input[name^='ids']").forEach(input => {
            input.checked = true;
            input.dispatchEvent(new Event('change', {bubbles: true}));
        });
    }

    unSelectAllCheckboxes() {
        document.querySelectorAll("input[name^='ids']").forEach(input => {
            input.checked = false;
            input.dispatchEvent(new Event('change', {bubbles: true}));
        });
    }

    detectEndDiv(e) {
        if ( e== null || (e.target.scrollTop + e.target.clientHeight + 1 >= e.target.scrollHeight && (this.infiniteScrolling != null && this.infiniteScrolling))) {
            this.addToPage();
        }
    }

    deleteMultiple() {
        const ids = Array.from(document.querySelectorAll("input[name='ids[]']:checked"), input => input.dataset.esSignbookId);

        if(ids.length > 0) {
            let self = this;
            const confirmationTemplate = document.getElementById('es-id-signbook-delete-confirm-template');
            esupDialog.confirm({
                title: confirmationTemplate.dataset.title,
                message: cloneTemplate('es-id-signbook-delete-confirm-template').firstElementChild,
                relatedTarget: document.activeElement,
                dialogType: 'delete',
                titleId: 'es-id-signbook-delete-confirm-title',
                callback: async function(result) {
                    if(result) {
                        const progressDialog = esupDialog.dialog({
                            closeButton: false,
                            dialogType: 'progress',
                            title: document.getElementById('es-id-signbook-delete-progress-template').dataset.title,
                            message: cloneTemplate('es-id-signbook-delete-progress-template').firstElementChild
                        });
                        try {
                            const response = await fetch("/" + self.mode + "/signbooks/delete-multiple?" + self.csrf.parameterName + "=" + self.csrf.token, {
                                method: 'POST',
                                headers: {
                                    'X-Requested-With': 'XMLHttpRequest',
                                    Accept: 'application/json',
                                    'Content-Type': "application/json"
                                },
                                body: JSON.stringify(ids)
                            });
                            if (!response.ok) {
                                throw new Error(`HTTP ${response.status}`);
                            }
                            location.reload();
                        } catch (error) {
                            console.debug('Request failed', error);
                            self.showBulkActionError(progressDialog, 'dialog.message.deleteMultipleFailed');
                        }
                    }
                }
            });
        }
    }

    restoreMultiple() {
        const ids = Array.from(document.querySelectorAll("input[name='ids[]']:checked"))
            .filter(input => input.dataset.esSignrequestDeleted === 'true')
            .map(input => input.dataset.esSignbookId);

        if(ids.length > 0) {
            let self = this;
            esupDialog.confirm({
                dialogType: 'restore',
                message: globalThis.esupMessage('dialog.message.restoreSelection'),
                callback: async function(result) {
                    if(result) {
                        const progressDialog = esupDialog.dialog({
                            closeButton: false,
                            dialogType: 'progress',
                            title: document.getElementById('es-id-signbook-restore-progress-template').dataset.title,
                            message: cloneTemplate('es-id-signbook-restore-progress-template').firstElementChild
                        });
                        try {
                            const response = await fetch("/" + self.mode + "/signbooks/restore-multiple?" + self.csrf.parameterName + "=" + self.csrf.token, {
                                method: 'POST',
                                headers: {
                                    'X-Requested-With': 'XMLHttpRequest',
                                    Accept: 'application/json',
                                    'Content-Type': "application/json"
                                },
                                body: JSON.stringify(ids)
                            });
                            if (!response.ok) {
                                throw new Error(`HTTP ${response.status}`);
                            }
                            location.reload();
                        } catch (error) {
                            console.debug('Request failed', error);
                            self.showBulkActionError(progressDialog, 'dialog.message.restoreMultipleFailed');
                        }
                    }
                }
            });
        }
    }

    showBulkActionError(progressDialog, messageKey) {
        progressDialog.addEventListener('hidden.bs.modal', () => {
            esupDialog.alert({
                dialogType: 'error',
                message: globalThis.esupMessage(messageKey)
            });
        }, {once: true});
        progressDialog.dismiss();
    }

    async downloadMultiple() {
        console.info("launch download multiple");
        const ids = Array.from(document.querySelectorAll("input[name='ids[]']:checked"), input => input.dataset.esSignbookId);
        if (ids.length > 0) {
            try {
                const response = await fetch(`/${this.mode}/signbooks/download-multiple?ids=${ids}`);
                if (!response.ok) {
                    const data = await response.json();
                    throw new Error(data.text || `HTTP ${response.status}`);
                }
                const blob = await response.blob();
                const filename = this.extractFilenameFromHeader(response);
                const url = window.URL.createObjectURL(blob);
                const a = document.createElement('a');
                a.href = url;
                a.download = filename;
                document.body.appendChild(a);
                a.click();
                a.remove();
                window.URL.revokeObjectURL(url);
            } catch (error) {
                esupDialog.alert({dialogType: 'error', message: error.message});
            }
        }
    }

    extractFilenameFromHeader(response) {
        const contentDisposition = response.headers.get('content-disposition');
        if (contentDisposition) {
            const matches = contentDisposition.match(/filename[^;=\n]*=(['"]*)(.*?)\1(?:;|$)/);
            if (matches && matches[2]) {
                return matches[2];
            }
        }
        return 'documents.zip'; // fallback
    }

    downloadMultipleWithReport() {
        console.info("launch download multiple");
        const ids = Array.from(document.querySelectorAll("input[name='ids[]']:checked"), input => input.dataset.esSignbookId);
        if (ids.length > 0) {
            const a = document.createElement("a");
            a.href = `/${this.mode}/signbooks/download-multiple-with-report?ids=${ids}`;
            a.download = "";
            document.body.appendChild(a);
            a.click();
            a.remove();
        }
    }

    addToPage() {
        if (this.isLoadingPage) return;
        const button = document.getElementById('es-id-more-sign-request');
        if (!button) return;
        button.esListSignBooksUi = this;
        // Modules can run before HTMX's deferred initialization has processed the page.
        htmx.process(button);
        htmx.trigger(button, 'es-next-page');
    }

    preparePageRequest(ctx, event) {
        if (this.isLoadingPage) { event.preventDefault(); return; }
        ctx.listSignBooksUi = this;
        ctx.previousRows = this.signRequestTable.children.length;
        this.isLoadingPage = true;
        const query = new URLSearchParams(window.location.search);
        for (const key of new Set(query.keys())) {
            if (/^(statusFilter|recipientsFilter|workflowFilter|docTitleFilter|creatorFilter|dateFilter|dateOperator|sort|(end|update|delete)Date(Filter|Operator))$/.test(key) ||
                key.startsWith('tagFilter.') || (this.mode === 'manage' && key === 'hided')) {
                ctx.request.body.delete(key);
                for (const value of query.getAll(key)) {
                    ctx.request.body.append(key, value);
                }
            }
        }
        ctx.request.body.set('page', this.page);
        ctx.request.body.set('size', 15);
        setVisible(document.querySelector('#es-id-loader'), true);
    }

    initializeLoadedPage(ctx) {
        if (!ctx.response?.raw.ok || ctx.error) return;
        this.applyTagColumnVisibility();
        if (this.signRequestTable.children.length > ctx.previousRows) {
            this.unbindInfiniteScrollListener();
            this.listSignRequestTable.classList.add("es-wait");
            this.page++;
            document.dispatchEvent(new Event('refreshClickableTd'));
            this.listSignRequestTable.classList.remove("es-wait");
            this.refreshListeners();
            this.bindInfiniteScrollListener();
        } else {
            this.unbindInfiniteScrollListener();
            this.signRequestTable.parentElement.querySelectorAll(':scope > tfoot').forEach(footer => footer.remove());
        }
    }

    finishPageRequest(ctx) {
        if (!ctx.response?.raw.ok || ctx.error) console.debug('Unable to load signbooks page', ctx.error);
        setVisible(document.querySelector('#es-id-loader'), false);
        this.isLoadingPage = false;
        if (this.initialLoadPending) window.requestAnimationFrame(() => this.finishInitialLoading());
    }

    buildUrlFilter() {
        let currentParams = new URLSearchParams(window.location.search);
        let filters = document.querySelectorAll('select.es-sign-request-filter:enabled');
        for (let i = 0 ; i < filters.length ; i++) {
            const name = filters[i].getAttribute('name') ?? filters[i].getAttribute('id');
            const value = filters[i].value;
            // The placeholder preserves views selected in the sidebar, such as requests to sign.
            if (name !== 'statusFilter' || value) {
                currentParams.set(name, value);
            }
        }
        filters = document.querySelectorAll('input.es-sign-request-filter:enabled');
        for (let i = 0 ; i < filters.length ; i++) {
            currentParams.set(filters[i].getAttribute('name') ?? filters[i].getAttribute('id'), filters[i].value);
        }

        if (!this.hasEffectiveFilterChange(currentParams)) {
            return;
        }

        currentParams.delete('page');
        const queryString = currentParams.toString();
        const targetUrl = (this.signbooksPath ?? `/${this.mode}/signbooks`) + (queryString !== "" ? "?" + queryString : "");
        const currentUrl = window.location.pathname + window.location.search;
        if (targetUrl !== currentUrl) {
            document.location.href = targetUrl;
        }
    }

    hasEffectiveFilterChange(targetParams) {
        const currentParams = new URLSearchParams(window.location.search);
        const filterNames = new Set();
        document.querySelectorAll('.es-sign-request-filter:enabled').forEach(input => {
            const filterName = input.getAttribute('name') ?? input.getAttribute('id');
            if (filterName != null && filterName !== '') filterNames.add(filterName);
        });

        for (const filterName of filterNames) {
            if (this.normalizeFilterValue(currentParams.get(filterName), filterName) !== this.normalizeFilterValue(targetParams.get(filterName), filterName)) {
                return true;
            }
        }

        return false;
    }

    normalizeFilterValue(value, name) {
        if (/^(dateOperator|(end|update|delete)DateOperator)$/.test(name) && value === 'equal') {
            return '';
        }
        if (value == null || value === '' || value === 'all' || value === '%') {
            return '';
        }
        return value;
    }

    async launchMassSign() {
        const source = document.getElementById('es-id-mass-sign-preview-source');
        const mode = this.certTypeInputs.find(input => input.checked && !input.disabled)?.value;
        if (source?.esPreviewPending || !mode || mode !== this.massSignPreviewMode || !this.massSignValidIds?.length) return;
        const ids = [...this.massSignValidIds];
        document.getElementById('es-id-check-validate-sign-button-end').disabled = true;
        const modalElement = document.getElementById('es-id-signature-panel-host');
        await source.esPreviewShown;
        await new Promise(resolve => {
            modalElement.addEventListener('hidden.bs.modal', resolve, {once: true});
            bootstrap.Modal.getOrCreateInstance(modalElement).hide();
        });
        await this.massSign(ids);
    }

    beginMassSign() {
        let signRequestIds = document.querySelectorAll('.sign-requests-ids:checked');
        let ids = [];
        let nbNotViewed = 0;
        for (let i = 0; i < signRequestIds.length ; i++) {
            let checkbox = signRequestIds[i];
            ids.push(checkbox.value);
            if(checkbox.getAttribute("data-es-viewed") === 'false') {
                nbNotViewed++;
            }
        }
        let self = this;
        if(ids.length > 0) {
            if(nbNotViewed > 0) {
                let confirmed = false;
                esupDialog.confirm({
                    dialogType: 'warning',
                    message: this.unviewedWarning(nbNotViewed),
                    buttons: {
                        confirm: {
                            label: globalThis.esupMessage('dialog.action.sign'),
                            className: 'btn-success'
                        }
                    },
                    callback: result => { confirmed = result; },
                    onHidden: () => {
                        if (confirmed) self.openMassSign(ids);
                    }
                });
            } else {
                self.openMassSign(ids);
            }
        } else {
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.noSignableRequests')});
        }
    }

    async openMassSign(ids) {
        const modalElement = document.getElementById('es-id-signature-panel-host');
        if (modalElement.classList.contains('show')) return;
        const source = document.getElementById('es-id-mass-sign-preview-source');
        await source.esPreviewClosed;
        this.massSignIds = ids;
        const preview = document.getElementById('es-id-mass-sign-preview-dialog');
        const body = document.getElementById('es-id-signature-panel-body');
        if (!document.getElementById('es-id-mass-sign-options')) {
            const options = document.createElement('section');
            options.id = 'es-id-mass-sign-options';
            options.append(...body.childNodes);
            body.append(options);
        }
        body.style.removeProperty('overflow-y');
        body.classList.add('d-flex', 'flex-column', 'flex-lg-row', 'gap-3');
        modalElement.querySelector('.modal-dialog').classList.add('modal-xl', 'modal-dialog-scrollable');
        body.append(preview);
        preview.hidden = false;
        source.esPreviewShown = new Promise(resolve => {
            modalElement.addEventListener('shown.bs.modal', resolve, {once: true});
            bootstrap.Modal.getOrCreateInstance(modalElement).show();
        });
        source.esPreviewClosed = new Promise(resolve => {
            modalElement.addEventListener('hidden.bs.modal', () => {
                window.clearTimeout(this.massSignPreviewTimer);
                this.massSignPreviewTimer = null;
                this.massSignIds = null;
                this.massSignValidIds = [];
                source.esMassSignPreviewRequest = null;
                source.esPreviewPending = false;
                htmx.trigger(source, 'htmx:abort');
                document.getElementById('es-id-mass-sign-preview-content').setAttribute('aria-busy', 'false');
                document.getElementById('es-id-mass-sign-preview-loading').hidden = true;
                resolve();
            }, {once: true});
        });
        this.previewMassSign(ids);
    }

    previewMassSign(ids, delay = 0) {
        const source = document.getElementById('es-id-mass-sign-preview-source');
        if (!source) return;
        window.clearTimeout(this.massSignPreviewTimer);
        this.massSignValidIds = [];
        this.massSignPreviewMode = null;
        document.getElementById('es-id-check-validate-sign-button-end').disabled = true;
        const content = document.getElementById('es-id-mass-sign-preview-content');
        const loading = document.getElementById('es-id-mass-sign-preview-loading');
        const wasPending = source.esPreviewPending;
        const request = {
            ids,
            signWith: this.certTypeInputs.find(input => input.checked && !input.disabled)?.value
        };
        source.esMassSignPreviewUi = this;
        source.esMassSignPreviewRequest = request;
        source.esPreviewPending = true;
        content.setAttribute('aria-busy', 'true');
        loading.replaceChildren(cloneTemplate('es-id-mass-sign-preview-loading-template'));
        loading.classList.remove('text-danger');
        loading.hidden = false;
        if (wasPending) htmx.trigger(source, 'htmx:abort');

        const triggerPreview = () => {
            this.massSignPreviewTimer = null;
            if (source.esMassSignPreviewRequest !== request || !this.massSignIds) return;
            htmx.process(source);
            htmx.trigger(source, 'es-mass-preview');
        };

        if (delay > 0) {
            this.massSignPreviewTimer = window.setTimeout(triggerPreview, delay);
        } else {
            triggerPreview();
        }
    }

    bindMassSignPreview(request) {
        if (request !== document.getElementById('es-id-mass-sign-preview-source').esMassSignPreviewRequest) return;
        const body = document.getElementById('es-id-mass-sign-preview-body');
        if (request.signWith) {
            this.massSignValidIds = body?.dataset.esIds?.split(',').filter(Boolean) || [];
        }
        this.massSignPreviewMode = request.signWith;
        document.getElementById('es-id-check-validate-sign-button-end').disabled = !this.massSignValidIds.length;
    }

    async massSign(ids) {
        const returnUrl = window.location.pathname + window.location.search + window.location.hash;
        const waitModal = document.getElementById('es-id-wait');
        const modal = bootstrap.Modal.getOrCreateInstance(waitModal, {backdrop: 'static', keyboard: false});
        const shown = new Promise(resolve => {
            waitModal.addEventListener('shown.bs.modal', resolve, {once: true});
            modal.show();
        });
        let errorMessage;
        try {
            this.ensureSealCertificateSelection();
            const params = {
                ids: JSON.stringify(ids),
                signWith: this.certTypeInputs.find(input => input.checked)?.value,
                password: document.getElementById('es-id-password')?.value,
                sealCertificat: document.getElementById('es-id-seal-certificat')?.value
            };
            this.reset();
            const response = await fetch('/' + this.mode + '/signbooks/mass-sign?' + this.csrf.parameterName + '=' + this.csrf.token, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                },
                body: new URLSearchParams(Object.entries(params).map(([key, value]) => [key, value ?? '']))
            });
            const responseText = (await response.text()).trim();
            if (response.status === 500 && responseText === 'initNexu') {
                const navigation = new URLSearchParams({ids: ids.join(','), returnUrl});
                document.location.href = '/nexu-sign/start?' + navigation.toString();
                return;
            }
            if (!response.ok) {
                if (response.status === 500 && response.headers.get('Content-Type')?.startsWith('text/plain')) {
                    errorMessage = responseText;
                }
                throw new Error(`HTTP ${response.status}`);
            }
            document.location.reload();
        } catch (error) {
            this.markReportsDirty();
            const fallback = globalThis.esupMessage('report.massSign.error');
            if (!errorMessage) {
                errorMessage = fallback;
            }
        } finally {
            await shown;
            await new Promise(resolve => {
                waitModal.addEventListener('hidden.bs.modal', resolve, {once: true});
                modal.hide();
            });
        }
        if (errorMessage) {
            const message = document.createElement('span');
            message.textContent = errorMessage;
            esupDialog.alert({dialogType: 'error', message});
        }
    }

    markReportsDirty() {
        const indicator = document.getElementById('es-id-signbooks-reports-dirty');
        if (indicator) {
            indicator.hidden = false;
        }
        try {
            window.sessionStorage.setItem(this.reportsDirtyStorageKey, 'true');
        } catch { /* Storage is optional. */ }
    }

    updateWaitModal(e) {
        console.info("update wait modal");
        let message = e.detail
        console.info(message);
        this.percent = this.percent + 1;
        let bar = document.querySelector("#bar");
        let barText = document.querySelector("#es-id-bar-text");
        if(message.type === "end") {
            console.info("mass-sign end");
            let cloneBarText = barText.cloneNode(true);
            cloneBarText.removeAttribute("id");
            barText.after(cloneBarText);
            cloneBarText.before(cloneTemplate('es-id-break-template'));
            bar?.classList.remove("progress-bar-animated");
            barText.innerHTML = message.text;
            if (bar) bar.style.width = "100%";
            setVisible(document.querySelector("#es-id-signbooks-reload"), true);
            setVisible(document.querySelector("#es-id-signbooks-reports"), true);
        } else if(message.type === "nextSuccess") {
            let cloneBarText = barText.cloneNode(true);
            cloneBarText.removeAttribute("id");
            cloneBarText.style.color = "var(--bs-green)";
            barText.after(cloneBarText);
            cloneBarText.before(cloneTemplate('es-id-break-template'));
        } else if(message.type === "nextError") {
            this.markReportsDirty();
            let cloneBarText = barText.cloneNode(true);
            cloneBarText.removeAttribute("id");
            cloneBarText.style.color = "var(--bs-red)";
            barText.after(cloneBarText);
            barText.style.color = "var(--bs-red)";
            cloneBarText.before(cloneTemplate('es-id-break-template'));
            if(message.text !== "") {
                cloneBarText.innerHTML = message.text;
            }
        } else {
            console.debug("debug - " + "update bar");
            if (bar) bar.style.display = "block";
            if (bar) bar.style.width = this.percent + "%";
            barText.innerHTML = message.text;
        }
    }

    updateErrorWaitModal(e) {
        console.info("update wait modal");
        let message = e.detail
        console.info(message);
        this.percent = this.percent + 1;
        let barText = document.querySelector("#es-id-bar-text");
        if(message.type === "sign_system_error" || message.type === "not_authorized") {
            console.error("sign error : system error");
            let cloneBarText = barText.cloneNode(true);
            cloneBarText.removeAttribute("id");
            cloneBarText.style.color = "var(--bs-red)";
            barText.after(cloneBarText);
            cloneBarText.before(cloneTemplate('es-id-break-template'));
            cloneBarText.innerHTML = message.text;
        }
    }

    reset() {
        this.percent = 0;
        setVisible(document.querySelector("#passwordError"), false);
        setVisible(document.querySelector("#es-id-sign-error"), false);
        setVisible(document.querySelector("#es-id-signbooks-reload"), false);
        setVisible(document.querySelector("#es-id-signbooks-reports"), false);
        let bar = document.querySelector("#bar");
        setVisible(bar, false);
        bar?.classList.add("progress-bar-animated");
    }

}

document.addEventListener('htmx:config:request', event => {
    const ctx = event.detail.ctx;
    ctx.sourceElement.esListSignBooksUi?.preparePageRequest(ctx, event);
});
document.addEventListener('htmx:after:swap', event => {
    const ctx = event.detail.ctx;
    ctx.listSignBooksUi?.initializeLoadedPage(ctx);
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    ctx.listSignBooksUi?.finishPageRequest(ctx);
});

document.addEventListener('htmx:config:request', event => {
    const ctx = event.detail.ctx;
    if (!ctx.sourceElement.esMassSignPreviewUi) return;
    ctx.massSignPreviewUi = ctx.sourceElement.esMassSignPreviewUi;
    const request = ctx.sourceElement.esMassSignPreviewRequest;
    ctx.massSignPreviewRequest = request;
    ctx.request.body.set('ids', JSON.stringify(request.ids));
    ctx.request.body.set('signWith', request.signWith || '');
});
document.addEventListener('htmx:after:swap', event => {
    const ctx = event.detail.ctx;
    if (ctx.massSignPreviewUi && ctx.response?.raw.ok && !ctx.error) {
        ctx.massSignPreviewUi.bindMassSignPreview(ctx.massSignPreviewRequest);
    }
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    if (!ctx.massSignPreviewUi || ctx.massSignPreviewRequest !== ctx.sourceElement.esMassSignPreviewRequest) return;
    ctx.sourceElement.esPreviewPending = false;
    const content = document.getElementById('es-id-mass-sign-preview-content');
    const loading = document.getElementById('es-id-mass-sign-preview-loading');
    content.setAttribute('aria-busy', 'false');
    if (!ctx.response?.raw.ok || ctx.error || ctx.status !== 'swapped') {
        loading.textContent = globalThis.esupMessage('report.massSign.error');
        loading.classList.add('text-danger');
        loading.hidden = false;
        return;
    }
    loading.hidden = true;
});
