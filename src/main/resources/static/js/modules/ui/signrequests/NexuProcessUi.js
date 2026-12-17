import {htmx} from "../../utils/Htmx.js?version=@resource.version@";
import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";
import {Nexu} from "./Nexu.js?version=@resource.version@";

export class NexuProcessUi {

    constructor(rootElement) {
        this.rootElement = rootElement;
        this.root = rootElement;
        this.nexu = null;
        this.dssClientSignatureStarted = false;
        this.returnTimer = null;
        this.finalizing = false;
    }

    static collectRootElements(container = document) {
        let containerElement = container;
        if (!(container instanceof Node)) containerElement = container?.[0] ?? container;
        if (containerElement == null) {
            return [];
        }
        const roots = [];
        if (containerElement.matches?.('.js-nexu-process')) {
            roots.push(containerElement);
        }
        const nestedRoots = containerElement.querySelectorAll?.('.js-nexu-process') ?? [];
        roots.push(...nestedRoots);
        return roots;
    }

    static initWithin(container = document) {
        this.collectRootElements(container).forEach(rootElement => {
            if (rootElement.dataset.nexuInitialized === 'true') {
                return;
            }
            new NexuProcessUi(rootElement).init();
        });
    }

    parseBoolean(value, fallback = false) {
        if (value == null || value === '') {
            return fallback;
        }
        if (typeof value === 'boolean') {
            return value;
        }
        return `${value}`.toLowerCase() === 'true';
    }

    parseNullableLong(value) {
        if (value == null || value === '') {
            return null;
        }
        const parsedValue = Number.parseInt(value, 10);
        return Number.isNaN(parsedValue) ? null : parsedValue;
    }

    getIds() {
        return Array.from(this.root.querySelectorAll('.nexu-id'))
            .map(input => Number.parseInt(input.value, 10))
            .filter(id => !Number.isNaN(id));
    }

    getConfig() {
        const {dataset} = this.rootElement;
        return {
            addExtra: this.parseBoolean(dataset.nexuAddExtra, false),
            ids: this.getIds(),
            urlProfil: dataset.nexuUrlProfil || 'user',
            massSignReportId: this.parseNullableLong(dataset.nexuMassSignReportId),
            rootUrl: dataset.nexuRootUrl || window.location.origin,
            fullScreen: this.parseBoolean(dataset.nexuFullscreen, false),
            dssClientMode: this.parseBoolean(dataset.dssClientMode, false),
            legacyNexuEnabled: this.parseBoolean(dataset.legacyNexuEnabled, true)
        };
    }

    updateStepper(state) {
        const stepper = this.root.querySelector('#es-dss-client-stepper');
        if (!stepper) return;
        stepper.classList.toggle('d-none', !this.getConfig().dssClientMode);
        let currentStep = 1;
        if (state === 'active' || state === 'error') currentStep = 2;
        if (state === 'success') currentStep = 3;
        for (let index = 1; index <= 3; index++) {
            const step = this.root.querySelector(`#es-dss-client-step-${index}`);
            if (!step) continue;
            const completed = state === 'success' || (state === 'active' && index < currentStep);
            step.classList.toggle('complete', completed);
            step.classList.toggle('active', index === currentStep && state !== 'error' && !completed);
            step.classList.toggle('disabled', index > currentStep || state === 'error');
            step.removeAttribute('aria-current');
            if (index === currentStep) step.setAttribute('aria-current', 'step');
        }
    }

    updateCountdownPresentation(clear = false) {
        const slot = this.rootElement.closest?.('.modal')?.querySelector?.('#es-dss-client-countdown-slot')
            ?? globalThis.document?.getElementById?.('es-dss-client-countdown-slot');
        if (!slot) return;
        if (clear) {
            slot.replaceChildren();
            return;
        }
        const countdown = this.root.querySelector('#es-dss-client-countdown');
        if (countdown) slot.replaceChildren(countdown);
    }

