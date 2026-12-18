import {setStyles} from "../../utils/DomGeometry.js?version=@resource.version@";
import {initPersonalProperties} from "./UserPersonalProperties.js?version=@resource.version@";
import {htmx} from "../../utils/Htmx.js?version=@resource.version@";
import {UserSignaturePad} from "./UserSignaturePad.js?version=@resource.version@";
import {UserSignatureCrop} from "./UserSignatureCrop.js?version=@resource.version@";
import {SignRequestParams} from "../../../prototypes/SignRequestParams.js?version=@resource.version@";
import {attachDirtyIndicator} from "../DirtyIndicator.js?version=@resource.version@";
import {SignatureImageResolver} from "../signrequests/SignatureImageResolver.js?version=@resource.version@";

export class UserUi {

    constructor(userName, signRequestParams, signImages, userType, defaultSignImageNumber, signatureUiConfig = null) {
        console.log('Starting user UI');
        this.previewSignRequestParamsId = "user-preview";
        this.userName = userName;
        this.signImages = signImages;
        this.userType = userType;
        this.defaultSignImageNumber = defaultSignImageNumber;
        this.signatureUiConfig = signatureUiConfig;
        this.emailAlertFrequencySelect = document.getElementById("es-id-email-alert-frequency-id");
        this.emailAlertDay = document.getElementById("es-id-email-alert-day-div");
        this.emailAlertHour = document.getElementById("es-id-email-alert-hour-div");
        this.userSignaturePad = new UserSignaturePad("es-id-canvas", 1, 4);
        this.userSignatureCrop = new UserSignatureCrop();
        this.saveSignRequestParams = signRequestParams == null;
        this.dirtyIndicator = null;
        this.cardDirtyIndicators = [];
        this.checkAlertFrequency();
        this.signRequestParamsDefault = signRequestParams;
        this.signRequestParamsStorageKeys = [
            "addWatermark",
            "addExtra",
            "extraOnTop",
            "extraType",
            "extraName",
            "extraDate",
            "extraText",
            "addImage",
            "zoom",
            "signNumber"
        ];
        if(signRequestParams == null) {
            this.signRequestParamsDefault = {
                "addWatermark": null,
                "extraText": "",
                "addExtra": true,
                "extraOnTop": true,
                "extraType": null,
                "extraName": null,
                "extraDate": null,
                "isExtraText": null,
                "signImageNumber": 0
            };
        }
        this.toggleSaveSignRequest();
        this.initListeners();
    }

    initListeners() {
        initPersonalProperties();
        if (!document.getElementById('es-settings-workspace')) document.getElementById("saveButton")?.addEventListener('click', () => this.save());
        document.addEventListener('resetUserSignatureModal', e => this.resetSignatureModal(e));
        document.addEventListener('uiMeLoaded', e => this.applyUiMe(e.detail));
        this.initDirtyIndicatorWhenReady();

        this.userSignatureCrop.addEventListener("started", () => this.userSignaturePad.clear());
        document.querySelectorAll('#sign-div, #sign-pad').forEach(element => {
            element.addEventListener('shown.bs.collapse', () => this.refreshSignaturePadLayout());
        });
        document.getElementById("es-id-add-sign-image")?.addEventListener('shown.bs.modal', () => this.refreshSignaturePadLayout());
        document.getElementById('es-id-draw-tab')?.addEventListener('shown.bs.tab', () => {
            this.refreshImportedSignaturePreview();
            this.refreshSignaturePadLayout();
        });
        this.userSignatureCrop.addEventListener('updated', () => this.refreshImportedSignaturePreview());
        document.getElementById('es-id-reset-upload')?.addEventListener('click', () => {
            document.getElementById('es-id-erase')?.click();
            document.getElementById('es-id-vanilla-upload')?.focus();
        });
        this.emailAlertFrequencySelect?.addEventListener("change", () => this.checkAlertFrequency());
        UserUi.signatureListeners?.abort();
        UserUi.signatureListeners = new AbortController();
        document.addEventListener('click', e => {
            const button = e.target.closest('[id^="deleteSign_"]');
            if (button != null) this.handleDeleteSign(e, button);
        }, {signal: UserUi.signatureListeners.signal});
        document.querySelectorAll("input[name='saveSignRequestParams']").forEach(input => {
            input.addEventListener("change", () => this.toggleSaveSignRequest());
        });
        document.getElementById("es-id-sign-request-params-clean")?.addEventListener("click", () => this.clearLocalStorage())
        this.applyUiMe(this.readSessionJson('uiMe'));
    }

