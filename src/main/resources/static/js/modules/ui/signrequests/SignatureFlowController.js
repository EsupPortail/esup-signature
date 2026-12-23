import {cloneTemplate, templateHtml} from "../../utils/DomTemplates.js?version=@resource.version@";
import {stageNexuPreference} from './SignatureModeSelection.js?version=@resource.version@';

export class SignatureFlowController {

    static preferenceBindings = new WeakMap();
    static modalBindings = new WeakMap();

    constructor(signUi) {
        this.signUi = signUi;
        this.state = signUi.state;
        this.contextualPassword = "";
        this.contextualSignAll = false;
        this.gotoNextStorageKey = "esup-signature.gotoNext";
        this.gotoNextPreference = null;
        this.gotoNextToolbarToggleIds = ["es-id-sign-goto-next-switch"];
        this.disabledImageStampMode = null;
        this.skipRestoreOnNextSignModalHide = false;
        this.inFlight = false;
        this.signatureSubmissionStarted = false;
        this.launchButtonHtml = null;
        this.initGotoNextToolbarPreferenceBinding();
        this.initSignModalLifecycle();
        this.initRefuseModalLifecycle();
    }

    isRememberChoicesEnabled() {
        const selection = this.signUi.signaturePanel?.selection;
        if (selection) return selection.remember;
        try {
            return window.localStorage.getItem(`esup-signature.mode.remember.${document.body.dataset.esupUserId}`) !== 'false';
        } catch { return true; }
    }

    getStoredGotoNextPreference() {
        if (this.gotoNextPreference !== null) return this.gotoNextPreference;
        if (!this.isRememberChoicesEnabled()) return false;
        try {
            return window.localStorage.getItem(this.gotoNextStorageKey) === "true";
        } catch (error) {
            console.debug("Unable to read gotoNext preference", error);
            return false;
        }
    }

    storeGotoNextPreference(value) {
        this.gotoNextPreference = Boolean(value);
        if (!this.isRememberChoicesEnabled()) return;
        try {
            window.localStorage.setItem(this.gotoNextStorageKey, String(Boolean(value)));
        } catch (error) {
            console.debug("Unable to persist gotoNext preference", error);
        }
    }

    resetGotoNextPreference() {
        this.gotoNextPreference = false;
        try { window.localStorage.removeItem(this.gotoNextStorageKey); }
        catch { /* Optional preference. */ }
        this.syncAllGotoNextPreferences(false);
    }

    getGotoNextToolbarToggles() {
        const elements = this.gotoNextToolbarToggleIds
            .map(id => document.getElementById(id))
            .filter(element => element !== null);
        return elements;
    }

    syncGotoNextPreference(checkboxSelector, value = this.getStoredGotoNextPreference()) {
        const gotoNextCheckbox = document.querySelector(checkboxSelector);
        if (gotoNextCheckbox == null) {
            return;
        }
        gotoNextCheckbox.checked = value;
    }

    syncGotoNextToolbarButtons(value = this.getStoredGotoNextPreference()) {
        const gotoNextButtons = this.getGotoNextToolbarToggles();
        if (!gotoNextButtons.length) {
            return;
        }

        const title = value
            ? "Désactiver l'ouverture automatique de la demande suivante"
            : "Activer l'ouverture automatique de la demande suivante";

        gotoNextButtons.forEach(button => {
            for (const name of ['active', 'bg-primary-subtle', 'text-primary']) button.classList.toggle(name, value);
            button.classList.toggle('text-dark', !value);
            button.setAttribute('aria-pressed', String(value));
            button.setAttribute('title', title);
        });
    }

    syncAllGotoNextPreferences(value = this.getStoredGotoNextPreference()) {
        this.syncGotoNextPreference("#es-id-sign-goto-next", value);
        this.syncGotoNextToolbarButtons(value);
    }

    initGotoNextToolbarPreferenceBinding() {
        const gotoNextButtons = this.getGotoNextToolbarToggles();
        if (!gotoNextButtons.length) {
            return;
        }

        this.syncGotoNextToolbarButtons();
        this.gotoNextToolbarController?.abort();
        this.gotoNextToolbarController = new AbortController();
        gotoNextButtons.forEach(button => {
            SignatureFlowController.preferenceBindings.get(button)?.abort();
            SignatureFlowController.preferenceBindings.set(button, this.gotoNextToolbarController);
            button.addEventListener('click', event => {
                event.preventDefault();
                const nextValue = !this.getStoredGotoNextPreference();
                this.storeGotoNextPreference(nextValue);
                this.syncAllGotoNextPreferences(nextValue);
            }, {signal: this.gotoNextToolbarController.signal});
        });
    }

