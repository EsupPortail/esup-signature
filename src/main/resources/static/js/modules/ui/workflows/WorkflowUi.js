import {htmx} from "../../utils/Htmx.js?version=@resource.version@";
import {trackSectionNavigation} from "../SectionNavigation.js?version=@resource.version@";
import {attachDirtyIndicator} from "../DirtyIndicator.js?version=@resource.version@";
import {syncSignLevelControls} from "../SignLevelUi.js?version=@resource.version@";

export class WorkflowUi {

    constructor() {
        console.info('Starting workflow UI');
        this.form = null;
        this.isInitialized = false;
        window.workflowUi = this;
        this.initMultiSignListener();

        if (document.documentElement.dataset.globalUiReady === 'true') {
            queueMicrotask(() => this.initListeners());
            return;
        }

        document.addEventListener('globalUiReady', () => this.initListeners(), { once: true });
    }

    initListeners() {
        this.initDirtyIndicator();
        this.initGenerateTokenListener();
        this.initSectionNavigation();
        this.initStepSelection();
        this.initStepDirtyIndicator();
        this.initPersonalWorkflowSave();
        this.initStepInsertion();
        this.initForcedSignatureParams();
        this.initAllowDeleteByInitiator();
        [document.getElementById('es-id-delete-button')].filter(Boolean).forEach(element => {
            element.addEventListener('click', () => this.confirmDelete());
        });
        document.addEventListener('change', event => {
            if (!(event.target instanceof HTMLInputElement) || !event.target.matches('input[name="autoSign"][data-es-step-id]')) {
                return;
            }

            const autoSignInput = event.target;
            const id = autoSignInput.dataset.esStepId;
            if (autoSignInput.checked) {
                esupDialog.confirm({
                    dialogType: 'warning',
                    message: autoSignInput.dataset.confirmMessage,
                    callback: function (result) {
                        if (result) {
                            ['#es-id-step-certificate-' + id].filter(Boolean).forEach(element => {
                                element.classList.remove('d-none');
                            });
                            ['#es-id-step-rules-' + id].filter(Boolean).forEach(element => {
                                element.classList.add('d-none');
                            });
                            ['#es-id-step-attachments-' + id].filter(Boolean).forEach(element => {
                                element.classList.add('d-none');
                            });
                            ['#es-id-alert-workflow-step-participants-' + id].filter(Boolean).forEach(element => {
                                element.classList.add('d-none');
                            });
                        } else {
                            autoSignInput.checked = false;
                        }
                    }
                });
            } else {
                ['#es-id-step-certificate-' + id].filter(Boolean).forEach(element => {
                    element.classList.add('d-none');
                });
                ['#es-id-step-rules-' + id].filter(Boolean).forEach(element => {
                    element.classList.remove('d-none');
                });
                ['#es-id-step-attachments-' + id].filter(Boolean).forEach(element => {
                    element.classList.remove('d-none');
                });
                ['#es-id-alert-workflow-step-participants-' + id].filter(Boolean).forEach(element => {
                    element.classList.remove('d-none');
                });
            }
        });

        document.querySelectorAll('input[type="radio"][name="signType"]').forEach(input => {
            if (input.checked) {
                this.updateSignType(input);
            }
            input.addEventListener('change', () => this.updateSignType(input));
        });

        this.manageMinMaxLevels();
    }

    initAllowDeleteByInitiator() {
        const ownerSystem = document.getElementById('es-id-owner-system');
        const allowDeleteByInitiator = document.getElementById('es-allow-delete-by-initiator-input');
        if (ownerSystem && allowDeleteByInitiator) {
            const sync = () => {
                allowDeleteByInitiator.disabled = !ownerSystem.checked;
                if (!ownerSystem.checked) {
                    allowDeleteByInitiator.checked = false;
                }
            };
            sync();
            ownerSystem.addEventListener('change', sync);
        }
    }

    initForcedSignatureParams() {
        document.querySelectorAll('[data-es-forced-signature-fields]').forEach(toggle => {
            const fields = document.getElementById(toggle.dataset.esForcedSignatureFields);
            if (!fields) {
                return;
            }
            const sync = () => { fields.disabled = !toggle.checked; };
            sync();
            toggle.addEventListener('change', sync);
        });
    }