    initDirtyIndicatorWhenReady() {
        if (document.documentElement.dataset.globalUiReady === 'true') {
            queueMicrotask(() => this.initDirtyIndicator());
            return;
        }

        document.addEventListener('globalUiReady', () => this.initDirtyIndicator(), {once: true});
    }

    initDirtyIndicator() {
        if (this.dirtyIndicator != null) {
            return;
        }

        const form = document.getElementById('es-id-user-params-form');
        const saveButton = document.getElementById('es-settings-save') || document.getElementById('saveButton');

        if (!form || !saveButton) {
            return;
        }

        form.querySelectorAll('[data-settings-preferences-save]').forEach(button => {
            const card = button.closest('.es-section');
            const extraInputs = [];
            const extraStateProviders = [];
            if (button.id === 'es-settings-signature-save') {
                extraStateProviders.push(() => this.userSignaturePad.hasPendingDirtyState());
            }
            if (button.id === 'es-settings-signature-parameters-save') {
                const params = document.getElementById('es-id-sign-request-params');
                if (params) {
                    extraInputs.push(params);
                    extraStateProviders.push(() => params.value);
                }
            }
            this.cardDirtyIndicators.push(attachDirtyIndicator({
                form: card,
                saveButton: button,
                extraInputs,
                extraStateProviders,
                markCleanOnSubmit: false,
                onDirtyChange: dirty => {
                    const value = String(dirty);
                    if (button.dataset.settingsDirty !== value) button.dataset.settingsDirty = value;
                }
            }));
        });

        this.dirtyIndicator = attachDirtyIndicator({
            form,
            markCleanOnSubmit: form.closest('#es-settings-workspace') == null,
            saveButton: document.getElementById('es-settings-save-icon') || saveButton,
            extraInputs: [
                document.getElementById('es-id-sign-image-base64'),
                document.getElementById('es-id-sign-request-params')
            ].filter(Boolean),
            extraStateProviders: [
                () => this.userSignaturePad.hasPendingDirtyState()
            ]
        });
    }

    markSettingsClean() {
        this.cardDirtyIndicators.forEach(indicator => indicator.markClean());
        this.dirtyIndicator?.markClean();
    }

    readSessionJson(key) {
        try {
            const rawValue = sessionStorage.getItem(key);
            return rawValue ? JSON.parse(rawValue) : null;
        } catch (e) {
            console.debug('Unable to parse session UI payload', key, e);
            return null;
        }
    }

    handleDeleteSign(e, button = e.currentTarget) {
        e.preventDefault();
        const signId = button.getAttribute("data-es-id");
        esupDialog.confirm({
            dialogType: 'delete',
            message: document.getElementById('es-settings-panel-preferences')?.dataset.deleteSignatureMessage || globalThis.esupMessage('settings.operation.confirmSignatureDelete'),
            callback: result => {
                if (result) {
                    const form = document.getElementById('deleteForm-' + signId);
                    if (form.closest('#es-settings-workspace')) form.requestSubmit();
                    else form.requestSubmit();
                }
            }
        });
    }

    applyUiMe(me) {
        if (me?.user == null) {
            return;
        }
        this.userType = me.user.userType?.toLowerCase() === 'external' ? 'otp' : 'user';
        this.defaultSignImageNumber = me.user.defaultSignImageNumber;
        for (const id of ['es-id-user-settings-signatures-body', 'es-id-user-settings-delete-sign-forms', 'es-id-user-settings-current-keystore']) {
            const target = document.getElementById(id);
            if (target != null && me.fragments?.[id] != null) {
                target.querySelectorAll('.carousel').forEach(carousel => window.bootstrap?.Carousel?.getInstance(carousel)?.dispose());
                htmx.swap({sourceElement: target, target, text: me.fragments[id], swap: 'innerHTML'});
            }
        }
    }