    initGotoNextPreferenceBinding(checkboxSelector, onChange = null) {
        const gotoNextCheckbox = document.querySelector(checkboxSelector);
        if (gotoNextCheckbox == null) {
            return;
        }

        this.syncGotoNextPreference(checkboxSelector);
        SignatureFlowController.preferenceBindings.get(gotoNextCheckbox)?.abort();
        const controller = new AbortController();
        SignatureFlowController.preferenceBindings.set(gotoNextCheckbox, controller);
        gotoNextCheckbox.addEventListener("change", event => {
            const isChecked = (event.currentTarget?.checked === true);
            this.storeGotoNextPreference(isChecked);
            this.syncAllGotoNextPreferences(isChecked);
            if (typeof onChange === "function") {
                onChange(isChecked, event.currentTarget);
            }
        }, {signal: controller.signal});

        if (typeof onChange === "function") {
            onChange((gotoNextCheckbox?.checked === true), gotoNextCheckbox);
        }
    }

    initSignModalLifecycle() {
        const signModal = document.querySelector("#es-id-signature-panel-host");
        if (signModal == null) {
            return;
        }

        SignatureFlowController.modalBindings.get(signModal)?.abort();
        this.signModalController = new AbortController();
        SignatureFlowController.modalBindings.set(signModal, this.signModalController);
        signModal.addEventListener('shown.bs.modal', () => {
            this.initGotoNextPreferenceBinding("#es-id-sign-goto-next");
            if (!window.matchMedia('(min-width: 1400px)').matches) {
                return;
            }
            const certTypeInputs = Array.from(document.querySelectorAll('input[name="certType"]'));
            const certType = certTypeInputs.find(input => input.checked && !input.disabled);
            const signComment = document.querySelector("#es-id-sign-comment");
            const launchNoInfiniteSignButton = document.querySelector("#es-id-launch-no-infinite-sign-button");
            const enableInfinite = document.querySelector("#es-id-enable-infinite");
            const checkValidateAdvancedSignButton = document.querySelector("#es-id-check-validate-advanced-sign-button");
            const checkValidateSignButtonEnd = document.querySelector("#es-id-check-validate-sign-button-end");
            const checkValidateSignButtonNext = document.querySelector("#es-id-check-validate-sign-button-next");

            if (!certType && certTypeInputs.length > 0) {
                certTypeInputs.find(input => !input.disabled)?.focus();
                return;
            }
            if (signComment != null) {
                signComment?.focus();
                return;
            }
            if (enableInfinite != null) {
                enableInfinite?.focus();
                return;
            }
            if (launchNoInfiniteSignButton != null) {
                launchNoInfiniteSignButton?.focus();
                return;
            }
            if (checkValidateAdvancedSignButton != null) {
                checkValidateAdvancedSignButton?.focus();
                return;
            }
            if (checkValidateSignButtonNext != null) {
                checkValidateSignButtonNext?.focus();
                return;
            }
            if (checkValidateSignButtonEnd != null) {
                checkValidateSignButtonEnd?.focus();
            }
        }, {signal: this.signModalController.signal});
        signModal.addEventListener('hidden.bs.modal', () => {
            if (this.skipRestoreOnNextSignModalHide) {
                this.skipRestoreOnNextSignModalHide = false;
                return;
            }
            this.restoreDisabledImageStampMode();
        }, {signal: this.signModalController.signal});
    }

    initRefuseModalLifecycle() {
        const refuseModal = document.querySelector("#es-id-refuse-modal");
        if (refuseModal == null) {
            return;
        }

        const syncRefuseRedirectValue = isChecked => {
            const refuseRedirectValue = document.querySelector("#es-id-refuse-redirect-value");
            const refuseGotoNext = document.querySelector("#es-id-refuse-goto-next");
            if (refuseRedirectValue == null) {
                return;
            }

            const nextId = refuseGotoNext?.getAttribute("data-es-next-id");
            if (refuseRedirectValue != null) refuseRedirectValue.value = isChecked && nextId ? nextId : "end";
        };

        SignatureFlowController.modalBindings.get(refuseModal)?.abort();
        this.refuseModalController = new AbortController();
        SignatureFlowController.modalBindings.set(refuseModal, this.refuseModalController);
        refuseModal.addEventListener("shown.bs.modal", () => {
            this.initGotoNextPreferenceBinding("#es-id-refuse-goto-next", syncRefuseRedirectValue);
            syncRefuseRedirectValue(document.querySelector("#es-id-refuse-goto-next")?.checked === true);
        }, {signal: this.refuseModalController.signal});

        refuseModal.querySelector("form")?.addEventListener("submit", () => {
            const refuseGotoNext = document.querySelector("#es-id-refuse-goto-next");
            if (refuseGotoNext != null) {
                this.storeGotoNextPreference((refuseGotoNext?.checked === true));
            }
            syncRefuseRedirectValue((refuseGotoNext?.checked === true));
            const submit = document.getElementById("es-id-refuse-submit");
            if (submit != null) {
                submit.disabled = true;
                submit.setAttribute("aria-busy", "true");
            }
        }, {signal: this.refuseModalController.signal});
    }