    initStepSelection() {
        const configurator = document.getElementById('es-id-workflow-stepscard');
        if (!configurator || !configurator.querySelector('[data-workflow-step-select]')) {
            return;
        }

        configurator.addEventListener('click', event => {
            if (!(event.target instanceof Element)) {
                return;
            }

            const button = event.target.closest('[data-workflow-step-select]');
            if (!button) {
                return;
            }

            const selectedStepId = button.dataset.workflowStepSelect;
            configurator.querySelectorAll('[data-workflow-step-select]').forEach(stepButton => {
                const isSelected = stepButton === button;
                stepButton.classList.toggle('active', isSelected);
                stepButton.setAttribute('aria-pressed', String(isSelected));
                stepButton.querySelector('[data-workflow-step-active-label]')?.classList.toggle('d-none', !isSelected);
                stepButton.querySelector('[data-workflow-step-order-label]')?.classList.toggle('d-none', isSelected);
            });

            configurator.querySelectorAll('[data-workflow-step-panel]').forEach(panel => {
                const isSelected = panel.dataset.workflowStepPanel === selectedStepId;
                panel.classList.toggle('d-none', !isSelected);
            });
        });
        const selectStepFromHash = () => configurator.querySelectorAll('[data-workflow-step-select]').forEach(button => {
            if (window.location.hash === '#es-id-workflow-step-' + button.dataset.workflowStepSelect
                || window.location.hash === '#' + button.dataset.workflowStepSelect) {
                button.click();
            }
        });
        selectStepFromHash();
        window.addEventListener('hashchange', selectStepFromHash);
    }

    initStepDirtyIndicator() {
        const configurator = document.getElementById('es-id-workflow-stepscard');
        const saveButton = document.getElementById('saveButton');
        if (!configurator || !saveButton) {
            return;
        }

        if (document.getElementById('es-id-params')?.dataset.esSaveUrl) {
            return;
        }

        const indicators = new Map();
        configurator.querySelectorAll('form[id^="es-id-step-form-"]').forEach(form => {
            const localSaveButton = form.querySelector('button[type="submit"]');
            const indicator = attachDirtyIndicator({form, saveButton: localSaveButton});
            if (indicator) {
                indicators.set(form, indicator);
            }
        });

        if (document.getElementById('es-id-params')) {
            return;
        }

        const getSelectedForm = () => configurator.querySelector('[data-workflow-step-panel]:not(.d-none) form[id^="es-id-step-form-"]');
        const refreshDirtyState = () => {
            const form = getSelectedForm();
            const indicator = indicators.get(form);
            let isDirty = false;
            if (indicator) {
                isDirty = indicator.getState() !== indicator.initialState;
            }
            saveButton.classList.toggle('es-form-dirty-indicator', isDirty);
        };

        configurator.addEventListener('input', refreshDirtyState);
        configurator.addEventListener('change', refreshDirtyState);
        configurator.addEventListener('click', refreshDirtyState);
        window.addEventListener('hashchange', refreshDirtyState);
        saveButton.addEventListener('click', () => {
            const form = getSelectedForm();
            if (form) {
                form.requestSubmit();
            }
        });
        refreshDirtyState();
    }

