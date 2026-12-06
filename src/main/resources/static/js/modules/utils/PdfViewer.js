import {EventBus} from "../../customs/ui_utils.js?version=@resource.version@";
import {EventFactory} from "./EventFactory.js?version=@resource.version@";
import {DataField} from "../../prototypes/DataField.js?version=@resource.version@";
import {LayerHighlighter} from "./pdf/LayerHighlighter.js?version=@resource.version@";
import {PdfHandPanController} from "./pdf/PdfHandPanController.js?version=@resource.version@";
import {PdfLayerController} from "./pdf/PdfLayerController.js?version=@resource.version@";
import {PdfLinkFieldValidator} from "./pdf/PdfLinkFieldValidator.js?version=@resource.version@";
import {PdfFormManager} from "./pdf/PdfFormManager.js?version=@resource.version@";
import {PdfNavigationController} from "./pdf/PdfNavigationController.js?version=@resource.version@";
import {PdfProgressController} from "./pdf/PdfProgressController.js?version=@resource.version@";
import {PdfRendererController} from "./pdf/PdfRendererController.js?version=@resource.version@";

export class PdfViewer extends EventFactory {

    constructor(url, signable, editable, currentStepNumber, forcePageNum, fields, disableAllFields, options = {}) {
        super();
        console.info("Starting PDF Viewer, signable : " + signable);
        this.highlighter = new LayerHighlighter(this);
        this.timer = null;
        this.viewed = false;
        this.url = url;
        this.pages = [];
        this.signable = signable;
        this.editable = editable;
        this.currentStepNumber = currentStepNumber;
        this.saveScrolling = 0;
        this.pageNum = 1;
        this.eventBus = new EventBus({dispatchToDOM: false});
        this._optionalContentConfigPromise = null;
        if(forcePageNum != null) {
            this.pageNum = forcePageNum;
        }
        let jsFields = [];
        if(fields) {
            fields.forEach(function (e){
                jsFields.push(new DataField(e));
            });
        }
        this.disableAllFields = disableAllFields;
        this.scale = 1.2;
        this.layoutZoomMode = 'auto';
        this.pdfDiv = document.getElementById("es-id-pdf");
        this.pdfDoc = null;
        this.numPages = 1;
        this.dataFields = jsFields;
        this.savedFields = new Map();
        this.linkValidationStates = new Map();
        this.linkValidationTimers = new Map();
        this.linkValidationControllers = new Map();
        this.linkValidationSeq = new Map();
        this.rotationOverride = null;
        this.renderedPages = 0;
        this.renderQueue = [];
        this.activeRenders = 0;
        this.maxConcurrentRenders = Number.isFinite(options.maxConcurrentRenders)
            ? Math.max(1, Math.floor(options.maxConcurrentRenders))
            : 2;
        this.maxRenderScale = Number.isFinite(options.maxRenderScale) ? options.maxRenderScale : 2;
        this.renderBufferPages = Number.isFinite(options.renderBufferPages) ? Math.max(0, Math.floor(options.renderBufferPages)) : 2;
        this.maxRenderedPages = Number.isFinite(options.maxRenderedPages) ? Math.max(1, Math.floor(options.maxRenderedPages)) : 12;
        this.renderCycleId = 0;
        this.isRendering = false;
        this.pendingRender = false;
        this.pendingRenderPdf = null;
        this.renderComplete = false;
        this.renderFailed = false;
        this.loadStarted = false;
        this.loadPromise = null;
        this.renderedScale = this.scale;
        this.renderScale = this.scale;
        this.renderFinishedFired = false;
        this.renderedPageNums = new Set();
        this.renderingPageNums = new Set();
        this.queuedPageNums = new Set();
        this.textLayerPageNums = new Set();
        this.textLayerRenderPromise = null;
        this.pageViewports = new Map();
        this.handPanState = null;
        this.handPanEnabled = options.handPanEnabled === true;
        this.lastWidth = window.innerWidth;
        this.lastHeight = window.innerHeight;
        this._activeLayerView = null; // { stepNumber: number, solo: boolean } | null
        this.navigationController = new PdfNavigationController(this);
        this.handPanController = new PdfHandPanController(this);
        this.layerController = new PdfLayerController(this);
        this.linkFieldValidator = new PdfLinkFieldValidator(this);
        this.formManager = new PdfFormManager(this);
        this.progressController = new PdfProgressController(this);
        this.rendererController = new PdfRendererController(this);
        this.initListeners();
        if (options.autoStart !== false) {
            this.loadDocumentWhenReady();
        }
    }