    launchQuickSign() {
        const requiresPanel = this.signUi.currentSignType !== 'hiddenVisa'
            && typeof this.signUi.hasValidSelectedCertType === 'function'
            && !this.signUi.hasValidSelectedCertType();
        this.signUi.signComment = null;
        return this.prepareLaunchSign(Boolean(requiresPanel));
    }

    launchFromPanel() {
        if (this.inFlight || (this.signUi.signaturePanel && !this.signUi.signaturePanel.canSign())) {
            return;
        }
        this.setLaunchButtonsDisabled(true);
        this.prepareLaunchSign(false);
    }

    launchWithPanelPreflight() {
        if (this.inFlight) {
            return;
        }
        this.setLaunchButtonsDisabled(true);
        this.prepareLaunchSign(true);
    }

    activateAddSignButton() {
        const button = document.getElementById('es-id-add-sign-button');
        if (button == null || button.disabled) {
            return false;
        }
        button.click();
        return true;
    }

    restoreDisabledImageStampMode() {
        const disabledImageStampMode = this.disabledImageStampMode;
        if (disabledImageStampMode == null) {
            return;
        }

        this.disabledImageStampMode = null;
        this.signUi.setSignatureModeAvailability("imageStamp", disabledImageStampMode.wasAvailable);

        if (disabledImageStampMode.wasSelected) {
            this.signUi.selectCertType("imageStamp");
            this.signUi.checkAfterChangeSignType();
            return;
        }

        this.signUi.syncSignatureStepUi();
        this.signUi.updateMobileCertTypeVisibility();
    }

    canSignWithoutImage() {
        if (this.signUi.currentSignType === 'hiddenVisa') {
            return true;
        }
        const selectedMode = document.querySelector('#es-id-signature-mode-choices input[name="certType"]:checked');
        return selectedMode != null
            && selectedMode.dataset.modeAvailable !== 'false'
            && selectedMode.dataset.compatible !== 'false'
            && Number(selectedMode.dataset.level) >= 3;
    }

    prepareLaunchSign(forcePanel = false) {
        const signUi = this.signUi;
        const signPlacementController = signUi.workspace?.signPlacementController;
        if (signPlacementController?.hasInvalidSignaturePlacement?.()) {
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.signatureInsidePage')});
            signPlacementController.refreshSteps?.();
            return;
        }
        this.setContextualSignAll(signUi.nbPendingSignRequests > 1 ? null : false);
        console.info("launch sign modal");
        signUi.workspace.signPlacementController.lockSigns?.();
        if (signUi.isPdf && signUi.currentSignType !== 'hiddenVisa') {
            signUi.workspace.saveData();
            const formCheck = signUi.workspace.workflow
                ? signUi.workspace.pdfViewer.checkForm()
                : Promise.resolve("ok");
            formCheck.then(result => {
                if (result === "ok") {
                    let signId = signUi.workspace.checkSignsPositions();
                    if (signId != null) {
                        if (signUi.workspace.currentSignRequestParamses.length > 0
                            || (signUi.stepRepeatable && signPlacementController.getActiveSigns().length > 0)) {
                            esupDialog.alert({
                                dialogType: 'warning',
                                message: globalThis.esupMessage('dialog.message.placeSignature'),
                                callback: function () {
                                    let signSpace = document.querySelector("#es-id-sign-space_" + signId);
                                    if(signSpace != null) {
                                        signUi.workspace.pdfViewer.animateScrollToPosition(parseInt(getComputedStyle(signSpace).getPropertyValue('top').replace('px', ''), 10));
                                    }
                                    this.setLaunchButtonsDisabled(false);
                                }.bind(this)
                            });
                        } else {
                            if (this.canSignWithoutImage()) {
                                esupDialog.confirm({
                                    dialogType: 'warning',
                                    title: document.getElementById('es-id-sign-without-image-template').dataset.title,
                                    message: cloneTemplate('es-id-sign-without-image-template').firstElementChild,
                                    buttons: {
                                        cancel: {
                                            label: templateHtml('es-id-sign-add-label-template'),
                                            className: 'btn-primary'
                                        },
                                        confirm: {
                                            label: templateHtml('es-id-sign-without-image-label-template'),
                                            className: 'btn-outline-secondary'
                                        }
                                    },
                                    callback: (result, event) => {
                                        if (result) {
                                            this.checkAttachement().then(canContinue => {
                                                if (canContinue) {
                                                    this.confirmLaunchSignModal(false);
                                                } else {
                                                    this.setLaunchButtonsDisabled(false);
                                                }
                                            });
                                        } else {
                                            this.setLaunchButtonsDisabled(false);
                                            if (event?.target?.closest('.bootbox-cancel') != null) {
                                                this.activateAddSignButton();
                                            }
                                        }
                                    }
                                });
                            } else {
                                esupDialog.alert({
                                    dialogType: 'warning',
                                    message: globalThis.esupMessage('dialog.message.placeSignature'),
                                    callback: function () {
                                        this.setLaunchButtonsDisabled(false);
                                    }.bind(this)
                                });
                            }
                            signUi.checkSignOptions?.();
                        }
                    } else {
                        if (signUi.notSigned
                            && (signUi.currentSignType === "signature" || signUi.currentSignType === "visa")
                            && signUi.currentStepMinSignLevel === "simple") {
                            signUi.setSignatureModeAvailability("imageStamp", true);
                            document.getElementById('es-id-no-options')?.style.setProperty('display', 'none');
                            document.querySelectorAll("#es-id-select-type-div, #es-id-check-validate-advanced-sign-button, #es-id-launch-no-infinite-sign-button, #es-id-launch-infinite-sign-button, #es-id-check-validate-sign-button-end, #es-id-check-validate-sign-button-next").forEach(element => element.style.display = '');
                        }
                        if(signUi.currentSignType === "visa") {
                            signUi.selectCertType("imageStamp", true);
                        }
                        this.checkAttachement().then(canContinue => {
                            if (canContinue) {
                                this.confirmLaunchSignModal(forcePanel);
                            } else {
                                this.setLaunchButtonsDisabled(false);
                            }
                        });
                    }
                } else {
                    this.setLaunchButtonsDisabled(false);
                }
            });
        } else {
            this.checkAttachement().then(canContinue => {
                if (canContinue) {
                    this.confirmLaunchSignModal(forcePanel);
                } else {
                    this.setLaunchButtonsDisabled(false);
                }
            });
        }
    }

