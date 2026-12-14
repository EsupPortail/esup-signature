import {FormFieldsUi} from "../ui/forms/FormFieldsUi.js?version=@resource.version@";
import {FormManualAdd} from "../ui/forms/FormManualAdd.js?version=@resource.version@";

function readPrefillTypes() {
    const prefillTypes = {};
    document.querySelectorAll('#es-id-form-fields-prefill-types .js-prefill-service').forEach((service) => {
        prefillTypes[service.dataset.serviceName] = Array.from(
            service.querySelectorAll('.js-prefill-type'),
            (type) => type.dataset.typeName
        );
    });
    return prefillTypes;
}

function toggleCheckboxes(selector, checked) {
    document.querySelectorAll(selector).forEach((checkbox) => {
        if (!checkbox.disabled && checkbox.checked !== checked) {
            checkbox.click();
        }
    });
}

function syncHeaderCheckboxState(headerSelector, itemSelector) {
    const headerCheckbox = document.querySelector(headerSelector);
    if (!headerCheckbox) {
        return;
    }

    const enabledCheckboxes = [...document.querySelectorAll(itemSelector)].filter((checkbox) => !checkbox.disabled);
    if (enabledCheckboxes.length === 0) {
        headerCheckbox.checked = false;
        headerCheckbox.indeterminate = false;
        headerCheckbox.disabled = true;
        return;
    }

    const checkedCount = enabledCheckboxes.filter((checkbox) => checkbox.checked).length;
    headerCheckbox.disabled = false;
    headerCheckbox.checked = checkedCount === enabledCheckboxes.length;
    headerCheckbox.indeterminate = checkedCount > 0 && checkedCount < enabledCheckboxes.length;
}

function applyWorkflowStepsToAll(selectedValues) {
    document.querySelectorAll('.js-workflow-steps-select').forEach((select) => {
        const normalizedSelectedValues = Array.from(new Set(selectedValues));

        if (select.slim && typeof select.slim.setSelected === 'function') {
            select.slim.setSelected(normalizedSelectedValues);
            return;
        }

        Array.from(select.options || []).forEach((option) => {
            option.selected = normalizedSelectedValues.includes(option.value);
        });
        select.dispatchEvent(new Event('change', {bubbles: true}));
    });
}

function revealFormFields() {
    const container = document.getElementById('es-id-form-fields-container');
    const table = document.getElementById('es-form-fields-table');
    table?.removeAttribute('inert');
    table?.classList.remove('opacity-0');
    container?.setAttribute('aria-busy', 'false');
    document.getElementById('es-form-fields-loading')?.remove();
    document.getElementById('es-form-fields-actions')?.removeAttribute('inert');
}

if (document.documentElement.dataset.globalUiReady === 'true') {
    revealFormFields();
} else {
    document.addEventListener('globalUiReady', revealFormFields, {once: true});
}

const bodyData = document.body.dataset;
new FormFieldsUi(
    bodyData.esupWorkflowRole,
    Number.parseInt(bodyData.esupFormId, 10),
    readPrefillTypes(),
    {
        saveSuccess: bodyData.esupSaveSuccess,
        saveError: bodyData.esupSaveError
    }
);
new FormManualAdd();

const checkboxMappings = [
    {header: '#es-id-toggle-all-favorisable', items: '.js-field-favorisable'},
    {header: '#es-id-toggle-all-required', items: '.js-field-required'},
    {header: '#es-id-toggle-all-read-only', items: '.js-field-readonly'},
    {header: '#es-id-toggle-all-prefill', items: '.js-field-prefill'},
    {header: '#es-id-toggle-all-search', items: '.js-field-search'}
];

checkboxMappings.forEach(({header, items}) => {
    const headerCheckbox = document.querySelector(header);
    if (!headerCheckbox) {
        return;
    }

    headerCheckbox.addEventListener('change', () => {
        toggleCheckboxes(items, headerCheckbox.checked);
        syncHeaderCheckboxState(header, items);
    });
    document.querySelectorAll(items).forEach((checkbox) => {
        checkbox.addEventListener('change', () => syncHeaderCheckboxState(header, items));
    });
    syncHeaderCheckboxState(header, items);
});

const workflowStepsBulkSelect = document.getElementById('es-id-workflow-steps-bulk-input');
workflowStepsBulkSelect?.addEventListener('change', (event) => {
    const selectedValues = Array.from(event.target.selectedOptions || [], (option) => option.value);
    applyWorkflowStepsToAll(selectedValues);
});
