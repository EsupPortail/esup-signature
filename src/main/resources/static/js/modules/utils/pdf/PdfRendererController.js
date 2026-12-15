export class PdfRendererController {

    constructor(viewer) {
        this.viewer = viewer;
        this.textLayerRenderPromises = new Map();
    }

    async startRender(pdf) {
        if (pdf != null && this.viewer.pdfDoc == null) {
            this.viewer.pdfDoc = pdf;
        }
        if (this.viewer.pdfDoc == null) {
            return;
        }
        this.viewer.renderFailed = false;
        if (this.viewer.isRendering || this.viewer.activeRenders > 0 || this.viewer.renderQueue.length > 0) {
            this.viewer.pendingRender = true;
            this.viewer.pendingRenderPdf = pdf ?? this.viewer.pdfDoc;
            return;
        }

        this.viewer.isRendering = true;
        if (this.viewer.renderedPageNums.size > 0) {
            try {
                await this.viewer.formManager.promiseSaveValues();
            } catch (error) {
                this.viewer.isRendering = false;
                throw error;
            }
        }
        this.viewer.renderComplete = false;
        this.viewer.renderFinishedFired = false;
        this.viewer.pendingRender = false;
        this.viewer.pendingRenderPdf = null;
        this.viewer.renderScale = this.getTargetRenderScale();
        this.clearInitialRenderTransform();
        const currentRenderCycleId = ++this.viewer.renderCycleId;
        this.viewer.fireEvent("renderStarted", ['ok']);
        this.viewer.pdfDiv.style.opacity = '0';
        this.viewer.numPages = this.viewer.pdfDoc.numPages;
        document.getElementById('es-id-page-count').textContent = this.viewer.pdfDoc.numPages;
        this.viewer.renderedPages = 0;
        this.viewer.pages = [];
        this.viewer.renderQueue = [];
        this.viewer.renderedPageNums.clear();
        this.viewer.renderingPageNums.clear();
        this.viewer.queuedPageNums.clear();
        this.viewer.textLayerPageNums.clear();
        this.textLayerRenderPromises.clear();
        this.viewer.textLayerRenderPromise = null;
        this.viewer.pageViewports.clear();
        this.viewer.activeRenders = 0;
        this.viewer.disableScrollBtn();
        this.viewer.progressController.resetProgress();
        this.viewer.progressController.startProgress();

        try {
            const config = await this.viewer.pdfDoc.getOptionalContentConfig().catch(e => {
                console.error("Error getting optional content config: " + e);
                return null;
            });
            this.viewer._optionalContentConfigPromise = Promise.resolve(config);
        } catch (e) {
            console.error("Error getting optional content config: " + e);
            this.viewer._optionalContentConfigPromise = Promise.resolve(null);
        }

        await this.preparePagePlaceholders();
        this.queueVisiblePages();
        this.processRenderQueue(currentRenderCycleId);

        this.viewer.refreshTools();
        this.viewer.fireEvent("ready", ['ok']);
    }

    processRenderQueue(renderCycleId = this.viewer.renderCycleId) {
        if (this.viewer.renderFailed) {
            return;
        }
        while (this.viewer.activeRenders < this.viewer.maxConcurrentRenders && this.viewer.renderQueue.length > 0) {
            const pageNum = this.viewer.renderQueue.shift();
            this.viewer.queuedPageNums.delete(pageNum);
            if (this.viewer.renderedPageNums.has(pageNum) || this.viewer.renderingPageNums.has(pageNum)) {
                continue;
            }
            this.viewer.renderingPageNums.add(pageNum);
            this.viewer.activeRenders++;

            this.viewer.pdfDoc.getPage(pageNum).then(page => {
                return this.renderTask(page, pageNum, this.viewer._optionalContentConfigPromise.catch(e => {
                    console.error("Error in optionalContentConfigPromise: " + e);
                    return null;
                }), renderCycleId);
            }).then(async () => {
                this.viewer.activeRenders = Math.max(0, this.viewer.activeRenders - 1);
                this.viewer.renderingPageNums.delete(pageNum);
                if (this.viewer.renderFailed) {
                    return;
                }
                if (renderCycleId !== this.viewer.renderCycleId) {
                    if (this.viewer.activeRenders === 0 && this.viewer.pendingRender) {
                        this.viewer.isRendering = false;
                        const pendingPdf = this.viewer.pendingRenderPdf ?? this.viewer.pdfDoc;
                        this.viewer.pendingRender = false;
                        this.viewer.pendingRenderPdf = null;
                        await this.startRender(pendingPdf);
                    }
                    return;
                }
                this.viewer.renderedPages++;
                this.viewer.progressController.updateRenderProgress();
                this.viewer.renderedPageNums.add(pageNum);
                this.releaseDistantPages();

                if(this.viewer.renderQueue.length === 0 && this.viewer.activeRenders === 0) {
                    this.viewer.isRendering = false;
                    if (this.viewer.pendingRender) {
                        const pendingPdf = this.viewer.pendingRenderPdf ?? this.viewer.pdfDoc;
                        this.viewer.pendingRender = false;
                        this.viewer.pendingRenderPdf = null;
                        await this.startRender(pendingPdf);
                        return;
                    }
                    if (this.viewer._isRefreshingOCG) {
                        this.viewer._isRefreshingOCG = false;
                        this.viewer.layerController.applyLinkAnnotationsVisibility().catch(err => console.error('Erreur masquage liens OCG:', err));
                    } else {
                        await this.finishInitialRender();
                    }
                } else {
                    this.processRenderQueue(renderCycleId);
                }
            })
                .catch(async err => {
                    this.viewer.renderingPageNums.delete(pageNum);
                    if (this.viewer.renderFailed || renderCycleId !== this.viewer.renderCycleId) {
                        this.viewer.activeRenders = Math.max(0, this.viewer.activeRenders - 1);
                        if (this.viewer.activeRenders === 0 && this.viewer.pendingRender) {
                            this.viewer.isRendering = false;
                            const pendingPdf = this.viewer.pendingRenderPdf ?? this.viewer.pdfDoc;
                            this.viewer.pendingRender = false;
                            this.viewer.pendingRenderPdf = null;
                            await this.startRender(pendingPdf);
                        }
                        return;
                    }
                    console.error(`Erreur rendu page ${pageNum}:`, err);
                    this.viewer.activeRenders = Math.max(0, this.viewer.activeRenders - 1);
                    this.viewer._isRefreshingOCG = false;
                    this.viewer.failRender(err, "Impossible de rendre la page " + pageNum + " du document PDF.");
                });
        }
    }

    async preparePagePlaceholders() {
        this.viewer.layerController.disposeLocalAnnotationInteractions(this.viewer.pdfDiv);
        this.viewer.pdfDiv.querySelectorAll('.es-pdf-page').forEach(pageElement => pageElement.remove());
        for (let i = 1; i <= this.viewer.numPages; i++) {
            const page = await this.viewer.pdfDoc.getPage(i);
            this.viewer.pages.push(page);
        }
        if (this.viewer.layoutZoomMode === 'auto') {
            this.viewer.scale = this.viewer.getMobileFitScale() ?? this.viewer.scale;
        }
        this.viewer.scale = Math.min(this.viewer.scale, this.viewer.getMaxZoomLimit());
        for (let i = 1; i <= this.viewer.numPages; i++) {
            const page = this.viewer.pages[i - 1];
            const pageRotation = this.viewer.getPageRotation(page);
            const viewport = page.getViewport({
                scale: this.viewer.renderScale,
                rotation: pageRotation
            });
            this.viewer.pageViewports.set(i, viewport);
            const renderedWidth = Math.floor(viewport.width);
            const renderedHeight = Math.floor(viewport.height);
            const scaleRatio = this.getDisplayScaleRatio();
            const displayWidth = Math.floor(renderedWidth * scaleRatio);
            const displayHeight = Math.floor(renderedHeight * scaleRatio);
            const container = document.createElement("div");
            container.id = `es-id-page_${i}`;
            container.setAttribute("page-num", i);
            container.className = "es-drop-shadows es-pdf-page";
            container.style.marginBottom = `${10 * this.viewer.scale}px`;
            container.style.width = `${displayWidth}px`;
            container.style.height = `${displayHeight}px`;
            container.style.overflow = 'hidden';
            container.dataset.renderedWidth = `${renderedWidth}`;
            container.dataset.renderedHeight = `${renderedHeight}`;
            container.dataset.pdfRendered = "false";
            this.viewer.pdfDiv.appendChild(container);
            placementInteractions.drop(container, {
                drop: (event, ui) => ui.helper.setAttribute("page", i)
            });
        }
        this.updateHorizontalOverflowState();
    }

    queueVisiblePages() {
        if (!this.viewer.pdfDoc || this.viewer.renderFailed) {
            return;
        }
        const pagesToRender = this.getPagesAroundViewport();
        pagesToRender.forEach(pageNum => this.queuePageRender(pageNum));
        this.processRenderQueue();
    }

    queuePageRender(pageNum) {
        if (!Number.isFinite(pageNum) || pageNum < 1 || pageNum > this.viewer.numPages) {
            return;
        }
        if (this.viewer.renderedPageNums.has(pageNum) || this.viewer.renderingPageNums.has(pageNum) || this.viewer.queuedPageNums.has(pageNum)) {
            return;
        }
        this.viewer.renderQueue.push(pageNum);
        this.viewer.queuedPageNums.add(pageNum);
    }

    getPagesAroundViewport(extraPages = this.viewer.renderBufferPages) {
        const visiblePages = this.viewer.navigationController.getVisiblePages();
        const pages = new Set();
        if (visiblePages.length === 0) {
            const currentPage = Math.min(Math.max(this.viewer.pageNum || 1, 1), this.viewer.numPages);
            for (let i = currentPage - extraPages; i <= currentPage + extraPages; i++) {
                if (i >= 1 && i <= this.viewer.numPages) {
                    pages.add(i);
                }
            }
        }
        visiblePages.forEach(pageNum => {
            for (let i = pageNum - extraPages; i <= pageNum + extraPages; i++) {
                if (i >= 1 && i <= this.viewer.numPages) {
                    pages.add(i);
                }
            }
        });
        return Array.from(pages).sort((a, b) => a - b);
    }

    releaseDistantPages() {
        if (!this.viewer.pdfDoc || this.viewer.renderedPageNums.size <= this.viewer.maxRenderedPages) {
            return;
        }
        const pagesToKeep = new Set(this.getPagesAroundViewport(this.viewer.renderBufferPages + 1));
        for (const pageNum of Array.from(this.viewer.renderedPageNums)) {
            if (pagesToKeep.has(pageNum)) {
                continue;
            }
            const container = document.getElementById(`es-id-page_${pageNum}`);
            if (!container) {
                this.viewer.renderedPageNums.delete(pageNum);
                continue;
            }
            this.viewer.layerController.disposeLocalAnnotationInteractions(container);
            container.querySelectorAll('.canvasWrapper, .annotationLayer, .es-layer-backdrop').forEach(element => element.remove());
            container.dataset.pdfRendered = "false";
            this.viewer.renderedPageNums.delete(pageNum);
        }
    }

    async finishInitialRender() {
        if (this.viewer.renderFinishedFired) {
            this.viewer.enableScrollBtn();
            return;
        }
        this.viewer.renderFinishedFired = true;
        this.viewer.renderedScale = this.viewer.renderScale;
        this.viewer.applyScaleWithoutRerender();
        this.clearInitialRenderTransform();
        try {
            await this.postRenderAll();
            this.viewer.progressController.stopProgress();
            this.viewer.enableScrollBtn();
            this.viewer.fireEvent("renderFinished", ['ok']);
            document.dispatchEvent(new Event("renderFinished"));
            this.viewer.renderComplete = true;
            this.viewer.fireEvent("renderComplete", ['ok']);
            this.ensureAllTextLayers();
        } catch (error) {
            this.viewer.failRender(error, "Impossible de finaliser l’affichage du document PDF.");
        }
    }

    ensureAllTextLayers() {
        if (!globalThis.pdfjsViewer?.TextLayerBuilder) {
            return;
        }
        if (this.viewer.textLayerRenderPromise) {
            return;
        }
        const renderCycleId = this.viewer.renderCycleId;
        this.viewer.textLayerRenderPromise = (async () => {
            for (let pageNum = 1; pageNum <= this.viewer.numPages; pageNum++) {
                if (this.viewer.renderFailed || renderCycleId !== this.viewer.renderCycleId) {
                    return;
                }
                await this.ensureTextLayer(pageNum, renderCycleId).catch(error => {
                    console.error("Impossible de rendre la couche texte de la page " + pageNum, error);
                });
                await new Promise(resolve => window.setTimeout(resolve, 0));
            }
        })().finally(() => {
            this.viewer.textLayerRenderPromise = null;
        });
    }

    ensureTextLayer(pageNum, renderCycleId = this.viewer.renderCycleId) {
        const key = renderCycleId + ':' + pageNum;
        if (!this.textLayerRenderPromises.has(key)) {
            const promise = this.renderTextLayer(pageNum, renderCycleId).finally(() => {
                this.textLayerRenderPromises.delete(key);
            });
            this.textLayerRenderPromises.set(key, promise);
        }
        return this.textLayerRenderPromises.get(key);
    }

    async renderTextLayer(pageNum, renderCycleId = this.viewer.renderCycleId) {
        if (this.viewer.textLayerPageNums.has(pageNum)) {
            return;
        }
        const container = document.getElementById(`es-id-page_${pageNum}`);
        const viewport = this.viewer.pageViewports.get(pageNum);
        if (!container || !viewport || container.querySelector('.textLayer')) {
            if (container?.querySelector('.textLayer')) {
                this.configureTextLayer(container.querySelector('.textLayer'), pageNum);
                this.viewer.textLayerPageNums.add(pageNum);
            }
            return;
        }
        const page = this.viewer.pages[pageNum - 1] ?? await this.viewer.pdfDoc.getPage(pageNum);
        if (renderCycleId !== this.viewer.renderCycleId) {
            return;
        }
        this.viewer.pages[pageNum - 1] = page;
        const renderedWidth = Number.parseFloat(container.dataset.renderedWidth || '0');
        const renderedHeight = Number.parseFloat(container.dataset.renderedHeight || '0');
        const scaleRatio = this.getDisplayScaleRatio();
        const pageDiv = this.ensurePageDiv(container, renderedWidth, renderedHeight, scaleRatio);
        this.configurePageScale(pageDiv, viewport);
        const textLayerBuilder = new globalThis.pdfjsViewer.TextLayerBuilder({
            pdfPage: page,
            onAppend: textLayerDiv => {
                if (renderCycleId === this.viewer.renderCycleId) {
                    this.configureTextLayer(textLayerDiv, pageNum);
                    pageDiv.appendChild(textLayerDiv);
                }
            }
        });
        await textLayerBuilder.render({viewport});
        if (renderCycleId !== this.viewer.renderCycleId) {
            return;
        }
        const textLayer = pageDiv.querySelector('.textLayer');
        if (textLayer) {
            this.viewer.textLayerPageNums.add(pageNum);
        }
    }

    configurePageScale(pageDiv, viewport) {
        // Standalone PDFPageView needs the same scale variables as PDF.js's .pdfViewer .page.
        pageDiv.style.setProperty('--scale-factor', viewport.scale);
        pageDiv.style.setProperty('--user-unit', viewport.userUnit);
        pageDiv.style.setProperty('--total-scale-factor', 'calc(var(--scale-factor) * var(--user-unit))');
        pageDiv.style.setProperty('--scale-round-x', '1px');
        pageDiv.style.setProperty('--scale-round-y', '1px');
    }

    configureTextLayer(textLayer, pageNum) {
        textLayer.id = 'es-id-page-text_' + pageNum;
        textLayer.tabIndex = 0;
        if (pageNum === 1 && document.getElementById('es-id-document-keyboard-help') != null
                && document.getElementById('es-id-document-signature-link') != null) {
            textLayer.setAttribute('aria-describedby', 'es-id-document-keyboard-help');
        }
    }

    ensurePageDiv(container, renderedWidth, renderedHeight, scaleRatio) {
        let pageDiv = container.querySelector('.page');
        if (!pageDiv) {
            pageDiv = document.createElement('div');
            pageDiv.className = 'page';
            pageDiv.style.position = 'relative';
            pageDiv.style.padding = '0';
            pageDiv.style.margin = '0';
            pageDiv.style.transformOrigin = 'top left';
            container.appendChild(pageDiv);
        }
        pageDiv.style.width = `${renderedWidth}px`;
        pageDiv.style.height = `${renderedHeight}px`;
        pageDiv.style.transform = scaleRatio === 1 ? '' : `scale(${scaleRatio})`;
        return pageDiv;
    }

    clearInitialRenderTransform() {
        Object.assign(this.viewer.pdfDiv.style, {
            transform: '',
            transformOrigin: '',
        });
    }

    getDisplayScaleRatio() {
        const scaleRatio = this.viewer.scale / this.viewer.renderScale;
        if (!Number.isFinite(scaleRatio) || scaleRatio <= 0) {
            return 1;
        }
        return scaleRatio;
    }

    getTargetRenderScale() {
        let renderScale = 2.5;
        if (Number.isFinite(this.viewer.maxRenderScale) && this.viewer.maxRenderScale > 0) {
            renderScale = this.viewer.maxRenderScale;
        }
        if (Number.isFinite(this.viewer.scale) && this.viewer.scale > renderScale) {
            renderScale = this.viewer.scale;
        }
        return renderScale;
    }

    clearPageContent(container) {
        // Repeated signature previews belong to the placement, not to the PDF render cycle.
        const previews = Array.from(container.querySelectorAll(':scope > [data-es-repeat-signature]'));
        container.replaceChildren(...previews);
    }

    async renderTask(page, i, configPromise, renderCycleId = this.viewer.renderCycleId) {
        return new Promise((resolve, reject) => {
            let container = document.getElementById(`es-id-page_${i}`);
            if (!container) {
                container = document.createElement("div");
                container.id = `es-id-page_${i}`;
                container.setAttribute("page-num", i);
                container.className = "es-drop-shadows es-pdf-page";
                container.style.marginBottom = `${10 * this.viewer.scale}px`;
                this.insertPageAtCorrectPosition(container, i);
            } else {
                this.viewer.layerController.disposeLocalAnnotationInteractions(container);
                this.clearPageContent(container);
                container.style.marginBottom = `${10 * this.viewer.scale}px`;
            }
            placementInteractions.drop(container, {
                drop: (event, ui) => ui.helper.setAttribute("page", i)
            });

            const pageRotation = this.viewer.getPageRotation(page);

            const viewport = page.getViewport({
                scale: this.viewer.renderScale,
                rotation: pageRotation
            });
            const renderedWidth = Math.floor(viewport.width);
            const renderedHeight = Math.floor(viewport.height);
            const scaleRatio = this.getDisplayScaleRatio();
            const displayWidth = Math.floor(renderedWidth * scaleRatio);
            const displayHeight = Math.floor(renderedHeight * scaleRatio);
            container.style.width = `${displayWidth}px`;
            container.style.height = `${displayHeight}px`;
            container.style.overflow = 'hidden';
            container.style.visibility = 'hidden';

            const pdfPageView = new pdfjsViewer.PDFPageView({
                eventBus: this.viewer.eventBus,
                container: container,
                id: i,
                // PDFPageView applies the PDF-to-CSS unit conversion internally.
                scale: this.viewer.renderScale / pdfjsLib.PixelsPerInch.PDF_TO_CSS_UNITS,
                defaultViewport: viewport,
                useOnlyCssZoom: true,
                defaultZoomDelay: 0,
                textLayerMode: 1,
                // PDF.js 6.1+ otherwise hides the native selection and expects the full viewer to paint it.
                enableSelectionRendering: false,
                annotationMode: pdfjsLib.AnnotationMode.ENABLE_FORMS,
                optionalContentConfigPromise: configPromise
            });

            pdfPageView.setPdfPage(page);
            this.configurePageScale(pdfPageView.div, pdfPageView.viewport);

            pdfPageView.draw().then(async () => {
                if (renderCycleId !== this.viewer.renderCycleId || this.viewer.pendingRender) {
                    resolve("obsolete");
                    return;
                }
                const container = document.getElementById(`es-id-page_${i}`);
                if (!container) {
                    if (renderCycleId !== this.viewer.renderCycleId || this.viewer.pendingRender) {
                        resolve("obsolete");
                        return;
                    }
                    reject(new Error("Container disparu"));
                    return;
                }
                const canvas = container.querySelector('canvas');
                if (!canvas) {
                    if (renderCycleId !== this.viewer.renderCycleId || this.viewer.pendingRender) {
                        resolve("obsolete");
                        return;
                    }
                    reject(new Error("Pas de canvas"));
                    return;
                }
                if (document.documentElement.hasAttribute('data-es-high-contrast')) {
                    canvas.setAttribute('aria-hidden', 'true');
                }
                canvas.style.width = `${renderedWidth}px`;
                canvas.style.height = `${renderedHeight}px`;
                const canvasWrapper = container.querySelector('.canvasWrapper');
                if (canvasWrapper) {
                    canvasWrapper.style.width = `${renderedWidth}px`;
                    canvasWrapper.style.height = `${renderedHeight}px`;
                    canvasWrapper.style.padding = '0';
                    canvasWrapper.style.margin = '0';
                    canvasWrapper.style.overflow = 'hidden';
                }
                const pageDiv = container.querySelector('.page');
                if (pageDiv) {
                    pageDiv.style.width = `${renderedWidth}px`;
                    pageDiv.style.height = `${renderedHeight}px`;
                    pageDiv.style.padding = '0';
                    pageDiv.style.margin = '0';
                    pageDiv.style.transformOrigin = 'top left';
                    pageDiv.style.transform = scaleRatio === 1 ? '' : `scale(${scaleRatio})`;
                }
                container.style.width = `${displayWidth}px`;
                container.style.height = `${displayHeight}px`;
                container.style.overflow = 'hidden';
                container.dataset.renderedWidth = `${renderedWidth}`;
                container.dataset.renderedHeight = `${renderedHeight}`;
                const layerWidth = renderedWidth;
                const layerHeight = renderedHeight;
                const annotationLayer = container.querySelector('.annotationLayer');
                if (annotationLayer) {
                    annotationLayer.setAttribute("data-main-rotation", pageRotation);
                    annotationLayer.style.width = `${layerWidth}px`;
                    annotationLayer.style.height = `${layerHeight}px`;
                    annotationLayer.style.setProperty('--scale-factor', viewport.scale);
                    annotationLayer.style.setProperty('--total-scale-factor', viewport.scale * viewport.userUnit);
                }
                const textLayer = container.querySelector('.textLayer');
                if (textLayer) {
                    this.configureTextLayer(textLayer, i);
                    this.viewer.textLayerPageNums.add(i);
                }
                this.viewer.pages[i - 1] = page;
                await this.postRender(page);
                const annotations = await page.getAnnotations();
                this.viewer.formManager.restoreValues(annotations);
                this.viewer.formManager.annotationLinkTargetBlank();
                await this.viewer.layerController.applyLinkAnnotationsVisibilityForPage(i, null)
                    .catch(err => console.error('Erreur masquage liens OCG page ' + i + ':', err));
                this.viewer.highlighter.updatePageBackdrop(container);
                container.dataset.pdfRendered = "true";
                container.style.visibility = '';
                this.updateHorizontalOverflowState();
                resolve("ok");
            }).catch(err => {
                if (renderCycleId !== this.viewer.renderCycleId || this.viewer.pendingRender) {
                    resolve("obsolete");
                    return;
                }
                console.error("Erreur dans pdfPageView.draw() page", i, ":", err);
                reject(err);
            });
        });
    }

    insertPageAtCorrectPosition(container, pageNum) {
        const pdfDivElement = this.viewer.pdfDiv;
        const allPages = pdfDivElement.querySelectorAll('.es-pdf-page');
        let inserted = false;
        for (let page of allPages) {
            const currentPageNum = parseInt(page.getAttribute('page-num'));
            if (currentPageNum > pageNum) {
                pdfDivElement.insertBefore(container, page);
                inserted = true;
                break;
            }
        }
        if (!inserted) {
            pdfDivElement.appendChild(container);
        }
    }

    async postRenderAll() {
        this.viewer.formManager.annotationLinkTargetBlank();
        await this.viewer.formManager.promiseRestoreValue();
        this.viewer.navigationController.restoreScrolling();
        this.updateHorizontalOverflowState();
        await this.viewer.layerController.applyLinkAnnotationsVisibility().catch(err => console.error('Erreur postRenderAll liens OCG:', err));
    }

    updateHorizontalOverflowState() {
        const workspace = this.viewer.navigationController.getWorkspaceElement();
        if (!workspace) {
            return;
        }
        workspace.style.overflowX = 'auto';
        const firstPage = document.getElementById('es-id-page_1');
        if (!firstPage) {
            return;
        }
        const hasHorizontalOverflow = firstPage.offsetWidth > workspace.clientWidth;
        if (hasHorizontalOverflow) {
            workspace.style.setProperty('justify-content', 'flex-start', 'important');
        } else {
            workspace.style.removeProperty('justify-content');
        }
        let alignItems = 'center';
        if (hasHorizontalOverflow) alignItems = 'flex-start';
        this.viewer.pdfDiv.style.alignItems = alignItems;
        if (!hasHorizontalOverflow) {
            workspace.scrollLeft = 0;
        }
    }

    async postRender(page) {
        await this.viewer.formManager.promiseRenderForm(false, page);
        console.groupEnd();
    }
}