    checkAttachement() {
        const signUi = this.signUi;
        const attachmentRequire = document.body.dataset.esupAttachmentRequire == null
            ? signUi.attachmentRequire
            : document.body.dataset.esupAttachmentRequire === "true";
        const attachmentAlert = document.body.dataset.esupAttachmentAlert == null
            ? signUi.attachmentAlert
            : document.body.dataset.esupAttachmentAlert === "true";
        if (attachmentRequire) {
            return new Promise(resolve => {
                esupDialog.alert({
                    dialogType: 'warning',
                    message: globalThis.esupMessage('dialog.message.attachmentRequired'),
                    callback: () => resolve(false)
                });
            });
        } else if (attachmentAlert) {
            return new Promise(resolve => {
                esupDialog.confirm({
                    dialogType: 'warning',
                    message: globalThis.esupMessage('dialog.message.attachmentRequested'),
                    buttons: {
                        cancel: {
                            label: templateHtml('es-id-sign-back-label-template')
                        },
                        confirm: {
                            label: templateHtml('es-id-sign-without-attachment-label-template')
                        }
                    },
                    callback: result => resolve(Boolean(result))
                });
            });
        } else {
            return Promise.resolve(true);
        }
    }

    confirmLaunchSignModal(forcePanel = false) {
        if (!Boolean(this.signUi.stepRepeatable) && !forcePanel) {
            this.signUi.signComment = null;
            this.launchSign();
            return;
        }

        const signModal = document.querySelector("#es-id-signature-panel-host");
        const enableInfinite = document.querySelector("#es-id-enable-infinite");
        const infiniteForm = document.querySelector("#es-id-infinite-form");
        const launchNoInfiniteSignButton = document.querySelector("#es-id-launch-no-infinite-sign-button");
        const signCommentNoInfinite = document.querySelector("#es-id-sign-comment-no-infinite");

        infiniteForm?.classList.add("d-none");
        if (launchNoInfiniteSignButton != null) { launchNoInfiniteSignButton.hidden = false; launchNoInfiniteSignButton.style.display = ''; }
        if (signCommentNoInfinite != null) { signCommentNoInfinite.hidden = false; signCommentNoInfinite.style.display = ''; }

        if (enableInfinite != null) enableInfinite.onclick = function (e) {
            e.preventDefault();
            infiniteForm?.classList.toggle("d-none");
            if (launchNoInfiniteSignButton != null) launchNoInfiniteSignButton.hidden = !launchNoInfiniteSignButton.hidden;
            if (signCommentNoInfinite != null) signCommentNoInfinite.hidden = !signCommentNoInfinite.hidden;
        };

        if (this.signUi.signaturePanel) {
            this.setLaunchButtonsDisabled(false);
            this.signUi.signaturePanel.open(true);
            return;
        }

        if (signModal != null) {
            bootstrap.Modal.getOrCreateInstance(signModal).show();
            return;
        }

        this.launchSign();
    }

    launchNoInfiniteSign(next) {
        this.signUi.signComment = document.querySelector("#es-id-sign-comment");
        return this.launchSign(next);
    }

    setLaunchButtonsDisabled(disabled) {
        this.inFlight = Boolean(disabled);
        if (!disabled) {
            this.signatureSubmissionStarted = false;
        }
        document.querySelectorAll("#es-id-signature-panel-submit, #es-id-check-validate-advanced-sign-button, #es-id-launch-no-infinite-sign-button, #es-id-launch-infinite-sign-button, #es-id-check-validate-sign-button-next, #es-id-check-validate-sign-button-end").forEach(element => element.disabled = disabled);
        const launchButton = document.getElementById("es-id-signature-panel-submit");
        if (launchButton != null) {
            if (this.launchButtonHtml == null) this.launchButtonHtml = launchButton.innerHTML;
            if (disabled) launchButton.replaceChildren(cloneTemplate('es-id-sign-progress-template'));
            else launchButton.innerHTML = this.launchButtonHtml;
        }
        this.signUi.signaturePanel?.syncLaunchState();
    }

