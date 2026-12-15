import {setVisible} from "../../utils/DomGeometry.js?version=@resource.version@";
import {htmx} from "../../utils/Htmx.js?version=@resource.version@";
import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";
import SelectUser from "../../utils/SelectUser.js?version=@resource.version@";
import {SignWorkspaceController} from "./SignWorkspaceController.js?version=@resource.version@";
import {CsrfToken} from "../../../prototypes/CsrfToken.js?version=@resource.version@";
import {Step} from "../../../prototypes/Step.js?version=@resource.version@";
import {Nexu} from "./Nexu.js?version=@resource.version@";
import {Recipient} from "../../../prototypes/Recipient.js?version=@resource.version@";
import {WorkspaceState} from "./WorkspaceState.js?version=@resource.version@";
import {SignatureFlowController} from "./SignatureFlowController.js?version=@resource.version@";
import {NexuProcessUi} from "./NexuProcessUi.js?version=@resource.version@";
import {SignaturePanelController} from "./SignaturePanelController.js?version=@resource.version@";

export class SignUi {

    static eventController = null;
    static resizeController = null;

    constructor(showDataFlowInput, csrfToken, signatureUiConfig = null) {
        this.state = WorkspaceState.from(showDataFlowInput, csrfToken);
        const {signUiDto, csrfToken: csrf} = this.normalizeInput();
        console.info("Starting sign UI for " + signUiDto.signRequestId);
        this.signatureUiConfig = signatureUiConfig;
        this.wait = document.getElementById("es-id-wait");
        this.nexuProcessModal = document.getElementById("es-id-nexu-process-modal");
        this.nexuProcessLoading = document.getElementById("es-id-nexu-process-modal-loading");
        this.nexuProcessError = document.getElementById("es-id-nexu-process-modal-error");
        this.nexuProcessContent = document.getElementById("es-id-nexu-process-modal-content");
        this.signForm = document.getElementById("es-id-sign-form");
        this.csrf = new CsrfToken(csrf);
        this.workspace = new SignWorkspaceController(this.state, this.csrf, this.signatureUiConfig);
        this.signComment = document.getElementById('es-id-sign-comment');
        this.certTypeInputs = Array.from(document.querySelectorAll("input[name='certType']"));
        this.sealCertificatSelect = document.getElementById("es-id-seal-certificat");
        this.signLaunchButton = document.getElementById("es-id-signature-panel-submit");
        this.signTypeLabel = document.getElementById("es-id-sign-type-label");
        this.toolsBar = document.getElementById("es-id-nav-tools");
        this.dssClientStatus = null;
        this.signatureFlowController = new SignatureFlowController(this);
        this.initListeners();
        this.ensureSealCertificateSelection();
        this.initMobileCertTypeVisibility();
        this.nexu = this.checkSignOptions();
        this.signaturePanel = new SignaturePanelController(this);
        if (this.isPdf) {
            this.workspace.setPdfRenderMode(true);
        }
        document.body.classList.add('es-signrequest-ui-ready');
    }

    normalizeInput() {
        return this.state.toSignUiContext();
    }

    get showDataFlow() {
        return this.state.showDataFlow;
    }

    get signUiDto() {
        return this.state.signUiDto;
    }

    get returnToHome() {
        return this.state.returnToHome;
    }

    get signRequestId() {
        return this.state.signRequestId;
    }

    get signable() {
        return this.state.signable;
    }

    get percent() {
        return this.state.percent;
    }

    set percent(value) {
        this.state.percent = value;
    }

    get isOtp() {
        return this.state.isOtp;
    }

    get isPdf() {
        return this.state.isPdf;
    }

    get formId() {
        return this.state.formId;
    }

    get dataId() {
        return this.state.dataId;
    }

    get currentSignType() {
        return this.state.currentSignType;
    }

    get notSigned() {
        return this.state.notSigned;
    }

    get stepRepeatable() {
        return this.state.stepRepeatable;
    }

    get currentStepNumber() {
        return this.state.currentStepNumber;
    }

    get currentStepMinSignLevel() {
        return this.state.currentStepMinSignLevel;
    }

    get gotoNext() {
        return this.state.gotoNext;
    }

