import NotificationCenter from "../NotificationCenter.js?version=@resource.version@";

let activeMobileSignatureFlow = null;

export class MobileSignatureFlow {

    constructor(owner, callbacks) {
        this.owner = owner;
        this.callbacks = callbacks;
    }

    static clearActiveFlow(flow) {
        if (activeMobileSignatureFlow === flow) {
            activeMobileSignatureFlow = null;
        }
    }

    getModalElement() {
        return document.getElementById("es-id-sign-request-mobile-sign-modal");
    }

    getModal() {
        const modalElement = this.getModalElement();
        return modalElement && window.bootstrap ? bootstrap.Modal.getOrCreateInstance(modalElement) : null;
    }

    ensureModalListeners() {
        const modalElement = this.getModalElement();
        if (modalElement == null || modalElement.dataset.mobileSignBound === "true") {
            return;
        }

        modalElement.addEventListener("shown.bs.modal", () => {
            const flow = activeMobileSignatureFlow ?? this;
            if (flow.callbacks.isTouchDevice()) {
                flow.initLocalSignaturePad();
            }
        });

        modalElement.addEventListener("hidden.bs.modal", () => {
            const flow = activeMobileSignatureFlow ?? this;
            flow.destroyLocalSignaturePad();
            if (activeMobileSignatureFlow != null) {
                if (activeMobileSignatureFlow.owner.mobilePreviewApplied) {
                    return;
                }
                activeMobileSignatureFlow.reset({clearToken: true});
                activeMobileSignatureFlow = null;
            }
        });
        modalElement.dataset.mobileSignBound = "true";
    }

    resetStatus() {
        [document.getElementById('es-id-sign-request-mobile-sign-modal-status')].filter(Boolean).forEach(element => {
            element.classList.add('d-none');
            element.classList.remove('alert-success', 'alert-danger', 'alert-warning');
            element.replaceChildren();
        });
    }

    showStatus(message, level) {
        [document.getElementById('es-id-sign-request-mobile-sign-modal-status')].filter(Boolean).forEach(element => {
            element.classList.remove('d-none', 'alert-success', 'alert-danger', 'alert-warning');
            element.classList.add(...('alert-' + level).split(/\s+/));
            element.textContent = message;
        });
    }

    stopPolling() {
        if (this.owner.mobileSignPollingInterval != null) {
            window.clearInterval(this.owner.mobileSignPollingInterval);
            this.owner.mobileSignPollingInterval = null;
        }
    }

    reset({clearToken = false, force = false} = {}) {
        if (this.owner.mobilePreviewApplied && (clearToken || clearToken === undefined) && !force) {
            return;
        }
        this.stopPolling();
        this.owner.mobilePreviewRequested = false;
        this.owner.mobilePreviewApplied = false;
        this.owner.mobilePreviewFinished = false;
        this.owner.mobileSignatureSaved = false;
        this.owner.mobilePersistPromise = null;
        this.owner.mobilePersistedSignImageNumber = null;
        this.owner.lastReceivedPreviewTimestamp = null;
        if (clearToken) {
            this.owner.mobileSignToken = null;
        }
        this.resetStatus();
    }

    startPolling() {
        this.stopPolling();
        this.owner.mobileSignPollingInterval = window.setInterval(() => {
            this.pollTokenStatus();
        }, 2000);
    }

    applyPreview(signImageBase64) {
        if (!signImageBase64) {
            return;
        }

        this.callbacks.ensureCanvasReadyForMobilePreview();
        this.callbacks.loadSignatureImage(signImageBase64);
        this.callbacks.enableDragAfterMobilePreview();
        this.callbacks.showEraseButton();
        this.owner.mobilePreviewApplied = true;
        this.owner.mobilePreviewRequested = false;
        this.showStatus("Signature recue. Verifiez l'apercu dans le document.", "success");
        NotificationCenter.showSnackbar("Signature mobile chargee dans le document", "success", {delay: 3000});
        this.startPolling();
        this.getModal()?.hide();
        if (this.owner.mobilePreviewFinished) {
            this.persistPreviewIfNeeded();
        }
    }