    resetLaunchUiState() {
        this.reset();
        this.setLaunchButtonsDisabled(false);
        bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-wait')).hide();
        document.querySelectorAll("#es-id-sign-action-buttons button").forEach(element => element.disabled = false);
        if (document.querySelector("#es-id-check-validate-advanced-sign-button") != null) document.querySelector("#es-id-check-validate-advanced-sign-button").disabled = false;
    }

    resolveRequestedNextUrl(trigger = null) {
        const triggerElement = trigger?.currentTarget ?? null;
        const explicitNextUrl = triggerElement?.getAttribute("data-es-next-url");
        if (explicitNextUrl != null && explicitNextUrl !== "") {
            return explicitNextUrl;
        }

        if (triggerElement?.closest("#es-id-signature-panel-host") != null) {
            const signGotoNext = document.querySelector("#es-id-sign-goto-next");
            if (signGotoNext != null && (signGotoNext?.checked === true)) {
                return this.getGotoNextUrl();
            }
            return null;
        }

        if (this.getStoredGotoNextPreference()) {
            return this.getGotoNextUrl();
        }

        return null;
    }

    shouldPersistGotoNextPreference(trigger = null) {
        const triggerElement = trigger?.currentTarget ?? null;
        return triggerElement?.closest("#es-id-signature-panel-host") != null;
    }

    getGotoNextUrl() {
        const signGotoNext = document.querySelector("#es-id-sign-goto-next");
        const signGotoNextUrl = signGotoNext?.getAttribute("data-es-next-url");
        if (signGotoNextUrl != null && signGotoNextUrl !== "") {
            return signGotoNextUrl;
        }

        const nextSignButton = document.querySelector("#es-id-next-sign-book-button");
        const nextSignButtonUrl = nextSignButton?.getAttribute("href");
        if (nextSignButtonUrl != null && nextSignButtonUrl !== "") {
            return nextSignButtonUrl;
        }

        return null;
    }

    setContextualPassword(password) {
        this.contextualPassword = typeof password === "string" ? password : "";
    }

    getContextualPassword() {
        return this.contextualPassword;
    }

    setContextualSignAll(signAll) {
        if (signAll == null) {
            this.contextualSignAll = null;
            return;
        }
        this.contextualSignAll = Boolean(signAll);
    }

    getContextualSignAll() {
        return Boolean(this.contextualSignAll);
    }

    requestContextualInfo() {
        const signUi = this.signUi;
        const selectedCertType = signUi.getSelectedCertType();
        const needsPassword = selectedCertType === "userCert" && this.getContextualPassword().trim() === "";
        const needsSignAll = signUi.nbPendingSignRequests > 1 && this.contextualSignAll == null;

        if (selectedCertType !== "userCert") {
            this.setContextualPassword("");
        }

        if (selectedCertType === 'nexuCert' && signUi.nexuProcessModal) {
            return signUi.showNexuPreparation(needsSignAll);
        }

        if (!needsPassword && !needsSignAll) {
            return Promise.resolve(true);
        }

        return new Promise(resolve => {
            let resolved = false;
            const content = cloneTemplate('es-id-sign-context-template').firstElementChild;
            if (!needsPassword) content.querySelector('[data-sign-password]').remove();
            const scope = content.querySelector('#es-id-sign-context-scope');
            if (!needsSignAll) scope.remove();
            else {
                scope.classList.toggle('mt-3', needsPassword);
                if (selectedCertType === 'nexuCert') {
                    const allLabel = scope.querySelector('#es-id-sign-context-all-label');
                    allLabel.textContent = allLabel.dataset.clientLabel;
                }
            }
            let title = content.dataset.optionTitle;
            let dialogType = 'confirm';
            if (needsPassword) {
                title = content.dataset.passwordTitle;
                dialogType = 'password';
            }
            const dialog = esupDialog.dialog({
                title: title,
                dialogType: dialogType,
                size: 'large',
                message: content,
                onShow: () => {
                    if (needsSignAll) {
                        scope.querySelector('#es-id-sign-context-current').checked = true;
                    }
                },
                buttons: {
                    cancel: {
                        label: content.dataset.cancelLabel,
                        callback: () => {
                            if (!resolved) {
                                resolved = true;
                                resolve(false);
                            }
                        }
                    },
                    confirm: {
                        label: content.dataset.continueLabel,
                        className: 'btn-primary',
                        callback: () => {
                            if (needsPassword) {
                                const passwordInput = dialog.querySelector('#es-id-bootbox-user-cert-password');
                                const errorMessage = dialog.querySelector('#es-id-bootbox-user-cert-password-error');
                                const password = passwordInput.value;
                                if (typeof password !== 'string' || password.trim() === '') {
                                    passwordInput.setAttribute('aria-invalid', 'true');
                                    errorMessage.classList.remove('d-none');
                                    passwordInput.focus();
                                    return false;
                                }
                                this.setContextualPassword(password);
                            }
                            if (needsSignAll) {
                                this.setContextualSignAll(dialog.querySelector('#es-id-sign-context-all').checked);
                            }
                            if (!resolved) {
                                resolved = true;
                                resolve(true);
                            }
                        }
                    }
                }
            });

            dialog.addEventListener('shown.bs.modal', () => {
                if (needsPassword) {
                    const passwordInput = dialog.querySelector('#es-id-bootbox-user-cert-password');
                    passwordInput.focus();
                    passwordInput.addEventListener('keydown', e => {
                        if (e.key === 'Enter') {
                            e.preventDefault();
                            document.getElementById(dialog.id + '-confirm').click();
                        }
                    });
                }
            });

            dialog.addEventListener('hidden.bs.modal', () => {
                if (!resolved) {
                    resolved = true;
                    resolve(false);
                }
            });
        });
    }

