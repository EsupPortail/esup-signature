import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";

export class FormManualAdd {
    constructor() {
        this.btnAddField = document.getElementById('es-id-btn-add-field');
        this.btnRemove = document.getElementById('btn-remove');
        this.initListeners();
    }

    initListeners() {
        this.btnAddField?.addEventListener('click', event => this.addField(event));
        this.btnRemove?.addEventListener('click', event => this.removeField(event));
        document.getElementById('es-id-title')?.addEventListener('input', () => this.computeName());
        document.getElementById('es-id-title-manual')?.addEventListener('change', () => this.computeNameManual());
    }

    addField() {
        const controlForm = document.getElementById('es-id-repeating-input-fields');
        const currentEntry = this.btnAddField.closest('.es-entry');
        const newEntry = currentEntry.cloneNode(true);
        controlForm.append(newEntry);
        newEntry.querySelectorAll('input').forEach(input => input.value = '');
        const entries = Array.from(controlForm.querySelectorAll('.es-entry'));
        entries.slice(0, -1).forEach(entry => entry.querySelectorAll('.btn-add-field').forEach(button => {
            button.classList.remove('btn-add-field', 'btn-success');
            button.classList.add('btn-remove', 'btn-danger');
            button.replaceChildren(cloneTemplate('es-id-icon-minus-template'));
        }));
    }

    removeField(event) {
        event.preventDefault();
        this.btnRemove.closest('.es-entry')?.remove();
    }

    computeName() {
        const name = document.getElementById('name');
        if (name) name.value = document.getElementById('es-id-title').value.toLowerCase().replace(/[\W_]/g, '_');
    }

    computeNameManual() {
        const name = document.getElementById('es-id-name-manual');
        if (name) name.value = document.getElementById('es-id-title-manual').value.replace(/[^a-zA-Z0-9 ]/g, '');
    }
}
