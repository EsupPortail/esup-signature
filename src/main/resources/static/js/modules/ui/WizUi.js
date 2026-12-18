import {initSelectTags} from "../utils/SelectTags.js?version=@resource.version@";
import {initOtpMethods} from "../utils/SlimSelect.js?version=@resource.version@";
import {htmx} from "../utils/Htmx.js?version=@resource.version@";
import {cloneTemplate} from "../utils/DomTemplates.js?version=@resource.version@";
import {default as FilesInput} from "../utils/FilesInput.js?version=@resource.version@";
import {default as SelectUser} from "../utils/SelectUser.js?version=@resource.version@";
import NotificationCenter from "./NotificationCenter.js?version=@resource.version@";
import {syncSignLevelControls, syncSignLevelRange} from "./SignLevelUi.js?version=@resource.version@";
import {Step} from "../../prototypes/Step.js?version=@resource.version@";
import {setVisible} from "../utils/DomGeometry.js?version=@resource.version@";
import {Recipient} from "../../prototypes/Recipient.js?version=@resource.version@";

function message(key) {
    return globalThis.esupMessage?.(key) ?? key;
}

export class WizUi {
    workflowErrorMessage(details) {
        const fragment = cloneTemplate('es-id-message-details-template');
        fragment.querySelector('[data-message]').textContent = message('wizard.error.workflowStart');
        fragment.querySelector('[data-details]').textContent = details;
        return fragment.firstElementChild;
    }

    constructor(workflowId, div, csrf, maxSize) {
        this.workflowId = workflowId;
        this.newSignBookId = "";
        this.newWorkflowId = "";
        this.div = div;
        this.div.esWizard = this;
        this.csrf = csrf;
        this.maxSize = maxSize;
        this.pending = false;
        this.input = null;
        this.files = null;
        this.fileInput = null;
        this.recipientCCSelect = null;
        this.recipientsEmailsSelect = null;
        this.form = null;
        this.close = false;
        this.end = false;
        this.start = false;
        this.selfSignStartSubmitted = false;
        this.savingWorkflow = false;
        this.modal = this.div.closest('.modal');
        setVisible(document.querySelector('#es-id-save-step'), false);
        this.initListeners();
    }

    initListeners() {
        this.modalController?.abort();
        this.modalController = new AbortController();
        const options = {signal: this.modalController.signal};
        this.modal.addEventListener('hide.bs.modal', event => {
            if (this.savingWorkflow) event.preventDefault();
        }, options);
        this.modal.addEventListener('hidden.bs.modal', e => this.checkOnModalClose(), options);
        this.modal.addEventListener('shown.bs.modal', () => {
            this.syncWizardSignLevelControls();
            this.requestModalFocus();
        }, options);
        const signTypeControls = 'select[name="signType"], input[type="radio"][name="signType"]';
        this.modal.addEventListener('change', e => {
            if (e.target.matches(signTypeControls)) this.syncWizardSignLevelControls(e.target);
        }, options);
    }

    syncWizardSignLevelControls(signTypeSelect = null) {
        const modalElement = this.modal;
        if (modalElement == null) {
            return;
        }
        const selectedSignType = signTypeSelect ?? modalElement.querySelector('select[name="signType"], input[name="signType"]:checked');
        const levelsContainer = modalElement.querySelector('#es-id-wiz-sign-levels');
        syncSignLevelControls(
            selectedSignType,
            levelsContainer,
            modalElement.querySelector('select[name="minSignLevel"]'),
            modalElement.querySelector('select[name="maxSignLevel"]')
        );
        const sealOptions = modalElement.querySelector('#es-id-wiz-seal-options');
        if (sealOptions != null) {
            sealOptions.style.display = selectedSignType?.value === 'visa' ? '' : 'none';
        }
    }

    requestModalFocus(options = {}) {
        const modalElement = this.modal;
        if (modalElement == null) {
            return false;
        }
        const invalid = Array.from(modalElement.querySelectorAll('[aria-invalid="true"], .is-invalid'))
            .find(element => !element.disabled && element.getClientRects().length > 0);
        if (invalid) {
            invalid.focus();
            return true;
        }
        const heading = modalElement.querySelector('.modal-header .modal-title');
        if (heading && options.stepStart) {
            heading.setAttribute('tabindex', '-1');
            heading.focus();
            return true;
        }
        if (typeof window.esupFocusModalContent === 'function') {
            return window.esupFocusModalContent(modalElement, {
                attempts: options.attempts ?? 20,
                delay: options.delay ?? 80
            });
        }
        const fallbackCandidate = modalElement.querySelector('[autofocus], input:not([type="hidden"]), select, textarea, button:not(.btn-close), [href], [tabindex]:not([tabindex="-1"])');
        if (fallbackCandidate != null) {
            fallbackCandidate.focus({preventScroll: true});
            return true;
        }
        modalElement.focus({preventScroll: true});
        return false;
    }

    focusVisibleFilePicker(selectors = ['file-pond', '.btn-file', '.file-drop-zone', '#es-id-fast-sign-button', '#es-id-fast-form-close'], options = {}) {
        const modalElement = this.modal;
        if (modalElement == null) {
            return false;
        }
        const attempts = options.attempts ?? 20;
        const delay = options.delay ?? 80;
        const isVisible = element => element != null
            && element.getClientRects().length > 0
            && window.getComputedStyle(element).display !== 'none'
            && window.getComputedStyle(element).visibility !== 'hidden'
            && !element.disabled;
        const tryFocus = remainingAttempts => {
            for (const selector of selectors) {
                const element = modalElement.querySelector(selector);
                if (isVisible(element)) {
                    if (element.tagName === 'FILE-POND') {
                        element.shadowRoot?.querySelector('button[data-browse]')?.focus();
                    } else {
                        element.focus();
                    }
                    return true;
                }
            }
            if (remainingAttempts <= 0) {
                return this.requestModalFocus();
            }
            window.setTimeout(() => tryFocus(remainingAttempts - 1), delay);
            return false;
        };
        return tryFocus(attempts);
    }

    listenHelpMarkAsReadButton(btn) {
        console.debug("debug - " + "listen to" + btn);
        btn.addEventListener('click', e => this.markHelpAsRead(e));
    }