    launchSign(e) {
        if (this.signatureSubmissionStarted) {
            return;
        }
        this.signatureSubmissionStarted = true;
        const signUi = this.signUi;
        this.setLaunchButtonsDisabled(true);
        const signModal = document.querySelector('#es-id-signature-panel-host');
        if(signUi.currentSignType !== 'hiddenVisa' && signUi.getSelectedCertType() == null) {
            esupDialog.alert({
                dialogType: 'warning',
                message: document.getElementById('es-id-select-type-div')?.dataset.chooseTypeMessage || ''
            });
            this.setLaunchButtonsDisabled(false);
            return;
        }
        if (signUi.isPdf && signUi.workspace.checkSignsPositions() != null && signUi.currentSignType !== "hiddenVisa" && !this.canSignWithoutImage()) {
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.placeSignature')});
            if ((signModal?.classList.contains('show') ?? false)) bootstrap.Modal.getOrCreateInstance(signModal).hide();
            this.setLaunchButtonsDisabled(false);
            return;
        }
        this.state.gotoNext = this.resolveRequestedNextUrl(e);
        const signGotoNext = document.querySelector("#es-id-sign-goto-next");
        if (signGotoNext != null && this.shouldPersistGotoNextPreference(e)) {
            this.storeGotoNextPreference((signGotoNext?.checked === true));
        }
        signUi.gotoNext = this.state.gotoNext;
        this.skipRestoreOnNextSignModalHide = true;
        if ((signModal?.classList.contains('show') ?? false)) bootstrap.Modal.getOrCreateInstance(signModal).hide();
        this.state.percent = 0;
        signUi.percent = 0;
        let good = true;
        if(signUi.signForm && signUi.workspace.workflow) {
            let inputs = signUi.signForm.getElementsByTagName("input");
            for (let i = 0, len = inputs.length; i < len; i++) {
                let input = inputs[i];
                if (!input.checkValidity()) {
                    good = false;
                }
            }
        }
        if(good) {
            this.requestContextualInfo().then(canContinue => {
                if (!canContinue) {
                    this.restoreDisabledImageStampMode();
                    this.setLaunchButtonsDisabled(false);
                    return;
                }
                console.log('launch sign for : ' + signUi.signRequestId);
                if (!signUi.nexuPreparing) {
                    bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-wait'), {backdrop: 'static', keyboard: false}).show();
                }
                if(signUi.isPdf) {
                    signUi.workspace.pdfViewer.promiseSaveValues().then(() => this.submitSignRequest()).catch(() => {
                        this.showPreparationError(globalThis.esupMessage('dialog.message.draftSaveFailed'));
                    });
                } else {
                    this.submitSignRequest();
                }
            });
        } else {
            document.querySelector("#es-id-check-data-submit").click();
            this.setLaunchButtonsDisabled(false);
        }
    }

    showPreparationError(message) {
        this.signatureSubmissionStarted = false;
        this.setLaunchButtonsDisabled(false);
        if (this.signUi.nexuPreparing) {
            this.signUi.showNexuPreparationError(message);
            return;
        }
        bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-wait')).hide();
        esupDialog.alert({dialogType: 'error', message});
    }

