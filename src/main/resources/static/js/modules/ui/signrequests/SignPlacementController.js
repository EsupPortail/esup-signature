import {SignRequestParams} from "../../../prototypes/SignRequestParams.js?version=@resource.version@";
import {EventFactory} from "../../utils/EventFactory.js?version=@resource.version@";
import {UserUi} from "../users/UserUi.js?version=@resource.version@";
import {SignatureImageResolver, SPECIAL_SIGN_IMAGE_NUMBERS} from "./SignatureImageResolver.js?version=@resource.version@";

export class SignPlacementController extends EventFactory {

    constructor(signType, currentSignRequestParamses, currentStepMultiSign, currentStepSingleSignWithAnnotation, signImageNumber, signImages, userName, authUserName, signable, forceResetSignPos, isOtp, phone, csrf, signatureUiConfig = null, showPlacementStep = true, signRequestId = null, editable = true) {
        super();
        console.info("Starting sign positioning tools");
        this.signRequestId = signRequestId;
        this.editable = editable;
        this.userName = userName;
        this.authUserName = authUserName;
        this.signImages = signImages;
        this.currentStepMultiSign = currentStepMultiSign;
        this.currentStepSingleSignWithAnnotation = currentStepSingleSignWithAnnotation;
        this.isOtp = isOtp;
        this.isOtpViewer = document.body?.dataset?.esupOtpViewer === "true";
        this.phone = phone;
        this.csrf = csrf;
        this.signatureUiConfig = signatureUiConfig;
        this.currentSignRequestParamses = currentSignRequestParamses;
        if(currentSignRequestParamses != null) {
            this.currentSignRequestParamses.sort((a, b) => (a.xPos > b.xPos) ? 1 : ((b.xPos > a.xPos) ? -1 : 0))
            this.currentSignRequestParamses.sort((a, b) => (a.yPos > b.yPos) ? 1 : ((b.yPos > a.yPos) ? -1 : 0))
            this.currentSignRequestParamses.sort((a, b) => (a.signPageNumber > b.signPageNumber) ? 1 : ((b.signPageNumber > a.signPageNumber) ? -1 : 0))
        }
        this.abortController = new AbortController();
        this.userSignatureUpdatedHandler = e => this.applyUserSignatureState(e.detail);
        this.userSignatureDeletedHandler = e => this.applyUserSignatureState(e.detail);
        this.signRequestParamses = new Map();
        this.id = 0;
        this.placementClipboard = null;
        this.signsList = [];
        this.signatureStepRequested = false;
        this.showPlacementStep = showPlacementStep !== false;
        this.draftSaveScheduled = false;
        this.draftSavePromise = Promise.resolve();
        this.draftRestoreInProgress = false;
        this.currentScale;
        this.scrollTop = this.getCurrentScrollTop();
        this.signType = signType;
        this.forwardButton = document.getElementById("es-id-forward-btn");
        this.forwardButtonWrapper = document.getElementById("es-id-forward-button-wrapper");
        this.addSignButton = document.getElementById("es-id-add-sign-button");
        // if(localStorage.getItem("scale") != null) {
        //     this.currentScale = localStorage.getItem("scale");
        // }
        this.initializeSpecialSignImageNumbers();
        this.initListeners();
        this.refreshSteps();
        this.syncAddSignButtonState();
    }

    initializeSpecialSignImageNumbers() {
        let uiMe = null;
        try {
            const rawUiMe = sessionStorage.getItem('uiMe');
            uiMe = rawUiMe ? JSON.parse(rawUiMe) : null;
        } catch (error) {
            console.debug('Unable to parse uiMe session payload', error);
        }
        const specialIndexes = SignatureImageResolver.getSpecialIndexes(this.signImages, uiMe);
        this.generatedSignImageNumber = specialIndexes.generatedSignImageNumber;
        this.parapheSignImageNumber = specialIndexes.parapheSignImageNumber;
    }

    getScrollContainer() {
        return document.getElementById("es-id-workspace-pdf");
    }

    getCurrentScrollTop() {
        const workspace = this.getScrollContainer();
        return workspace ? workspace.scrollTop : window.scrollY;
    }

    focusWhenVisible(selector, attempts = 10, delay = 60) {
        const tryFocus = remainingAttempts => {
            const element = document.querySelector(selector);
            if (element != null) {
                const style = window.getComputedStyle(element);
                const isVisible = element.getClientRects().length > 0
                    && style.display !== "none"
                    && style.visibility !== "hidden"
                    && !element.disabled;
                if (isVisible) {
                    element.focus({preventScroll: true});
                    return true;
                }
            }
            if (remainingAttempts <= 0) {
                return false;
            }
            window.setTimeout(() => tryFocus(remainingAttempts - 1), delay);
            return false;
        };
        return tryFocus(attempts);
    }