    resolveSpecialSignImageNumbers() {
        const signImages = Array.isArray(this.signImages) ? this.signImages : [];
        if (signImages.length === 0) {
            return {
                generatedSignImageNumber: null,
                parapheSignImageNumber: null
            };
        }

        const uiMe = this.readSessionJson('uiMe');
        const userImageIds = Array.isArray(uiMe?.userImagesIds) ? uiMe.userImagesIds : null;
        if (userImageIds != null) {
            const generatedSignImageNumber = signImages.length > userImageIds.length
                ? userImageIds.length
                : null;
            return {
                generatedSignImageNumber,
                parapheSignImageNumber: generatedSignImageNumber != null && signImages.length > generatedSignImageNumber + 1
                    ? generatedSignImageNumber + 1
                    : null
            };
        }

        if (signImages.length === 1) {
            return {
                generatedSignImageNumber: 0,
                parapheSignImageNumber: null
            };
        }

        return {
            generatedSignImageNumber: signImages.length - 2,
            parapheSignImageNumber: signImages.length - 1
        };
    }

    getSelectableSignImageNumbers() {
        return SignatureImageResolver.getSelectableSignImageNumbers(
            this.signImages,
            this.resolveSpecialSignImageNumbers()
        );
    }

    resolveSelectableSignImageNumber(signImageNumber) {
        const selectableSignImageNumbers = this.getSelectableSignImageNumbers();
        const normalizedSignImageNumber = Number.parseInt(signImageNumber, 10);
        if (Number.isFinite(normalizedSignImageNumber)) {
            const {
                requestedSignImageNumber,
                resolvedImageNumber
            } = SignatureImageResolver.resolveImageRequest(
                normalizedSignImageNumber,
                this.signImages,
                this.resolveSpecialSignImageNumbers()
            );
            if (selectableSignImageNumbers.includes(requestedSignImageNumber)
                && Array.isArray(this.signImages)
                && this.signImages[resolvedImageNumber] != null) {
                return requestedSignImageNumber;
            }
        }
        return selectableSignImageNumbers[0] ?? null;
    }

    clearSignRequestParamsLocalStorage() {
        this.signRequestParamsStorageKeys.forEach(key => localStorage.removeItem(key));
    }

    teardownSignRequestParamsPreview() {
        this.signRequestParams?.destroy();

        const previewId = this.signRequestParams?.id ?? this.previewSignRequestParamsId;
        document.querySelectorAll(`#es-id-cross_${previewId}, #es-id-canvas_${previewId}, #es-id-cross-tools_${previewId}, #es-id-extra-tools_${previewId}, #es-id-display-more-tools_${previewId}, #es-id-pdf .es-cross[data-user-signature-preview='true'], #es-id-pdf > input[data-user-signature-preview='true']`).forEach(element => element.remove());
        this.signRequestParams = null;
    }

    initializeSignRequestParamsPreviewStorage(previewParams, signImageNumber) {
        const resolvedPreviewParams = previewParams ?? {};
        const hasExtraText = String(resolvedPreviewParams.extraText ?? '') !== '';
        const previewSignScale = this.computePreviewSignScale(resolvedPreviewParams);
        const previewStorage = {
            addWatermark: resolvedPreviewParams.addWatermark === true,
            addExtra: resolvedPreviewParams.addExtra === true,
            extraOnTop: resolvedPreviewParams.extraOnTop !== false,
            extraType: resolvedPreviewParams.extraType === true,
            extraName: resolvedPreviewParams.extraName === true,
            extraDate: resolvedPreviewParams.extraDate === true,
            extraText: hasExtraText,
            addImage: true
        };

        Object.entries(previewStorage).forEach(([key, value]) => {
            localStorage.setItem(key, JSON.stringify(value));
        });
        localStorage.setItem('zoom', String(previewSignScale));

        const resolvedSignImageNumber = this.resolveSelectableSignImageNumber(signImageNumber);
        if (resolvedSignImageNumber != null) {
            localStorage.setItem('signNumber', String(resolvedSignImageNumber));
        } else {
            localStorage.removeItem('signNumber');
        }
    }