    set gotoNext(value) {
        this.state.gotoNext = value;
    }

    get nbSignRequests() {
        return this.state.nbSignRequests;
    }

    get nbPendingSignRequests() {
        return this.state.nbPendingSignRequests;
    }

    get attachmentRequire() {
        return this.state.attachmentRequire;
    }

    get attachmentAlert() {
        return this.state.attachmentAlert;
    }

    get signRequestUrlParams() {
        return this.state.signRequestUrlParams;
    }

    set signRequestUrlParams(value) {
        this.state.signRequestUrlParams = value;
    }

    get status() {
        return this.state.status;
    }

    initListeners() {
        SignUi.eventController?.abort();
        SignUi.eventController = new AbortController();
        const signal = SignUi.eventController.signal;
        [
            ["#es-id-check-validate-sign-button-end", () => this.signatureFlowController.launchSign()],
            ["#es-id-check-validate-sign-button-next", e => this.signatureFlowController.launchSign(e)],
            ["#es-id-check-validate-advanced-sign-button", e => this.signatureFlowController.launchSign(e)],
            ["#es-id-launch-infinite-sign-button", e => this.insertStep(e)],
            ["#es-id-launch-no-infinite-sign-button", e => this.signatureFlowController.launchNoInfiniteSign(e)],
            ["#refresh-certType, #es-id-refresh-cert-type2", () => this.checkSignOptions()],
            ["#copyButton", () => this.copy()]
        ].forEach(([selector, handler]) => document.querySelectorAll(selector).forEach(element => {
            element.addEventListener('click', handler, {signal});
        }));
        document.getElementById('send')?.addEventListener('submit', event => {
            event.preventDefault();
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.participantsRequired')});
        }, {signal});
        document.getElementById('es-id-send-sign-form')?.addEventListener('submit', event => {
            event.currentTarget.querySelectorAll('button[type="submit"]').forEach(button => {
                button.disabled = true;
                button.setAttribute('aria-busy', 'true');
            });
        }, {signal});
        this.initLaunchButtons();
        document.getElementById('es-id-refuse-modal')?.addEventListener('shown.bs.modal', () => {
            document.getElementById('es-id-refuse-comment')?.focus();
        }, {signal});
        document.querySelectorAll('#es-id-signature-panel-host, #es-id-refuse-modal').forEach(element => {
            element.addEventListener('shown.bs.modal', () => document.body.classList.add('es-signrequest-sidepanel-open'), {signal});
            element.addEventListener('hidden.bs.modal', () => document.body.classList.remove('es-signrequest-sidepanel-open'), {signal});
        });
        this.nexuProcessModal?.addEventListener('hidden.bs.modal', () => {
            this.resetNexuProcessModal();
            this.signatureFlowController.resetLaunchUiState();
        }, {signal});
        this.nexuProcessModal?.addEventListener('nexuProcessReloadRequested', event => {
            const requestedIds = Array.isArray(event.detail?.ids) && event.detail.ids.length > 0
                ? event.detail.ids
                : [this.signRequestId];
            this.openNexuProcessModal(requestedIds);
        }, {signal});
    }

    initLaunchButtons() {
        document.getElementById('visaLaunchButton')?.addEventListener('click',
            () => this.signatureFlowController.prepareLaunchSign(true), {signal: SignUi.eventController.signal});
        this.signLaunchButton?.addEventListener('click', event => {
            if (this.signaturePanel) {
                this.signaturePanel.handlePrimaryLaunch(event);
                return;
            }
            this.signatureFlowController.launchQuickSign();
        }, {signal: SignUi.eventController.signal});
    }

    resetNexuProcessModal() {
        this.setNexuPreparing(false);
        this.nexuProcessContent?.replaceChildren();
        this.nexuProcessError?.classList.add('d-none');
        this.nexuProcessError?.replaceChildren();
        this.nexuProcessLoading?.classList.remove('d-none');
    }