    initListeners() {
        SignPlacementController.clipboardController?.abort();
        SignPlacementController.clipboardController = this.abortController;
        document.addEventListener('keydown', event => this.handlePasteKeydown(event), {signal: this.abortController.signal});
        const workspace = this.getScrollContainer();
        const scrollTarget = workspace || window;
        scrollTarget.addEventListener('scroll', () => {
            this.scrollTop = this.getCurrentScrollTop();
        }, {signal: this.abortController.signal});
        const ready = () => {
            if (!this.abortController.signal.aborted && !this.isOtpViewer && this.signImages?.length === 1) this.popUserUi();
        };
        if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', ready, {once: true, signal: this.abortController.signal});
        else queueMicrotask(ready);
        [["userSignatureUpdated", this.userSignatureUpdatedHandler], ["userSignatureDeleted", this.userSignatureDeletedHandler]]
            .forEach(([event, handler]) => {
                document.removeEventListener(event, handler);
                document.addEventListener(event, handler);
            });
    }

    normalizeSignImageNumber(signImageNumber) {
        return SignatureImageResolver.normalizeSignImageNumber(signImageNumber);
    }

    resolveAvailableSignImageNumber(signImageNumber) {
        const selectableSignImageNumbers = SignatureImageResolver.getSelectableSignImageNumbers(
            this.signImages,
            {
                generatedSignImageNumber: this.generatedSignImageNumber,
                parapheSignImageNumber: this.parapheSignImageNumber
            }
        );
        const {
            requestedSignImageNumber,
            resolvedImageNumber
        } = SignatureImageResolver.resolveImageRequest(
            signImageNumber,
            this.signImages,
            {
                generatedSignImageNumber: this.generatedSignImageNumber,
                parapheSignImageNumber: this.parapheSignImageNumber
            }
        );
        if (selectableSignImageNumbers.includes(requestedSignImageNumber)
            && this.signImages?.[resolvedImageNumber] != null) {
            return requestedSignImageNumber;
        }
        return selectableSignImageNumbers[0] ?? null;
    }

    async waitForOtpSelection() {
        this.popUserUi();
        return new Promise(resolve => {
            const modalElement = document.getElementById('es-id-add-sign-image');
            const selectionHandler = e => {
                cleanup();
                resolve(e.detail || null);
            };
            const hiddenHandler = () => {
                cleanup();
                resolve(null);
            };
            const cleanup = () => {
                document.removeEventListener('userSignatureSelected', selectionHandler);
                modalElement?.removeEventListener('hidden.bs.modal', hiddenHandler);
            };
            document.addEventListener('userSignatureSelected', selectionHandler);
            modalElement?.addEventListener('hidden.bs.modal', hiddenHandler, {once: true});
        });
    }

    prepareVisualPlacement() {
        this.disableForwardButton();
        this.addSignButton?.classList.remove("pulse-success");
    }

    getPendingCurrentSignRequestParams(forceSignNumber, signImageNumber, isParaph) {
        if (signImageNumber == null || signImageNumber < 0 || signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT || isParaph) {
            return null;
        }
        if (forceSignNumber != null) {
            return this.currentSignRequestParamses[forceSignNumber];
        }
        return this.currentSignRequestParamses.find(signRequestParams => signRequestParams.ready == null || !signRequestParams.ready) ?? null;
    }

    hasCurrentStepSignSpots() {
        return Array.isArray(this.currentSignRequestParamses) && this.currentSignRequestParamses.length > 0;
    }

    isSingleSignatureLimited() {
        return this.currentStepMultiSign === false && !this.hasCurrentStepSignSpots();
    }

    canAddAnnotations() {
        return this.editable !== false
            && (!this.isSingleSignatureLimited() || this.currentStepSingleSignWithAnnotation !== false);
    }

    setSingleSignInsertionState(id, isParaph) {
        this.signsList.push(id);
        if (isParaph || !this.isSingleSignatureLimited() || this.signRequestParamses.size === 0) {
            return;
        }
        if (this.currentStepSingleSignWithAnnotation === false) {
            document.getElementById('insert-btn')?.setAttribute('disabled', 'disabled');
        }
    }

