import FilesInput from "../utils/FilesInput.js?version=@resource.version@";

const fileInput = document.getElementById("es-id-send-sign-file-input");
const addDocModal = document.getElementById("es-id-add-doc");

if (fileInput && addDocModal) {
    addDocModal.addEventListener("shown.bs.modal", () => {
        const maxUploadSize = Number(document.querySelector('meta[name="esup-max-upload-size"]')?.content);
        const filesInput = new FilesInput(fileInput, maxUploadSize || undefined, null, null, false, null);
        addDocModal.addEventListener("hidden.bs.modal", () => filesInput.adapter.clear());
    }, {once: true});
}