    async showNexuPreparation(needsSignAll) {
        if (!this.nexuProcessModal || !this.nexuProcessContent) {
            return false;
        }
        const panel = document.getElementById('es-id-signature-panel-host');
        if (panel && bootstrap.Modal.getInstance(panel)?._isTransitioning) {
            await new Promise(resolve => panel.addEventListener('hidden.bs.modal', resolve, {once: true}));
        }
        this.resetNexuProcessModal();
        const modal = this.nexuProcessModal;
        bootstrap.Modal.getOrCreateInstance(modal, {backdrop: 'static', keyboard: false}).show();
        if (!needsSignAll) {
            this.setNexuPreparing(true);
            return true;
        }
        this.nexuProcessLoading.classList.add('d-none');
        const content = cloneTemplate('es-id-sign-context-template').firstElementChild;
        content.querySelector('[data-sign-password]').remove();
        const legend = document.createElement('legend');
        legend.className = 'fs-6';
        legend.textContent = content.dataset.optionTitle;
        content.querySelector('#es-id-sign-context-scope').prepend(legend);
        const label = content.querySelector('#es-id-sign-context-all-label');
        label.textContent = label.dataset.clientLabel;
        const actions = document.createElement('div');
        actions.id = 'es-id-nexu-context-actions';
        actions.className = 'd-flex justify-content-end gap-2 mt-3';
        const cancel = document.createElement('button');
        cancel.id = 'es-id-nexu-context-cancel';
        cancel.type = 'button';
        cancel.className = 'btn btn-secondary';
        cancel.textContent = content.dataset.cancelLabel;
        const next = document.createElement('button');
        next.id = 'es-id-nexu-context-continue';
        next.type = 'button';
        next.className = 'btn btn-primary';
        next.textContent = content.dataset.continueLabel;
        actions.append(cancel, next);
        content.append(actions);
        this.nexuProcessContent.replaceChildren(content);
        return new Promise(resolve => {
            const canceled = () => resolve(false);
            modal.addEventListener('hidden.bs.modal', canceled, {once: true});
            cancel.addEventListener('click', () => bootstrap.Modal.getInstance(modal).hide(), {once: true});
            next.addEventListener('click', () => {
                this.signatureFlowController.setContextualSignAll(content.querySelector('#es-id-sign-context-all').checked);
                modal.removeEventListener('hidden.bs.modal', canceled);
                this.nexuProcessContent.replaceChildren();
                this.setNexuPreparing(true);
                resolve(true);
            }, {once: true});
        });
    }

    setNexuPreparing(preparing) {
        this.nexuPreparing = preparing;
        this.nexuProcessModal?.querySelector('[data-bs-dismiss="modal"]')?.toggleAttribute('disabled', preparing);
        this.nexuProcessLoading?.classList.toggle('d-none', !preparing);
    }

    showNexuPreparationError(message) {
        this.setNexuPreparing(false);
        const alert = document.createElement('div');
        alert.id = 'es-id-nexu-preparation-error-message';
        alert.className = 'alert alert-danger mb-0';
        alert.setAttribute('role', 'alert');
        alert.textContent = message;
        this.nexuProcessError.replaceChildren(alert);
        this.nexuProcessError.classList.remove('d-none');
    }

    async openNexuProcessModal(ids = [this.signRequestId]) {
        if (!this.nexuProcessModal || !this.nexuProcessContent) {
            return false;
        }
        this.signatureFlowController.resetLaunchUiState();
        this.resetNexuProcessModal();
        const modalElement = this.nexuProcessModal;
        const modalInstance = bootstrap.Modal.getOrCreateInstance(modalElement, {
            backdrop: 'static',
            keyboard: false
        });
        modalInstance.show();
        const source = this.nexuProcessContent;
        source.esNexuUi = this;
        return new Promise(resolve => {
            source.esNexuRequest = {ids, resolve};
            htmx.trigger(source, 'es-nexu-open');
        });
    }

    checkSignOptions() {
        console.info("check sign options");
        if (this.signable) {
            this.ensureSealCertificateSelection();
            this.updateMobileCertTypeVisibility();
            this.refreshDssClientSignStatus().then(status => {
                if (status?.hasRegisteredDssClient === true) {
                    this.applyDssClientSignStatus(status);
                    return;
                }
                this.nexu = this.createNexuClient();
            });
            return this.nexu;
        }
    }

    async refreshDssClientSignStatus() {
        this.dssClientStatus = await Nexu.getDssClientStatus();
        return this.dssClientStatus;
    }