    async markHelpAsRead(e) {
        let id = e.target.id.split('_')[1];
        console.info("mark help as read message " + id);
        try {
            const response = await fetch('/user/users/mark-help-as-read/' + id, {
                method: 'POST',
                headers: {
                    [document.querySelector('meta[name="_csrf_header"]').content]: document.querySelector('meta[name="_csrf"]').content,
                    'X-Requested-With': 'XMLHttpRequest'
                }
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
        } catch (error) {
            console.debug('Unable to mark message as read', error);
        }
    }


    prepareFragmentRequest(ctx, event) {
        ctx.wizard = this;
        ctx.wizardStart = ctx.sourceElement.dataset.esWizardStart;
        ctx.wizardAction = ctx.sourceElement.dataset.esWizardAction;
        if (ctx.wizardStart) return;
        if (ctx.wizardAction === 'delete-step') {
            this.end = this.start = this.close = false;
            return;
        }
        if (!['next-step', 'add-step'].includes(ctx.wizardAction)) return;
        const form = ctx.wizardAction === 'next-step' ? '#es-id-start-workflow-form' : '#es-id-wiz-step-form';
        if (ctx.wizardAction === 'next-step') {
            const url = new URL(ctx.request.action, document.baseURI);
            url.pathname += '/' + encodeURIComponent(this.newSignBookId);
            url.searchParams.set('workflowId', this.workflowId || 0);
            ctx.request.action = url.pathname + url.search;
        } else {
            this.end = ctx.sourceElement.dataset.esWizardEnd === 'true';
            this.start = ctx.sourceElement.dataset.esWizardStartNow === 'true';
            const recipients = this.div.querySelector('#es-id-recipients-emails-1');
            if (!this.end && recipients?.required && recipients.slim?.getSelected().length === 0) {
                event.preventDefault();
                this.div.querySelector('#es-id-wiz-participants-error').hidden = false;
                recipients.slim.render.main.main.setAttribute('aria-invalid', 'true');
                recipients.slim.render.main.main.focus();
                return;
            }
            if (this.end) this.disableButtons();
            const url = new URL(ctx.request.action, document.baseURI);
            for (const key of ['end', 'start', 'close']) url.searchParams.set(key, this[key]);
            ctx.request.action = url.pathname + url.search;
        }
        ctx.request.headers['Content-Type'] = 'application/json';
        ctx.request.body = JSON.stringify(this.buildSteps(this.div.querySelectorAll(form)));
    }

    initializeFragment(ctx) {
        if (!ctx.response?.raw.ok || ctx.error) return;
        if (!this.modal.classList.contains('show')) {
            this.modal.addEventListener('shown.bs.modal', () => {
                try { this.initializeFragment(ctx); }
                catch (error) {
                    ctx.error = error;
                    this.handleFragmentFailure(ctx);
                }
            }, {once: true, signal: this.modalController.signal});
            return;
        }
        this.div.querySelectorAll('select.es-slim-select-tags').forEach(select => initSelectTags(select));
        switch (ctx.wizardStart) {
            case 'self': this.selfSignDisplayForm(); break;
            case 'fast':
                this.fastSignDisplayForm();
                this.manageMinMaxLevels();
                this.afterDisplay?.(this);
                this.afterDisplay = null;
                break;
            case 'workflow': this.workflowSignDisplayForm(); this.manageMinMaxLevels(); break;
            case 'form': this.startFormDisplayForm(); break;
            default:
                if (ctx.wizardAction === 'save-workflow') this.saveWorkflowDisplay();
                else this.workflowSignNextStepDisplay();
        }
        this.syncWizardProgress();
        this.requestModalFocus({stepStart: true});
    }

    syncWizardProgress(stepNumber = null) {
        this.div.querySelectorAll('.es-wizard-progress').forEach(progress => {
            const steps = Array.from(progress.children);
            let current = steps.findIndex(step => step.classList.contains('active'));
            if (stepNumber != null) current = stepNumber - 1;
            steps.forEach((step, index) => {
                step.classList.toggle('active', index === current);
                step.classList.toggle('complete', index < current);
                step.classList.toggle('disabled', index > current);
                if (index === current) step.setAttribute('aria-current', 'step');
                else step.removeAttribute('aria-current');
            });
        });
    }

    handleFragmentFailure(ctx) {
        if (ctx.response?.raw.ok && !ctx.error) return;
        const error = ctx.error ?? new Error(ctx.text || `HTTP ${ctx.response?.status}`);
        error.responseText = ctx.text;
        if (ctx.wizardStart === 'workflow') {
            this.forceCloseModal(() => NotificationCenter.showSnackbar(this.getAjaxErrorMessage(error, message('wizard.error.workflowLaunch')), 'error'));
        } else if (ctx.wizardAction === 'next-step') {
            this.div.querySelector('#es-id-workflow-form-submit')?.click();
        } else if (ctx.wizardAction === 'add-step' || ctx.wizardAction === 'delete-step') {
            this.enableButtons();
            this.div.querySelector('#es-id-wiz-step-form-submit')?.click();
        } else console.debug('Unable to load wizard fragment', error);
    }

    selfSignDisplayForm() {
        let self = this;
        this.input = document.querySelector("#es-id-multipart-files");
        this.fileInput = new FilesInput(this.input, this.maxSize, this.csrf, null, false, null);
        this.fileInput.input.addEventListener("filebatchuploadsuccess", async function(e) {
            if(self.selfSignStartSubmitted) {
                return;
            }
            self.selfSignStartSubmitted = true;
            try {
                const response = await fetch("/user/wizard/start-self-sign/" + self.newSignBookId + "?" + self.csrf.parameterName + "=" + self.csrf.token, {
                    method: 'POST',
                    headers: {
                        'X-Requested-With': 'XMLHttpRequest',
                    },
                    body: self.getRequestTagParameters()
                });
                if (!response.ok) {
                    throw new Error(`HTTP ${response.status}`);
                }
                location.href = "/user/signbooks/" + self.newSignBookId;
            } catch (error) {
                self.selfSignStartSubmitted = false;
                self.enableButtons();
            }
        }, {signal: this.fileInput.abortController.signal});
        this.fileInput.input.addEventListener("fileuploaderror", function(e) {
            self.enableButtons();
        }, {signal: this.fileInput.abortController.signal});
        document.querySelector("#es-id-fast-sign-button")?.addEventListener('click', e => self.wizCreateSign("self"));
        this.div.querySelector("#es-id-fast-form-cancel")?.addEventListener('click', () => window.location.reload());
        this.focusVisibleFilePicker();
    }

    getRequestTagParameters() {
        const parameters = new URLSearchParams();
        const select = this.div.querySelector('#es-wizard-self-tags, #es-wizard-fast-tags');
        if (select != null) {
            parameters.set('updateTags', 'true');
            Array.from(select.selectedOptions).forEach(option => parameters.append('tagIds', option.value));
        }
        return parameters;
    }

    async wizCreateSign(type) {
        console.info("create signbook");
        this.disableButtons();
        let self = this;
        if(this.hasSignBookId()) {
            this.uploadSignFilesOrSubmit();
            return;
        }
        try {
            const response = await fetch("/user/wizard/wiz-create-sign/" + type + "?" + self.csrf.parameterName + "=" + self.csrf.token, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: "application/json"
                },
                body: this.getRequestTagParameters()
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            const signBookId = await response.json();
            self.newSignBookId = signBookId;
            self.fileInput.signBookId = self.newSignBookId;
            self.uploadSignFilesOrSubmit();
        } catch (error) {
            document.querySelector("#es-id-fast-form-submit")?.click();
            self.enableButtons();
        }
    }

    uploadSignFilesOrSubmit() {
        this.fileInput.signBookId = this.newSignBookId;
        let fileCount = this.fileInput.adapter.command('getFilesCount');
        if(fileCount > 0) {
            this.files = this.fileInput.adapter.command('getFileList');
            this.fileInput.adapter.command('upload');
        } else {
            if(this.getStoredFilesCount() > 0) {
                this.fileInput.input.addEventListener('filebatchselected', event => this.fileInput.adapter.command('upload'), {signal: this.fileInput.abortController.signal});
                this.fileInput.adapter.command('clear');
                this.fileInput.adapter.command('clearFileStack');
                this.fileInput.adapter.command('readFiles', this.files);
            } else {
                document.querySelector("#es-id-fast-form-submit")?.click();
                this.enableButtons();
            }
        }
    }

    hasSignBookId() {
        return this.newSignBookId != null && this.newSignBookId !== "";
    }

    getStoredFilesCount() {
        if (this.files == null) {
            return 0;
        }
        if (typeof this.files.size === "function") {
            return this.files.size();
        }
        if (this.files.length != null) {
            return this.files.length;
        }
        return Object.keys(this.files).length;
    }

    disableButtons(submitButton = null) {
        this.fileInput?.adapter.setControlsDisabled(true);
        if (submitButton != null) {
            this.activeSubmitButton = submitButton;
        }
        if (this.div.querySelector('#es-id-wiz-self-sign-progress')) this.syncWizardProgress(2);
        if (this.div.querySelector('#es-id-wiz-fast-sign-progress')) this.syncWizardProgress(3);
        document.querySelectorAll("#es-id-send-form-button").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-fast-sign-button").forEach(button => button.disabled = true);
        document.querySelectorAll(".send-form-spinner").forEach(spinner => {
            let showSpinner = true;
            if (this.activeSubmitButton != null) {
                showSpinner = this.activeSubmitButton.contains(spinner);
            }
            spinner.classList.toggle('d-none', !showSpinner);
        });
        document.querySelectorAll("#es-id-fast-form-close").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-send-draft-button").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-send-pending-button").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-end-workflow-sign").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-end-workflow-sign-start").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-save-step").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-wiz-end").forEach(button => button.disabled = true);
        document.querySelectorAll("#es-id-wiz-start-button").forEach(button => button.disabled = true);
        this.div.querySelectorAll('#es-id-fast-sign-next, #es-id-fast-sign-previous').forEach(button => button.disabled = true);
        document.querySelectorAll('button[aria-label="Close"]').forEach(button => button.disabled = true);
    }

    enableButtons() {
        this.fileInput?.adapter.setControlsDisabled(false);
        this.activeSubmitButton = null;
        if (this.div.querySelector('#es-id-wiz-self-sign-progress')) this.syncWizardProgress(1);
        if (this.div.querySelector('#es-id-wiz-fast-sign-progress')) this.syncWizardProgress(this.fastSignStep ?? 1);
        document.querySelectorAll(".send-form-spinner").forEach(spinner => spinner.classList.add("d-none"));
        document.querySelectorAll("#es-id-fast-sign-button").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-send-form-button").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-fast-form-close").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-send-draft-button").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-send-pending-button").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-end-workflow-sign").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-end-workflow-sign-start").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-save-step").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-wiz-end").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-wiz-start-button").forEach(button => button.disabled = false);
        this.div.querySelectorAll('#es-id-fast-sign-next, #es-id-fast-sign-previous').forEach(button => button.disabled = false);
        document.querySelectorAll('button[aria-label="Close"]').forEach(button => button.disabled = false)
    }

    resetFastSignAfterError() {
        this.pending = false;
        this.newSignBookId = "";
        this.files = null;
        if(this.fileInput != null) {
            this.fileInput.signBookId = null;
        }
        if(this.input != null) {
            try {
                this.fileInput.adapter.command('cancel');
            } catch (e) {
                console.debug("fileinput cancel skipped", e);
            }
            try {
                this.fileInput.adapter.command('clear');
                this.fileInput.adapter.command('clearFileStack');
                this.fileInput.adapter.command('unlock');
            } catch (e) {
                console.debug("fileinput reset skipped", e);
            }
            this.input.value = '';
        }
        if(this.fileInput != null) {
            this.fileInput.updateZipOptionVisibility();
        }
        this.enableButtons();
        document.querySelectorAll("#es-id-send-draft-button").forEach(button => button.disabled = false);
        document.querySelectorAll("#es-id-send-pending-button").forEach(button => button.disabled = false);
    }

    fastStartSign(afterDisplay = null) {
        this.afterDisplay = afterDisplay;
        this.div.esWizard = this;
        htmx.trigger(this.div, 'es-wizard-load');
    }

    fastSignDisplayForm() {
        this.bindExpirationControls('fast');
        this.div.querySelector('#es-id-wiz-comment-1')?.addEventListener('focus', event => event.currentTarget.placeholder = '');
        this.input = document.querySelector("#es-id-multipart-files");
        let self = this;
        this.fileInput = new FilesInput(this.input, this.maxSize, this.csrf, null, false, null);
        if(document.querySelector("#es-id-recipients-emails-1") != null) {
            self.recipientsEmailsSelect = new SelectUser("es-id-recipients-emails-1", null, null, this.csrf);
        }
        if(document.querySelector("#es-id-recipients-cc-emails") != null) {
            self.recipientCCSelect = new SelectUser("es-id-recipients-cc-emails", null, null, this.csrf);
        }
        this.fileInput.input.addEventListener("filebatchuploadsuccess", e => this.fastSignSubmitDatas(), {signal: this.fileInput.abortController.signal});
        this.fileInput.input.addEventListener("fileuploaderror", function(e) {
            self.enableButtons();
        }, {signal: this.fileInput.abortController.signal});
        document.querySelector("#es-id-send-draft-button")?.addEventListener('click', function(event) {
            if (!self.validateFastSignStep(1) || !self.validateFastSignStep(2)) return;
            self.disableButtons(event.currentTarget);
            self.pending = false;
            self.wizCreateSign("fast");
        });
        document.querySelector("#es-id-send-pending-button")?.addEventListener('click', function(event) {
            if (!self.validateFastSignStep(1) || !self.validateFastSignStep(2)) return;
            self.disableButtons(event.currentTarget);
            self.pending = true;
            self.wizCreateSign("fast");
        });
        const root = this.div;
        root.querySelectorAll('input[name="signType"]').forEach(input => {
            input.addEventListener('change', () => this.syncFastSignOptions());
        });
        const updateAllSignToComplete = () => {
            const checkbox = root.querySelector('#es-id-wiz-all-sign-to-complete-1');
            checkbox.disabled = !root.querySelector('#es-id-single-steps-true-1').checked;
            if (checkbox.disabled) checkbox.checked = false;
        };
        root.querySelectorAll('input[name="singleStep"]').forEach(input => {
            input.addEventListener('change', updateAllSignToComplete);
        });
        updateAllSignToComplete();
        this.initializeStepControls();
        this.syncFastSignOptions();
        this.initFastSignSteps();
        this.requestModalFocus();
    }

    syncFastSignOptions() {
        const root = this.div;
        const selected = root.querySelector('input[name="signType"]:checked');
        root.querySelectorAll('input[name="signType"]').forEach(input => {
            input.closest('.es-signature-mode-choice').classList.toggle('active', input.checked);
        });
        const verification = selected?.value === 'hiddenVisa';
        const multiSign = root.querySelector('#es-id-wiz-multi-sign-1');
        multiSign.checked = !verification;
        multiSign.disabled = verification;
        root.querySelector('#es-id-wiz-single-sign-with-annotation-1').checked = !verification;
        this.toggleAnnotationOption(multiSign);
        this.syncWizardSignLevelControls(selected);
    }

    initFastSignSteps() {
        const root = this.div;
        const next = root.querySelector('#es-id-fast-sign-next');
        root.querySelector('#es-id-fast-sign-previous').addEventListener('click', () => this.showFastSignStep(1));
        next.addEventListener('click', () => {
            if (this.validateFastSignStep(1)) this.showFastSignStep(2);
        });
        root.querySelector('#es-id-update-fast-sign').addEventListener('submit', event => {
            event.preventDefault();
            const button = this.fastSignStep === 1 ? next : root.querySelector('#es-id-send-pending-button');
            if (!button.disabled) button.click();
        });
        this.showFastSignStep(1, false);
    }

    showFastSignStep(stepNumber, focus = true) {
        const root = this.div;
        this.fastSignStep = stepNumber;
        for (const number of [1, 2]) {
            const active = number === stepNumber;
            root.querySelector(`#es-id-fast-sign-step-${number}`).classList.toggle('d-none', !active);
        }
        this.syncWizardProgress(stepNumber);
        root.querySelector('#es-id-fast-sign-next').classList.toggle('d-none', stepNumber === 2);
        for (const selector of ['#es-id-fast-sign-previous', '#es-id-send-draft-button', '#es-id-send-pending-button']) {
            root.querySelector(selector).classList.toggle('d-none', stepNumber === 1);
        }
        if (focus) {
            const panel = root.querySelector(`#es-id-fast-sign-step-${stepNumber}`);
            panel.setAttribute('tabindex', '-1');
            panel.focus({preventScroll: true});
            panel.closest('.modal-body').scrollTo({top: 0, behavior: 'instant'});
        }
    }

    validateFastSignStep(stepNumber) {
        const panel = this.div.querySelector(`#es-id-fast-sign-step-${stepNumber}`);
        const invalid = Array.from(panel.querySelectorAll('input, select, textarea, file-pond'))
            .find(control => (control.willValidate || control.tagName === 'FILE-POND') && !control.validity.valid);
        if (invalid != null) {
            this.showFastSignStep(stepNumber, false);
            invalid.reportValidity();
            return false;
        }
        return true;
    }

    async fastSignSubmitDatas() {
        let self = this;

        const multiSign = document.querySelector("#es-id-wiz-multi-sign-1")?.checked ?? false;
        const singleSignWithAnnotation = document.querySelector("#es-id-wiz-single-sign-with-annotation-1")?.checked ?? false;
        const singleStep= document.querySelector('input[name="singleStep"]:checked')?.value === 'true';
        try {
            const steps = this.buildSteps(document.querySelectorAll("#es-id-update-fast-sign"));
            const response = await fetch('/user/wizard/update-fast-sign/' + this.newSignBookId + '?multiSign=' + multiSign + '&singleStep=' + singleStep + '&singleSignWithAnnotation=' + singleSignWithAnnotation + '&pending=' + self.pending + '&' + this.csrf.parameterName + '=' + this.csrf.token + '&' + this.getRequestTagParameters().toString(), {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    Accept: 'text/plain',
                    'X-Requested-With': 'XMLHttpRequest'
                },
                body: JSON.stringify(steps)
            });
            if (!response.ok) {
                const responseText = await response.text();
                const error = new Error(responseText || `HTTP ${response.status}`);
                error.responseText = responseText;
                throw error;
            }
            location.href = "/user/signbooks/" + self.newSignBookId;
        } catch (e) {
            if (e.responseText) {
                let signBookId = self.newSignBookId;
                esupDialog.alert({
                    dialogType: 'error',
                    message: self.workflowErrorMessage(e.responseText),
                    callback: async function () {
                        if (signBookId !== "") {
                            try {
                                const response = await fetch("/ws-secure/global/silent-delete-signbook/" + signBookId + "?" + self.csrf.parameterName + "=" + self.csrf.token, {
                                    method: 'DELETE',
                                    headers: {
                                        'X-Requested-With': 'XMLHttpRequest',
                                    },
                                    cache: 'no-store'
                                });
                                if (!response.ok) {
                                    throw new Error(`HTTP ${response.status}`);
                                }
                            } catch (error) {
                                console.debug('Request failed', error);
                            } finally {
                                self.resetFastSignAfterError();
                            }
                        } else {
                            self.resetFastSignAfterError();
                        }
                    }
                });
            } else {
                NotificationCenter.showSnackbar(message('wizard.error.workflowStart'), 'error');
                self.enableButtons();
            }
        }

    }


    workflowSignDisplayForm() {
        let self = this;
        this.bindExpirationControls('custom');
        this.div.querySelector('#es-id-comment-wiz')?.addEventListener('focus', event => event.currentTarget.placeholder = '');
        this.input = document.getElementById("multipartFiles_" + this.workflowId);
        if(!this.workflowId) this.input = document.querySelector("#multipartFiles_0");
        if(this.input == null) {
            return;
        }
        this.newSignBookId = this.input.dataset.esSignbookId;
        this.fileInput = new FilesInput(this.input, this.maxSize, this.csrf, null, false, this.newSignBookId);
        if(document.querySelector("#es-id-recipients-cc-emails") != null) {
            this.recipientCCSelect = new SelectUser("es-id-recipients-cc-emails", null, null, this.csrf);
        }
        this.fileInput.input.addEventListener("filebatchuploadsuccess", function(e) {
            self.workflowSignNextStep();
        }, {signal: this.fileInput.abortController.signal});
        this.fileInput.input.addEventListener("fileuploaderror", function(e) {
            self.enableButtons();
        }, {signal: this.fileInput.abortController.signal});
        document.querySelector("#es-id-wiz-start-button")?.addEventListener('click', async function (){
            if (!self.validateExpirationControls('custom')) return;
            self.disableButtons();
            let fileCount = self.fileInput.adapter.command('getFilesCount');
            if(fileCount > 0) {
                if(self.hasSignBookId()) {
                    self.fileInput.signBookId = self.newSignBookId;
                    self.fileInput.adapter.command("upload")
                    return;
                }
                let title = document.querySelector("#es-id-title-wiz")?.value ?? "";
                let comment = document.querySelector("#es-id-comment-wiz")?.value;
                try {
                    const response = await fetch('/user/wizard/wiz-create-workflow-sign?workflowId=' + self.workflowId + "&title=" + encodeURIComponent(title) + "&comment=" + encodeURIComponent(comment ?? '') + "&" + self.csrf.parameterName + "=" + self.csrf.token, {
                        method: 'POST',
                        headers: {
                            'X-Requested-With': 'XMLHttpRequest',
                            Accept: "application/json"
                        }
                    });
                    if (!response.ok) {
                        throw new Error(`HTTP ${response.status}`);
                    }
                    const signBookId = await response.json();
                    self.newSignBookId = signBookId;
                    self.fileInput.signBookId = self.newSignBookId;
                    self.fileInput.adapter.command("upload");
                } catch (error) {
                    self.enableButtons();
                }
            } else {
                document.querySelector("#es-id-start-workflow-submit")?.click();
                self.enableButtons();
            }
        });
        document.querySelectorAll('button[id^="markHelpAsReadButton_"]').forEach(button => this.listenHelpMarkAsReadButton(button));
        this.requestModalFocus();
    }



    workflowSignNextStep() {
        this.div.esWizard = this;
        const nextButton = this.div.querySelector('#es-id-wiz-start-button');
        htmx.trigger(nextButton, 'es-wizard-next');
    }

    workflowSignNextStepDisplay() {
        console.info("Last workflow step");
        let self = this;
        self.manageMinMaxLevels();
        document.querySelectorAll('select[id^="es-id-recipients-emails-"]').forEach(select => {
            self.recipientsEmailsSelect = new SelectUser(select.id, select.dataset.esMaxRecipient, null, self.csrf);
        });
        if(document.querySelector("#es-id-target-emails-select") != null) {
            new SelectUser("es-id-target-emails-select", null, null, this.csrf);
        }
        if(document.querySelector("#es-id-recipients-cc-emails") != null) {
            this.recipientCCSelect = new SelectUser("es-id-recipients-cc-emails", null, null, this.csrf);
        }
        let workflowIdInput = document.querySelector("#es-id-workflow-id");
        if(workflowIdInput != null) {
            this.newWorkflowId = workflowIdInput.value;
        }
        const workflowStepForm = document.querySelector("#es-id-wiz-step-form");
        const initialWorkflowStepFormState = this.getWorkflowStepFormState(workflowStepForm);
        const updateFormState = () => {
            window.setTimeout(() => {
                const formChanged = this.getWorkflowStepFormState(workflowStepForm) !== initialWorkflowStepFormState;
                document.querySelectorAll("#es-id-end-workflow-sign, #es-id-end-workflow-sign-start").forEach(button => button.disabled = formChanged);
            }, 0);
        };
        workflowStepForm?.addEventListener('input', updateFormState);
        workflowStepForm?.addEventListener('change', updateFormState);
        this.initializeStepControls();
        document.querySelector("#es-id-wiz-exit")?.addEventListener('click', e => this.wizardExit());
        document.querySelector("#es-id-save-workflow-form")?.addEventListener('submit', event => {
            event.preventDefault();
            this.saveWorkflow();
        });
        document.querySelector("#es-id-save-workflow")?.addEventListener('click', e => this.saveWorkflow());
        document.querySelector("#es-id-send-draft-button")?.addEventListener('click', e => this.workflowSignSubmitLastStepData(false, e.currentTarget));
        document.querySelector("#es-id-send-pending-button")?.addEventListener('click', e => this.workflowSignSubmitLastStepData(true, e.currentTarget));
        this.requestModalFocus();
    }

    getWorkflowStepFormState(form) {
        const fields = Array.from(form?.querySelectorAll('input:not([type="submit"]), select, textarea, button:not([type="submit"])') ?? [], (field, index) => {
            const type = (field.getAttribute('type') || field.tagName).toLowerCase();
            let value = field.value;
            if (type === 'checkbox' || type === 'radio') value = field.checked;
            else if (field.multiple) value = Array.from(field.selectedOptions, option => option.value);
            return {key: field.id || field.name || index, type, value, disabled: field.disabled};
        });
        return JSON.stringify(fields);
    }



    async workflowSignSubmitLastStepData(pending, submitButton = null) {
        this.disableButtons(submitButton)
        let self = this;

        try {
            const steps = this.buildSteps(document.querySelectorAll("li[id^='es-id-wiz-config-step-']"));
            const response = await fetch('/user/wizard/wiz-init-workflow/' + this.newSignBookId + '?pending=' + pending + '&' + this.csrf.parameterName + '=' + this.csrf.token, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    Accept: 'application/json, text/plain',
                    'X-Requested-With': 'XMLHttpRequest'
                },
                body: JSON.stringify(steps)
            });
            if (!response.ok) {
                const responseText = await response.text();
                const error = new Error(responseText || `HTTP ${response.status}`);
                error.responseText = responseText;
                throw error;
            }
            location.href = "/user/signbooks/" + self.newSignBookId;
        } catch (e) {
            self.enableButtons();
            if (e.responseText) {
                esupDialog.alert({dialogType: 'error', message: self.workflowErrorMessage(e.responseText)});
            } else {
                document.querySelector("#es-id-send-sign-submit")?.click();
            }
        }
    }

    async saveWorkflow() {
        const form = document.getElementById('es-id-save-workflow-form');
        if (this.savingWorkflow || (form != null && !form.reportValidity())) return;
        const errorAlert = document.querySelector("#es-wizard-save-error");
        const saveButton = document.querySelector("#es-id-save-workflow");
        errorAlert.classList.add('d-none');
        errorAlert.textContent = '';
        const title = document.querySelector("#workflowName")?.value;
        if (title.length > 255) {
            errorAlert.textContent = errorAlert.dataset.titleErrorMessage;
            errorAlert.classList.remove('d-none');
            return;
        }
        this.savingWorkflow = true;
        saveButton.disabled = true;
        let csrf = this.csrf;
        let name = document.querySelector("#workflowName")?.value;
        let self = this;
        let mode = "workflow";
        let elementId = -1;
        if (this.newSignBookId !== "") {
            mode = "signbook";
            elementId = this.newSignBookId;
        } else if (this.newWorkflowId !== "") {
            elementId = this.newWorkflowId;
        }
        let errorMessage = errorAlert.dataset.errorMessage;
        try {
            const response = await fetch("/user/wizard/wiz-save-" + mode + "/" + elementId + "?" + new URLSearchParams({name, viewers: self.recipientCCSelect?.slimSelect.getSelected().join(',') || ''}) + "&" + csrf.parameterName + "=" + csrf.token, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                }
            });
            if (!response.ok) {
                try {
                    const body = await response.json();
                    errorMessage = body.message || errorMessage;
                } catch (parseError) {
                    // Keep the localized fallback for non-JSON responses.
                }
                throw new Error(errorMessage);
            }
            if (self.newSignBookId !== "") {
                location.href = "/user/signbooks/" + self.newSignBookId;
            } else {
                location.href = "/user";
            }
        } catch (error) {
            errorAlert.textContent = errorMessage;
            errorAlert.classList.remove('d-none');
        } finally {
            this.savingWorkflow = false;
            saveButton.disabled = false;
        }
    }

    wizardExit() {
        if (this.savingWorkflow) return;
        location.href = "/user/signbooks/" + this.newSignBookId;
    }


    saveWorkflowDisplay() {
        if(document.querySelector("#es-id-recipients-cc-emails") != null) {
            this.recipientCCSelect = new SelectUser("es-id-recipients-cc-emails", null, null, this.csrf);
        }
        document.querySelector("#es-id-save-workflow-form")?.addEventListener('submit', event => {
            event.preventDefault();
            this.saveWorkflow();
        });
        document.querySelector("#es-id-save-workflow")?.addEventListener('click', e => this.saveWorkflow());
        this.requestModalFocus();

    }

    checkOnModalClose() {
        let self = this;
        if(self.newSignBookId || self.newWorkflowId) {
            esupDialog.confirm({
                dialogType: 'warning',
                message: message('wizard.closeWarning'),
                callback: async function(result) {
                    if(result) {
                        const workflowId = self.newWorkflowId;
                        const signBookId = self.newSignBookId;
                        self.closeModal();
                        if (workflowId !== "") {
                            try {
                                const response = await fetch("/ws-secure/global/silent-delete-workflow/" + workflowId + "?" + self.csrf.parameterName + "=" + self.csrf.token, {
                                    method: 'DELETE',
                                    headers: {
                                        'X-Requested-With': 'XMLHttpRequest',
                                    },
                                    cache: 'no-store'
                                });
                                if (!response.ok) {
                                    throw new Error(`HTTP ${response.status}`);
                                }
                            } catch (error) {
                                console.debug('Request failed', error);
                            }
                        } else if (signBookId !== "") {
                            try {
                                const response = await fetch("/ws-secure/global/silent-delete-signbook/" + signBookId + "?" + self.csrf.parameterName + "=" + self.csrf.token, {
                                    method: 'DELETE',
                                    headers: {
                                        'X-Requested-With': 'XMLHttpRequest',
                                    },
                                    cache: 'no-store'
                                });
                                if (!response.ok) {
                                    throw new Error(`HTTP ${response.status}`);
                                }
                            } catch (error) {
                                console.debug('Request failed', error);
                            }
                        }
                    } else {
                        bootstrap.Modal.getOrCreateInstance(self.modal).show();
                    }
                }
            });
        } else {
            this.closeModal();
        }
    }

    getAjaxErrorMessage(error, fallbackMessage) {
        if (error == null) {
            return fallbackMessage;
        }
        if (error.responseJSON != null) {
            const responseMessage = error.responseJSON.message || error.responseJSON.error;
            if (responseMessage != null && responseMessage !== "") {
                return this.escapeHtml(responseMessage);
            }
        }
        if (error.responseText != null && error.responseText !== "") {
            try {
                const responseBody = JSON.parse(error.responseText);
                const responseMessage = responseBody.message || responseBody.error;
                if (responseMessage != null && responseMessage !== "") {
                    return this.escapeHtml(responseMessage);
                }
            } catch (parseError) {
                return this.escapeHtml(error.responseText);
            }
        }
        if (error.statusText != null && error.statusText !== "") {
            return this.escapeHtml(error.statusText);
        }
        return fallbackMessage;
    }

    escapeHtml(text) {
        if (text == null) {
            return "";
        }
        return String(text)
            .replaceAll("&", "&amp;")
            .replaceAll("<", "&lt;")
            .replaceAll(">", "&gt;")
            .replaceAll('"', "&quot;")
            .replaceAll("'", "&#39;");
    }

    cleanupModalState() {
        this.stepController?.abort();
        if(this.recipientCCSelect != null) {
            this.recipientCCSelect.slimSelect.destroy();
            this.recipientCCSelect = null;
        }
        if(this.recipientsEmailsSelect != null) {
            this.recipientsEmailsSelect.slimSelect.destroy();
            this.recipientsEmailsSelect = null;
        }
        this.pending = false;
        this.newSignBookId = "";
        this.newWorkflowId = "";
        this.input = null;
        this.files = null;
        this.fileInput = null;
        this.form = null;
        this.close = false;
        this.end = false;
        this.start = false;
        this.div.replaceChildren();
    }

    forceCloseModal(callback = null) {
        const finalizeClose = () => {
            this.cleanupModalState();
            this.modalController?.abort();
            if (typeof callback === 'function') {
                callback();
            }
        };

        this.modalController?.abort();
        if (this.modal.classList.contains('show')) {
            this.modal.addEventListener('hidden.bs.modal', finalizeClose, {once: true});
            bootstrap.Modal.getOrCreateInstance(this.modal).hide();
            return;
        }
        finalizeClose();
    }

    closeModal() {
        this.forceCloseModal();
    }

    startFormDisplayForm() {
        document.querySelectorAll('select[id^="es-id-recipients-emails-"]').forEach(select => {
            select.slim?.destroy();
            new SelectUser(select.id, select.dataset.esMaxRecipient, null, self.csrf);
        });
        this.initializeStepControls();
        document.querySelector("#es-id-send-form-button")?.addEventListener("click", e => this.sendForm(e));
        document.querySelectorAll('button[id^="markHelpAsReadButton_"]').forEach(button => this.listenHelpMarkAsReadButton(button));
        if(document.querySelector("#es-id-target-emails-select") != null) {
            new SelectUser("es-id-target-emails-select", null, null, this.csrf);
        }
        const form = this.div.querySelector('#es-id-send-form');
        const syncProgress = () => {
            let stepNumber = 1;
            if (form.matches(':valid')) stepNumber = 2;
            this.syncWizardProgress(stepNumber);
        };
        form.addEventListener('input', syncProgress, {signal: this.stepController.signal});
        form.addEventListener('change', syncProgress, {signal: this.stepController.signal});
        syncProgress();
        this.requestModalFocus();
    }

    async sendForm(e) {
        const form = document.getElementById('es-id-send-form');
        if (!form.reportValidity()) {
            return;
        }
        this.disableButtons();
        const formId = e.currentTarget.getAttribute('data-es-form-id');

        const title = form.querySelector('[name="title"]')?.value ?? "";
        try {
            const steps = this.buildSteps(document.querySelectorAll("li[id^='es-id-wiz-form-step-']"));
            let body = JSON.stringify(steps);
            const headers = {
                Accept: 'application/json',
                'X-Requested-With': 'XMLHttpRequest'
            };
            const fileInput = document.getElementById('es-id-form-document');
            if (fileInput != null) {
                body = new FormData();
                body.append('steps', new Blob([JSON.stringify(steps)], {type: 'application/json'}));
                body.append('multipartFile', fileInput.files[0]);
            } else {
                headers['Content-Type'] = 'application/json';
            }
            const response = await fetch('/user/datas/send-form/' + formId + '?title=' + encodeURIComponent(title) + '&pending=' + false + '&' + this.csrf.parameterName + '=' + this.csrf.token, {
                method: 'POST',
                headers: headers,
                body: body
            });
            if (!response.ok) {
                const responseText = await response.text();
                const error = new Error(responseText || `HTTP ${response.status}`);
                error.responseText = responseText;
                throw error;
            }
            const id = await response.json();
            location.href = "/user/signbooks/" + id;
        } catch (e) {
            this.enableButtons();
            NotificationCenter.showSnackbar(this.getAjaxErrorMessage(e, message('wizard.error.workflowLaunch')), 'error');
        }
    }

    bindExpirationControls(type) {
        const root = this.div;
        const mode = root.querySelector(`#es-id-${type}-expiration-mode`);
        if (mode == null) return;
        const update = () => {
            for (const value of ['date', 'days']) {
                const active = mode.value === value;
                const input = root.querySelector(`#es-id-${type}-expiration-${value}`);
                root.querySelector(`#es-id-${type}-expiration-${value}-group`).classList.toggle('d-none', !active);
                input.disabled = !active;
                input.required = active;
            }
        };
        mode.addEventListener('change', update);
        update();
    }

    validateExpirationControls(type) {
        const root = this.div;
        const mode = root.querySelector(`#es-id-${type}-expiration-mode`);
        if (mode == null || mode.value === 'none') return true;
        return root.querySelector(`#es-id-${type}-expiration-${mode.value}`).reportValidity();
    }

    getStepControl(source, field) {
        const slot = source.dataset.esWizSlot ?? "1";
        return source.querySelector(`#es-id-wiz-${field}-${slot}`);
    }

    buildSteps(stepsSources) {
        const steps = [];
        const root = this.div;
        let invalid = false;
        Array.from(stepsSources).forEach((source, index) => {
            const step = new Step();
            const control = field => this.getStepControl(source, field);
            const slot = source.dataset.esWizSlot ?? "1";
            const expirationType = source.id === 'es-id-update-fast-sign' ? 'fast' : 'custom';
            const expirationMode = source.querySelector(`#es-id-${expirationType}-expiration-mode`);
            if (expirationMode != null) {
                step.expirationMode = expirationMode.value;
                step.expireDate = expirationMode.value === 'date'
                    ? source.querySelector(`#es-id-${expirationType}-expiration-date`).value || null : null;
                const days = source.querySelector(`#es-id-${expirationType}-expiration-days`).value;
                step.nbDaysBeforeExpire = expirationMode.value === 'days' && days !== '' ? Number(days) : null;
            }
            // The submitted order is independent of the form's UI slot.
            step.stepNumber = index + 1;
            step.title = root.querySelector('#es-id-title')?.value;
            step.comment = control('comment')?.value;
            const recipientsSelect = source.querySelector(`#es-id-recipients-emails-${slot}`);
            if (recipientsSelect != null) {
                recipientsSelect.slim.getSelected().forEach(email => {
                    const recipient = new Recipient();
                    recipient.email = email;
                    Object.assign(recipient, SelectUser.getExternalUserInfo(recipientsSelect.id, email));
                    step.recipients.push(recipient);
                });
            }
            source.querySelectorAll('[data-es-wiz-external-user]').forEach(card => {
                const field = suffix => document.getElementById(card.id + "-" + suffix);
                if (recipientsSelect != null && !recipientsSelect.slim.getSelected().includes(card.dataset.esEmail)) return;
                const recipient = step.recipients.find(item => item.email === card.dataset.esEmail) ?? new Recipient();
                recipient.email = card.dataset.esEmail;
                recipient.name = field('name').value;
                recipient.firstName = field('firstname').value;
                recipient.phone = field('phone').value;
                recipient.forceSms = field('force-sms')?.checked;
                const methods = field('otp-methods');
                if (methods != null) {
                    recipient.allowedExternalAuths = Array.from(methods.selectedOptions, option => option.value).join(',');
                }
                if (!recipient.name || !recipient.firstName) {
                    invalid = true;
                    return;
                }
                if (!step.recipients.includes(recipient)) step.recipients.push(recipient);
            });
            root.querySelectorAll('select[name="recipientsCCEmails"] option:checked').forEach(option => {
                step.recipientsCCEmails.push(option.value);
            });
            step.userSignFirst = source.querySelector('#es-id-user-sign-first')?.checked ?? false;
            const booleans = {
                allSignToComplete: 'all-sign-to-complete', changeable: 'changeable',
                repeatable: 'repeatable', autoSign: 'auto-sign', multiSign: 'multi-sign',
                singleSignWithAnnotation: 'single-sign-with-annotation', sealVisa: 'seal-visa'
            };
            Object.entries(booleans).forEach(([property, field]) => {
                const element = control(field);
                if (element != null) step[property] = element.checked;
            });
            const signType = control('sign-type') ?? source.querySelector('input[name="signType"]:checked');
            if (signType != null) step.signType = signType.value;
            const minLevel = control('min-sign-level');
            const maxLevel = control('max-sign-level');
            if (minLevel != null) step.minSignLevel = minLevel.value;
            if (maxLevel != null) step.maxSignLevel = maxLevel.value;
            const targets = root.querySelector('#es-id-target-emails-select');
            if (targets != null) {
                const values = Array.from(targets.selectedOptions)
                    .filter(option => !option.disabled && !option.parentElement.matches('optgroup:disabled'))
                    .map(option => option.value);
                if (targets.multiple) step.targetEmails = values;
                else if (values.length > 0) step.targetEmails = values[0];
                else step.targetEmails = null;
            } else {
                step.targetEmails = undefined;
            }
            step.forceAllSign = root.querySelector('input[name="forceAllSign"]')?.checked ?? false;
            steps.push(step);
        });
        if (invalid) {
            const error = new Error('500');
            error.responseText = '500';
            throw error;
        }
        return steps;
    }

    toggleAnnotationOption(element) {
        const annotationOption = document.getElementById(element.dataset.esAnnotationId);
        if (annotationOption != null) annotationOption.disabled = element.checked;
    }

    initializeStepControls() {
        this.stepController?.abort();
        this.stepController = new AbortController();
        const options = {signal: this.stepController.signal};
        const root = this.div;
        const recipients = root.querySelector('#es-id-recipients-emails-1');
        const changeable = root.querySelector('#es-id-wiz-changeable-1');
        if (recipients && changeable) {
            const updateRequired = () => {
                recipients.required = !changeable.checked;
                const error = root.querySelector('#es-id-wiz-participants-error');
                if (error && (!recipients.required || recipients.slim?.getSelected().length > 0)) {
                    error.hidden = true;
                    recipients.slim?.render.main.main.removeAttribute('aria-invalid');
                }
            };
            changeable.addEventListener('change', updateRequired, options);
            recipients.addEventListener('change', updateRequired, options);
            updateRequired();
            recipients.addEventListener('change', () => {
                const endButton = root.querySelector('#es-id-wiz-end');
                if (endButton) endButton.disabled = recipients.selectedOptions.length > 0;
            }, options);
        }
        root.querySelectorAll('input[data-es-annotation-id]').forEach(input =>
            input.addEventListener('change', event => this.toggleAnnotationOption(event.currentTarget), options));
        root.querySelectorAll('select[id^="es-id-wiz-sign-type-"]').forEach(select =>
            select.addEventListener('change', event => {
                const source = event.currentTarget.closest('form, [data-es-wiz-slot]');
                const multiSign = this.getStepControl(source, 'multi-sign');
                const annotation = this.getStepControl(source, 'single-sign-with-annotation');
                const verification = event.currentTarget.value === 'hiddenVisa';
                if (multiSign != null) {
                    multiSign.checked = !verification;
                    multiSign.disabled = verification;
                }
                if (annotation != null) annotation.checked = !verification;
                if (multiSign != null) this.toggleAnnotationOption(multiSign);
            }, options));
        root.querySelectorAll('select[data-es-max-level-id]').forEach(minSelect => {
            const maxSelect = document.getElementById(minSelect.dataset.esMaxLevelId);
            if (maxSelect == null) return;
            const update = () => syncSignLevelRange(minSelect, maxSelect);
            minSelect.addEventListener('change', update, options);
            update();
        });
        root.querySelectorAll('select[data-field="otp-methods"]').forEach(initOtpMethods);
        this.initializeExternalPhones(root);
    }

    initializeExternalPhones(root) {
        root.querySelectorAll('input[data-es-wiz-phone]').forEach(input => {
            if (input.dataset.intlPhoneInitialized === "true") return;
            input.dataset.intlPhoneInitialized = "true";
            const card = input.closest('[data-es-wiz-external-user]');
            const methods = document.getElementById(card.id + '-otp-methods');
            if (methods != null && input.required) {
                SelectUser.requirePhoneForPin(methods, input);
            }
            const errorMsg = document.getElementById(card.id + '-phone-error');
            const validMsg = document.getElementById(card.id + '-phone-valid');
            const iti = intlTelInput(input, {
                allowedNumberTypes: ["FIXED_LINE", "MOBILE"], strictMode: true,
                separateDialCode: false, numberDisplayFormat: "NATIONAL", countryOrder: ["fr"],
                initialCountry: "fr",
                customPlaceholder: () => input.dataset.phonePlaceholder,
                uiTranslations: {searchPlaceholder: input.dataset.searchPlaceholder}
            });
            if (input.value === "") iti.setSelectedCountry("fr");
            input.addEventListener('focusout', () => {
                const valid = iti.isValidNumber();
                errorMsg.classList.toggle('d-none', valid);
                validMsg.classList.toggle('d-none', !valid);
                if (valid) input.value = iti.getNumber();
                else errorMsg.textContent = input.dataset.inputError;
            });
        });
    }

    manageMinMaxLevels() {
        this.initializeStepControls();
        this.syncWizardSignLevelControls();
    }

}

// Each request retains its owning wizard even if its trigger disappears during the swap.
document.addEventListener('htmx:before:request', event => {
    const ctx = event.detail.ctx;
    if (ctx.wizard) return;
    try { ctx.target?.esWizard?.prepareFragmentRequest(ctx, event); }
    catch (error) { ctx.error = error; event.preventDefault(); }
});
document.addEventListener('htmx:after:swap', event => {
    const ctx = event.detail.ctx;
    if (ctx.wizardInitialized) return;
    ctx.wizardInitialized = true;
    try { ctx.wizard?.initializeFragment(ctx); } catch (error) { ctx.error = error; }
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    if (ctx.wizardFinalized) return;
    ctx.wizardFinalized = true;
    ctx.wizard?.handleFragmentFailure(ctx);
});