    applySignRequestParamsPreviewText(previewParams) {
        if (this.signRequestParams == null) {
            return;
        }

        const extraText = String(previewParams?.extraText ?? '');
        if (extraText === '') {
            return;
        }

        const textarea = document.getElementById("es-id-text-extra_" + this.signRequestParams.id);
        if (textarea == null) {
            return;
        }

        this.signRequestParams.savedText = extraText;
        this.signRequestParams.extraText = extraText;
        this.signRequestParams.isExtraText = false;
        textarea.value = extraText;
        textarea.dispatchEvent(new Event("input", {bubbles: true}));
    }

    computePreviewSignScale(previewParams) {
        const explicitScale = Number.parseFloat(previewParams?.signScale);
        if (Number.isFinite(explicitScale) && explicitScale > 0) {
            return explicitScale;
        }

        const width = Number.parseFloat(previewParams?.signWidth);
        const height = Number.parseFloat(previewParams?.signHeight);
        let computedScale = null;

        if (previewParams?.addExtra === true && previewParams?.extraOnTop === false) {
            computedScale = height / 100;
        } else {
            computedScale = width / 200;
        }

        return Number.isFinite(computedScale) && computedScale > 0 ? computedScale : 1;
    }

    closePreviewExtraTools() {
        const signRequestParams = this.signRequestParams;
        if (signRequestParams?.id == null) {
            return;
        }

        this.applySignRequestParamsPreviewChrome();
        if (signRequestParams.cross?.classList.contains("es-placement-resizable")) {
            try {
                placementInteractions.resize(signRequestParams.cross, "enable");
            } catch (e) {
                console.debug('Unable to re-enable preview resizing', e);
            }
        }
    }

    bindSignRequestParamsPreviewUi() {
        const signRequestParams = this.signRequestParams;
        if (signRequestParams?.id == null) {
            return;
        }

        this.applySignRequestParamsPreviewChrome();
    }

    applySignRequestParamsPreviewChrome() {
        const signRequestParams = this.signRequestParams;
        if (signRequestParams?.id == null) {
            return;
        }

        signRequestParams.keepExtraToolsVisible = true;
        const previewId = signRequestParams.id;
        setStyles(document.getElementById("es-id-default-tools_" + previewId), {display: "none"});
        const extraTools = document.getElementById("es-id-extra-tools_" + previewId);
        extraTools?.classList.remove("d-none");
        setStyles(extraTools, {left: "auto", right: "30px", top: "40px", width: "max-content"});
    }

    recenterSignRequestParamsPreview() {
        if (typeof this.signRequestParams?.centerOnCurrentViewport !== 'function') {
            return;
        }
        requestAnimationFrame(() => {
            requestAnimationFrame(() => {
                this.signRequestParams?.centerOnCurrentViewport();
            });
        });
    }

    buildSerializableSignRequestParams() {
        const params = this.signRequestParams ?? this.signRequestParamsDefault ?? {};
        return {
            pdSignatureFieldName: params.pdSignatureFieldName ?? null,
            signImageNumber: Number.isFinite(Number.parseInt(params.signImageNumber, 10)) ? Number.parseInt(params.signImageNumber, 10) : 0,
            signPageNumber: Number.isFinite(Number.parseInt(params.signPageNumber, 10)) ? Number.parseInt(params.signPageNumber, 10) : 1,
            signDocumentNumber: Number.isFinite(Number.parseInt(params.signDocumentNumber, 10)) ? Number.parseInt(params.signDocumentNumber, 10) : 0,
            signWidth: Number.isFinite(Number.parseInt(params.signWidth, 10)) ? Number.parseInt(params.signWidth, 10) : 200,
            signHeight: Number.isFinite(Number.parseInt(params.signHeight, 10)) ? Number.parseInt(params.signHeight, 10) : 100,
            xPos: 0,
            yPos: 0,
            rotate: Number.isFinite(Number.parseInt(params.rotate, 10)) ? Number.parseInt(params.rotate, 10) : 0,
            extraText: String(params.extraText ?? ''),
            isExtraText: params.isExtraText === true,
            addWatermark: params.addWatermark === true,
            allPages: params.allPages === true,
            addImage: params.addImage !== false,
            addExtra: params.addExtra === true,
            extraType: params.extraType === true,
            extraName: params.extraName === true,
            extraDate: params.extraDate === true,
            extraOnTop: params.extraOnTop !== false,
            textPart: params.textPart ?? null,
            signScale: Number.isFinite(Number.parseFloat(params.signScale)) ? Number.parseFloat(params.signScale) : 1,
            red: Number.isFinite(Number.parseInt(params.red, 10)) ? Number.parseInt(params.red, 10) : 0,
            green: Number.isFinite(Number.parseInt(params.green, 10)) ? Number.parseInt(params.green, 10) : 0,
            blue: Number.isFinite(Number.parseInt(params.blue, 10)) ? Number.parseInt(params.blue, 10) : 0,
            fontSize: Number.isFinite(Number.parseInt(params.fontSize, 10)) ? Number.parseInt(params.fontSize, 10) : 16,
            recipientId: params.recipientId ?? null
        };
    }