    bindSignRequestParamsEvents(signRequestParams, id, signImageNumber, isParaph) {
        signRequestParams.addEventListener("clipboard", request => {
            request.handled = this.copySignPlacement(signRequestParams);
        });
        signRequestParams.addEventListener("duplicate", () => this.duplicateSignPlacement(signRequestParams));
        signRequestParams.addEventListener("unlock", () => this.selectSignPlacement(signRequestParams));
        if (id !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            signRequestParams.addEventListener("lock", () => this.scheduleDraftSave());
            signRequestParams.addEventListener("dragStop", () => this.scheduleDraftSave());
        }
        signRequestParams.addEventListener("delete", e => this.removeSign(e, id));
        signRequestParams.addEventListener("detachFromSlot", slotIndex => {
            if (Number.isFinite(parseInt(slotIndex, 10)) && this.currentSignRequestParamses?.[slotIndex] != null) {
                this.currentSignRequestParamses[slotIndex].ready = false;
            }
            this.refreshSteps?.();
            this.syncAddSignButtonState();
        });
        signRequestParams.addEventListener("placementStateChanged", () => {
            this.refreshSteps?.();
            this.syncAddSignButtonState();
            this.fireEvent("signPlacementChanged", []);
        });
        signRequestParams.addEventListener("spotSaved", e => this.onSpotSaved(e));
        signRequestParams.addEventListener("spotDeleted", e => this.onSpotDeleted(e));
        if (signImageNumber != null && signImageNumber >= 0 && !isParaph) {
            signRequestParams.cross.classList.add("drop-sign");
        }
        if (signImageNumber < 0) {
            document.getElementById("es-id-sign-image_" + id)?.classList.add("d-none");
        }
        if (!isParaph) {
            signRequestParams.addEventListener("sizeChanged", () => signRequestParams.simulateDrop());
        }
    }

    getGeneratedSignImageNumber(userState) {
        return SignatureImageResolver.getSpecialIndexes(userState?.signImages, userState).generatedSignImageNumber;
    }

    getParapheSignImageNumber(userState) {
        return SignatureImageResolver.getSpecialIndexes(userState?.signImages, userState).parapheSignImageNumber;
    }

    applySpecialSignImageNumbers(signRequestParams) {
        if (signRequestParams == null) {
            return;
        }
        signRequestParams.generatedSignImageNumber = this.generatedSignImageNumber;
        signRequestParams.parapheSignImageNumber = this.parapheSignImageNumber;
    }

    applyUserSignatureState(userState) {
        if (!userState) {
            return;
        }
        const previousGeneratedSignImageNumber = this.generatedSignImageNumber;
        const previousParapheSignImageNumber = this.parapheSignImageNumber;
        const displayName = [userState.firstname, userState.name].filter(Boolean).join(' ').trim();
        if (displayName) {
            this.userName = displayName;
            this.authUserName = displayName;
        }
        this.generatedSignImageNumber = this.getGeneratedSignImageNumber(userState);
        this.parapheSignImageNumber = this.getParapheSignImageNumber(userState);
        if (Array.isArray(userState.signImages)) {
            this.signImages = userState.signImages;
            if (this.userUI != null) {
                this.userUI.signImages = userState.signImages;
                this.userUI.userName = displayName || this.userUI.userName;
            }
            this.signRequestParamses.forEach(signRequestParams => {
                const currentSignImageNumber = Number.parseInt(signRequestParams.signImageNumber, 10);
                const mobilePersistedSignImageNumber = Number.parseInt(signRequestParams.mobilePersistedSignImageNumber, 10);
                const isPersistedMobileSignature = Number.isFinite(mobilePersistedSignImageNumber)
                    && currentSignImageNumber === mobilePersistedSignImageNumber;
                if (!isPersistedMobileSignature && Number.isFinite(currentSignImageNumber)) {
                    if (previousGeneratedSignImageNumber != null
                        && currentSignImageNumber === previousGeneratedSignImageNumber
                        && this.generatedSignImageNumber != null) {
                        signRequestParams.signImageNumber = this.generatedSignImageNumber;
                    } else if (previousParapheSignImageNumber != null
                        && currentSignImageNumber === previousParapheSignImageNumber
                        && this.parapheSignImageNumber != null) {
                        signRequestParams.signImageNumber = this.parapheSignImageNumber;
                    }
                }
                signRequestParams.signImages = userState.signImages;
                this.applySpecialSignImageNumbers(signRequestParams);
                if (signRequestParams.signImageNumber != null && signRequestParams.signImageNumber >= 0 && signRequestParams.signImageNumber !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
                    signRequestParams.changeSignImage(signRequestParams.signImageNumber, true);
                }
            });
        }
    }

