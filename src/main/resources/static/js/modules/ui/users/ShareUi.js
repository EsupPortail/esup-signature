import SelectUser from "../../utils/SelectUser.js?version=@resource.version@";
import {attachDirtyIndicator} from "../DirtyIndicator.js?version=@resource.version@";

export default class ShareUi {

    constructor() {
        console.info("Starting share UI");
        this.initListeners();
    }

    initListeners() {
        document.getElementById('es-id-select-target')?.addEventListener('change', () => this.toggleShareForm());
        document.getElementById('es-id-select-workflow')?.addEventListener('change', event => this.updateTypeCheckboxes(event));
        document.getElementById('es-id-select-form')?.addEventListener('change', event => this.updateTypeCheckboxes(event));
        this.initEditModal();
        document.addEventListener('htmx:after:swap', event => {
            if (event.detail.ctx?.target?.id === 'es-share-edit-content') this.initEditModal();
        });
        const checkSign = document.getElementById('check-sign');
        checkSign?.addEventListener('click', () => {
            document.getElementById('es-id-sign-mod')?.classList.toggle('d-none', !checkSign.checked);
        });
        if (checkSign?.checked) document.getElementById('es-id-sign-mod')?.classList.remove('d-none');
        document.getElementById('es-id-submit-share')?.addEventListener('click', () => {
            if (document.querySelector('div.form-check.required input[type="checkbox"]:checked')) {
                document.getElementById('es-id-send-share')?.click();
            } else {
                esupDialog.alert({dialogType: 'warning', message: document.getElementById('es-id-share-form').dataset.typeRequiredMessage});
            }
        });
    }

    initEditModal() {
        const form = document.getElementById('es-share-edit-form');
        if (!form || form.dataset.initialized === 'true') {
            return;
        }
        form.dataset.initialized = 'true';
        const csrf = {
            headerName: document.querySelector('meta[name="_csrf_header"]')?.content,
            parameterName: document.querySelector('meta[name="_csrf_parameter"]')?.content,
            token: document.querySelector('meta[name="_csrf"]')?.content
        };
        new SelectUser('es-share-edit-users', null, null, csrf);
        const signCheck = document.getElementById('es-share-edit-check-sign');
        const signMode = document.getElementById('es-share-edit-sign-mode');
        const updateSignMode = () => {
            if (signMode) {
                signMode.classList.toggle('d-none', !signCheck.checked);
            }
        };
        signCheck.addEventListener('change', updateSignMode);
        updateSignMode();
        form.esDirtyIndicator = attachDirtyIndicator({form, saveButton: document.getElementById('es-share-edit-save'), markCleanOnSubmit: form.closest('#es-settings-workspace') == null});
        bootstrap.Modal.getOrCreateInstance(document.getElementById('es-share-edit-modal')).show();
    }

    toggleShareForm() {
        const target = document.getElementById('es-id-select-target').value;
        document.getElementById('es-id-select-form-div')?.classList.toggle('d-none', target !== 'form');
        document.getElementById('es-id-select-workflow-div')?.classList.toggle('d-none', target !== 'workflow');
        if (target !== 'form' && target !== 'workflow') {
            document.querySelectorAll("input[id^='check-']").forEach(input => input.disabled = false);
        }
    }

    updateTypeCheckboxes(event) {
        document.querySelectorAll("input[id^='check-']").forEach(input => input.disabled = true);
        const allowed = event.target.selectedOptions[0]?.getAttribute('data');
        if (allowed) {
            allowed.replace('[', '').replace(']', '').split(',').forEach(type => {
                const checkbox = document.getElementById('check-' + type.trim());
                if (checkbox) checkbox.disabled = false;
            });
        }
    }
}
