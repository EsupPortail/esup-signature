import {htmx} from "../utils/Htmx.js?version=@resource.version@";
import {HomeSearchUi} from './HomeSearchUi.js?version=@resource.version@';

export class HomeUi {

    constructor() {
        this.bootstrap = null;
        this.toSignRefreshIntervalMs = 60_000;
        this.toSignRefreshTimerId = null;
        this.toSignRefreshInFlight = false;
        this.knownToSignListState = null;
        this.highlightedToSignItems = null;
        this.activeDocumentFilter = 'to-sign';
        this.documentPage = 1;
        document.addEventListener('esup-session-timeout', () => this.stopAutoRefreshToSignList());
        this.startWhenDomReady();
    }

    startWhenDomReady() {
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', () => void this.initialize(), {once: true});
        } else {
            void this.initialize();
        }
    }

    setHomeLoadingState(isLoading) {
        document.body.classList.toggle('home-loading', Boolean(isLoading));
        document.getElementById('es-id-to-sign-list')?.setAttribute('aria-busy', String(Boolean(isLoading)));
        document.getElementById('es-id-home-search-root')?.setAttribute('aria-busy', String(Boolean(isLoading)));
    }

    async initialize() {
        console.info('Starting home UI');
        this.setHomeLoadingState(true);
        this.initDocumentKeyboardNavigation();
        try {
            this.initFavoritesSidebarToggle();
            this.documentsReady = this.loadBootstrap();
            this.bootstrap = await this.documentsReady;
            this.renderHomeLists();
            this.knownToSignListState = this.collectToSignListState(this.bootstrap?.toSignSignBooks || []);
            this.highlightedToSignItems = {newSignBookIds: new Set(), newSignRequestIds: new Set()};
            void this.refreshToSignCountersFromServer();
            this.startAutoRefreshToSignList();
            this.initWorkflowDeleteForms();
            this.initFavoriteToggles();
            this.initDocumentFilters();
            this.initDocumentPageSizing();
            this.initStopPropagation();
            this.initWarningModals();
            this.initMegaSearch();
            this.handleRequestedStart();
        } finally {
            window.requestAnimationFrame(() => this.setHomeLoadingState(false));
        }
    }

    initDocumentKeyboardNavigation() {
        const skipLink = document.getElementById('es-skip-link');
        if (skipLink == null) return;
        if (['#es-skip-target', '#es-id-home-documents-source'].includes(window.location.hash)) {
            window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search);
        }
        skipLink.setAttribute('href', window.location.pathname + window.location.search + '#es-id-home-documents-source');
        skipLink.addEventListener('click', async event => {
            if (event.defaultPrevented || event.button > 0 || event.ctrlKey || event.metaKey
                    || event.altKey || event.shiftKey) return;
            event.preventDefault();
            await this.documentsReady;
            if (document.activeElement === skipLink) {
                document.getElementById('es-id-home-documents-source')?.focus({preventScroll: true});
            }
        });
    }

    startAutoRefreshToSignList() {
        const container = document.getElementById('es-id-to-sign-list');
        if (container == null) {
            return;
        }

        this.stopAutoRefreshToSignList();

        const tick = () => void this.refreshToSignListOnce();
        this.toSignRefreshTimerId = window.setInterval(tick, this.toSignRefreshIntervalMs);

        window.addEventListener('beforeunload', () => {
            this.stopAutoRefreshToSignList();
        }, {once: true});
    }

    stopAutoRefreshToSignList() {
        if (this.toSignRefreshTimerId != null) {
            window.clearInterval(this.toSignRefreshTimerId);
            this.toSignRefreshTimerId = null;
        }
    }

    async refreshToSignListOnce() {
        if (document.hidden) {
            return;
        }
        if (this.toSignRefreshInFlight) {
            return;
        }
        const container = document.getElementById('es-id-to-sign-list');
        if (container == null) {
            return;
        }

        const previousState = this.knownToSignListState ?? this.emptyToSignListState();
        this.toSignRefreshInFlight = true;
        try {
            const bootstrap = await this.loadHomeFragment();
            this.bootstrap = bootstrap;
            const signBooks = this.bootstrap?.toSignSignBooks || [];
            const currentState = this.collectToSignListState(signBooks);
            const newItems = this.findNewToSignItems(previousState, currentState);
            const didChange = !this.toSignListStatesEqual(previousState, currentState);

            if (!didChange) {
                // Persist highlight across refresh if nothing changed
                this.highlightedToSignItems = this.highlightedToSignItems ?? {newSignBookIds: new Set(), newSignRequestIds: new Set()};
            } else {
                // Keep already-highlighted items that still exist, then add newly detected ones.
                const existing = this.highlightedToSignItems ?? {newSignBookIds: new Set(), newSignRequestIds: new Set()};
                this.highlightedToSignItems = {
                    newSignBookIds: this.setUnion(
                        this.setIntersect(existing.newSignBookIds, currentState.signBookIds),
                        newItems.newSignBookIds
                    ),
                    newSignRequestIds: this.setUnion(
                        this.setIntersect(existing.newSignRequestIds, currentState.signRequestIds),
                        newItems.newSignRequestIds
                    )
                };
            }
            this.renderHomeLists(this.highlightedToSignItems);
            this.knownToSignListState = currentState;
            await this.refreshToSignCountersFromServer();
        } catch (error) {
            console.debug('Unable to refresh to-sign list', error);
        } finally {
            this.toSignRefreshInFlight = false;
        }
    }

    emptyToSignListState() {
        return {
            signBookIds: new Set(),
            signRequestIds: new Set()
        };
    }

    toSignListStatesEqual(a, b) {
        if (a === b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return this.setEquals(a.signBookIds, b.signBookIds) && this.setEquals(a.signRequestIds, b.signRequestIds);
    }

    setEquals(a, b) {
        if (a === b) {
            return true;
        }
        if (!(a instanceof Set) || !(b instanceof Set) || a.size !== b.size) {
            return false;
        }
        for (const v of a) {
            if (!b.has(v)) {
                return false;
            }
        }
        return true;
    }

    setIntersect(a, b) {
        if (!(a instanceof Set) || !(b instanceof Set)) {
            return new Set();
        }
        const out = new Set();
        for (const v of a) {
            if (b.has(v)) {
                out.add(v);
            }
        }
        return out;
    }

    setUnion(a, b) {
        const out = new Set();
        if (a instanceof Set) {
            for (const v of a) {
                out.add(v);
            }
        }
        if (b instanceof Set) {
            for (const v of b) {
                out.add(v);
            }
        }
        return out;
    }

    collectToSignListState(signBooks) {
        const signBookIds = new Set();
        const signRequestIds = new Set();
        if (!Array.isArray(signBooks)) {
            return {signBookIds, signRequestIds};
        }
        for (const signBook of signBooks) {
            if (signBook?.id != null) {
                signBookIds.add(String(signBook.id));
            }
            for (const signRequest of signBook.signRequests || []) {
                if (signRequest?.id != null) {
                    signRequestIds.add(String(signRequest.id));
                }
            }
        }
        return {signBookIds, signRequestIds};
    }

    findNewToSignItems(previousState, currentState) {
        const previous = previousState ?? this.emptyToSignListState();
        const current = currentState ?? this.emptyToSignListState();
        return {
            newSignBookIds: new Set([...current.signBookIds].filter(id => !previous.signBookIds.has(id))),
            newSignRequestIds: new Set([...current.signRequestIds].filter(id => !previous.signRequestIds.has(id)))
        };
    }

    isNewToSignSignBookRow(signBook, newItems) {
        if (newItems == null || signBook == null) {
            return false;
        }
        if (newItems.newSignBookIds.has(String(signBook.id))) {
            return true;
        }
        const signRequests = signBook.signRequests || [];
        if (signRequests.length === 1) {
            return newItems.newSignRequestIds.has(String(signRequests[0].id));
        }
        return signRequests.some(signRequest => newItems.newSignRequestIds.has(String(signRequest.id)));
    }

    isNewToSignSignRequestRow(signRequest, newItems) {
        return newItems != null
            && signRequest?.id != null
            && newItems.newSignRequestIds.has(String(signRequest.id));
    }

    async refreshToSignCountersFromServer() {
        try {
            const response = await fetch('/ws-secure/ui/ui-data', {
                credentials: 'same-origin',
                headers: {Accept: 'application/json'}
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
            const uiData = await response.json();
            const nbToSign = uiData?.counters?.nbToSign;
            if (nbToSign == null) {
                return null;
            }
            const count = Number(nbToSign) || 0;
            this.updateToSignBadges(count);
            return count;
        } catch (error) {
            console.debug('Unable to refresh to-sign counters', error);
            return null;
        }
    }

    updateToSignBadges(nbToSign) {
        const count = Number(nbToSign) || 0;
        ['es-id-home-badge-to-sign', 'es-id-navbar-badge-to-sign'].forEach(badgeId => {
            const badge = document.getElementById(badgeId);
            if (badge == null) {
                return;
            }
            badge.textContent = String(count);
            if (badgeId === 'es-id-navbar-badge-to-sign') {
                badge.classList.toggle('d-none', count === 0);
            }
        });
    }

    async loadBootstrap() {
        try {
            return await this.loadHomeFragment();
        } catch (error) {
            console.debug('Unable to load home bootstrap', error);
            return {
                startFormId: null,
                startWorkflowId: null,
                warningReadUrl: '/ws-secure/ui/warnings/read',
                toSignSignBooks: [],
                pendingSignBooks: []
            };
        }
    }

    loadHomeFragment() {
        const target = document.getElementById('es-id-to-sign-list');
        target.esHomeUi = this;
        return new Promise((resolve, reject) => {
            target.esHomeRequest = {resolve, reject};
            const load = () => htmx.trigger(target, 'es-home-refresh');
            // HTMX 4 may still be waiting to initialize the page during bootstrap.
            if (target.hasAttribute('data-htmx-powered')) load();
            else target.addEventListener('htmx:after:init', load, {once: true});
        });
    }

    renderHomeLists(newItems = null) {
        const container = document.getElementById('es-id-to-sign-list');
        if (container == null || this.documentsFragment == null) return;
        const displayMode = this.getHomeListDisplayMode();
        const showCircuitColumn = displayMode === 'fullscreen';
        container.querySelector('[data-home-list-display-mode]').dataset.homeListDisplayMode = displayMode;
        for (const cell of container.querySelectorAll('[data-home-circuit-column]')) {
            cell.classList.toggle('d-lg-table-cell', showCircuitColumn);
        }
        for (const signBook of this.bootstrap?.toSignSignBooks || []) {
            container.querySelector(`[data-es-sign-book-id="${signBook.id}"]`)
                ?.classList.toggle('home-to-sign-row-new', this.isNewToSignSignBookRow(signBook, newItems));
            for (const signRequest of signBook.signRequests || []) {
                container.querySelector(`[data-es-sign-request-id="${signRequest.id}"]`)
                    ?.classList.toggle('home-to-sign-row-new', this.isNewToSignSignRequestRow(signRequest, newItems));
            }
        }
        this.bindRenderedHomeRows(container);
        this.applyDocumentFilters();
    }

    getHomeListDisplayMode() {
        const documentsColumn = document.getElementById('es-id-documents-column');
        const favoritesColumn = document.getElementById('es-id-favorites-column');
        if (favoritesColumn == null || favoritesColumn.classList.contains('d-none')) {
            return 'fullscreen';
        }
        return documentsColumn?.classList.contains('col-lg-7') ? 'compact' : 'expanded';
    }

    bindRenderedHomeRows(container) {
        container.querySelectorAll('.es-clickable-row').forEach(row => {
            row.addEventListener('click', event => this.handleClickableRow(event));
        });
        container.querySelectorAll('[data-es-stop-propagation="true"]').forEach(element => {
            element.addEventListener('click', event => event.stopPropagation());
        });
    }

    initStopPropagation() {
        document.querySelectorAll('[data-es-stop-propagation="true"]').forEach(element => {
            element.addEventListener('click', event => event.stopPropagation());
        });
    }

    handleClickableRow(event) {
        const row = event.currentTarget?.closest('tr');
        const url = row?.getAttribute('data-href');
        if (url == null || url === '') {
            return;
        }
        if (event.target.closest('a, button, input, select, textarea') != null) return;
        if (event.ctrlKey || event.metaKey) {
            window.open(url, '_blank');
            return;
        }
        window.location = url;
    }


    confirm(message, onConfirm) {
        if (window.esupDialog?.confirm) {
            esupDialog.confirm({
                dialogType: 'delete',
                message,
                callback: result => {
                    if (result) {
                        onConfirm();
                    }
                }
            });
            return;
        }
        if (window.confirm(message.replace(/<br\s*\/?>/gi, '\n'))) {
            onConfirm();
        }
    }

    showAlert(message) {
        if (window.esupDialog?.alert) {
            esupDialog.alert({dialogType: 'warning', message});
        } else {
            window.alert(message);
        }
    }

    initWorkflowDeleteForms() {
        document.querySelectorAll('[id^="deleteWorkflow_"]').forEach(form => {
            form.addEventListener('submit', event => {
                event.preventDefault();
                this.confirm(
                    globalThis.esupMessage('home.workflow.deleteConfirm'),
                    () => form.submit()
                );
            });
        });
    }

    initFavoriteToggles() {
        document.querySelectorAll('.toggle-workflow-start').forEach(button => {
            button.addEventListener('click', event => {
                event.preventDefault();
                event.stopPropagation();
                void this.toggleFavorite('workflow', button);
            });
        });

        document.querySelectorAll('.toggle-form-start').forEach(button => {
            button.addEventListener('click', event => {
                event.preventDefault();
                event.stopPropagation();
                void this.toggleFavorite('form', button);
            });
        });
    }

    async toggleFavorite(type, button) {
        const id = button.dataset.esItemId;
        if (id == null || id === '') {
            return;
        }
        try {
            const response = await fetch('/user/toggle-favorite-' + type + '/' + encodeURIComponent(id), {
                method: 'POST',
                credentials: 'same-origin',
                headers: {
                    [document.querySelector('meta[name="_csrf_header"]').content]: document.querySelector('meta[name="_csrf"]').content,
                    'X-Requested-With': 'XMLHttpRequest',
                    'Accept': 'application/json'
                }
            });

            if (!response.ok) {
                throw new Error('HTTP ' + response.status);
            }

            const isFavorite = await response.json();
            const icon = button.querySelector('.es-favorite-icon .fi');
            button.setAttribute('aria-pressed', String(Boolean(isFavorite)));
            if (icon != null) {
                if(isFavorite) {
                    icon.classList.remove('fi-rr-star');
                    icon.classList.add('fi-sr-star');
                    icon.classList.remove('text-secondary');
                    icon.classList.add('text-warning');
                } else {
                    icon.classList.remove('fi-sr-star');
                    icon.classList.add('fi-rr-star');
                    icon.classList.remove('text-warning');
                    icon.classList.add('text-secondary');
                }
            }
            this.syncFavoriteItem(type, id, Boolean(isFavorite));
            this.syncFavoriteEmptyState(type);
        } catch (error) {
            console.error('Unable to toggle favorite', error);
        }
    }

    syncFavoriteItem(type, id, isFavorite) {
        if (type === 'workflow') {
            this.getFavoriteWorkflowContainer(id)?.classList.toggle('d-none', !isFavorite);
            return;
        }
        const favoriteLink = document.querySelector('#es-id-my-favorites-forms [data-es-form-id="' + id + '"]');
        const target = favoriteLink?.closest('.es-form-button') || favoriteLink;
        target?.classList.toggle('d-none', !isFavorite);
    }

    syncFavoriteEmptyState(type) {
        if (type === 'workflow') {
            const emptyState = document.getElementById('es-id-no-favorites-workflows');
            const favoritesRoot = document.getElementById('es-id-my-favorites-workflows');
            const visibleItems = favoritesRoot == null
                ? []
                : Array.from(favoritesRoot.querySelectorAll('[id^="btn-workflow-"]'))
                    .filter(element => !element.classList.contains('d-none'));
            emptyState?.classList.toggle('d-none', visibleItems.length > 0);
            return;
        }
        const emptyState = document.getElementById('es-id-no-favorites-forms');
        const visibleItems = Array.from(document.querySelectorAll('#es-id-my-favorites-forms > [id^="btn-form-"]'))
            .filter(element => !element.classList.contains('d-none'));
        emptyState?.classList.toggle('d-none', visibleItems.length > 0);
    }

    getFavoriteWorkflowContainer(id) {
        const favoritesRoot = document.getElementById('es-id-my-favorites-workflows');
        if (favoritesRoot == null) {
            return null;
        }

        return favoritesRoot.querySelector('[id="btn-workflow-' + id + '"]')
            || favoritesRoot.querySelector('[data-es-workflow-id="' + id + '"]')?.closest('[id^="btn-workflow-"]')
            || null;
    }

    initWarningModals() {
        const oldSignRequests = document.getElementById('es-id-old-sign-requests');
        if (oldSignRequests != null) {
            bootstrap.Modal.getOrCreateInstance(oldSignRequests).show();
            document.getElementById('es-id-warning-readed')?.addEventListener('click', () => void this.markWarningsRead());
        }

        const recipientNotPresentSignRequests = document.getElementById('recipientNotPresentSignRequests');
        if (recipientNotPresentSignRequests != null) {
            bootstrap.Modal.getOrCreateInstance(recipientNotPresentSignRequests).show();
        }
    }

    async markWarningsRead() {
        try {
            const csrfToken = document.querySelector('meta[name="_csrf"]')?.getAttribute('content');
            const csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content');
            const response = await fetch(this.bootstrap?.warningReadUrl || '/ws-secure/ui/warnings/read', {
                method: 'POST',
                credentials: 'same-origin',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    ...(csrfToken && csrfHeader ? {[csrfHeader]: csrfToken} : {})
                }
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
        } catch (error) {
            console.debug('Unable to mark warnings as read', error);
        }
    }

    handleRequestedStart() {
        const currentUrl = new URL(window.location.href);
        const requestedFormId = currentUrl.searchParams.get('formId');
        const requestedWorkflowId = currentUrl.searchParams.get('workflowId');
        const startFormId = requestedFormId === String(this.bootstrap?.startFormId)
            ? this.bootstrap.startFormId : null;
        const startWorkflowId = requestedWorkflowId === String(this.bootstrap?.startWorkflowId)
            ? this.bootstrap.startWorkflowId : null;

        if (requestedFormId != null || requestedWorkflowId != null) {
            currentUrl.searchParams.delete('formId');
            currentUrl.searchParams.delete('workflowId');
            window.history.replaceState(window.history.state, '', currentUrl);
        }

        if (startFormId != null) {
            const formButton = document.getElementById('form-button-' + startFormId)
                || document.querySelector('.start-form-button[data-es-form-id="' + startFormId + '"]');
            if (formButton != null) {
                formButton.click();
            } else {
                this.showAlert(globalThis.esupMessage('home.start.formNotFound'));
            }
        }

        if (startWorkflowId != null) {
            const workflowButton = document.getElementById('workflow-button-' + startWorkflowId)
                || document.querySelector('.start-wizard-workflow-button[data-es-workflow-id="' + startWorkflowId + '"]');
            if (workflowButton != null) {
                workflowButton.click();
            } else {
                this.showAlert(globalThis.esupMessage('home.start.workflowNotFound'));
            }
        }
    }

    initDocumentFilters() {
        const searchInput = document.getElementById('es-id-search-filter');
        document.querySelectorAll('[data-document-filter]').forEach(button => {
            button.addEventListener('click', () => {
                this.activeDocumentFilter = button.dataset.documentFilter || 'to-sign';
                this.documentPage = 1;
                document.querySelectorAll('[data-document-filter]').forEach(candidate => {
                    const isActive = candidate === button;
                    candidate.classList.toggle('active', isActive);
                    candidate.setAttribute('aria-selected', String(isActive));
                });
                this.applyDocumentFilters();
            });
        });
        searchInput?.addEventListener('input', () => {
            this.documentPage = 1;
            this.applyDocumentFilters();
        });
        document.getElementById('es-id-documents-previous')?.addEventListener('click', () => {
            this.changeDocumentPage(-1);
        });
        document.getElementById('es-id-documents-next')?.addEventListener('click', () => {
            this.changeDocumentPage(1);
        });
        this.applyDocumentFilters();
    }

    initDocumentPageSizing() {
        const panel = document.getElementById('es-id-to-sign-div');
        if (panel == null) return;
        const refresh = () => {
            if (this.documentPageResizeFrame != null) {
                window.cancelAnimationFrame(this.documentPageResizeFrame);
            }
            this.documentPageResizeFrame = window.requestAnimationFrame(() => {
                this.documentPageResizeFrame = null;
                this.applyDocumentFilters();
            });
        };
        this.documentPageResizeObserver = new ResizeObserver(refresh);
        this.documentPageResizeObserver.observe(panel);
        window.addEventListener('resize', refresh);
        document.fonts?.ready.then(refresh);
    }

    getDocumentPages(rows, matchesFilter) {
        const matchingRows = rows.filter(row => row.dataset.documentRow === 'primary' && matchesFilter(row));
        const panel = document.getElementById('es-id-to-sign-div');
        const body = document.getElementById('es-id-documents-table-body');
        const wrapper = document.getElementById('es-id-documents-table-wrapper');
        let availableHeight = 5;
        let rowHeights = matchingRows.map(() => 1);
        if (matchingRows.length > 0 && panel != null && body != null
            && body.previousElementSibling != null && wrapper != null) {
            wrapper.classList.toggle('d-none', false);
            rows.forEach(row => row.classList.toggle('d-none', true));
            // Exclude document content when measuring the panel's available height.
            const panelBottom = panel.getBoundingClientRect().bottom;
            matchingRows.forEach(row => row.classList.toggle('d-none', false));
            const panelStyle = window.getComputedStyle(panel);
            const tableContainer = document.getElementById('es-id-home-documents-table-container');
            let tableSpacing = 0;
            if (tableContainer != null) {
                const visibleColumnCount = Array.from(tableContainer.querySelectorAll('thead th'))
                    .filter(cell => window.getComputedStyle(cell).display !== 'none').length;
                for (const cell of tableContainer.querySelectorAll('[data-home-secondary-cell]')) {
                    cell.colSpan = visibleColumnCount;
                }
                tableSpacing = parseFloat(window.getComputedStyle(tableContainer).marginBottom);
            }
            availableHeight = panelBottom - body.previousElementSibling.getBoundingClientRect().bottom
                - parseFloat(panelStyle.paddingBottom) - parseFloat(panelStyle.borderBottomWidth) - tableSpacing;
            rowHeights = matchingRows.map(row => row.getBoundingClientRect().height);
        }
        const pages = [[]];
        let usedHeight = 0;
        matchingRows.forEach((row, index) => {
            let page = pages[pages.length - 1];
            if (page.length > 0 && usedHeight + rowHeights[index] > availableHeight) {
                page = [];
                pages.push(page);
                usedHeight = 0;
            }
            page.push(row);
            usedHeight += rowHeights[index];
        });
        return pages;
    }

    changeDocumentPage(offset) {
        this.documentPage += offset;
        this.applyDocumentFilters();
        this.documentPageAnimation?.cancel();
        const tableBody = document.getElementById('es-id-documents-table-body');
        if (tableBody != null && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
            this.documentPageAnimation = tableBody.animate([
                {transform: 'translateX(-8px)', opacity: 0.6},
                {transform: 'translateX(0)', opacity: 1}
            ], {duration: 150, easing: 'ease-out'});
        }
    }

    applyDocumentFilters() {
        const container = document.getElementById('es-id-to-sign-list');
        if (container == null) {
            return;
        }

        const searchTerm = this.normalizeSearchText(document.getElementById('es-id-search-filter')?.value || '');
        const rows = Array.from(container.querySelectorAll('tr[data-document-row]'));
        const uniqueRows = new Set();
        const signBookIds = new Set();
        rows.forEach(row => {
            if (row.dataset.documentRow !== 'primary') {
                return;
            }
            const signBookId = row.dataset.esSignBookId;
            if (signBookId == null || !signBookIds.has(signBookId)) {
                uniqueRows.add(row);
                if (signBookId != null) {
                    signBookIds.add(signBookId);
                }
            }
        });
        const allBadge = document.getElementById('es-id-home-badge-all');
        if (allBadge != null) {
            allBadge.textContent = String(uniqueRows.size);
        }
        const matchesFilter = row => ((this.activeDocumentFilter === 'all' && uniqueRows.has(row))
            || row.dataset.status === this.activeDocumentFilter)
            && this.normalizeSearchText(row.dataset.documentName || '').includes(searchTerm);
        const visibleDocuments = rows.filter(row => row.dataset.documentRow === 'primary' && matchesFilter(row)).length;
        const pages = this.getDocumentPages(rows, matchesFilter);
        const pageCount = pages.length;
        this.documentPage = Math.min(Math.max(1, this.documentPage || 1), pageCount);
        const pageRows = new Set(pages[this.documentPage - 1]);
        let isVisible = false;
        rows.forEach(row => {
            if (row.dataset.documentRow === 'primary') {
                isVisible = pageRows.has(row);
            }
            row.classList.toggle('d-none', !isVisible);
        });
        const pagination = document.getElementById('es-id-documents-pagination');
        pagination?.classList.toggle('d-none', pageCount === 1);
        const previous = document.getElementById('es-id-documents-previous');
        const next = document.getElementById('es-id-documents-next');
        const page = document.getElementById('es-id-documents-page');
        if (previous != null && next != null && page != null) {
            previous.disabled = this.documentPage === 1;
            next.disabled = this.documentPage === pageCount;
            page.textContent = `${this.documentPage} / ${pageCount}`;
        }

        const emptyState = document.getElementById('es-id-documents-empty-state');
        const tableWrapper = document.getElementById('es-id-documents-table-wrapper');
        tableWrapper?.classList.toggle('d-none', visibleDocuments === 0);
        if (emptyState != null) {
            emptyState.classList.toggle('d-none', visibleDocuments !== 0);
            if (visibleDocuments === 0) {
                emptyState.textContent = searchTerm !== ''
                    ? globalThis.esupMessage('home.documents.empty.search')
                    : this.activeDocumentFilter === 'to-sign'
                        ? globalThis.esupMessage('home.documents.empty.toSign')
                        : this.activeDocumentFilter === 'sent'
                            ? globalThis.esupMessage('home.documents.empty.sent')
                            : globalThis.esupMessage('home.documents.empty.all');
            }
        }
    }

    normalizeSearchText(value) {
        return String(value)
            .normalize('NFD')
            .replace(/[\u0300-\u036f]/g, '')
            .toLocaleLowerCase('fr');
    }

    initFavoritesSidebarToggle() {
        const toggleSizeBtn = document.getElementById('es-id-toggle-size-btn');
        const favoritesToggleBtn = document.getElementById('es-id-favorites-sidebar-toggle');
        const documentsColumn = document.getElementById('es-id-documents-column');
        const favoritesColumn = document.getElementById('es-id-favorites-column');
        const toggleLabel = document.getElementById('es-id-favorites-sidebar-toggle-label');
        const favoritesToggleIcon = document.getElementById('es-id-favorites-sidebar-toggle-icon');
        const toggleSizeIcon = document.getElementById('es-id-toggle-icon');
        if (toggleSizeBtn == null || documentsColumn == null) {
            return;
        }
        if (favoritesColumn == null) {
            toggleSizeBtn.removeAttribute('aria-controls');
            toggleSizeBtn.disabled = true;
            toggleSizeBtn.title = globalThis.esupMessage('home.favorites.unavailable');
            return;
        }

        const collapsedStorageKey = 'esup-favorites-sidebar-collapsed';
        const balancedStorageKey = 'esup-favorites-sidebar-balanced';
        const responsiveColumnClasses = ['col-lg-4', 'col-lg-5', 'col-lg-7', 'col-lg-8', 'col-xl-3', 'col-xl-9'];
        const applyState = () => {
            responsiveColumnClasses.forEach(className => {
                documentsColumn.classList.remove(className);
                favoritesColumn.classList.remove(className);
            });
            favoritesColumn.classList.toggle('d-none', isCollapsed);
            if (!isCollapsed) {
                if (isBalanced) {
                    documentsColumn.classList.add('col-lg-7');
                    favoritesColumn.classList.add('col-lg-5');
                } else {
                    documentsColumn.classList.add('col-lg-8', 'col-xl-9');
                    favoritesColumn.classList.add('col-lg-4', 'col-xl-3');
                }
            }

            toggleSizeBtn.disabled = isCollapsed;
            toggleSizeBtn.setAttribute('aria-pressed', String(isBalanced));
            favoritesToggleBtn?.setAttribute('aria-expanded', String(!isCollapsed));
            if (toggleLabel != null) {
                toggleLabel.textContent = isCollapsed
                    ? globalThis.esupMessage('home.favorites.show')
                    : globalThis.esupMessage('home.favorites.hide');
            }
            if (favoritesToggleIcon != null) {
                favoritesToggleIcon.className = isCollapsed ? 'fi fi-rr-angle-small-left' : 'fi fi-rr-angle-small-right';
            }
            if (toggleSizeIcon != null) {
                toggleSizeIcon.className = isBalanced ? 'fi fi-rr-expand-arrows-alt' : 'fi fi-rr-compress-alt';
            }
            toggleSizeBtn.title = isBalanced
                ? globalThis.esupMessage('home.columns.compact')
                : globalThis.esupMessage('home.columns.expanded');

            if (this.bootstrap != null) {
                this.renderHomeLists(this.highlightedToSignItems);
            }
        };

        let storedCollapsedState = null;
        let storedBalancedState = null;
        try {
            storedCollapsedState = localStorage.getItem(collapsedStorageKey);
            storedBalancedState = localStorage.getItem(balancedStorageKey);
        } catch (error) {
            console.debug('Unable to read home columns state', error);
        }
        let isCollapsed = storedCollapsedState == null
            ? favoritesColumn.dataset.hasFavorites !== 'true'
            : storedCollapsedState === 'true';
        let isBalanced = storedBalancedState === 'true';
        applyState();

        favoritesToggleBtn?.addEventListener('click', () => {
            isCollapsed = !isCollapsed;
            try {
                localStorage.setItem(collapsedStorageKey, String(isCollapsed));
            } catch (error) {
                console.debug('Unable to save favorites sidebar state', error);
            }
            applyState();
        });
        toggleSizeBtn.addEventListener('click', () => {
            isBalanced = !isBalanced;
            try {
                localStorage.setItem(balancedStorageKey, String(isBalanced));
            } catch (error) {
                console.debug('Unable to save home columns state', error);
            }
            applyState();
        });
    }

    initMegaSearch() {
        new HomeSearchUi();
    }
}

document.addEventListener('htmx:config:request', event => {
    const ctx = event.detail.ctx;
    if (ctx.sourceElement.id !== 'es-id-to-sign-list') return;
    ctx.homeUi = ctx.sourceElement.esHomeUi;
    ctx.homeRequest = ctx.sourceElement.esHomeRequest;
    const current = new URL(window.location.href);
    for (const key of ['formId', 'workflowId']) {
        if (current.searchParams.has(key)) ctx.request.body.set(key, current.searchParams.get(key));
    }
});
document.addEventListener('htmx:after:swap', event => {
    const ctx = event.detail.ctx;
    if (!ctx.homeUi || !ctx.response?.raw.ok || ctx.error) return;
    try {
        const source = ctx.target.querySelector('[data-home-bootstrap]');
        if (!source) throw new Error('Invalid home documents fragment');
        const bootstrap = JSON.parse(source.dataset.homeBootstrap);
        ctx.homeUi.documentsFragment = source;
        ctx.homeRequest.resolve(bootstrap);
    } catch (error) { ctx.error = error; }
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    if (ctx.homeRequest && (!ctx.response?.raw.ok || ctx.error)) {
        ctx.homeRequest.reject(ctx.error ?? new Error(`HTTP ${ctx.response?.status}`));
    }
});