    whenDocumentReady() {
        if (document.readyState === "loading") {
            return new Promise(resolve => document.addEventListener("DOMContentLoaded", resolve, {once: true}));
        }
        return Promise.resolve();
    }

    loadDocumentWhenReady() {
        if (this.loadStarted) {
            return this.loadPromise;
        }
        this.loadStarted = true;
        this.loadPromise = this.whenDocumentReady().then(() => this.loadDocument());
        return this.loadPromise;
    }

    async loadDocument() {
        try {
            if (window.esupPdfCompatibility && !await window.esupPdfCompatibility.ready) {
                const message = document.getElementById('es-id-pdf-compatibility-messages')
                    .getAttribute(window.esupPdfCompatibility.incompatible ? 'data-browser-error' : 'data-load-error');
                this.failRender(new Error(message), message);
                return null;
            }
            if (!this.url) {
                throw new Error("PdfViewer: url est vide");
            }
            if (globalThis.pdfjsLib.GlobalWorkerOptions) {
                globalThis.pdfjsLib.GlobalWorkerOptions.workerSrc = `/vendor/pdfjs-dist/legacy/build/pdf.worker.min.mjs?version=@resource.version@`;
            }
            this.progressController.startProgress();
            const loadingTask = globalThis.pdfjsLib.getDocument({
                verbosity: 0,
                url: this.url,
                standardFontDataUrl: `/vendor/pdfjs-dist/standard_fonts/`,
                useWasm: true,
                wasmUrl: `/vendor/pdfjs-dist/wasm/`
            });
            const pdf = await loadingTask.promise;
            await this.rendererController.startRender(pdf);
            return pdf;
        } catch (error) {
            this.failRender(error, "Impossible de charger le document PDF.");
            return null;
        }
    }

    failRender(error, message = "Impossible d’afficher le document PDF.") {
        if (this.renderFailed) {
            return;
        }
        this.renderFailed = true;
        if (window.esupPdfCompatibility?.isCompatibilityError(error, false)) {
            window.esupPdfCompatibility.fail(error, false);
        }
        this.isRendering = false;
        this.pendingRender = false;
        this.pendingRenderPdf = null;
        this.renderQueue = [];
        this.activeRenders = 0;
        this.renderCycleId++;
        this.renderComplete = false;
        this.pdfDiv.style.opacity = '1';
        console.error(message, error);
        this.progressController.failProgress(message);
        this.fireEvent("renderFailed", [error]);
        document.dispatchEvent(new CustomEvent("renderFailed", {detail: error}));
    }

