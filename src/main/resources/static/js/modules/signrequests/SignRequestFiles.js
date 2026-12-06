import FilesInput from "../utils/FilesInput.js?version=@resource.version@";

function metaContent(name) {
    return document.querySelector(`meta[name="${name}"]`)?.getAttribute("content") ?? "";
}

function parseJsonTextarea(id, fallback) {
    const value = document.getElementById(id)?.value;
    if (value == null || value === "") {
        return fallback;
    }
    try {
        return JSON.parse(value);
    } catch (error) {
        console.error("Unable to parse JSON from " + id, error);
        return fallback;
    }
}

function parseNumber(value) {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
}

const csrf = {
    headerName: metaContent("_csrf_header"),
    parameterName: metaContent("_csrf_parameter"),
    token: metaContent("_csrf")
};
const maxUploadSize = parseNumber(metaContent("esup-max-upload-size"));
const originalDocuments = parseJsonTextarea("es-id-signrequest-original-documents-json", []);
const signedDocuments = parseJsonTextarea("es-id-signrequest-signed-documents-json", []);
const documentsHistory = parseJsonTextarea("es-id-signrequest-documents-history-json", []);

[
    ["#es-id-multipart-files", originalDocuments],
    ["#es-id-signed-files", signedDocuments],
    ["#es-id-documents-history", documentsHistory]
].forEach(([selector, documents]) => {
    const input = document.querySelector(selector);
    if (input != null) {
        new FilesInput(input, maxUploadSize, csrf, documents, true);
    }
});