    initPersonalWorkflowSave() {
        const form = document.getElementById('es-id-params');
        const configurator = document.getElementById('es-id-workflow-stepscard');
        const saveButton = document.getElementById('saveButton');
        if (!form?.dataset.esSaveUrl || !configurator || !saveButton || this.personalWorkflowSaveInitialized) {
            return;
        }
        this.personalWorkflowSaveInitialized = true;
        const indicators = new Map();
        let pending = false;
        const changedForms = () => Array.from(indicators).filter(([trackedForm, indicator]) =>
            indicator.getState() !== indicator.initialState).map(([trackedForm]) => trackedForm);
        const refresh = () => saveButton.classList.toggle('es-form-dirty-indicator', changedForms().length > 0);
        const stepForms = Array.from(configurator.querySelectorAll('form[id^="es-id-step-form-"]'));
        for (const trackedForm of [form, ...stepForms]) {
            let button = saveButton;
            if (trackedForm !== form) {
                button = trackedForm.querySelector('button[type="submit"]');
            }
            const indicator = attachDirtyIndicator({form: trackedForm, saveButton: button, markCleanOnSubmit: false});
            indicators.set(trackedForm, indicator);
            trackedForm.addEventListener('input', refresh);
            trackedForm.addEventListener('change', refresh);
            trackedForm.addEventListener('submit', event => {
                event.preventDefault();
                save();
            });
        }
        const save = async () => {
            if (pending) {
                return;
            }
            const modifiedForms = changedForms();
            if (modifiedForms.length === 0) {
                return;
            }
            for (const modifiedForm of modifiedForms) {
                if (!modifiedForm.checkValidity()) {
                    const panel = modifiedForm.closest('[data-workflow-step-panel]');
                    if (panel) {
                        configurator.querySelectorAll('[data-workflow-step-select]').forEach(button => {
                            if (button.dataset.workflowStepSelect === panel.dataset.workflowStepPanel) {
                                button.click();
                            }
                        });
                    }
                    modifiedForm.reportValidity();
                    return;
                }
            }
            const values = {};
            const append = (name, value) => {
                values[name] = value;
            };
            const listIndexes = new Map();
            for (const [name, value] of new FormData(form)) {
                if (name === '_method') {
                    continue;
                }
                if (name === 'viewers' || name === 'sharedToUsers') {
                    const index = listIndexes.get(name) || 0;
                    append(name + '[' + index + ']', value);
                    listIndexes.set(name, index + 1);
                } else {
                    append(name, value);
                }
            }
            values.generalChanged = String(modifiedForms.includes(form));
            const selectedPanel = configurator.querySelector('[data-workflow-step-panel]:not(.d-none)');
            if (selectedPanel) {
                values.selectedStepId = selectedPanel.dataset.workflowStepPanel;
            }
            const appearanceFields = new Set(['addWatermark', 'extraType', 'extraName', 'extraDate', 'extraText']);
            const modifiedSteps = modifiedForms.filter(modifiedForm => modifiedForm !== form);
            modifiedSteps.forEach((stepForm, index) => {
                const prefix = 'steps[' + index + '].';
                values[prefix + 'id'] = stepForm.closest('[data-workflow-step-panel]').dataset.workflowStepPanel;
                for (const [name, value] of new FormData(stepForm)) {
                    if (name.startsWith('_') || name === 'autoSign' || name === 'certificatId') {
                        continue;
                    }
                    let property = prefix + name;
                    if (appearanceFields.has(name)) {
                        property = prefix + 'appearance.' + name;
                    }
                    append(property, value);
                }
            });
            pending = true;
            saveButton.disabled = true;
            form.inert = true;
            configurator.inert = true;
            try {
                await htmx.ajax('POST', form.dataset.esSaveUrl, {
                    source: saveButton, values, target: '#es-workflow-save-feedback', swap: 'outerHTML'
                });
            } catch (error) {
                document.getElementById('es-workflow-save-feedback').hidden = false;
            } finally {
                pending = false;
                saveButton.disabled = false;
                form.inert = false;
                configurator.inert = false;
                refresh();
            }
        };
        const showFailure = () => { document.getElementById('es-workflow-save-feedback').hidden = false; };
        saveButton.addEventListener('htmx:response:error', showFailure);
        saveButton.addEventListener('htmx:error', showFailure);
        saveButton.addEventListener('click', save);
        refresh();
    }

    initStepInsertion() {
        const modal = document.getElementById('es-id-add-workflow-step-modal');
        const positionSelect = document.getElementById('es-id-add-step-position');
        if (!modal || !positionSelect) {
            return;
        }

        modal.addEventListener('show.bs.modal', event => {
            const position = event.relatedTarget?.dataset.esStepPosition ?? '0';
            if (positionSelect.slim) {
                positionSelect.slim.setSelected(position);
            } else {
                positionSelect.value = position;
                positionSelect.dispatchEvent(new Event('change', {bubbles: true}));
            }
        });
    }

    initSectionNavigation() {
        trackSectionNavigation('es-id-workflow-update-content', 'es-id-workflow-update-navigation-card', 'data-workflow-section');
        const navigation = document.getElementById('es-id-workflow-step-content') || document.getElementById('es-id-workflow-update-content');
        if (!navigation) {
            return;
        }

        navigation.addEventListener('click', event => {
            const button = event.target.closest('[data-workflow-section]');
            if (!button) {
                return;
            }

            const section = document.getElementById(button.dataset.workflowSection);
            if (!section) {
                return;
            }

            const containerTop = navigation.getBoundingClientRect().top;
            const sectionTop = section.getBoundingClientRect().top;
            navigation.scrollTo({
                top: navigation.scrollTop + sectionTop - containerTop,
                behavior: 'smooth'
            });
        });
    }

