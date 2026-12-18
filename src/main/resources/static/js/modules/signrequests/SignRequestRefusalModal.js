import FilesInput from "../utils/FilesInput.js?version=@resource.version@";

function metaContent(name) {
    return document.querySelector(`meta[name="${name}"]`)?.getAttribute("content") ?? "";
}

function parseNumber(value) {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
}

const cloneModal = document.getElementById('es-id-clone-modal');
let filesInput = null;

function toggleSource() {
    const useExisting = document.getElementById('es-id-doc-source-existing')?.checked === true;
    const existing = document.getElementById('es-id-existing-block');
    const upload = document.getElementById('es-id-upload-block');
    const input = document.getElementById('es-id-multipart-files1');
    if (existing) {
        existing.style.display = 'none';
        if (useExisting) existing.style.display = '';
    }
    if (upload) {
        upload.style.display = '';
        if (useExisting) upload.style.display = 'none';
    }
    if (input) input.required = !useExisting;
    if (!useExisting && cloneModal?.classList.contains('show') && input && !filesInput) {
        const csrf = {
            headerName: metaContent("_csrf_header"),
            parameterName: metaContent("_csrf_parameter"),
            token: metaContent("_csrf")
        };
        filesInput = new FilesInput(input, parseNumber(metaContent("esup-max-upload-size")), csrf, null, false, null);
    }
}

document.querySelectorAll('input[name="documentSource"]').forEach(input => input.addEventListener('change', toggleSource));
toggleSource();

cloneModal?.addEventListener('shown.bs.modal', toggleSource);
