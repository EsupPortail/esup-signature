export function initDssClientSettings() {
    const modal = document.getElementById('es-id-dss-client-pairing-modal');
    const pairingButton = document.getElementById('es-id-generate-dss-client-pairing-code');
    const pairingResult = document.getElementById('es-id-dss-client-pairing-result');
    const pairingUrlInput = document.getElementById('es-id-dss-client-pairing-url');
    const copyButton = document.getElementById('es-id-copy-dss-client-pairing-url');
    const linkPastedButton = document.getElementById('es-id-dss-client-pairing-link-pasted');
    const approvalCodeInput = document.getElementById('es-id-dss-client-approval-code');
    const approveButton = document.getElementById('es-id-approve-dss-client');
    const pendingDescription = document.getElementById('es-id-dss-client-pending-description');
    const pairingError = document.getElementById('es-id-dss-client-pairing-error');
    const connectionWait = document.getElementById('es-id-dss-client-connection-wait');
    const csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.content;
    const csrfToken = document.querySelector('meta[name="_csrf"]')?.content;

    let initialDeviceIds = new Set();
    let pendingDeviceId = null;
    let resumeDeviceId = null;
    let pollingTimer = null;
    let waitingForConnection = false;

    function message(key, fallback) {
        return globalThis.esupMessage?.(key, fallback) ?? fallback;
    }

    function csrfHeaders(extra = {}) {
        return csrfHeader && csrfToken ? {...extra, [csrfHeader]: csrfToken} : extra;
    }

    function showStep(step) {
        for (let index = 1; index <= 4; index++) {
            document.getElementById(`dss-client-pairing-step-${index}`)?.classList.toggle('d-none', index !== step);
        }
        const currentStep = Math.min(step, 3);
        const pairingComplete = step > 3;
        document.querySelectorAll('[data-pairing-step]').forEach(stepElement => {
            const elementStep = Number(stepElement.dataset.pairingStep);
            stepElement.classList.toggle('active', !pairingComplete && elementStep === currentStep);
            stepElement.classList.toggle('complete', pairingComplete || elementStep < currentStep);
            stepElement.classList.toggle('disabled', !pairingComplete && elementStep > currentStep);
            if (!pairingComplete && elementStep === currentStep) {
                stepElement.setAttribute('aria-current', 'step');
            } else {
                stepElement.removeAttribute('aria-current');
            }
        });
    }

    function showError(message) {
        pairingError.textContent = message;
        pairingError.classList.remove('d-none');
    }

    function clearError() {
        pairingError.textContent = '';
        pairingError.classList.add('d-none');
    }

    function describePendingDevice(device) {
        const name = device.displayName || 'Esup-DSS-Client';
        const host = device.hostname || message('dssClientSettings.unknownHost', 'hôte inconnu');
        const identifier = message('dssClientSettings.deviceIdentifier', 'identifiant');
        pendingDescription.textContent = `${name} — ${host} — ${identifier} ${device.deviceId.substring(0, 8)}`;
    }

    async function pollDevices() {
        try {
            const response = await fetch('/user/users/devices', {
                credentials: 'same-origin', headers: {Accept: 'application/json'}
            });
            if (!response.ok) {
                throw new Error(message('dssClientSettings.error.checkClient', 'Impossible de vérifier l’état du client'));
            }
            const devices = await response.json();
            let device = pendingDeviceId ? devices.find(item => item.deviceId === pendingDeviceId) : null;
            if (!device) {
                device = devices.find(item => item.status === 'PENDING' && !initialDeviceIds.has(item.deviceId));
            }
            if (!device && resumeDeviceId) {
                device = devices.find(item => item.deviceId === resumeDeviceId);
            }
            if (!device) {
                return;
            }
            pendingDeviceId = device.deviceId;
            describePendingDevice(device);
            if (device.connected) {
                stopPolling();
                showStep(4);
                document.dispatchEvent(new CustomEvent('es:settings-devices-changed'));
            } else if (device.status === 'PENDING') {
                showStep(3);
                approvalCodeInput.focus();
            } else if (waitingForConnection) {
                showStep(3);
                connectionWait.classList.remove('d-none');
            }
        } catch (error) {
            if (pendingDeviceId) {
                showError(error.message);
            }
        }
    }

    function startPolling() {
        if (pollingTimer === null) {
            pollingTimer = window.setInterval(pollDevices, 1000);
        }
        pollDevices();
    }

    function stopPolling() {
        if (pollingTimer !== null) {
            window.clearInterval(pollingTimer);
            pollingTimer = null;
        }
    }

    function resetWizard() {
        stopPolling();
        initialDeviceIds = new Set();
        pendingDeviceId = null;
        waitingForConnection = false;
        pairingResult.classList.add('d-none');
        pairingUrlInput.value = '';
        approvalCodeInput.value = '';
        approvalCodeInput.disabled = false;
        approveButton.disabled = false;
        connectionWait.classList.add('d-none');
        clearError();
        showStep(1);
    }

    pairingButton?.addEventListener('click', async () => {
        pairingButton.disabled = true;
        try {
            const devicesResponse = await fetch('/user/users/devices', {
                credentials: 'same-origin', headers: {Accept: 'application/json'}
            });
            if (!devicesResponse.ok) {
                throw new Error(message('dssClientSettings.error.checkClient', 'Impossible de vérifier l’état du client'));
            }
            const devices = await devicesResponse.json();
            initialDeviceIds = new Set(devices.map(device => device.deviceId));
            const response = await fetch('/user/users/devices/pairing-code', {
                method: 'POST', credentials: 'same-origin', headers: csrfHeaders()
            });
            if (!response.ok) {
                throw new Error(message('dssClientSettings.error.generateLink', 'Impossible de générer le lien d’association'));
            }
            const data = await response.json();
            pairingUrlInput.value = data.pairingUrl;
            pairingResult.classList.remove('d-none');
            startPolling();
        } catch (error) {
            showError(error.message);
        } finally {
            pairingButton.disabled = false;
        }
    });

    copyButton?.addEventListener('click', async () => {
        clearError();
        try {
            let copied = false;
            if (navigator.clipboard?.writeText) {
                try {
                    await navigator.clipboard.writeText(pairingUrlInput.value);
                    copied = true;
                } catch (error) {
                    // Le presse-papier peut être présent mais refusé (contexte HTTP ou permissions).
                }
            }
            if (!copied) {
                pairingUrlInput.focus();
                pairingUrlInput.select();
                pairingUrlInput.setSelectionRange(0, pairingUrlInput.value.length);
                copied = document.execCommand('copy');
            }
            if (!copied) {
                throw new Error(message('dssClientSettings.error.clipboard', 'La copie dans le presse-papier a échoué.'));
            }
            copyButton.textContent = message('dssClientSettings.copied', 'Copié');
        } catch (error) {
            showError(message('dssClientSettings.error.copyManually', 'Impossible de copier le lien. Sélectionnez-le et copiez-le manuellement.'));
        }
    });

    linkPastedButton?.addEventListener('click', () => {
        showStep(2);
        startPolling();
    });

    approvalCodeInput?.addEventListener('input', () => {
        approvalCodeInput.value = approvalCodeInput.value.replace(/\D/g, '').slice(0, 6);
        clearError();
    });

    approveButton?.addEventListener('click', async () => {
        clearError();
        const approvalCode = approvalCodeInput.value;
        if (!pendingDeviceId || !/^\d{6}$/.test(approvalCode)) {
            showError(message('dssClientSettings.error.codeRequired', 'Saisissez les 6 chiffres affichés par Esup-DSS-Client.'));
            return;
        }
        approveButton.disabled = true;
        try {
            const body = new URLSearchParams({approvalCode});
            const response = await fetch('/user/users/devices/' + encodeURIComponent(pendingDeviceId) + '/approve', {
                method: 'POST',
                credentials: 'same-origin',
                headers: csrfHeaders({'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8'}),
                body
            });
            if (!response.ok) {
                const error = await response.json().catch(() => ({}));
                throw new Error(error.error || message('dssClientSettings.error.authorize', 'Impossible d’autoriser ce client.'));
            }
            waitingForConnection = true;
            approvalCodeInput.disabled = true;
            connectionWait.classList.remove('d-none');
            startPolling();
        } catch (error) {
            approveButton.disabled = false;
            showError(error.message);
        }
    });

    modal?.addEventListener('show.bs.modal', event => {
        resumeDeviceId = event.relatedTarget?.dataset.deviceId || null;
    });

    modal?.addEventListener('shown.bs.modal', () => {
        resetWizard();
        if (resumeDeviceId) {
            pendingDeviceId = resumeDeviceId;
            showStep(2);
            startPolling();
        }
    });

    modal?.addEventListener('hidden.bs.modal', () => {
        stopPolling();
        resumeDeviceId = null;
    });

}