    initDirtyIndicator() {
        if (this.isInitialized) {
            return;
        }

        this.form = document.getElementById('es-id-update-sign-book')
            || document.getElementById('es-id-form-update')
            || document.getElementById('es-id-params');
        const saveButton = document.getElementById('saveButton');

        if (!this.form || !saveButton) {
            return;
        }

        if (this.form.dataset.esSaveUrl) {
            return;
        }

        this.isInitialized = true;

        saveButton.addEventListener('click', () => this.submitForm());

        attachDirtyIndicator({
            form: this.form,
            saveButton
        });
    }

    initGenerateTokenListener() {
        const generateTokenButton = document.getElementById('es-id-generate-token-button');
        const tokenInput = document.getElementById('es-id-token');

        if (!generateTokenButton || !tokenInput) {
            return;
        }

        generateTokenButton.addEventListener('click', () => {
            tokenInput.value = ([1e7] + -1e3 + -4e3 + -8e3 + -1e11).replace(/[018]/g, character =>
                (character ^ crypto.getRandomValues(new Uint8Array(1))[0] & 15 >> character / 4).toString(16)
            );
            tokenInput.dispatchEvent(new Event('input', {bubbles: true}));
        });
    }

    submitForm() {
        if (!this.form) {
            return true;
        }

        if (this.form.requestSubmit) {
            this.form.requestSubmit();
        } else {
            this.form.submit();
        }

        return false;
    }


    updateSignType(input) {
        input.closest('.es-signature-mode-choices').querySelectorAll('input[type="radio"]').forEach(radio => {
            radio.closest('.es-signature-mode-choice').classList.toggle('active', radio.checked);
        });
        const stepId = input.dataset.esSignTypeStep;
        if (stepId) {
            this.toggleVisibility(stepId, input);
        }
    }

    toggleVisibility(stepId, signTypeInput) {
        const signTypeDiv = document.getElementById('es-id-step-sign-levels-' + stepId);
        const sealVisaDiv = document.getElementById('es-id-step-seal-options-' + stepId);
        syncSignLevelControls(
            signTypeInput,
            signTypeDiv,
            document.getElementById('es-id-step-min-level-' + stepId),
            document.getElementById('es-id-step-max-level-' + stepId)
        );

        if (signTypeInput.value === 'visa') {
            sealVisaDiv?.classList.remove('d-none');
        } else {
            sealVisaDiv?.classList.add('d-none');
        }
    }

    toggleAnnotationOption(element) {
        const multiSignPrefix = 'es-id-step-multi-sign-';
        if (!element.id.startsWith(multiSignPrefix)) {
            return;
        }
        const stepId = element.id.substring(multiSignPrefix.length);
        const annotationOption = document.getElementById(`es-id-step-single-annotation-${stepId}`);
        if (annotationOption) {
            if (!element.checked) {
                annotationOption.checked = false;
            }
            annotationOption.disabled = !element.checked;
        }
    }

    confirmDelete() {
        esupDialog.confirm({
            dialogType: 'delete',
            message: globalThis.esupMessage('dialog.message.deleteWorkflow'),
            callback: function (result) {
                if (result) {
                    document.getElementById('es-id-delete')?.requestSubmit();
                }
            }
        });
    }

    initMultiSignListener() {
        document.addEventListener('change', event => {
            if (event.target instanceof HTMLInputElement && event.target.id.startsWith('es-id-step-multi-sign-')) {
                this.toggleAnnotationOption(event.target);
            }
        });
    }

    manageMinMaxLevels() {
        document.querySelectorAll('select[id^="es-id-step-min-level-"]').forEach(minSelect => {
            const stepId = minSelect.id.replace('es-id-step-min-level-', '');
            minSelect.addEventListener('change', () => {
                const signTypeInput = minSelect.closest('form').querySelector('input[name="signType"]:checked');
                if (signTypeInput) {
                    this.toggleVisibility(stepId, signTypeInput);
                }
            });
        });
    }

}