    persistPreviewIfNeeded() {
        if (!this.owner.mobilePreviewApplied || this.owner.mobileSignatureSaved || !this.owner.mobileSignToken || !this.callbacks.hasSignatureImage()) {
            return Promise.resolve(null);
        }
        if (this.owner.mobilePersistPromise != null) {
            return this.owner.mobilePersistPromise;
        }

        const data = {
            token: this.owner.mobileSignToken,
            signImageBase64: this.callbacks.getSignatureImageBase64(),
            signRequestId: this.owner.signRequestId
        };
        if (this.owner.csrf?.parameterName && this.owner.csrf?.token) {
            data[this.owner.csrf.parameterName] = this.owner.csrf.token;
        }

        // Cache the active business operation so concurrent polling cannot save the image twice.
        this.owner.mobilePersistPromise = (async () => {
            let response;
            try {
                const response = await fetch('/ws-secure/ui/profile/signatures/mobile', {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
                        Accept: 'application/json',
                        'X-Requested-With': 'XMLHttpRequest'
                    },
                    body: new URLSearchParams(Object.entries(data).map(([key, value]) => [key, value ?? '']))
                });
                if (!response.ok) {
                    const error = new Error(`HTTP ${response.status}`);
                    if (response.headers.get('content-type')?.includes('application/json')) {
                        error.responseJSON = await response.json();
                    }
                    throw error;
                }
                response = await response.json();
            } catch (error) {
                this.owner.mobilePersistPromise = null;
                const message = error.responseJSON?.message || "Erreur lors de l'enregistrement de la signature mobile.";
                this.showStatus(message, 'warning');
                NotificationCenter.showSnackbar(message, 'warning', {
                    delay: 4000
                });
                throw new Error(message);
            }
            try {
                const fallbackNumber = Array.isArray(response?.signImageIds) && response.signImageIds.length > 0
                    ? response.signImageIds.length - 1 : null;
                const savedSignImageNumber = Number.parseInt(response?.savedSignImageNumber ?? fallbackNumber, 10);
                if (!Number.isFinite(savedSignImageNumber)) {
                    throw new Error('Unable to resolve saved mobile signature index');
                }
                this.owner.mobileSignatureSaved = true;
                this.owner.mobilePersistedSignImageNumber = savedSignImageNumber;
                this.owner.signImageNumber = savedSignImageNumber;
                this.owner.signImages = Array.isArray(response?.signImages) ? response.signImages : this.owner.signImages;
                if (!this.owner.hasForcedSignatureParams) {
                    localStorage.setItem('signNumber', savedSignImageNumber);
                }
                document.dispatchEvent(new CustomEvent('userSignatureUpdated', {detail: response}));
                await this.callbacks.changeSignImage(savedSignImageNumber);
                this.stopPolling();
                this.showStatus('Signature mobile enregistree.', 'success');
                return response;
            } catch (error) {
                this.owner.mobilePersistPromise = null;
                throw error;
            }
        })();
        return this.owner.mobilePersistPromise;
    }

    async fetchPreview() {
        if (!this.owner.mobileSignToken || this.owner.mobilePreviewRequested) {
            return;
        }

        this.owner.mobilePreviewRequested = true;
        try {
            const response = await fetch("/public/mobile-sign/" + encodeURIComponent(this.owner.mobileSignToken) + "/preview", {
                method: 'GET',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: "application/json"
                },
                cache: 'no-store'
            });
            if (!response.ok) {
                const error = new Error(`HTTP ${response.status}`);
                if (response.headers.get('content-type')?.includes('application/json')) {
                    error.responseJSON = await response.json();
                }
                throw error;
            }
            const payload = await response.json();
            this.owner.mobilePreviewRequested = false;
            if (payload && payload.success && payload.signImageBase64) {
                this.applyPreview(payload.signImageBase64);
                return;
            }
            this.showStatus("La signature mobile a ete detectee mais son apercu est indisponible.", "warning");
        } catch (xhr) {
            this.owner.mobilePreviewRequested = false;
            let message = "Erreur lors de la recuperation de la signature mobile.";
            if (xhr.responseJSON && xhr.responseJSON.message) {
                message = xhr.responseJSON.message;
            }
            this.showStatus(message, "warning");
        }
    }

    async pollTokenStatus() {
        if (!this.owner.mobileSignToken) {
            return;
        }

        try {
            const response = await fetch("/public/mobile-sign/" + encodeURIComponent(this.owner.mobileSignToken) + "/status", {
                method: 'GET',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: "application/json"
                },
                cache: 'no-store'
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            const payload = await response.json();
            if (payload.used) {
                this.stopPolling();
                if (!this.owner.mobileSignatureSaved) {
                    this.showStatus("Ce lien a deja ete utilise. Generez-en un nouveau si besoin.", "warning");
                }
                return;
            }
            if (payload.finished) {
                this.owner.mobilePreviewFinished = true;
            }
            if (payload.previewAvailable && !this.owner.mobilePreviewRequested) {
                if (payload.previewTimestamp != null && payload.previewTimestamp !== this.owner.lastReceivedPreviewTimestamp) {
                    this.owner.lastReceivedPreviewTimestamp = payload.previewTimestamp;
                    this.fetchPreview();
                }
            }
            if (payload.finished && this.owner.mobilePreviewApplied) {
                this.persistPreviewIfNeeded();
            }
            if (!payload.valid) {
                this.stopPolling();
                this.showStatus(payload.message || "Ce lien n'est plus valide. Veuillez en generer un nouveau.", "warning");
            }
        } catch (error) {
            this.stopPolling();
            this.showStatus("Erreur lors de la verification du lien mobile.", "warning");
        }
    }

    destroyLocalSignaturePad() {
        this.localAbortController?.abort();
        if (this.owner.localSignaturePad && typeof this.owner.localSignaturePad.destroy === 'function') {
            this.owner.localSignaturePad.destroy();
        }
        this.owner.localSignaturePad = null;
    }

    initLocalSignaturePad() {
        const canvas = document.getElementById("es-id-canvas-mobile");
        if (!canvas) return;

        const ratio = Math.max(window.devicePixelRatio || 1, 1);
        canvas.width = canvas.offsetWidth * ratio;
        canvas.height = canvas.offsetHeight * ratio;
        canvas.getContext("2d").scale(ratio, ratio);

        this.destroyLocalSignaturePad();

        this.localAbortController = new AbortController();
        this.owner.localSignaturePad = new SignaturePad(canvas);

        const eraseButton = document.getElementById("es-id-erase-mobile");
        const validateButton = document.getElementById("es-id-validate-mobile");

        if (eraseButton) {
            eraseButton.addEventListener("click", () => {
                this.owner.localSignaturePad.clear();
            }, {signal: this.localAbortController.signal});
        }

        if (validateButton) {
            validateButton.addEventListener("click", () => {
                if (this.owner.localSignaturePad.isEmpty()) {
                    alert("Veuillez dessiner votre signature.");
                    return;
                }
                const signImageBase64 = this.owner.localSignaturePad.toDataURL("image/png");
                this.applyPreview(signImageBase64);
                this.getModal()?.hide();
            }, {signal: this.localAbortController.signal});
        }
    }

    async start() {
        if (activeMobileSignatureFlow != null && activeMobileSignatureFlow !== this) {
            activeMobileSignatureFlow.reset({clearToken: true});
        }
        activeMobileSignatureFlow = this;
        this.reset({clearToken: true});

        if (this.callbacks.isTouchDevice()) {
            [document.getElementById('es-id-sign-request-mobile-sign-modal-local')].filter(Boolean).forEach(element => {
                element.classList.remove('d-none');
            });
            [document.getElementById('es-id-sign-request-mobile-sign-modal-qr')].filter(Boolean).forEach(element => {
                element.classList.add('d-none');
            });
            this.getModal()?.show();
            return;
        }

        let url = (this.owner.isOtp ? "/otp" : "/user") + "/signrequests/" + this.owner.signRequestId + "/generate-mobile-token";
        try {
            const response = await fetch(url, {
                method: 'POST',
                headers: {
                    [document.querySelector('meta[name="_csrf_header"]').content]: document.querySelector('meta[name="_csrf"]').content,
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: "application/json"
                }
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            const payload = await response.json();
            if (!(payload && payload.qrcodeUrl && payload.token)) {
                this.showStatus("Erreur lors de la generation du lien mobile. Veuillez reessayer.", "danger");
                return;
            }
            this.owner.mobileSignToken = payload.token;
            [document.getElementById('es-id-sign-request-qrcode-image')].filter(Boolean).forEach(element => {
                element.setAttribute('src', payload.qrcodeUrl);
            });
            [document.getElementById('es-id-sign-request-mobile-sign-url')].filter(Boolean).forEach(element => {
                element.setAttribute('href', payload.url);
                element.textContent = payload.url;
            });
            this.resetStatus();
            this.getModal()?.show();
            this.startPolling();
            this.pollTokenStatus();
        } catch (error) {
            this.showStatus("Erreur lors de la generation du lien mobile. Veuillez reessayer.", "danger");
            this.getModal()?.show();
        }
    }
}
