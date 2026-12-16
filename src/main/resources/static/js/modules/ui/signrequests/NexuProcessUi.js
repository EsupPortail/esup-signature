import {htmx} from "../../utils/Htmx.js?version=@resource.version@";
import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";
import {Nexu} from "./Nexu.js?version=@resource.version@";

export class NexuProcessUi {

    constructor(rootElement) {
        this.rootElement = rootElement;
        this.root = rootElement;
        this.nexu = null;
        this.dssClientSignatureStarted = false;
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

    setProcessState(state) {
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
        this.root.querySelectorAll('#es-dss-client-documents').forEach(element => {
            element.classList.toggle('d-none', !dssClientMode);
        });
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
        const panelIcon = this.root.querySelector('#es-id-dss-client-panel-icon');
        list?.replaceChildren();

        if (connectedDevices.length === 0) {
            if (list) list.style.display = 'none';
            if (notConnected) notConnected.style.display = '';
            if (signButton) signButton.disabled = true;
            panelIcon?.classList.remove('es-nexu-process__icon--primary');
            panelIcon?.classList.add('es-nexu-process__icon--warning');
            this.root.querySelectorAll('#es-id-dss-client-panel-title').forEach(element => {
                element.textContent = 'Esup-DSS-Client est introuvable';
            });
            this.root.querySelectorAll('#es-id-dss-client-panel-description').forEach(element => {
                element.textContent = 'Ouvrez l\u2019application sur votre ordinateur, puis réessayez.';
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
            fragment.querySelector('strong').textContent = device.displayName || 'Esup-DSS-Client';
            const host = fragment.querySelector('[data-device-host]');
            if (device.hostname) host.textContent = ' - ' + device.hostname;
            else host.remove();
            list?.append(fragment);
        });
        if (notConnected) notConnected.style.display = 'none';
        if (signButton) signButton.disabled = false;

        if (connectedDevices.length > 1) {
            panelIcon?.classList.remove('es-nexu-process__icon--warning');
            panelIcon?.classList.add('es-nexu-process__icon--primary');
            this.root.querySelectorAll('#es-id-dss-client-panel-title').forEach(element => {
                element.textContent = 'Où souhaitez-vous signer ?';
            });
            this.root.querySelectorAll('#es-id-dss-client-panel-description').forEach(element => {
                element.textContent = 'Plusieurs ordinateurs sont disponibles. Choisissez celui sur lequel Esup-DSS-Client est ouvert.';
            });
            if (list) list.style.display = '';
            this.setProcessState('choose-client');
            return;
        }

        if (list) list.style.display = 'none';
        this.setProcessState('active');
    }

    bindDssClientCancellation(deviceId, preparationId, rootUrl) {
        const attempt = {cancelled: false, completed: false};
        const cancel = () => {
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
            if (event.target.closest('a[href]')) cancel();
        };
        modal?.addEventListener('hide.bs.modal', cancel);
        this.rootElement.addEventListener('click', cancelOnLink);
        const departureEvents = ['pagehide', 'popstate', 'beforeunload'];
        departureEvents.forEach(name => window.addEventListener(name, cancel));
        attempt.cleanup = () => {
            modal?.removeEventListener('hide.bs.modal', cancel);
            this.rootElement.removeEventListener('click', cancelOnLink);
            departureEvents.forEach(name => window.removeEventListener(name, cancel));
        };
        return attempt;
    }

    startFinalizationProgress() {
        let lastFrameAt = null;
        let progress = 0;
        let animationFrame;
        const advance = now => {
            if (!this.rootElement.isConnected) return;
            const bar = this.root.querySelector('#es-dss-client-finalization-bar');
            const status = this.root.querySelector('#es-dss-client-status');
            if (bar && status?.dataset.phase === 'finalizing') {
                if (lastFrameAt === null) lastFrameAt = now;
                const elapsed = now - lastFrameAt;
                lastFrameAt = now;
                const actualProgress = Number(bar.getAttribute('aria-valuenow')) || 0;
                progress = Math.max(progress, Math.min(90, actualProgress), 3);
                progress = Math.min(99, progress + (99 - progress) * (1 - Math.exp(-elapsed / 60000)));
                bar.style.width = progress + '%';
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
            Nexu.error({responseJSON: error.responseJSON || error});
        } finally {
            stopFinalizationProgress();
            attempt.completed = true;
            attempt.cleanup();
        }
    }

    shouldAutoStartDssClientSignature(status) {
        if (this.rootElement.dataset.nexuTransport === 'legacy' || status?.hasConnectedDssClient !== true) {
            return false;
        }
        const connectedDevices = (status.devices || []).filter(device => device.connected === true);
        return connectedDevices.length === 1;
    }

    completeSignature() {
        const {ids, massSignReportId, urlProfil} = this.getConfig();
        const returnLink = this.root.querySelector('#es-id-return2');
        if (returnLink && (massSignReportId != null || ids.length > 1)) {
            returnLink.href = '/' + urlProfil + '/signbooks';
        }
        this.setProcessState('success');
        if (returnLink) {
            const returnUrl = returnLink.href;
            this.rootElement.closest('.modal')?.addEventListener('hidden.bs.modal', () => {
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

    init() {
        this.rootElement.dataset.nexuInitialized = 'true';
        Nexu.rootElement = this.rootElement;
        this.setProcessState('active');
        this.refreshDssClientStatus().then(status => {
            this.startNexu();
            if (this.shouldAutoStartDssClientSignature(status)) {
                this.startDssClientSignature();
            }
        });
        this.root.querySelectorAll('#es-id-refresh-cert-type2').forEach(element => {
            element.addEventListener('click', () => this.refreshDssClientStatus().then(status => {
                this.startNexu();
                if (this.shouldAutoStartDssClientSignature(status)) {
                    this.startDssClientSignature();
                }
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