    async submitSignRequest() {
        const signUi = this.signUi;
        let signaturesCheck = true;
        let formData = { };
        try {
            await signUi.workspace?.waitForDraftSaves();
        } catch (error) {
            console.error("Unable to save drafts before signing", error);
            this.showPreparationError(globalThis.esupMessage('dialog.message.draftSaveFailed'));
            return;
        }
        try {
            await signUi.workspace?.signPlacementController?.persistMobileSignaturePreviews?.();
        } catch (error) {
            console.error("Unable to persist mobile signature preview", error);
            this.showPreparationError(globalThis.esupMessage('dialog.message.mobileSignatureFailed'));
            return;
        }
        if(signUi.isPdf) {
            const form = document.getElementById('es-id-sign-form');
            if (form != null) {
                for (const [name, value] of new FormData(form)) {
                    if (typeof value === 'string' && !name.startsWith('comment')) formData[name] = value.replace(/\r?\n/g, '\r\n');
                }
            }
            if(signUi.formId != null) {
                signUi.workspace.pdfViewer.savedFields.forEach((value, key) => {
                    formData[key] = value;
                });
            }
        }
        if(signUi.workspace != null) {
            let signRequestParamses = Array.from(signUi.workspace.signPlacementController.signRequestParamses.values());
            let signRequestParamsesToSend = signRequestParamses.map(originalParams => {
                if (typeof originalParams?.synchronizePositionWithRenderedCross === 'function') {
                    originalParams.synchronizePositionWithRenderedCross();
                }
                let signScale = signUi.normalizeFloat(originalParams.signScale, 1, 0.01);
                let signPageNumber = signUi.normalizeInteger(originalParams.signPageNumber, 1, 1);
                let xPos = signUi.normalizeInteger(originalParams.xPos, 0, 0);
                let yPos = signUi.normalizeInteger(originalParams.yPos, 0, 0);
                if (originalParams.signSpace != null) {
                    const slotPage = Number.parseInt(originalParams.signSpace.getAttribute("data-es-pos-page"), 10);
                    const slotX = Number.parseInt(originalParams.signSpace.getAttribute("data-es-pos-x"), 10);
                    const slotY = Number.parseInt(originalParams.signSpace.getAttribute("data-es-pos-y"), 10);
                    if (Number.isFinite(slotPage)) {
                        signPageNumber = slotPage;
                    }
                    if (Number.isFinite(slotX)) {
                        xPos = slotX;
                    }
                    if (Number.isFinite(slotY)) {
                        yPos = slotY;
                    }
                }
                let signWidth = originalParams.signWidth / signScale;
                if (originalParams.textPart != null) {
                    signWidth = Math.round(signWidth);
                }
                let paramToSend = {
                    id: signUi.normalizeInteger(originalParams.id, null),
                    signPageNumber: signPageNumber,
                    signDocumentNumber: signUi.normalizeInteger(originalParams.signDocumentNumber, 0, 0),
                    signWidth: signUi.normalizeInteger(signWidth, 200, 1),
                    signHeight: signUi.normalizeInteger(originalParams.signHeight / signScale, 100, 1),
                    xPos: xPos,
                    yPos: yPos,
                    rotate: signUi.normalizeInteger(signUi.workspace.pdfViewer.rotation, 0, 0),
                    signImageNumber: signUi.normalizeInteger(originalParams.signImageNumber, 0),
                    pdSignatureFieldName: originalParams.pdSignatureFieldName ?? null,
                    signScale: signScale,
                    extraText: originalParams.extraText ?? "",
                    isExtraText: Boolean(originalParams.isExtraText),
                    addWatermark: Boolean(originalParams.addWatermark),
                    allPages: Boolean(originalParams.allPages),
                    addImage: Boolean(originalParams.addImage),
                    addExtra: Boolean(originalParams.addExtra),
                    extraType: Boolean(originalParams.extraType),
                    extraName: Boolean(originalParams.extraName),
                    extraDate: Boolean(originalParams.extraDate),
                    extraOnTop: originalParams.extraOnTop == null ? true : Boolean(originalParams.extraOnTop),
                    textPart: originalParams.textPart ?? null,
                    red: signUi.normalizeInteger(originalParams.red, 0, 0),
                    green: signUi.normalizeInteger(originalParams.green, 0, 0),
                    blue: signUi.normalizeInteger(originalParams.blue, 0, 0),
                    fontSize: signUi.normalizeInteger(originalParams.fontSize, signUi.signatureUiConfig?.defaultFontSize ?? 16, 1),
                    strokeWidth: originalParams.strokeWidth ?? null,
                    recipientId: signUi.normalizeInteger(originalParams.recipientId, null),
                };
                if(originalParams.userSignaturePad != null) {
                    const hasDrawnSignature = !originalParams.userSignaturePad.signaturePad.isEmpty();
                    const hasLoadedSignatureImage = Boolean(originalParams.userSignaturePad.signImageBase64Val) && !originalParams.mobileSignatureSaved;
                    if(!hasDrawnSignature && !hasLoadedSignatureImage) {
                        signaturesCheck = false;
                    } else if (hasDrawnSignature) {
                        originalParams.userSignaturePad.save();
                        paramToSend.imageBase64 = originalParams.userSignaturePad.signImageBase64Val;
                    } else {
                        paramToSend.imageBase64 = originalParams.userSignaturePad.signImageBase64Val;
                    }
                }
                return paramToSend;
            });
            this.state.signRequestUrlParams = {
                'password' : this.getContextualPassword(),
                'signAll' : this.getContextualSignAll(),
                'sealCertificat' : document.getElementById("es-id-seal-certificat")?.value,
                'signRequestParams' : JSON.stringify(signRequestParamsesToSend),
                'comment' : signUi.signComment?.value ?? "",
                'formData' : JSON.stringify(formData)
            };
            if (signUi.currentSignType !== 'hiddenVisa') {
                this.state.signRequestUrlParams.certType = signUi.getSelectedCertType();
            }
            signUi.signRequestUrlParams = this.state.signRequestUrlParams;
        } else {
            this.state.signRequestUrlParams = {
                "password": this.getContextualPassword(),
            };
            signUi.signRequestUrlParams = this.state.signRequestUrlParams;
        }
        if(signaturesCheck) {
            this.sendData(this.state.signRequestUrlParams);
        } else if (signUi.nexuPreparing) {
            this.showPreparationError(globalThis.esupMessage('dialog.message.emptySignature'));
        } else {
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.emptySignature')});
            this.setLaunchButtonsDisabled(false);
        }
    }