    setProcessState(state) {
        this.updateStepper(state);
        const manageButton = this.root.querySelector('#es-dss-client-manage-button');
        if (manageButton) manageButton.disabled = state !== 'choose-client' || manageButton.dataset.available !== 'true';
        if (state !== 'active') this.updateCountdownPresentation(true);
        const dialog = this.rootElement.closest('.modal-dialog');
        if (dialog && this.getConfig().dssClientMode) {
            dialog.classList.toggle('es-dss-client-dialog-local', state === 'active');
        }
        this.root.querySelector('#es-nexu-process-surface')?.classList.toggle('align-content-start', state === 'choose-client');
        this.root.querySelector('#es-dss-client-documents')?.classList.toggle(
            'd-none', !this.getConfig().dssClientMode || state !== 'active');
        this.root.querySelector('#es-dss-client-modes')?.classList.toggle('d-none', state !== 'choose-client');
        this.root.querySelector('#es-nexu-process-surface')?.classList.toggle(
            'd-none', this.getConfig().dssClientMode && state === 'active');
        this.root.querySelectorAll('[data-nexu-view]').forEach(element => {
            element.style.display = 'none';
        });
        this.root.querySelectorAll(`[data-nexu-view~="${ state }"]`).forEach(element => {
            element.style.display = '';
        });
        this.root.querySelectorAll('[data-nexu-action-state]').forEach(element => {
            element.classList.add('d-none');
        });
        this.root.querySelectorAll(`[data-nexu-action-state~="${ state }"]`).forEach(element => {
            element.classList.remove('d-none');
        });
    }

    startNexu() {
        const {addExtra, ids, urlProfil, massSignReportId, rootUrl, dssClientMode, legacyNexuEnabled} = this.getConfig();
        this.rootElement.classList.toggle('mw-100', dssClientMode);
        if (!dssClientMode) {
            this.root.querySelectorAll('#es-dss-client-documents').forEach(element => {
                element.classList.add('d-none');
            });
        }
        const dialog = this.rootElement.closest('.modal-dialog');
        if (dialog && this.rootElement.closest('.modal')?.id !== 'es-id-nexu-process-modal') {
            dialog.classList.toggle('modal-fullscreen-lg-down', dssClientMode);
            dialog.classList.toggle('es-dss-client-dialog', dssClientMode);
        }
        if (dssClientMode) {
            this.root.querySelectorAll('#es-id-current-doc-num').forEach(element => {
                element.innerHTML = '1';
            });
            return;
        }
        if (!legacyNexuEnabled) {
            this.root.querySelectorAll('#es-id-dss-client-config-action').forEach(element => {
                element.classList.remove('d-none');
            });
            this.setProcessState('dss-unavailable');
            return;
        }
        this.setProcessState('active');
        // reset client-side Nexu flags so that after a user cancel the flow can be retried
        try {
            if (typeof Nexu !== 'undefined') {
                Nexu._userCanceled = false;
                Nexu._cancelCooldownUntil = 0;
                Nexu._retrieving = false;
                Nexu._reportedErrorKeys = Nexu._reportedErrorKeys || new Set();
                console.debug('Nexu flags reset before starting new Nexu instance');
            }
        } catch (e) {
            console.warn('Unable to reset Nexu flags', e);
        }
        this.nexu = new Nexu(addExtra, ids, 'nexuSign', urlProfil, massSignReportId, rootUrl, this.rootElement);
    }

