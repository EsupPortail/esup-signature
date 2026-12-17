import {cloneTemplate, templateHtml} from "./DomTemplates.js?version=@resource.version@";
import * as FilePond from "./FilePondWidget.js?version=@resource.version@";
import {getDocument, GlobalWorkerOptions} from "/vendor/pdfjs-dist/legacy/build/pdf.mjs?version=@resource.version@";
import {CsrfToken} from "../../prototypes/CsrfToken.js?version=@resource.version@";
import {EventFactory} from "./EventFactory.js?version=@resource.version@";

const DEFAULT_PDF_PREVIEW_SCALE = 1.5;
const MIN_PDF_PREVIEW_SCALE = 0.5;
const MAX_PDF_PREVIEW_SCALE = 2.5;
const PDF_PREVIEW_SCALE_STEP = 0.25;
const MIN_PDF_PREVIEW_LOADING_MS = 300;

GlobalWorkerOptions.workerSrc = `/vendor/pdfjs-dist/legacy/build/pdf.worker.min.mjs?version=@resource.version@`;

export default class FilesInputFilePond extends EventFactory {

    constructor(input, maxSize, csrf, documents, readOnly, signBookId) {
        super();
        this.input = input;
        if (!(input instanceof Element)) this.input = input[0];
        this.signBookId = signBookId;
        this.csrf = new CsrfToken(csrf);
        this.title = document.getElementById("es-id-title-wiz");
        this.maxSizeBytes = maxSize != null ? Number(maxSize) : 1000000000;
        this.readOnly = readOnly === true;
        this.form = this.input.closest('form');
        this.form?.querySelector('#es-id-wiz-force-all-sign')?.setAttribute('data-es-file-count-min', '2');
        this.fileCountDependentControls = this.form?.querySelectorAll('[data-es-file-count-min], [data-es-file-count-equals]') ?? [];
        this.abortController = new AbortController();
        this.adapter = new FilePondFilesInputAdapter(this);
        this.fileInput = this.adapter.init(documents || []);
        this.input.filesInputFilePond = this;
        this.fileInput.element.filesInputFilePond = this;
        this.initListeners();
    }

    initListeners() {
        const options = {signal: this.abortController.signal};
        for (const eventName of ['fileselect', 'fileremoved', 'filecleared']) {
            this.input.addEventListener(eventName, () => this.updateFileCountDependentControls(), options);
        }
        this.input.addEventListener('fileclear', () => this.adapter.command('unlock'), options);
        this.input.addEventListener('change', () => this.updateZipOptionVisibility(), options);
        this.updateFileCountDependentControls();
        this.updateZipOptionVisibility();
    }

    destroy() {
        if (this.abortController.signal.aborted) return;
        this.abortController.abort();
        delete this.input.filesInputFilePond;
        delete this.fileInput.element.filesInputFilePond;
        // Restore synchronously before HTMX removes the widget; then stop its processes and listeners.
        FilePond.destroy(this.fileInput.element);
        this.fileInput.destroy();
        this.adapter.revokePreviewObjectUrl();
    }

    updateFileCountDependentControls(fileCount = this.adapter.getFileCount()) {
        const normalizedFileCount = Number(fileCount) || 0;
        this.fileCountDependentControls.forEach(control => {
            const minimum = Number(control.dataset.esFileCountMin);
            const expected = Number(control.dataset.esFileCountEquals);
            const hasMinimum = Number.isFinite(minimum);
            const hasExpected = Number.isFinite(expected);
            const visible = (!hasMinimum || normalizedFileCount >= minimum)
                && (!hasExpected || normalizedFileCount === expected);

            control.classList.toggle('d-none', !visible);
            if (!visible) {
                control.querySelectorAll('input[type="checkbox"], input[type="radio"]').forEach(input => { input.checked = false; });
            }
        });
    }

    getUnzipOptionContainer() {
        return this.form?.querySelector('[data-es-unzip-option-container]');
    }

    getUnzipOption() {
        return this.form?.querySelector('[data-es-unzip-option]');
    }

    getSelectedFiles() {
        return this.adapter.getNativeFiles();
    }

    isZipFile(file) {
        if(file == null) {
            return false;
        }
        const fileName = (file.name || file.filename || '').toLowerCase();
        const contentType = (file.type || file.fileType || '').toLowerCase();
        return fileName.endsWith('.zip') || contentType.includes('zip');
    }

    updateZipOptionVisibility() {
        const unzipOptionContainer = this.getUnzipOptionContainer();
        const unzipOption = this.getUnzipOption();
        if(unzipOptionContainer == null || unzipOption == null) {
            return;
        }
        const hasZip = this.getSelectedFiles().some(file => this.isZipFile(file));
        unzipOptionContainer.classList.toggle('d-none', !hasZip);
        unzipOption.checked = hasZip;
    }

    changeUploadUrl() {
        let uploadUrl = "/ws-secure/global/add-docs/" + this.signBookId + "?" + this.csrf.parameterName + "=" + this.csrf.token;
        const unzipOption = this.getUnzipOption();
        if(unzipOption?.checked) {
            uploadUrl += "&unzip=true";
        }
        return uploadUrl;
    }
}

class FilePondFilesInputAdapter {

    constructor(filesInput) {
        this.filesInput = filesInput;
        this.input = filesInput.input;
        this.readOnly = filesInput.readOnly;
        this.pond = null;
        this.locked = false;
        this.uploadPromise = null;
        this.uploadRunId = 0;
        this.batchCancelled = false;
        this.revertedDocumentIds = new Set();
        this.abortedUploads = new Map();
        this.activeUploads = new Map();
        this.previewObjectUrl = null;
    }

    message(key, fallback, ...parameters) {
        const template = globalThis.esupMessage?.(key, fallback) ?? fallback;
        return template.replace(/\{(\d+)}/g, (match, index) => parameters[Number(index)] ?? match);
    }

    escapeHtml(value) {
        const element = document.createElement("div");
        element.textContent = value;
        return element.innerHTML;
    }