    applyDssClientSignStatus(status) {
        this.dssClientStatus = status;
        if (status?.hasConnectedDssClient === true) {
            this.setNexuCertAvailability(true);
            if (this.currentSignType === 'nexuSign') {
                this.selectCertType("nexuCert", true);
            }
        } else {
            this.setNexuCertAvailability(false);
            if (this.getSelectedCertType() === "nexuCert") {
                this.selectCertType("");
            }
        }
    }

    createNexuClient() {
        return new Nexu(null, null, this.currentSignType, null, null, null, null,
            available => this.setNexuCertAvailability(available));
    }

    setNexuCertAvailability(available) {
        this.setSignatureModeAvailability("nexuCert", available);
        const modeChoice = this.getCertTypeInput("nexuCert")?.closest(".es-signature-mode-choice");
        modeChoice?.querySelectorAll('.es-signature-mode-level').forEach(element => element.hidden = !available);
        modeChoice?.querySelectorAll('.es-signature-mode-unavailable').forEach(element => element.hidden = available);
        setVisible(document.getElementById("nexu_ready_alert"), available);
        setVisible(document.getElementById("es-id-alert-nexu"), !available);
        if (available) {
            setVisible(document.getElementById("es-id-nexu-missing-alert"), false);
            setVisible(document.getElementById("es-id-no-options"), false);
            setVisible(document.getElementById("es-id-select-type-div"), true);
            setVisible(document.getElementById("es-id-signature-panel-submit"), true);
        }
        this.updateMobileCertTypeVisibility();
        this.updateSignTypeLabel();
    }

    setSignatureModeAvailability(value, available) {
        const input = this.getCertTypeInput(value);
        input?.setAttribute("data-mode-available", String(available));
        if (!available && input?.checked) {
            input.checked = false;
        }
        this.signaturePanel?.refresh();
    }

    getCertTypeInput(value) {
        return this.certTypeInputs.find(input => input.value === value) ?? null;
    }

    getSelectedCertType() {
        return this.certTypeInputs.find(input => input.checked)?.value ?? null;
    }

    selectCertType(value, triggerChange = false) {
        this.certTypeInputs.forEach(input => input.checked = false);
        const input = this.getCertTypeInput(value);
        if (input) input.checked = true;
        if (triggerChange && input) {
            input.dispatchEvent(new Event("change", {bubbles: true}));
        }
    }

    ensureSealCertificateSelection() {
        if (!this.sealCertificatSelect) {
            return;
        }

        const currentValue = this.sealCertificatSelect.value;
        if (currentValue != null && currentValue !== "") {
            return;
        }

        const firstOptionValue = this.sealCertificatSelect.options[0]?.value;
        if (firstOptionValue != null && firstOptionValue !== "") {
            this.sealCertificatSelect.value = firstOptionValue;
        }
    }

    getSelectableCertTypeCount() {
        return this.certTypeInputs.filter(input => input.dataset.modeAvailable === "true").length;
    }

    updateMobileCertTypeVisibility() {
        if (!this.toolsBar || !this.certTypeInputs.length) {
            return;
        }
        this.toolsBar.classList.toggle("es-tools-single-cert-type-mobile", this.getSelectableCertTypeCount() === 1);
    }

    hasPendingSignaturePlacement() {
        const signPlacementController = this.workspace?.signPlacementController;
        if (signPlacementController == null) {
            return false;
        }
        if (typeof signPlacementController.hasPendingSignaturePlacement === "function") {
            return signPlacementController.hasPendingSignaturePlacement();
        }
        if (signPlacementController.signRequestParamses == null) {
            return false;
        }
        return Array.from(signPlacementController.signRequestParamses.values()).some(signRequestParams => {
            const signImageNumber = signRequestParams?.signImageNumber == null
                ? null
                : Number.parseInt(signRequestParams.signImageNumber, 10);
            return signRequestParams != null
                && signRequestParams.isSign
                && signImageNumber != null
                && signImageNumber >= 0
                && signImageNumber !== 999999;
        });
    }

    hasValidSelectedCertType() {
        return this.certTypeInputs.some(input => input.checked && !input.matches(':disabled'));
    }