    async sendData(signRequestUrlParams) {
        const signUi = this.signUi;
        this.reset();
        console.log("start sign");
        console.log(signUi.signRequestId);
        try {
            const response = await fetch("/ws-secure/global/sign/" + signUi.signRequestId + "?" + signUi.csrf.parameterName + "=" + signUi.csrf.token, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: "text/plain",
                    'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                },
                body: new URLSearchParams(Object.entries(signRequestUrlParams).map(([key, value]) => [key, value ?? '']))
            });
            if (!response.ok) {
                const responseText = await response.text();
                const error = new Error(responseText || `HTTP ${response.status}`);
                error.responseText = responseText;
                throw error;
            }
            const data = await response.text();
            const nexuSignRequestIds = this.parseNexuSignRequestIds(data);
            if (nexuSignRequestIds != null) {
                stageNexuPreference(signUi.signaturePanel?.selection, nexuSignRequestIds);
                signUi.openNexuProcessModal(nexuSignRequestIds).then(opened => {
                    if (!opened && !signUi.nexuProcessModal) {
                        const params = new URLSearchParams();
                        nexuSignRequestIds.forEach(id => params.append('ids', id));
                        document.location.href = "/nexu-sign/start?" + params;
                    }
                });
            } else {
                signUi.signaturePanel?.selection?.commit(signUi.getSelectedCertType());
                if (this.state.gotoNext != null) {
                    document.location.href = this.state.gotoNext;
                } else {
                    if (signUi.isOtp == null || !signUi.isOtp) {
                        if (signUi.returnToHome == null) {
                            if (signUi.nbSignRequests > 1 || !signUi.signatureUiConfig?.returnToHomeAfterSign) {
                                document.location.href = "/user/signrequests/" + signUi.signRequestId;
                            } else {
                                document.location.href = "/user";
                            }
                        } else {
                            if (signUi.returnToHome) {
                                document.location.href = "/user";
                            } else {
                                document.location.href = "/user/signrequests/" + signUi.signRequestId;
                            }
                        }
                    } else if (signUi.nbPendingSignRequests > 1 && !this.getContextualSignAll()) {
                        document.location.href = "/otp/signrequests/" + signUi.signRequestId;
                    } else {
                        document.location.href = "/otp-access/completed";
                    }
                }
            }
        } catch (data) {
            if (signUi.nexuPreparing) {
                this.showPreparationError(data.responseText || globalThis.esupMessage('nexu.error.loadInterface'));
                return;
            }
            this.setContextualPassword("");
            this.setLaunchButtonsDisabled(false);
            document.querySelector("#es-id-sign-spinner")?.style.setProperty('display', 'none');
            console.error("sign error : " + data.responseText);
            document.getElementById("es-id-sign-error").style.display = "block";
            const error = cloneTemplate('es-id-sign-error-template');
            error.querySelector('small').textContent = data.responseText;
            document.getElementById('es-id-sign-error').replaceChildren(error);
            document.getElementById("es-id-close-modal").style.display = "block";
        }
    }

    parseNexuSignRequestIds(response) {
        if (typeof response !== 'string' || (response !== 'initNexu' && !response.startsWith('initNexu:'))) {
            return null;
        }
        const separatorIndex = response.indexOf(':');
        if (separatorIndex < 0) {
            return [this.signUi.signRequestId];
        }
        const ids = response.substring(separatorIndex + 1)
            .split(',')
            .map(id => id.trim())
            .filter(id => /^\d+$/.test(id));
        return ids.length > 0 ? ids : [this.signUi.signRequestId];
    }

    reset() {
        this.state.percent = 0;
        this.signUi.percent = 0;
        if (document.querySelector("#es-id-sign-spinner") != null) { document.querySelector("#es-id-sign-spinner").hidden = false; document.querySelector("#es-id-sign-spinner").style.display = ''; }
        document.getElementById("es-id-sign-error").style.display = "none";
        document.getElementById("es-id-close-modal").style.display = "none";
        document.getElementById("es-id-sign-request-reload").style.display = "none";
    }

}
