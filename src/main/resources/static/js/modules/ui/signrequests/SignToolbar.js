export class SignToolbar {

    constructor(options = {}) {
        this.abortController = new AbortController();
        this.rootSelector = options.rootSelector ?? "#es-id-nav-tools";
        this.stepConnectorResizeObserver = null;
        this.documentToolsResizeObserver = null;
        this.documentToolsAnimationFrame = null;
        this.callbacks = {
            onAddComment: options.onAddComment ?? (() => {}),
            onAddSpot: options.onAddSpot ?? (() => {}),
            onRequestSignatureStep: options.onRequestSignatureStep ?? (() => {}),
            onAddSign: options.onAddSign ?? (() => {}),
            onAddParaph: options.onAddParaph ?? (() => {}),
            onAddCheck: options.onAddCheck ?? (() => {}),
            onAddTimes: options.onAddTimes ?? (() => {}),
            onAddCircle: options.onAddCircle ?? (() => {}),
            onAddMinus: options.onAddMinus ?? (() => {}),
            onAddText: options.onAddText ?? (() => {})
        };
        this.bindings = [
            {
                selector: "#es-id-add-comment-button",
                event: "click",
                handler: () => {
                    this.callbacks.onAddComment();
                }
            },
            {
                selector: "#addCommentButton2",
                event: "click",
                handler: () => {
                    this.callbacks.onAddComment();
                }
            },
            {
                selector: "#es-id-add-spot-button",
                event: "click",
                handler: () => {
                    this.callbacks.onAddSpot();
                }
            },
            {
                selector: "#es-id-add-spot-button2",
                event: "click",
                handler: () => {
                    this.callbacks.onAddSpot();
                }
            },
            {
                selector: "#es-id-add-sign-button",
                event: "click",
                handler: event => {
                    if (event.currentTarget.getAttribute('aria-disabled') === 'true') return;
                    this.callbacks.onAddSign(event);
                }
            },
            {
                selector: "#es-id-draw-sign-button",
                event: "click",
                handler: () => {
                    this.callbacks.onRequestSignatureStep();
                    this.callbacks.onAddSign();
                }
            },
            {
                selector: "#addSignButton3",
                event: "click",
                handler: () => {
                    this.callbacks.onAddSign();
                }
            },
            {
                selector: "#addParaphButton",
                event: "click",
                handler: () => {
                    this.callbacks.onAddParaph();
                }
            },
            {
                selector: "#es-id-add-paraph-button2",
                event: "click",
                handler: () => {
                    this.callbacks.onAddParaph();
                }
            },
            {
                selector: "#es-id-add-check",
                event: "click",
                handler: () => {
                    this.callbacks.onAddCheck();
                }
            },
            {
                selector: "#es-id-add-times",
                event: "click",
                handler: () => {
                    this.callbacks.onAddTimes();
                }
            },
            {
                selector: "#es-id-add-circle",
                event: "click",
                handler: () => {
                    this.callbacks.onAddCircle();
                }
            },
            {
                selector: "#es-id-add-minus",
                event: "click",
                handler: () => {
                    this.callbacks.onAddMinus();
                }
            },
            {
                selector: "#es-id-add-text",
                event: "click",
                handler: () => {
                    this.callbacks.onAddText();
                }
            }
        ];
    }

    bind() {
        if (this.abortController.signal.aborted) this.abortController = new AbortController();
        this.bindings.forEach(binding => {
            document.querySelectorAll(binding.selector).forEach(element => {
                element.removeEventListener(binding.event, binding.handler);
                element.addEventListener(binding.event, binding.handler, {signal: this.abortController.signal});
            });
        });
        this.bindStepConnector();
        this.bindDocumentToolsPosition();
    }

    bindDocumentToolsPosition() {
        this.documentToolsResizeObserver?.disconnect();
        window.cancelAnimationFrame(this.documentToolsAnimationFrame);
        this.documentToolsAnimationFrame = null;

        const overlay = document.getElementById("es-id-document-tools-overlay");
        const tools = document.getElementById("es-id-tools");
        const pdf = document.getElementById("es-id-pdf");
        const workspace = document.getElementById("es-id-workspace-pdf");
        if (overlay == null || tools == null || pdf == null || workspace == null) {
            return;
        }

        let updateVerticalPosition = false;
        const schedulePosition = (updateTop = false) => {
            updateVerticalPosition = updateVerticalPosition || updateTop;
            if (this.documentToolsAnimationFrame != null) {
                return;
            }
            this.documentToolsAnimationFrame = window.requestAnimationFrame(() => {
                this.documentToolsAnimationFrame = null;
                const overlayRect = overlay.getBoundingClientRect();
                const pageRect = (document.getElementById("es-id-page_1") || pdf).getBoundingClientRect();
                const center = pageRect.left + pageRect.width / 2 - overlayRect.left;
                overlay.style.setProperty("--es-document-tools-left", `${center}px`);
                if (updateVerticalPosition) {
                    const pdfRect = pdf.getBoundingClientRect();
                    overlay.style.setProperty("--es-document-tools-top", `${pdfRect.top + workspace.scrollTop - overlayRect.top}px`);
                    updateVerticalPosition = false;
                }
            });
        };

        this.documentToolsResizeObserver = new ResizeObserver(() => schedulePosition(true));
        [overlay, tools, pdf, workspace].forEach(element => this.documentToolsResizeObserver.observe(element));
        if (this.documentToolsScrollHandler) {
            workspace.removeEventListener('scroll', this.documentToolsScrollHandler);
        }
        this.documentToolsScrollHandler = () => schedulePosition();
        workspace.addEventListener('scroll', this.documentToolsScrollHandler, {signal: this.abortController.signal});
        schedulePosition(true);
    }

    bindStepConnector() {
        this.stepConnectorResizeObserver?.disconnect();

        const steps = document.querySelector(`${this.rootSelector} .es-steps-horizontal-v2`);
        const step1 = steps?.querySelector(":scope > #step-1");
        const step2 = steps?.querySelector(":scope > #step-2");
        if (steps == null || step1 == null || step2 == null) {
            return;
        }

        const updateConnector = () => {
            const stepsRect = steps.getBoundingClientRect();
            const step1Rect = step1.getBoundingClientRect();
            const step2Rect = step2.getBoundingClientRect();
            const visible = step1Rect.width > 0 && step2Rect.width > 0;
            steps.classList.toggle("es-tools-step-connector-visible", visible);
            if (!visible) {
                return;
            }

            steps.style.setProperty("--es-tools-connector-left", `${Math.max(0, step1Rect.right - stepsRect.left)}px`);
            steps.style.setProperty("--es-tools-connector-right", `${Math.max(0, stepsRect.right - step2Rect.left)}px`);
        };

        this.stepConnectorResizeObserver = new ResizeObserver(updateConnector);
        [steps, step1, step2].forEach(element => this.stepConnectorResizeObserver.observe(element));
        window.requestAnimationFrame(updateConnector);
    }

    setToolsDisabled(disabled) {
        const toolsBar = document.querySelector(this.rootSelector);
        if (!toolsBar) return;
        toolsBar.classList.toggle('es-tools-disabled', disabled);
        toolsBar.setAttribute('aria-disabled', String(disabled));
    }

    refreshAccessibility() {
        document.querySelectorAll("body.es-signrequest-page [tabindex]").forEach(element => {
            if (Number.parseInt(element.getAttribute("tabindex"), 10) > 0) {
                element.setAttribute("tabindex", "0");
            }
        });
    }

    setCommentAddActive(enabled) {
        this.setAnnotationActionActive(enabled ? "comment" : null);
    }

    setSpotAddActive(enabled) {
        this.setAnnotationActionActive(enabled ? "spot" : null);
    }

    setAnnotationActionActive(action) {
        const active = action === "spot" || action === "comment";
        const spotButtons = document.querySelectorAll('#es-id-add-spot-button, #es-id-add-spot-button2');
        const commentButtons = document.querySelectorAll('#es-id-add-comment-button, #addCommentButton2');
        const spotActive = action === 'spot';
        const commentActive = action === 'comment';
        document.body.classList.toggle('es-annotation-action-mode', active);
        spotButtons.forEach(button => {
            button.classList.toggle('es-annotation-action-active', spotActive);
            button.setAttribute('aria-pressed', String(spotActive));
            if (active) button.disabled = !spotActive;
        });
        commentButtons.forEach(button => {
            button.classList.toggle('es-annotation-action-active', commentActive);
            button.setAttribute('aria-pressed', String(commentActive));
            if (active) button.disabled = !commentActive;
        });
    }

    setAnnotationActionButtonsDisabled(spotDisabled, commentDisabled) {
        this.setAnnotationActionActive(null);
        const allActionsDisabled = spotDisabled && commentDisabled;
        const tools = document.getElementById('es-id-comments-tools');
        tools?.classList.toggle('es-tools-disabled', allActionsDisabled);
        tools?.setAttribute('aria-disabled', String(allActionsDisabled));
        document.querySelectorAll('#es-id-add-spot-button, #es-id-add-spot-button2').forEach(button => button.disabled = spotDisabled);
        document.querySelectorAll('#es-id-add-comment-button, #addCommentButton2').forEach(button => button.disabled = commentDisabled);
    }

    setInsertActionsDisabled(disabled) {
        const tools = document.getElementById('es-id-insert-btn-div');
        tools?.classList.toggle('opacity-50', disabled);
        tools?.setAttribute('aria-disabled', String(disabled));
        const buttons = Array.from(tools?.querySelectorAll('button') ?? []);
        const rotate = document.getElementById('es-id-auto-rotate');
        if (rotate) buttons.push(rotate);
        buttons.forEach(button => button.disabled = disabled);
    }

    destroy() {
        this.stepConnectorResizeObserver?.disconnect();
        this.stepConnectorResizeObserver = null;
        this.documentToolsResizeObserver?.disconnect();
        this.documentToolsResizeObserver = null;
        window.cancelAnimationFrame(this.documentToolsAnimationFrame);
        this.documentToolsAnimationFrame = null;
        this.abortController.abort();
    }

}