    async persistMobileSignaturePreviews() {
        const persistPromises = [];
        this.signRequestParamses.forEach(signRequestParams => {
            if (typeof signRequestParams.persistMobileSignaturePreviewIfNeeded === "function") {
                persistPromises.push(signRequestParams.persistMobileSignaturePreviewIfNeeded());
            }
        });
        if (persistPromises.length === 0) {
            return null;
        }

        const results = await Promise.all(persistPromises);
        let lastSavedSignImageNumber = null;
        results.forEach(userState => {
            const savedSignImageNumber = Number.parseInt(userState?.savedSignImageNumber, 10);
            if (Number.isFinite(savedSignImageNumber)) {
                lastSavedSignImageNumber = savedSignImageNumber;
            }
        });
        return lastSavedSignImageNumber;
    }

    buildInitialSignRequestParamsModel(currentSignRequestParams, signImageNumber, isParaph) {
        if (!isParaph && this.signatureUiConfig?.forceSignRequestParams != null) {
            return {...(currentSignRequestParams ?? {}), signImageNumber};
        }
        let initialModel = currentSignRequestParams;
        let favoriteSignRequestParams = null;
        if (!isParaph) {
            try {
                const rawFavorite = sessionStorage.getItem("favoriteSignRequestParams");
                favoriteSignRequestParams = rawFavorite ? JSON.parse(rawFavorite) : null;
            } catch (error) {
                console.debug("Unable to parse favorite sign request params", error);
            }
        }
        if (!isParaph && favoriteSignRequestParams == null) {
            const defaultSignatureParams = JSON.parse(sessionStorage.getItem("defaultSignatureParams") || "null");
            if (defaultSignatureParams != null) {
                initialModel = {...defaultSignatureParams};
                if (currentSignRequestParams != null) {
                    initialModel.xPos = currentSignRequestParams.xPos;
                    initialModel.yPos = currentSignRequestParams.yPos;
                }
                for (const key of ["addWatermark", "addExtra", "extraOnTop", "extraType", "extraName", "extraDate", "addImage"]) {
                    const storedValue = localStorage.getItem(key);
                    if (storedValue != null) {
                        initialModel[key] = storedValue === "true";
                    }
                }
                if (localStorage.getItem("extraText") === "false") {
                    initialModel.extraText = "";
                }
            }
        }
        if (favoriteSignRequestParams != null) {
            initialModel = { ...favoriteSignRequestParams };
            if (currentSignRequestParams != null) {
                initialModel.xPos = currentSignRequestParams.xPos;
                initialModel.yPos = currentSignRequestParams.yPos;
            }
        }
        const normalizedSignImageNumber = Number.parseInt(signImageNumber, 10);
        if (Number.isFinite(normalizedSignImageNumber) && normalizedSignImageNumber >= 0) {
            initialModel = {
                ...(initialModel ?? {}),
                signImageNumber: normalizedSignImageNumber
            };
        }
        return initialModel;
    }

    removeSign(srpId, id) {
        if(srpId != null) {
            this.currentSignRequestParamses[srpId].ready = false;
        }
        this.signRequestParamses.delete(id);
        if(this.signsList.includes(id)) {
            this.signsList.splice(this.signsList.indexOf(id), 1);
        }
        if(this.signsList.length === 0) {
            document.getElementById('es-id-add-sign-button')?.removeAttribute('disabled');
            document.getElementById('es-id-add-sign-button')?.removeAttribute('aria-disabled');
        }
        // Ne pas modifier l'état des étapes si c'est un spot qui est supprimé.
        if(id === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            return;
        }
        if(this.signRequestParamses.size === 0) {
            const addSignButton = document.getElementById("es-id-add-sign-button");
            addSignButton?.classList.remove("d-none");
            addSignButton?.classList.add("pulse-success");
            document.getElementById("es-id-signature-panel-submit")?.classList.remove("pulse-success");
            this.focusWhenVisible("#es-id-add-sign-button");
            document.getElementById('es-id-add-sign-button')?.removeAttribute('disabled');
            document.getElementById('es-id-add-sign-button')?.removeAttribute('aria-disabled');
            this.enableForwardButton();
        }
        this.refreshSteps();
        this.syncAddSignButtonState();
        this.fireEvent("signPlacementChanged", []);
        this.scheduleDraftSave();
    }

    onSpotSaved(spotData) {
        this.fireEvent("spotSaved", [spotData]);
    }

    onSpotDeleted(spotId) {
        this.fireEvent("spotDeleted", [spotId]);
    }

    updateScales(scale) {
        console.info("update sign scale from " + this.currentScale + " to " + scale);
        this.currentScale = scale;
        this.signRequestParamses.forEach(function (signRequestParams){
            signRequestParams.updateScale(scale);
        });
    }

    lockSigns() {
        this.signRequestParamses.forEach(function (signRequestParams){
            signRequestParams.lock();
        });
        this.syncAddSignButtonState();
    }