    initListeners() {
        const self = this;
        const delegatedListeners = new Map();
        const delegate = (type, selector, listener) => {
            let eventType = type;
            if (type === 'mouseenter') eventType = 'mouseover';
            if (type === 'mouseleave') eventType = 'mouseout';
            if (!delegatedListeners.has(eventType)) {
                const listeners = [];
                delegatedListeners.set(eventType, listeners);
                document.addEventListener(eventType, event => {
                    // Run recipient handlers before their enclosing step, as with delegated jQuery events.
                    for (let element = event.target; element instanceof Element; element = element.parentElement) {
                        for (const entry of listeners) {
                            if (!element.matches(entry.selector)) continue;
                            if ((entry.type === 'mouseenter' || entry.type === 'mouseleave') && element.contains(event.relatedTarget)) continue;
                            entry.listener(event, element);
                        }
                    }
                });
            }
            delegatedListeners.get(eventType).push({type, selector, listener});
        };

        document.getElementById('es-id-zoomin')?.addEventListener('click', () => this.zoomIn());
        document.getElementById('es-id-zoomout')?.addEventListener('click', () => this.zoomOut());
        document.getElementById('es-id-fullwidth')?.addEventListener('click', () => this.fullWidth());
        document.getElementById('es-id-fullheight')?.addEventListener('click', () => this.fullHeight());
        document.getElementById('es-id-auto-rotate')?.addEventListener('click', () => this.autoRotate());
        delegate('click', '.display-layer-btn', (e, element) => {
            const stepNumber = parseInt(element.dataset.step);
            const layerId = element.dataset.layerId;
            self.layerController.toggleLayerByStep(stepNumber, false, layerId);
        });

        delegate('click', '.toggle-layer-btn', (e, element) => {
            const stepNumber = parseInt(element.dataset.step);
            const layerId = element.dataset.layerId;
            self.layerController.toggleLayerByStep(stepNumber, true, layerId);
        });

        delegate('mouseenter', '.toggle-layer-btn', (e, element) => {
            const stepNumber = parseInt(element.dataset.step);
            const layerId = element.dataset.layerId;
            self.layerController.highlightStep(stepNumber, layerId);
        });

        delegate('mouseleave', '.toggle-layer-btn', (e, element) => {
            self.layerController.clearHighlight();
        });

        delegate('mouseenter', '.toggle-layer-div', (e, element) => {
            element.querySelector('.es-step-vertical-content')?.classList.add('bg-primary-subtle');
            if (e.target.closest('.es-recipient-layer')) {
                return;
            }
            const stepNumber = parseInt(element.dataset.step);
            const layerId = element.dataset.layerId;
            if (layerId == null) {
                return;
            }
            self.layerController.highlightStep(stepNumber, layerId);
        });

        delegate('mouseleave', '.toggle-layer-div', (e, element) => {
            element.querySelector('.es-step-vertical-content')?.classList.remove('bg-primary-subtle');
            const layerId = element.dataset.layerId;
            if (layerId == null) {
                return;
            }
            self.layerController.clearHighlight();
        });

        delegate('mouseenter', '.es-recipient-layer', (e, element) => {
            const recipient = element;
            recipient.classList.replace('bg-body-tertiary', 'bg-primary');
            recipient.classList.add('bg-opacity-25');
            self.layerController.highlightStep(Number(recipient.dataset.step), recipient.dataset.layerId,
                recipient.dataset.recipientId);
        });
        delegate('mouseleave', '.es-recipient-layer', (e, element) => {
            element.classList.replace('bg-primary', 'bg-body-tertiary');
            element.classList.remove('bg-opacity-25');
            const step = element.closest('.toggle-layer-div');
            if (step) {
                self.layerController.highlightStep(Number(step.dataset.step), step.dataset.layerId);
            } else {
                self.layerController.clearHighlight();
            }
        });

        let originalSignatureHover = null;
        delegate('mouseenter', '#es-id-original-signatures tr[data-signature-id]', async (e, element) => {
            const row = element;
            originalSignatureHover = row;
            try {
                const layerId = await self.layerController.findSignatureLayer(row.dataset.signatureId);
                if (originalSignatureHover !== row || !layerId) {
                    return;
                }
                await self.layerController.highlightStep(null, layerId);
                if (originalSignatureHover === null) {
                    self.layerController.clearHighlight();
                }
            } catch (error) {
                console.debug(error);
            }
        });
        delegate('mouseleave', '#es-id-original-signatures tr[data-signature-id]', () => {
            originalSignatureHover = null;
            self.layerController.clearHighlight();
        });

        const THRESHOLD = 100;
        const DEBOUNCE_DELAY = 100;
        let resizeTimer = null;
        window.addEventListener("resize", () => {
            clearTimeout(resizeTimer);
            resizeTimer = setTimeout(() => {
                const w = window.innerWidth;
                const h = window.innerHeight;
                const deltaW = Math.abs(w - self.lastWidth);
                const deltaH = Math.abs(h - self.lastHeight);
                if (w === self.lastWidth || (deltaW < THRESHOLD && deltaH < THRESHOLD)) return;
                self.refreshZoomForWorkspace();
                self.lastWidth = w;
                self.lastHeight = h;
            }, DEBOUNCE_DELAY);
        });
        const scrollTarget = this.navigationController.getWorkspaceElement() || window;
        scrollTarget.addEventListener('scroll', () => {
            if (!this.pdfDoc || this.renderFailed) {
                return;
            }
            clearTimeout(this.lazyRenderTimer);
            this.lazyRenderTimer = setTimeout(() => {
                this.rendererController.queueVisiblePages();
                this.rendererController.releaseDistantPages();
            }, 80);
        });
        document.getElementById('es-id-page-num')?.addEventListener('change', e => this.navigationController.scrollToPage(e.target.value));
        const storedScale = parseFloat(localStorage.getItem("scale"));
        if (Number.isFinite(storedScale) && storedScale >= 0.1) {
            this.scale = Math.floor(Math.min(storedScale, this.getMaxZoomLimit()) * 10) / 10;
            localStorage.setItem("scale", this.scale);
        } else {
            this.adjustZoom();
        }
        this.observeWorkspaceWidth();
        this.handPanController.initHandPan();
    }