    enableSignRequestParams() {
        this.teardownSignRequestParamsPreview();

        const previewParams = this.signRequestParamsDefault ?? {};
        const normalizedPreviewParams = {
            ...previewParams,
            signScale: this.computePreviewSignScale(previewParams)
        };
        const initialSignImageNumber = Number.parseInt(normalizedPreviewParams?.signImageNumber, 10);
        const requestedSignImageNumber = Number.isFinite(initialSignImageNumber)
            ? initialSignImageNumber
            : this.defaultSignImageNumber;
        const fallbackSignImageNumber = this.resolveSelectableSignImageNumber(requestedSignImageNumber);
        this.initializeSignRequestParamsPreviewStorage(normalizedPreviewParams, fallbackSignImageNumber);

        this.signRequestParams = new SignRequestParams(
            this.userType === 'otp',
            null,
            this.previewSignRequestParamsId,
            2,
            1,
            this.userName,
            this.userName,
            true,
            true,
            false,
            false,
            null,
            false,
            this.signImages,
            0,
            undefined,
            undefined,
            this.signatureUiConfig
        );
        this.signRequestParams.cross?.setAttribute("data-user-signature-preview", "true");
        this.signRequestParams.canvas?.setAttribute("data-user-signature-preview", "true");

        const {generatedSignImageNumber, parapheSignImageNumber} = this.resolveSpecialSignImageNumbers();
        this.signRequestParams.generatedSignImageNumber = generatedSignImageNumber;
        this.signRequestParams.parapheSignImageNumber = parapheSignImageNumber;
        this.bindSignRequestParamsPreviewUi();
        this.applySignRequestParamsPreviewChrome();
        this.recenterSignRequestParamsPreview();

        if (Number.isFinite(Number.parseInt(fallbackSignImageNumber, 10))) {
            this.signRequestParams.changeSignImage(fallbackSignImageNumber).catch(error => {
                console.debug('Unable to initialize signature preview image', error);
            }).finally(() => {
                this.applySignRequestParamsPreviewChrome();
                this.applySignRequestParamsPreviewText(normalizedPreviewParams);
            });
            return;
        }

        this.applySignRequestParamsPreviewChrome();
        this.applySignRequestParamsPreviewText(normalizedPreviewParams);
    }

    clearLocalStorage() {
        esupDialog.confirm({
            dialogType: 'warning',
            message: globalThis.esupMessage('dialog.message.resetSignatureSettings'),
            callback: result => {
                if(result) {
                    this.clearSignRequestParamsLocalStorage();
                    esupDialog.alert({dialogType: 'success', message: globalThis.esupMessage('dialog.message.signatureSettingsReset')});

                }
            }
        });
    }

    toggleSaveSignRequest() {
        const selectedValue = document.querySelector("input[name='saveSignRequestParams']:checked")?.value;
        if (selectedValue != null) {
            this.saveSignRequestParams = selectedValue === "true";
        }

        if(!this.saveSignRequestParams) {
            this.clearSignRequestParamsLocalStorage();
            document.getElementById("es-id-sign-request-params-form-div")?.classList.remove("d-none");
            document.getElementById("es-id-sign-request-params-clean-div")?.classList.add("d-none");
            this.enableSignRequestParams();
        } else {
            this.teardownSignRequestParamsPreview();
            document.getElementById("es-id-sign-request-params-form-div")?.classList.add("d-none");
            document.getElementById("es-id-sign-request-params-clean-div")?.classList.remove("d-none");
        }

    }