    getSelectedCertTypeLabel() {
        if (!this.hasValidSelectedCertType()) {
            return "";
        }

        return this.certTypeInputs.find(input => input.checked)
            ?.closest('.es-signature-mode-choice')
            ?.querySelector('.es-signature-mode-title')?.textContent.trim() ?? '';
    }

    updateSignTypeLabel() {
        if (!this.signTypeLabel) {
            return;
        }

        const selectedCertTypeLabel = this.getSelectedCertTypeLabel();
        this.signTypeLabel.textContent = selectedCertTypeLabel;
        this.signTypeLabel.classList.toggle("d-none", selectedCertTypeLabel === "");
    }

    syncSignatureStepUi() {
        const signPlacementController = this.workspace?.signPlacementController;
        if (signPlacementController == null) {
            return;
        }
        if (this.currentSignType === 'hiddenVisa') {
            signPlacementController.goStep2();
            return;
        }
        if (typeof signPlacementController.refreshSteps === "function") {
            signPlacementController.refreshSteps();
            return;
        }
        if (this.hasPendingSignaturePlacement()) {
            signPlacementController.goStep2();
            return;
        }
        signPlacementController.goStep1();
    }

    initMobileCertTypeVisibility() {
        if (!this.certTypeInputs.length || !this.toolsBar) {
            return;
        }

        this.updateMobileCertTypeVisibility();

        SignUi.resizeController?.abort();
        SignUi.resizeController = new AbortController();
        window.addEventListener('resize', () => this.updateMobileCertTypeVisibility(),
            {signal: SignUi.resizeController.signal});

        this.updateSignTypeLabel();
    }

    checkAfterChangeSignType() {
        let self = this;
        const value = this.getSelectedCertType();
        if(value == null) {
            this.checkSignOptions();
            this.syncSignatureStepUi();
            this.updateMobileCertTypeVisibility();
            this.updateSignTypeLabel();
            return;
        }
        if(value === "nexuCert") {
            if (this.dssClientStatus?.hasRegisteredDssClient === true) {
                if (this.dssClientStatus?.hasConnectedDssClient === true) {
                    this.setNexuCertAvailability(true);
                } else {
                    this.setNexuCertAvailability(false);
                    esupDialog.alert({
                        dialogType: 'warning',
                        message: cloneTemplate('es-id-dss-unavailable-template').firstElementChild,
                        callback: () => {
                            this.selectCertType("");
                            this.checkAfterChangeSignType();
                        }
                    });
                }
                this.syncSignatureStepUi();
                this.updateMobileCertTypeVisibility();
                this.updateSignTypeLabel();
                return;
            }
            if (this.nexu == null) {
                this.refreshDssClientSignStatus().then(status => {
                    if (status?.hasRegisteredDssClient === true) {
                        this.applyDssClientSignStatus(status);
                        return;
                    }
                    this.nexu = this.createNexuClient();
                });
                return;
            }
            this.nexu.checkNexuClient().then(function (e) {
                console.info("Esup-DSS-Client est lancé !");
                self.setNexuCertAvailability(true);
                if (self.currentSignType === 'nexuSign') {
                    self.selectCertType("nexuCert");
                }
            }).catch(function (e) {
                console.info("Esup-DSS-Client non lancé !");
                console.info(e);
                self.setNexuCertAvailability(false);
                esupDialog.alert({
                    dialogType: 'warning',
                    message: cloneTemplate('es-id-dss-missing-template').firstElementChild,
                    callback: function () {
                        self.selectCertType("");
                        self.checkAfterChangeSignType();
                    }
                });
            });
        }
        if (value !== "userCert") {
            this.signatureFlowController.setContextualPassword("");
        }
        document.getElementById("nexuCheck")?.classList.toggle('d-none', value !== "nexuCert");
        setVisible(document.getElementById("es-id-alert-sign-present"), value === "imageStamp");
        if (value === "sealCert") {
            this.ensureSealCertificateSelection();
        }
        document.getElementById("es-id-seal-choose")?.classList.toggle('d-none', value !== "sealCert");
        this.syncSignatureStepUi();
        this.updateMobileCertTypeVisibility();
        this.updateSignTypeLabel();
    }