    observeWorkspaceWidth() {
        const workspace = document.querySelector('.es-signrequest-main-content > .es-workspace')
            ?? this.navigationController.getWorkspaceElement();
        if (workspace == null || typeof ResizeObserver === 'undefined') {
            return;
        }
        this.workspaceObservedWidth = workspace.getBoundingClientRect().width;
        this.workspaceResizeObserver = new ResizeObserver(entries => {
            const width = entries[0]?.contentRect.width ?? workspace.getBoundingClientRect().width;
            if (Math.abs(width - this.workspaceObservedWidth) < 1) {
                return;
            }
            this.workspaceObservedWidth = width;
            clearTimeout(this.workspaceResizeTimer);
            this.workspaceResizeTimer = setTimeout(() => this.refreshZoomForWorkspace(), 120);
        });
        this.workspaceResizeObserver.observe(workspace);
    }

    animateScrollToPosition(top) {
        return this.navigationController.animateScrollToPosition(top);
    }

    setHandPanEnabled(enabled) {
        this.handPanEnabled = enabled === true;
        if (this.handPanEnabled) {
            this.handPanController.initHandPan();
        } else {
            this.handPanController.stopHandPan?.();
        }
    }

    getPageTopInPdf(pageNum) {
        return this.navigationController.getPageTopInPdf(pageNum);
    }

    getPageLeftInPdf(pageNum) {
        return this.navigationController.getPageLeftInPdf(pageNum);
    }

    set optionalContentConfigPromise(promise) {
        this._optionalContentConfigPromise = promise;
        this.eventBus.dispatch("optionalcontentconfigchanged", {
            source: this,
            promise: promise
        });
        this.refreshVisiblePages(promise);
    }

    get optionalContentConfigPromise() {
        return this._optionalContentConfigPromise;
    }

    refreshVisiblePages(configPromise) {
        if (!configPromise) {
            return;
        }
        this._isRefreshingOCG = true;
        const visiblePages = this.navigationController.getVisiblePages();
        visiblePages.forEach(pageNum => {
            if (!this.renderingPageNums.has(pageNum)) {
                this.renderedPageNums.delete(pageNum);
                this.rendererController.queuePageRender(pageNum);
            }
        });
        this.rendererController.processRenderQueue();
    }

    applyScaleWithoutRerender() {
        if (this.pdfDoc == null) {
            return false;
        }
        if (!Number.isFinite(this.renderedScale) || this.renderedScale <= 0) {
            return false;
        }
        if (this.scale > this.renderedScale) {
            return false;
        }
        const scaleRatio = this.scale / this.renderedScale;
        if (!Number.isFinite(scaleRatio) || scaleRatio <= 0) {
            return false;
        }

        for (let i = 1; i <= this.numPages; i++) {
            const container = document.getElementById(`es-id-page_${i}`);
            if (!container) {
                continue;
            }
            const renderedWidth = Number.parseFloat(container.dataset.renderedWidth || '0');
            const renderedHeight = Number.parseFloat(container.dataset.renderedHeight || '0');
            if (!Number.isFinite(renderedWidth) || !Number.isFinite(renderedHeight) || renderedWidth <= 0 || renderedHeight <= 0) {
                continue;
            }

            container.style.width = `${Math.floor(renderedWidth * scaleRatio)}px`;
            container.style.height = `${Math.floor(renderedHeight * scaleRatio)}px`;
            container.style.marginBottom = `${10 * this.scale}px`;

            const pageDiv = container.querySelector('.page');
            if (pageDiv) {
                pageDiv.style.transformOrigin = 'top left';
                pageDiv.style.transform = scaleRatio === 1 ? '' : `scale(${scaleRatio})`;
            }
        }

        this.refreshTools();
        this.navigationController.restoreScrolling();
        this.rendererController.updateHorizontalOverflowState();
        return true;
    }

    annotationLinkRemove() {
        return this.formManager.annotationLinkRemove();
    }

    checkCurrentPage(e) {
        return this.navigationController.checkCurrentPage(e);
    }

