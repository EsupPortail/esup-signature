import {renderSignStepLabel} from "../modules/ui/signrequests/SignStepLabel.js?version=@resource.version@";
import {layoutSize, layoutPosition, setStyles} from "../modules/utils/DomGeometry.js?version=@resource.version@";
import {annotationStrokeLimits, annotationStrokeWidth, renderVectorAnnotation} from "../modules/ui/signrequests/VectorAnnotationRenderer.js?version=@resource.version@";
import {layoutTextAnnotation, textAnnotationDisplay, reconcileTextAnnotationInput} from "../modules/ui/signrequests/TextAnnotationLayout.js?version=@resource.version@";
import {createPrefillSelect} from "../modules/ui/signrequests/SignTextpartPrefill.js?version=@resource.version@";
import {focusSignatureSubmit} from "../modules/ui/signrequests/SignKeyboardNavigation.js?version=@resource.version@";
import {cloneTemplate} from "../modules/utils/DomTemplates.js?version=@resource.version@";
import {EventFactory} from "../modules/utils/EventFactory.js?version=@resource.version@";
import {UserUi} from "../modules/ui/users/UserUi.js?version=@resource.version@";
import {UserSignaturePad} from "../modules/ui/users/UserSignaturePad.js?version=@resource.version@";
import NotificationCenter from "../modules/ui/NotificationCenter.js?version=@resource.version@";
import {SignatureImageResolver, SPECIAL_SIGN_IMAGE_NUMBERS} from "../modules/ui/signrequests/SignatureImageResolver.js?version=@resource.version@";
import {MobileSignatureFlow} from "../modules/ui/signrequests/MobileSignatureFlow.js?version=@resource.version@";
import {bringDocumentOverlayToFront} from "../modules/ui/signrequests/DocumentOverlayStack.js?version=@resource.version@";

let activeKeyboardPlacementId = null;
let activeKeyboardPlacementController = null;

export class SignRequestParams extends EventFactory {

    #textLayout = null;
    #textDisplay = {value: "", offsets: [0]};
    #textSelectedOnPointerDown = false;
    #textDragged = false;

