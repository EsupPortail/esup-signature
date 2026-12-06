import {htmx} from "../utils/Htmx.js?version=@resource.version@";
import {initSelectTags} from "../utils/SelectTags.js?version=@resource.version@";
export class HomeSearchUi {
    constructor() {
        this.input = document.getElementById('es-id-mega-search');
        if (this.input == null) {
            return;
        }
        this.root = document.getElementById('es-id-home-search-root');
        this.panel = document.getElementById('es-id-mega-search-container');
        this.content = document.getElementById('es-id-content');
        this.footer = document.getElementById('es-id-footer')?.querySelector('footer');
        this.type = 'all';
        this.tags = new Map();
        this.results = null;
        this.query = '';
        this.page = 0;
        this.pageSize = 5;
        this.requestVersion = 0;
        this.requestSource = document.getElementById('es-id-search-form');
        this.requestSource.esHomeSearch = this;
        this.timer = null;
        this.locale = globalThis.esupLocale || document.documentElement.lang || 'fr';
        this.collator = new Intl.Collator(this.locale, {numeric: true, sensitivity: 'base'});
        this.body = document.getElementById('es-id-mega-result-body');
        this.state = document.getElementById('es-id-search-state');
        this.region = document.getElementById('es-id-mega-result');
        this.sort = document.getElementById('es-id-search-sort');
        this.tagSelect = document.getElementById('es-id-search-tag-select');

        this.initTagSelect();
        this.bindEvents();
        this.updateFilters();
        if (this.tags.size > 0) {
            this.scheduleSearch(0);
        }
    }

    message(key, ...values) {
        return globalThis.esupMessage(key).replace(/\{(\d+)\}/g, (match, index) => values[index] ?? match);
    }

