import {Message} from "../../../prototypes/Message.js?version=@resource.version@";
import NotificationCenter from "../NotificationCenter.js?version=@resource.version@";
import {attachDirtyIndicator} from "../DirtyIndicator.js?version=@resource.version@";

export class FormFieldsUi {

    constructor(domain, formId, prefillTypes, messages = {}) {
        console.info("Starting Form UI for " + formId);
        this.notificationCenter = new NotificationCenter();
        this.formId = formId;
        this.btnSaveFields = document.getElementById('es-id-save-button');
        this.dirtyIndicator = null;
        this.prefillTypes = prefillTypes;
        this.messages = messages;
        this.domain = domain;
        this.initListeners();
    }

    initListeners() {
        this.btnSaveFields?.addEventListener('click', () => this.saveFields());
        this.initDirtyIndicator();
        document.querySelectorAll('[id^="valueServiceName_"]').forEach(select => {
            const id = select.id.split('_')[1];
            select.addEventListener('change', event => {
                this.updateTypes(event);
                this.updateAttributeSuggestions(id);
            });
            document.getElementById('valueType_' + id).addEventListener('change', () => this.updateAttributeSuggestions(id));
            document.getElementById('es-value-return-' + id).addEventListener('input', () => this.updateAttributeSuggestions(id));
            this.updateAttributeSuggestions(id);
        });
        document.querySelectorAll('[id^="prefillCheckbox_"], [id^="searchCheckbox_"]').forEach(input => {
            input.addEventListener('click', event => this.toggleSelect(event));
        });
        document.getElementById('es-id-multipart-model')?.addEventListener('change', () => {
            document.getElementById('submitModel')?.classList.remove('d-none');
        });
    }

    updateAttributeSuggestions(id) {
        const input = document.getElementById('es-value-return-' + id);
        const datalist = document.getElementById('es-value-return-suggestions-' + id);
        const service = document.getElementById('valueServiceName_' + id).value;
        const type = document.getElementById('valueType_' + id).value.split(';').pop();
        const prefix = input.value.substring(0, input.value.lastIndexOf(';') + 1);
        const options = [];
        document.getElementById('es-field-attribute-suggestions').querySelectorAll('option').forEach(option => {
            if (option.dataset.service === service + ':' + type) {
                const suggestion = document.createElement('option');
                suggestion.value = prefix + option.value;
                options.push(suggestion);
            }
        });
        datalist.replaceChildren(...options);
    }

    initDirtyIndicator() {
        if (this.dirtyIndicator != null) {
            return;
        }

        const formContainer = document.getElementById('es-id-form-fields-container');
        const saveButton = document.getElementById('es-id-save-button');

        if (!formContainer || !saveButton) {
            return;
        }

        this.dirtyIndicator = attachDirtyIndicator({
            form: formContainer,
            saveButton
        });
    }

    toggleSelect(e) {
        let id = e.target.id.split("_")[1];
        let valueServiceSlim = document.getElementById("valueServiceName_" + id).slim;
        let valueTypeSlim = document.getElementById("valueType_" + id).slim;
        if(!document.getElementById("prefillCheckbox_" + id).checked && !document.getElementById("searchCheckbox_" + id).checked) {
            valueServiceSlim.setSelected();
            valueServiceSlim.disable();
            valueTypeSlim.setSelected();
            valueTypeSlim.disable();
        } else {
            valueServiceSlim.enable();
        }

    }

    updateTypes(e) {
        console.info('update types');
        let selectedValue = e.target.selectedOptions[0]?.getAttribute('value');
        for(let i = 0; i < Object.keys(this.prefillTypes).length; i++) {
            if(selectedValue === Object.keys(this.prefillTypes)[i]) {
                let id = e.target.id.split("_")[1];
                let slim = document.getElementById("valueType_" + id).slim;
                console.log(slim);
                let typeValues = [];
                for(let j = 0; j < Object.entries(this.prefillTypes)[i][1].length; j++) {
                    let value = Object.entries(this.prefillTypes)[i][1][j];
                    typeValues[j] = {text : value};
                }
                console.log(slim);
                slim.setSelected();
                slim.setData([]);
                slim.setData(typeValues);
                slim.setSelected();
                slim.enable();
            }
        }
    }

    serializeFieldForm(form) {
        let fd = new FormData(form);

        return {
            id: Number(form.id),
            description: fd.get('description') || '',
            fieldType: fd.get('fieldType') || 'text',
            required: fd.has('required'),
            favorisable: fd.has('favorisable'),
            readOnly: fd.has('readOnly'),
            prefill: fd.has('prefill'),
            search: fd.has('search'),
            valueServiceName: fd.get('valueServiceName') || '',
            valueType: fd.get('valueType') || '',
            valueReturn: fd.get('valueReturn') || '',
            stepZero: fd.has('stepZero'),
            workflowStepsIds: fd.getAll('workflowStepsIds')
                .map(value => Number(value))
                .filter(value => !Number.isNaN(value))
        };
    }

    async saveFields() {
        let forms = Array.from(document.querySelectorAll('form[name^="field-update"]'));
        let payload = forms.map(form => this.serializeFieldForm(form));
        let csrfToken = document.querySelector('meta[name="_csrf"]')?.getAttribute('content') || '';
        let csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content') || 'X-CSRF-TOKEN';

        this.btnSaveFields.classList.add('disabled');
        this.btnSaveFields.setAttribute('aria-disabled', 'true');

        try {
            let response = await fetch(`/${this.domain}/forms/${this.formId}/fields/update-all`, {
                method: 'PUT',
                headers: {
                    'Content-Type': 'application/json',
                    [csrfHeader]: csrfToken
                },
                body: JSON.stringify(payload),
                credentials: 'same-origin'
            });

            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }

            let successMessage = new Message();
            successMessage.type = "success";
            successMessage.text = this.messages.saveSuccess;
            successMessage.object = null;
            this.notificationCenter.launch(successMessage);
            this.dirtyIndicator?.markClean();
        } catch (error) {
            console.error('save fields error', error);
            let errorMessage = new Message();
            errorMessage.type = "error";
            errorMessage.text = this.messages.saveError;
            errorMessage.object = null;
            this.notificationCenter.launch(errorMessage);
        } finally {
            this.btnSaveFields.classList.remove('disabled');
            this.btnSaveFields.removeAttribute('aria-disabled');
        }
    }
}
