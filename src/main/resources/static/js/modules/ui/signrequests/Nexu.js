import {setVisible} from "../../utils/DomGeometry.js?version=@resource.version@";
import {commitNexuPreference} from './SignatureModeSelection.js?version=@resource.version@';

export class Nexu {
    static async getDssClientStatus() {
        try {
            const response = await fetch('/nexu-sign/dss-client-status', {
                credentials: 'same-origin',
                cache: 'no-store',
                headers: {Accept: 'application/json'}
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
            const status = await response.json();
            return status;
        } catch (error) {
            console.warn(error);
            return null;
        }
    }

    static serverUrl(rootUrl, path) {
        const url = new URL(rootUrl + path, window.location.href);
        if (url.origin !== window.location.origin) {
            throw new TypeError();
        }
        return url.href;
    }

    static csrfHeaders() {
        const name = document.querySelector('meta[name="_csrf_header"]').content;
        const token = document.querySelector('meta[name="_csrf"]').content;
        return {[name]: token};
    }

    static async postJson(path, data, onSuccess) {
        try {
            const response = await fetch(Nexu.serverUrl(Nexu.rootUrl, path), {
                method: 'POST',
                headers: {...Nexu.csrfHeaders(), 'Content-Type': 'application/json; charset=utf-8',
                    Accept: 'application/json, text/javascript, */*; q=0.01', 'X-Requested-With': 'XMLHttpRequest'},
                body: JSON.stringify(data)
            });
            const responseText = await response.text();
            let payload;
            try {
                if (response.status !== 204) payload = JSON.parse(responseText);
            } catch (error) {
                error.responseText = responseText;
                throw error;
            }
            if (!response.ok) {
                const error = new Error(`HTTP ${response.status}`);
                error.responseText = responseText;
                error.responseJSON = payload;
                throw error;
            }
            onSuccess(payload);
        } catch (error) {
            await Nexu.error(error);
        }
    }

    constructor(addExtra, ids, currentSignType, urlProfil, massSignReportId, rootUrl, rootElement = null, clientAvailabilityListener = null) {
        Nexu.urlProfil = urlProfil;
        if(massSignReportId != null) {
            Nexu.massSignReportId = massSignReportId;
        } else {
            Nexu.massSignReportId = "";
        }
        Nexu.rootUrl = rootUrl ?? window.location.origin;
        Nexu.addExtra = addExtra;
        Nexu.ids = ids;
        Nexu.rootElement = rootElement;
        Nexu.i = 0;
        Nexu.version;
        Nexu.certificateData;
        this.tokenId = null;
        this.keyId = null;
        this.bindingPorts = "9795";
        this.detectedPort = "";
        this.clientAvailabilityListener = clientAvailabilityListener;
        this.successDiv = Nexu.find("#es-id-success");
        setVisible(this.successDiv, false);
        let self = this;
        const initialize = () => {
            self.checkNexuClient().then(function(e) {
                console.info("Esup-DSS-Client est lancé !");
                setVisible(document.getElementById("es-id-nexu-missing-alert"), false);
                setVisible(document.getElementById("es-id-no-options"), false);
                setVisible(document.getElementById("es-id-select-type-div"), true);
                if(ids != null) {
                    self.loadScript();
                }
                if(currentSignType === 'nexuSign') {
                    setVisible(document.getElementById("nexu_ready_alert"), true);
                    Nexu.setProcessState('active');
                    setVisible(document.getElementById("es-id-signature-panel-submit"), true);
                }
                self.notifyClientAvailability(true);
                self.updateSignModal();
            }).catch(function(e){
                console.info("Esup-DSS-Client non lancé !");
                setVisible(document.getElementById("nexu_ready_alert"), false);
                Nexu.setProcessState('legacy-unavailable');
                setVisible(document.getElementById("es-id-nexu-missing-alert"), true);
                self.notifyClientAvailability(false);
                self.updateSignModal();
            });
        };
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', initialize, {once: true});
        } else {
            initialize();
        }
    }

    notifyClientAvailability(available) {
        document.dispatchEvent(new CustomEvent("es:nexu-client-availability", {detail: {available}}));
        if (typeof this.clientAvailabilityListener === "function") {
            this.clientAvailabilityListener(available);
        }
    }

    static getRootElement() {
        return Nexu.rootElement ?? null;
    }

    static find(selector) {
        const rootElement = Nexu.getRootElement();
        if (rootElement?.matches(selector)) return rootElement;
        return rootElement?.querySelector(selector) ?? document.querySelector(selector);
    }

    static setProcessState(state) {
        const rootElement = Nexu.getRootElement();
        if (rootElement == null) return;
        rootElement.querySelectorAll('[data-nexu-view]').forEach(element => {
            setVisible(element, element.dataset.nexuView.split(/\s+/).includes(state));
        });
        rootElement.querySelectorAll('[data-nexu-action-state]').forEach(element => {
            element.classList.toggle('d-none', !element.dataset.nexuActionState.split(/\s+/).includes(state));
        });
    }

    static getGlobalScope() {
        if (typeof globalThis !== "undefined") {
            return globalThis;
        }
        if (typeof window !== "undefined") {
            return window;
        }
        return {};
    }

    static getClientFunction(functionName) {
        const globalScope = Nexu.getGlobalScope();
        // Older client scripts delegate their REST calls to this jQuery transport.
        // Keep their protocol and callbacks without restoring jQuery globally.
        if (typeof globalScope.callUrl === "function"
            && globalScope.callUrl.toString().includes("$.ajax(")) {
            globalScope.callUrl = Nexu.callLegacyClientUrl;
        }
        return typeof globalScope[functionName] === "function"
            ? globalScope[functionName]
            : null;
    }

    static callLegacyClientUrl(url, type, data, onSuccess, onError) {
        const request = new XMLHttpRequest();
        request.open(type, url);
        request.setRequestHeader('Content-Type', 'application/json; charset=utf-8');
        request.setRequestHeader('Accept', 'application/json');
        request.onload = () => {
            let response;
            try {
                response = JSON.parse(request.responseText);
            } catch (error) {
                onError(request);
                return;
            }
            if (request.status >= 200 && request.status < 300) {
                onSuccess(response);
            } else {
                request.responseJSON = response;
                onError(request);
            }
        };
        request.onerror = () => onError(request);
        request.onabort = () => onError(request);
        if (typeof data === 'string') {
            request.send(data);
        } else {
            request.send(JSON.stringify(data));
        }
    }

    static waitForClientFunction(functionName, maxAttempts = 20, delayMs = 150) {
        return new Promise((resolve, reject) => {
            let attempts = 0;

            const checkFunction = () => {
                const clientFunction = Nexu.getClientFunction(functionName);
                if (clientFunction != null) {
                    resolve(clientFunction);
                    return;
                }

                attempts += 1;
                if (attempts >= maxAttempts) {
                    reject(new Error("Esup-DSS-Client ne fournit pas la fonction " + functionName));
                    return;
                }

                window.setTimeout(checkFunction, delayMs);
            };

            checkFunction();
        });
    }

    static reportMissingClientFunction(functionName) {
        Nexu.error({
            errorMessage: "La fonction " + functionName + " n’a pas été fournie par Esup-DSS-Client. Vérifiez que l’application est bien démarrée, compatible, puis relancez la procédure."
        });
    }

    updateSignModal() {
        const radioModes = document.querySelectorAll("input[name='certType']");
        if (!radioModes.length) return;
        const hasAvailableMode = Array.from(radioModes).some(input => input.dataset.modeAvailable === "true");
        setVisible(document.getElementById('es-id-no-options'), !hasAvailableMode);
        document.querySelectorAll("#es-id-sign-comment-div, #es-id-sign-goto-next-container, #es-id-check-validate-advanced-sign-button, #es-id-launch-no-infinite-sign-button, #es-id-launch-infinite-sign-button, #es-id-check-validate-sign-button-end, #es-id-check-validate-sign-button-next")
            .forEach(element => setVisible(element, hasAvailableMode));
    }

    static getDataToSign(certificateData) {
        // mark that certificate retrieval flow ended (we got a callback)
        Nexu._retrieving = false;
        try { if (Nexu._retrievingTimeoutId) { clearTimeout(Nexu._retrievingTimeoutId); Nexu._retrievingTimeoutId = null; } } catch (er) {}
        console.debug('getDataToSign called - cleared _retrieving flag');
        if(certificateData.response == null) {
            const merror = {
                errorMessage: "Erreur au moment de lire le certificat"
            };
            Nexu.error(Object.create(merror));
        } else {
            console.log(Nexu.rootUrl);
            Nexu.certificateData = certificateData;
            Nexu.updateProgressBar("Préparation de la signature", "35%");
            let signingCertificate = certificateData.response.certificate;
            let certificateChain = certificateData.response.certificateChain;
            let encryptionAlgorithm = certificateData.response.encryptionAlgorithm;
            Nexu.tokenId = certificateData.response.tokenId.id;
            Nexu.keyId = certificateData.response.keyId;
            console.info("esup-dss-client version : " + Nexu.version);
            console.log("init tokenId : " + Nexu.tokenId + "," + Nexu.keyId);
            let url = "/nexu-sign/get-data-to-sign";
            let toSend = { signingCertificate: signingCertificate, certificateChain: certificateChain, encryptionAlgorithm: encryptionAlgorithm };
            Nexu.postJson(url + "?massSignReportId=" + Nexu.massSignReportId + "&addExtra=" + Nexu.addExtra + "&id=" + Nexu.ids[Nexu.i], toSend, Nexu.sign);
        }
    }

    static sign(dataToSignResponse) {
        if (dataToSignResponse == null) {
            const merror = {
                errorMessage: "Erreur lors de la vérification du certificat"
            };
            Nexu.error(Object.create(merror));
        } else {
            Nexu.updateProgressBar("Signature du/des documents(s)", "50%");
            console.log("token : " + Nexu.tokenId + "," + Nexu.keyId);
            let digestAlgo = "SHA256";
            const signWithTokenInfos = Nexu.getClientFunction("nexu_sign_with_token_infos");
            if (signWithTokenInfos == null) {
                Nexu.reportMissingClientFunction("nexu_sign_with_token_infos");
                return;
            }
            signWithTokenInfos(Nexu.tokenId, Nexu.keyId, dataToSignResponse.dataToSign, digestAlgo, Nexu.signDocument, Nexu.error);
        }
    }

    static signDocument(signatureData) {
        Nexu.updateProgressBar("Enregistrement du/des documents(s)", "75%");
        if(signatureData.response != null) {
            let signatureValue = signatureData.response.signatureValue;
            let toSend = {signatureValue: signatureValue};
            Nexu.postJson("/nexu-sign/sign-document?massSignReportId=" + Nexu.massSignReportId + "&id=" + Nexu.ids[Nexu.i], toSend, Nexu.downloadSignedDocument);
        } else {
            const merror = {
                errorMessage: "Erreur au moment de la signature du document"
            };
            Nexu.error(Object.create(merror));
        }
    }

    static downloadSignedDocument() {
        if(Nexu.ids.length > Nexu.i + 1) {
            Nexu.i++
            if (Nexu.find("#es-id-current-doc-num")) Nexu.find("#es-id-current-doc-num").innerHTML = Nexu.i + 1;
            Nexu.getDataToSign(Nexu.certificateData);
            // nexu_get_certificates(Nexu.getDataToSign, Nexu.error);
        } else {
            commitNexuPreference(Nexu.ids);
            Nexu.updateProgressBar("Signature terminée", "100%");
            let bar = Nexu.find('#bar');
            bar?.classList.remove('progress-bar-striped', 'active');
            bar?.classList.add('es-progress-bar-success');
            if(Nexu.ids.length === 1) {
                window.location.href = "/" + Nexu.urlProfil + "/signrequests/" + Nexu.ids[0];
            } else {
                window.location.href = "/" + Nexu.urlProfil + "/signbooks";
            }
            setVisible(Nexu.find("#es-id-success"), true);
            Nexu.setProcessState('success');
        }
    }

    static async error(error) {
        console.error(error);
        Nexu.setProcessState('error');
        if (Nexu.find('#es-id-error-description')) Nexu.find('#es-id-error-description').textContent = 'Vous pouvez corriger le problème puis relancer la procédure.';
        setVisible(Nexu.find('#es-id-collapse-error'), true);
        Nexu.find('#bar')?.classList.remove('es-progress-bar-success', 'active');
        Nexu.find('#bar')?.classList.add('es-progress-bar-danger');
        // if user explicitly cancelled the operation, don't flood with error reports
        try {
            const jsonResp = error && error.responseJSON ? error.responseJSON : null;
            if (jsonResp != null && (jsonResp.errorCode === 'user.cancel' || jsonResp.error === 'user.cancel' || (jsonResp.errorMessage && jsonResp.errorMessage.includes('The user has cancelled')))) {
                if (Nexu.find('#es-id-error-text')) Nexu.find('#es-id-error-text').textContent = jsonResp.userMessage || "Opération annulée par l'utilisateur";
                if (Nexu.find('#es-id-error-description')) Nexu.find('#es-id-error-description').textContent = 'Aucune signature n’a été enregistrée. Vous pourrez relancer la procédure quand vous le souhaitez.';
                if (Nexu.find('#es-id-errorcontent')) Nexu.find('#es-id-errorcontent').textContent = jsonResp.technicalDetail || '';
                setVisible(Nexu.find('#es-id-collapse-error'), Boolean(jsonResp.technicalDetail));
                setVisible(Nexu.find('#es-id-error'), true);
                setVisible(Nexu.find('#es-id-success'), false);
                // set cooldown to avoid immediate re-trigger (increase to 30s to be conservative)
                Nexu._userCanceled = true;
                Nexu._cancelCooldownUntil = Date.now() + (30 * 1000);
                console.debug('User cancelled - setting cooldown until', new Date(Nexu._cancelCooldownUntil).toISOString());
                // ensure we are not considered retrieving anymore
                Nexu._retrieving = false;
                console.debug('Cleared _retrieving due to user cancel');
                return;
            }
        } catch (e) {
            // ignore
        }

        if (error!= null) {
            if (error.responseJSON !=null) {
                let jsonResp = error.responseJSON;
                console.error(jsonResp);
                if (jsonResp.userMessage != null) {
                    if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = jsonResp.userMessage;
                    if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").textContent = jsonResp.technicalDetail || jsonResp.errorMessage || jsonResp.userMessage;
                } else if (jsonResp.feedback != null && jsonResp.feedback.stacktrace != null) {
                    if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").innerHTML = jsonResp.feedback.stacktrace;
                    if (jsonResp.feedback.stacktrace.includes("No slot")) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Aucune clé n'a été détecté";
                    } else if (jsonResp.feedback.stacktrace.includes("keystore password was incorrect")) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Le mot de passe du keystore est incorrect";
                    } else if (jsonResp.feedback.stacktrace.includes("CKR_PIN_INCORRECT")) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Le code PIN est incorrect. Attention, après 3 essais infructueux, votre certificat sera définitivement bloqué !";
                    }
                } else if (jsonResp.message != null) {
                    if (jsonResp.message.includes("is expired")) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Votre certificat est expiré";
                    } else if (jsonResp.message.includes("revoked") || jsonResp.message.includes("suspended")) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Votre certificat est révoqué";
                    }
                    if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").innerHTML = jsonResp.message;
                } else if (jsonResp.errorMessage != null) {
                    if (jsonResp.errorMessage.includes("The user has cancelled the operation")) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Opération annulée par l'utilisateur";
                    }
                    if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").innerHTML = jsonResp.errorMessage;
                } else if (jsonResp.trace != null) {
                    if (jsonResp.trace.includes("is expired")) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Votre certificat est expiré";
                    } else if (jsonResp.trace.includes("revoked") || (jsonResp.message != null && jsonResp.message.includes("suspended"))) {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Votre certificat est révoqué";
                    } else {
                        if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Erreur indéterminée : " + jsonResp.message;
                    }
                    if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").innerHTML = jsonResp.trace;
                } else if (jsonResp.error != null) {
                    if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").innerHTML = jsonResp.error;
                } else {
                    if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").innerHTML = JSON.stringify(jsonResp);
                }
            } else {
                const responseText = error.responseText ?? error.errorMessage ?? "";
                if (Nexu.find("#es-id-errorcontent")) Nexu.find("#es-id-errorcontent").innerHTML = responseText;
                if(responseText.includes("Expired")) {
                    if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Votre certificat est expiré";
                } else if (error.errorMessage != null && error.errorMessage !== "") {
                    if (Nexu.find("#es-id-error-text")) Nexu.find("#es-id-error-text").textContent = "Erreur lors de la communication avec Esup-DSS-Client";
                }
            }
        }
        setVisible(Nexu.find("#es-id-error"), true);
        setVisible(Nexu.find("#es-id-success"), false);
        try {
            // avoid flooding the backend when many errors happen (one report per ids set)
            Nexu._reportedErrorKeys = Nexu._reportedErrorKeys || new Set();
            const idsParam = Array.isArray(Nexu.ids) ? Nexu.ids.join(',') : (Nexu.ids ?? '');
            const key = (Nexu.massSignReportId ?? '') + '::' + idsParam;
            if (Nexu._reportedErrorKeys.has(key)) {
                console.debug('Error already reported for', key);
                return;
            }
            Nexu._reportedErrorKeys.add(key);
            // clear key after 5 minutes so we can report again later if needed
            setTimeout(() => { Nexu._reportedErrorKeys.delete(key); }, 5 * 60 * 1000);

            const url = Nexu.serverUrl(Nexu.rootUrl, '/nexu-sign/error');
            const payload = new URLSearchParams();
            payload.set(document.querySelector('meta[name="_csrf_parameter"]').content,
                document.querySelector('meta[name="_csrf"]').content);
            if (Nexu.massSignReportId != null && Nexu.massSignReportId !== '') payload.append('massSignReportId', Nexu.massSignReportId);
            if (idsParam !== '') payload.append('ids', idsParam);

            // Prefer navigator.sendBeacon for reliability and to avoid socket exhaustion in the browser
            if (typeof navigator !== 'undefined' && typeof navigator.sendBeacon === 'function') {
                try {
                    const blob = new Blob([payload.toString()], { type: 'application/x-www-form-urlencoded' });
                    const sent = navigator.sendBeacon(url, blob);
                    console.debug('sendBeacon result', sent, url);
                    if (sent) {
                        return;
                    }
                } catch (e) {
                    console.warn('sendBeacon failed, will fallback to fetch', e);
                }
            }

            // Keepalive preserves error reporting while the page is leaving.
            const response = await fetch(url, {
                method: 'POST',
                body: payload.toString(),
                headers: {'Content-Type': 'application/x-www-form-urlencoded'},
                mode: 'cors',
                credentials: 'same-origin',
                keepalive: true
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
            console.debug('error report resp', response.status);
        } catch (e) {
            console.warn('Unable to report error to server', e);
        }
    }

    static updateProgressBar(action, percent) {
        console.log("update " + action);
        if (Nexu.find('#es-id-bar-text')) Nexu.find('#es-id-bar-text').textContent = action;
        const bar = Nexu.find('#bar');
        if (bar) bar.style.width = percent;
        bar?.closest('.progress')?.setAttribute('aria-valuenow', Number.parseInt(percent, 10));
    }

    checkNexuClient() {
        // Aggregate concurrent port probes: resolve on detection, reject only when all probes fail.
        return new Promise((resolve, reject) => {
            const ports = this.bindingPorts.split(',');
            let failures = 0;
            let detected = false;
            ports.forEach(async port => {
                const url = 'http://localhost:' + port.trim() + '/nexu-info';
                try {
                    const response = await fetch(url, {
                        headers: {Accept: 'application/json'},
                        cache: 'no-store',
                        signal: AbortSignal.timeout(2000)
                    });
                    if (!response.ok) throw new Error(`HTTP ${response.status}`);
                    const data = await response.json();
                    if (detected) return;
                    detected = true;
                    this.detectedPort = port.trim();
                    this.checkNexu(data);
                    Nexu.version = data.version;
                    document.querySelectorAll('#es-id-nexu-missing-alert, #es-id-no-options').forEach(element => setVisible(element, false));
                    setVisible(document.getElementById('es-id-select-type-div'), true);
                    resolve('detected');
                } catch (error) {
                    failures++;
                    if (failures === ports.length && !detected) reject(0);
                }
            });
        });
    }

    checkNexu(data) {
        console.log("Contrôle de l'application Esup-DSS-Client");
        if(data.version.startsWith("1.0") || data.version.startsWith("1.24") || data.version.startsWith("1.23") || data.version.startsWith("1.22") || data.version.startsWith("1.8")) {
            setVisible(document.getElementById("nexu_ready_alert"), true);
            const submitButton = document.getElementById('submit-button');
            if (submitButton) submitButton.disabled = false;
        } else {
            setVisible(document.getElementById("nexu_version_alert"), true);
            console.log("bad esup-dss-client version : " + data.version);
        }
    }

    loadScript() {
        let url = "http://localhost:" + this.detectedPort + "/nexu.js";
        console.info("loading esup-dss-client script : " + url);
        if (Nexu.find("#es-id-current-doc-num")) Nexu.find("#es-id-current-doc-num").innerHTML = "1";

        // coordination between tabs: use BroadcastChannel when available and localStorage as fallback
        const LS_KEY = 'esup-dss-client-ready';
        let bc = null;
        try {
            if (typeof BroadcastChannel !== 'undefined') {
                bc = new BroadcastChannel('esup-dss-client');
                bc.onmessage = function(ev) {
                    try {
                        if (ev && ev.data === 'nexu-ready') {
                            console.info('Received nexu-ready from other tab');
                            startCertificateRetrieval();
                        }
                    } catch (e) {
                        console.warn('Error handling broadcast message', e);
                    }
                };
            }
        } catch (e) {
            // ignore
        }

        const startCertificateRetrieval = () => {
            // Give more time to the client to attach functions
            // if a user recently cancelled, avoid immediate re-trigger
            if (Nexu._userCanceled && Nexu._cancelCooldownUntil && Date.now() < Nexu._cancelCooldownUntil) {
                console.debug('Skipping certificate retrieval due to recent user cancel');
                return;
            }
            if (Nexu._retrieving) {
                console.debug('Certificate retrieval already in progress, skipping duplicate start');
                return;
            }

            Nexu.waitForClientFunction("nexu_get_certificates", 40, 200)
                .then(getCertificates => {
                    try {
                        // mark retrieving to avoid duplicate requests from multiple tabs
                        Nexu._retrieving = true;
                        // set a watchdog to avoid stuck retrieving state if client never calls back
                        try {
                            if (Nexu._retrievingTimeoutId) {
                                clearTimeout(Nexu._retrievingTimeoutId);
                            }
                            Nexu._retrievingTimeoutId = setTimeout(() => {
                                if (Nexu._retrieving) {
                                    Nexu._retrieving = false;
                                    console.warn('Clearing stale _retrieving flag after timeout');
                                }
                            }, 2 * 60 * 1000); // 2 minutes watchdog
                        } catch (e) {
                            // ignore
                        }
                        console.debug('Marked _retrieving = true before calling getCertificates');
                        getCertificates(Nexu.getDataToSign, Nexu.error);
                        // notify other tabs that client is ready
                        try {
                            if (bc) bc.postMessage('nexu-ready');
                            if (window.localStorage) localStorage.setItem(LS_KEY, '1');
                        } catch (e) {
                            // ignore
                        }
                    } catch (e) {
                        Nexu._retrieving = false;
                        try { if (Nexu._retrievingTimeoutId) { clearTimeout(Nexu._retrievingTimeoutId); Nexu._retrievingTimeoutId = null; } } catch (er) {}
                        console.error('Error while calling getCertificates', e);
                        console.debug('Cleared _retrieving due to exception in getCertificates');
                    }
                })
                .catch(error => {
                    console.error("Esup-DSS-Client API unavailable", error);
                    Nexu.reportMissingClientFunction("nexu_get_certificates");
                });
        };

        if (Nexu.getClientFunction("nexu_get_certificates") != null) {
            startCertificateRetrieval();
            return;
        }

        Nexu.loadClientScript(url, "nexu_get_certificates")
            .then(() => startCertificateRetrieval())
            .catch(error => {
                const details = error?.message || "chargement du script impossible";
                Nexu.error({
                    errorMessage: "Impossible de charger le script Esup-DSS-Client : " + details
                });
            });
    }

    static loadClientScript(url, requiredFunctionName) {
        if (Nexu._scriptLoadingPromise != null) {
            return Nexu._scriptLoadingPromise;
        }
        Nexu._scriptLoadingPromise = Nexu.loadClientScriptElement(url)
            .then(() => {
                if (!requiredFunctionName || Nexu.getClientFunction(requiredFunctionName) != null) {
                    return;
                }
                console.warn("Esup-DSS-Client script loaded without exposing " + requiredFunctionName + ", trying blob fallback");
                return Nexu.loadClientScriptAsBlob(url, requiredFunctionName);
            })
            .catch(error => {
                Nexu._scriptLoadingPromise = null;
                throw error;
            });
        return Nexu._scriptLoadingPromise;
    }

    static loadClientScriptElement(url) {
        return new Promise((resolve, reject) => {
            const script = document.createElement('script');
            script.type = 'text/javascript';
            script.src = url;
            script.async = true;
            script.onload = () => {
                console.debug("Esup-DSS-Client script loaded", {src: url});
                resolve();
            };
            script.onerror = () => {
                Nexu._scriptLoadingPromise = null;
                reject(new Error("erreur de chargement de " + url));
            };
            document.head.appendChild(script);
        });
    }

    static async loadClientScriptAsBlob(url, requiredFunctionName) {
        const response = await fetch(url, {
            headers: {Accept: 'text/javascript'},
            cache: 'no-store'
        });
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        const data = await response.text();
        if (!data.includes(requiredFunctionName)) {
            throw new Error("le script Esup-DSS-Client ne contient pas " + requiredFunctionName);
        }
        // Script execution still completes through browser events, independently of the HTTP request.
        await new Promise((resolve, reject) => {
            const blobUrl = URL.createObjectURL(new Blob([data], {type: 'text/javascript'}));
            const script = document.createElement('script');
            script.type = 'text/javascript';
            script.src = blobUrl;
            script.async = true;
            script.onload = () => {
                URL.revokeObjectURL(blobUrl);
                console.debug('Esup-DSS-Client script loaded from blob fallback', {src: url});
                resolve();
            };
            script.onerror = () => {
                URL.revokeObjectURL(blobUrl);
                reject(new Error("erreur de chargement du fallback blob pour " + url));
            };
            document.head.appendChild(script);
        });
    }

}
