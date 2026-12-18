import {cloneTemplate} from "../utils/DomTemplates.js?version=@resource.version@";
import {getDocument, GlobalWorkerOptions} from "/vendor/pdfjs-dist/legacy/build/pdf.mjs?version=@resource.version@";

GlobalWorkerOptions.workerSrc = `/vendor/pdfjs-dist/legacy/build/pdf.worker.min.mjs?version=@resource.version@`;

(() => {
            const urlProfil = document.body.dataset.esupSignrequestProfilePath || 'user';
            const signRequestId = document.body.dataset.esupSignrequestId || '0';

            const attachmentsTbody = document.getElementById('es-id-attachments-tbody');
            const linksTbody = document.getElementById('es-id-links-tbody');
            const attachmentTableWrapper = document.getElementById('es-id-attachment-table-wrapper');
            const linksTableWrapper = document.getElementById('es-id-links-table-wrapper');
            const emptyState = document.getElementById('es-id-attachment-empty-state');
            const addAttachmentForm = document.getElementById('es-id-add-attachment-form');
            const feedback = document.getElementById('es-id-attachment-feedback');
            const previewModalsContainer = document.getElementById('es-id-attachment-preview-modals');
            const attachmentBadge = document.getElementById('es-id-attachment-badge');
            const DEFAULT_PDF_SCALE = 1.5;
            const MIN_PDF_SCALE = 0.5;
            const MAX_PDF_SCALE = 2.5;
            const PDF_SCALE_STEP = 0.25;
            const MIN_PDF_PREVIEW_LOADING_MS = 300;
            const pdfPreviewState = new Map();

            function escapeHtml(value) {
                return String(value ?? '')
                    .replace(/&/g, '&amp;')
                    .replace(/</g, '&lt;')
                    .replace(/>/g, '&gt;')
                    .replace(/"/g, '&quot;')
                    .replace(/'/g, '&#039;');
            }

            function showMessage(type, message) {
                const normalizedType = ['success', 'error', 'warn', 'info', 'custom'].includes(type) ? type : 'info';
                const sanitizedMessage = escapeHtml(message);
                if (typeof window.showSnackbar === 'function') {
                    if (feedback) {
                        feedback.innerHTML = '';
                    }
                    window.showSnackbar(sanitizedMessage, normalizedType, {
                        delay: normalizedType === 'success' ? 2000 : 4000
                    });
                    return;
                }
                if (!feedback) {
                    return;
                }
                const alertClass = normalizedType === 'error' ? 'danger' : 'success';
                const alert = cloneTemplate('es-id-alert-template');
                alert.querySelector('.alert').classList.add(`alert-${alertClass}`);
                alert.querySelector('span').textContent = message;
                feedback.replaceChildren(alert);
            }

            function updateAttachmentBadge() {
                if (!attachmentBadge) {
                    return;
                }
                const count = (attachmentsTbody?.children.length || 0) + (linksTbody?.children.length || 0);
                attachmentBadge.textContent = String(count);
                attachmentBadge.classList.toggle('d-none', count === 0);
            }

            function updateEmptyState() {
                const hasAttachments = !!attachmentsTbody && attachmentsTbody.children.length > 0;
                const hasLinks = !!linksTbody && linksTbody.children.length > 0;
                if (attachmentTableWrapper) {
                    attachmentTableWrapper.style.display = hasAttachments ? '' : 'none';
                }
                if (linksTableWrapper) {
                    linksTableWrapper.style.display = hasLinks ? '' : 'none';
                }
                if (emptyState) {
                    emptyState.style.display = (!hasAttachments && !hasLinks) ? '' : 'none';
                }
                updateAttachmentBadge();
            }

            function updateAttachmentValidationState(payload) {
                if (typeof payload?.attachmentRequire === 'boolean') {
                    document.body.dataset.esupAttachmentRequire = String(payload.attachmentRequire);
                }
                if (typeof payload?.attachmentAlert === 'boolean') {
                    document.body.dataset.esupAttachmentAlert = String(payload.attachmentAlert);
                }
            }

            function isPdfFile(fileName) {
                return String(fileName || '').toLowerCase().endsWith('.pdf');
            }

            function ensurePdfPreviewLinkStyles() {
                if (document.getElementById('es-id-pdf-preview-link-style')) {
                    return;
                }
                const style = document.createElement('style');
                style.id = 'es-id-pdf-preview-link-style';
                style.textContent = `
                    .es-esup-pdf-preview-page {
                        position: relative;
                    }
                    .pdf-preview-links-layer {
                        position: absolute;
                        inset: 0;
                        z-index: 2;
                        pointer-events: none;
                    }
                    .pdf-preview-link {
                        position: absolute;
                        display: block;
                        cursor: pointer;
                        pointer-events: auto;
                    }
                    .pdf-preview-link > a {
                        display: block;
                        width: 100%;
                        height: 100%;
                    }
                `;
                document.head.appendChild(style);
            }

            function getPdfPreviewState(modalElement) {
                if (!modalElement) {
                    return null;
                }
                const attachmentId = modalElement.dataset.attachmentId;
                if (!attachmentId) {
                    return null;
                }
                if (!pdfPreviewState.has(attachmentId)) {
                    pdfPreviewState.set(attachmentId, {
                        pdf: null,
                        scale: DEFAULT_PDF_SCALE,
                        loadingPromise: null,
                        renderPromise: null,
                        loadingStartedAt: 0,
                        modalShown: false
                    });
                }
                return pdfPreviewState.get(attachmentId);
            }

            function updatePdfZoomLabel(modalElement, scale) {
                const zoomLabel = modalElement?.querySelector('.js-esup-filepond-pdf-zoom-value');
                if (!zoomLabel || typeof scale !== 'number' || Number.isNaN(scale)) {
                    return;
                }
                zoomLabel.textContent = `${Math.round(scale * 100)}%`;
            }

            function getPdfPreviewContainer(modalElement) {
                return modalElement?.querySelector('.es-esup-filepond-preview-pdf');
            }

            function setPdfZoomControlsVisible(modalElement, visible) {
                modalElement?.querySelector('.es-js-esup-filepond-pdf-zoom-controls')?.classList.toggle('d-none', !visible);
            }

            function showPdfPreviewLoading(container) {
                if (!container) {
                    return;
                }
                container.setAttribute('aria-busy', 'true');
                container.replaceChildren(cloneTemplate('es-id-file-preview-loading-template'));
            }

            function waitForPdfPreviewReveal(modalElement, state) {
                const waits = [];
                const startedAt = state?.loadingStartedAt || performance.now();
                const remainingDelay = MIN_PDF_PREVIEW_LOADING_MS - (performance.now() - startedAt);
                if (remainingDelay > 0) {
                    waits.push(new Promise(resolve => window.setTimeout(resolve, remainingDelay)));
                }
                if (!state?.modalShown) {
                    waits.push(new Promise(resolve => modalElement.addEventListener('shown.bs.modal', resolve, { once: true })));
                }
                return Promise.all(waits).then(() => new Promise(resolve => {
                    window.requestAnimationFrame(() => window.requestAnimationFrame(resolve));
                }));
            }

            async function loadPdfDocument(modalElement) {
                const state = getPdfPreviewState(modalElement);
                if (!state) {
                    return null;
                }
                if (state.pdf) {
                    return state.pdf;
                }
                if (!state.loadingPromise) {
                    const attachmentId = modalElement.dataset.attachmentId;
                    state.loadingPromise = getDocument({
                            verbosity: 0,
                            url: getAttachmentInlineUrl(attachmentId),
                            useWasm: true,
                            wasmUrl: `/vendor/pdfjs-dist/wasm/`
                        }).promise
                        .then((pdf) => {
                            state.pdf = pdf;
                            return pdf;
                        })
                        .finally(() => {
                            state.loadingPromise = null;
                        });
                }
                return state.loadingPromise;
            }

            async function renderPdfPages(modalElement) {
                const container = getPdfPreviewContainer(modalElement);
                const state = getPdfPreviewState(modalElement);
                if (!container || !state) {
                    return;
                }
                const pdf = await loadPdfDocument(modalElement);
                if (!pdf) {
                    return;
                }

                updatePdfZoomLabel(modalElement, state.scale);
                const scaleFrame = document.createElement('div');
                scaleFrame.className = 'es-esup-pdf-preview-scale-frame';
                const documentPreview = document.createElement('div');
                documentPreview.className = 'es-esup-pdf-preview-document';
                scaleFrame.appendChild(documentPreview);
                const pages = [];
                for (let pageNumber = 1; pageNumber <= pdf.numPages; pageNumber++) {
                    const page = await pdf.getPage(pageNumber);
                    const viewport = page.getViewport({ scale: DEFAULT_PDF_SCALE });
                    const { pageWrapper, canvas, linksLayer } = createPdfPreviewPage(pageNumber, viewport);
                    documentPreview.appendChild(pageWrapper);
                    pages.push({ page, viewport, canvas, linksLayer });
                }
                for (const { page, viewport, canvas, linksLayer } of pages) {
                    await page.render({ canvasContext: canvas.getContext('2d'), viewport }).promise;
                    await renderPdfLinkAnnotations(page, pdf, viewport, linksLayer, container);
                    page.cleanup();
                }
                await waitForPdfPreviewReveal(modalElement, state);
                container.replaceChildren(scaleFrame);
                container.removeAttribute('aria-busy');
                applyPdfZoom(modalElement, state.scale);
            }

            async function changePdfZoom(modalElement, delta) {
                const state = getPdfPreviewState(modalElement);
                if (!state) {
                    return;
                }
                const nextScale = Math.min(MAX_PDF_SCALE, Math.max(MIN_PDF_SCALE, Number((state.scale + delta).toFixed(2))));
                if (nextScale === state.scale) {
                    return;
                }
                state.scale = nextScale;
                applyPdfZoom(modalElement, state.scale);
                updatePdfZoomLabel(modalElement, state.scale);
            }

            function applyPdfZoom(modalElement, scale) {
                const container = getPdfPreviewContainer(modalElement);
                const documentPreview = container?.querySelector('.es-esup-pdf-preview-document');
                const scaleFrame = container?.querySelector('.es-esup-pdf-preview-scale-frame');
                if (!documentPreview || !scaleFrame) {
                    return;
                }
                const zoom = scale / DEFAULT_PDF_SCALE;
                scaleFrame.style.width = `${Math.ceil(documentPreview.offsetWidth * zoom)}px`;
                scaleFrame.style.height = `${Math.ceil(documentPreview.offsetHeight * zoom)}px`;
                documentPreview.style.transform = `scale(${zoom})`;
            }

            function createPdfPreviewPage(pageNumber, viewport) {
                const pageWrapper = document.createElement('div');
                pageWrapper.className = 'es-esup-pdf-preview-page';
                pageWrapper.dataset.pageNumber = String(pageNumber);
                pageWrapper.style.width = `${viewport.width}px`;
                pageWrapper.style.height = `${viewport.height}px`;
                pageWrapper.style.marginBottom = '10px';

                const canvas = document.createElement('canvas');
                canvas.width = viewport.width;
                canvas.height = viewport.height;
                canvas.style.display = 'block';
                canvas.style.width = `${viewport.width}px`;
                canvas.style.height = `${viewport.height}px`;

                const linksLayer = document.createElement('div');
                linksLayer.className = 'pdf-preview-links-layer';
                linksLayer.setAttribute('aria-hidden', 'false');

                pageWrapper.appendChild(canvas);
                pageWrapper.appendChild(linksLayer);

                return { pageWrapper, canvas, linksLayer };
            }

            function getSafePdfExternalLink(annotation) {
                const candidate = annotation?.url || annotation?.unsafeUrl || '';
                if (!candidate) {
                    return '';
                }
                try {
                    const parsedUrl = new URL(candidate, window.location.origin);
                    return ['http:', 'https:', 'mailto:', 'tel:'].includes(parsedUrl.protocol)
                        ? parsedUrl.href
                        : '';
                } catch (error) {
                    return '';
                }
            }

            async function resolvePdfInternalDestination(pdf, destination) {
                if (!destination) {
                    return null;
                }
                const explicitDestination = typeof destination === 'string'
                    ? await pdf.getDestination(destination)
                    : destination;
                if (!Array.isArray(explicitDestination) || explicitDestination.length === 0) {
                    return null;
                }
                const pageRef = explicitDestination[0];
                if (typeof pageRef === 'number') {
                    return pageRef + 1;
                }
                if (pageRef && typeof pageRef === 'object') {
                    const pageIndex = await pdf.getPageIndex(pageRef);
                    return pageIndex + 1;
                }
                return null;
            }

            async function renderPdfLinkAnnotations(page, pdf, viewport, linksLayer, scrollContainer) {
                if (!page || !pdf || !viewport || !linksLayer) {
                    return;
                }

                const annotations = await page.getAnnotations({ intent: 'display' });
                for (const annotation of annotations) {
                    if (annotation?.subtype !== 'Link' || !Array.isArray(annotation.rect)) {
                        continue;
                    }

                    const linkUrl = getSafePdfExternalLink(annotation);
                    const targetPageNumber = linkUrl ? null : await resolvePdfInternalDestination(pdf, annotation.dest);
                    if (!linkUrl && !targetPageNumber) {
                        continue;
                    }

                    const [x1, y1, x2, y2] = viewport.convertToViewportRectangle(annotation.rect);
                    const left = Math.min(x1, x2);
                    const top = Math.min(y1, y2);
                    const width = Math.abs(x2 - x1);
                    const height = Math.abs(y2 - y1);
                    if (!width || !height) {
                        continue;
                    }

                    const linkAnnotationElement = document.createElement('div');
                    linkAnnotationElement.className = 'pdf-preview-link linkAnnotation';
                    linkAnnotationElement.style.left = `${left}px`;
                    linkAnnotationElement.style.top = `${top}px`;
                    linkAnnotationElement.style.width = `${width}px`;
                    linkAnnotationElement.style.height = `${height}px`;

                    const linkElement = document.createElement('a');

                    if (linkUrl) {
                        linkElement.href = linkUrl;
                        linkElement.target = '_blank';
                        linkElement.rel = 'noopener noreferrer';
                        linkElement.title = linkUrl;
                        linkElement.setAttribute('aria-label', `Ouvrir le lien ${linkUrl}`);
                    } else {
                        linkElement.href = '#';
                        linkElement.title = `Aller a la page ${targetPageNumber}`;
                        linkElement.setAttribute('aria-label', `Aller a la page ${targetPageNumber}`);
                        linkElement.addEventListener('click', (event) => {
                            event.preventDefault();
                            const targetPage = scrollContainer?.querySelector(`[data-page-number="${targetPageNumber}"]`);
                            targetPage?.scrollIntoView({
                                behavior: 'smooth',
                                block: 'start'
                            });
                        });
                    }

                    linkAnnotationElement.appendChild(linkElement);
                    linksLayer.appendChild(linkAnnotationElement);
                }
            }

            function getAttachmentDownloadUrl(attachmentId) {
                return `/${urlProfil}/signrequests/get-attachment/${signRequestId}/${attachmentId}`;
            }

            function getAttachmentInlineUrl(attachmentId) {
                return `/${urlProfil}/signrequests/get-attachment-inline/${signRequestId}/${attachmentId}`;
            }

            // UserAndOtpSignRequestController -> fragments/signrequests/attachments.html.
            function renderLinks(html) {
                if (linksTbody && typeof html === 'string') {
                    linksTbody.innerHTML = html;
                    updateEmptyState();
                }
            }

            function getAttachmentPreviewModal() {
                let modalElement = document.getElementById('es-id-esup-attachment-preview-modal');
                if (modalElement) {
                    return modalElement;
                }
                modalElement = document.createElement('div');
                modalElement.id = 'es-id-esup-attachment-preview-modal';
                modalElement.className = 'modal fade es-modal-consultation es-esup-filepond-preview-modal js-attachment-preview-modal';
                modalElement.tabIndex = -1;
                modalElement.setAttribute('aria-hidden', 'true');
                modalElement.replaceChildren(cloneTemplate('es-id-file-preview-modal-template'));
                setupPreviewModal(modalElement);
                document.body.appendChild(modalElement);
                return modalElement;
            }

            async function renderPdfPreview(modalElement, options = {}) {
                if (!modalElement || !isPdfFile(modalElement.dataset.fileName)) {
                    return;
                }
                const state = getPdfPreviewState(modalElement);
                if (!state) {
                    return;
                }
                if (modalElement.dataset.pdfLoaded === 'true' && !options.force) {
                    updatePdfZoomLabel(modalElement, state.scale);
                    return;
                }
                if (state.renderPromise && !options.force) {
                    return state.renderPromise;
                }
                if (state.renderPromise && options.force) {
                    await state.renderPromise;
                }
                try {
                    ensurePdfPreviewLinkStyles();
                    state.loadingStartedAt = performance.now();
                    showPdfPreviewLoading(getPdfPreviewContainer(modalElement));
                    state.renderPromise = renderPdfPages(modalElement);
                    await state.renderPromise;
                    modalElement.dataset.pdfLoaded = 'true';
                } catch (error) {
                    alert(error.message);
                    const container = getPdfPreviewContainer(modalElement);
                    if (container) {
                        container.replaceChildren(cloneTemplate('es-id-file-preview-error-template'));
                    }
                } finally {
                    state.renderPromise = null;
                }
            }

            function setupPreviewModal(modalElement) {
                if (!modalElement || modalElement.dataset.previewReady === 'true') {
                    return;
                }
                modalElement.dataset.previewReady = 'true';
                modalElement.addEventListener('shown.bs.modal', () => {
                    const previewState = getPdfPreviewState(modalElement);
                    if (previewState) {
                        previewState.modalShown = true;
                    }
                    renderPdfPreview(modalElement).then(() => {
                        const state = getPdfPreviewState(modalElement);
                        if (state) {
                            applyPdfZoom(modalElement, state.scale);
                        }
                    });
                });
                modalElement.addEventListener('hidden.bs.modal', () => {
                    const previewState = getPdfPreviewState(modalElement);
                    if (previewState) {
                        previewState.modalShown = false;
                    }
                    if (modalElement.dataset.returnToAttachmentModal === 'true') {
                        delete modalElement.dataset.returnToAttachmentModal;
                        const attachmentModal = document.getElementById('es-id-attachment');
                        if (attachmentModal && window.bootstrap?.Modal) {
                            window.bootstrap.Modal.getOrCreateInstance(attachmentModal).show();
                        }
                    }
                });
            }

            document.querySelectorAll('.js-attachment-preview-modal').forEach(setupPreviewModal);

            document.addEventListener('click', async (event) => {
                const zoomInButton = event.target.closest('.js-esup-filepond-pdf-zoom-in');
                if (zoomInButton) {
                    const modalElement = zoomInButton.closest('.js-attachment-preview-modal');
                    await changePdfZoom(modalElement, PDF_SCALE_STEP);
                    return;
                }

                const zoomOutButton = event.target.closest('.js-esup-filepond-pdf-zoom-out');
                if (zoomOutButton) {
                    const modalElement = zoomOutButton.closest('.js-attachment-preview-modal');
                    await changePdfZoom(modalElement, -PDF_SCALE_STEP);
                }
            });

            function getAttachmentFileName(attachmentId, fallback = '') {
                if (fallback) {
                    return fallback;
                }
                const button = document.querySelector(`.js-open-attachment-preview[data-attachment-id="${attachmentId}"]`);
                if (button?.dataset.fileName) {
                    return button.dataset.fileName;
                }
                return document.getElementById(`attachment-row-${attachmentId}`)?.querySelector('td')?.textContent?.trim() || '';
            }

            function prepareAttachmentPreview(modalElement, attachmentId, fileName) {
                const isPdf = isPdfFile(fileName);
                const body = modalElement.querySelector('.js-esup-filepond-preview-body');
                const downloadLink = modalElement.querySelector('.js-esup-filepond-preview-download');
                modalElement.dataset.attachmentId = String(attachmentId);
                modalElement.dataset.fileName = fileName;
                delete modalElement.dataset.pdfLoaded;
                modalElement.querySelector('.es-js-esup-filepond-preview-title').textContent = fileName || 'Aperçu du fichier';
                downloadLink.href = getAttachmentDownloadUrl(attachmentId);
                setPdfZoomControlsVisible(modalElement, isPdf);
                body.replaceChildren();
                if (isPdf) {
                    const pdfPreview = document.createElement('div');
                    pdfPreview.className = 'es-esup-filepond-preview-pdf';
                    pdfPreview.setAttribute('aria-busy', 'true');
                    showPdfPreviewLoading(pdfPreview);
                    body.appendChild(pdfPreview);
                    const state = getPdfPreviewState(modalElement);
                    if (state) {
                        state.scale = DEFAULT_PDF_SCALE;
                        state.loadingStartedAt = performance.now();
                        state.modalShown = modalElement.classList.contains('show');
                    }
                    updatePdfZoomLabel(modalElement, DEFAULT_PDF_SCALE);
                    return;
                }
                const fallback = cloneTemplate('es-id-file-preview-fallback-template');
                fallback.querySelector('a').href = getAttachmentInlineUrl(attachmentId);
                body.appendChild(fallback);
            }

            function showPreparedAttachmentPreview(modalElement) {
                window.bootstrap.Modal.getOrCreateInstance(modalElement, {
                    backdrop: 'static',
                    keyboard: false
                }).show();
            }

            window.openPdfModal = function (attachmentId, fileName = '') {
                const modalElement = getAttachmentPreviewModal();
                if (!modalElement || !attachmentId) {
                    return;
                }
                prepareAttachmentPreview(modalElement, attachmentId, getAttachmentFileName(attachmentId, fileName));
                const attachmentModal = document.getElementById('es-id-attachment');
                if (attachmentModal?.classList.contains('show') && window.bootstrap?.Modal) {
                    modalElement.dataset.returnToAttachmentModal = 'true';
                    attachmentModal.addEventListener('hidden.bs.modal', () => showPreparedAttachmentPreview(modalElement), { once: true });
                    window.bootstrap.Modal.getOrCreateInstance(attachmentModal).hide();
                    return;
                }
                showPreparedAttachmentPreview(modalElement);
            };

            if (addAttachmentForm) {
                let submitting = false;
                const submitButton = document.getElementById('es-id-add-attachment-submit');
                const reportAttachment = (phase, status = 0) => document.dispatchEvent(new CustomEvent('es:attachment-operation', {
                    detail: {phase, status}
                }));
                addAttachmentForm.addEventListener('submit', async (event) => {
                    event.preventDefault();
                    if (submitting) return;
                    submitting = true;
                    if (submitButton) submitButton.disabled = true;
                    reportAttachment('start');
                    try {
                        const response = await fetch(addAttachmentForm.action, {
                            method: 'POST',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                                Accept: 'application/json'
                            },
                            body: new FormData(addAttachmentForm)
                        });
                        reportAttachment('response', response.status);
                        if (!response.ok) {
                            const errorPayload = response.headers.get('content-type')?.includes('application/json')
                                ? await response.json() : {message: await response.text()};
                            throw new Error(errorPayload.message || `HTTP ${response.status}`);
                        }
                        const payload = response.headers.get('content-type')?.includes('application/json')
                            ? await response.json() : {message: await response.text()};
                        if (attachmentsTbody && typeof payload.attachmentsHtml === 'string') {
                            attachmentsTbody.insertAdjacentHTML('beforeend', payload.attachmentsHtml);
                        }
                        renderLinks(payload.linksHtml);
                        addAttachmentForm.reset();
                        updateEmptyState();
                        updateAttachmentValidationState(payload);
                        showMessage('success', payload.message || 'La pièce jointe a bien été ajoutée');
                        reportAttachment('success');
                    } catch (error) {
                        reportAttachment('failure');
                        showMessage('error', error.message || 'Erreur lors de l’ajout');
                    } finally {
                        submitting = false;
                        if (submitButton) submitButton.disabled = false;
                    }
                });
            }

            document.addEventListener('submit', async (event) => {
                const removeAttachmentForm = event.target.closest('.js-remove-attachment-form');
                if (removeAttachmentForm) {
                    event.preventDefault();
                    if (!confirm('Confirmez-vous la suppression ?')) {
                        return;
                    }
                    try {
                        const response = await fetch(removeAttachmentForm.action, {
                            method: 'POST',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                                Accept: 'application/json',
                                'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                            },
                            body: new URLSearchParams(new FormData(removeAttachmentForm))
                        });
                        if (!response.ok) {
                            const errorPayload = response.headers.get('content-type')?.includes('application/json')
                                ? await response.json() : {message: await response.text()};
                            throw new Error(errorPayload.message || `HTTP ${response.status}`);
                        }
                        const payload = response.headers.get('content-type')?.includes('application/json')
                            ? await response.json() : {message: await response.text()};
                        const attachmentId = payload.attachmentId || removeAttachmentForm.dataset.attachmentId;
                        document.getElementById(`attachment-row-${attachmentId}`)?.remove();
                        updateEmptyState();
                        updateAttachmentValidationState(payload);
                        showMessage('success', payload.message || 'La pièce jointe a été supprimée');
                    } catch (error) {
                        showMessage('error', error.message || 'Erreur lors de la suppression');
                    }
                    return;
                }

                const removeLinkForm = event.target.closest('.js-remove-link-form');
                if (removeLinkForm) {
                    event.preventDefault();
                    if (!confirm('Confirmez-vous la suppression ?')) {
                        return;
                    }
                    try {
                        const response = await fetch(removeLinkForm.action, {
                            method: 'POST',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                                Accept: 'application/json',
                                'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                            },
                            body: new URLSearchParams(new FormData(removeLinkForm))
                        });
                        if (!response.ok) {
                            const errorPayload = response.headers.get('content-type')?.includes('application/json')
                                ? await response.json() : {message: await response.text()};
                            throw new Error(errorPayload.message || `HTTP ${response.status}`);
                        }
                        const payload = response.headers.get('content-type')?.includes('application/json')
                            ? await response.json() : {message: await response.text()};
                        renderLinks(payload.linksHtml);
                        updateAttachmentValidationState(payload);
                        showMessage('success', payload.message || 'Le lien a été supprimé');
                    } catch (error) {
                        showMessage('error', error.message || 'Erreur lors de la suppression');
                    }
                }
            });

            updateEmptyState();
        document.addEventListener("click", event => {
            const previewButton = event.target.closest(".js-open-attachment-preview");
            if (previewButton) {
                window.openPdfModal(previewButton.dataset.attachmentId, previewButton.dataset.fileName);
            }
        });
    })();