    bindEvents() {
        const resizePanel = () => {
            if (!this.panel.hidden) this.updatePanelHeight();
        };
        window.addEventListener('resize', resizePanel);
        window.visualViewport?.addEventListener('resize', resizePanel);
        if (this.footer != null) new ResizeObserver(resizePanel).observe(this.footer);
        this.input.addEventListener('focus', () => this.open());
        this.input.addEventListener('click', () => this.open());
        document.getElementById('es-id-search-close').addEventListener('click', () => this.close(true));
        document.addEventListener('click', event => {
            if (!event.composedPath().includes(this.root)) this.close();
        });
        this.root.addEventListener('focusout', event => {
            if (event.relatedTarget != null && !this.root.contains(event.relatedTarget)) this.close();
        });
        this.root.addEventListener('keydown', event => {
            if (event.key === 'Escape' && !event.isComposing) {
                event.preventDefault();
                event.stopPropagation();
                this.close(true);
            }
        });
        document.getElementById('es-id-search-form').addEventListener('submit', event => {
            event.preventDefault();
            this.open();
            this.scheduleSearch(0, true);
        });
        this.input.addEventListener('input', event => {
            if (!event.isComposing) {
                this.scheduleSearch();
            }
        });
        this.input.addEventListener('compositionend', () => this.scheduleSearch());
        document.getElementById('es-id-search-categories').addEventListener('click', event => {
            const button = event.target.closest('[data-search-type]');
            if (button == null) return;
            this.type = button.dataset.searchType;
            this.page = 0;
            this.updateFilters();
            if (this.results != null && (this.query || this.tags.size > 0 || this.type !== 'all')) {
                this.renderResults();
            } else {
                this.scheduleSearch(0);
            }
        });
        this.sort.addEventListener('change', () => {
            this.sort.focus();
            this.page = 0;
            if (this.results != null) this.renderResults();
        });
        document.getElementById('es-id-search-pages').addEventListener('click', event => {
            const button = event.target.closest('[data-search-page]');
            if (button == null || button.disabled) return;
            this.page = Number(button.dataset.searchPage);
            const buttonId = button.id;
            this.renderResults();
            const previousButton = document.getElementById(buttonId);
            const focusTarget = previousButton?.disabled
                ? document.getElementById(`es-id-search-page-${this.page}`)
                : previousButton;
            focusTarget?.focus();
        });
        document.addEventListener('keydown', event => {
            if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
                if (document.querySelector('.modal.show')) return;
                event.preventDefault();
                this.input.focus();
                this.open();
            }
        });
        document.addEventListener('esup-session-timeout', () => {
            clearTimeout(this.timer);
            this.requestVersion++;
            htmx.trigger(this.requestSource, 'htmx:abort');
        });
    }

    open() {
        this.panel.hidden = false;
        this.panel.classList.remove('d-none');
        this.content?.classList.add('es-search-open');
        this.updatePanelHeight();
    }

    updatePanelHeight() {
        const viewport = window.visualViewport;
        const viewportBottom = viewport ? viewport.offsetTop + viewport.height : window.innerHeight;
        const footer = this.footer?.getBoundingClientRect();
        const bottom = footer?.height > 0 ? Math.min(footer.top, viewportBottom) : viewportBottom;
        const height = Math.max(0, bottom - this.panel.getBoundingClientRect().top - 8);
        this.panel.style.setProperty('--es-search-available-height', `${height}px`);
    }

    close(restoreFocus = false) {
        if (restoreFocus) this.input.focus({preventScroll: true});
        this.tagSlimSelect?.close();
        this.panel.hidden = true;
        this.panel.classList.add('d-none');
        this.content?.classList.remove('es-search-open');
    }

    updateFilters() {
        for (const button of document.getElementById('es-id-search-categories').querySelectorAll('[data-search-type]')) {
            const active = button.dataset.searchType === this.type;
            button.setAttribute('aria-pressed', String(active));
            button.style.borderColor = active ? 'currentColor' : 'transparent';
            button.classList.toggle('fw-semibold', active);
        }
    }

    initTagSelect() {
        if (this.tagSelect == null) return;
        for (const option of this.tagSelect.selectedOptions) {
            this.tags.set(option.value, option.text);
        }
        this.tagSlimSelect = initSelectTags(this.tagSelect, {
            settings: {
                contentLocation: this.panel,
                contentPosition: 'fixed',
                placeholderText: this.message('home.search.addTag')
            },
            removeLabel: name => this.message('home.search.removeTag', name),
            afterChange: selected => {
                this.tags = new Map(selected.map(option => [option.value, option.text]));
                this.scheduleSearch(0);
            }
        });
    }

    showState(key = null, busy = false) {
        this.results = null;
        this.body.replaceChildren();
        this.state.textContent = key ? this.message(key) : '';
        this.state.classList.toggle('d-none', key == null);
        this.region.setAttribute('aria-busy', String(busy));
        document.getElementById('es-id-search-toolbar').classList.add('d-none');
        document.getElementById('es-id-search-pagination').classList.add('d-none');
        for (const type of ['all', 'signBook', 'workflow', 'form']) {
            document.getElementById(`es-id-search-count-${type}`).classList.add('d-none');
        }
    }

    scheduleSearch(delay = 300, force = false) {
        clearTimeout(this.timer);
        this.requestVersion++;
        htmx.trigger(this.requestSource, 'htmx:abort');
        this.query = this.input.value.trim();
        this.page = 0;
        this.updateFilters();
        if (!this.query && this.tags.size === 0 && this.type === 'all') {
            this.showState();
            return;
        }
        if (this.query.length === 1 && !force) {
            this.showState('home.search.minimum');
            return;
        }
        this.showState('home.search.searching', true);
        this.timer = setTimeout(() => void this.search(), delay);
    }

    search() {
        document.getElementById('es-id-search-help').classList.add('d-none');
        htmx.trigger(this.requestSource, 'es-home-search');
    }

    prepareSearchRequest(ctx) {
        ctx.searchUi = this;
        ctx.searchVersion = this.requestVersion;
        const requests = ['signBook', 'workflow', 'form'].map(type => ({value: `type:${type}`}));
        if (this.query) requests.push({value: `text:${this.query}`});
        for (const id of this.tags.keys()) requests.push({value: `tag:${id}`});
        ctx.request.headers['Content-Type'] = 'application/json';
        ctx.request.body = JSON.stringify(requests);
    }

    initializeSearchResults(ctx) {
        if (ctx.searchVersion !== this.requestVersion || !ctx.response?.raw.ok || ctx.error) return;
        const target = ctx.target;
        if (!target.querySelector('[data-home-search-results]')) throw new Error('Invalid search fragment');
        this.results = Array.from(target.querySelectorAll('article[data-search-type]'), node => ({
            type: node.dataset.searchType, title: node.dataset.searchTitle,
            date: Number(node.dataset.searchDate), node
        }));
        // Retain the nodes off-DOM so local pagination never creates duplicate rendered IDs.
        target.replaceChildren();
        for (const item of this.results) this.highlight(item.node.querySelector('h4 a'), item.title);
        this.region.setAttribute('aria-busy', 'false');
        this.renderResults();
    }

    relevance(item) {
        const boost = item.type === 'workflow' || item.type === 'form' ? 4 : 0;
        if (!this.query) return boost;
        const title = (item.title || '').toLowerCase();
        const query = this.query.toLowerCase();
        if (title === query) return boost + 3;
        if (title.startsWith(query)) return boost + 2;
        if (title.includes(query)) return boost + 1;
        return boost;
    }

    timestamp(item) {
        return item.date ? new Date(item.date).getTime() || 0 : 0;
    }

    highlight(link, title) {
        const text = String(title || '');
        const query = this.query.toLowerCase();
        if (!query) return;
        link.replaceChildren();
        let offset = 0;
        let index = text.toLowerCase().indexOf(query);
        while (index !== -1) {
            link.append(document.createTextNode(text.slice(offset, index)));
            const mark = document.getElementById('es-id-search-highlight-template').content.firstElementChild.cloneNode(true);
            mark.textContent = text.slice(index, index + query.length);
            link.append(mark);
            offset = index + query.length;
            index = text.toLowerCase().indexOf(query, offset);
        }
        link.append(document.createTextNode(text.slice(offset)));
    }

    renderResults() {
        const counts = {all: this.results.length, signBook: 0, workflow: 0, form: 0};
        for (const item of this.results) {
            if (Object.hasOwn(counts, item.type) && item.type !== 'all') counts[item.type]++;
        }
        for (const [type, count] of Object.entries(counts)) {
            const badge = document.getElementById(`es-id-search-count-${type}`);
            badge.textContent = count;
            badge.classList.remove('d-none');
        }
        const results = this.results.filter(item => this.type === 'all' || item.type === this.type);
        results.sort((left, right) => {
            if (this.sort.value === 'title') return this.collator.compare(left.title, right.title);
            if (this.sort.value === 'relevance') {
                const rank = this.relevance(right) - this.relevance(left);
                if (rank !== 0) return rank;
            }
            return this.timestamp(right) - this.timestamp(left) || this.collator.compare(left.title, right.title);
        });
        this.state.classList.toggle('d-none', results.length > 0);
        this.state.textContent = this.message('home.search.empty');
        document.getElementById('es-id-search-toolbar').classList.remove('d-none');
        document.getElementById('es-id-search-summary').textContent = this.message('home.search.count', results.length)
            + (this.query ? ' ' + this.message('home.search.query', this.query) : '');
        const first = this.page * this.pageSize;
        const nodes = results.slice(first, first + this.pageSize).map((item, index) => {
            for (const element of [item.node, ...item.node.querySelectorAll('[id]')]) {
                element.id = element.id.replace(/-\d+$/, `-${first + index}`);
            }
            return item.node;
        });
        this.body.replaceChildren(...nodes);
        this.renderPagination(results.length);
    }

    renderPagination(total) {
        const container = document.getElementById('es-id-search-pagination');
        container.classList.toggle('d-none', total === 0);
        const pages = Math.ceil(total / this.pageSize);
        const first = this.page * this.pageSize;
        document.getElementById('es-id-search-range').textContent = this.message('home.search.range', first + 1, Math.min(first + this.pageSize, total), total);
        const button = (page, label, id, disabled = false, current = false) => {
            const item = document.getElementById('es-id-search-page-template').content.firstElementChild.cloneNode(true);
            item.classList.toggle('active', current);
            const control = item.querySelector('button');
            control.id = id;
            control.dataset.searchPage = page;
            control.disabled = disabled;
            control.textContent = label;
            if (current) control.setAttribute('aria-current', 'page');
            return item;
        };
        const items = [button(this.page - 1, this.message('home.search.previous'), 'es-id-search-page-previous', this.page === 0)];
        const start = Math.max(0, Math.min(this.page - 2, pages - 5));
        for (let page = start; page < Math.min(start + 5, pages); page++) {
            items.push(button(page, page + 1, `es-id-search-page-${page}`, false, page === this.page));
        }
        items.push(button(this.page + 1, this.message('home.search.next'), 'es-id-search-page-next', this.page >= pages - 1));
        document.getElementById('es-id-search-pages').replaceChildren(...items);
    }
}

document.addEventListener('htmx:before:request', event => {
    const ctx = event.detail.ctx;
    ctx.sourceElement.esHomeSearch?.prepareSearchRequest(ctx);
});
document.addEventListener('htmx:after:swap', event => {
    const ctx = event.detail.ctx;
    try { ctx.searchUi?.initializeSearchResults(ctx); } catch (error) { ctx.error = error; }
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    if (ctx.searchUi && ctx.searchVersion === ctx.searchUi.requestVersion && (!ctx.response?.raw.ok || ctx.error)) {
        ctx.searchUi.showState('home.search.error');
    }
});
