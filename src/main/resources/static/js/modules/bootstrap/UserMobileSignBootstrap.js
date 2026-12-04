export function initUserMobileSign() {
    var checkInterval = null;
    var currentToken = null;
    var previewApplied = false;
    var previewRequested = false;
    var previewSignatureBase64 = null;
    var previewSignatureSource = 'draw';
    var applyingPreview = false;
    var lastReceivedPreviewTimestamp = null;

    const editor = document.getElementById('es-id-sign-tabs-content');
    const canvasElement = document.getElementById('es-id-canvas');
    const signPadLabelElement = document.getElementById('es-id-sign-pad-label');
    const drawHelp = signPadLabelElement.textContent;
    let linkGeneration = 0;

    function stopPolling() {
        if (checkInterval !== null) {
            window.clearInterval(checkInterval);
            checkInterval = null;
        }
    }

    function showMobileSignStatus(message, type) {
        const statusElement = document.getElementById('es-id-sign-request-mobile-sign-modal-status');
        statusElement.classList.remove('d-none', 'alert-success', 'alert-danger', 'alert-warning');
        statusElement.classList.add('alert-' + type);
        statusElement.textContent = message;
    }

    [document.getElementById('es-id-draw-on-mobile-btn'), document.getElementById('es-id-generate-signature-qrcode-btn')].filter(Boolean).forEach(element => {
        element.addEventListener('click', async function () {
            document.getElementById('es-id-generate-signature-qrcode-btn')?.classList.add('d-none');
            document.getElementById('es-id-draw-on-mobile-btn')?.classList.remove('invisible');
            const generation = ++linkGeneration;
            clearPreviewState({
                clearToken: true,
                force: true
            });
            resetMobileSignStatus();
            const isOtp = window.location.pathname.startsWith('/otp');
            let tokenUrl = '/user/users/mobile-sign/generate-token';
            if (isOtp) {
                tokenUrl = '/otp/users/mobile-sign/generate-token';
            }
            try {
                const response = await fetch(tokenUrl, {
                    method: 'POST',
                    headers: {
                        [document.querySelector('meta[name="_csrf_header"]').content]: document.querySelector('meta[name="_csrf"]').content,
                        'X-Requested-With': 'XMLHttpRequest',
                        Accept: 'application/json'
                    }
                });
                if (!response.ok) {
                    throw new Error(`HTTP ${ response.status }`);
                }
                const payload = await response.json();
                if (generation !== linkGeneration)
                    return;
                if (payload && payload.qrcodeUrl && payload.token) {
                    currentToken = payload.token;
                    [document.getElementById('es-id-sign-request-qrcode-image')].filter(Boolean).forEach(element => {
                        element.setAttribute('src', payload.qrcodeUrl);
                        element.classList.remove('d-none');
                    });
                    startSignaturePolling();
                    pollTokenStatus();
                } else {
                    showMobileSignStatus(editor.dataset.mobileLinkError, 'danger');
                }
            } catch (error) {
                if (generation !== linkGeneration)
                    return;
                showMobileSignStatus(editor.dataset.mobileLinkError, 'danger');
            }
        });
    });

    function lockLocalDrawing() {
        if (canvasElement) {
            canvasElement.style.pointerEvents = 'none';
            canvasElement.style.opacity = '0.6';
        }
        if (signPadLabelElement) {
            signPadLabelElement.textContent = editor.dataset.mobileLocked;
        }
    }

    function unlockLocalDrawing() {
        if (canvasElement) {
            canvasElement.style.pointerEvents = '';
            canvasElement.style.opacity = '';
        }
        if (signPadLabelElement) {
            signPadLabelElement.textContent = drawHelp;
        }
    }

    function startSignaturePolling() {
        stopPolling();
        checkInterval = window.setInterval(function() {
            pollTokenStatus();
        }, 2000);
    }

    function clearPreviewState(options) {
        var shouldClearToken = options && (options.clearToken === true || options.clearToken === undefined);
        var force = options && options.force === true;
        if (previewApplied && shouldClearToken && !force) {
            return;
        }
        stopPolling();
        previewApplied = false;
        previewRequested = false;
        previewSignatureBase64 = null;
        previewSignatureSource = 'draw';
        lastReceivedPreviewTimestamp = null;
        if (shouldClearToken) {
            currentToken = null;
        }
        [document.getElementById('es-id-mobile-sign-token')].filter(Boolean).forEach(element => {
            element.value = '';
        });
        unlockLocalDrawing();
    }

    function applySignaturePreview(signImageBase64, signatureSource) {
        if (!signImageBase64) {
            return;
        }

        if (signatureSource !== 'photo') {
            signatureSource = 'draw';
        }

        if (!window.userUi || typeof window.userUi.applyMobileSignaturePreview !== 'function') {
            showMobileSignStatus(editor.dataset.mobilePreviewError, 'warning');
            return;
        }

        previewApplied = true;
        previewRequested = false;
        previewSignatureBase64 = signImageBase64;
        previewSignatureSource = signatureSource;
        [document.getElementById('es-id-mobile-sign-token')].filter(Boolean).forEach(element => {
            element.value = currentToken || '';
        });
        // Resetting Croppie emits input/change before the new drawing is loaded.
        // Those events belong to this transfer, not to a local edit.
        applyingPreview = true;
        try {
            window.userUi.applyMobileSignaturePreview(signImageBase64, signatureSource);
        } finally {
            applyingPreview = false;
        }
        if (signatureSource === 'draw') {
            lockLocalDrawing();
        }
        let message = editor.dataset.mobileReceived;
        if (signatureSource === 'photo') {
            message = editor.dataset.mobilePhotoReceived;
        }
        showMobileSignStatus(message, 'success');
        startSignaturePolling();
    }

    function resetMobileSignStatus() {
        [document.getElementById('es-id-sign-request-mobile-sign-modal-status')].filter(Boolean).forEach(element => {
            element.classList.add('d-none');
            element.classList.remove('alert-success', 'alert-danger', 'alert-warning');
            element.replaceChildren();
        });
    }

    async function fetchSignaturePreview() {
        if (!currentToken || previewRequested) {
            return;
        }

        previewRequested = true;
        const generation = linkGeneration;
        try {
            const response = await fetch('/public/mobile-sign/' + encodeURIComponent(currentToken) + '/preview', {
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
            if (generation !== linkGeneration) return;
            previewRequested = false;
            if (payload && payload.success && payload.signImageBase64) {
                applySignaturePreview(payload.signImageBase64, payload.signatureSource);
                return;
            }
            showMobileSignStatus(editor.dataset.mobilePreviewError, 'warning');
        } catch (xhr) {
            if (generation !== linkGeneration) return;
            previewRequested = false;
            var message = editor.dataset.mobilePreviewError;
            if (xhr && xhr.responseJSON && xhr.responseJSON.message) {
                message = xhr.responseJSON.message;
            }
            showMobileSignStatus(message, 'warning');
        }
    }

    async function pollTokenStatus() {
        const generation = linkGeneration;
        if (!currentToken) {
            return;
        }

        try {
            const response = await fetch('/public/mobile-sign/' + encodeURIComponent(currentToken) + '/status', {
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
            if (generation !== linkGeneration) return;
            if (payload && payload.used) {
                stopPolling();
                showMobileSignStatus(editor.dataset.mobileUsed, 'warning');
                return;
            }
            if (payload && payload.previewAvailable && !previewRequested) {
                if (payload.previewTimestamp != null && payload.previewTimestamp !== lastReceivedPreviewTimestamp) {
                    lastReceivedPreviewTimestamp = payload.previewTimestamp;
                    fetchSignaturePreview();
                }
            }
            if (payload && payload.valid === false) {
                stopPolling();
                showMobileSignStatus(payload.message || editor.dataset.mobileExpired, 'warning');
            }
        } catch (error) {
            if (generation !== linkGeneration) return;
            stopPolling();
            showMobileSignStatus(editor.dataset.mobileStatusError, 'warning');
        }
    }

    [document.getElementById('es-id-sign-image-base64')].filter(Boolean).forEach(element => {
        element.addEventListener('input', function () {
            if (applyingPreview || !previewApplied || !previewSignatureBase64 || previewSignatureSource === 'photo') {
                return;
            }
            const currentSignatureValue = this.value || '';
            if (currentSignatureValue !== previewSignatureBase64) {
                clearPreviewState();
            }
        });
        element.addEventListener('change', function () {
            if (applyingPreview || !previewApplied || !previewSignatureBase64 || previewSignatureSource === 'photo') {
                return;
            }
            const currentSignatureValue = this.value || '';
            if (currentSignatureValue !== previewSignatureBase64) {
                clearPreviewState();
            }
        });
    });

    [document.getElementById('es-id-erase')].filter(Boolean).forEach(element => {
        element.addEventListener('click', function () {
            clearPreviewState();
        });
    });

    document.addEventListener('es:user-settings-saved', () => {
        linkGeneration++;
        clearPreviewState({clearToken: true, force: true});
        resetMobileSignStatus();
        [document.getElementById('es-id-sign-request-qrcode-image')].filter(Boolean).forEach(element => {
            element.classList.add('d-none');
            element.removeAttribute('src');
        });
    });
}
