document.addEventListener('DOMContentLoaded', function() {
    var page = document.getElementById('es-id-mobile-sign-page');
    var canvas = document.getElementById('es-id-canvas');
    if (!page || !canvas) {
        return;
    }

    var token = page.dataset.token || '';
    var expiresAtEpochMillis = Number(page.dataset.expiresAtEpochMillis) || 0;
    var signPadTip = document.getElementById('es-id-sign-pad-tip');
    var signPadContainer = document.getElementById('es-id-sign-pad');
    var validateButton = document.getElementById('es-id-validate');
    var eraseButton = document.getElementById('es-id-erase');
    var finishButton = document.getElementById('es-id-finish');
    var signatureUploadContainer = document.getElementById('es-id-signature-upload-container');
    var signatureCameraInput = document.getElementById('es-id-signature-camera-input');
    var signatureImageInput = document.getElementById('es-id-signature-image-input');
    var signatureImagePreviewContainer = document.getElementById('es-id-signature-image-preview-container');
    var signatureImagePreview = document.getElementById('es-id-signature-image-preview');
    var countdownElement = document.getElementById('es-id-countdown');
    var messageContainer = document.getElementById('es-id-message-container');
    var signaturePad = new SignaturePad(canvas, {
        minWidth: 1,
        maxWidth: 4
    });
    var cachedWidth = null;
    var cachedData = [];
    var tokenConsumed = false;
    var uploadedSignatureDataUrl = null;
    var mode = 'draw';
    var busy = false;
    var flowFinished = false;
    var hasSent = false;
    var currentVersionSent = false;
    var drawPanel = document.getElementById('es-id-draw-panel');
    var drawModeButton = document.getElementById('es-id-draw-mode');
    var photoModeButton = document.getElementById('es-id-photo-mode');
    var takePhotoButton = document.getElementById('es-id-take-photo');
    var choosePhotoButton = document.getElementById('es-id-choose-photo');
    var sendLabel = document.getElementById('es-id-send-label');

    function hasSignature() {
        return mode === 'photo' ? !!uploadedSignatureDataUrl : !signaturePad.isEmpty();
    }

    function updateControls() {
        var disabled = busy || tokenConsumed || flowFinished;
        validateButton.disabled = disabled || !hasSignature();
        eraseButton.disabled = disabled || !hasSignature();
        finishButton.disabled = disabled;
        finishButton.classList.toggle('d-none', !currentVersionSent || flowFinished);
        [signatureCameraInput, signatureImageInput, drawModeButton, photoModeButton, takePhotoButton, choosePhotoButton].forEach(function(control) {
            control.disabled = disabled;
        });
        if (disabled || mode !== 'draw') {
            signaturePad.off();
        } else {
            signaturePad.on();
        }
        // sendLabel.textContent = hasSent ? 'Renvoyer à l’ordinateur' : 'Envoyer à l’ordinateur';
    }

    function markChanged() {
        currentVersionSent = false;
        messageContainer.classList.add('d-none');
        updateControls();
    }

    function selectMode(nextMode) {
        mode = nextMode;
        drawPanel.classList.toggle('d-none', mode !== 'draw');
        signatureUploadContainer.classList.toggle('d-none', mode !== 'photo');
        [drawModeButton, photoModeButton].forEach(function(button) {
            var selected = button === (mode === 'draw' ? drawModeButton : photoModeButton);
            button.classList.toggle('btn-primary', selected);
            button.classList.toggle('btn-outline-primary', !selected);
            button.setAttribute('aria-pressed', String(selected));
        });
        document.getElementById('es-id-erase-label').textContent = mode === 'draw' ? 'Effacer le dessin' : 'Retirer la photo';
        resizeCanvas();
        markChanged();
    }

    function showPlaceholder() {
        if (signaturePad.isEmpty()) {
            signPadTip.style.display = 'flex';
        }
    }

    function hidePlaceholder() {
        signPadTip.style.display = 'none';
    }

    function showMessage(message, type) {
        var alertClass = type === 'success' ? 'alert-success' : (type === 'error' ? 'alert-danger' : 'alert-info');
        messageContainer.className = 'alert mt-3 mb-0 ' + alertClass;
        messageContainer.textContent = message;
        messageContainer.classList.remove('d-none');
    }

    function setButtonsDisabled(disabled) {
        busy = disabled;
        updateControls();
    }

    function showFinishButton() {
        currentVersionSent = true;
        updateControls();
    }

    function finishSignatureFlow() {
        flowFinished = true;
        updateControls();
        document.getElementById('es-id-signature-mode-controls').classList.add('d-none');
        document.getElementById('es-id-signature-actions').classList.add('d-none');
        drawPanel.classList.add('d-none');
        signPadContainer.classList.add('d-none');
        signatureUploadContainer.classList.add('d-none');
        validateButton.classList.add('d-none');
        eraseButton.classList.add('d-none');
        finishButton.classList.add('d-none');
        eraseButton.disabled = true;
        finishButton.disabled = true;
        showMessage('Signature transmise. Vous pouvez fermer l’onglet.', 'success');
    }

    function resizeCanvas() {
        if (canvas.offsetWidth === 0 || canvas.offsetWidth === cachedWidth) {
            return;
        }

        cachedData = signaturePad.toData();
        cachedWidth = canvas.offsetWidth;
        var ratio = Math.max(window.devicePixelRatio || 1, 1);
        canvas.width = canvas.offsetWidth * ratio;
        canvas.height = canvas.offsetHeight * ratio;
        canvas.getContext('2d').scale(ratio, ratio);
        signaturePad.clear();

        if (Array.isArray(cachedData) && cachedData.length > 0) {
            signaturePad.fromData(cachedData);
            hidePlaceholder();
        } else {
            showPlaceholder();
        }
    }

    function tryCloseWindow() {
        window.close();
        window.setTimeout(function() {
            if (!window.closed) {
                showMessage('Signature enregistrée. Vous pouvez fermer cette fenêtre et revenir à votre espace utilisateur.', 'success');
            }
        }, 800);
    }

    function updateCountdownDisplay() {
        if (!countdownElement || !expiresAtEpochMillis) {
            return;
        }

        var remainingMs = Math.max(expiresAtEpochMillis - Date.now(), 0);
        var remainingSeconds = Math.floor(remainingMs / 1000);
        var minutes = Math.floor(remainingSeconds / 60);
        var seconds = remainingSeconds % 60;
        countdownElement.textContent = String(minutes).padStart(2, '0') + ':' + String(seconds).padStart(2, '0');

        if (remainingMs === 0 && !tokenConsumed) {
            window.location.reload();
        }
    }

    async function refreshStatus() {
        try {
            const response = await fetch('/public/mobile-sign/' + encodeURIComponent(token) + '/status', {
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
            if (payload.expiresAtEpochMillis) {
                expiresAtEpochMillis = payload.expiresAtEpochMillis;
                updateCountdownDisplay();
            }
            if (payload.used) {
                tokenConsumed = true;
                setButtonsDisabled(true);
                showMessage('Signature déjà enregistrée.', 'success');
                tryCloseWindow();
                return;
            }
            if (!payload.valid) {
                window.location.reload();
            }
        } catch (error) {
            console.debug('Request failed', error);
        }
    }

    function ensureSignatureDrawn() {
        if (!hasSignature()) {
            showMessage('Veuillez dessiner votre signature ou sélectionner une photo avant de continuer.', 'error');
            return false;
        }
        return true;
    }

    function getSignatureDataUrl() {
        return mode === 'photo' ? uploadedSignatureDataUrl : signaturePad.toDataURL('image/png');
    }

    function getSignatureSource() {
        return mode;
    }

    function clearUploadedSignature() {
        uploadedSignatureDataUrl = null;
        signatureCameraInput.value = '';
        signatureImageInput.value = '';
        signatureImagePreview.removeAttribute('src');
        signatureImagePreviewContainer.classList.add('d-none');
    }

    function loadSignatureImage(file) {
        if (!file || !file.type || file.type.indexOf('image/') !== 0) {
            showMessage('Veuillez sélectionner un fichier image.', 'error');
            return;
        }

        markChanged();
        setButtonsDisabled(true);
        showMessage('Préparation de la photo…', 'info');
        function imageError() {
            setButtonsDisabled(false);
            showMessage('Cette image ne peut pas être lue. Veuillez en choisir une autre.', 'error');
        }
        var reader = new FileReader();
        reader.onload = function(event) {
            var image = new Image();
            image.onload = function() {
                try {
                    var maxDimension = 2048;
                    var scale = Math.min(maxDimension / Math.max(image.naturalWidth, image.naturalHeight), 1);
                    var drawWidth = Math.round(image.naturalWidth * scale);
                    var drawHeight = Math.round(image.naturalHeight * scale);
                    var imageCanvas = document.createElement('canvas');
                    var context = imageCanvas.getContext('2d');

                    imageCanvas.width = drawWidth;
                    imageCanvas.height = drawHeight;
                    context.fillStyle = '#ffffff';
                    context.fillRect(0, 0, drawWidth, drawHeight);
                    context.drawImage(image, 0, 0, drawWidth, drawHeight);

                    uploadedSignatureDataUrl = imageCanvas.toDataURL('image/jpeg', 0.9);
                    signatureImagePreview.src = uploadedSignatureDataUrl;
                    signatureImagePreviewContainer.classList.remove('d-none');
                    messageContainer.classList.add('d-none');
                    setButtonsDisabled(false);
                } catch (error) {
                    imageError();
                }
            };
            image.onerror = imageError;
            image.src = event.target.result;
        };
        reader.onerror = imageError;
        reader.readAsDataURL(file);
    }

    async function submitSignature(url, pendingMessage, successType, onSuccess) {
        if (busy || tokenConsumed || flowFinished) {
            return;
        }
        if (!ensureSignatureDrawn()) {
            return;
        }

        setButtonsDisabled(true);
        showMessage(pendingMessage, 'info');

        try {
            const response = await fetch(url, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: "application/json",
                    'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                },
                body: new URLSearchParams({
                    signImageBase64: getSignatureDataUrl(),
                    signatureSource: getSignatureSource()
                })
            });
            if (!response.ok) {
                const error = new Error(`HTTP ${response.status}`);
                if (response.headers.get('content-type')?.includes('application/json')) {
                    error.responseJSON = await response.json();
                }
                throw error;
            }
            const payload = await response.json();
            if (payload.success) {
                if (typeof onSuccess === 'function') {
                    onSuccess(payload);
                }
                showMessage(mode === 'photo' ? 'Photo envoyée. Recadrez-la sur l’ordinateur et enregistrez vos paramètres.' : 'Signature envoyée. Vérifiez-la et enregistrez vos paramètres.', successType);
                return;
            }
            setButtonsDisabled(false);
            showMessage(payload.message || 'Erreur lors de l\'enregistrement.', 'error');
        } catch (xhr) {
            setButtonsDisabled(false);
            var errorMsg = 'Erreur lors de l\'enregistrement.';
            if (xhr.responseJSON && xhr.responseJSON.message) {
                errorMsg = xhr.responseJSON.message;
            }
            showMessage(errorMsg, 'error');
        }
    }

    signaturePad.addEventListener('beginStroke', function() {
        currentVersionSent = false;
        finishButton.classList.add('d-none');
        messageContainer.classList.add('d-none');
        hidePlaceholder();
    });
    signaturePad.addEventListener('endStroke', function() {
        cachedData = signaturePad.toData();
        if (signaturePad.isEmpty()) {
            showPlaceholder();
        }
        updateControls();
    });
    canvas.addEventListener('pointerleave', function() {
        cachedData = signaturePad.toData();
    });
    canvas.addEventListener('pointercancel', function() {
        cachedData = signaturePad.toData();
    });

    eraseButton.addEventListener('click', function() {
        if (mode === 'photo') {
            clearUploadedSignature();
        } else {
            signaturePad.clear();
            cachedData = [];
            showPlaceholder();
        }
        markChanged();
    });

    drawModeButton.addEventListener('click', function() { selectMode('draw'); });
    photoModeButton.addEventListener('click', function() { selectMode('photo'); });
    takePhotoButton.addEventListener('click', function() { signatureCameraInput.click(); });
    choosePhotoButton.addEventListener('click', function() { signatureImageInput.click(); });

    signatureCameraInput.addEventListener('change', function() {
        signatureImageInput.value = '';
        if (signatureCameraInput.files && signatureCameraInput.files.length > 0) {
            loadSignatureImage(signatureCameraInput.files[0]);
        }
    });

    signatureImageInput.addEventListener('change', function() {
        signatureCameraInput.value = '';
        if (signatureImageInput.files && signatureImageInput.files.length > 0) {
            loadSignatureImage(signatureImageInput.files[0]);
        }
    });

    validateButton.addEventListener('click', function() {
        submitSignature(
            '/public/mobile-sign/' + encodeURIComponent(token) + '/preview',
            'Transmission vers votre ordinateur en cours...',
            'success',
            function() {
                hasSent = true;
                setButtonsDisabled(false);
                showFinishButton();
            }
        );
    });

    finishButton.addEventListener('click', async function() {
        if (busy || tokenConsumed || flowFinished || !currentVersionSent) {
            return;
        }
        setButtonsDisabled(true);
        showMessage('Confirmation en cours...', 'info');
        try {
            const response = await fetch('/public/mobile-sign/' + encodeURIComponent(token) + '/finish', {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: "application/json"
                }
            });
            if (!response.ok) {
                const error = new Error(`HTTP ${response.status}`);
                if (response.headers.get('content-type')?.includes('application/json')) {
                    error.responseJSON = await response.json();
                }
                throw error;
            }
            const payload = await response.json();
            if (payload.success) {
                finishSignatureFlow();
                return;
            }
            setButtonsDisabled(false);
            showMessage(payload.message || 'Erreur lors de la confirmation.', 'error');
        } catch (xhr) {
            setButtonsDisabled(false);
            var errorMsg = 'Erreur lors de la confirmation.';
            if (xhr.responseJSON && xhr.responseJSON.message) {
                errorMsg = xhr.responseJSON.message;
            }
            showMessage(errorMsg, 'error');
        }
    });

    window.addEventListener('resize', resizeCanvas);
    resizeCanvas();
    updateControls();
    updateCountdownDisplay();
    window.setInterval(updateCountdownDisplay, 1000);
    window.setInterval(refreshStatus, 30000);
    refreshStatus();
});