    dispatchEvent(type, detail = []) {
        this.input.dispatchEvent(new CustomEvent(type, {bubbles: true, cancelable: true, detail}));
    }

    init(documents) {
        console.info("Enable FilePond for : " + this.input.getAttribute("name"));
        const container = this.input.closest(".file-loading");
        if (container != null) {
            container.classList.remove("file-loading");
            container.classList.add("esup-filepond-container");
        }
        const options = {
            fileIconClass: file => this.getIconClass(file),
            previewLabel: file => this.message("filepond.preview.viewFile", "", file.filename),
            allowBrowse: !this.readOnly,
            allowDrop: !this.readOnly,
            allowPaste: !this.readOnly,
            allowMultiple: this.input.multiple,
            allowReorder: !this.readOnly && this.input.multiple,
            allowRemove: !this.readOnly,
            allowRevert: !this.readOnly,
            files: documents.map(document => this.toInitialFile(document)),
            name: this.input.getAttribute("name") || "multipartFiles",
            beforeAddFile: file => this.validateFile(file),
            beforeRemoveFile: file => this.removeServerFile(file),
            onaddfile: (error, file) => {
                if (error == null) {
                    if (file?.origin === FilePond.FileOrigin.INPUT) {
                        this.dispatchEvent("fileselect", [file]);
                        this.dispatchEvent("filebatchselected", [this.getNativeFiles()]);
                        this.dispatchEvent("change");
                    }
                }
            },
            onremovefile: (error, file) => {
                if (error == null) {
                    this.dispatchEvent("fileremoved", [file]);
                    this.dispatchEvent("change");
                }
            },
            onupdatefiles: files => this.filesInput.updateFileCountDependentControls(files.length),
            onprocessfilestart: file => {
                this.handleProcessStart(file);
            },
            onprocessfileabort: file => this.handleUploadAbort(file),
            onprocessfilerevert: file => this.handleFileReverted(file),
            onprocessfile: (error, file) => {
                if (error != null) {
                    this.notifyUploadError(this.getUploadErrorMessage(error), file);
                } else {
                    this.storeUploadedDocuments(file);
                    this.activeUploads.delete(this.getNativeFileKey(file.file || {}));
                    this.handleSingleFileProcessed(file);
                }
            },
            onactivatefile: file => this.previewFile(file)
        };
        if (!this.usesNativeMultipartSubmit()) {
            options.server = {
                process: (fieldName, file, metadata, load, error, progress, abort) => {
                    return this.processFile(fieldName, file, load, error, progress, abort);
                },
                revert: (uniqueFileId, load, error) => {
                    this.revertFile(uniqueFileId, load, error);
                }
            };
        }
        this.pond = FilePond.create(this.input, options);
        this.pond.element.classList.add("es-esup-filepond");
        if (this.readOnly) {
            this.pond.element.classList.add("es-esup-filepond-readonly");
        } else if (options.server) {
            const statusId = this.input.getAttribute("data-es-processing-status");
            this.processingStatus = statusId && document.getElementById(statusId);
            if (!this.processingStatus) {
                this.processingStatus = cloneTemplate("es-id-filepond-processing-status-template").firstElementChild;
                this.processingStatus.id = "es-id-filepond-processing-status-" + this.input.id;
                this.pond.element.insertAdjacentElement("afterend", this.processingStatus);
            }
            this.pond.element.classList.add("mb-0");
        }
        return this.pond;
    }

    usesNativeMultipartSubmit() {
        const formAction = this.filesInput.form?.getAttribute("action") || "";
        return formAction.includes("/signrequests/clone/") || formAction.includes("/signbooks/add-docs/");
    }

    command(command, ...args) {
        switch(command) {
            case "getFilesCount":
                return this.getFileCount();
            case "getFileList":
                return this.asBootstrapFileList(this.getNativeFiles());
            case "getFileStack":
                return this.getNativeFiles();
            case "upload":
                return this.upload();
            case "clear":
                return this.clear();
            case "clearFileStack":
                return this.clearFileStack();
            case "readFiles":
                return this.readFiles(args[0]);
            case "cancel":
                return this.cancel();
            case "unlock":
                this.locked = false;
                this.setControlsDisabled(false);
                return this.input;
            case "lock":
                this.locked = true;
                this.setControlsDisabled(true);
                return this.input;
            default:
                console.debug("Unsupported FilePond fileinput command", command);
                return this.input;
        }
    }

    setControlsDisabled(disabled) {
        if (this.pond?.element) {
            this.pond.element.inert = disabled;
        }
    }

    getFileCount() {
        return this.pond?.getFiles().length || 0;
    }

    getNativeFiles() {
        return this.pond.getFiles()
            .filter(file => file.origin === FilePond.FileOrigin.INPUT)
            .map(file => file.file)
            .filter(file => file != null);
    }

    asBootstrapFileList(files) {
        const fileList = Array.from(files || []);
        fileList.size = function() {
            return this.length;
        };
        return fileList;
    }

    upload() {
        if (this.locked) {
            return this.uploadPromise;
        }
        if (this.uploadErrorElement != null) {
            this.uploadErrorElement.hidden = true;
        }
        const uploadRunId = ++this.uploadRunId;
        this.locked = true;
        this.setControlsDisabled(true);
        this.batchCancelled = false;
        this.uploadErrorNotified = false;
        this.uploadAbortNotified = false;
        this.uploadSuccessTriggered = false;
        this.activeUploads.clear();
        this.uploadPromise = this.cleanupAbortedUploads()
            .then(() => {
                if (uploadRunId !== this.uploadRunId || this.batchCancelled) {
                    return [];
                }
                const filesToProcess = this.getFilesToProcess();
                if (filesToProcess.length === 0) {
                    return this.synchronizeDocumentOrder().then(() => {
                        this.locked = false;
                        this.setControlsDisabled(false);
                        this.triggerBatchUploadSuccess([]);
                        return [];
                    });
                }
                return this.pond.processFiles(filesToProcess)
                    .then(files => this.synchronizeDocumentOrder().then(() => files));
            })
            .then(files => {
                if (uploadRunId !== this.uploadRunId || this.batchCancelled || !this.locked) {
                    return [];
                }
                this.locked = false;
                this.setControlsDisabled(false);
                this.triggerBatchUploadSuccess(files);
                return files;
            })
            .catch(error => {
                if (uploadRunId !== this.uploadRunId) {
                    return [];
                }
                this.locked = false;
                this.setControlsDisabled(false);
                if (!this.batchCancelled && error?.aborted !== true && this.uploadErrorNotified !== true) {
                    this.notifyUploadError(this.getUploadErrorMessage(error));
                }
                return [];
            });
        return this.uploadPromise;
    }