    scheduleDraftSave() {
        if (this.signType === "form" || this.draftRestoreInProgress || this.draftSaveScheduled || this.signRequestId == null) {
            return;
        }
        this.draftSaveScheduled = true;
        queueMicrotask(() => {
            this.draftSaveScheduled = false;
            const draft = this.buildDraftSignRequestParams();
            this.draftSavePromise = this.draftSavePromise
                .catch(() => {})
                .then(() => this.saveDraftSignRequestParams(draft));
            this.draftSavePromise.catch(error => console.error("Unable to save signature draft", error));
        });
    }

    buildDraftSignRequestParams() {
        const placements = Array.from(this.signRequestParamses.values())
            .filter(signRequestParams => signRequestParams.id !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT);
        return placements.map(signRequestParams => this.buildSignRequestParamsSnapshot(signRequestParams));
    }

    copySignPlacement(signRequestParams) {
        if (signRequestParams.id === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT
                || signRequestParams.signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.PARAPHE) {
            return false;
        }
        this.placementClipboard = {
            ...this.buildSignRequestParamsSnapshot(signRequestParams),
            pdSignatureFieldName: null
        };
        return true;
    }

    pasteSignPlacement() {
        if (this.placementClipboard == null) {
            return false;
        }
        this.fireEvent("pastePlacement", [{...this.placementClipboard}]);
        return true;
    }