    save() {
        this.userSignaturePad.checkSignatureUpdate();
        const formElement = document.getElementById("es-id-user-params-form");
        const isFetchModalContext = formElement.closest("#es-id-add-sign-image") != null;
        if(!this.saveSignRequestParams) {
            let signRequestParams = JSON.stringify(this.buildSerializableSignRequestParams());
            document.getElementById("es-id-sign-request-params").value = signRequestParams;
            sessionStorage.setItem("favoriteSignRequestParams", signRequestParams);
        } else {
            sessionStorage.setItem("favoriteSignRequestParams", "null");
        }
        if(document.getElementById("name")?.value === "" || document.getElementById("firstname")?.value === "") {
            document.getElementById("es-id-submit-user-params-form")?.click();
            return;
        }
        if(this.userSignaturePad.signaturePad.isEmpty() && this.userSignatureCrop.signImageBase64 === null && !this.userSignaturePad.signImageBase64Val) {
            document.getElementById("es-id-sign-image-base64").value = "";
        }
        if(isFetchModalContext && formElement) {
            document.dispatchEvent(new CustomEvent("userParamsPrepared", {detail: {form: formElement}}));
            return;
        }
        if (formElement.closest('#es-settings-workspace')) {
            formElement.requestSubmit();
            return;
        }
        this.markSettingsClean();
        formElement.requestSubmit();
    }

    applyMobileSignaturePreview(imageBase64, signatureSource = 'draw') {
        if (!imageBase64) {
            return;
        }

        this.userSignatureCrop.reset();
        if (signatureSource === 'photo') {
            const uploadTab = document.getElementById('es-id-upload-tab');
            if (uploadTab && window.bootstrap?.Tab) {
                bootstrap.Tab.getOrCreateInstance(uploadTab).show();
                window.requestAnimationFrame(() => this.userSignatureCrop.loadImage(imageBase64));
            } else {
                this.userSignatureCrop.loadImage(imageBase64);
            }
            return;
        }

        const drawTab = document.getElementById('es-id-draw-tab');
        if (drawTab && window.bootstrap?.Tab) {
            bootstrap.Tab.getOrCreateInstance(drawTab).show();
        }
        this.userSignaturePad.loadImage(imageBase64);
        this.refreshSignaturePadLayout();
    }

    resetSignatureModal(event) {
        if (event?.detail?.form?.id && event.detail.form.id !== 'es-id-user-params-form') {
            return;
        }
        const signDiv = document.getElementById("sign-div");
        document.getElementById("es-id-erase")?.click();
        this.userSignaturePad.firstClear = true;
        this.userSignaturePad.signImageBase64.value = '';
        this.userSignaturePad.signImageBase64Val = null;
        this.userSignaturePad.canvas.style.background = '';
        this.userSignatureCrop.reset();
        if (signDiv != null) {
            bootstrap.Collapse.getOrCreateInstance(signDiv, {toggle: false}).hide();
        }
        this.refreshSignaturePadLayout();
    }

    refreshImportedSignaturePreview() {
        const drawTab = document.getElementById('es-id-draw-tab');
        if (!drawTab?.classList.contains('active') || document.querySelector('#es-id-modal-signatures-container input:checked')) {
            return;
        }
        const image = this.userSignatureCrop?.signImageBase64;
        const signPad = document.getElementById('es-id-sign-pad');
        if (image && this.userSignaturePad) {
            this.userSignaturePad.loadImage(image);
            signPad.classList.add('opacity-50', 'pe-none');
        } else if (!this.userSignaturePad?.signImageBase64Val) {
            signPad.classList.remove('opacity-50', 'pe-none');
            this.userSignaturePad?.setDrawingLocked(false);
        }
    }

    refreshSignaturePadLayout() {
        const refresh = () => {
            if (this.userSignaturePad == null) {
                return;
            }
            this.userSignaturePad.cachedWidth = null;
            this.userSignaturePad.resizeCanvas();
        };
        window.requestAnimationFrame(() => {
            refresh();
            window.setTimeout(refresh, 50);
        });
    }

    checkAlertFrequency() {
        let selectedValue = this.emailAlertFrequencySelect?.value;
        console.info("selected check alert frequency : " + selectedValue);
        this.emailAlertDay?.classList.toggle("d-none", selectedValue !== 'weekly');
        this.emailAlertHour?.classList.toggle("d-none", selectedValue !== 'daily');
    }
}