    copy() {
        let copyText = document.getElementById("exportUrl");
        let textArea = document.createElement("textarea");
        textArea.value = copyText.textContent;
        document.body.appendChild(textArea);
        textArea.select();
        document.execCommand("Copy");
        textArea.remove();
    }

    async insertStep(next = null) {
        console.info("check insert step");
        let signRequestId = this.signRequestId;
        let csrf = this.csrf;
        let step = new Step();
        let recipientsEmails = document.getElementById('es-id-recipients-emails')?.slim?.getSelected?.() ?? [];
        if(recipientsEmails.length === 0 ) {
            document.getElementById('es-id-infinite-form-submit')?.click();
            return;
        }
        recipientsEmails.forEach(function(email) {
            let recipient = new Recipient();
            recipient.email = email;
            const externalUser = SelectUser.getExternalUserInfo("es-id-recipients-emails", email);
            recipient.name = externalUser.name ?? "";
            recipient.firstName = externalUser.firstName ?? "";
            recipient.phone = externalUser.phone ?? "";
            recipient.forceSms = externalUser.forceSms ?? false;
            step.recipients.push(recipient);
        });

        let self = this;
        this.signComment = document.getElementById("es-id-sign-comment");
        step.stepNumber = this.currentStepNumber;
        step.allSignToComplete = document.getElementById('allSignToComplete')?.checked ?? false;
        step.multiSign = document.getElementById('multiSign')?.checked ?? false;
        step.autoSign = document.getElementById('es-id-auto-sign')?.checked ?? false;
        step.signType = document.getElementById('es-id-repeatable-sign-type')?.value ?? document.getElementById('es-id-sign-type-hidden')?.value;
        step.repeatable = true;
        let url;
        if(self.isOtp== null || !self.isOtp) {
            url = "/user/signrequests/add-repeatable-step/" + signRequestId + "?" + csrf.parameterName + "=" + csrf.token
        } else {
            url = "/otp/signrequests/add-repeatable-step/" + signRequestId + "?" + csrf.parameterName + "=" + csrf.token
        }
        try {
            const response = await fetch(url, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    'Content-Type': "application/json"
                },
                body: JSON.stringify(step)
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            self.signatureFlowController.setContextualPassword("");
            self.signatureFlowController.launchSign(next);
        } catch (error) {
            esupDialog.alert({dialogType: 'error', message: globalThis.esupMessage('dialog.message.addStepFailed')});
        }
    }

    normalizeInteger(value, fallback = 0, min = null) {
        let normalized = Number.parseInt(value, 10);
        if (Number.isNaN(normalized)) {
            normalized = fallback;
        }
        if (min != null && normalized < min) {
            normalized = min;
        }
        return normalized;
    }

    normalizeFloat(value, fallback = 1, min = null) {
        let normalized = Number.parseFloat(value);
        if (!Number.isFinite(normalized)) {
            normalized = fallback;
        }
        if (min != null && normalized < min) {
            normalized = min;
        }
        return Math.round(normalized * 1000) / 1000;
    }

    getBrowserZoom() {
        return 1 || 1;
    }

}

document.addEventListener('htmx:config:request', event => {
    const ctx = event.detail.ctx;
    if (!ctx.sourceElement.esNexuUi) return;
    ctx.nexuUi = ctx.sourceElement.esNexuUi;
    ctx.nexuRequest = ctx.sourceElement.esNexuRequest;
    for (const id of ctx.nexuRequest.ids) ctx.request.body.append('ids', id);
});
document.addEventListener('htmx:after:swap', event => {
    const ctx = event.detail.ctx;
    if (!ctx.nexuUi || !ctx.response?.raw.ok || ctx.error) return;
    try {
        ctx.nexuUi.nexuProcessLoading?.classList.add('d-none');
        NexuProcessUi.initWithin(ctx.nexuUi.nexuProcessModal);
    } catch (error) { ctx.error = error; }
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    if (!ctx.nexuRequest) return;
    const success = ctx.response?.raw.ok === true && !ctx.error && ctx.status === 'swapped';
    if (!success) {
        ctx.nexuUi.showNexuPreparationError(globalThis.esupMessage('nexu.error.loadInterface'));
    }
    ctx.nexuRequest.resolve(success);
});