    getFilesToProcess() {
        return this.pond.getFiles()
            .filter(file => file.origin === FilePond.FileOrigin.INPUT)
            .filter(file => file.status !== FilePond.FileStatus.PROCESSING_COMPLETE);
    }

    triggerBatchUploadSuccess(files) {
        if (this.uploadSuccessTriggered === true) {
            return;
        }
        this.uploadSuccessTriggered = true;
        this.dispatchEvent("filebatchuploadsuccess", [files]);
    }

    async synchronizeDocumentOrder() {
        const documentIds = this.pond.getFiles()
            .flatMap(file => {
                const initialDocumentId = file?.getMetadata?.("documentId");
                if (initialDocumentId != null) {
                    return [initialDocumentId];
                }
                const uploadedDocuments = file?.getMetadata?.("uploadedDocuments")
                    || this.getUploadedDocuments(file?.serverId);
                return uploadedDocuments.map(document => document.id);
            })
            .filter(documentId => documentId != null);
        if (documentIds.length === 0) {
            return;
        }
        const response = await fetch("/ws-secure/global/reorder-docs/" + this.filesInput.signBookId, {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                [this.filesInput.csrf.headerName]: this.filesInput.csrf.token
            },
            body: JSON.stringify(documentIds)
        });
        if (!response.ok) {
            const message = await response.text();
            throw new Error(message || response.statusText || this.message("filepond.error.reorder", "Erreur durant le classement des documents"));
        }
    }

    clear() {
        this.dispatchEvent("fileclear");
        this.pond.removeFiles();
        this.dispatchEvent("filecleared");
        this.dispatchEvent("change");
        return this.input;
    }

    clearFileStack() {
        this.pond.getFiles()
            .filter(file => file.origin === FilePond.FileOrigin.INPUT)
            .forEach(file => this.pond.removeFile(file.id));
        return this.input;
    }

    readFiles(files) {
        const nativeFiles = Array.from(files || []);
        if (nativeFiles.length === 0) {
            return this.input;
        }
        this.pond.addFiles(nativeFiles)
            .then(() => this.dispatchEvent("filebatchselected", [nativeFiles]))
            .catch(error => this.dispatchEvent("fileuploaderror", [error]));
        return this.input;
    }

    cancel() {
        this.pond.getFiles()
            .filter(file => typeof file.abortProcessing === "function")
            .forEach(file => file.abortProcessing());
        this.locked = false;
        this.setControlsDisabled(false);
        return this.input;
    }

    validateFile(fileItem) {
        const file = fileItem.file || fileItem;
        if (file?.size == null || this.filesInput.maxSizeBytes <= 0) {
            return true;
        }
        if (file.size <= this.filesInput.maxSizeBytes) {
            return true;
        }
        const maxSize = this.formatSize(this.filesInput.maxSizeBytes);
        const message = this.message(
            "filepond.error.fileTooLarge",
            "Le fichier {0} dépasse la taille maximale autorisée ({1}).",
            file.name || "",
            maxSize
        );
        if (typeof esupDialog !== "undefined") {
            esupDialog.alert({dialogType: 'warning', message});
        } else {
            window.alert(message);
        }
        this.dispatchEvent("fileuploaderror", [message]);
        return false;
    }

    processFile(fieldName, file, load, error, progress, abort) {
        let request;
        let passwordDialog = null;
        let cancelled = false;
        const cancelUpload = () => {
            if (cancelled) {
                return;
            }
            cancelled = true;
            request?.abort();
            passwordDialog?.dismiss();
            passwordDialog = null;
            this.rememberAbortedUpload(file);
            this.handleUploadAbort();
            abort();
        };
        const send = (password = null) => {
            if (cancelled) {
                return;
            }
            request = new XMLHttpRequest();
            const message = this.processingStatus.firstElementChild;
            let processingTimer;
            const waitForServer = () => {
                if (processingTimer !== undefined) {
                    return;
                }
                processingTimer = window.setTimeout(() => {
                    message.classList.remove("invisible");
                    message.classList.add("show");
                }, 3000);
            };
            // Register upload listeners before open() for browser compatibility.
            request.upload.addEventListener("load", waitForServer, {once: true});
            request.upload.addEventListener("progress", event => {
                progress(event.lengthComputable, event.loaded, event.total);
                if (event.lengthComputable && event.loaded === event.total) {
                    waitForServer();
                }
            });
            request.open("POST", this.filesInput.changeUploadUrl(), true);
            request.setRequestHeader(this.filesInput.csrf.headerName, this.filesInput.csrf.token);
            request.addEventListener("loadend", () => {
                window.clearTimeout(processingTimer);
                message.classList.remove("show");
                message.classList.add("invisible");
            }, {once: true});
            request.onload = () => {
                if (cancelled) {
                    return;
                }
                if (request.status >= 200 && request.status < 300) {
                    this.rememberActiveUploadDocuments(file, request.responseText);
                    load(request.responseText);
                    return;
                }
                let response;
                try {
                    response = JSON.parse(request.responseText);
                } catch (e) {
                    // Upload errors can also be returned as plain text.
                }
                if (response?.code === "PDF_PASSWORD_REQUIRED" && typeof esupDialog !== "undefined") {
                    const explanation = this.message("filepond.password.explanation", "");
                    const message = password == null ? explanation : response.message + " " + explanation;
                    const inputId = "es-id-filepond-pdf-password-" + this.input.id;
                    passwordDialog = esupDialog.prompt({
                        title: this.escapeHtml(this.message("filepond.password.title", "", file.name)),
                        message: this.escapeHtml(message),
                        inputType: "password",
                        buttons: {
                            cancel: {id: inputId + "-cancel", label: this.message("common.action.cancel", "")},
                            confirm: {id: inputId + "-confirm", label: this.message("filepond.password.unlock", "")}
                        },
                        callback: value => {
                            if (cancelled) {
                                return;
                            }
                            if (value === null) {
                                cancelUpload();
                            } else if (value.length === 0) {
                                return false;
                            } else {
                                passwordDialog.addEventListener("hidden.bs.modal", () => {
                                    passwordDialog = null;
                                    send(value);
                                }, {once: true});
                            }
                        }
                    });
                    passwordDialog.querySelector("input[type='password']").id = inputId;
                    passwordDialog.id = inputId + "-dialog";
                    return;
                }
                const message = response?.message || request.responseText || request.statusText;
                this.lastUploadErrorMessage = message;
                error(message);
            };
            request.onerror = () => {
                if (cancelled) {
                    return;
                }
                const message = this.message("filepond.error.upload", "");
                this.lastUploadErrorMessage = message;
                error(message);
            };
            const formData = new FormData();
            formData.append(fieldName, file, file.name);
            if (password != null) {
                formData.append("pdfPassword", password);
            }
            request.send(formData);
        };
        send();
        return {abort: cancelUpload};
    }

    storeUploadedDocuments(file) {
        const uploadedDocuments = this.getUploadedDocuments(file?.serverId);
        if (uploadedDocuments.length > 0 && typeof file?.setMetadata === "function") {
            file.setMetadata("uploadedDocuments", uploadedDocuments, true);
        }
    }

    revertFile(uniqueFileId, load, error) {
        const uploadedDocuments = this.getUploadedDocuments(uniqueFileId);
        if (uploadedDocuments.length === 0) {
            load();
            return;
        }
        this.removeUploadedDocuments(uploadedDocuments)
            .then(() => load())
            .catch(e => error(this.getUploadErrorMessage(e)));
    }

    handleFileReverted(file) {
        if (file?.id == null) {
            return;
        }
        window.setTimeout(() => {
            try {
                this.pond.removeFile(file.id, {revert: false});
            } catch (e) {
                console.debug("FilePond reverted file removal skipped", e);
            }
        }, 0);
    }

    removeUploadedDocuments(uploadedDocuments) {
        const documentIds = uploadedDocuments
            .map(document => document?.id)
            .filter(documentId => documentId != null)
            .filter(documentId => !this.revertedDocumentIds.has(String(documentId)));
        if (documentIds.length === 0) {
            return Promise.resolve();
        }
        return Promise.all(documentIds.map(documentId => this.removeDocumentById(documentId)))
            .then(() => documentIds.forEach(documentId => this.revertedDocumentIds.add(String(documentId))));
    }

    async removeDocumentById(documentId) {
        const response = await fetch("/ws-secure/global/remove-doc/" + documentId + "?" + this.filesInput.csrf.parameterName + "=" + this.filesInput.csrf.token, {
            method: "POST",
            headers: {
                [this.filesInput.csrf.headerName]: this.filesInput.csrf.token
            }
        });
        if (!response.ok) {
            throw new Error(response.statusText || this.message("filepond.error.delete", "Erreur durant la suppression du document"));
        }
    }

    getUploadedDocuments(serverId) {
        if (!serverId) {
            return [];
        }
        try {
            const response = JSON.parse(serverId);
            if (Array.isArray(response)) {
                return response.filter(document => document?.id != null);
            }
            if (response?.id != null) {
                return [response];
            }
        } catch (e) {
            console.debug("FilePond upload response is not a document list", e);
        }
        return [];
    }

    getUploadedDocumentIds(serverId) {
        return this.getUploadedDocuments(serverId)
            .map(document => document.id)
            .filter(documentId => documentId != null);
    }

    handleProcessStart(file) {
        if (this.batchCancelled) {
            window.setTimeout(() => file?.abortProcessing?.(), 0);
            return;
        }
        this.rememberActiveUpload(file);
        if (this.uploadErrorElement != null) {
            this.uploadErrorElement.hidden = true;
        }
        if (!this.locked) {
            this.uploadRunId++;
            this.uploadAbortNotified = false;
            this.uploadErrorNotified = false;
        }
    }

    handleUploadAbort(file = null) {
        if (this.uploadAbortNotified === true) {
            return;
        }
        this.rememberAbortedUpload(file);
        this.rememberActiveUploadsAsAborted();
        this.batchCancelled = true;
        this.uploadRunId++;
        this.uploadAbortNotified = true;
        this.locked = false;
        this.setControlsDisabled(false);
        this.uploadPromise = null;
        this.dispatchEvent("fileuploaderror", [{aborted: true, file}]);
        window.setTimeout(() => {
            this.abortQueuedFiles(file);
            this.resetInterruptedFiles();
            this.batchCancelled = false;
        }, 0);
    }

    rememberAbortedUpload(fileItemOrNativeFile = null) {
        const nativeFile = fileItemOrNativeFile?.file || fileItemOrNativeFile;
        if (nativeFile?.name == null) {
            return;
        }
        const documentIds = this.getUploadedDocumentIds(fileItemOrNativeFile?.serverId);
        if (documentIds.length > 0) {
            this.abortedUploads.set(this.getNativeFileKey(nativeFile), documentIds);
        }
    }

    rememberActiveUpload(fileItem) {
        const nativeFile = fileItem?.file;
        if (nativeFile?.name == null) {
            return;
        }
        this.activeUploads.set(this.getNativeFileKey(nativeFile), []);
    }

    rememberActiveUploadDocuments(nativeFile, serverId) {
        if (nativeFile?.name == null) {
            return;
        }
        const uploadKey = this.getNativeFileKey(nativeFile);
        this.activeUploads.set(uploadKey, this.getUploadedDocumentIds(serverId));
    }

    rememberActiveUploadsAsAborted() {
        this.activeUploads.forEach((documentIds, uploadKey) => {
            if (documentIds.length > 0) {
                this.abortedUploads.set(uploadKey, documentIds);
            }
        });
        this.activeUploads.clear();
    }

    cleanupAbortedUploads() {
        const documentIds = [...new Set(Array.from(this.abortedUploads.values()).flat())];
        if (documentIds.length === 0) {
            return Promise.resolve();
        }
        return Promise.all(documentIds.map(documentId => this.removeDraftDocument(documentId)))
            .then(() => {
                this.abortedUploads.clear();
            });
    }

    async removeDraftDocument(documentId) {
        const params = new URLSearchParams();
        params.set(this.filesInput.csrf.parameterName, this.filesInput.csrf.token);
        const response = await fetch("/ws-secure/global/remove-draft-doc/" + documentId + "?" + params.toString(), {
            method: "POST",
            headers: {
                [this.filesInput.csrf.headerName]: this.filesInput.csrf.token
            }
        });
        if (!response.ok) {
            throw new Error(response.statusText || this.message("filepond.error.cleanup", "Erreur durant le nettoyage du document annulé"));
        }
    }

    handleSingleFileProcessed(file) {
        if (this.locked || this.batchCancelled) {
            return;
        }
        if (this.getFilesToProcess().length > 0) {
            return;
        }
        this.synchronizeDocumentOrder()
            .then(() => this.triggerBatchUploadSuccess([file]))
            .catch(error => this.notifyUploadError(this.getUploadErrorMessage(error), file));
    }

    getNativeFileKey(file) {
        return [file.name || "", file.size || "", file.type || ""].join("|");
    }

    abortQueuedFiles(sourceFile = null) {
        this.pond.getFiles()
            .filter(file => file !== sourceFile)
            .filter(file => file.status === FilePond.FileStatus.PROCESSING || file.status === FilePond.FileStatus.PROCESSING_QUEUED)
            .filter(file => typeof file.abortProcessing === "function")
            .forEach(file => {
                try {
                    file.abortProcessing();
                } catch (e) {
                    console.debug("FilePond abort skipped", e);
                }
            });
    }

    resetInterruptedFiles() {
        const interruptedFiles = this.pond.getFiles()
            .filter(file => file.origin === FilePond.FileOrigin.INPUT)
            .filter(file => file.status !== FilePond.FileStatus.PROCESSING_COMPLETE)
            .map(file => ({
                id: file.id,
                file: file.file,
                index: this.pond.getFiles().indexOf(file)
            }))
            .filter(item => item.file != null);

        interruptedFiles.reduce((promise, item) => {
            return promise
                .then(() => Promise.resolve(this.pond.removeFile(item.id, {revert: false})))
                .then(() => this.pond.addFile(item.file, {index: item.index}))
                .catch(e => console.debug("FilePond interrupted file reset skipped", e));
        }, Promise.resolve());
    }

    notifyUploadError(message, file = null) {
        if (this.uploadErrorNotified === true) {
            return;
        }
        this.uploadErrorNotified = true;
        const errorMessage = message || this.message("filepond.error.upload", "Erreur durant le transfert");
        this.locked = false;
        this.setControlsDisabled(false);
        this.dispatchEvent("fileuploaderror", [errorMessage, file]);
        if (this.uploadErrorElement == null) {
            this.uploadErrorElement = document.createElement("div");
            this.uploadErrorElement.id = "es-id-filepond-upload-error-" + this.input.id;
            this.uploadErrorElement.className = "alert alert-danger bg-body border rounded-3 mt-2 mb-0 text-break es-filepond-upload-error";
            this.uploadErrorElement.setAttribute("role", "alert");
            let anchor = this.pond.element;
            if (anchor.nextElementSibling === this.processingStatus) {
                anchor = this.processingStatus;
            }
            anchor.insertAdjacentElement("afterend", this.uploadErrorElement);
        }
        this.uploadErrorElement.textContent = errorMessage;
        this.uploadErrorElement.hidden = false;
    }

    getUploadErrorMessage(error) {
        if (this.lastUploadErrorMessage) {
            const message = this.lastUploadErrorMessage;
            this.lastUploadErrorMessage = null;
            return message;
        }
        if (typeof error === "string") {
            return error;
        }
        return error?.body || error?.main || error?.message || error?.error
            || this.message("filepond.error.upload", "Erreur durant le transfert");
    }

    async removeServerFile(file) {
        const deleteUrl = file?.getMetadata?.("deleteUrl");
        if (this.readOnly || !deleteUrl) {
            const uploadedDocuments = file?.getMetadata?.("uploadedDocuments") || this.getUploadedDocuments(file?.serverId);
            if (this.readOnly) {
                return true;
            }
            if (uploadedDocuments.length > 0) {
                return this.removeUploadedDocuments(uploadedDocuments);
            }
            return this.removeAbortedUpload(file);
        }
        const response = await fetch(deleteUrl, {
            method: "POST",
            headers: {
                [this.filesInput.csrf.headerName]: this.filesInput.csrf.token
            }
        });
        // FilePond expects false to refuse removal after an HTTP failure.
        return response.ok;
    }

    removeAbortedUpload(fileItem) {
        const nativeFile = fileItem?.file;
        if (nativeFile?.name == null) {
            return true;
        }
        const uploadKey = this.getNativeFileKey(nativeFile);
        const documentIds = this.abortedUploads.get(uploadKey) || [];
        if (documentIds.length === 0) {
            return true;
        }
        return Promise.all(documentIds.map(documentId => this.removeDraftDocument(documentId)))
            .then(() => {
                this.abortedUploads.delete(uploadKey);
                return true;
            });
    }

    openInitialFile(file) {
        const downloadUrl = file?.getMetadata?.("downloadUrl");
        if (downloadUrl) {
            window.open(downloadUrl, "_blank");
        }
    }

    previewFile(file) {
        if (this.isFileUploading(file)) {
            return;
        }
        const preview = this.getPreviewDescriptor(file);
        if (!preview.url) {
            this.openInitialFile(file);
            return;
        }
        const modal = this.getPreviewModal();
        modal.querySelector(".es-js-esup-filepond-preview-title").textContent = preview.name
            || this.message("filepond.preview.title", "Aperçu du fichier");
        const body = modal.querySelector(".js-esup-filepond-preview-body");
        const downloadLink = modal.querySelector(".js-esup-filepond-preview-download");
        this.destroyPdfPreview(modal);
        this.setPdfPreviewZoomControlsVisible(modal, this.isPdfPreview(preview));
        body.replaceChildren();
        const downloadUrl = preview.downloadUrl || preview.url;
        if (downloadUrl) {
            downloadLink.href = downloadUrl;
            downloadLink.classList.remove("d-none");
        } else {
            downloadLink.removeAttribute("href");
            downloadLink.classList.add("d-none");
        }

        if (this.isPdfPreview(preview)) {
            const pdfPreview = document.createElement("div");
            pdfPreview.className = "es-esup-filepond-preview-pdf";
            pdfPreview.setAttribute("aria-busy", "true");
            pdfPreview.innerHTML = this.createPdfPreviewLoadingMarkup();
            body.appendChild(pdfPreview);
            const previewToken = Symbol("pdf-preview");
            modal.esupFilePondPreviewToken = previewToken;
            modal.esupFilePondPdfScale = DEFAULT_PDF_PREVIEW_SCALE;
            modal.esupFilePondPdfLoadingStartedAt = performance.now();
            modal.esupFilePondPreviewShown = modal.classList.contains("show");
            this.applyPdfPreviewZoom(modal);
            this.updatePdfPreviewZoomLabel(modal);
            this.renderPdfPreview(preview.url, pdfPreview, modal, previewToken);
        } else if (this.isImagePreview(preview)) {
            const image = document.createElement("img");
            image.className = "es-esup-filepond-preview-image";
            image.alt = preview.name || this.message("filepond.preview.imageAlt", "Aperçu image");
            image.src = preview.url;
            body.appendChild(image);
        } else {
            const fallback = document.createElement("div");
            fallback.className = "es-esup-filepond-preview-fallback";
            const icon = document.createElement("i");
            icon.className = "fi fi-rr-file text-muted";
            icon.setAttribute("aria-hidden", "true");
            const description = document.createElement("p");
            description.className = "mb-3";
            description.textContent = this.message(
                "filepond.preview.unavailable",
                "Aucun aperçu intégré disponible pour ce type de fichier."
            );
            const openLink = document.createElement("a");
            openLink.className = "btn btn-primary";
            openLink.href = preview.downloadUrl || preview.url;
            openLink.target = "_blank";
            openLink.rel = "noopener";
            openLink.textContent = this.message("filepond.preview.open", "Ouvrir le fichier");
            fallback.append(icon, description, openLink);
            body.appendChild(fallback);
        }

        modal.esupFilePondPreviewOwner = this;
        this.showPreviewModal(modal);
    }

    async renderPdfPreview(url, container, modal, previewToken) {
        if (modal.esupFilePondPdfRendering && modal.esupFilePondPdfRenderingToken === previewToken) {
            return;
        }
        modal.esupFilePondPdfRendering = true;
        modal.esupFilePondPdfRenderingToken = previewToken;
        try {
            let pdf = modal.esupFilePondPdfDocument;
            if (pdf == null) {
                const loadingTask = getDocument({
                    verbosity: 0,
                    url,
                    useWasm: true,
                    wasmUrl: "/vendor/pdfjs-dist/wasm/"
                });
                modal.esupFilePondPdfLoadingTask = loadingTask;
                pdf = await loadingTask.promise;
                if (modal.esupFilePondPdfLoadingTask === loadingTask) {
                    modal.esupFilePondPdfLoadingTask = null;
                }
            }
            if (modal.esupFilePondPreviewToken !== previewToken) {
                await pdf.destroy();
                return;
            }
            modal.esupFilePondPdfDocument = pdf;

            const pixelRatio = Math.min(window.devicePixelRatio || 1, 2);
            const scaleFrame = document.createElement("div");
            scaleFrame.className = "es-esup-pdf-preview-scale-frame";
            const documentPreview = document.createElement("div");
            documentPreview.className = "es-esup-pdf-preview-document";
            scaleFrame.appendChild(documentPreview);
            const pages = [];
            for (let pageNumber = 1; pageNumber <= pdf.numPages; pageNumber++) {
                const page = await pdf.getPage(pageNumber);
                const viewport = page.getViewport({scale: DEFAULT_PDF_PREVIEW_SCALE});
                const pagePreview = document.createElement("div");
                pagePreview.className = "es-esup-pdf-preview-page";
                const canvas = document.createElement("canvas");
                canvas.width = Math.ceil(viewport.width * pixelRatio);
                canvas.height = Math.ceil(viewport.height * pixelRatio);
                canvas.style.width = Math.ceil(viewport.width) + "px";
                canvas.style.height = Math.ceil(viewport.height) + "px";
                canvas.setAttribute(
                    "aria-label",
                    this.message("filepond.preview.pdfPage", "Page {0} du PDF", pageNumber)
                );
                pagePreview.appendChild(canvas);
                documentPreview.appendChild(pagePreview);
                pages.push({page, viewport, canvas});
            }

            if (modal.esupFilePondPreviewToken !== previewToken) {
                pages.forEach(({page}) => page.cleanup());
                await pdf.destroy();
                return;
            }

            for (const {page, viewport, canvas} of pages) {
                if (modal.esupFilePondPreviewToken !== previewToken) {
                    page.cleanup();
                    continue;
                }
                await page.render({
                    canvasContext: canvas.getContext("2d"),
                    transform: [pixelRatio, 0, 0, pixelRatio, 0, 0],
                    viewport
                }).promise;
                page.cleanup();
            }

            if (modal.esupFilePondPreviewToken === previewToken) {
                await this.waitForPdfPreviewReveal(modal);
            }

            if (modal.esupFilePondPreviewToken === previewToken) {
                container.replaceChildren(scaleFrame);
                this.applyPdfPreviewZoom(modal);
                container.removeAttribute("aria-busy");
                this.updatePdfPreviewZoomLabel(modal);
            }
        } catch (error) {
            if (modal.esupFilePondPreviewToken === previewToken) {
                this.showPdfPreviewError(
                    container,
                    this.message("filepond.preview.pdfError", "Impossible de générer l’aperçu PDF.")
                );
            }
        } finally {
            if (modal.esupFilePondPdfRenderingToken === previewToken) {
                modal.esupFilePondPdfRendering = false;
                modal.esupFilePondPdfRenderingToken = null;
            }
        }
    }

    createPdfPreviewLoadingMarkup() {
        return templateHtml("es-id-file-preview-loading-template");
    }

    waitForPdfPreviewReveal(modal) {
        const waits = [];
        const startedAt = modal.esupFilePondPdfLoadingStartedAt || performance.now();
        const remainingDelay = MIN_PDF_PREVIEW_LOADING_MS - (performance.now() - startedAt);
        if (remainingDelay > 0) {
            waits.push(new Promise(resolve => window.setTimeout(resolve, remainingDelay)));
        }
        if (!modal.esupFilePondPreviewShown) {
            waits.push(new Promise(resolve => modal.addEventListener("shown.bs.modal", resolve, {once: true})));
        }
        return Promise.all(waits).then(() => new Promise(resolve => {
            window.requestAnimationFrame(() => window.requestAnimationFrame(resolve));
        }));
    }

    async changePdfPreviewZoom(modal, delta) {
        const container = modal.querySelector(".es-esup-filepond-preview-pdf");
        const previewToken = modal.esupFilePondPreviewToken;
        if (container == null || previewToken == null || modal.esupFilePondPdfDocument == null || modal.esupFilePondPdfRendering) {
            return;
        }
        const nextScale = Math.min(MAX_PDF_PREVIEW_SCALE, Math.max(MIN_PDF_PREVIEW_SCALE,
            Number((modal.esupFilePondPdfScale + delta).toFixed(2))));
        if (nextScale === modal.esupFilePondPdfScale) {
            return;
        }
        modal.esupFilePondPdfScale = nextScale;
        this.applyPdfPreviewZoom(modal);
        this.updatePdfPreviewZoomLabel(modal);
    }

    applyPdfPreviewZoom(modal) {
        const container = modal.querySelector(".es-esup-filepond-preview-pdf");
        const documentPreview = container?.querySelector(".es-esup-pdf-preview-document");
        const scaleFrame = container?.querySelector(".es-esup-pdf-preview-scale-frame");
        if (documentPreview == null || scaleFrame == null) {
            return;
        }
        const zoom = modal.esupFilePondPdfScale / DEFAULT_PDF_PREVIEW_SCALE;
        scaleFrame.style.width = Math.ceil(documentPreview.offsetWidth * zoom) + "px";
        scaleFrame.style.height = Math.ceil(documentPreview.offsetHeight * zoom) + "px";
        documentPreview.style.transform = "scale(" + zoom + ")";
    }

    updatePdfPreviewZoomLabel(modal) {
        const label = modal.querySelector(".js-esup-filepond-pdf-zoom-value");
        if (label != null) {
            label.textContent = Math.round(modal.esupFilePondPdfScale * 100) + "%";
        }
    }

    setPdfPreviewZoomControlsVisible(modal, visible) {
        modal.querySelector(".es-js-esup-filepond-pdf-zoom-controls")?.classList.toggle("d-none", !visible);
    }

    showPdfPreviewError(container, message) {
        container.classList.add("es-esup-filepond-preview-fallback");
        container.removeAttribute("aria-busy");
        container.textContent = message;
    }

    destroyPdfPreview(modal) {
        modal.esupFilePondPreviewToken = null;
        const loadingTask = modal.esupFilePondPdfLoadingTask;
        const pdf = modal.esupFilePondPdfDocument;
        modal.esupFilePondPdfLoadingTask = null;
        modal.esupFilePondPdfDocument = null;
        modal.esupFilePondPdfRendering = false;
        modal.esupFilePondPdfRenderingToken = null;
        modal.esupFilePondPdfScale = DEFAULT_PDF_PREVIEW_SCALE;
        loadingTask?.destroy?.();
        pdf?.destroy?.();
    }

    getPreviewDescriptor(file) {
        const nativeFile = file?.file;
        const name = file?.filename || nativeFile?.name || "";
        const contentType = nativeFile?.type || file?.fileType || "";
        const downloadUrl = file?.getMetadata?.("downloadUrl") || "";
        const previewUrl = file?.getMetadata?.("previewUrl") || downloadUrl;
        if (nativeFile instanceof Blob && file?.origin === FilePond.FileOrigin.INPUT) {
            this.revokePreviewObjectUrl();
            this.previewObjectUrl = URL.createObjectURL(nativeFile);
            return {
                name,
                contentType,
                url: this.previewObjectUrl,
                downloadUrl: this.previewObjectUrl
            };
        }
        return {
            name,
            contentType,
            url: previewUrl,
            downloadUrl
        };
    }

    getPreviewModal() {
        let modal = document.getElementById("es-id-esup-filepond-preview-modal");
        if (modal != null) {
            return modal;
        }
        modal = document.createElement("div");
        modal.id = "es-id-esup-filepond-preview-modal";
        modal.className = "modal fade es-modal-consultation es-esup-filepond-preview-modal";
        modal.tabIndex = -1;
        modal.setAttribute("aria-hidden", "true");
        modal.replaceChildren(cloneTemplate("es-id-file-preview-modal-template"));
        const closeMessage = this.message("common.action.close", "Fermer");
        const zoomOutMessage = this.message("filepond.preview.zoomOut", "Zoom arrière");
        const zoomInMessage = this.message("filepond.preview.zoomIn", "Zoom avant");
        modal.querySelector(".es-js-esup-filepond-preview-title").textContent = this.message("filepond.preview.title", "Aperçu du fichier");
        modal.querySelector(".js-esup-filepond-preview-close-icon").setAttribute("aria-label", closeMessage);
        modal.querySelector(".js-esup-filepond-preview-close").textContent = closeMessage;
        modal.querySelector(".js-esup-filepond-preview-download").textContent = this.message("filepond.preview.download", "Télécharger");
        const zoomOutButton = modal.querySelector(".js-esup-filepond-pdf-zoom-out");
        zoomOutButton.title = zoomOutMessage;
        zoomOutButton.setAttribute("aria-label", zoomOutMessage);
        const zoomInButton = modal.querySelector(".js-esup-filepond-pdf-zoom-in");
        zoomInButton.title = zoomInMessage;
        zoomInButton.setAttribute("aria-label", zoomInMessage);
        modal.addEventListener("click", event => {
            if (event.target.closest(".js-esup-filepond-pdf-zoom-in") != null) {
                this.changePdfPreviewZoom(modal, PDF_PREVIEW_SCALE_STEP);
            } else if (event.target.closest(".js-esup-filepond-pdf-zoom-out") != null) {
                this.changePdfPreviewZoom(modal, -PDF_PREVIEW_SCALE_STEP);
            }
        });
        modal.addEventListener("shown.bs.modal", () => {
            modal.esupFilePondPreviewShown = true;
            this.applyPdfPreviewZoom(modal);
        });
        modal.addEventListener("hidden.bs.modal", () => {
            modal.esupFilePondPreviewShown = false;
            this.destroyPdfPreview(modal);
            this.setPdfPreviewZoomControlsVisible(modal, false);
            modal.querySelector(".js-esup-filepond-preview-body")?.replaceChildren();
            modal.esupFilePondPreviewOwner?.revokePreviewObjectUrl?.();
            modal.esupFilePondPreviewOwner = null;
        });
        document.body.appendChild(modal);
        return modal;
    }

    showPreviewModal(modal) {
        bootstrap.Modal.getOrCreateInstance(modal).show();
    }

    revokePreviewObjectUrl() {
        if (this.previewObjectUrl != null) {
            URL.revokeObjectURL(this.previewObjectUrl);
            this.previewObjectUrl = null;
        }
    }

    isPdfPreview(preview) {
        return (preview.contentType || "").toLowerCase().includes("pdf") || (preview.name || "").toLowerCase().endsWith(".pdf");
    }

    isImagePreview(preview) {
        return (preview.contentType || "").toLowerCase().startsWith("image/") || (preview.name || "").toLowerCase().match(/\.(jpg|jpeg|gif|png|svg|bmp|webp|tif|tiff)$/) != null;
    }

    isFileUploading(file) {
        return file?.status === FilePond.FileStatus.PROCESSING
            || file?.status === FilePond.FileStatus.PROCESSING_QUEUED;
    }

    getIconClass(file) {
        const ext = (file?.fileExtension || this.getExtension(file?.filename) || "").toLowerCase();
        if (ext.match(/^(sce)$/i)) {
            return "fi fi-rr-document-signed text-success";
        }
        if (ext.match(/^(pdf)$/i)) {
            return "fi fi-rr-file-pdf text-danger";
        }
        if (ext.match(/^(doc|docx|odt|rtf)$/i)) {
            return "fi fi-rr-file-word text-primary";
        }
        if (ext.match(/^(xls|xlsx|ods)$/i)) {
            return "fi fi-rr-file-excel text-success";
        }
        if (ext.match(/^(odp|ppt|pptx)$/i)) {
            return "fi fi-rr-file-powerpoint text-danger";
        }
        if (ext.match(/^(zip|rar|tar|gzip|gz|7z|bz2|xz|tgz)$/i)) {
            return "fi fi-rr-file-zipper text-warning";
        }
        if (ext.match(/^(htm|html|xhtml)$/i)) {
            return "fi fi-rr-file-code text-info";
        }
        if (ext.match(/^(txt|ini|csv|log|md|java|php|js|css|json|xml|yml|yaml)$/i)) {
            return "fi fi-rr-document text-info";
        }
        if (ext.match(/^(avi|mpg|mpeg|mkv|mov|mp4|3gp|webm|wmv)$/i)) {
            return "fi fi-rr-video-camera text-warning";
        }
        if (ext.match(/^(mp3|wav|ogg|oga|m4a|aac|flac)$/i)) {
            return "fi fi-rr-file-audio text-warning";
        }
        if (ext.match(/^(jpg|jpeg|gif|png|svg|bmp|webp|tif|tiff)$/i)) {
            return "fi fi-rr-file-image text-secondary";
        }
        return "fi fi-rr-file text-muted";
    }

    getExtension(filename) {
        if (!filename || !filename.includes(".")) {
            return "";
        }
        return filename.split(".").pop();
    }

    toInitialFile(document) {
        const downloadUrl = "/ws-secure/global/get-file/" + document.id;
        const previewUrl = "/ws-secure/global/get-file-inline/" + document.id;
        return {
            source: String(document.id),
            options: {
                type: "local",
                file: {
                    name: document.fileName,
                    size: document.size,
                    type: document.contentType
                },
                metadata: {
                    documentId: document.id,
                    deleteUrl: this.readOnly ? "" : "/ws-secure/global/remove-doc/" + document.id + "?" + this.filesInput.csrf.parameterName + "=" + this.filesInput.csrf.token,
                    downloadUrl,
                    previewUrl
                }
            }
        };
    }

    formatSize(size) {
        if (size >= 1000000000) {
            return (size / 1000000000).toFixed(1).replace(".0", "") + " Go";
        }
        if (size >= 1000000) {
            return (size / 1000000).toFixed(1).replace(".0", "") + " Mo";
        }
        return Math.ceil(size / 1000) + " Ko";
    }

}