    getMobileFitScale() {
        const workspace = document.getElementById('es-id-workspace-pdf');
        if (!workspace || !document.getElementById('es-id-document-tools-overlay')
            || !window.matchMedia('(max-width: 991.98px)').matches || !this.pages.length) {
            return null;
        }
        const style = getComputedStyle(workspace);
        const availableWidth = workspace.clientWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight);
        const widestPage = Math.max(...this.pages.map(page =>
            page.getViewport({scale: 1, rotation: this.getPageRotation(page)}).width));
        return Math.max(0.01, Math.min(this.getMaxZoomLimit(), (availableWidth - 1) / widestPage));
    }

    adjustZoom() {
        this.layoutZoomMode = 'auto';
        const workspaceWidth = this.getAvailableWorkspaceWidth();
        const newScale = this.getMobileFitScale()
            ?? Math.floor(Math.min(this.getMaxZoomLimit(), workspaceWidth / 1000) * 10) / 10;
        console.info("adjust zoom to workspace width " + workspaceWidth);
        if (newScale === this.scale) {
            return;
        }
        this.scale = newScale;
        console.info('zoom in, scale = ' + this.scale);
        this.fireEvent("scaleChange", ['in']);
    }

    refreshZoomForWorkspace() {
        if (this.layoutZoomMode === 'fullHeight') {
            this.fullHeight();
            return;
        }
        if (this.layoutZoomMode === 'fullWidth') {
            this.fullWidth();
            return;
        }
        if (this.layoutZoomMode === 'manual') {
            this.constrainZoomToWorkspace();
            return;
        }
        this.adjustZoom();
    }

    getWorkspaceWidthMetrics() {
        const workspace = document.getElementById('es-id-workspace-pdf');
        const workspaceWidth = workspace ? workspace.clientWidth : window.innerWidth;
        const signaturePanel = document.getElementById('es-id-signature-panel-host');
        const panelVisible = signaturePanel != null
            && !signaturePanel.hidden
            && window.getComputedStyle(signaturePanel).display !== 'none';
        const panelWidth = panelVisible ? signaturePanel.getBoundingClientRect().width : 0;
        return {
            workspaceWidth,
            panelWidth,
            availableWidth: Math.max(1, workspaceWidth - panelWidth)
        };
    }

    getAvailableWorkspaceWidth() {
        return this.getWorkspaceWidthMetrics().availableWidth;
    }

    getMaxZoomLimit() {
        const {workspaceWidth, panelWidth} = this.getWorkspaceWidthMetrics();
        const baseLimit = (Math.round(workspaceWidth / 600 * 10) - 1) / 10;
        if (panelWidth > 0) {
            return Math.floor(Math.min(3.2, Math.max(baseLimit, 0.8)) * 10) / 10;
        }
        // On small screens, allow controlled overflow so text stays readable.
        let overflowBonus = 0;
        if (workspaceWidth < 1200) {
            overflowBonus = ((1200 - workspaceWidth) / 1200) * 1.2;
        }
        return Math.floor(Math.min(3.2, Math.max(baseLimit + overflowBonus, 1.8)) * 10) / 10;
    }

    constrainZoomToWorkspace() {
        const maxZoomLimit = this.getMaxZoomLimit();
        if (this.scale <= maxZoomLimit) {
            return false;
        }
        this.saveScrolling = Math.round(this.navigationController.getScrollTop() / this.scale);
        this.scale = maxZoomLimit;
        if (this.pdfDoc) {
            this.fireEvent("scaleChange", ['out']);
        }
        return true;
    }

    async startRender(pdf) {
        return this.rendererController.startRender(pdf);
    }

    scrollToPage(num) {
        return this.navigationController.scrollToPage(num);
    }

    enableScrollBtn() {
        for (const id of ['es-id-prev', 'es-id-next', 'es-id-page-num']) {
            const element = document.getElementById(id);
            if (element != null) element.readOnly = false;
        }
    }

    disableScrollBtn() {
        for (const id of ['es-id-prev', 'es-id-next', 'es-id-page-num']) {
            const element = document.getElementById(id);
            if (element != null) element.readOnly = true;
        }
    }

    refreshTools() {
        document.getElementById('es-id-page-num').value = this.pageNum;
        document.getElementById('es-id-zoom').textContent = Math.round(100 * this.scale);
        if(this.pdfDoc.numPages === 1) {
            if((this.pageNum === this.numPages || this.numPages === 1) && !this.viewed) {
                this.viewed = true;
                this.fireEvent("reachEnd", ['ok']);
            }
            this.disableScrollBtn();
        }
    }

    getPageRotation(page) {
        if (this.rotationOverride == null) {
            return page.rotate;
        }
        return this.rotationOverride;
    }

    async promiseSaveValues() {
        return this.formManager.promiseSaveValues();
    }

    saveValues(items) {
        return this.formManager.saveValues(items);
    }

    prevPage() {
        return this.navigationController.prevPage();
    }

    nextPage() {
        return this.navigationController.nextPage();
    }

    zoomInit(e) {
        this.layoutZoomMode = 'manual';
        this.saveScrolling = Math.round(this.navigationController.getScrollTop() / this.scale);
        this.scale = Math.min(1.2, this.getMaxZoomLimit());
        console.info('zoom in, scale = ' + this.scale);
        this.fireEvent("scaleChange", ['in']);
    }

    zoomIn(e) {
        this.layoutZoomMode = 'manual';
        const maxZoomLimit = this.getMaxZoomLimit();
        if (this.scale >= maxZoomLimit) {
            return;
        }
        this.saveScrolling = Math.round(this.navigationController.getScrollTop() / this.scale);
        this.scale = Math.min(maxZoomLimit, (Math.floor(Math.round(this.scale * 1000) / 100) + 1) / 10);
        console.info('zoom in, scale = ' + this.scale);
        this.fireEvent("scaleChange", ['in']);
    }

    zoomOut(e) {
        this.layoutZoomMode = 'manual';
        const workspaceWidth = this.getAvailableWorkspaceWidth();
        // On small screens, keep a higher minimum zoom to preserve readability.
        const smallScreenPenalty = workspaceWidth < 1200
            ? ((1200 - workspaceWidth) / 1200) * 0.5
            : 0;
        const minZoomLimit = Math.floor(Math.min(0.9, Math.max(0.2 + smallScreenPenalty, 0.2)) * 10) / 10;
        if (this.scale <= minZoomLimit) {
            return;
        }
        this.saveScrolling = Math.round(this.navigationController.getScrollTop() / this.scale);
        this.scale = Math.max(minZoomLimit, (Math.ceil(Math.round(this.scale * 1000) / 100) - 1) / 10);
        console.info('zoom out, scale = ' + this.scale);
        this.fireEvent("scaleChange", ['out']);
    }

    fullWidth() {
        this.layoutZoomMode = 'fullWidth';
        this.setSignaturePanelHidden(true);
        const workspaceWidth = this.getAvailableWorkspaceWidth();
        const newScale = Math.min(this.getMaxZoomLimit(), (Math.floor(workspaceWidth / 600 * 10) - 1) / 10);
        console.info("full width " + newScale);
        if (newScale !== this.scale) {
            this.saveScrolling = Math.round(this.navigationController.getScrollTop() / this.scale);
            this.scale = newScale;
            console.info('zoom in, scale = ' + this.scale);
            this.fireEvent("scaleChange", ['in']);
        }
    }

    setSignaturePanelHidden(hidden) {
        document.getElementById('es-id-signature-panel-host')?.dispatchEvent(new CustomEvent(
            'signaturePanelVisibilityRequested',
            {detail: {hidden}}
        ));
    }

    fullHeight() {
        this.layoutZoomMode = 'fullHeight';
        this.setSignaturePanelHidden(false);
        const newScale = this.getMaxZoomLimit();
        console.info("full height " + newScale);
        if (newScale !== this.scale) {
            this.saveScrolling = Math.round(this.navigationController.getScrollTop() / this.scale);
            this.scale = newScale;
            console.info('zoom in, scale = ' + this.scale);
            this.fireEvent("scaleChange", ['in']);
        }
    }

    autoRotate() {
        console.info('rotate left');
        this.rotationOverride = this.rotationOverride === 0 ? null : 0;
        const autorotatebtn = document.getElementById("es-id-auto-rotate");
        for (const name of ["btn-light", "btn-dark"]) autorotatebtn?.classList.toggle(name);
        for (const name of ["btn-outline-dark", "border-dark"]) autorotatebtn?.classList.toggle(name);
        for (const child of autorotatebtn?.children ?? []) {
            child.classList.toggle("fi-rr-navigation");
            child.classList.toggle("fi-rr-compass-north");
        }
        this.rendererController.startRender(this.pdfDoc)
        this.fireEvent("rotate", ['left']);
    }

    checkForm() {
        return this.formManager.checkForm();
    }
}