    handlePasteKeydown(e) {
        const activeElement = document.activeElement;
        if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey || e.repeat
                || e.key?.toLowerCase() !== "v"
                || activeElement?.closest("input, textarea, select, [contenteditable], .modal")
                || document.querySelector(".modal.show")
                || window.getSelection()?.toString()) {
            return false;
        }
        if (!this.pasteSignPlacement()) {
            return false;
        }
        e.preventDefault();
        return true;
    }

    duplicateSignPlacement(signRequestParams) {
        if (this.copySignPlacement(signRequestParams)) {
            this.pasteSignPlacement();
        }
    }

    buildSignRequestParamsSnapshot(signRequestParams) {
        signRequestParams.synchronizePositionWithRenderedCross?.();
        const signScale = Number.isFinite(Number.parseFloat(signRequestParams.signScale))
            && Number.parseFloat(signRequestParams.signScale) > 0
            ? Number.parseFloat(signRequestParams.signScale)
            : 1;
        return {
            signPageNumber: Number.parseInt(signRequestParams.signPageNumber, 10) || 1,
            signWidth: Math.max(1, Math.round(signRequestParams.signWidth / signScale)),
            signHeight: Math.max(1, Math.round(signRequestParams.signHeight / signScale)),
            xPos: Math.max(0, Math.round(signRequestParams.xPos || 0)),
            yPos: Math.max(0, Math.round(signRequestParams.yPos || 0)),
            signImageNumber: Number.parseInt(signRequestParams.signImageNumber, 10) || 0,
            pdSignatureFieldName: signRequestParams.pdSignatureFieldName ?? null,
            signScale: signScale,
            extraText: signRequestParams.extraText ?? "",
            isExtraText: Boolean(signRequestParams.isExtraText),
            addWatermark: Boolean(signRequestParams.addWatermark),
            allPages: Boolean(signRequestParams.allPages),
            addImage: Boolean(signRequestParams.addImage),
            addExtra: Boolean(signRequestParams.addExtra),
            extraType: Boolean(signRequestParams.extraType),
            extraName: Boolean(signRequestParams.extraName),
            extraDate: Boolean(signRequestParams.extraDate),
            extraOnTop: signRequestParams.extraOnTop == null || Boolean(signRequestParams.extraOnTop),
            textPart: signRequestParams.textPart ?? null,
            red: Number.parseInt(signRequestParams.red, 10) || 0,
            green: Number.parseInt(signRequestParams.green, 10) || 0,
            blue: Number.parseInt(signRequestParams.blue, 10) || 0,
            fontSize: Number.parseInt(signRequestParams.fontSize, 10) || 16,
            strokeWidth: signRequestParams.strokeWidth ?? null
        };
    }

    async saveDraftSignRequestParams(draftSignRequestParams) {
        const profilePath = document.body.dataset.esupSignrequestProfilePath || "user";
        const csrfHeader = this.csrf?.headerName || "X-CSRF-TOKEN";
        const response = await fetch(`/${profilePath}/signrequests/${this.signRequestId}/draft`, {
            method: "PUT",
            credentials: "same-origin",
            headers: {
                [csrfHeader]: this.csrf?.token ?? "",
                "Accept": "application/json",
                "Content-Type": "application/json"
            },
            body: JSON.stringify(draftSignRequestParams)
        });
        if (!response.ok) {
            throw new Error(`Unable to save signature draft: HTTP ${response.status}`);
        }
    }

    setDraftRestoreInProgress(draftRestoreInProgress) {
        this.draftRestoreInProgress = Boolean(draftRestoreInProgress);
    }

    selectSignPlacement(selectedSignRequestParams) {
        this.signRequestParamses.forEach(signRequestParams => {
            if (signRequestParams !== selectedSignRequestParams) {
                signRequestParams.lock();
            }
        });
    }

    disableForwardButton() {
        if (this.forwardButton != null) {
            this.forwardButton.classList.add("disabled");
            this.forwardButton.setAttribute("aria-disabled", "true");
            this.forwardButtonWrapper?.setAttribute("title", this.forwardButtonWrapper.getAttribute("data-disabled-title") ?? "");
        }
    }

    enableForwardButton() {
        if (this.forwardButton != null) {
            this.forwardButton.classList.remove("disabled");
            this.forwardButton.removeAttribute("aria-disabled");
            this.forwardButtonWrapper?.removeAttribute("title");
        }
    }

    popUserUi() {
        if (this.isOtpViewer) {
            return;
        }
        if (this.userUI == null && window.userUi != null) {
            this.userUI = window.userUi;
        }
        if (this.userUI == null) {
            this.userUI = new UserUi(undefined, undefined, undefined, undefined, undefined, this.signatureUiConfig);
        }
        window.userUi = this.userUI;
        bootstrap.Modal.getOrCreateInstance(document.getElementById("es-id-add-sign-image")).show();
    }

    requiresSignatureImageSelection(placementKind) {
        return placementKind === 'signature' && (this.isOtp || this.signatureStepRequested);
    }

    async addSign(page, restore, signImageNumber, forceSignNumber, placementKind = null, restoredSignRequestParams = null) {
        signImageNumber = this.normalizeSignImageNumber(signImageNumber);
        if (restoredSignRequestParams == null && this.requiresSignatureImageSelection(placementKind)) {
            const selection = await this.waitForOtpSelection();
            if (this.signatureStepRequested) {
                this.signatureStepRequested = false;
            }
            const selectedSignImageNumber = selection?.selectedSignImageNumber != null ? parseInt(selection.selectedSignImageNumber, 10) : null;
            if (selectedSignImageNumber == null || Number.isNaN(selectedSignImageNumber)) {
                this.refreshSteps?.();
                return;
            }
            this.applyUserSignatureState(selection);
            signImageNumber = selectedSignImageNumber;
        }
        if (placementKind === 'signature') {
            const availableSignImageNumber = this.resolveAvailableSignImageNumber(signImageNumber);
            if (availableSignImageNumber !== signImageNumber) {
                console.warn("L'image de signature enregistrée n'est plus disponible, utilisation d'une image de remplacement", {
                    signImageNumber,
                    fallbackSignImageNumber: availableSignImageNumber
                });
                signImageNumber = availableSignImageNumber;
            }
            if (restoredSignRequestParams != null && signImageNumber != null) {
                restoredSignRequestParams = {
                    ...restoredSignRequestParams,
                    signImageNumber
                };
            }
        }
        if (placementKind === 'signature' && (!Number.isFinite(signImageNumber) || signImageNumber < 0)) {
            console.error("Insertion de signature annulée : aucune image de signature valide", {
                signImageNumber,
                availableImages: this.signImages?.length ?? 0
            });
            return null;
        }
        const isSpot = signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT;
        const isParaph = signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.PARAPHE;
        const isVisaPlacement = this.signType === "visa" && signImageNumber != null && signImageNumber >= 0 && !isParaph;
        if (!isSpot && !isParaph) {
            this.prepareVisualPlacement();
        }
        const id = signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT ? SPECIAL_SIGN_IMAGE_NUMBERS.SPOT : this.id;
        const currentSignRequestParams = this.getPendingCurrentSignRequestParams(forceSignNumber, signImageNumber, isParaph);
        const initialSignRequestParamsModel = restoredSignRequestParams
            ?? (signImageNumber == null ? null : this.buildInitialSignRequestParamsModel(currentSignRequestParams, signImageNumber, isParaph));
        let signRequestParams = null;

        if (signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
            signRequestParams = new SignRequestParams(this.isOtp, null, id, this.currentScale, page, this.userName, this.authUserName, false, false, false, false, null, false, signImageNumber, this.scrollTop, this.csrf, this.signType, this.signatureUiConfig, this.signRequestId);
            signRequestParams.changeSignSize({
                w: signRequestParams.originalWidth,
                h: signRequestParams.originalHeight
            });
        } else if (signImageNumber != null && signImageNumber >= 0) {
            if (!isParaph && this.isSingleSignatureLimited() && this.signsList.length > 0) {
                alert("Impossible d'ajouter plusieurs signatures sur cette étape");
                return;
            }
            signRequestParams = new SignRequestParams(this.isOtp, initialSignRequestParamsModel, id, this.currentScale, isParaph ? 1 : page, this.userName, this.authUserName, restore, true, isVisaPlacement, this.isOtp, this.phone, false, this.signImages, this.scrollTop, this.csrf, this.signType, this.signatureUiConfig, this.signRequestId, restoredSignRequestParams);
            if (!isParaph) {
                this.setSingleSignInsertionState(id, isParaph);
            }
        } else {
            if (!this.canAddAnnotations()) {
                alert("Impossible d'ajouter des annotations sur cette étape");
                return;
            }
            let annotationParamsModel = initialSignRequestParamsModel;
            if (signImageNumber < 0) {
                annotationParamsModel = {...initialSignRequestParamsModel, signImageNumber};
            }
            signRequestParams = new SignRequestParams(this.isOtp, annotationParamsModel, id, this.currentScale, page, this.userName, this.authUserName, false, false, false, this.isOtp, this.phone, false, null, this.scrollTop, this.csrf, this.signType, this.signatureUiConfig, this.signRequestId);
            if (restoredSignRequestParams == null && signImageNumber >= -4 && signImageNumber <= -1) {
                signRequestParams.signScale /= 2;
            }
        }

        this.id++;
        if (!isSpot && typeof signRequestParams.hideDuringInitialPlacement === "function") {
            signRequestParams.hideDuringInitialPlacement();
        }

        try {
            this.signRequestParamses.set(id, signRequestParams);
            this.applySpecialSignImageNumbers(signRequestParams);
            this.bindSignRequestParamsEvents(signRequestParams, id, signImageNumber, isParaph);
            this.syncAddSignButtonState();

            if (signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.SPOT
                && currentSignRequestParams == null
                && typeof signRequestParams.centerOnCurrentViewport === "function") {
                signRequestParams.centerOnCurrentViewport();
                window.requestAnimationFrame?.(() => {
                    signRequestParams.synchronizePositionWithRenderedCross?.();
                    signRequestParams.refreshVisualState?.();
                });
            }

            if (signImageNumber != null && signImageNumber !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT) {
                let placementSignImageNumber = signImageNumber;
                if (isVisaPlacement && restoredSignRequestParams == null) {
                    placementSignImageNumber = this.signatureUiConfig?.visaSignatureParams?.signImageNumber ?? signImageNumber;
                }
                await signRequestParams.changeSignImage(placementSignImageNumber);
                if (!restore && typeof signRequestParams.syncExtraLayoutFromState === "function") {
                    signRequestParams.syncExtraLayoutFromState();
                }
                if (currentSignRequestParams == null && restoredSignRequestParams == null && typeof signRequestParams.centerOnCurrentViewport === "function") {
                    signRequestParams.centerOnCurrentViewport();
                }
            }
        } finally {
            signRequestParams.showAfterInitialPlacement?.();
        }

        if (!isSpot && !isParaph) {
            this.refreshSteps();
            this.syncAddSignButtonState();
        }
        return signRequestParams;
    }

    addCheckImage(page) {
        this.addSign(page, false, -1, null, 'annotation');
    }

    addTimesImage(page) {
        this.addSign(page, false, -2, null, 'annotation');
    }

    addCircleImage(page) {
        this.addSign(page, false, -3, null, 'annotation');
    }

    addMinusImage(page) {
        this.addSign(page, false, -4, null, 'annotation');
    }

    async addText(page, restoredSignRequestParams = null) {
        let signRequestParams = await this.addSign(page, false, null, null, 'annotation', restoredSignRequestParams);
        if(signRequestParams != null) {
            signRequestParams.turnToText(restoredSignRequestParams);
            signRequestParams.cross.style.backgroundImage = "";
            signRequestParams.changeSignSize(null);
            if (restoredSignRequestParams == null) {
                signRequestParams.textareaPart.focus();
            }
        }
        return signRequestParams;
    }

    getBrowserZoom() {
        return window.devicePixelRatio || 1;
    }

    getActiveSigns() {
        return Array.from(this.signRequestParamses.values()).filter(signRequestParams => {
            const signImageNumber = signRequestParams?.signImageNumber == null
                ? null
                : Number.parseInt(signRequestParams.signImageNumber, 10);
            return signRequestParams != null
                && signRequestParams.isSign
                && signImageNumber != null
                && signImageNumber >= 0
                && signImageNumber !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT;
        });
    }

    hasStartedSignaturePlacement() {
        if (Array.isArray(this.signsList) && this.signsList.length > 0) {
            return true;
        }
        return this.getActiveSigns().length > 0;
    }

    getPlacedSignatureCount() {
        if (this.hasCurrentStepSignSpots()) {
            return this.currentSignRequestParamses.filter(signRequestParams => signRequestParams.ready === true).length;
        }
        return this.getActiveSigns().length;
    }

    focusSignPlacement(id) {
        const signRequestParams = this.signRequestParamses.get(id);
        const element = signRequestParams?.cross;
        const workspace = this.getScrollContainer();
        if (element == null || workspace == null) {
            return false;
        }
        signRequestParams.activatePlacement?.();
        if (!element.hasAttribute('tabindex')) {
            element.setAttribute('tabindex', '-1');
        }
        const elementRect = element.getBoundingClientRect();
        const workspaceRect = workspace.getBoundingClientRect();
        const centeredTop = workspace.scrollTop
            + elementRect.top
            - workspaceRect.top
            - (workspace.clientHeight - elementRect.height) / 2;
        workspace.scrollTo({
            top: Math.max(0, centeredTop),
            behavior: 'smooth'
        });
        element.focus({preventScroll: true});
        return true;
    }

    deleteSignPlacement(id) {
        const signRequestParams = this.signRequestParamses.get(id);
        if (typeof signRequestParams?.deletePlacement !== 'function') {
            return false;
        }
        signRequestParams.deletePlacement();
        return true;
    }

    getSignaturePlacementLimit() {
        if (this.hasCurrentStepSignSpots()) {
            return this.currentSignRequestParamses.length;
        }
        return this.currentStepMultiSign === false ? 1 : null;
    }

    syncAddSignButtonState() {
        const addSignButton = document.getElementById("es-id-add-sign-button");
        if (addSignButton == null) {
            return;
        }
        const count = this.getPlacedSignatureCount();
        const limit = this.getSignaturePlacementLimit();
        const hasSignSpots = this.hasCurrentStepSignSpots();
        const maximumReached = !hasSignSpots && limit != null && count >= limit;
        addSignButton.classList.toggle("btn-light", maximumReached);
        addSignButton.classList.toggle("btn-outline-primary", !maximumReached);
        const label = addSignButton.querySelector(".es-add-sign-button-label")?.textContent.trim() ?? "";
        const countBadge = document.getElementById("es-id-add-sign-button-count");
        countBadge?.classList.toggle("badge-success", hasSignSpots && count === limit);
        countBadge?.classList.toggle("bg-secondary", hasSignSpots && count !== limit);
        countBadge?.classList.toggle("d-none", !hasSignSpots);
        const countLabel = countBadge?.querySelector(".es-add-sign-count");
        if (countLabel != null) {
            countLabel.textContent = "";
            if (hasSignSpots) {
                countLabel.textContent = `${count}/${limit}`;
            }
        }
        let accessibleLabel = label;
        if (hasSignSpots) {
            accessibleLabel = `${label}. ${count}/${limit} ${countBadge?.querySelector(".visually-hidden")?.textContent.trim() ?? ""}`;
        }
        addSignButton.setAttribute("aria-label", accessibleLabel);
    }

    hasPendingSignaturePlacement() {
        const activeSigns = this.getActiveSigns();

        if (activeSigns.length === 0) {
            return false;
        }

        if (this.hasInvalidSignaturePlacement()) {
            return false;
        }

        return this.findUnfilledSignatureSlot() === -1;
    }

    findUnfilledSignatureSlot() {
        return this.currentSignRequestParamses.findIndex(signRequestParams => signRequestParams.ready !== true);
    }

    hasInvalidSignaturePlacement() {
        return this.getActiveSigns().some(signRequestParams => signRequestParams.inside === false);
    }

    requestSignatureStep() {
        this.signatureStepRequested = true;
        this.syncAddSignButtonState();
    }

    clearRequestedSignatureStep() {
        this.signatureStepRequested = false;
    }

    refreshSteps() {
        this.syncAddSignButtonState();
    }

    goStep1() {
        this.syncAddSignButtonState();
    }

    goStep2({singleVisibleStep = false} = {}) {
        this.syncAddSignButtonState();
    }

    destroy() {
        this.abortController.abort();
        document.removeEventListener('userSignatureUpdated', this.userSignatureUpdatedHandler);
        document.removeEventListener('userSignatureDeleted', this.userSignatureDeletedHandler);
    }

}