    constructor(isOtp, signRequestParamsModel, id, scale, page, userName, authUserName, restore, isSign, isVisa, isElec, phone, light, signImages, scrollTop, csrf, signType, signatureUiConfig = null, signRequestId = null, restoredSignRequestParams = null) {
        super();
        const explicitModelSignImageNumber = Number.parseInt(signRequestParamsModel?.signImageNumber, 10);
        const explicitModelSignScale = Number.parseFloat(signRequestParamsModel?.signScale);
        const explicitModelUiState = signRequestParamsModel != null
            ? {
                addWatermark: signRequestParamsModel?.addWatermark === true,
                addExtra: signRequestParamsModel?.addExtra === true,
                extraOnTop: signRequestParamsModel?.extraOnTop !== false,
                extraType: signRequestParamsModel?.extraType === true,
                extraName: signRequestParamsModel?.extraName === true,
                extraDate: signRequestParamsModel?.extraDate === true,
                extraText: String(signRequestParamsModel?.extraText ?? ""),
                addImage: signRequestParamsModel?.addImage !== false
            }
            : null;
        Object.defineProperty(this, "signatureUiConfig", {
            value: signatureUiConfig,
            writable: true,
            configurable: true,
            enumerable: false,
        });
        Object.defineProperty(this, "explicitModelSignImageNumber", {
            value: Number.isFinite(explicitModelSignImageNumber) ? explicitModelSignImageNumber : null,
            writable: true,
            configurable: true,
            enumerable: false,
        });
        this.fontSize = this.#getDefaultFontSize();
        this.strokeWidth = null;
        this.signWidth = 200;
        this.signHeight = 100;
        this.addWatermark = null;
        this.extraText = "";
        this.addExtra = false;
        this.extraOnTop = true;
        this.extraType = null;
        this.extraName = null;
        this.extraDate = null;
        this.isExtraText = null;
        this.signImageNumber = 0;
        this.pdSignatureFieldName = null;
        this.isOtp = isOtp;
        Object.assign(this, signRequestParamsModel);
        this.isExtraText = !(this.extraText !== "");
        this.originalWidth = this.signWidth;
        this.originalHeight = this.signHeight;
        this.id = id;
        this.userUI = null;
        this.signImages = signImages;
        this.currentScale = parseFloat(scale);
        this.signPageNumber = 1;
        if(page != null) this.signPageNumber = page;
        this.phone = phone;
        this.light = light;
        this.userName = userName;
        this.authUserName = authUserName;
        this.ready = null;
        this.locked = false;
        this.isShare = (userName !== authUserName);
        this.restore = restore;
        this.isSign = isSign;
        this.isVisa = isVisa;
        this.signScale = Number.isFinite(explicitModelSignScale) && explicitModelSignScale > 0
            ? explicitModelSignScale
            : 0.5 * this.getBrowserZoom();
        if(!(Number.isFinite(explicitModelSignScale) && explicitModelSignScale > 0)) {
            if(localStorage.getItem("zoom") != null) {
                this.signScale = parseFloat(localStorage.getItem("zoom"));
            } else {
                this.#saveLocalPreference("zoom", this.signScale);
            }
        }
        this.firstLaunch = true;
        this.firstCrossAlert = true;
        this.cross = null;
        this.signSpace = null;
        this.submitAddSpotBtn = null;
        this.tools = null;
        this.keepExtraToolsVisible = false;
        this.divExtra = null;
        this.textareaExtra = null;
        this.textareaPart = null;
        this.textPart = null;
        this.signRequestId = signRequestId;
        this.spotStepNumber = null;
        this.spotRecipientId = null;
        this.restoreExtraOnTop = false;
        this.allPages = false;
        this.extraWidth = 0;
        this.extraHeight = 0;
        this.savedText = "";
        this.offset = 0;
        this.dropped = false;
        this.scrollTop = scrollTop;
        this.csrf = csrf;
        this.signType = signType;
        this.userSignaturePad = null;
        this.canvasBtn = null;
        this.mobileCanvasBtn = null;
        this.eraseCanvasBtn = null;
        this.canvas = null;
        this.padMargin = 0;
        this.inside = true;
        this.isLight = light;
        this.abortController = new AbortController();
        this.mobileSignToken = null;
        this.mobileSignPollingInterval = null;
        this.mobilePreviewRequested = false;
        this.mobilePreviewApplied = false;
        this.mobilePreviewFinished = false;
        this.mobileSignatureSaved = false;
        this.mobilePersistPromise = null;
        this.mobilePersistedSignImageNumber = null;
        this.lastReceivedPreviewTimestamp = null;
        this.localSignaturePad = null;
        this.mobileSignatureFlow = this.#createMobileSignatureFlow();
        if(!light) {
            this.offset = this.#getPageRelativeTop(this.signPageNumber);
        }
        if(signImages === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            this.#initSpot();
        } else if(light) {
            this.#initLight();
        } else {
            this.red = 0;
            this.green = 0;
            this.blue = 0;
            this.addImage = true;
            if((restore && !isVisa) || (explicitModelUiState != null && isSign && !isVisa)) {
                this.addExtra = false;
                this.addWatermark = false;
                this.extraText = "";
                this.extraOnTop = true;
                this.extraType = false;
                this.extraName = false;
                this.extraDate = false;
                this.isExtraText = false;
            }
            this.#initCross();
            if(!restore && isSign && !this.hasForcedSignatureParams) {
                this.#restoreFromFavorite();
            }
            if (isVisa) {
                this.#applyVisaSignatureParams(SignRequestParams.resolveVisaSignatureParams(
                    this.signatureUiConfig, restoredSignRequestParams
                ));
            }
            if(explicitModelUiState != null && isSign) {
                if (restoredSignRequestParams != null) {
                    this.#applyRestoredModelUiState(explicitModelUiState);
                } else {
                    this.#applyExplicitModelUiState(explicitModelUiState);
                }
            }
        }
        this.stringLength = 1;
        if(signRequestParamsModel == null || !Number.isFinite(this.xPos) || !Number.isFinite(this.yPos)
                || (this.xPos === 0 && this.yPos === 0)) {
            const pageLayout = this.#getPageLayout(this.signPageNumber);
            const zoom = this.getBrowserZoom();
            const initialRenderedWidth = this.signWidth * this.signScale;
            const crossWidthPixels = initialRenderedWidth * this.currentScale * zoom;
            const centeredLeftPixels = pageLayout.left + Math.max(0, (pageLayout.width - crossWidthPixels) / 2);
            this.xPos = Math.round((centeredLeftPixels - pageLayout.left) / (scale * zoom));
            let mid = scrollTop + this.#getViewportHeight() / 2;
            this.yPos = (mid - this.offset) / scale / this.getBrowserZoom();
        }
        if (!light && this.cross != null) {
            const explicitExtraText = explicitModelUiState?.extraText;
            if(this.textareaExtra != null && explicitExtraText != null && explicitExtraText !== ""
                    && (!isVisa || restoredSignRequestParams != null)) {
                this.savedText = explicitExtraText;
                this.extraText = explicitExtraText;
                if (this.textareaExtra != null) this.textareaExtra.value = explicitExtraText;
                this.#refreshExtraDiv();
            }
            if (this.hasForcedSignatureParams) {
                const params = this.signatureUiConfig.forceSignRequestParams;
                this.#applyVisaSignatureParams({
                    ...params,
                    extraText: params.extraText ?? "",
                    isExtraText: (params.extraText ?? "") !== "",
                    addImage: true
                });
                this.#toggleMinimalTools(this.hasForcedSignatureParams);
                for (const tool of ['sign-extra', 'sign-image', 'watermark', 'extra-tools']) {
                    const group = document.getElementById("es-id-" + tool + "_" + this.id);
                    setStyles(group, {display: 'none'});
                    group?.querySelectorAll('button').forEach(button => button.disabled = true);
                }
                this.textareaExtra?.toggleAttribute("readonly", true);
            }
            if (this.isSign || this.isVisa) {
                this.#updateSize();
            }
            this.applyCurrentSignRequestParams();
            this.refreshVisualState();
        }
        this.lastWidth = window.innerWidth;
        this.lastHeight = window.innerHeight;
        this.#initEventListeners();
    }

    get hasForcedSignatureParams() {
        return this.isSign && this.signImageNumber !== SPECIAL_SIGN_IMAGE_NUMBERS.PARAPHE
            && this.signatureUiConfig?.forceSignRequestParams != null;
    }

    #saveLocalPreference(key, value) {
        if (!this.hasForcedSignatureParams) {
            localStorage.setItem(key, value);
        }
    }

    #getDefaultFontSize() {
        const parsedFontSize = Number.parseInt(this.signatureUiConfig?.defaultFontSize, 10);
        return Number.isFinite(parsedFontSize) ? parsedFontSize : 16;
    }

    #getExtraBaseFontSize() {
        const parsedFontSize = Number.parseInt(this.signatureUiConfig?.defaultFontSize, 10);
        return Number.isFinite(parsedFontSize) ? parsedFontSize : 12;
    }

    #getExtraRenderedFontSize() {
        const renderedFontSize = this.#getExtraBaseFontSize() * this.currentScale * this.signScale;
        return Math.max(1, Number(renderedFontSize.toFixed(3)));
    }

    #getExtraLineHeightFactor() {
        const parsedLineHeightFactor = Number.parseFloat(this.signatureUiConfig?.signatureExtraLineHeightFactor);
        return Number.isFinite(parsedLineHeightFactor) && parsedLineHeightFactor > 0 ? parsedLineHeightFactor : 1.5;
    }

    #getExternalSignatureParams() {
        return this.signatureUiConfig?.externalSignatureParams ?? null;
    }

    #initEventListeners() {
        this.tools?.querySelectorAll("button").forEach(button => button.setAttribute("data-ui-tooltip", "false"));
        let self = this;
        if (this.signImageNumber >= -4 && this.signImageNumber <= -1) {
            document.querySelector("#es-id-default-tools_" + this.id)?.classList.add("d-inline-flex", "align-items-center", "gap-1");
            document.querySelector("#es-id-vector-thickness-controls_" + this.id)?.classList.remove("d-none");
            document.querySelector("#es-id-vector-thickness-controls_" + this.id)?.classList.add("d-inline-flex");
            document.querySelector("#es-id-vector-thinner_" + this.id)?.addEventListener("click", () => this.setAnnotationStrokeWidth(this.getAnnotationStrokeWidth() - 0.5), {signal: this.abortController.signal});
            document.querySelector("#es-id-vector-thicker_" + this.id)?.addEventListener("click", () => this.setAnnotationStrokeWidth(this.getAnnotationStrokeWidth() + 0.5), {signal: this.abortController.signal});
        }
        if(self.light == null || !self.light) {
            ["pointerdown","mousedown","click"].forEach(type => this.cross?.addEventListener(type, function(e) {
                e.stopPropagation();
                if (e.type === "mousedown") {
                    return;
                }
                if (self.textareaPart != null && e.type === "pointerdown") {
                    self.#textSelectedOnPointerDown = !self.locked;
                    self.#textDragged = false;
                }
                self.#wantUnlock();
                if (!self.keepExtraToolsVisible && e.type === "click" && e.target?.closest(".es-extra-tools") == null) {
                    document.getElementById("es-id-extra-tools_" + self.id)?.classList.add("d-none");
                    document.getElementById("es-id-display-more-tools_" + self.id)?.setAttribute("aria-expanded", "false");
                }
                self.#refreshToolsPosition();
                if (e.target?.closest("input, textarea, select, button, [contenteditable]") == null
                        && (self.textareaPart == null || document.activeElement !== self.textareaPart)) {
                    self.cross.focus({preventScroll: true});
                }
            }, {signal: this.abortController.signal}));
            document.querySelector("#es-id-cross-tools_" + this.id)?.addEventListener("click", function(e) {
                e.stopPropagation();
            }, {signal: this.abortController.signal});
        }
        [
            ["#es-id-sign-drop_", () => this.#deleteSign()],
            ["#es-id-sign-next-image_", () => this.#nextSignImage()],
            ["#es-id-sign-prev-image_", () => this.#prevSignImage()],
            ["#es-id-display-more-tools_", () => this.#displayMoreTools()],
            ["#es-id-all-pages_", () => this.#toggleAllPages()],
            ["#es-id-sign-image_", () => this.#toggleImage()],
            ["#es-id-sign-extra_", () => this.#toggleExtra()],
            ["#es-id-sign-extra-on-top_", () => this.#setExtraLayout(true)],
            ["#es-id-sign-extra-right_", () => this.#setExtraLayout(false)],
            ["#es-id-extra-type_", () => this.#toggleType()],
            ["#es-id-extra-name_", () => this.#toggleName()],
            ["#es-id-extra-date_", () => this.#toggleDate()],
            ["#es-id-extra-text_", () => this.#toggleText()]
        ].forEach(([selectorPrefix, handler]) => {
            document.querySelector(selectorPrefix + this.id)?.addEventListener("click", event => {
                if (!this.hasForcedSignatureParams || ["#es-id-sign-drop_", "#es-id-sign-next-image_", "#es-id-sign-prev-image_"].includes(selectorPrefix)) {
                    handler(event);
                }
            }, {signal: this.abortController.signal});
        });
        document.querySelector("#es-id-watermark_" + this.id)?.addEventListener("click", e => {
            if (!this.hasForcedSignatureParams) this.#toggleWatermark(e);
        }, {signal: this.abortController.signal});
        document.querySelector("#es-id-sign-duplicate_" + this.id)?.addEventListener("mousedown", e => e.stopPropagation(), {signal: this.abortController.signal});
        document.querySelector("#es-id-sign-duplicate_" + this.id)?.addEventListener("click", () => this.fireEvent("duplicate", [this]), {signal: this.abortController.signal});
        if (this.signImages === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT || this.signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.PARAPHE) {
            document.querySelector("#es-id-sign-duplicate_" + this.id)?.remove();
        }
        this.canvasBtn = document.querySelector("#es-id-canvas-btn_" + this.id);
        this.canvasBtn?.remove();
        this.mobileCanvasBtn = document.querySelector("#es-id-mobile-canvas-btn_" + this.id);
        this.mobileCanvasBtn?.addEventListener("click", function() {
            self.#toggleSignModal();
        }, {signal: this.abortController.signal});
        this.eraseCanvasBtn = document.querySelector("#es-id-erase-canvas-btn_" + this.id);
        this.eraseCanvasBtn?.addEventListener("click", function() {
            self.#clearCanvasSignature();
        }, {signal: this.abortController.signal});
        document.querySelector("#signImageBtn_" + this.id)?.addEventListener("click", () => this.#toggleSignModal(), {signal: this.abortController.signal});
        this.#ensureMobileSignModalListeners();
        const THRESHOLD = 100;
        const DEBOUNCE_DELAY = 100;
        let resizeTimer = null;
        if(!self.isLight) {
            window.addEventListener("resize", () => {
                clearTimeout(resizeTimer);
                resizeTimer = setTimeout(() => {
                    const w = window.innerWidth;
                    const h = window.innerHeight;
                    const deltaW = Math.abs(w - self.lastWidth);
                    const deltaH = Math.abs(h - self.lastHeight);
                    if (w === self.lastWidth || (deltaW < THRESHOLD && deltaH < THRESHOLD)) return;
                    const pageLayout = self.#getPageLayout(self.signPageNumber);
                    setStyles(self.cross, {top: Math.round(self.yPos * self.currentScale * self.getBrowserZoom() + pageLayout.top) + 'px'});
                    setStyles(self.cross, {left: Math.round(self.xPos * self.currentScale * self.getBrowserZoom() + pageLayout.left) + 'px'});
                    setStyles(self.cross, {width: Math.round(self.signWidth * self.currentScale * self.getBrowserZoom()) + 'px'});
                    setStyles(self.cross, {height: Math.round(self.signHeight * self.currentScale * self.getBrowserZoom()) + 'px'});
                    if(self.addExtra) {
                        setStyles(self.divExtra, {width: self.extraWidth * self.currentScale * self.getBrowserZoom() + "px"});
                        setStyles(self.divExtra, {fontSize: self.#getExtraRenderedFontSize() + "px"});
                    }
                    self.lastWidth = w;
                    self.lastHeight = h;
                    self.#refreshAllPagesSigns();
                }, DEBOUNCE_DELAY);
            }, {signal: this.abortController.signal});
            this.abortController.signal.addEventListener('abort', () => clearTimeout(resizeTimer), {once: true});
        }
    }

    #getScrollContainer() {
        return document.getElementById("es-id-workspace-pdf");
    }

    #getScrollTop() {
        const workspace = this.#getScrollContainer();
        return workspace ? workspace.scrollTop : window.scrollY;
    }

    #getViewportHeight() {
        const workspace = this.#getScrollContainer();
        return workspace ? workspace.clientHeight : window.innerHeight;
    }

    #scrollBy(delta) {
        const workspace = this.#getScrollContainer();
        if (workspace) {
            workspace.scrollBy({top: delta, left: 0, behavior: 'auto'});
            return;
        }
        window.scrollBy(0, delta);
    }

    #scrollTo(top) {
        const workspace = this.#getScrollContainer();
        if (workspace) {
            workspace.scrollTo({top: Math.max(0, top), left: 0, behavior: 'auto'});
            return;
        }
        window.scrollTo(0, Math.max(0, top));
    }

    #getPageRelativeTop(pageNumber) {
        const page = document.querySelector("#es-id-page_" + pageNumber);
        if (page == null) {
            return 0;
        }
        return Math.round(layoutPosition(page)?.top ?? 0);
    }

    #getPageRelativeLeft(pageNumber) {
        const page = document.querySelector("#es-id-page_" + pageNumber);
        if (page == null) {
            return 0;
        }
        return Math.round(layoutPosition(page)?.left ?? 0);
    }

    #getPageLayout(pageNumber) {
        const page = document.querySelector("#es-id-page_" + pageNumber);
        if (page == null) {
            const pdf = document.querySelector("#es-id-pdf");
            return {
                top: 0,
                left: 0,
                width: parseInt(getComputedStyle(pdf).getPropertyValue("width"), 10) || 0,
                height: parseInt(getComputedStyle(pdf).getPropertyValue("height"), 10) || 0
            };
        }
        return {
            top: Math.round(layoutPosition(page)?.top ?? 0),
            left: Math.round(layoutPosition(page)?.left ?? 0),
            width: Math.round(layoutSize(page, 'width', true) || 0),
            height: Math.round(layoutSize(page, 'height', true) || 0)
        };
    }

    #getPageNumberFromElement(pageElement) {
        const rawPageNumber = pageElement?.getAttribute("page-num") ?? pageElement.id?.split("_")[1];
        const pageNumber = parseInt(rawPageNumber, 10);
        return Number.isFinite(pageNumber) ? pageNumber : null;
    }

    #getRectOverlapArea(rectA, rectB) {
        const overlapWidth = Math.max(0, Math.min(rectA.right, rectB.right) - Math.max(rectA.left, rectB.left));
        const overlapHeight = Math.max(0, Math.min(rectA.bottom, rectB.bottom) - Math.max(rectA.top, rectB.top));
        return overlapWidth * overlapHeight;
    }

    #getNearestPageNumberFromRect(rect) {
        const centerX = (rect.left + rect.right) / 2;
        const centerY = (rect.top + rect.bottom) / 2;
        let bestPageNumber = parseInt(this.cross?.getAttribute("page"), 10) || this.signPageNumber;
        let bestScore = Number.POSITIVE_INFINITY;

        document.querySelectorAll(".es-pdf-page").forEach((pageElement) => {
            const pageNumber = this.#getPageNumberFromElement(pageElement);
            if (!Number.isFinite(pageNumber)) {
                return;
            }
            const pageRect = pageElement.getBoundingClientRect();
            const pageCenterX = (pageRect.left + pageRect.right) / 2;
            const pageCenterY = (pageRect.top + pageRect.bottom) / 2;
            const distance = Math.hypot(centerX - pageCenterX, centerY - pageCenterY);
            if (distance < bestScore) {
                bestScore = distance;
                bestPageNumber = pageNumber;
            }
        });

        return bestPageNumber;
    }

    #centerOnCurrentViewport() {
        const pageLayout = this.#getPageLayout(this.signPageNumber);
        const zoom = this.getBrowserZoom();
        const scaleFactor = this.currentScale * zoom;
        const renderedWidthPixels = Math.max(0, Math.round(this.signWidth * scaleFactor));
        const renderedHeightPixels = Math.max(0, Math.round(this.signHeight * scaleFactor));
        const centeredLeftPixels = pageLayout.left + Math.max(0, (pageLayout.width - renderedWidthPixels) / 2);
        const viewportCenterY = this.#getScrollTop() + this.#getViewportHeight() / 2;
        const maxTop = Math.max(0, pageLayout.height - renderedHeightPixels);
        const centeredTop = Math.max(0, viewportCenterY - pageLayout.top - renderedHeightPixels / 2);
        this.xPos = Math.round((centeredLeftPixels - pageLayout.left) / scaleFactor);
        this.yPos = Math.min(Math.round(centeredTop / scaleFactor), Math.floor(maxTop / scaleFactor));
    }

    centerOnCurrentViewport() {
        if (this.isLight || this.signSpace != null || this.dropped) {
            return;
        }
        this.#centerOnCurrentViewport();
        this.applyCurrentSignRequestParams();
        this.refreshVisualState();
    }

    #refreshPageAttributeFromRect(rect) {
        let detectedPage = parseInt(this.cross?.getAttribute("page"), 10) || this.signPageNumber;
        const centerX = (rect.left + rect.right) / 2;
        const centerY = (rect.top + rect.bottom) / 2;
        let bestOverlapPage = null;
        let bestOverlapArea = 0;

        for (const pageElement of document.querySelectorAll(".es-pdf-page")) {
            const pageNumber = this.#getPageNumberFromElement(pageElement);
            if (!Number.isFinite(pageNumber)) {
                continue;
            }
            const pageRect = pageElement.getBoundingClientRect();
            const centerInsidePage = centerX >= pageRect.left
                && centerX <= pageRect.right
                && centerY >= pageRect.top
                && centerY <= pageRect.bottom;
            if (centerInsidePage) {
                detectedPage = pageNumber;
                bestOverlapPage = pageNumber;
                bestOverlapArea = Number.POSITIVE_INFINITY;
                break;
            }

            const overlapArea = this.#getRectOverlapArea(rect, pageRect);
            if (overlapArea > bestOverlapArea) {
                bestOverlapArea = overlapArea;
                bestOverlapPage = pageNumber;
            }
        }

        if (bestOverlapArea > 0 && Number.isFinite(bestOverlapPage)) {
            detectedPage = bestOverlapPage;
        } else if (!Number.isFinite(parseInt(detectedPage, 10))) {
            detectedPage = this.#getNearestPageNumberFromRect(rect);
        }

        this.signPageNumber = detectedPage;
        this.cross?.setAttribute("page", detectedPage);
        return detectedPage;
    }

    #initCross() {
        this.#createCross();
        this.#madeCrossDraggable();
        this.#madeCrossResizable();
        this.#createTools();
        this.extraWidth = 0;
        this.extraHeight = 0;
        if (!this.isSign) {
            this.#toggleMinimalTools();
        }
        if(this.restore) {
            // if(localStorage.getItem("zoom") != null) {
            //     this.signScale = parseFloat(localStorage.getItem("zoom"));
            // }
            if(localStorage.getItem("addWatermark") == null) {
                this.#toggleWatermark()
            }
        }
        if(this.isVisa || this.isSign) {
            this.signHeight = this.originalHeight * this.signScale;
            if(this.isVisa) {
                this.addWatermark = false;
                this.extraText = "";
                this.extraType = true;
                this.extraName = true;
                this.extraDate = false;
                this.isExtraText = true;
                this.addExtra = false;
                this.#toggleMinimalTools(this.hasForcedSignatureParams);
                this.#toggleExtra();
                this.#toggleName();
                this.#toggleDate();
                this.#toggleType();
                this.#toggleText();
                this.#refreshExtraDiv();
                this.#updateSize();
                this.addWatermark = false;
                this.#toggleWatermark();
                this.addImage = false;
                this.#toggleImage();
                this.extraOnTop = false;
                this.#toggleExtraOnTop();
            }
        }
        if(this.restore && this.isSign && !this.hasForcedSignatureParams) {
            const storedSignNumber = Number.parseInt(localStorage.getItem('signNumber'), 10);
            if (Number.isFinite(storedSignNumber)) {
                this.fireEvent("nextSign", storedSignNumber);
            }
            if (!this.isVisa && localStorage.getItem('addExtra') != null) {
                if (localStorage.getItem('addExtra') === "true") {
                    this.addExtra = false;
                    this.#toggleExtra();
                }
            }
            if (!this.isVisa) {
                this.#restoreUserParams();
            }
        }
        if(this.isShare && this.isSign) {
            this.addWatermark = true;
            this.#toggleWatermark();
            this.addExtra = false;
            this.#toggleExtra();
            this.isExtraText = false;
            this.#toggleText();
            setStyles(document.querySelector("#es-id-sign-extra_" + this.id), {display: 'none'});
            setStyles(document.querySelector("#es-id-extra-type_" + this.id), {display: 'none'});
            setStyles(document.querySelector("#es-id-extra-name_" + this.id), {display: 'none'});
            this.extraName = true;
            this.#toggleName();
            this.extraType = true;
            this.#toggleType();
            this.savedText = this.userName + "\nP.O.\n" + this.authUserName;
            this.extraText = this.savedText;
            if (this.textareaExtra != null) this.textareaExtra.value = this.savedText;
            this.#refreshExtraDiv();
            this.#updateSize();
            this.textareaExtra?.toggleAttribute("readonly", true);
        }

        if(this.isOtp && this.isSign) {
            document.querySelector("#es-id-canvas-btn_" + this.id)?.remove();
            document.querySelector("#es-id-mobile-canvas-btn_" + this.id)?.remove();
            document.querySelector("#es-id-erase-canvas-btn_" + this.id)?.remove();
            this.#toggleExtra();
            this.#toggleText();
            if(this.userName.length < 2) {
                this.#toggleName();
            }
            const otp = cloneTemplate('es-id-sign-otp-template');
            if (this.phone != null) otp.querySelector('[data-sign-phone]').textContent = ' : ' + this.phone;
            document.querySelector("#es-id-extra-type-div_" + this.id)?.replaceChildren(otp);
            const externalSignatureParams = this.#getExternalSignatureParams();
            if(externalSignatureParams != null) {
                this.addWatermark = !externalSignatureParams.addWatermark;
                this.#toggleWatermark();
                this.extraDate = !externalSignatureParams.extraDate;
                this.#toggleDate();
                this.extraType = !externalSignatureParams.extraType;
                this.#toggleType();
                this.extraName = !externalSignatureParams.extraName;
                this.#toggleName();
                this.addExtra = !externalSignatureParams.addExtra;
                this.#toggleExtra();
                this.isExtraText = (externalSignatureParams.extraText === null);
                this.#toggleText();
                if(externalSignatureParams.extraText != null) {
                    this.extraText = externalSignatureParams.extraText;
                    if (this.textareaExtra != null) this.textareaExtra.value = externalSignatureParams.extraText;
                }
                this.extraOnTop = !externalSignatureParams.extraOnTop;
                this.#toggleExtraOnTop();
                document.querySelector("#es-id-extra-tools_" + this.id)?.remove();
                document.querySelector("#es-id-display-more-tools_" + this.id)?.remove();
            }
        }
        this.cross?.setAttribute("page", this.signPageNumber);
    }

    #initLight() {
        this.cross = document.querySelector("#es-id-cross_" + this.id);
        this.tools = document.querySelector("#es-id-cross-tools_" + this.id);
        this.canvas = document.querySelector("#es-id-canvas_" + this.id);
        this.signScale=2;
        this.originalWidth = 300;
        this.originalHeight = 75;
        this.signWidth = 300;
        this.signHeight = 150;
        setStyles(this.cross, {width: this.originalWidth + "px"});
        setStyles(this.cross, {height: this.originalHeight + "px"});
        setStyles(this.cross, {backgroundPosition: "bottom"});
        this.#restoreFromFavorite();
        let img = "data:image/jpeg;charset=utf-8;base64, " + this.signImages[0];
        setStyles(this.canvas, {backgroundImage: "url('" + img + "')"});
        setStyles(this.canvas, {backgroundSize: '200px'});
        setStyles(this.canvas, {backgroundRepeat: "no-repeat"});
        if(this.text != null) {
            this.textareaExtra?.toggleAttribute("readonly", true);
            this.textareaExtra?.toggleAttribute("disabled", true);
        }
        this.#refreshExtraDiv();
        this.extraOnTop = !this.extraOnTop;
        this.#toggleExtraOnTop();
    }

    #initSpot() {
        console.log("init spot");
        this.#createCross();
        this.cross?.classList.add("cross-spot");
        this.#madeCrossDraggable();
        this.#madeCrossResizable();
        this.#createTools();
        this.#updateSize();
        this.#toggleMinimalTools();
        const positionHelp = cloneTemplate('es-id-sign-position-help-template');
        this.cross.append(positionHelp);
        setStyles(this.cross, {width: Math.round(this.signWidth * this.signScale * this.currentScale) + "px"});
        setStyles(this.cross, {height: Math.round(this.signHeight * this.signScale * this.currentScale) + "px"});
        this.#updateSpotFontSize();
        const spotTools = cloneTemplate('es-id-spot-tools-template');
        spotTools.firstElementChild.id = 'es-id-spot-tools_' + this.id;
        this.cross.prepend(spotTools);
        ["pointerdown","mousedown","click"].forEach(type => document.querySelector("#es-id-spot-tools_" + this.id)?.addEventListener(type, function(e) {
            e.stopPropagation();
        }, {signal: this.abortController.signal}));
        this.tools.remove();
        this.submitAddSpotBtn = document.querySelector("#es-id-submit-add-spot");
        this.submitAddSpotBtn?.addEventListener("click", function () {
            bootstrap.Modal.getOrCreateInstance(document.querySelector("#es-id-spot-modal")).show();
        }, {signal: this.abortController.signal});
        let self = this;
        document.querySelector("#es-id-delete-add-spot")?.addEventListener("click", function (){
            self.#deleteSign();
        }, {signal: this.abortController.signal});
        this.saveSpotButton = document.querySelector("#es-id-save-spot-button");
        this.saveSpotButton?.addEventListener('click', e => this.#saveSpot(e), {signal: this.abortController.signal});
        this.centerOnCurrentViewport();
        const dragRect = this.cross?.getBoundingClientRect?.();
        if (dragRect != null) {
            this.#refreshPageAttributeFromRect(dragRect);
            this.#updatePlacementState(dragRect);
        } else {
            this.#syncSpotSaveState();
        }
    }

    #updateSpotFontSize(renderedHeight = null) {
        if (this.signImages !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            return;
        }
        let effectiveHeight = renderedHeight;
        if (!Number.isFinite(effectiveHeight)) {
            effectiveHeight = parseInt(getComputedStyle(this.cross).getPropertyValue("height"), 10);
        }
        if (!Number.isFinite(effectiveHeight)) {
            return;
        }
        setStyles(this.cross, {fontSize: Math.round(effectiveHeight / 8) + "px"});
        this.cross.querySelectorAll(".es-sign-icon").forEach(icon => icon.style.fontSize = Math.round(effectiveHeight / 4) + "px");
    }

    async #saveSpot() {
        const stepField = document.querySelector("[name='spotStepNumber']");
        const recipientField = document.querySelector("[name='recipientId']");
        const stepSlim = stepField?.slim;
        const recipientSlim = recipientField?.slim;

        this.spotStepNumber = stepField?.value;
        if ((this.spotStepNumber == null || this.spotStepNumber === "") && stepSlim != null && typeof stepSlim.getSelected === "function") {
            const slimValue = stepSlim.getSelected();
            this.spotStepNumber = Array.isArray(slimValue) ? (slimValue[0] ?? "") : (slimValue ?? "");
        }

        this.spotRecipientId = recipientField?.value;
        if ((this.spotRecipientId == null || this.spotRecipientId === "") && recipientSlim != null && typeof recipientSlim.getSelected === "function") {
            const slimValue = recipientSlim.getSelected();
            this.spotRecipientId = Array.isArray(slimValue) ? (slimValue[0] ?? "") : (slimValue ?? "");
        }
        if(this.spotStepNumber == null || this.spotStepNumber === "") {
            alert("Merci de selectionner une étape");
        } else {
            if(this.spotRecipientId === "") {
                this.spotRecipientId = null;
            }
            if (!this.inside || !this.isInsideCurrentPage()) {
                this.#syncSpotSaveState();
                return;
            }
            const saveSpotButton = document.querySelector("#es-id-save-spot-button");
            const initialBtnHtml = saveSpotButton?.innerHTML;
            saveSpotButton?.toggleAttribute("disabled", true);
            let commentUrlParams = "comment=" + encodeURIComponent(document.querySelector("#es-id-spot-comment")?.value ?? "") +
                "&commentPosX=" + Math.round(this.xPos * this.getBrowserZoom()) +
                "&commentPosY=" + Math.round(this.yPos * this.getBrowserZoom()) +
                "&commentScale=" + this.signScale / this.getBrowserZoom() +
                "&commentPageNumber=" + this.signPageNumber +
                "&spotStepNumber=" + this.spotStepNumber +
                (this.spotRecipientId != null ? "&recipientId=" + this.spotRecipientId : "") +
                "&" + this.csrf.parameterName + "=" + this.csrf.token;
            this.signRequestId = saveSpotButton?.getAttribute("data-es-signrequest-id");
            let url = "/user/signrequests/add-spot/" + this.signRequestId + "?" + commentUrlParams;
            if (this.signType === "form") {
                url = "/" + this.userName + "/forms/add-spot/" + this.signRequestId + "?" + commentUrlParams;
            }
            try {
                const response = await fetch(url, {
                    method: 'POST',
                    headers: {
                        'X-Requested-With': 'XMLHttpRequest',
                        Accept: "text/plain"
                    }
                });
                if (!response.ok) {
                    const responseText = await response.text();
                    const error = new Error(responseText || `HTTP ${response.status}`);
                    error.responseText = responseText;
                    throw error;
                }
                const data = await response.text();
                bootstrap.Modal.getOrCreateInstance(document.querySelector("#es-id-spot-modal")).hide();
                saveSpotButton?.classList.remove("btn-success");
                saveSpotButton?.classList.add("btn-outline-success");
                saveSpotButton?.replaceChildren(cloneTemplate('es-id-spot-saved-template'));
                this.transformToDisplayedSpot(data);
                NotificationCenter.showSnackbar("Emplacement enregistré", "success", {
                    delay: 2500
                });
                setTimeout(() => {
                    saveSpotButton?.classList.remove("btn-outline-success");
                    saveSpotButton?.classList.add("btn-success");
                    saveSpotButton.innerHTML = initialBtnHtml;
                    saveSpotButton?.toggleAttribute("disabled", false);
                }, 1000);
            } catch (error) {
                saveSpotButton?.toggleAttribute("disabled", false);
                saveSpotButton.innerHTML = initialBtnHtml;
                const message = error?.responseText || globalThis.esupMessage('dialog.message.saveSpotFailed');
                esupDialog.alert({dialogType: 'error', message});
            }
        }
    }

    isInsideCurrentPage() {
        const pageLayout = this.#getPageLayout(this.signPageNumber);
        const scaleFactor = this.currentScale * this.getBrowserZoom();
        const pageWidth = Math.round((pageLayout.width || 0) / scaleFactor);
        const pageHeight = Math.round((pageLayout.height || 0) / scaleFactor);
        const x = Number.parseFloat(this.xPos);
        const y = Number.parseFloat(this.yPos);
        const width = Number.parseFloat(this.signWidth);
        const height = Number.parseFloat(this.signHeight);
        return Number.isFinite(x)
            && Number.isFinite(y)
            && Number.isFinite(width)
            && Number.isFinite(height)
            && width > 0
            && height > 0
            && x >= 0
            && y >= 0
            && x + width <= pageWidth
            && y + height <= pageHeight;
    }

    #syncSpotSaveState() {
        if (this.signImages !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            return;
        }
        const canSave = this.inside && this.isInsideCurrentPage();
        const title = canSave
            ? "Enregistrer"
            : "L'emplacement doit etre entierement dans une page";
        if (this.submitAddSpotBtn != null) {
            this.submitAddSpotBtn?.toggleAttribute("disabled", Boolean(!canSave));
            this.submitAddSpotBtn?.setAttribute("title", title);
            this.submitAddSpotBtn?.classList.toggle("text-success", canSave);
            this.submitAddSpotBtn?.classList.toggle("text-secondary", !canSave);
        }
        if (this.saveSpotButton != null) {
            this.saveSpotButton?.toggleAttribute("disabled", Boolean(!canSave));
            this.saveSpotButton?.setAttribute("title", title);
        }
    }

    transformToDisplayedSpot(spotId) {
        const parsedSpotId = parseInt(spotId, 10);
        if (!Number.isFinite(parsedSpotId)) {
            return;
        }

        const spotDomId = "es-id-sign-space_spot_" + parsedSpotId;
        const spotSelector = "#" + spotDomId;
        document.querySelector(spotSelector)?.remove();

        // Figer totalement l'objet edition avant de le transformer en spot visuel.
        if (this.cross?.classList.contains("es-placement-draggable")) {
            try { placementInteractions.drag(this.cross, "destroy"); } catch (e) {}
        }
        try { placementInteractions.resize(this.cross, "destroy"); } catch (e) {}
        this.tools && this.tools.remove();
        this.#deactivateKeyboardPlacement();

        const pageLayout = this.#getPageLayout(this.signPageNumber);
        const zoom = this.getBrowserZoom();
        const cssLeft = Math.round(this.xPos * this.currentScale * zoom + pageLayout.left);
        const cssTop = Math.round(this.yPos * this.currentScale * zoom + pageLayout.top);
        const cssWidth = parseInt(getComputedStyle(this.cross).getPropertyValue("width"), 10) || Math.round(this.signWidth * this.currentScale * zoom);
        const cssHeight = parseInt(getComputedStyle(this.cross).getPropertyValue("height"), 10) || Math.round(this.signHeight * this.currentScale * zoom);
        const pdfWidth = parseInt(cssWidth / (this.currentScale * zoom), 10) || 0;
        const pdfHeight = parseInt(cssHeight / (this.currentScale * zoom), 10) || 0;
        const spotStepNumber = parseInt(this.spotStepNumber, 10);
        const spot = cloneTemplate('es-id-sign-space-template').firstElementChild;
        spot.id = spotDomId;
        Object.assign(spot.dataset, {esSpotId: parsedSpotId, esStepNumber: Number.isFinite(spotStepNumber) ? spotStepNumber : '', esPosPage: this.signPageNumber, esPosX: this.xPos, esPosY: this.yPos, esSignWidth: pdfWidth, esSignHeight: pdfHeight});
        if (this.spotRecipientId != null) spot.dataset.esRecipientId = this.spotRecipientId;
        const content = cloneTemplate('es-id-sign-space-content-template');
        if (Number.isFinite(spotStepNumber)) {
            renderSignStepLabel(content, spotStepNumber, this.spotRecipientId);
        }
        spot.append(content);
        const documentOverlayZIndex = this.cross.style.getPropertyValue('--es-document-overlay-z-index');
        spot.style.setProperty('--es-document-overlay-z-index', documentOverlayZIndex);
        document.getElementById('es-id-pdf').append(spot);

        const spotDiv = document.querySelector(spotSelector);
        setStyles(spotDiv, {left: cssLeft + "px"});
        setStyles(spotDiv, {top: cssTop + "px"});
        setStyles(spotDiv, {width: cssWidth + "px"});
        setStyles(spotDiv, {height: cssHeight + "px"});
        setStyles(spotDiv, {fontSize: Math.round(cssHeight * 0.15) + "px"});
        spotDiv.querySelectorAll(".es-sign-icon").forEach(icon => icon.style.fontSize = Math.round(cssHeight * 0.45) + "px");

        const deleteBtn = spotDiv?.querySelector(".es-slot-delete-btn");
        deleteBtn?.addEventListener("click", async (e) => {
            e.stopPropagation();
            let deleteUrl = "/ws-secure/global/delete-spot/" + this.signRequestId + "/" + parsedSpotId + "?" + this.csrf.parameterName + "=" + this.csrf.token;
            if (this.signType === "form") {
                deleteUrl = "/" + this.userName + "/forms/delete-spot/" + this.signRequestId + "/" + parsedSpotId + "?" + this.csrf.parameterName + "=" + this.csrf.token;
            }
            try {
                const response = await fetch(deleteUrl, {
                    method: 'DELETE',
                    headers: {
                        'X-Requested-With': 'XMLHttpRequest',
                    }
                });
                if (!response.ok) {
                    throw new Error(`HTTP ${response.status}`);
                }
                spotDiv.remove();
                this.fireEvent("spotDeleted", [parsedSpotId]);
            } catch (error) {
                console.debug('Request failed', error);
            }
        }, {signal: this.abortController.signal});

        // Notify upper layers so the new spot can become immediately signable when applicable.
        this.fireEvent("spotSaved", [{
            id: parsedSpotId,
            documentOverlayZIndex,
            signPageNumber: this.signPageNumber,
            xPos: this.xPos,
            yPos: this.yPos,
            signWidth: pdfWidth,
            signHeight: pdfHeight,
            stepNumber: spotStepNumber,
            recipientId: this.spotRecipientId
        }]);

        this.#deleteSign();
    }

    #restoreFromFavorite() {
        const favorite = JSON.parse(sessionStorage.getItem("favoriteSignRequestParams") || "null");
        if (favorite == null) {
            return;
        }
        this.addWatermark = !!favorite.addWatermark;
        this.extraText = favorite.extraText || "";
        this.extraOnTop = favorite.extraOnTop !== false;
        this.extraType = !!favorite.extraType;
        this.extraName = !!favorite.extraName;
        this.extraDate = !!favorite.extraDate;
        this.isExtraText = !(this.extraText !== "");
        if (this.explicitModelSignImageNumber == null && Number.isFinite(parseInt(favorite.signImageNumber, 10))) {
            this.signImageNumber = parseInt(favorite.signImageNumber, 10);
        }
    }

    #createCross() {
        let divName = "es-id-cross_" + this.id;
        const fragment = cloneTemplate(this.isSign ? 'es-id-sign-cross-template' : 'es-id-sign-cross-empty-template');
        const cross = fragment.querySelector('.es-cross');
        cross.id = divName;
        const canvas = fragment.querySelector(this.isSign ? 'canvas' : 'input');
        canvas.id = 'es-id-canvas_' + this.id;
        if (this.isSign) canvas.style.bottom = this.padMargin + 2 + 'px';
        document.getElementById('es-id-pdf').prepend(fragment);
        this.cross = cross;
        this.canvas = canvas;
        if (this.isSign) {
            setStyles(this.cross, {width: 200});
            setStyles(this.canvas, {width: 200});
        } else this.canvasBtn = this.canvas;

        setStyles(this.cross, {position: "absolute"});
        // Keep a stable absolute origin even when #es-id-pdf layout changes (flex/center).
        setStyles(this.cross, {left: "0px"});
        setStyles(this.cross, {top: "0px"});
        bringDocumentOverlayToFront(cross);
        this.cross?.setAttribute("data-id", this.id);
        this.cross?.setAttribute("tabindex", "-1");

    }

    #activateKeyboardPlacement() {
        activeKeyboardPlacementId = this.id;
        activeKeyboardPlacementController?.abort();
        activeKeyboardPlacementController = new AbortController();
        document.addEventListener('keydown', e => {
            if (this.#handleKeydown(e) === false) {
                e.preventDefault();
                e.stopPropagation();
            }
        }, {signal: activeKeyboardPlacementController.signal});
    }

    #deactivateKeyboardPlacement() {
        if (activeKeyboardPlacementId === this.id) {
            activeKeyboardPlacementId = null;
            activeKeyboardPlacementController?.abort();
            activeKeyboardPlacementController = null;
        }
        if (this.cross?.getAttribute('aria-labelledby') === 'es-id-placement-keyboard-label') {
            ["role","aria-labelledby","aria-describedby"].forEach(name => this.cross?.removeAttribute(name));
        }
    }

    #isKeyboardPlacementActive() {
        return activeKeyboardPlacementId === this.id
            && this.tools != null
            && !this.tools?.classList.contains("d-none");
    }

    refreshVisualState() {
        if (this.cross == null) {
            return;
        }
        this.cross?.classList.toggle("es-cross-dropped", this.signSpace != null && this.dropped);
        const dragRect = this.cross?.getBoundingClientRect?.();
        if (dragRect != null) {
            this.#refreshPageAttributeFromRect(dragRect);
            this.#updatePlacementState(dragRect);
            return;
        }
        this.#computeBgColor();
    }

    activatePlacement() {
        if (this.isLight || this.cross == null) {
            return;
        }
        this.#wantUnlock();
    }

    restorePlacementAppearance(params) {
        this.strokeWidth = params.strokeWidth ?? null;
        this.red = params.red ?? 0;
        this.green = params.green ?? 0;
        this.blue = params.blue ?? 0;
        if (params.allPages != null && params.allPages !== this.allPages) {
            this.#toggleAllPages();
        }
        this.signWidth = params.signWidth * this.signScale;
        this.signHeight = params.signHeight * this.signScale;
        if (this.signImageNumber >= -4 && this.signImageNumber <= -1) {
            this.originalWidth = params.signWidth;
            this.originalHeight = params.signHeight;
            if (this.signImageNumber !== -4) {
                this.originalWidth = Math.min(this.originalWidth, this.originalHeight);
                this.originalHeight = this.originalWidth;
                this.signWidth = this.originalWidth * this.signScale;
                this.signHeight = this.signWidth;
            }
            this.#renderVectorAnnotation();
        }
        this.applyCurrentSignRequestParams();
        // Normalize before display, using the same geometry as draft saves and drops.
        if (!this.synchronizePositionWithRenderedCross()) {
            this.#refreshAllPagesSigns();
        }
    }

    placeNearCopySource(xPos, yPos) {
        const pageLayout = this.#getPageLayout(this.signPageNumber);
        const scale = this.currentScale * this.getBrowserZoom();
        const maxX = Math.max(0, Math.floor(pageLayout.width / scale - this.signWidth));
        const maxY = Math.max(0, Math.floor(pageLayout.height / scale - this.signHeight));
        const offset = 20;
        const sourceX = Math.min(xPos, maxX);
        const sourceY = Math.min(yPos, maxY);
        this.xPos = sourceX + offset;
        this.yPos = sourceY + offset;
        if (this.xPos > maxX && sourceX > maxX - sourceX) {
            this.xPos = Math.max(0, sourceX - offset);
        }
        if (this.yPos > maxY && sourceY > maxY - sourceY) {
            this.yPos = Math.max(0, sourceY - offset);
        }
        this.xPos = Math.min(this.xPos, maxX);
        this.yPos = Math.min(this.yPos, maxY);
        this.applyCurrentSignRequestParams();
        this.#refreshAllPagesSigns();
    }

    hideDuringInitialPlacement() {
        setStyles(this.cross, {visibility: "hidden"});
    }

    showAfterInitialPlacement() {
        setStyles(this.cross, {visibility: ""});
        this.#refreshAllPagesSigns();
    }

    #enableCanvas() {
        if (this.cross?.classList.contains("es-placement-draggable")) {
            placementInteractions.drag(this.cross, "disable");
        }
        setStyles(this.canvas, {display: ''});
        setStyles(this.canvas, {
            cursor: "crosshair",
            pointerEvents: ""
        });
        setStyles(this.cross, {backgroundImage: ""});
        this.userSignaturePad = new UserSignaturePad("es-id-canvas_" + this.id);
        this.userSignaturePad.signImageBase64 = document.getElementById("signImageBase64_" + this.id);
    }

    #disableCanvas() {
        if(this.signType != null && this.cross?.classList.contains("es-placement-draggable")) {
            placementInteractions.drag(this.cross, "enable");
        }
        setStyles(this.canvas, {display: 'none'});
        setStyles(this.canvas, {
            backgroundImage: "",
            backgroundPosition: "",
            backgroundRepeat: "",
            backgroundSize: "",
            background: "",
            cursor: "",
            pointerEvents: ""
        });
        if (document.querySelector("#signImageBase64_" + this.id) != null) document.querySelector("#signImageBase64_" + this.id).value = "";
        this.eraseCanvasBtn?.classList.add("d-none");
        if(this.userSignaturePad != null) {
            this.userSignaturePad.clear();
            this.userSignaturePad.signImageBase64 = null;
            this.userSignaturePad.destroy();
            this.userSignaturePad = null;
        }
        this.resetMobileSignatureFlow({clearToken: true, force: true});
    }

    #clearCanvasSignature() {
        if (this.userSignaturePad == null) {
            this.#enableCanvas();
        } else if (this.cross?.classList.contains("es-placement-draggable")) {
            placementInteractions.drag(this.cross, "disable");
        }
        setStyles(this.canvas, {display: ''});
        setStyles(this.canvas, {
            cursor: "crosshair",
            pointerEvents: ""
        });
        this.userSignaturePad.clear();
        this.resetMobileSignatureFlow({clearToken: true, force: true});
    }

    #createMobileSignatureFlow() {
        return new MobileSignatureFlow(this, {
            isTouchDevice: () => this.isTouchDevice(),
            ensureCanvasReadyForMobilePreview: () => this.#ensureCanvasReadyForMobilePreview(),
            enableDragAfterMobilePreview: () => this.#enableDragAfterMobilePreview(),
            loadSignatureImage: signImageBase64 => this.userSignaturePad.loadImage(signImageBase64),
            showEraseButton: () => this.eraseCanvasBtn?.classList.remove("d-none"),
            hasSignatureImage: () => this.userSignaturePad != null && !!this.userSignaturePad.signImageBase64Val,
            getSignatureImageBase64: () => this.userSignaturePad.signImageBase64Val,
            changeSignImage: signImageNumber => this.changeSignImage(signImageNumber)
        });
    }

    #ensureMobileSignModalListeners() {
        this.mobileSignatureFlow.ensureModalListeners();
    }

    resetMobileSignatureFlow({clearToken = false, force = false} = {}) {
        this.mobileSignatureFlow.reset({clearToken, force});
    }

    #ensureCanvasReadyForMobilePreview() {
        if (this.userSignaturePad == null) {
            this.#enableCanvas();
            return;
        }
        if (this.cross?.classList.contains("es-placement-draggable")) {
            placementInteractions.drag(this.cross, "disable");
        }
        setStyles(this.canvas, {display: ''});
        setStyles(this.canvas, {
            cursor: "crosshair",
            pointerEvents: ""
        });
        setStyles(this.cross, {backgroundImage: ""});
    }

    #enableDragAfterMobilePreview() {
        if (this.cross?.classList.contains("es-placement-draggable")) {
            placementInteractions.drag(this.cross, "enable");
        }
        setStyles(this.canvas, {
            cursor: "move",
            pointerEvents: "none"
        });
    }

    persistMobileSignaturePreviewIfNeeded() {
        return this.mobileSignatureFlow.persistPreviewIfNeeded();
    }

    isTouchDevice() {
        return (('ontouchstart' in window) ||
            (navigator.maxTouchPoints > 0) ||
            (navigator.msMaxTouchPoints > 0));
    }

    #createTools() {
        let tools = this.#getTools()
        tools?.classList.remove("d-none");
        this.cross.prepend(tools);
        this.tools = tools;
    }

    #attachPrefill(textarea) {
        document.getElementById('es-sign-textpart-prefill-' + this.id)?.remove();
        if ((this.isSign && (this.hasForcedSignatureParams || this.isShare || this.text != null))
                || textarea.readOnly || textarea.matches(':disabled')) {
            return;
        }
        const prefill = createPrefillSelect(textarea.id, this.id, () => {
            if (this.locked || textarea.readOnly || textarea.matches(':disabled')
                    || (this.isSign && (this.hasForcedSignatureParams || this.isShare || this.text != null))) {
                return false;
            }
            if (this.textareaPart === textarea) {
                if (this.cross?.classList.contains('es-placement-draggable')) placementInteractions.drag(this.cross, 'disable');
                setStyles(this.textareaPart, {pointerEvents: 'auto'});
            }
        });
        if (prefill) {
            prefill.classList.add('es-cross-tools', 'position-absolute', 'border-0');
            prefill.dataset.prefillTarget = textarea.id;
            this.cross.append(prefill);
            const sync = () => this.#syncPrefillView();
            const syncAfterBlur = () => window.setTimeout(sync, 0);
            textarea.addEventListener('focus', sync, {signal: this.abortController.signal});
            textarea.addEventListener('blur', syncAfterBlur, {signal: this.abortController.signal});
            prefill.addEventListener('focusin', sync, {signal: this.abortController.signal});
            prefill.addEventListener('focusout', syncAfterBlur, {signal: this.abortController.signal});
            const select = document.getElementById(prefill.id + '-select');
            textarea.addEventListener('keydown', event => {
                if (event.key === 'Tab' && !event.shiftKey && !select.disabled && !prefill.classList.contains('d-none')) {
                    event.preventDefault();
                    event.stopPropagation();
                    select.focus();
                }
            }, {signal: this.abortController.signal});
            select.addEventListener('keydown', event => {
                if (event.key === 'Tab' && event.shiftKey) {
                    event.preventDefault();
                    event.stopPropagation();
                    textarea.focus();
                }
            }, {signal: this.abortController.signal});
            this.#syncPrefillView();
        }
    }

    #syncPrefillView() {
        const prefill = document.getElementById('es-sign-textpart-prefill-' + this.id);
        if (!prefill) return;
        const textarea = document.getElementById(prefill.dataset.prefillTarget);
        const isTextPart = this.textareaPart === textarea;
        const focused = document.activeElement === textarea || prefill.contains(document.activeElement);
        const visible = textarea != null && focused && !this.locked && !textarea.readOnly && !textarea.matches(':disabled')
                && textarea.style.display !== 'none' && (isTextPart || (this.addExtra && this.isExtraText));
        prefill.classList.toggle('d-none', !visible);
        if (!visible) return;
        const fieldRect = textarea.getBoundingClientRect();
        const cross = this.cross;
        const crossRect = cross.getBoundingClientRect();
        const scaleX = crossRect.width / cross.offsetWidth || 1;
        const scaleY = crossRect.height / cross.offsetHeight || 1;
        prefill.style.left = (fieldRect.left - crossRect.left) / scaleX + 'px';
        prefill.style.top = (fieldRect.bottom - crossRect.top) / scaleY + 'px';
        prefill.style.bottom = 'auto';
        prefill.style.width = fieldRect.width / scaleX + 'px';
    }

    #restoreUserParams() {
        if (JSON.parse(localStorage.getItem('addWatermark')) != null) {
            if(JSON.parse(localStorage.getItem('addWatermark')) === true) {
                this.addWatermark = false;
                this.#toggleWatermark();
            }
        }
        if(this.addExtra) {
            if (JSON.parse(localStorage.getItem('extraOnTop')) != null) {
                if (JSON.parse(localStorage.getItem('extraOnTop')) === false) {
                    if (this.divExtra != null && this.extraOnTop) {
                        this.#toggleExtraOnTop();
                    }
                }
            }
            if (JSON.parse(localStorage.getItem('extraType')) != null) {
                if (JSON.parse(localStorage.getItem('extraType')) === true) {
                    this.#toggleType();
                }
            }
            if (JSON.parse(localStorage.getItem('extraName')) != null) {
                if (JSON.parse(localStorage.getItem('extraName')) === true) {
                    this.#toggleName();
                }
            }
            if (JSON.parse(localStorage.getItem('extraText')) != null) {
                if (JSON.parse(localStorage.getItem('extraText')) === true) {
                    this.#toggleText();
                }
            }
            if (JSON.parse(localStorage.getItem('extraDate')) != null) {
                if (JSON.parse(localStorage.getItem('extraDate')) === true) {
                    this.#toggleDate();
                }
            }
        }
        if (JSON.parse(localStorage.getItem('addImage')) != null && this.signImages.length > 0) {
            if(JSON.parse(localStorage.getItem('addImage')) === false) {
                this.addImage = true;
                this.#toggleImage();
            } else {
                let signImageBtn = document.querySelector("#es-id-sign-image_" + this.id);
                if(!this.addImage) {
                    signImageBtn?.classList.add("btn-outline-dark");
                }
                if(!this.addExtra) {
                    signImageBtn?.toggleAttribute("disabled", true);
                }
            }
        } else {
            if(!this.addExtra) {
                document.querySelector("#es-id-sign-image_" + this.id)?.toggleAttribute("disabled", true);
            }
        }
        this.#syncExtraLayoutButtons();
    }

    static resolveVisaSignatureParams(signatureUiConfig, restoredSignRequestParams = null) {
        const params = restoredSignRequestParams ?? signatureUiConfig?.visaSignatureParams;
        if (params == null) {
            return null;
        }
        return {
            ...params,
            extraText: params.extraText ?? "",
            textPart: null
        };
    }

    #applyVisaSignatureParams(params) {
        if (params == null) {
            return;
        }
        // Keep the image enabled while updating the extra controls.
        if (!this.addImage) {
            this.#toggleImage();
        }
        if (!this.addExtra) {
            this.#toggleExtra();
        }
        if (params.extraType != null && params.extraType !== this.extraType) {
            this.#toggleType();
        }
        if (params.extraName != null && params.extraName !== this.extraName) {
            this.#toggleName();
        }
        if (params.extraDate != null && params.extraDate !== this.extraDate) {
            this.#toggleDate();
        }
        this.savedText = params.extraText;
        if (params.isExtraText != null && params.isExtraText !== this.isExtraText) {
            this.#toggleText();
        }
        if (params.addImage != null && params.addImage !== this.addImage) {
            this.#toggleImage();
        }
        if (params.extraOnTop != null) {
            this.#setExtraLayout(params.extraOnTop);
        }
        if (params.addExtra != null && params.addExtra !== this.addExtra) {
            this.#toggleExtra();
        }
        if (params.addWatermark != null && params.addWatermark !== this.addWatermark) {
            this.#toggleWatermark();
        }
        if (params.allPages != null && params.allPages !== this.allPages) {
            this.#toggleAllPages();
        }
        this.signImageNumber = params.signImageNumber ?? this.signImageNumber;
        this.textPart = null;
        this.extraText = this.isExtraText ? params.extraText : "";
        if (this.textareaExtra != null) this.textareaExtra.value = this.extraText;
        this.#refreshExtraDiv();
        this.#updateSize();
    }

    #applyExplicitModelUiState(explicitModelUiState) {
        if (explicitModelUiState == null || !this.isSign || this.isVisa) {
            return;
        }

        if (explicitModelUiState.addWatermark) {
            this.addWatermark = false;
            this.#toggleWatermark();
        }

        if (explicitModelUiState.addExtra) {
            this.addExtra = false;
            this.#toggleExtra();
            if (!explicitModelUiState.extraOnTop && this.divExtra != null && this.extraOnTop) {
                this.#toggleExtraOnTop();
            }
            if (explicitModelUiState.extraType) {
                this.extraType = false;
                this.#toggleType();
            }
            if (explicitModelUiState.extraName) {
                this.extraName = false;
                this.#toggleName();
            }
            if (explicitModelUiState.extraText !== "") {
                this.savedText = explicitModelUiState.extraText;
                this.isExtraText = false;
                this.#toggleText();
            }
            if (explicitModelUiState.extraDate) {
                this.extraDate = false;
                this.#toggleDate();
            }
        }

        if (explicitModelUiState.addImage !== this.addImage && this.addExtra) {
            this.#toggleImage();
        }
        this.#syncExtraLayoutButtons();
    }

    #applyRestoredModelUiState(explicitModelUiState) {
        if (explicitModelUiState == null || !this.isSign || this.isVisa) {
            return;
        }
        if (explicitModelUiState.addWatermark !== this.addWatermark) {
            this.#toggleWatermark();
        }
        if (explicitModelUiState.addExtra !== this.addExtra) {
            this.#toggleExtra();
        }
        if (explicitModelUiState.addExtra) {
            this.#setExtraLayout(explicitModelUiState.extraOnTop);
            if (explicitModelUiState.extraType !== this.extraType) {
                this.#toggleType();
            }
            if (explicitModelUiState.extraName !== this.extraName) {
                this.#toggleName();
            }
            if (explicitModelUiState.extraDate !== this.extraDate) {
                this.#toggleDate();
            }
            this.savedText = explicitModelUiState.extraText;
            if ((explicitModelUiState.extraText !== "") !== this.isExtraText) {
                this.#toggleText();
            }
        }
        if (explicitModelUiState.addImage !== this.addImage && this.addExtra) {
            this.#toggleImage();
        }
        this.#syncExtraLayoutButtons();
    }

    syncExtraLayoutFromState() {
        if (this.divExtra == null || !this.addExtra) {
            this.#syncExtraLayoutButtons();
            return;
        }

        if (this.extraOnTop) {
            this.divExtra?.classList.add("es-div-extra-top");
            this.divExtra?.classList.remove("es-div-extra-right");
        } else {
            this.divExtra?.classList.add("es-div-extra-right");
            this.divExtra?.classList.remove("es-div-extra-top");
        }

        this.#refreshExtraDiv();
        this.#syncExtraLayoutButtons();
    }

    #getNewScale(ui) {
        if (!this.addExtra || this.extraOnTop) {
            return Math.round((ui.size.width / (this.currentScale)) / (this.originalWidth) * 100) / 100;
        } else {
            return Math.round((ui.size.height / (this.currentScale)) / (this.originalHeight) * 100) / 100;
        }
    }

    #madeCrossDraggable() {
        let self = this;
        placementInteractions.drag(this.cross, {
            containment: "#es-id-pdf",
            cancel: "button, input, textarea, select, option, .es-cross-tools, .es-extra-tools",
            snap: ".es-pdf-page",
            snapMode: "inner",
            snapTolerance: 10 / this.getBrowserZoom(),
            refreshPositions:true,
            scroll: true,
            start: function() {
                if (self.textareaPart != null) {
                    self.#textDragged = true;
                    self.textareaPart.blur();
                }
                self.setSlotDeleteButtonsEnabled(false);
                self.detachFromCurrentSignSpace();
            },
            drag: function() {
                if(self.firstLaunch) {
                    self.firstLaunch = false;
                    setStyles(self.cross, {backgroundColor: "var(--color-rgba-248-249-250-09)"});
                }
                self.tools?.classList.add("d-none");
                if (self.signImages === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
                    const dragRect = self.cross?.getBoundingClientRect?.();
                    if (dragRect != null) {
                        self.#refreshPageAttributeFromRect(dragRect);
                        self.#updatePlacementState(dragRect);
                    }
                }
            },
            stop: function(event, ui) {
                self.#dragStop(event, ui);
            }
        });
    }

    #dragStop(event, ui, { keepCrossFocus = false } = {}) {
        this.setSlotDeleteButtonsEnabled(true);
        if (this.signSpace == null) {
            const dragRect = this.cross.getBoundingClientRect();
            this.#refreshPageAttributeFromRect(dragRect);
            this.#afterDropRefresh(ui);
            this.#updatePlacementState(this.cross.getBoundingClientRect());
        }
        this.tools?.classList.remove("d-none");
        if(this.cross?.classList.contains("es-cross-warning") && this.firstCrossAlert) {
            this.firstCrossAlert = false;
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.signatureOverlap')});
        }
        this.#refreshToolsPosition();
        this.#syncSpotSaveState();
        if(this.signImages !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            let signLaunchButton = document.querySelector("#es-id-signature-panel-submit");
            if(signLaunchButton != null) {
                signLaunchButton?.classList.add("pulse-success");
                if (!keepCrossFocus) {
                    signLaunchButton?.focus();
                }
            }
        }
        if (this.signImages === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            window.requestAnimationFrame?.(() => {
                this.synchronizePositionWithRenderedCross();
                this.refreshVisualState();
                this.#refreshToolsPosition();
            });
        }
        this.fireEvent("dragStop", [this]);
    }

    #updatePlacementState(dragRect) {
        this.inside = false;
        const pages = document.querySelectorAll(".es-pdf-page");
        const epsilon = 1;
        pages.forEach((pageElement) => {
            const pageRect = pageElement.getBoundingClientRect();
            if (
                dragRect.left >= pageRect.left - epsilon &&
                dragRect.top >= pageRect.top - epsilon &&
                dragRect.right <= pageRect.right + epsilon &&
                dragRect.bottom <= pageRect.bottom + epsilon
            ) {
                this.inside = true;
            }
        });
        if (!this.inside && this.signImages !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            console.log("La signature n'est pas entièrement dans une page !");
        }
        this.#computeBgColor();
        this.#syncSpotSaveState();
        this.fireEvent("placementStateChanged", [this]);
    }

    #refreshTextOverflowState() {
        const textRect = this.cross?.getBoundingClientRect?.();
        if (textRect == null) {
            return;
        }
        this.inside = false;
        const epsilon = 0;
        document.querySelectorAll(".es-pdf-page").forEach((pageElement) => {
            const pageRect = pageElement.getBoundingClientRect();
            if (
                textRect.left >= pageRect.left - epsilon &&
                textRect.top >= pageRect.top - epsilon &&
                textRect.right <= pageRect.right + epsilon &&
                textRect.bottom <= pageRect.bottom + epsilon
            ) {
                this.inside = true;
            }
        });
        this.#computeBgColor();
        const signActionButtons = document.querySelectorAll("#es-id-sign-action-buttons button");
        signActionButtons.forEach(element => { element?.toggleAttribute("disabled", Boolean(!this.inside)); });
        signActionButtons.forEach(element => { element?.classList.toggle("btn-success", this.inside); });
        signActionButtons.forEach(element => { element?.classList.toggle("btn-secondary", !this.inside); });
        document.querySelector("#es-id-sign-action-buttons")?.setAttribute("aria-busy", !this.inside ? "true" : "false");
    }

    #refreshToolsPosition() {
        this.#syncPrefillView();
        const tools = this.signImages === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT
            ? document.querySelector("#es-id-spot-tools_" + this.id)
            : this.tools;
        if (tools == null || this.cross == null) {
            return;
        }
        const crossRect = this.cross?.getBoundingClientRect?.();
        if (crossRect == null) {
            return;
        }
        this.#refreshPageAttributeFromRect(crossRect);
        const pageRect = document.querySelector("#es-id-page_" + this.signPageNumber)?.getBoundingClientRect?.();
        const pageTop = pageRect?.top ?? null;
        const toolsHeight = layoutSize(tools, 'height', true);
        const toolsSpacing = 8;
        const toolsOffset = `calc(100% + ${toolsSpacing}px)`;
        if (pageTop != null && crossRect.top - toolsHeight - toolsSpacing < pageTop) {
            setStyles(tools, {
                top: toolsOffset,
                bottom: "auto",
                "z-index": 1031
            });
            return;
        }
        setStyles(tools, {
            top: "auto",
            bottom: toolsOffset,
            "z-index": 1031
        });
    }

    #computeBgColor() {
        if (!this.inside) {
            setStyles(this.cross, {backgroundColor: "var(--color-rgba-255-151-151-05)"});
            return;
        }
        if(this.signSpace != null && this.ready) {
            setStyles(this.cross, {backgroundColor: "var(--color-rgba-220-250-220-08)"});
        } else {
            if(this.signImageNumber < 0) {
                setStyles(this.cross, {backgroundColor: "transparent"});
            } else {
                setStyles(this.cross, {backgroundColor: "var(--color-rgba-255-255-255-09)"});
            }
        }
    }

    #enableCrossResizable() {
        if(!this.dropped && this.cross != null && (this.cross.classList.contains("es-placement-resizable"))) {
            placementInteractions.resize(this.cross, "enable");
        }
    }

    #madeCrossResizable() {
        let self = this;
        const horizontalOnly = this.signImageNumber === -4;
        const vectorAnnotation = this.signImageNumber >= -4 && this.signImageNumber <= -1;
        if (vectorAnnotation) {
            this.cross?.classList.add("es-cross-vector-annotation");
        }
        let handles = "n, e, s, w, ne, se, sw, nw";
        if (horizontalOnly) {
            handles = "e, w";
            this.cross?.classList.add("es-cross-horizontal-resize");
        }
        placementInteractions.resize(this.cross, {
            handles,
            aspectRatio: !horizontalOnly,
            containment: "#es-id-pdf",
            start: function(event, ui) {
                if (vectorAnnotation) {
                    const minimumSize = Math.max(1, 8 * self.currentScale);
                    placementInteractions.resize(self.cross, "option", "minWidth", minimumSize);
                    if (!horizontalOnly) {
                        placementInteractions.resize(self.cross, "option", "minHeight", minimumSize);
                    }
                }
                window.__isResizingCross = true;
                // Sauvegarder la position initiale
                self.initialPosition = {
                    left: ui.position.left,
                    top: ui.position.top
                };
                // Sauvegarder la taille initiale
                self.initialSize = {
                    width: ui.size.width,
                    height: ui.size.height
                };
            },
            resize: function(event, ui) {
                if (horizontalOnly) {
                    const pageLayout = self.#getPageLayout(self.signPageNumber);
                    if (pageLayout.width > 0) {
                        const originalLeft = ui.originalPosition.left;
                        const originalRight = originalLeft + ui.originalSize.width;
                        if (ui.position.left !== originalLeft) {
                            ui.position.left = Math.max(pageLayout.left, ui.position.left);
                            ui.size.width = originalRight - ui.position.left;
                        } else {
                            const pageRight = pageLayout.left + pageLayout.width;
                            ui.size.width = Math.min(ui.size.width, Math.max(ui.originalSize.width, pageRight - originalLeft));
                        }
                    }
                    ui.size.height = ui.originalSize.height;
                    ui.position.top = ui.originalPosition.top;
                    self.signWidth = ui.size.width / self.currentScale;
                    self.originalWidth = self.signWidth / self.signScale;
                    self.#renderVectorAnnotation();
                    return;
                }
                let maxWidth = ((self.originalWidth + self.extraWidth / self.signScale) * 1.5 * self.currentScale);
                let maxHeight = ((self.originalHeight + self.extraHeight / self.signScale) * 1.5 * self.currentScale);
                let minWidth = 0;
                let minHeight = 0;
                if (!vectorAnnotation) {
                    minWidth = ((self.originalWidth + self.extraWidth / self.signScale) * .3 * self.currentScale);
                    minHeight = ((self.originalHeight + self.extraHeight / self.signScale) * .3 * self.currentScale);
                }

                // Sauvegarder les valeurs originales avant correction
                let originalWidth = ui.size.width;
                let originalHeight = ui.size.height;
                let originalTop = ui.position.top;
                let originalLeft = ui.position.left;

                // Corriger la largeur
                if (ui.size.width > maxWidth) {
                    ui.size.width = maxWidth;
                }
                if (ui.size.width < minWidth) {
                    ui.size.width = minWidth;
                }

                // Corriger la hauteur
                if (ui.size.height > maxHeight) {
                    ui.size.height = maxHeight;
                }
                if (ui.size.height < minHeight) {
                    ui.size.height = minHeight;
                }

                // Corriger la position si la taille a été limitée (pour les handles n, w, nw, ne, sw)
                // Si on a redimensionné depuis le haut ou la gauche et qu'on a atteint une limite
                if (originalWidth !== ui.size.width) {
                    // La largeur a été corrigée
                    let widthDelta = originalWidth - ui.size.width;
                    // Réajuster left si on redimensionne depuis la gauche
                    if (originalLeft !== ui.originalPosition.left) {
                        ui.position.left = originalLeft + widthDelta;
                    }
                }

                if (originalHeight !== ui.size.height) {
                    // La hauteur a été corrigée
                    let heightDelta = originalHeight - ui.size.height;
                    // Réajuster top si on redimensionne depuis le haut
                    if (originalTop !== ui.originalPosition.top) {
                        ui.position.top = originalTop + heightDelta;
                    }
                }

                if(self.textareaPart != null) {
                    self.signScale = self.#getNewScale(ui);
                    self.#resizeText();
                    self.signWidth = parseInt(getComputedStyle(self.textareaPart).getPropertyValue("width")) / self.currentScale;
                    self.extraWidth = self.extraWidth / self.signScale;
                    setStyles(self.canvas, {width: self.signWidth * self.currentScale * self.signScale});
                    setStyles(self.canvas, {height: self.signHeight * self.currentScale * self.signScale});
                } else {
                    self.resize(ui);
                }
                if (self.signImages === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
                    self.#updateSpotFontSize(ui.size.height);
                    const dragRect = self.cross?.getBoundingClientRect?.();
                    if (dragRect != null) {
                        self.#refreshPageAttributeFromRect(dragRect);
                        self.#updatePlacementState(dragRect);
                    }
                }
            },
            stop: function(event, ui) {
                if (!horizontalOnly) {
                    self.signScale = self.#getNewScale(ui);
                }
                if(self.signImageNumber >= 0) {
                    self.#saveLocalPreference("zoom", self.signScale);
                }
                self.#afterDropRefresh(ui);
                const dragRect = this.getBoundingClientRect();
                self.#updatePlacementState(dragRect);
                self.#refreshToolsPosition();
                window.__isResizingCross = false;
                self.#refreshAllPagesSigns();
            }
        });
    }

    #afterDropRefresh(ui) {
        this.signPageNumber = parseInt(this.cross?.getAttribute("page"), 10) || this.signPageNumber;
        const pageLayout = this.#getPageLayout(this.signPageNumber);
        const scaleFactor = this.currentScale * this.getBrowserZoom();
        const currentLeft = parseFloat(getComputedStyle(this.cross).getPropertyValue("left"));
        const currentTop = parseFloat(getComputedStyle(this.cross).getPropertyValue("top"));
        let absoluteLeft = ui.position.left;
        let absoluteTop = ui.position.top;
        if (Number.isFinite(currentLeft)) {
            absoluteLeft = currentLeft;
        }
        if (Number.isFinite(currentTop)) {
            absoluteTop = currentTop;
        }
        const renderedWidth = layoutSize(this.cross, 'width', true) || Math.round(this.signWidth * scaleFactor);
        const renderedHeight = layoutSize(this.cross, 'height', true) || Math.round(this.signHeight * scaleFactor);
        const snapMargin = Math.round(10 / this.getBrowserZoom());
        const pageMaxX = Math.floor((pageLayout.width - renderedWidth) / scaleFactor);
        const pageMaxY = Math.floor((pageLayout.height - renderedHeight) / scaleFactor);
        let snappedX = Math.round((absoluteLeft - pageLayout.left) / scaleFactor);
        let snappedY = Math.round((absoluteTop - pageLayout.top) / scaleFactor);
        if (snappedX <= snapMargin) {
            snappedX = 0;
        } else if (pageMaxX - snappedX <= snapMargin) {
            snappedX = pageMaxX;
        }
        if (snappedY <= snapMargin) {
            snappedY = 0;
        } else if (pageMaxY - snappedY <= snapMargin) {
            snappedY = pageMaxY;
        }
        this.xPos = Math.max(0, Math.min(snappedX, pageMaxX));
        this.yPos = Math.max(0, Math.min(snappedY, pageMaxY));
        setStyles(this.cross, {
            left: pageLayout.left + this.xPos * scaleFactor,
            top: pageLayout.top + this.yPos * scaleFactor
        });
        if (this.textareaPart != null) {
            this.#resizeText();
        }
        this.#refreshAllPagesSigns();
    }

    synchronizePositionWithRenderedCross() {
        if (this.cross == null || this.signSpace != null) {
            return false;
        }
        const renderedRect = this.cross?.getBoundingClientRect?.();
        if (renderedRect == null) {
            return false;
        }
        const left = parseFloat(getComputedStyle(this.cross).getPropertyValue("left"));
        const top = parseFloat(getComputedStyle(this.cross).getPropertyValue("top"));
        this.#refreshPageAttributeFromRect(renderedRect);
        this.#afterDropRefresh({
            position: {
                left: Number.isFinite(left) ? left : 0,
                top: Number.isFinite(top) ? top : 0
            }
        });
        return true;
    }
    #refreshAllPagesSigns() {
        if (this.allPages) {
            this.#toggleAllPages();
            this.#toggleAllPages();
        }
    }

    #resetSignSpace(signSpace = this.signSpace) {
        if (signSpace == null) {
            return;
        }
        delete signSpace.dataset.locked;
        signSpace?.classList.remove("sign-space-disabled", "es-sign-field-dropped");
        signSpace?.classList.add("es-sign-field");
        setStyles(signSpace, {pointerEvents: "auto"});
        if (signSpace?.classList.contains("es-placement-droppable")) {
            try {
                placementInteractions.drop(signSpace, "enable");
            } catch (error) {
            }
        }
        signSpace.querySelectorAll(":scope > .es-sign-content").forEach(element => element.remove());
        signSpace.querySelectorAll(":scope > .es-slot-delete-btn").forEach(element => element.style.display = "");
        signSpace.append(cloneTemplate('es-id-sign-space-own-template'));
    }

    setSlotDeleteButtonsEnabled(enabled) {
        document.querySelectorAll(".es-slot-delete-btn").forEach(element => { setStyles(element, {pointerEvents: enabled ? "auto" : "none"}); });
    }

    detachFromCurrentSignSpace() {
        if (this.signSpace == null) {
            return null;
        }
        const currentSignSpace = this.signSpace;
        const slotIndex = parseInt(currentSignSpace?.getAttribute("id")?.match(/^es-id-sign-space_(\d+)$/)?.[1], 10);
        this.ready = false;
        this.dropped = false;
        this.#resetSignSpace(currentSignSpace);
        this.signSpace = null;
        this.refreshVisualState();
        this.fireEvent("detachFromSlot", [Number.isFinite(slotIndex) ? slotIndex : null]);
        return Number.isFinite(slotIndex) ? slotIndex : null;
    }

    #deleteSign() {
        this.destroy();
        MobileSignatureFlow.clearActiveFlow(this.mobileSignatureFlow);
        this.setSlotDeleteButtonsEnabled(true);
        this.#deleteAllPagesSigns();
        this.cross?.setAttribute("remove", "true");
        this.cross.remove();
        const signSpaceId = this.signSpace?.getAttribute("id")?.match(/^es-id-sign-space_(\d+)$/)?.[1] ?? null;
        this.fireEvent("delete", [signSpaceId]);
        document.querySelector('#insert-btn')?.removeAttribute('disabled');
        if (this.signSpace != null) {
            this.ready = false;
            this.#resetSignSpace();
            this.signSpace = null;
        }
    }

    deletePlacement() {
        this.#deleteSign();
    }

    destroy() {
        if (this.abortController.signal.aborted) return;
        this.abortController.abort();
        this.#deactivateKeyboardPlacement();
        this.userSignaturePad?.destroy();
        this.resetMobileSignatureFlow({clearToken: true, force: true});
        if (this.cross != null) {
            placementInteractions.drag(this.cross, 'destroy');
            placementInteractions.resize(this.cross, 'destroy');
        }
    }

    #getTools() {
        let self = this;
        let tools = document.querySelector("#es-id-cross-tools_x")?.cloneNode(true);
        tools?.setAttribute("id", tools?.getAttribute("id").replace(/_x$/, "_" + self.id));
        tools.querySelectorAll("[id]").forEach(element => {
            if (element.id === "es-id-text-extra_x") element.remove();
            else element.id = element.id.replace(/_x$/, "_" + self.id);
        });
        return tools;
    }

    #wantUnlock() {
        this.fireEvent("unlock", ["ok"]);
        this.#unlock();
    }

    #handleKeydown(e) {
        const activeElement = document.activeElement;
        const activeTagName = activeElement?.tagName ?? "";

        if (!this.#isKeyboardPlacementActive()) {
            return true;
        }

        if (!this.cross.contains(activeElement) && !this.tools.contains(activeElement)) {
            return true;
        }

        if (e.key === "Escape" && !activeElement?.closest(".modal.show")) {
            e.preventDefault();
            e.stopPropagation();
            this.lock();
            focusSignatureSubmit();
            return false;
        }

        if (e.key === "Tab" && !e.shiftKey && activeElement === this.cross) {
            const firstTool = Array.from(this.tools.querySelectorAll("button:enabled")).find(button => button.getClientRects().length > 0);
            if (firstTool != null) {
                e.preventDefault();
                firstTool.focus();
                return false;
            }
        }

        if (
            activeTagName === "INPUT"
            || activeTagName === "TEXTAREA"
            || activeTagName === "SELECT"
            || activeElement?.isContentEditable === true
        ) {
            return true;
        }

        if (this.handleClipboardKeydown(e)) {
            return false;
        }

        if (activeElement !== this.cross) {
            return true;
        }

        if (
            (e.key === "Delete" || e.keyCode === 46) &&
            activeTagName !== "INPUT" &&
            activeTagName !== "TEXTAREA"
        ) {
            this.#deleteSign();
        }
        if (!["ArrowLeft", "ArrowUp", "ArrowRight", "ArrowDown"].includes(e.key)) {
            return true;
        }
        if(this.#isKeyboardPlacementActive()) {
            let position,
                draggable = this.cross,
                container = document.querySelector('#es-id-pdf');

            const distance = e.ctrlKey ? 50 : 2;

            position = layoutPosition(draggable);

            switch (e.keyCode) {
                case 37:
                    position.left -= distance;
                    break; // Left
                case 38:
                    position.top -= distance;
                    break; // Up
                case 39:
                    position.left += distance;
                    break; // Right
                case 40:
                    position.top += distance;
                    break; // Down
                default:
                    return true; // Exit and bubble
            }
            if (
                position.left >= 0 &&
                position.top >= 0 &&
                position.left + layoutSize(draggable, 'width', false) <= layoutSize(container, 'width', false) &&
                position.top + layoutSize(draggable, 'height', false) <= layoutSize(container, 'height', false)
            ) {
                if (this.textareaPart != null) {
                    this.#constrainTextPosition({position});
                }
                setStyles(draggable, position);

                const rect = draggable.getBoundingClientRect();
                const margin = 100;
                const scrollStep = distance;
                const workspace = this.#getScrollContainer();
                const viewportBottom = workspace ? workspace.getBoundingClientRect().bottom : window.innerHeight;
                const viewportTop = workspace ? workspace.getBoundingClientRect().top : 0;
                if (rect.bottom > viewportBottom - margin) {
                    this.#scrollBy(scrollStep);
                }
                if (rect.top < viewportTop + margin) {
                    this.#scrollBy(-scrollStep);
                }
                const ui = {
                    position: position,
                    helper: draggable
                };
                this.#dragStop(
                    e,
                    ui,
                    { keepCrossFocus: true }
                );
                e.preventDefault();
            }
        }
    }

    handleClipboardKeydown(e) {
        const activeElement = document.activeElement;
        const key = e.key?.toLowerCase();
        if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey || e.repeat
                || key !== "c"
                || activeElement?.closest("input, textarea, select, [contenteditable], .modal")
                || (!this.cross?.contains(activeElement) && !this.tools?.contains(activeElement))
                || window.getSelection()?.toString()) {
            return false;
        }
        const request = {handled: false};
        this.fireEvent("clipboard", [request]);
        if (request.handled) {
            e.preventDefault();
        }
        return request.handled;
    }

    #unlock() {
        this.locked = false;
        this.cross?.classList.remove("es-resize-locked");
        this.#refreshToolsPosition();
        this.tools?.classList.remove("d-none");
        if(this.textareaExtra != null) {
            this.textareaExtra?.classList.remove("es-sign-textarea-lock");
        }
        this.#activateKeyboardPlacement();
        this.#computeBgColor();
    }

    #resolveSpecialSignImageRequestNumber(imageNum) {
        return SignatureImageResolver.resolveRequestedSignImageNumber(imageNum, this.#getSpecialSignImageIndexes());
    }

    #getSpecialSignImageIndexes() {
        return {
            generatedSignImageNumber: this.generatedSignImageNumber,
            parapheSignImageNumber: this.parapheSignImageNumber
        };
    }

    #getSelectableSignImageNumbers() {
        return SignatureImageResolver.getSelectableSignImageNumbers(this.signImages, this.#getSpecialSignImageIndexes());
    }

    #cycleSignImage(direction) {
        const selectableNumbers = this.#getSelectableSignImageNumbers();
        if (selectableNumbers.length === 0) {
            return;
        }

        const currentSignImageNumber = this.#resolveSpecialSignImageRequestNumber(this.signImageNumber);
        let currentIndex = selectableNumbers.indexOf(currentSignImageNumber);
        if (currentIndex === -1) {
            currentIndex = 0;
        } else {
            currentIndex = (currentIndex + direction + selectableNumbers.length) % selectableNumbers.length;
        }
        this.changeSignImage(selectableNumbers[currentIndex]);
    }

    #nextSignImage() {
        this.#cycleSignImage(1);
    }

    #prevSignImage() {
        this.#cycleSignImage(-1);
    }

    initParaph(restore = false) {
        this.ready = false;
        this.isSign = false;
        if(restore) {
            this.#toggleMinimalTools();
            this.#deleteAllPagesSigns();
            this.syncExtraLayoutFromState();
            this.applyCurrentSignRequestParams();
            this.#refreshAllPagesSigns();
            return;
        }
        this.addWatermark = true;
        this.#toggleWatermark();
        this.addExtra = true;
        this.#toggleExtra();
        this.#toggleMinimalTools();
        this.#deleteAllPagesSigns();
        const placeBottomRight = () => {
            clearTimeout(this.paraphAutoPlacementTimeout);
            this.paraphAutoPlacementTimeout = setTimeout(() => {
                this.removeEventListener("sizeChanged", placeBottomRight);
                this.positionBottomRightFirstPage();
                if (!this.allPages) {
                    this.#toggleAllPages();
                } else {
                    this.#refreshAllPagesSigns();
                }
            }, 100);
        };
        this.addEventListener("sizeChanged", placeBottomRight);
        this.positionBottomRightFirstPage();
        if (!this.allPages) {
            this.#toggleAllPages();
        }
        placeBottomRight();
    }

    positionBottomRightFirstPage() {
        this.positionBottomRight(1);
    }

    positionBottomRight(targetPageNumber) {
        const pageLayout = this.#getPageLayout(targetPageNumber);
        const scaleFactor = this.currentScale * this.getBrowserZoom();
        const pageWidth = Math.round((pageLayout.width || 0) / scaleFactor);
        const pageHeight = Math.round((pageLayout.height || 0) / scaleFactor);
        this.signPageNumber = targetPageNumber;
        this.cross?.setAttribute("page", targetPageNumber);
        this.xPos = Math.max(0, pageWidth - this.signWidth - 1);
        this.yPos = Math.max(0, pageHeight - this.signHeight - 1);
        this.applyCurrentSignRequestParams();
        const dragRect = this.cross?.getBoundingClientRect?.();
        if (dragRect != null) {
            this.#updatePlacementState(dragRect);
        }
        this.#refreshAllPagesSigns();
    }

    changeSignSize(result) {
        if(result != null) {
            this.originalWidth = Math.round((result.w));
            this.originalHeight = Math.round((result.h));
            if(this.isSign) {
                this.originalWidth = Math.round((200));
                this.originalHeight = Math.round((100));
            }
            this.signWidth = Math.round(this.originalWidth * this.signScale) + this.extraWidth;
            this.signHeight = Math.round(this.originalHeight * this.signScale) + this.extraHeight;
            setStyles(this.cross, {width: this.signWidth * this.currentScale});
            setStyles(this.cross, {height: this.signHeight * this.currentScale});
            setStyles(this.canvas, {width: (this.signWidth - this.extraWidth - this.padMargin) * this.currentScale});
            setStyles(this.canvas, {height: (this.signHeight - this.extraHeight - this.padMargin) * this.currentScale});
            if(this.addImage) {
                setStyles(this.cross, {backgroundSize: (this.signWidth - this.extraWidth) * this.currentScale + 'px'});
            }
            this.#updateSize();
        } else {
            this.signWidth = Math.round(parseInt(getComputedStyle(this.cross).getPropertyValue("width"))/ (this.currentScale));
            this.signHeight = Math.round(parseInt(getComputedStyle(this.cross).getPropertyValue("height"))/ (this.currentScale));
        }
        this.fireEvent("sizeChanged", ['ok']);
    }

    #displayMoreTools() {
        const extraTools = document.querySelector("#es-id-extra-tools_" + this.id);
        if (extraTools != null) {
            extraTools.style.removeProperty("left");
            extraTools.style.removeProperty("right");
            extraTools.classList.toggle("d-none");
            if (!extraTools.classList.contains("d-none") && window.matchMedia("(min-width: 768px)").matches) {
                const boundary = document.getElementById("es-id-workspace-pdf") ?? document.getElementById("es-id-pdf");
                if (boundary != null) {
                    const menuRect = extraTools.getBoundingClientRect();
                    const boundaryRect = boundary.getBoundingClientRect();
                    if (menuRect.right > Math.min(boundaryRect.right, window.innerWidth)) {
                        setStyles(extraTools, {left: "auto", right: "calc(100% + 5px)"});
                    }
                }
            }
            document.getElementById("es-id-display-more-tools_" + this.id)?.setAttribute("aria-expanded", String(!extraTools.classList.contains("d-none")));
        }
    }

    #deleteAllPagesSigns() {
        document.querySelector("#es-id-all-pages_" + this.id)?.classList.remove("btn-outline-dark");
        this.allPages = false;
        document.querySelectorAll(".cross-ghost_" + this.id).forEach(element => element.remove());
    }

    #toggleAllPages() {
        if(this.allPages) {
            this.#deleteAllPagesSigns();
        } else {
            document.querySelector("#es-id-all-pages_" + this.id)?.classList.add("btn-outline-dark");
            this.allPages = true;
            document.querySelectorAll(".cross-ghost_" + this.id).forEach(element => element.remove());
            const signStyle = getComputedStyle(this.cross);
            const signTopOnPage = parseFloat(signStyle.getPropertyValue('top')) - this.#getPageRelativeTop(this.signPageNumber);
            const signLeftOnPage = parseFloat(signStyle.getPropertyValue('left')) - this.#getPageRelativeLeft(this.signPageNumber);
            // Read all positions before inserting clones to avoid repeated layout recalculations.
            const pages = Array.from(document.querySelectorAll("[id^='es-id-page_'].es-pdf-page"))
                .filter(page => parseInt(page.id.split('_')[1], 10) !== parseInt(this.signPageNumber, 10))
                .map(page => {
                    const position = layoutPosition(page);
                    return {page, top: Math.round(position?.top ?? 0), left: Math.round(position?.left ?? 0)};
                });
            // Strip interactive controls once, rather than cloning them for every PDF page.
            const template = this.cross.cloneNode(true);
            template.classList.add('cross-ghost_' + this.id);
            template.setAttribute('data-es-repeat-signature', String(this.id));
            template.removeAttribute('id');
            template.querySelectorAll('[id]').forEach(element => element.removeAttribute('id'));
            template.querySelectorAll('.es-cross-tools, .es-placement-transformer').forEach(element => element.remove());
            template.querySelectorAll("textarea").forEach(element => element.disabled = true);
            setStyles(template, {
                'opacity': '0.8',
                'background-repeat': 'no-repeat',
                'pointer-events': 'none',
                'position': 'absolute',
                'border': '1px dashed var(--color-rgba-0-0-0-02)',
                'filter': 'grayscale(100%)'
            });
            pages.forEach(({page, top, left}) => {
                const ghostClone = template.cloneNode(true);
                setStyles(ghostClone, {
                    'top': (signTopOnPage + top) + 'px',
                    'left': (signLeftOnPage + left) + 'px'
                });
                page.append(ghostClone);
            });
        }
    }

    #toggleWatermark(e) {
        if(e != null) {
            e.stopPropagation();
        }
        if(this.addWatermark) {
            document.querySelector("#es-id-watermark_" + this.id)?.classList.remove("btn-outline-dark");
            this.cross?.classList.remove("es-watermark-width");
            this.cross?.classList.remove("es-watermark-height");
            this.addWatermark = false;
        } else {
            document.querySelector("#es-id-watermark_" + this.id)?.classList.add("btn-outline-dark");
            if(this.extraOnTop) {
                this.cross?.classList.add("es-watermark-width");
            } else {
                this.cross?.classList.add("es-watermark-height");
            }
            this.addWatermark = true;
        }
        if(!this.firstLaunch && !this.isShare) {
            this.#saveLocalPreference('addWatermark', this.addWatermark);
        }
        this.#refreshAllPagesSigns();
    }

    #toggleImage() {
        console.log("toggle sign image");
        if(this.addImage) {
            if(this.addExtra) {
                if(!this.light) {
                    if(this.extraOnTop) {
                        this.restoreExtraOnTop = true;
                        this.#toggleExtraOnTop();
                    }
                }
                setStyles(this.canvas, {display: 'none'});
                this.divExtra?.classList.remove("es-div-extra-right");
                this.divExtra?.classList.add("es-div-extra-top");
                this.signImageNumber = 0;
                this.extraWidth = 0;
                this.signWidth = this.signWidth / 2;
                setStyles(this.cross, {backgroundSize: '0px'});
                document.querySelector("#es-id-sign-image_" + this.id)?.classList.add("btn-outline-dark");
                document.querySelector("#es-id-sign-extra_" + this.id)?.toggleAttribute("disabled", true);
                document.querySelector("#es-id-sign-prev-image_" + this.id)?.toggleAttribute("disabled", true);
                document.querySelector("#es-id-sign-next-image_" + this.id)?.toggleAttribute("disabled", true);
                if(!this.isShare) {
                    this.#saveLocalPreference('addImage', false);
                }
                this.addImage = !this.addImage;
                this.#syncExtraLayoutButtons();
                this.#refreshExtraDiv()
                this.#updateSize();
            }
        } else {
            console.log(this.canvas);
            if(getComputedStyle(this.canvas).getPropertyValue("touch-action") === "none") {
                setStyles(this.canvas, {display: ''});
            }
            if(!this.extraOnTop) {
                this.divExtra?.classList.remove("es-div-extra-top");
                this.divExtra?.classList.add("es-div-extra-right");
            }
            this.signImageNumber = 0;
            this.extraWidth = this.signWidth;
            this.signWidth = this.signWidth * 2;
            setStyles(this.cross, {backgroundSize: (this.signWidth - this.extraWidth) * this.currentScale + 'px'});
            document.querySelector("#es-id-sign-image_" + this.id)?.classList.remove("btn-outline-dark");
            document.querySelector("#es-id-sign-extra_" + this.id)?.toggleAttribute("disabled", false);
            document.querySelector("#es-id-sign-prev-image_" + this.id)?.toggleAttribute("disabled", false);
            document.querySelector("#es-id-sign-next-image_" + this.id)?.toggleAttribute("disabled", false);
            if(this.restoreExtraOnTop) {
                this.restoreExtraOnTop = false;
                this.#toggleExtraOnTop();
            }
            this.#syncExtraLayoutButtons();
            if(!this.isShare) {
                this.#saveLocalPreference('addExtra', true);
                this.#saveLocalPreference('addImage', true);
            }
            this.addImage = !this.addImage;
            this.#refreshExtraDiv()
            this.#updateSize();
        }
        this.#refreshAllPagesSigns();
    }

    #toggleExtra() {
        this.addExtra = !this.addExtra;
        const signImageButton = document.querySelector("#es-id-sign-image_" + this.id);
        if(this.addExtra) {
            document.querySelector("#es-id-sign-extra_" + this.id)?.classList.add("btn-outline-dark");
            signImageButton?.toggleAttribute("disabled", false);
            if(!this.addImage) {
                signImageButton?.classList.add("btn-outline-dark");
            }
            if(this.divExtra == null) {
                this.typeSign = "Signature";
                if (this.isVisa) this.typeSign = "Visa";
                const extra = cloneTemplate('es-id-sign-extra-template').firstElementChild;
                extra.id = 'es-id-div-extra_' + this.id;
                this.cross.prepend(extra);
                this.divExtra = extra;
                ['type', 'name', 'date'].forEach(type => {
                    const line = cloneTemplate('es-id-sign-extra-line-template').firstElementChild;
                    line.id = 'es-id-extra-' + type + '-div_' + this.id;
                    this.divExtra.append(line);
                });
                this.divExtra.querySelector('#es-id-extra-type-div_' + this.id + ' [data-sign-line-text]').textContent = this.typeSign;
                this.divExtra.querySelector('#es-id-extra-name-div_' + this.id + ' [data-sign-line-text]').textContent = this.userName;
                this.#refreshDate();
                const refreshDateInterval = setInterval(() => this.#refreshDate(), 1000);
                this.abortController.signal.addEventListener('abort', () => clearInterval(refreshDateInterval), {once: true});
                this.#addTextArea();
                if (!this.isVisa) {
                    this.changeSignImage(this.signImageNumber ?? 0);
                }
            } else {
                this.divExtra?.classList.remove("d-none");
            }
            this.#refreshExtraDiv();
            if (this.light || (!this.isSign && !this.isVisa)) {
                this.extraHeight = Math.round(parseInt(getComputedStyle(this.divExtra).getPropertyValue("height")) / (this.currentScale * this.getBrowserZoom()));
                this.signHeight += this.extraHeight;
            }
        } else {
            if(!this.extraOnTop) {
                this.#toggleExtraOnTop();
            }
            signImageButton?.toggleAttribute("disabled", true);
            signImageButton?.classList.remove("btn-outline-dark");
            document.querySelector("#es-id-sign-extra_" + this.id)?.classList.remove("btn-outline-dark");
            if(this.divExtra != null) {
                this.divExtra?.classList.add("d-none");
            }
            this.signHeight -= this.extraHeight;
            this.extraHeight = 0;
        }
        this.#syncExtraLayoutButtons();
        this.#updateSize();
        if(!this.firstLaunch && !this.isShare) {
            this.#saveLocalPreference('addExtra', this.addExtra);
        }
        this.#refreshAllPagesSigns();
    }

    #toggleExtraOnTop() {
        this.#setExtraLayout(!this.extraOnTop);
    }

    #refreshExtraLayoutButtons() {
        const extraOnTopButton = document.querySelector("#es-id-sign-extra-on-top_" + this.id);
        const extraRightButton = document.querySelector("#es-id-sign-extra-right_" + this.id);

        if(this.extraOnTop) {
            extraOnTopButton?.classList.add("btn-outline-dark");
            extraRightButton?.classList.remove("btn-outline-dark");
        } else {
            extraOnTopButton?.classList.remove("btn-outline-dark");
            extraRightButton?.classList.add("btn-outline-dark");
        }
    }

    #hasActiveExtraContent() {
        return this.extraType || this.extraName || this.extraDate || this.isExtraText;
    }

    #syncExtraLayoutButtons() {
        const extraOnTopButton = document.querySelector("#es-id-sign-extra-on-top_" + this.id);
        const extraRightButton = document.querySelector("#es-id-sign-extra-right_" + this.id);
        const hasActiveExtraContent = this.#hasActiveExtraContent();

        if(!hasActiveExtraContent) {
            if(this.divExtra != null && !this.extraOnTop) {
                this.#setExtraLayout(true);
                return;
            }
            this.extraOnTop = true;
            if(this.divExtra != null) {
                this.divExtra?.classList.add("es-div-extra-top");
                this.divExtra?.classList.remove("es-div-extra-right");
            }
        }

        this.#refreshExtraLayoutButtons();

        const shouldDisable = !this.addExtra || !hasActiveExtraContent;
        extraOnTopButton?.toggleAttribute("disabled", Boolean(shouldDisable));
        extraRightButton?.toggleAttribute("disabled", Boolean(shouldDisable));
    }

    #setExtraLayout(extraOnTop) {
        if (this.divExtra != null && !this.light && (this.isSign || this.isVisa)) {
            this.extraOnTop = extraOnTop;
            this.divExtra.classList.toggle("es-div-extra-top", extraOnTop);
            this.divExtra.classList.toggle("es-div-extra-right", !extraOnTop);
            if (this.addWatermark) {
                this.cross.classList.toggle("es-watermark-width", extraOnTop);
                this.cross.classList.toggle("es-watermark-height", !extraOnTop);
            }
            this.#refreshExtraLayoutButtons();
            this.#updateSize();
            this.#refreshExtraDiv();
            this.#updateSize();
            if (!this.firstLaunch && !this.isShare) {
                this.#saveLocalPreference('extraOnTop', extraOnTop);
            }
            this.#refreshAllPagesSigns();
            return;
        }
        if(this.divExtra != null) {
            if(this.extraOnTop === extraOnTop) {
                this.#refreshExtraLayoutButtons();
                return;
            }
            if(extraOnTop) {
                if(this.addWatermark) {
                    this.cross?.classList.remove("es-watermark-height")
                    this.cross?.classList.add("es-watermark-width")
                }
                this.divExtra?.classList.add("d-none");
                this.signWidth -= this.extraWidth;
                this.extraWidth = 0;
                this.divExtra?.classList.remove("d-none");
                this.extraOnTop = true;
                this.#refreshExtraDiv();
                this.extraHeight = Math.round(parseInt(getComputedStyle(this.divExtra).getPropertyValue("height"))/ (this.currentScale * this.getBrowserZoom()));
                this.signHeight = this.originalHeight * this.signScale + this.extraHeight
                if(this.light == null || !this.light) {
                    setStyles(this.canvas, {width: (this.signWidth - this.extraWidth - this.padMargin) * this.currentScale + "px"});
                    setStyles(this.canvas, {height: (this.signHeight - this.extraHeight - this.padMargin) * this.currentScale + "px"});
                    setStyles(this.cross, {width: this.signWidth * this.currentScale + "px"});
                    setStyles(this.cross, {height: this.signHeight * this.currentScale + "px"});
                } else {
                    setStyles(this.cross, {width: this.originalWidth * this.currentScale + "px"});
                    setStyles(this.cross, {height: (this.originalHeight + this.extraHeight) * this.currentScale + "px"});
                    setStyles(this.canvas, {height: this.originalHeight + "px"})
                }
                this.divExtra?.classList.add("es-div-extra-top");
                this.divExtra?.classList.remove("es-div-extra-right");
                if(this.isLight) {
                    setStyles(this.canvas, {top: ""});
                    setStyles(this.cross, {backgroundPosition: "center bottom"});
                    this.signScale=2;
                    setStyles(this.cross, {width: 400 + "px"});
                    setStyles(this.cross, {height: this.signHeight + "px"});
                }
            } else {
                if(this.addWatermark) {
                    this.cross?.classList.add("es-watermark-height")
                    this.cross?.classList.remove("es-watermark-width")
                }
                this.divExtra?.classList.add("d-none");
                this.signHeight -= this.extraHeight;
                this.extraHeight = 0;
                // this.#updateSize();
                this.divExtra?.classList.remove("d-none");
                this.extraOnTop = false;
                this.#refreshExtraDiv();
                this.signWidth = parseInt(getComputedStyle(this.cross).getPropertyValue("width")) / (this.currentScale * this.getBrowserZoom()) * 2;
                this.extraWidth = this.signWidth / 2;
                if(this.light == null || !this.light) {
                    setStyles(this.cross, {width: this.signWidth * this.currentScale + "px"});
                    setStyles(this.cross, {height: this.signHeight * this.currentScale + "px"});
                    setStyles(this.canvas, {width: (this.signWidth - this.extraWidth - this.padMargin) * this.currentScale + "px"});
                    setStyles(this.canvas, {height: (this.signHeight - this.extraHeight - this.padMargin) * this.currentScale + "px"});
                } else {
                    setStyles(this.cross, {width: 400 * this.currentScale + "px"});
                    setStyles(this.cross, {height: 100 * this.currentScale + "px"});
                    setStyles(this.cross, {backgroundPosition: "center"});
                }
                this.divExtra?.classList.add("es-div-extra-right");
                this.divExtra?.classList.remove("es-div-extra-top");
                if(this.isLight) {
                    this.signHeight = parseInt(getComputedStyle(this.cross).getPropertyValue("height"));
                    setStyles(this.canvas, {top: ""});
                    setStyles(this.cross, {backgroundPosition: "center left"});
                    setStyles(this.cross, {width: 800 + "px"});
                    setStyles(this.cross, {height: 200 + "px"});
                    setStyles(this.canvas, {backgroundSize: 200 + "px"});
                    setStyles(this.canvas, {top: 0});
                    this.signScale=2;
                }
            }
            this.#refreshExtraLayoutButtons();
            if(!this.firstLaunch && !this.isShare) {
                this.#saveLocalPreference('extraOnTop', this.extraOnTop);
            }
        }
        this.#syncExtraLayoutButtons();
        if(!this.isLight) {
            this.#refreshAllPagesSigns();
        }
    }

    #refreshDate() {
        const previousHeight = this.divExtra?.offsetHeight ?? 0;
        const dateLine = document.getElementById('es-id-extra-date-div_' + this.id);
        if (dateLine) dateLine.querySelector('[data-sign-line-text]').textContent = dateLine.dataset.datePrefix + ' ' + moment().format('DD/MM/YYYY HH:mm:ss Z');
        if(this.divExtra != null && this.addExtra && this.extraDate) {
            const nextHeight = this.divExtra?.offsetHeight ?? 0;
            if(previousHeight !== nextHeight) {
                this.#updateSize();
                this.#refreshAllPagesSigns();
            }
        }
    }

    #toggleType() {
        if(!this.extraName && !this.extraDate && !this.isExtraText && !this.addImage){
           return;
        }
        if(this.extraType) {
            if(!this.extraName && !this.extraDate && !this.isExtraText && this.signImages) {
                this.addExtra = true;
                this.#toggleExtra();
            }
            setStyles(document.querySelector("#es-id-extra-type-div_" + this.id), {display: 'none'});
            document.querySelector("#es-id-extra-type_" + this.id)?.classList.remove("btn-outline-dark");
        } else {
            if(this.addExtra === false) {
                this.#toggleExtra();
            }
            setStyles(document.querySelector("#es-id-extra-type-div_" + this.id), {display: ''});
            document.querySelector("#es-id-extra-type_" + this.id)?.classList.add("btn-outline-dark");
        }
        this.extraType = !this.extraType;
        this.#syncExtraLayoutButtons();
        this.#updateSize();
        this.#refreshExtraDiv();
        if(!this.firstLaunch && !this.isShare) {
            this.#saveLocalPreference('extraType', this.extraType);
        }
        this.#refreshAllPagesSigns();
    }

    #toggleName() {
        if(!this.extraType && !this.extraDate && !this.isExtraText && !this.addImage){
            return;
        }
        if(this.extraName) {
            if(this.extraName && !this.extraDate && !this.isExtraText && !this.extraType) {
                this.addExtra = true;
                this.#toggleExtra();
            }
            setStyles(document.querySelector("#es-id-extra-name-div_" + this.id), {display: 'none'});
            document.querySelector("#es-id-extra-name_" + this.id)?.classList.remove("btn-outline-dark");
        } else {
            if(this.addExtra === false) {
                this.#toggleExtra();
            }
            setStyles(document.querySelector("#es-id-extra-name-div_" + this.id), {display: ''});
            document.querySelector("#es-id-extra-name_" + this.id)?.classList.add("btn-outline-dark");
        }
        this.extraName = !this.extraName;
        this.#syncExtraLayoutButtons();
        this.#updateSize();
        this.#refreshExtraDiv();
        if(!this.firstLaunch && !this.isShare) {
            this.#saveLocalPreference('extraName', this.extraName);
        }
        this.#refreshAllPagesSigns();
    }

    #toggleDate() {
        if(!this.extraName && !this.extraType && !this.isExtraText && !this.addImage){
            return;
        }
        if(this.extraDate) {
            if(!this.extraName && this.extraDate && !this.isExtraText && !this.extraType) {
                this.addExtra = true;
                this.#toggleExtra();
            }
            setStyles(document.querySelector("#es-id-extra-date-div_" + this.id), {display: 'none'});
            document.querySelector("#es-id-extra-date_" + this.id)?.classList.remove("btn-outline-dark");
        } else {
            if(this.addExtra === false) {
                this.#toggleExtra();
            }
            setStyles(document.querySelector("#es-id-extra-date-div_" + this.id), {display: ''});
            document.querySelector("#es-id-extra-date_" + this.id)?.classList.add("btn-outline-dark");
        }
        this.extraDate = !this.extraDate;
        this.#syncExtraLayoutButtons();
        this.#updateSize();
        this.#refreshExtraDiv();
        if(!this.firstLaunch && !this.isShare) {
            this.#saveLocalPreference('extraDate', this.extraDate);
        }
        this.#refreshAllPagesSigns();
    }

    #toggleText() {
        if(!this.extraName && !this.extraDate && !this.extraType && !this.addImage){
            return;
        }
        this.#refreshAllPagesSigns();
        if (this.textareaExtra == null) {
            this.isExtraText = false;
        }
        if(this.isExtraText) {
            if(!this.extraName && !this.extraDate && this.isExtraText && !this.extraType) {
                this.addExtra = true;
                this.#toggleExtra();
            }
            document.querySelector("#es-id-extra-text_" + this.id)?.classList.remove("btn-outline-dark");
            setStyles(this.textareaExtra, {display: 'none'});
            this.savedText = this.textareaExtra?.value;
            if (this.textareaExtra != null) this.textareaExtra.value = "";
            this.extraText = "";
        } else {
            if(this.addExtra === false) {
                this.#toggleExtra();
            }
            setStyles(this.textareaExtra, {display: ''});
            document.querySelector("#es-id-extra-text_" + this.id)?.classList.add("btn-outline-dark");
            this.extraText = this.savedText;
            if (this.textareaExtra != null) this.textareaExtra.value = this.savedText;
        }
        this.isExtraText = !this.isExtraText;
        this.#syncExtraLayoutButtons();
        this.#updateSize();
        this.#refreshExtraDiv();
        if(!this.firstLaunch && !this.isShare) {
            this.#saveLocalPreference('extraText', this.isExtraText);
        }
        this.#refreshAllPagesSigns();
    }

    #updateSize() {
        if (!this.light && (this.isSign || this.isVisa)) {
            // Rebuild from the image dimensions: hidden DOM retains its computed
            // height, and adding/subtracting previous reservations causes drift.
            const imageWidth = this.originalWidth * this.signScale;
            const imageHeight = this.originalHeight * this.signScale;
            this.extraWidth = 0;
            this.extraHeight = 0;
            if (this.addExtra && !this.extraOnTop && this.addImage) {
                this.extraWidth = imageWidth;
            }
            this.signWidth = imageWidth + this.extraWidth;
            // Apply the available width before measuring wrapped text.
            setStyles(this.cross, {width: this.signWidth * this.currentScale});
            if (this.addExtra && this.extraOnTop && this.divExtra != null) {
                // Editing decorations must not change the PDF text reservation.
                this.divExtra.classList.add("border-0");
                this.textareaExtra?.classList.add("py-0");
                this.extraHeight = layoutSize(this.divExtra, 'height') / this.currentScale;
            }
            this.signHeight = imageHeight + this.extraHeight;
            setStyles(this.cross, {width: this.signWidth * this.currentScale, height: this.signHeight * this.currentScale});
            setStyles(this.canvas, {
                width: (imageWidth - this.padMargin) * this.currentScale,
                height: (imageHeight - this.padMargin) * this.currentScale
            });
            if (this.addImage) {
                setStyles(this.cross, {backgroundSize: imageWidth * this.currentScale + 'px'});
            }
            return;
        }
        if(this.extraOnTop) {
            this.signHeight -= this.extraHeight;
            this.extraHeight = 0;
            if(this.divExtra != null) {
                this.extraHeight = Math.round(parseInt(getComputedStyle(this.divExtra).getPropertyValue("height"))/ (this.currentScale));
            }
            this.signHeight += this.extraHeight;
            setStyles(this.cross, {height: this.signHeight * this.currentScale + "px"});
            setStyles(this.canvas, {height: (this.signHeight - this.extraHeight - this.padMargin) * this.currentScale + "px"});
        } else {
            this.signWidth -= this.extraWidth;
            if(this.addImage) {
                this.extraWidth = Math.round(this.originalWidth * this.signScale);
            }
            this.signWidth += this.extraWidth;
            setStyles(this.cross, {width: this.signWidth * this.currentScale + "px"});
            setStyles(this.canvas, {width: (this.signWidth - this.extraWidth - this.padMargin) * this.currentScale + "px"});
        }
    }

    #addTextArea() {
        const textarea = cloneTemplate('es-id-sign-extra-text-template').firstElementChild;
        textarea.id = 'es-id-text-extra_' + this.id;
        this.divExtra.append(textarea);
        this.textareaExtra = document.querySelector("#es-id-text-extra_" + this.id);
        setStyles(this.textareaExtra, {width: '100%'});
        setStyles(this.textareaExtra, {lineHeight: this.#getExtraLineHeightFactor()});
        this.textareaExtra?.setAttribute('cols', '30');
        this.textareaExtra?.setAttribute('rows', '1');
        this.textareaExtra?.addEventListener("input", () => this.#refreshExtraDiv(), {signal: this.abortController.signal});
        this.#attachPrefill(textarea);
        document.getElementById("es-id-text-extra_" + this.id).addEventListener('touchstart', function(event) {
            event.preventDefault();
            this.focus();
        }, {signal: this.abortController.signal});
    }

    #refreshExtraDiv() {
        if(this.divExtra != null && !this.light) {
            const isResizing = window.__isResizingCross === true;
            const previousHeight = this.divExtra?.offsetHeight ?? 0;
            let maxLines = 2;
            if(this.extraOnTop) maxLines = 1;
            if(!this.extraName) maxLines++;
            if(!this.extraDate) maxLines++;
            if(!this.extraType) maxLines++;
            const fontSize = this.#getExtraRenderedFontSize();
            setStyles(this.divExtra, {fontSize: fontSize + "px"});
            setStyles(this.divExtra, {lineHeight: this.#getExtraLineHeightFactor()});
            if(this.textareaExtra != null) {
                setStyles(this.textareaExtra, {lineHeight: this.#getExtraLineHeightFactor()});
            }
            let text = this.textareaExtra?.value;
            let lines = text.split(/\r|\r\n|\n/);
            if(lines.length > maxLines) {
                lines = lines.slice(0, maxLines);
            }
            text = "";
            const textAreaWidth = this.textareaExtra?.clientWidth ?? 0;
            const fontFamily = getComputedStyle(this.divExtra).getPropertyValue("font-family") || "LiberationSans-Regular, sans-serif";
            for(let i = 0; i < lines.length; i++) {
                let c = document.createElement("canvas");
                let ctx = c.getContext("2d");
                ctx.font = `${fontSize}px ${fontFamily}`;
                let txt = lines[i];
                if(ctx.measureText(txt).width <= textAreaWidth) {
                    text += txt;
                    this.stringLength = txt.length;
                } else {
                    text += txt.substring(0, this.stringLength);
                }
                if(i < lines.length - 1) {
                    text += "\n";
                }
            }
            this.extraText = text;
            if (this.textareaExtra != null) this.textareaExtra.value = text;
            let rows = parseInt(this.textareaExtra?.getAttribute("rows"));
            if(lines.length !== rows) {
                this.textareaExtra?.setAttribute("rows", lines.length);
                this.#updateSize();
            }
            if(this.light) {
                setStyles(this.divExtra, {fontSize: "unset"});
            }
            const nextHeight = this.divExtra?.offsetHeight ?? 0;
            if(!isResizing && previousHeight !== nextHeight) {
                this.#updateSize();
            }
        }
        this.#refreshAllPagesSigns();
        this.#syncPrefillView();
    }

    #toggleMinimalTools(allowImageChanges = false) {
        if (!allowImageChanges) {
            setStyles(document.querySelector("#es-id-sign-prev-image_" + this.id), {display: 'none'});
            setStyles(document.querySelector("#es-id-sign-next-image_" + this.id), {display: 'none'});
        }
        if(!this.isVisa) {
            setStyles(document.querySelector("#es-id-sign-extra_" + this.id), {display: 'none'});
            setStyles(document.querySelector("#es-id-sign-image_" + this.id), {display: 'none'});
            setStyles(document.querySelector("#es-id-watermark_" + this.id), {display: 'none'});
        }
        setStyles(document.querySelector("#es-id-sign-extra-on-top_" + this.id), {display: 'none'});
        setStyles(document.querySelector("#es-id-sign-extra-right_" + this.id), {display: 'none'});
        setStyles(document.querySelector("#es-id-all-pages_" + this.id), {display: 'none'});
        setStyles(document.querySelector("#es-id-sign-color-picker_" + this.id), {display: 'none'});
        document.querySelector("#es-id-canvas-btn_" + this.id)?.remove();
        if (!allowImageChanges) {
            document.querySelector("#es-id-mobile-canvas-btn_" + this.id)?.remove();
            document.querySelector("#es-id-erase-canvas-btn_" + this.id)?.remove();
        }
        document.querySelector("#es-id-display-more-tools_" + this.id)?.remove();

    }

    #constrainTextPosition(ui) {
        const page = document.querySelector("#es-id-page_" + this.signPageNumber);
        if (page == null) {
            return;
        }
        const pageRect = page.getBoundingClientRect();
        const rect = this.cross.getBoundingClientRect();
        const left = parseFloat(getComputedStyle(this.cross).getPropertyValue("left")) || 0;
        const top = parseFloat(getComputedStyle(this.cross).getPropertyValue("top")) || 0;
        ui.position.left = Math.max(left + pageRect.left - rect.left,
            Math.min(ui.position.left, left + pageRect.right - rect.right));
        ui.position.top = Math.max(top + pageRect.top - rect.top,
            Math.min(ui.position.top, top + pageRect.bottom - rect.bottom));
    }

    #resizeText(requestedWidth = null, position = null, selection = null) {
        const initialLayout = this.#textLayout == null;
        const scale = this.currentScale;
        const text = String(this.textPart ?? "").replace(/\r\n|\r/g, "\n");
        if (selection == null && document.activeElement === this.textareaPart) {
            selection = {
                selectionStart: this.#textDisplay.offsets[this.textareaPart.selectionStart],
                selectionEnd: this.#textDisplay.offsets[this.textareaPart.selectionEnd]
            };
        }
        const minimumWidth = Math.ceil(this.fontSize * 1.1 + 2);
        let width = Math.max(minimumWidth, requestedWidth ?? this.#textLayout?.width ?? 160);
        // Use the same quantization as signWidth/signScale in the existing request contract.
        width = Math.round(width / this.signScale) * this.signScale;
        const page = document.querySelector("#es-id-page_" + this.signPageNumber);
        let availableHeight = Infinity;
        if (page != null) {
            const pageRect = page.getBoundingClientRect();
            const rect = this.cross.getBoundingClientRect();
            let left = rect.left;
            if (position != null) {
                left += position.left - (parseFloat(getComputedStyle(this.cross).getPropertyValue("left")) || 0);
            }
            const availableWidth = (pageRect.right - Math.max(pageRect.left, left)) / scale;
            availableHeight = (pageRect.bottom - Math.max(pageRect.top, rect.top)) / scale;
            if (!initialLayout) {
                width = Math.min(width, Math.floor(availableWidth / this.signScale) * this.signScale);
            }
        }
        let layout = null;
        try {
            layout = layoutTextAnnotation(text, this.fontSize, width);
        } catch (error) {
            if (!(error instanceof RangeError)) throw error;
        }
        if ((layout == null || layout.height > availableHeight || this.fontSize < 1) && !initialLayout) {
            this.textPart = this.#textLayout.text;
            this.fontSize = this.#textLayout.fontSize;
            if (this.textareaPart != null) this.textareaPart.value = this.#textDisplay.value;
            return false;
        }
        if (layout == null) return false;
        const height = layout.height;
        this.textPart = layout.text;
        this.signWidth = width;
        this.signHeight = height;
        this.#textLayout = {...layout, width, fontSize: this.fontSize, minimumWidth};
        this.#textDisplay = textAnnotationDisplay(layout);
        if (this.textareaPart != null) this.textareaPart.value = this.#textDisplay.value;
        if (selection != null && document.activeElement === this.textareaPart) {
            let start = this.#textDisplay.offsets.lastIndexOf(selection.selectionStart);
            let end = this.#textDisplay.offsets.lastIndexOf(selection.selectionEnd);
            if (start < 0) start = this.#textDisplay.value.length;
            if (end < 0) end = start;
            this.textareaPart.setSelectionRange(start, end);
        }
        const context = document.createElement("canvas").getContext("2d");
        context.font = `${this.fontSize}px ${getComputedStyle(this.textareaPart).getPropertyValue("font-family")}`;
        const metrics = context.measureText("Mg");
        const lineHeight = this.fontSize * 1.2;
        let topPadding = 1;
        if (Number.isFinite(metrics.fontBoundingBoxAscent) && Number.isFinite(metrics.fontBoundingBoxDescent)) {
            topPadding = this.fontSize + 1 - metrics.fontBoundingBoxAscent
                - (lineHeight - metrics.fontBoundingBoxAscent - metrics.fontBoundingBoxDescent) / 2;
        }
        setStyles(this.textareaPart, {
            fontSize: this.fontSize * scale + "px",
            lineHeight: lineHeight * scale + "px",
            padding: `${topPadding * scale}px ${scale}px ${scale}px`,
            width: width * scale + "px",
            height: height * scale + "px"
        });
        setStyles(this.cross, {width: width * scale + "px", height: height * scale + "px"});
        if (initialLayout && page != null) {
            const ui = {position: {
                left: parseFloat(getComputedStyle(this.cross).getPropertyValue("left")) || 0,
                top: parseFloat(getComputedStyle(this.cross).getPropertyValue("top")) || 0
            }};
            this.#constrainTextPosition(ui);
            setStyles(this.cross, ui.position);
            this.synchronizePositionWithRenderedCross();
        }
        this.#refreshTextOverflowState();
        this.#syncPrefillView();
        this.#refreshAllPagesSigns();
        return true;
    }

    #getImageDimensions(file) {
        return new Promise (function (resolved) {
            if(file != null) {
                let i = new Image();
                i.onload = function(){
                    resolved({w: i.width / 3, h: i.height / 3})
                };
                i.src = file
            } else {
                resolved({w: 200, h: 100})
            }
        })
    }

    #toggleSignModal() {
        if (this.userUI == null && window.userUi != null) {
            this.userUI = window.userUi;
        }
        if (this.userUI == null) {
            this.userUI = new UserUi(undefined, undefined, undefined, undefined, undefined, this.signatureUiConfig);
        }
        window.userUi = this.userUI;
        const modalElement = document.getElementById('es-id-add-sign-image');
        const selectionHandler = event => {
            const selection = event.detail;
            if (selection && selection.selectedSignImageNumber != null && Array.isArray(selection.signImages)) {
                this.signImages = selection.signImages;
                this.changeSignImage(selection.selectedSignImageNumber, true);
            }
        };
        document.addEventListener('userSignatureSelected', selectionHandler, {signal: this.abortController.signal});
        modalElement.addEventListener('hidden.bs.modal', () => {
            document.removeEventListener('userSignatureSelected', selectionHandler);
        }, {once: true});
        bootstrap.Modal.getOrCreateInstance(modalElement).show();
    }

    fitToSignSpace(slotWidth, slotHeight, margin) {
        const width = this.originalWidth * this.signScale + this.extraWidth;
        const height = this.originalHeight * this.signScale + this.extraHeight;
        // Leave room for rounding the image dimensions to whole PDF units.
        const scaleRatio = Math.min((slotWidth - margin - 0.5) / width, (slotHeight - margin - 0.5) / height);
        if (!Number.isFinite(scaleRatio) || scaleRatio <= 0 || width <= 0 || height <= 0) {
            return false;
        }
        this.#setResizedDimensions(this.signScale * scaleRatio);
        return true;
    }

    #setResizedDimensions(newScale) {
        const ratio = newScale / this.signScale;
        this.extraWidth *= ratio;
        this.extraHeight *= ratio;
        this.signScale = newScale;
        this.signWidth = Math.round(this.originalWidth * newScale) + this.extraWidth;
        this.signHeight = Math.round(this.originalHeight * newScale) + this.extraHeight;
    }

    resize(ui) {
        this.#setResizedDimensions(this.#getNewScale(ui));
        if (this.signImageNumber >= -4 && this.signImageNumber <= -1) {
            this.#renderVectorAnnotation();
            return;
        }

        if (this.addExtra && this.divExtra != null) {
            if (!this.extraOnTop) {
                setStyles(this.divExtra, {width: Math.round(this.extraWidth * this.currentScale) + "px"});
            } else {
                setStyles(this.divExtra, {width: Math.round(this.originalWidth * this.signScale * this.currentScale) + "px"});
            }
        }

        if (this.addImage) {
            setStyles(this.cross, {backgroundSize: Math.round(ui.size.width - this.extraWidth * this.currentScale) + "px"});
        }
        if (this.addExtra && this.divExtra != null) {
            this.#refreshExtraDiv();
        }
        setStyles(this.canvas, {width: (this.signWidth - this.extraWidth - this.padMargin) * this.currentScale});
        setStyles(this.canvas, {height: (this.signHeight - this.extraHeight - this.padMargin) * this.currentScale});
    }

    applyCurrentSignRequestParams() {
        const pageLayout = this.#getPageLayout(this.signPageNumber);
        setStyles(this.cross, {top: (this.yPos * this.currentScale * this.getBrowserZoom() + pageLayout.top) + 'px'});
        setStyles(this.cross, {left: (this.xPos * this.currentScale * this.getBrowserZoom() + pageLayout.left) + 'px'});
        setStyles(this.cross, {width: this.signWidth * this.currentScale + "px"});
        setStyles(this.cross, {height: this.signHeight * this.currentScale + "px"});
        this.#updateSpotFontSize();
        this.#refreshAllPagesSigns();
    }

    updateScale(scale) {
        this.currentScale = scale;
        const zoom = this.getBrowserZoom();
        const pageLayout = this.#getPageLayout(this.signPageNumber);
        setStyles(this.cross, {width: this.signWidth * scale + "px"});
        setStyles(this.cross, {height: this.signHeight * scale + "px"});
        this.#updateSpotFontSize();
        setStyles(this.cross, {left: this.xPos * scale * zoom + pageLayout.left + 'px'});
        setStyles(this.cross, {top: this.yPos * scale * zoom + pageLayout.top + 'px'});
        setStyles(this.canvas, {width: ((this.signWidth - this.extraWidth - this.padMargin) * scale) + "px"});
        setStyles(this.canvas, {height: ((this.signHeight - this.extraHeight - this.padMargin) * scale) + "px"});
        if(this.addImage) {
            if(this.extraOnTop) {
                setStyles(this.cross, {backgroundSize: this.signWidth * scale + 'px'});
            } else {
                setStyles(this.cross, {backgroundSize: this.signWidth * scale / 2 + 'px'});
            }
        }
        if(this.addExtra) {
            if(this.extraOnTop) {
                setStyles(this.divExtra, {width: Math.round(this.originalWidth * this.signScale * scale) + "px"});
            } else {
                setStyles(this.divExtra, {width: this.extraWidth * scale + "px"});
            }
            setStyles(this.divExtra, {fontSize: this.#getExtraRenderedFontSize() + "px"});
            setStyles(this.divExtra, {lineHeight: this.#getExtraLineHeightFactor()});
            if(this.textareaExtra != null) {
                setStyles(this.textareaExtra, {lineHeight: this.#getExtraLineHeightFactor()});
            }
        }
        if(this.divExtra != null) {
            this.#refreshExtraDiv();
        }
        if (!this.light && (this.isSign || this.isVisa)) {
            this.#updateSize();
        }
        if(this.textareaPart != null) {
            this.#resizeText();
        }
        this.#refreshAllPagesSigns();
    }

    lock() {
        const lockStateChanged = !this.locked;
        if (this.textareaPart != null) {
            {
this.textareaPart?.toggleAttribute("readonly", true);
setStyles(this.textareaPart, {pointerEvents: "none"});
}
            this.textareaPart.blur();
        }
        if(this.textareaPart == null) {
            this.#enableCrossResizable();
        }
        if (!this.keepExtraToolsVisible) {
            document.querySelector("#es-id-extra-tools_" + this.id)?.classList.add("d-none");
            document.getElementById("es-id-display-more-tools_" + this.id)?.setAttribute("aria-expanded", "false");
        }
        if (this.cross?.classList.contains("es-placement-draggable")) {
            placementInteractions.drag(this.cross, "enable");
        }
        this.cross?.classList.add("es-resize-locked");
        if (!this.keepExtraToolsVisible) {
            this.tools?.classList.add("d-none");
        }
        if(this.userSignaturePad != null) {
            this.userSignaturePad.signaturePad.off();
            setStyles(this.canvas, {
                cursor: "move",
                pointerEvents: "none"
            });
        }
        if(!this.firstLaunch) {
            setStyles(this.canvasBtn, {display: ''});
            setStyles(this.mobileCanvasBtn, {display: ''});
            setStyles(this.eraseCanvasBtn, {display: ''});
        }
        if(this.textareaExtra != null) {
            this.textareaExtra?.classList.add("es-sign-textarea-lock");
        }
        this.#deactivateKeyboardPlacement();
        this.canvasBtn?.classList.remove("d-none");
        this.mobileCanvasBtn?.classList.remove("d-none");
        this.#computeBgColor();
        this.locked = true;
        this.#syncPrefillView();
        if(lockStateChanged) {
            this.fireEvent("lock", [this]);
        }
    }

    getBrowserZoom() {
        return 1 || 1;
    }

    simulateDrop() {
        if(this.firstLaunch) {
            // À l'initialisation, la position visuelle est déjà calculée correctement.
            // Simuler un drag dans un conteneur scrollable (#es-id-workspace-pdf) décale les coordonnées
            // clientY/clientX et peut attribuer la mauvaise page au premier ajout.
            // On synchronise donc directement l'état logique avec la position rendue.
            if (this.cross == null || !this.cross.isConnected) {
                console.warn("Cross element not in DOM, cannot simulate drop for sign " + this.id);
                return;
            }
            this.firstLaunch = false;
            setStyles(this.cross, {backgroundColor: "var(--color-rgba-248-249-250-09)"});

            const dragRect = this.cross?.getBoundingClientRect?.();
            if (dragRect == null) {
                return;
            }

            this.#refreshPageAttributeFromRect(dragRect);
            this.#updatePlacementState(dragRect);
            this.#afterDropRefresh({
                position: {
                    left: parseInt(getComputedStyle(this.cross).getPropertyValue("left"), 10) || 0,
                    top: parseInt(getComputedStyle(this.cross).getPropertyValue("top"), 10) || 0
                }
            });
            this.#refreshToolsPosition();
            this.#syncSpotSaveState();
            let signLaunchButton = document.querySelector("#es-id-signature-panel-submit");
            signLaunchButton?.focus();
        }
    }

    turnToText(restoredSignRequestParams = null) {
        if (restoredSignRequestParams == null) {
            this.fontSize = Math.max(1, Math.round(this.fontSize / 1.4));
        }
        this.textPart = restoredSignRequestParams?.textPart ?? this.textPart ?? "";
        document.querySelector("#es-id-sign-image_" + this.id)?.remove();
        this.cross?.classList.add("es-cross-text");
        let self = this;
        const textarea = cloneTemplate('es-id-sign-text-part-template').firstElementChild;
        textarea.id = 'es-id-text-part_' + this.id;
        this.cross.append(textarea);
        this.textareaPart = document.querySelector("#es-id-text-part_" + this.id);
        this.textareaPart?.setAttribute("wrap", "off");
        document.fonts?.load(`${this.fontSize}px LiberationSans-Regular`).then(() => {
            if (textarea.isConnected) {
                this.#resizeText();
            }
        });
        if (this.textareaPart != null) this.textareaPart.value = this.textPart;
        this.textareaPart?.addEventListener("input", function (event) {
            if (event?.isComposing) return;
            const input = reconcileTextAnnotationInput(self.textPart, self.#textDisplay,
                this.value, this.selectionStart, this.selectionEnd);
            self.textPart = input.text;
            self.#resizeText(null, null, input);
            self.fireEvent("placementStateChanged", [self]);
        }, {signal: this.abortController.signal});
        this.textareaPart?.addEventListener("compositionend", function () {
            this.dispatchEvent(new Event("input", {bubbles: true}));
        }, {signal: this.abortController.signal});
        this.textareaPart?.addEventListener("beforeinput", event => {
            const field = this.textareaPart;
            if (field.selectionStart !== field.selectionEnd || event?.isComposing) return;
            const cursor = field.selectionStart;
            let rawStart = this.#textDisplay.offsets[cursor];
            let rawEnd = rawStart;
            if (event?.inputType === "deleteContentBackward" && cursor > 0
                    && this.#textDisplay.offsets[cursor - 1] === rawStart) {
                const previous = Array.from(this.textPart.slice(0, rawStart)).at(-1);
                if (previous != null) rawStart -= previous.length;
            } else if (event?.inputType === "deleteContentForward"
                    && this.#textDisplay.offsets[cursor + 1] === rawStart) {
                const next = Array.from(this.textPart.slice(rawStart))[0];
                if (next != null) rawEnd += next.length;
            }
            if (rawEnd > rawStart) {
                event.preventDefault();
                this.textPart = this.textPart.slice(0, rawStart) + this.textPart.slice(rawEnd);
                this.#resizeText(null, null, {selectionStart: rawStart, selectionEnd: rawStart});
                this.fireEvent("placementStateChanged", [this]);
            }
        }, {signal: this.abortController.signal});
        ["copy","cut"].forEach(type => this.textareaPart?.addEventListener(type, event => {
            const field = this.textareaPart;
            const start = this.#textDisplay.offsets[field.selectionStart];
            const end = this.#textDisplay.offsets[field.selectionEnd];
            if (start === end || event?.clipboardData == null) return;
            event.preventDefault();
            event.clipboardData.setData("text/plain", this.textPart.slice(start, end));
            if (event.type === "cut") {
                this.textPart = this.textPart.slice(0, start) + this.textPart.slice(end);
                this.#resizeText(null, null, {selectionStart: start, selectionEnd: start});
                this.fireEvent("placementStateChanged", [this]);
            }
        }, {signal: this.abortController.signal}));
        this.#attachPrefill(textarea);
        let restoredWidth = null;
        if (restoredSignRequestParams?.signWidth != null) {
            restoredWidth = restoredSignRequestParams.signWidth * this.signScale;
        }
        this.#resizeText(restoredWidth);
        placementInteractions.resize(this.cross, "destroy");
        const resizeTextStarts = new Map();
        for (const direction of ["e", "w"]) {
            let resizeStart = null;
            resizeTextStarts.set(direction, event => {
                if (resizeStart != null || this.locked || event.button !== 0) {
                    return;
                }
                this.#textDragged = true;
                this.textareaPart.blur();
                const pointerInput = event.type === "pointerdown";
                resizeStart = {
                    pointerId: pointerInput ? event.pointerId : null,
                    moveEvent: pointerInput ? "pointermove" : "mousemove",
                    finishEvent: pointerInput ? "pointerup" : "mouseup",
                    cancelEvent: pointerInput ? "pointercancel" : null,
                    x: event.clientX,
                    width: this.signWidth,
                    left: parseFloat(getComputedStyle(this.cross).getPropertyValue("left")) || 0,
                    top: parseFloat(getComputedStyle(this.cross).getPropertyValue("top")) || 0
                };
                document.addEventListener(resizeStart.moveEvent, resizeText, {signal: this.abortController.signal});
                document.addEventListener(resizeStart.finishEvent, finishResize, {signal: this.abortController.signal});
                if (resizeStart.cancelEvent != null) {
                    document.addEventListener(resizeStart.cancelEvent, finishResize, {signal: this.abortController.signal});
                }
            });
            const resizeText = event => {
                if (resizeStart == null || (resizeStart.pointerId != null && event.pointerId !== resizeStart.pointerId)) {
                    return;
                }
                let delta = (event.clientX - resizeStart.x) / this.currentScale;
                if (direction === "w") {
                    delta = -delta;
                }
                const width = Math.max(this.#textLayout.minimumWidth, resizeStart.width + delta);
                const position = {left: resizeStart.left, top: resizeStart.top};
                if (direction === "w") {
                    position.left += (resizeStart.width - width) * this.currentScale;
                }
                const page = document.querySelector("#es-id-page_" + this.signPageNumber);
                if (page != null && direction === "w") {
                    const rect = this.cross.getBoundingClientRect();
                    const pageRect = page.getBoundingClientRect();
                    const minimumLeft = (parseFloat(getComputedStyle(this.cross).getPropertyValue("left")) || 0) + pageRect.left - rect.left;
                    position.left = Math.max(minimumLeft, position.left);
                }
                let boundedWidth = width;
                if (direction === "w") {
                    boundedWidth = resizeStart.width + (resizeStart.left - position.left) / this.currentScale;
                }
                if (this.#resizeText(boundedWidth, position)) {
                    setStyles(this.cross, position);
                    this.#refreshTextOverflowState();
                    this.#refreshToolsPosition();
                }
            };
            const finishResize = event => {
                if (resizeStart == null || (resizeStart.pointerId != null && event.pointerId !== resizeStart.pointerId)) {
                    return;
                }
                const moveEvent = resizeStart.moveEvent;
                const finishEvent = resizeStart.finishEvent;
                const cancelEvent = resizeStart.cancelEvent;
                resizeStart = null;
                document.removeEventListener(moveEvent, resizeText);
                document.removeEventListener(finishEvent, finishResize);
                if (cancelEvent != null) document.removeEventListener(cancelEvent, finishResize);
                this.synchronizePositionWithRenderedCross();
                this.fireEvent("placementStateChanged", [this]);
            };
        }
        placementInteractions.handles(this.cross, {handles: "e, w", isLocked: () => this.locked,
            onAnchorStart: (direction, event) => {
            resizeTextStarts.get(direction)?.(event);
        }});
        let textGrow = document.querySelector("#es-id-text-grow_" + this.id);
        let textReduce = document.querySelector("#es-id-text-reduce_" + this.id);
        setStyles(textGrow, {display: ''});
        setStyles(textReduce, {display: ''});
        textGrow?.addEventListener("click", function () {
            self.fontSize = self.fontSize + 1;
            self.#resizeText();
            self.fireEvent("placementStateChanged", [self]);
        }, {signal: this.abortController.signal});
        textReduce?.addEventListener("click", function () {
            self.fontSize = Math.max(1, self.fontSize - 1);
            self.#resizeText();
            self.fireEvent("placementStateChanged", [self]);
        }, {signal: this.abortController.signal});
        setStyles(this.textareaPart, {pointerEvents: 'none'});
        this.textareaPart.addEventListener("focusout", function (){
            setStyles(self.textareaPart, {pointerEvents: 'none'});
        }, {signal: this.abortController.signal});
        this.cross?.addEventListener("click", function (e) {
            if ((e.target?.closest("button, input, select, .es-cross-tools") != null)
                    || !self.#textSelectedOnPointerDown || self.#textDragged) {
                return;
            }
            {
self.textareaPart?.toggleAttribute("readonly", false);
setStyles(self.textareaPart, {pointerEvents: 'auto'});
}
            self.textareaPart.focus();
        }, {signal: this.abortController.signal});
        this.textareaPart?.addEventListener("focus", function () {
            if (!self.locked) {
                {
self.textareaPart?.toggleAttribute("readonly", false);
setStyles(self.textareaPart, {pointerEvents: "auto"});
}
                self.#syncPrefillView();
            }
        }, {signal: this.abortController.signal});
    }

    changeSignImage(imageNum, preserveSize = false) {
        this.#disableCanvas();
        this.eraseCanvasBtn?.classList.add("d-none");
        return new Promise((resolve, reject) => {
            const normalizedImageNum = imageNum == null ? null : Number.parseInt(imageNum, 10);
            if (imageNum != null && !Number.isNaN(normalizedImageNum)) {
                imageNum = normalizedImageNum;
            }
            if(imageNum != null && imageNum >= 0) {
                if(this.signImages != null) {
                    const {
                        requestedSignImageNumber,
                        resolvedImageNumber
                    } = SignatureImageResolver.resolveImageRequest(imageNum, this.signImages, this.#getSpecialSignImageIndexes());
                    this.signImageNumber = requestedSignImageNumber;
                    console.debug("debug - " + "change sign image to " + requestedSignImageNumber);
                    let img = null;
                    if(this.signImages[resolvedImageNumber] != null) {
                        img = "data:image/jpeg;charset=utf-8;base64, " + this.signImages[resolvedImageNumber];
                        setStyles(this.cross, {backgroundImage: "url('" + img + "')"});
                        let sizes = this.#getImageDimensions(img);
                        sizes.then(result => {
                            if (!preserveSize) {
                                this.changeSignSize(result);
                            }
                            if(requestedSignImageNumber !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
                                this.#saveLocalPreference('signNumber', requestedSignImageNumber);
                            }
                            this.#refreshAllPagesSigns();
                            resolve(img);
                        }).catch(reject);
                    } else {
                        reject(new Error("Unable to resolve sign image from local state"));
                    }
                }
            } else if (imageNum >= -4 && imageNum <= -1) {
                this.signImageNumber = imageNum;
                let height = 100;
                if (imageNum === -4) {
                    height = 20;
                }
                this.changeSignSize({w: 100, h: height});
                this.#renderVectorAnnotation();
                this.#refreshAllPagesSigns();
                resolve();
            }
        });
    }

    getAnnotationStrokeWidth() {
        return annotationStrokeWidth(this.signImageNumber, this.signWidth, this.signHeight, this.strokeWidth);
    }

    setAnnotationStrokeWidth(value) {
        if (this.signImageNumber < -4 || this.signImageNumber > -1 || !Number.isFinite(value)) return;
        this.strokeWidth = annotationStrokeWidth(this.signImageNumber, this.signWidth, this.signHeight,
            Math.round(Math.max(0.25, value) * 100) / 100);
        this.#renderVectorAnnotation();
        this.fireEvent("placementStateChanged", [this]);
    }

    #renderVectorAnnotation() {
        const namespace = "http://www.w3.org/2000/svg";
        let svg = document.getElementById("es-id-vector-annotation_" + this.id);
        if (svg == null) {
            svg = document.createElementNS(namespace, "svg");
            svg.id = "es-id-vector-annotation_" + this.id;
            svg.classList.add("position-absolute", "top-0", "start-0", "w-100", "h-100", "pe-none");
            svg.setAttribute("aria-hidden", "true");
            svg.setAttribute("fill", "#000");
            this.cross.prepend(svg);
        }
        renderVectorAnnotation(svg, this.signImageNumber, this.signWidth, this.signHeight, this.strokeWidth);
        const limits = annotationStrokeLimits(this.signImageNumber, this.signWidth, this.signHeight);
        const thickness = this.getAnnotationStrokeWidth();
        document.querySelector("#es-id-vector-thinner_" + this.id)?.toggleAttribute("disabled", Boolean(thickness <= limits.minimum + 0.000001));
        document.querySelector("#es-id-vector-thicker_" + this.id)?.toggleAttribute("disabled", Boolean(thickness >= limits.maximum - 0.000001));
    }

}