    async refreshDssClientStatus() {
        const {rootUrl} = this.getConfig();
        try {
            const response = await fetch(rootUrl + '/nexu-sign/dss-client-status', {
                credentials: 'same-origin',
                headers: {Accept: 'application/json'}
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
            const status = await response.json();
            this.applyDssClientStatus(status);
            return status;
        } catch (error) {
            console.warn(error);
            return null;
        }
    }

    applyDssClientStatus(status) {
        if (this.rootElement.dataset.nexuTransport === 'legacy' || status?.hasConnectedDssClient !== true) {
            this.rootElement.dataset.dssClientMode = 'false';
            this.root.querySelectorAll('#es-id-dss-client-panel').forEach(element => {
                element.style.display = 'none';
            });
            return;
        }
        this.rootElement.dataset.dssClientMode = 'true';
        this.root.querySelectorAll('#es-id-alert-nexu').forEach(element => {
            element.style.display = 'none';
        });

        const connectedDevices = (status.devices || []).filter(device => device.connected === true);
        const list = this.root.querySelector('#es-id-dss-client-connected-list');
        const notConnected = this.root.querySelector('#es-id-dss-client-not-connected');
        const signButton = this.root.querySelector('#es-id-dss-client-sign-button');
        list?.replaceChildren();

        if (connectedDevices.length === 0) {
            if (list) list.style.display = 'none';
            if (notConnected) notConnected.style.display = '';
            if (signButton) signButton.disabled = true;
            this.root.querySelectorAll('#es-id-dss-client-panel-title').forEach(element => {
                element.textContent = this.rootElement.dataset.clientUnavailableTitle;
            });
            this.root.querySelectorAll('#es-id-dss-client-panel-description').forEach(element => {
                element.classList.remove('d-none');
                element.textContent = this.rootElement.dataset.clientUnavailableDescription;
            });
            this.setProcessState('dss-unavailable');
            return;
        }

        connectedDevices.forEach((device, index) => {
            // Loaded with the Nexu process fragment, not a separate fetch.
            const fragment = cloneTemplate('es-id-dss-client-device-template');
            const radio = fragment.querySelector('input');
            radio.value = device.deviceId;
            radio.checked = index === 0;
            fragment.querySelector('strong').textContent = device.displayName || this.rootElement.dataset.clientDefaultName;
            const host = fragment.querySelector('[data-device-host]');
            if (device.hostname) host.textContent = ' - ' + device.hostname;
            else host.remove();
            radio.addEventListener('change', () => {
                if (radio.checked) this.loadDssClientModes(device.deviceId);
            });
            list?.append(fragment);
        });
        if (notConnected) notConnected.style.display = 'none';
        if (signButton) signButton.disabled = true;

        if (list) list.style.display = 'none';
        if (list && connectedDevices.length > 1) list.style.display = '';
        this.root.querySelector('#es-id-dss-client-panel-title').textContent = this.rootElement.dataset.localModeTitle;
        this.root.querySelector('#es-id-dss-client-panel-description').classList.add('d-none');
        this.setProcessState('choose-client');
        this.loadDssClientModes(connectedDevices[0].deviceId);
    }

    loadDssClientModes(deviceId) {
        const {rootUrl} = this.getConfig();
        const target = this.root.querySelector('#es-dss-client-modes');
        if (!target) return;
        target.replaceChildren();
        this.updateDssClientContinue();
        target.dataset.deviceId = deviceId;
        const url = Nexu.serverUrl(rootUrl, '/nexu-sign/dss-client-modes') + '?' + new URLSearchParams({deviceId});
        htmx.ajax('GET', url, {source: target, target, swap: 'outerHTML'});
    }

    getDssClientModeStorageKey() {
        const userId = document.body.dataset.esupUserId;
        const deviceId = this.root.querySelector('#es-dss-client-modes')?.dataset.deviceId;
        if (!userId || !deviceId) return null;
        return `esup-signature.local-mode.${userId}.${deviceId}`;
    }

    rememberDssClientMode(mode) {
        const key = this.getDssClientModeStorageKey();
        if (!key || !mode.checked || mode.disabled) return;
        try {
            window.localStorage.setItem(key, mode.value);
        } catch { /* The preference is optional when browser storage is unavailable. */ }
    }

    restoreDssClientMode() {
        const key = this.getDssClientModeStorageKey();
        if (!key || this.root.querySelector('.dss-client-mode:checked')) return;
        try {
            const modeId = window.localStorage.getItem(key);
            const mode = Array.from(this.root.querySelectorAll('.dss-client-mode'))
                .find(input => input.value === modeId && !input.disabled);
            if (mode) mode.checked = true;
        } catch { /* Signing remains available without remembering a preference. */ }
    }

    updateDssClientContinue() {
        const button = this.root.querySelector('#es-id-dss-client-sign-button');
        const selectedMode = this.root.querySelector('.dss-client-mode:checked');
        if (button) button.disabled = !selectedMode || selectedMode.disabled;
    }

    bindPkcs12Departure(form) {
        const cancelButton = form.querySelector('#es-dss-client-add-cancel');
        cancelButton.disabled = false;
        cancelButton.classList.remove('d-none');
        const {rootUrl} = this.getConfig();
        const payload = new URLSearchParams(new FormData(form));
        const cancel = () => {
            const url = Nexu.serverUrl(rootUrl, '/nexu-sign/dss-client-pkcs12-cancel');
            if (!navigator.sendBeacon?.(url, payload)) {
                fetch(url, {method: 'POST', body: payload, credentials: 'same-origin', keepalive: true}).catch(() => {});
            }
        };
        const modal = this.rootElement.closest('.modal');
        const events = ['pagehide', 'popstate', 'beforeunload'];
        events.forEach(name => window.addEventListener(name, cancel));
        modal?.addEventListener('hide.bs.modal', cancel);
        form.addEventListener('htmx:finally:request', () => {
            cancelButton.disabled = true;
            cancelButton.classList.add('d-none');
            events.forEach(name => window.removeEventListener(name, cancel));
            modal?.removeEventListener('hide.bs.modal', cancel);
        }, {once: true});
    }

    bindDssClientCancellation(deviceId, preparationId, rootUrl) {
        const attempt = {cancelled: false, completed: false};
        const cancel = event => {
            if (this.finalizing) {
                if (event?.type === 'hide.bs.modal' || event?.type === 'beforeunload') {
                    event.preventDefault();
                    if (event.type === 'beforeunload') event.returnValue = '';
                }
                return;
            }
            if (attempt.cancelled || attempt.completed) return;
            attempt.cancelled = true;
            const payload = new URLSearchParams({deviceId, preparationId});
            const csrfToken = document.querySelector('meta[name="_csrf"]')?.content;
            if (csrfToken) payload.append(this.rootElement.dataset.csrfParameter || '_csrf', csrfToken);
            const url = Nexu.serverUrl(rootUrl, '/nexu-sign/dss-client-cancel');
            if (!navigator.sendBeacon?.(url, payload)) {
                fetch(url, {method: 'POST', body: payload, credentials: 'same-origin', keepalive: true}).catch(() => {});
            }
            document.getElementById('es-dss-client-documents')?.querySelectorAll('[hx-get]').forEach(element => {
                htmx.trigger(element, 'htmx:abort');
                element.remove();
            });
        };
        const modal = this.rootElement.closest('.modal');
        const cancelOnLink = event => {
            if (event.target.closest('a[href]')) {
                if (this.finalizing) event.preventDefault();
                else cancel();
            }
        };
        modal?.addEventListener('hide.bs.modal', cancel);
        this.rootElement.addEventListener('click', cancelOnLink);
        const departureEvents = ['pagehide', 'popstate', 'beforeunload'];
        departureEvents.forEach(name => window.addEventListener(name, cancel));
        attempt.cleanup = () => {
            this.setFinalizationGuard(false);
            modal?.removeEventListener('hide.bs.modal', cancel);
            this.rootElement.removeEventListener('click', cancelOnLink);
            departureEvents.forEach(name => window.removeEventListener(name, cancel));
        };
        return attempt;
    }

    setFinalizationGuard(finalizing) {
        if (this.finalizing === finalizing) return;
        this.finalizing = finalizing;
        const returnLink = this.root.querySelector('#es-nexu-process-cancel');
        if (returnLink) {
            returnLink.classList.toggle('disabled', finalizing);
            if (finalizing) {
                returnLink.setAttribute('aria-disabled', 'true');
                returnLink.setAttribute('tabindex', '-1');
            } else {
                returnLink.removeAttribute('aria-disabled');
                returnLink.removeAttribute('tabindex');
            }
        }
        this.rootElement.closest('.modal')?.querySelectorAll('[data-bs-dismiss="modal"]').forEach(button => {
            button.disabled = finalizing;
        });
    }

    startFinalizationProgress() {
        let lastFrameAt = null;
        let progress = 0;
        let animationFrame;
        const advance = now => {
            if (!this.rootElement.isConnected) return;
            const bar = this.root.querySelector('#es-dss-client-finalization-bar');
            const finalization = this.root.querySelector('#es-dss-client-finalization');
            const status = this.root.querySelector('#es-dss-client-status');
            this.setFinalizationGuard(status?.dataset.phase === 'finalizing');
            if (bar && finalization && status?.dataset.phase === 'finalizing') {
                if (lastFrameAt === null) lastFrameAt = now;
                const elapsed = now - lastFrameAt;
                const actualProgress = Number(finalization.dataset.finalizationPercent) || 0;
                progress = Math.max(progress, Math.min(90, actualProgress), 3);
                progress = Math.min(99, progress + (99 - progress) * (1 - Math.exp(-elapsed / 60000)));
                lastFrameAt = now;
                bar.style.width = progress + '%';
                bar.setAttribute('aria-valuenow', String(Math.round(progress)));
            } else {
                lastFrameAt = null;
                progress = 0;
            }
            animationFrame = requestAnimationFrame(advance);
        };
        animationFrame = requestAnimationFrame(advance);
        return () => cancelAnimationFrame(animationFrame);
    }

    async startDssClientSignature() {
        if (this.dssClientSignatureStarted) {
            return;
        }
        const {ids, massSignReportId, rootUrl} = this.getConfig();
        const selectedDevice = this.root.querySelector('.dss-client-device:checked')?.value;
        const modes = this.root.querySelector('#es-dss-client-modes');
        const modeId = this.root.querySelector('.dss-client-mode:checked')?.value;
        const inventoryId = this.root.querySelector('#es-dss-client-inventory-id')?.value;
        if (!modeId || !inventoryId || modes?.dataset.deviceId !== selectedDevice) return;
        if (selectedDevice == null || selectedDevice === '') {
            return;
        }
        this.dssClientSignatureStarted = true;
        this.setProcessState('active');
        const preparationId = Array.from(crypto.getRandomValues(new Uint8Array(16)),
            value => value.toString(16).padStart(2, '0')).join('');
        const attempt = this.bindDssClientCancellation(selectedDevice, preparationId, rootUrl);
        const stopFinalizationProgress = this.startFinalizationProgress();
        try {
            Nexu.rootElement = this.rootElement;
            Nexu.ids = ids;
            Nexu.massSignReportId = massSignReportId ?? "";
            Nexu.rootUrl = rootUrl;
            const payload = new URLSearchParams();
            ids.forEach(id => payload.append('ids', id));
            payload.append('deviceId', selectedDevice);
            payload.append('preparationId', preparationId);
            payload.append('modeId', modeId);
            payload.append('inventoryId', inventoryId);
            const documentParameters = new URLSearchParams(payload);
            const documentsUrl = Nexu.serverUrl(rootUrl, '/nexu-sign/dss-client-documents') + '?' + documentParameters.toString();
            const documentsElement = document.getElementById('es-dss-client-documents');
            documentsElement?.replaceChildren();
            await htmx.ajax('GET', documentsUrl,
                {target: '#es-dss-client-documents', swap: 'outerHTML'});
            if (attempt.cancelled) {
                const error = new Error();
                error.responseJSON = {errorCode: 'user.cancel', userMessage: this.rootElement.dataset.cancelMessage};
                throw error;
            }
            if (document.getElementById('es-dss-client-documents')?.dataset.preparationId !== preparationId) {
                throw new Error(documentsElement?.dataset.errorMessage);
            }
            if (massSignReportId != null) {
                payload.append('massSignReportId', massSignReportId);
            }
            const response = await fetch(Nexu.serverUrl(rootUrl, '/nexu-sign/dss-client-sign'), {
                method: 'POST',
                headers: {...Nexu.csrfHeaders(), 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json'},
                body: payload.toString(),
                credentials: 'same-origin'
            });
            if (!response.ok) {
                const error = new Error(`HTTP ${response.status}`);
                error.responseJSON = await response.json();
                throw error;
            }
            attempt.completed = true;
            const completedDocuments = document.getElementById('es-dss-client-documents');
            if (completedDocuments) {
                completedDocuments.querySelectorAll('[hx-get]').forEach(element => htmx.trigger(element, 'htmx:abort'));
            }
            stopFinalizationProgress();
            await this.showFinalizationComplete();
            if (completedDocuments) {
                htmx.swap({sourceElement: completedDocuments, target: completedDocuments, text: '', swap: 'delete'});
            }
            this.completeSignature();
        } catch (error) {
            if (attempt.cancelled && !error.responseJSON) {
                error.responseJSON = {errorCode: 'user.cancel', userMessage: this.rootElement.dataset.cancelMessage};
            }
            this.dssClientSignatureStarted = false;
            const documentsElement = document.getElementById('es-dss-client-documents');
            documentsElement?.replaceChildren();
            documentsElement?.removeAttribute('hx-trigger');
            if (documentsElement) {
                htmx.process(documentsElement);
            }
            this.setProcessState('error');
            this.showDssClientResult(error.responseJSON);
        } finally {
            stopFinalizationProgress();
            attempt.completed = true;
            attempt.cleanup();
        }
    }

    async showFinalizationComplete() {
        const bar = this.root.querySelector('#es-dss-client-finalization-bar');
        if (bar == null) return;
        bar.style.width = '100%';
        bar.setAttribute('aria-valuenow', '100');
        await new Promise(resolve => window.setTimeout(resolve, 500));
    }

    showDssClientResult(result) {
        let title = this.rootElement.dataset.resultUnknown;
        if (result?.signatureStatus === 'PARTIALLY_SUCCEEDED') {
            title = this.rootElement.dataset.resultPartial;
        } else if (result?.signatureStatus === 'CANCELLED') {
            title = this.rootElement.dataset.resultCancelled;
        } else if (result?.signatureStatus === 'FAILED') {
            title = result.userMessage || this.rootElement.dataset.resultFailed;
        }
        const heading = this.root.querySelector('#es-id-error-text');
        const description = this.root.querySelector('#es-id-error-description');
        if (heading) heading.textContent = title;
        if (description) description.textContent = this.rootElement.dataset.resultVerify;
        const details = this.root.querySelector('#es-id-errorcontent');
        if (details) details.value = result?.technicalDetail || '';
        this.root.querySelector('#es-id-collapse-error')?.classList.toggle('d-none', !result?.technicalDetail);
        this.root.querySelector('#es-nexu-process-retry')?.classList.toggle('d-none',
            result?.signatureStatus !== 'FAILED' && result?.signatureStatus !== 'CANCELLED');
    }

    completeSignature() {
        const {ids, massSignReportId} = this.getConfig();
        const returnLink = this.root.querySelector('#es-id-return2');
        if (returnLink && (massSignReportId != null || ids.length > 1)) {
            returnLink.href = this.getDashboardReturnUrl();
        }
        this.setFinalizationGuard(false);
        this.setProcessState('success');
        if (returnLink) {
            const returnUrl = returnLink.href;
            window.clearTimeout(this.returnTimer);
            const progress = this.root.querySelector('#es-dss-client-return-progress');
            progress?.animate([{transform: 'scaleX(1)'}, {transform: 'scaleX(0)'}], {
                duration: 3000, easing: 'linear', fill: 'forwards'
            });
            const cancelReturn = () => window.clearTimeout(this.returnTimer);
            returnLink.addEventListener('click', cancelReturn, {once: true});
            this.returnTimer = window.setTimeout(() => {
                if (returnLink.isConnected) returnLink.click();
            }, 3000);
            this.rootElement.closest('.modal')?.addEventListener('hidden.bs.modal', () => {
                cancelReturn();
                window.location.href = returnUrl;
            }, {once: true});
        }
    }

    handleReloadRequest() {
        const {fullScreen, ids} = this.getConfig();
        if (fullScreen) {
            window.location.reload();
            return;
        }
        this.rootElement.dispatchEvent(new CustomEvent('nexuProcessReloadRequested', {
            bubbles: true,
            detail: {ids}
        }));
    }

    renewManageCorrelation(form) {
        const bytes = crypto.getRandomValues(new Uint8Array(16));
        bytes[6] = (bytes[6] & 15) | 64;
        bytes[8] = (bytes[8] & 63) | 128;
        const hex = Array.from(bytes, value => value.toString(16).padStart(2, '0')).join('');
        form.elements.manageCorrelationId.value = [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-');
    }

    getDashboardReturnUrl() {
        const fallback = '/' + this.getConfig().urlProfil + '/signbooks';
        const returnUrl = new URLSearchParams(window.location.search).get('returnUrl');
        if (!returnUrl) return fallback;
        try {
            const destination = new URL(returnUrl, window.location.origin);
            if (destination.origin === window.location.origin && destination.pathname === fallback) {
                return destination.pathname + destination.search + destination.hash;
            }
        } catch { /* Keep the dashboard destination when the supplied URL is invalid. */ }
        return fallback;
    }

    configureCancelReturn() {
        if (!this.getConfig().fullScreen || !new URLSearchParams(window.location.search).has('returnUrl')) return;
        const cancel = this.root.querySelector('#es-nexu-process-cancel');
        if (cancel) cancel.href = this.getDashboardReturnUrl();
    }

    init() {
        this.configureCancelReturn();
        this.rootElement.dataset.nexuInitialized = 'true';
        this.rootElement.addEventListener('submit', event => {
            if (event.target.id === 'es-dss-client-manage-form') this.renewManageCorrelation(event.target);
        }, true);
        this.rootElement.addEventListener('change', event => {
            if (event.target.matches('.dss-client-mode')) {
                this.rememberDssClientMode(event.target);
                this.updateDssClientContinue();
            }
        });
        this.rootElement.addEventListener('htmx:after:swap', () => {
            this.setFinalizationGuard(this.root.querySelector('#es-dss-client-status')?.dataset.phase === 'finalizing');
            this.updateCountdownPresentation();
            this.restoreDssClientMode();
            this.updateDssClientContinue();
            if (this.getConfig().dssClientMode
                && this.root.querySelector('#es-dss-client-status')?.dataset.phase === 'finalizing') {
                this.rootElement.closest('.modal-dialog')?.classList.remove('es-dss-client-dialog-local');
            }
        });
        this.rootElement.addEventListener('htmx:before:request', event => {
            const source = event.detail.ctx.sourceElement;
            if (source.closest('#es-dss-client-modes')) {
                const button = this.root.querySelector('#es-id-dss-client-sign-button');
                if (button) button.disabled = true;
                source.addEventListener('htmx:finally:request', () => {
                    queueMicrotask(() => {
                        this.restoreDssClientMode();
                        this.updateDssClientContinue();
                    });
                }, {once: true});
            }
            if (source.id === 'es-dss-client-add-form') {
                this.bindPkcs12Departure(source);
            }
        });
        Nexu.rootElement = this.rootElement;
        this.setProcessState('active');
        this.refreshDssClientStatus().then(() => {
            this.startNexu();
        });
        this.root.querySelectorAll('#es-id-refresh-cert-type2').forEach(element => {
            element.addEventListener('click', () => this.refreshDssClientStatus().then(() => {
                this.startNexu();
            }));
        });
        this.root.querySelectorAll('#es-id-dss-client-sign-button').forEach(element => {
            element.addEventListener('click', () => this.startDssClientSignature());
        });
        this.root.querySelectorAll('.js-nexu-process-reload').forEach(element => {
            element.addEventListener('click', () => this.handleReloadRequest());
        });
    }

}
