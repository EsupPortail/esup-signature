import {initRichTextEditors} from "./RichTextEditor.js?version=@resource.version@";
import {initTooltips} from "../utils/Tooltips.js?version=@resource.version@";
import {createSlimSelect, initOtpMethods} from "../utils/SlimSelect.js?version=@resource.version@";
import {htmx} from "../utils/Htmx.js?version=@resource.version@";
import {default as SelectUser} from "../utils/SelectUser.js?version=@resource.version@";
import {WizUi} from "./WizUi.js?version=@resource.version@";
import {initSelectTags, initTagColorPicker} from "../utils/SelectTags.js?version=@resource.version@";
import {initSignLevelSelect} from "./SignLevelUi.js?version=@resource.version@";
import {initRgaaPages} from "./RgaaUi.js?version=@resource.version@";

import {initMobileNavigation} from "./MobileNavigation.js?version=@resource.version@";

export class GlobalUi {

    static modalFocusableSelector = 'button:not([disabled]), [href], input:not([type="hidden"]):not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"]):not([disabled])';
    static sessionExpiresAtStorageKey = 'esupSessionExpiresAt';
    static sessionTimedOutAtStorageKey = 'esupSessionTimedOutAt';

    constructor(authUserEppn, csrf, applicationEmail, maxSize, maxInactiveInterval) {
        console.info("Starting global UI");
        this.checkBrowser();
        this.checkOS();
        this.authUserEppn = authUserEppn;
        this.csrf = csrf;
        this.maxSize = maxSize;
        this.maxInactiveInterval = maxInactiveInterval;
        this.applicationEmail = applicationEmail;
        this.globalProperties = this.readSessionJson("globalProperties");
        this.sideBarStatus = localStorage.getItem('sideBarStatus');
        this.sideBar = document.querySelector('#es-id-sidebar');
        this.sideBar2 = document.querySelector('#sidebar2');
        this.sideBarLabels = document.querySelectorAll('.sidebar-label');
        this.content = document.querySelector('#es-id-content');
        this.newDiv = document.querySelector('#es-id-new-div');
        this.breadcrumb = document.querySelector('#es-id-breadcrumb');
        this.inputFiles = document.querySelectorAll(".custom-file-input");
        this.clickableRow = Array.from(document.querySelectorAll(".es-clickable-row")).filter(row => !row.closest("#es-id-list-sign-request-table"));
        this.clickableTd = document.querySelectorAll(".es-clickable-td");
        this.markAsReadButtons = document.querySelectorAll('button[id^="markAsReadButton_"]');
        this.markHelpAsReadButtons = document.querySelectorAll('button[id^="markHelpAsReadButton_"]');
        this.sessionTimeoutId = null;
        this.sessionTimeoutTriggered = false;
        this.sessionTimeoutStorageListener = null;
        this.initListeners();
        initMobileNavigation();
        this.initSideBar();
        this.initSignButtons();
        this.checkCurrentPage();
        this.initTooltips();
        this.lastWidth = window.innerWidth;
        this.lastHeight = window.innerHeight;
        window.__isResizingCross = false;
        window.esupFocusModalContent = (modal, options = {}) => GlobalUi.focusModalContent(modal, options);
    }

    static isFocusableElementVisible(element) {
        if (element == null || element.getClientRects().length === 0) {
            return false;
        }
        const style = window.getComputedStyle(element);
        return style.display !== 'none'
            && style.visibility !== 'hidden'
            && !element.hasAttribute('hidden')
            && element.getAttribute('aria-hidden') !== 'true';
    }

    static getFocusableElements(container) {
        if (container == null) {
            return [];
        }
        return Array.from(container.querySelectorAll(GlobalUi.modalFocusableSelector)).filter(element => GlobalUi.isFocusableElementVisible(element));
    }

    static getModalFocusTargetSelectors(modal) {
        const focusTargets = modal?.getAttribute('data-es-focus-target');
        if (focusTargets == null || focusTargets === '') {
            return [];
        }
        return focusTargets.split(',').map(selector => selector.trim()).filter(Boolean);
    }

    static findModalFocusCandidate(modal) {
        for (const selector of GlobalUi.getModalFocusTargetSelectors(modal)) {
            const element = modal.querySelector(selector);
            if (GlobalUi.isFocusableElementVisible(element) && !element.disabled) {
                return element;
            }
        }

        const focusableElements = GlobalUi.getFocusableElements(modal);
        const autofocusElement = focusableElements.find(element => element.hasAttribute('autofocus'));
        if (autofocusElement != null) {
            return autofocusElement;
        }

        const primaryControl = focusableElements.find(element => element.matches('input:not([type="hidden"]), select, textarea, button:not(.btn-close), [role="button"]'));
        return primaryControl ?? focusableElements[0] ?? null;
    }

    static focusModalContent(modal, options = {}) {
        if (modal == null) {
            return false;
        }
        const attempts = options.attempts ?? 20;
        const delay = options.delay ?? 80;
        const tryFocus = remainingAttempts => {
            const candidate = GlobalUi.findModalFocusCandidate(modal);
            if (candidate != null) {
                candidate.focus({preventScroll: true});
                return true;
            }
            if (remainingAttempts <= 0) {
                if (!modal.hasAttribute('tabindex')) {
                    modal.setAttribute('tabindex', '-1');
                }
                modal.focus({preventScroll: true});
                return false;
            }
            window.setTimeout(() => tryFocus(remainingAttempts - 1), delay);
            return false;
        };
        return tryFocus(attempts);
    }

    readSessionJson(key) {
        try {
            const rawValue = sessionStorage.getItem(key);
            return rawValue ? JSON.parse(rawValue) : null;
        } catch (e) {
            console.debug("Unable to parse sessionStorage key", key, e);
            return null;
        }
    }

    refreshUiFetchData() {
        const target = document.getElementById('es-id-ui-fragments-cache');
        if (!target) return Promise.resolve();
        target.esGlobalUi = this;
        return new Promise(resolve => {
            target.esUiRefresh = resolve;
            const load = () => htmx.trigger(target, 'es-ui-refresh');
            // HTMX 4 may still be waiting to initialize the page during bootstrap.
            if (target.hasAttribute('data-htmx-powered')) load();
            else target.addEventListener('htmx:after:init', load, {once: true});
        });
    }

    getCsrfHeaders() {
        const headers = {
            'X-Requested-With': 'XMLHttpRequest'
        };
        const headerName = this.csrf?.headerName || document.querySelector('meta[name="_csrf_header"]')?.getAttribute('content');
        const token = this.csrf?.token || document.querySelector('meta[name="_csrf"]')?.getAttribute('content');
        if (headerName && token) {
            headers[headerName] = token;
        }
        return headers;
    }

    stringifyClientError(error) {
        if (error == null) {
            return null;
        }
        if (typeof error === 'string') {
            return error;
        }
        if (error.stack) {
            return error.stack;
        }
        if (error.message) {
            return error.message;
        }
        try {
            return JSON.stringify(error);
        } catch (e) {
            return String(error);
        }
    }

    async reportClientSideError(clientSideError) {
        try {
            const response = await fetch('/log', {
                method: 'POST',
                headers: {
                    ...this.getCsrfHeaders(),
                    'Content-Type': 'application/json; charset=utf-8',
                    Accept: 'application/json'
                },
                body: JSON.stringify(clientSideError)
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
        } catch (error) {
            console.debug('Unable to send client-side error log', error);
        }
    }

    applyUiData(uiData) {
        if (uiData == null) {
            return;
        }
        this.applyUiConfig(uiData.config ?? null);
        this.applyUiForCurrentUser(uiData.currentUser ?? null);
        this.applyUiCounters(uiData.counters ?? null);
        if (uiData.adminStatus != null) {
            this.applyAdminUiStatus(uiData.adminStatus, uiData.counters);
        }
    }

    setElementText(id, value) {
        const element = document.getElementById(id);
        if (element != null && value != null) {
            element.textContent = value;
        }
    }

    escapeHtml(value) {
        return String(value ?? '')
            .replaceAll('&', '&amp;')
            .replaceAll('<', '&lt;')
            .replaceAll('>', '&gt;')
            .replaceAll('"', '&quot;')
            .replaceAll("'", '&#39;');
    }

    setElementVisibility(id, visible, displayClass = 'd-none') {
        const element = document.getElementById(id);
        if (element != null) {
            element.classList.toggle(displayClass, !visible);
        }
    }

    toggleStatusClasses(element, isAlert, successClass = 'text-success', alertClass = 'text-danger') {
        if (element == null) {
            return;
        }
        element.classList.toggle(alertClass, Boolean(isAlert));
        element.classList.toggle(successClass, !Boolean(isAlert));
    }

    updateUserAvatar(user) {
        const avatar = document.getElementById('es-id-navbar-user-avatar');
        if (avatar == null || user == null) {
            return;
        }
        const firstInitial = user.firstname ? user.firstname.substring(0, 1) : '';
        const lastInitial = user.name ? user.name.substring(0, 1) : '';
        const initials = (firstInitial + lastInitial).toUpperCase() || '?';
        const hue = SelectUser.avatarHue(user.email);
        avatar.textContent = initials;
        avatar.style.backgroundColor = 'hsl(' + hue + ', 70%, 75%)';
    }

    applyUserFragments(currentUser) {
        for (const id of ['es-id-navbar-su-users-list', 'es-id-navbar-user-signatures-content', 'es-id-navbar-keystore-content']) {
            const target = document.getElementById(id);
            if (target != null && currentUser.fragments?.[id] != null) {
                target.querySelectorAll('.carousel').forEach(carousel => window.bootstrap?.Carousel?.getInstance(carousel)?.dispose());
                htmx.swap({sourceElement: target, target, text: currentUser.fragments[id], swap: 'innerHTML'});
            }
        }
    }

    applyUiForCurrentUser(currentUser) {
        if (currentUser == null) {
            return;
        }
        sessionStorage.setItem('uiMe', JSON.stringify(currentUser));
        const user = currentUser.user || null;
        const displayName = user != null
            ? ((user.firstname && user.name) ? (user.firstname + ' ' + user.name) : user.email)
            : null;
        this.setElementText('es-id-navbar-user-name', displayName);
        this.setElementText('navbar-user-info-name', user?.name ?? null);
        this.setElementText('navbar-user-info-firstname', user?.firstname ?? null);
        this.setElementText('navbar-user-info-email', user?.email ?? null);
        this.setElementText('es-id-navbar-security-service-name', currentUser.securityServiceName ?? null);
        this.updateUserAvatar(user);
        this.applyUserFragments(currentUser);
        document.dispatchEvent(new CustomEvent('uiMeLoaded', {detail: currentUser}));
    }

    applyUiCounters(counters) {
        if (counters == null) {
            return;
        }
        this.setElementText('es-id-navbar-badge-to-sign', counters.nbToSign);
        this.setElementVisibility('es-id-footer-certificat-problem', counters.certificatProblem === true);
        document.dispatchEvent(new CustomEvent('uiCountersLoaded', {detail: counters}));
    }

    applyUiConfig(config) {
        if (config == null) {
            return;
        }
        if (config.globalProperties != null) {
            this.globalProperties = config.globalProperties;
            sessionStorage.setItem('globalProperties', JSON.stringify(config.globalProperties));
        }
        if (config.enableSms != null) {
            sessionStorage.setItem('enableSms', JSON.stringify(config.enableSms));
        }
        if (config.smsRequired != null) {
            sessionStorage.setItem('smsRequired', JSON.stringify(config.smsRequired));
        }
        if (config.applicationEmail != null) {
            this.applicationEmail = config.applicationEmail;
        }
        if (config.maxInactiveInterval != null) {
            this.maxInactiveInterval = config.maxInactiveInterval;
        }
        this.setElementText('es-id-footer-version-app', config.versionApp ?? null);
        if (config.profile != null) {
            this.setElementText('es-id-footer-profile', '(' + config.profile + ')');
        }
        if (config.maxInactiveInterval != null) {
            this.setElementText('timeout-modal-minutes', Math.floor(config.maxInactiveInterval / 60));
        }
        const newVersionLink = document.getElementById('es-id-footer-new-version-link');
        if (newVersionLink != null && config.globalProperties?.newVersion != null) {
            newVersionLink.textContent = 'Nouvelle version disponible : ' + config.globalProperties.newVersion;
            newVersionLink.setAttribute('href', 'https://github.com/EsupPortail/esup-signature/releases/tag/' + config.globalProperties.newVersion);
        }
        document.dispatchEvent(new CustomEvent('uiConfigLoaded', {detail: config}));
    }

    applyAdminUiStatus(status, counters) {
        if (status == null) {
            return;
        }
        const isAlert = status.dssStatus == null || status.dssStatus === true;
        this.setElementText('es-id-admin-side-nb-sessions', status.nbSessions);
        this.setElementText('es-id-admin-index-nb-sessions', status.nbSessions);
        this.toggleStatusClasses(document.getElementById('es-id-admin-side-dss-icon'), isAlert);
        this.toggleStatusClasses(document.getElementById('es-id-admin-side-dss-label'), isAlert, 'text-success', 'text-danger');
        document.getElementById('es-id-admin-index-dss-icon')?.classList.toggle('es-form-dirty-indicator', isAlert);
        const hasCertificatProblem = counters?.certificatProblem === true;
        document.getElementById('es-id-link-admin-space')?.classList.toggle('es-form-dirty-indicator', isAlert || hasCertificatProblem);
        document.dispatchEvent(new CustomEvent('adminUiStatusLoaded', {detail: status}));
    }

    initOpaqueErrorDiagnostics() {
        // Only fixed technical categories enter this in-memory buffer. Known IDs
        // map to categories; never retain raw IDs, text, values, URLs or document contents.
        const events = [];
        let errorEvent = null;
        let attachmentOperation = null;
        const startedAt = performance.now();
        const sourceCategory = source => {
            if (!source) return 'none';
            try {
                const url = new URL(source, window.location.href);
                if (url.protocol === 'blob:') return 'blob';
                if (url.origin === window.location.origin) return 'same-origin';
                return 'external';
            } catch (error) {
                return 'unknown';
            }
        };
        const remember = event => {
            let tag = 'other';
            if (['BUTTON', 'A', 'INPUT', 'SELECT', 'TEXTAREA', 'CANVAS'].includes(event.target?.tagName)) {
                tag = event.target.tagName;
            }
            const entry = [event.type, tag, Math.round(performance.now() - startedAt)];
            if (event.type === 'click') {
                const actions = {
                    'es-id-add-attachment-submit': 'attachment-submit',
                    'es-id-input-group-file03': 'attachment-file',
                    'es-id-attachment-link-input': 'attachment-link',
                    'es-id-send-sign-file-input': 'document-file'
                };
                const control = event.target?.closest?.('button, input, a');
                if (control && Object.hasOwn(actions, control.id)) {
                    entry.push(actions[control.id]);
                } else if (event.target?.closest?.('.js-open-attachment-preview')) {
                    entry.push('attachment-preview');
                }
            }
            if (event.type === 'pagehide' || event.type === 'pageshow') entry.push(event.persisted === true);
            if (event.type === 'visibilitychange') entry.push(document.visibilityState);
            if (events.at(-1)?.[0] === event.type && event.type !== 'click') events.pop();
            events.push(entry);
            if (events.length > 5) events.shift();
        };
        document.addEventListener('click', remember, {capture: true, passive: true});
        document.addEventListener('visibilitychange', remember);
        window.addEventListener('pagehide', remember);
        window.addEventListener('pageshow', remember);
        window.addEventListener('blur', remember);
        window.addEventListener('focus', remember);
        window.addEventListener('resize', remember, {passive: true});
        document.addEventListener('es:attachment-operation', event => {
            if (['start', 'response', 'success', 'failure'].includes(event.detail?.phase)) {
                let status = 0;
                if (event.detail.phase !== 'start' && attachmentOperation) status = attachmentOperation[1];
                if (Number.isInteger(event.detail.status) && event.detail.status >= 100 && event.detail.status <= 599) {
                    status = event.detail.status;
                }
                attachmentOperation = [event.detail.phase, status, Math.round(performance.now() - startedAt)];
            }
        });
        window.addEventListener('unhandledrejection', event => {
            this.reportClientSideError({
                msg: 'Unhandled promise rejection',
                url: this.opaqueErrorDiagnostics().page,
                error: this.stringifyClientError(event.reason),
                lineNumber: null,
                columnNumber: null
            });
        });
        window.addEventListener('error', event => {
            errorEvent = null;
            if (event.message === 'Script error.') {
                errorEvent = {
                    trusted: event.isTrusted === true,
                    source: sourceCategory(event.filename),
                    hasError: event.error != null
                };
            }
        }, {capture: true});
        let browser = 'other';
        const userAgent = navigator.userAgent;
        for (const family of ['CriOS', 'FxiOS', 'Edg', 'Chrome', 'Firefox', 'Version']) {
            const match = userAgent.match(new RegExp(family + '/([0-9]{1,3})\\b'));
            if (match) {
                browser = family + '/' + match[1];
                break;
            }
        }
        this.opaqueErrorDiagnostics = () => {
            let page = 'other';
            if (/^\/user\/signrequests\/\d+\/?$/.test(window.location.pathname)) page = 'signrequest';
            const scripts = {sameOrigin: 0, external: 0, blob: 0};
            for (const script of document.scripts) {
                const category = sourceCategory(script.src);
                if (category === 'same-origin') scripts.sameOrigin++;
                if (category === 'external') scripts.external++;
                if (category === 'blob') scripts.blob++;
            }
            let activeModal = 'none';
            const modal = document.querySelector?.('.modal.show');
            if (modal) {
                activeModal = 'other';
                const modals = {
                    'es-id-attachment': 'attachments',
                    'es-id-esup-attachment-preview-modal': 'attachment-preview',
                    'es-id-add-doc': 'document-add'
                };
                if (Object.hasOwn(modals, modal.id)) activeModal = modals[modal.id];
            }
            const currentErrorEvent = errorEvent;
            errorEvent = null;
            return {
                page,
                browser,
                touch: navigator.maxTouchPoints > 0,
                visibility: document.visibilityState,
                viewport: [window.innerWidth, window.innerHeight],
                visualViewport: window.visualViewport && [
                    Math.round(window.visualViewport.width), Math.round(window.visualViewport.height), window.visualViewport.scale
                ],
                attachmentOperation,
                activeModal,
                focused: document.hasFocus(),
                online: navigator.onLine,
                elapsedMs: Math.round(performance.now() - startedAt),
                events: events.slice(),
                scripts,
                errorEvent: currentErrorEvent
            };
        };
    }

    initListeners() {
        this.initOpaqueErrorDiagnostics();
        document.addEventListener('es:user-settings-saved', () => this.refreshUiFetchData());
        document.addEventListener('es:user-settings-loaded', event => {
            if (document.documentElement.dataset.globalUiReady !== 'true') return;
            this.checkSelectUser(event.detail.root);
            this.checkSlimSelect(event.detail.root);
            this.enableTagColorPickers(event.detail.root);
            this.initTooltips();
        });
        window.onerror = (msg, url, lineNo, columnNo, error) => {
            let clientSideError = {
                msg: typeof msg === 'string' ? msg : msg?.message || String(msg),
                url: url || window.location.href,
                lineNumber: lineNo || null,
                columnNumber: columnNo || null,
                error: this.stringifyClientError(error)
            };
            const diagnostics = window.esResizeObserverDiagnostics;
            const originalMessage = clientSideError.msg;
            if (originalMessage === 'Script error.') {
                const context = this.opaqueErrorDiagnostics();
                clientSideError.msg += ' | OpaqueErrorDiagnostics: ' + JSON.stringify(context);
                clientSideError.url = context.page;
                clientSideError.error = null;
            }
            const traceResizeObserver = originalMessage.startsWith('ResizeObserver loop') && diagnostics;
            if (diagnostics) diagnostics.record?.('error-handler-enter');
            if (traceResizeObserver) {
                clientSideError.msg += ' | ResizeObserverDiagnostics: ' + JSON.stringify(diagnostics());
            }
            this.reportClientSideError(clientSideError);
            return false;
        };

        document.addEventListener('show.bs.modal', function (e) {
            const modal = e.target;
            modal._returnFocusElement = e.relatedTarget || document.activeElement;
        });

        document.addEventListener('shown.bs.modal', function (e) {
            const modal = e.target;
            GlobalUi.focusModalContent(modal);
        });

        document.querySelector('#es-id-shortcuts')
            ?.querySelectorAll('a[role="button"]')
            .forEach(el => {
                el.addEventListener('keydown', e => {
                    if (e.code === 'Space') {
                        e.preventDefault();
                        e.stopPropagation();
                        el.click();
                    }
                });
            });

        document.addEventListener('hidden.bs.modal', function (e) {
            const modal = e.target;
            const returnFocusElement = modal._returnFocusElement;
            delete modal._returnFocusElement;
            if (GlobalUi.isFocusableElementVisible(returnFocusElement) && !returnFocusElement.disabled) {
                window.requestAnimationFrame(() => returnFocusElement.focus({preventScroll: true}));
            }
        });

        document.addEventListener("refreshClickableTd", e => this.refreshClickableTd());
        this.markAsReadButtons.forEach(e => this.listenMarkAsReadButton(e));
        this.markHelpAsReadButtons.forEach(e => this.listenHelpMarkAsReadButton(e));
        document.getElementById('sidebarCollapse')?.addEventListener('click', e => this.toggleSideBarAction());

        document.getElementById("closeUserInfo")?.addEventListener('click', function() {
            document.getElementById("es-id-user-toggle")?.click();
        });
        this.clickableRow.forEach(row => row.addEventListener('click', function(e) {
            if (e.target.closest('.no-row-navigation, .es-participant-step-select, .es-participant-step-select-ui, .ss-main, .ss-content')) {
                return;
            }
            let url = this.closest('tr')?.getAttribute('data-href');
            if (e.ctrlKey || e.metaKey) {
                window.open(url, '_blank');
            } else {
                window.location = url;
            }
        }));
        this.refreshClickableTd();
        this.inputFiles.forEach(input => input.addEventListener('change', e => this.changeFileInputName(e)));
        let offset = 300;

        document.addEventListener('invalid', function(e){
            e.target.classList.add("invalid");
            const firstInvalid = document.querySelector(".invalid");
            window.scrollTo({top: firstInvalid.getBoundingClientRect().top + window.scrollY - offset, behavior: "instant"});
        }, true);

        document.addEventListener('click', e => this.hideMenus(e));

        document.getElementById('returnButton')?.addEventListener('click', function () {
            window.history.back();
        });

        window.addEventListener("resize", (e) => {
            const w = window.innerWidth;
            const h = window.innerHeight;
            const deltaW = w - self.lastWidth;
            const deltaH = h - self.lastHeight;
            if (deltaW === 0 && deltaH === 0) return;
            if(e.target.tagName == null) {
                self.adjustUi();
            }
            self.lastWidth = w;
            self.lastHeight = h;
        });

        const onReady = () => {
            this.onDocumentLoad();
            initRgaaPages();
        };
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', onReady, {once: true});
        } else {
            queueMicrotask(onReady);
        }
        let self = this;
        document.addEventListener('htmx:config:request', event => {
            const ctx = event.detail.ctx;
            if (!ctx.sourceElement.dataset.esWizardStart || (ctx.sourceElement === ctx.target && ctx.target.esWizard)) return;
            // The URL/target is declared by the triggering button; this hook only creates its controller.
            new WizUi(ctx.sourceElement.dataset.esWorkflowId || '', ctx.target, this.csrf, this.maxSize);
        });
        document.querySelectorAll('#es-id-new-self-sign, #es-id-new-fast-sign, #es-id-start-wizard-custom-button, .start-wizard-buttons, .start-form-button, .start-wizard-workflow-button').forEach(button => {
            button.addEventListener('keydown', e => {
                if (e.key === 'Enter' || e.key === ' ') {
                    e.target.click();
                }
            });
        });
        document.querySelectorAll('.start-wizard-workflow-button').forEach(button => {
            button.querySelector(':scope > button')?.addEventListener('click', e => {
                e.stopPropagation();
                e.preventDefault();
            });
        });
        document.querySelectorAll('.toggle-mini-menu').forEach(button => {
            button.addEventListener('click', e => e.stopPropagation());
        });
        document.querySelectorAll('.prevent').forEach(button => {
            button.addEventListener('click', e => {
                e.preventDefault();
                e.stopPropagation();
            });
        });
        document.querySelectorAll('.workflow-delete-button').forEach(button => {
            button.addEventListener('click', e => {
                e.preventDefault();
                e.stopPropagation();
                const form = document.getElementById('deleteWorkflow_' + button.dataset.id);
                if (form != null && form.dispatchEvent(new Event('submit', {bubbles: true, cancelable: true}))) {
                    HTMLFormElement.prototype.submit.call(form);
                }
            });
        });
        document.querySelectorAll('.workflow-update-button').forEach(button => {
            button.addEventListener('click', e => {
                e.preventDefault();
                e.stopPropagation();
                location.href = '/user/workflows/' + button.dataset.id;
            });
        });
        document.getElementById('es-id-user-toggle')?.addEventListener('click', e => e.stopPropagation());
        this.bindKeyboardKeys();
    }

    initTooltips() {
        initTooltips();
    }

    checkBrowser() {
        let ua = window.navigator.userAgent;
        let msie = ua.indexOf("MSIE ");
        let isIE = /*@cc_on!@*/false || !!document.documentMode;
        if (isIE || msie > 0) {
            document.body.innerHTML = "";
            alert("Votre navigateur n'est pas compatible");
            window.location.href="https://www.google.com/intl/fr_fr/chrome/";
        }
    }

    checkOS() {
        let userAgent = window.navigator.userAgent,
            platform = window.navigator?.userAgentData?.platform || window.navigator.platform,
            macosPlatforms = ['Macintosh', 'MacIntel', 'MacPPC', 'Mac68K'],
            windowsPlatforms = ['Win32', 'Win64', 'Windows', 'WinCE'],
            iosPlatforms = ['iPhone', 'iPad', 'iPod'],
            os = null;

        if (macosPlatforms.indexOf(platform) !== -1) {
            os = 'Mac OS';
        } else if (iosPlatforms.indexOf(platform) !== -1) {
            os = 'iOS';
        } else if (windowsPlatforms.indexOf(platform) !== -1) {
            os = 'Windows';
        } else if (/Android/.test(userAgent)) {
            os = 'Android';
        } else if (/Linux/.test(platform)) {
            os = 'Linux';
        }
        console.info("detected os : " + os);
        return os;
    }

    checkCurrentPage() {
        let url = window.location.pathname;
        if(!url.match("/user/signrequests/+[\\w\\W]+")) {
            this.resetMode();
        }
    }

    listenHelpMarkAsReadButton(btn) {
        console.debug("debug - " + "listen to" + btn);
        btn.addEventListener('click', e => this.markHelpAsRead(e));
    }

    async markHelpAsRead(e) {
        let id = e.target.id.split('_')[1];
        console.info("mark help as read message " + id);
        try {
            const response = await fetch('/user/users/mark-help-as-read/' + id, {
                method: 'POST',
                headers: {
                    [document.querySelector('meta[name="_csrf_header"]').content]: document.querySelector('meta[name="_csrf"]').content,
                    'X-Requested-With': 'XMLHttpRequest'
                }
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
        } catch (error) {
            console.debug('Unable to mark message as read', error);
        }
    }

    listenMarkAsReadButton(btn) {
        console.debug("debug - " + "listen to" + btn);
        btn.addEventListener('click', e => this.markAsRead(e));
    }

    async markAsRead(e) {
        let id = e.currentTarget.id.split('_')[1];
        console.info("mark as read message " + id);
        try {
            const response = await fetch('/user/users/mark-as-read/' + id, {
                method: 'POST',
                headers: {
                    [document.querySelector('meta[name="_csrf_header"]').content]: document.querySelector('meta[name="_csrf"]').content,
                    'X-Requested-With': 'XMLHttpRequest'
                }
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
        } catch (error) {
            console.debug('Unable to mark message as read', error);
        }
    }

    hideMenus(event) {
        document.querySelectorAll("div[id^='menu-']").forEach(menu => {
            if (menu.classList.contains('collapse') && menu.classList.contains('show')
                && !event.target.classList.contains('toggle-mini-menu')) {
                const id = menu.id.split('-')[1];
                document.getElementById('menu-toggle_' + id)?.click();
            }
        });
        const container = document.getElementById('es-id-user-infos');
        if (container?.classList.contains('collapse') && container.classList.contains('show')
            && !container.contains(event.target)) {
            bootstrap.Collapse.getOrCreateInstance(container, {toggle: false}).hide();
        }
    }

    resetMode() {
        localStorage.setItem('mode', 'sign');
    }

    adjustUi() {
        if (window.innerWidth < 992) {
            console.info("auto adjust : hide");
        } else {
            console.debug("debug - " + "auto adjust : display");
            let url = window.location.pathname;
            if(!url.match("/user/users+[\\w\\W]+")
                && !url.match("/user/users")
                && !url.match("/admin")
                && !url.match("/admin/+[\\w\\W]+")
                && !url.match("/manager/+[\\w\\W]+")
                && !url.match("^/user$")
                && !url.match("^/user/$")
                && !url.match("^/user/signrequests$")
                && !url.match("/user/signrequests/+[\\w\\W]+")
                && !url.match("^/otp/signrequests$")
                && !url.match("/otp/signrequests/+[\\w\\W]+")
                && !url.match("^/user/signbooks$")
                && !url.match("/user/signbooks/+[\\w\\W]+")) {
                console.info("auto display side bar : show");
                this.disableSideBarButton();
            }
            if(url.match("^/user/workflows/+[\\w\\W]+")
                || url.match("^/user/signbooks$")
                || url.match("^/user/signbooks/$")
                || url.match("/user/signbooks/+[\\w\\W]+")
                || url.match("^/user/signrequests$")
                || url.match("^/user/signrequests/$")
                || url.match("/user/signrequests/+[\\w\\W]+")
                || url.match("^/otp/signrequests$")
                || url.match("^/otp/signrequests/$")
                || url.match("/otp/signrequests/+[\\w\\W]+")) {
                console.info("auto display side bar : hide");
                this.disableSideBarButton();
            }
        }
    }

    disableSideBarButton() {
        console.debug("debug - " + "disable side button");
        const button = document.getElementById('sidebarCollapse');
        if (button != null) {
            button.disabled = true;
            button.classList.add('d-none');
        }
        document.getElementById('returnButton')?.classList.remove('d-none');
    }

    changeFileInputName(e) {
        let inputFile = e.target;
        let fileName = inputFile.files[0].name;
        for (const label of inputFile.labels) {
            label.textContent = fileName;
        }
        console.info("change name to " + fileName);
    }

    initSideBar() {
        console.info("init side bar : " + this.sideBarStatus);
        if(this.sideBarStatus == null) {
            localStorage.setItem('sideBarStatus', 'on');
            this.sideBarStatus = localStorage.getItem('sideBarStatus');
        }
    }

    initSignButtons() {
        const expandLabel = document.querySelector('meta[name="esup-sign-buttons-expand-label"]')?.content;
        const collapseLabel = document.querySelector('meta[name="esup-sign-buttons-collapse-label"]')?.content;
        if (expandLabel == null || collapseLabel == null) {
            return;
        }

        const expanded = localStorage.getItem('signButtonsExpanded') === 'true';
        document.querySelectorAll('.es-sign-buttons').forEach((signButtons, index) => {
            if (signButtons.dataset.alwaysExpanded === 'true') return;
            if (signButtons.querySelector('.es-sign-buttons-toggle') != null) {
                return;
            }

            if (!signButtons.id) {
                signButtons.id = `es-id-sign-buttons-${index + 1}`;
            }

            signButtons.querySelectorAll('.btn').forEach(action => {
                const label = action.getAttribute('aria-label') ?? action.getAttribute('title');
                if (label == null || label.trim() === '') {
                    return;
                }
                action.dataset.esSignButtonTitle = action.getAttribute('title') ?? '';
                action.dataset.esSignButtonTooltip = action.getAttribute('data-ui-tooltip') ?? '';
                if (!action.hasAttribute('aria-label')) {
                    action.setAttribute('aria-label', label);
                }
                if (action.querySelector('.es-sign-button-label') == null) {
                    const actionLabel = document.createElement('span');
                    actionLabel.className = 'es-sign-button-label';
                    actionLabel.textContent = label;
                    action.append(actionLabel);
                }
            });

            const toggleButton = document.createElement('button');
            toggleButton.type = 'button';
            toggleButton.className = 'es-sign-buttons-toggle btn es-btn-transparent text-dark';
            toggleButton.dataset.expandLabel = expandLabel;
            toggleButton.dataset.collapseLabel = collapseLabel;
            toggleButton.setAttribute('aria-controls', signButtons.id);
            const toggleIcon = document.createElement('i');
            toggleIcon.className = 'fi fi-rr-angle-small-left';
            toggleIcon.setAttribute('aria-hidden', 'true');
            const toggleLabel = document.createElement('span');
            toggleLabel.className = 'es-sign-button-label';
            toggleButton.append(toggleIcon, toggleLabel);

            const firstChild = signButtons.firstElementChild;
            if (firstChild?.matches('ul')) {
                const listItem = document.createElement('li');
                listItem.append(toggleButton);
                firstChild.prepend(listItem);
            } else if (firstChild?.matches('.d-flex.flex-column')) {
                firstChild.prepend(toggleButton);
            } else {
                signButtons.prepend(toggleButton);
            }

            const applyState = isExpanded => {
                const toggleLabel = isExpanded ? collapseLabel : expandLabel;
                const icon = toggleButton.querySelector('i');
                signButtons.classList.toggle('es-sign-buttons-expanded', isExpanded);
                toggleButton.setAttribute('aria-expanded', String(isExpanded));
                toggleButton.setAttribute('aria-label', toggleLabel);
                toggleButton.querySelector('.es-sign-button-label').textContent = toggleLabel;
                icon.classList.toggle('fi-rr-angle-small-left', !isExpanded);
                icon.classList.toggle('fi-rr-angle-small-right', isExpanded);

                signButtons.querySelectorAll('.btn').forEach(action => {
                    if (isExpanded) {
                        action.removeAttribute('title');
                        action.setAttribute('data-ui-tooltip', 'false');
                    } else {
                        const title = action === toggleButton ? expandLabel : action.dataset.esSignButtonTitle;
                        const tooltipSetting = action.dataset.esSignButtonTooltip;
                        if (title) {
                            action.setAttribute('title', title);
                        }
                        if (tooltipSetting) {
                            action.setAttribute('data-ui-tooltip', tooltipSetting);
                        } else {
                            action.removeAttribute('data-ui-tooltip');
                        }
                    }
                });
            };

            applyState(expanded);
            toggleButton.addEventListener('click', () => {
                const isExpanded = !signButtons.classList.contains('es-sign-buttons-expanded');
                localStorage.setItem('signButtonsExpanded', String(isExpanded));
                applyState(isExpanded);
            });
        });
    }

    toggleSideBarAction() {
        console.info("toggle side bar");
        this.sideBarStatus = localStorage.getItem('sideBarStatus');

        if(this.sideBarStatus === 'on') {
            localStorage.setItem('sideBarStatus', 'off');
            this.sideBarStatus = 'off';
        } else {
            localStorage.setItem('sideBarStatus', 'on');
            this.sideBarStatus = 'on';
        }
    }

    checkSelectUser(root = document) {
        let csrf = this.csrf;
        root.querySelectorAll("select").forEach(element => {
            if (element.slimSelect || element.slim) return;
            if(element.classList.contains("auto-select-users")) {
                let selectId = element.getAttribute('id');
                console.info("auto enable select-user for : " + selectId);
                let limit = null;
                if (element.getAttribute("maxLength") != null) {
                    limit = parseInt(element.getAttribute("maxLength"));
                }
                new SelectUser(selectId, limit, element.getAttribute('data-signrequest-id'), csrf);
            }
        });
    }

    checkSlimSelect(root = document) {
        root.querySelectorAll('select[data-field="otp-methods"]').forEach(initOtpMethods);
        root.querySelectorAll("select[class='es-slim-select']").forEach(element => {
            if (element.slimSelect || element.slim) return;
            let selectName = element.getAttribute('id');
            console.info("auto enable slim-select for : " + selectName);
            createSlimSelect({
                select: '#' + selectName,
            });
        })

        root.querySelectorAll(".intl-phone").forEach(element => {
            intlTelInput(element, {
                allowedNumberTypes: ["FIXED_LINE", "MOBILE"],
                strictMode: true,
                separateDialCode: false,
                numberDisplayFormat: "NATIONAL",
                countryOrder: ["fr"],
                initialCountry: "fr",
                customPlaceholder: (selectedCountryPlaceholder, selectedCountryData) => "Saisir un numéro",
                uiTranslations: {searchPlaceholder: "Rechercher"},
            });
        });

        root.querySelectorAll(".es-slim-select-filter").forEach(element => {
            let selectName = element.getAttribute('id');
            console.info("auto enable slim-select-filter for : " + selectName);
            const select = element;
            createSlimSelect({
                select: '#' + selectName,
                settings: {
                    placeholderText: element.getAttribute('data-placeholder'),
                    closeOnSelect: true,
                },
                events: {
                    searchFilter: (option, search) => {
                        return option.text.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, "").indexOf(search.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, "")) !== -1
                    }
                }
            });
            select.classList.remove("spinner-border");
        })

        root.querySelectorAll(".slim-select-filter-search").forEach(element => {
            let selectName = element.getAttribute('id');
            let url = element.getAttribute('es-search-url');
            let placeholderText = element.getAttribute('es-search-text');
            let addable = null;
            if(element.getAttribute('es-search-addable') === "true") {
                addable = function (value) {
                    return value
                };
            }
            console.info("auto enable slim-select-filter-search for : " + selectName);
            const select = element;
            createSlimSelect({
                select: '#' + selectName,
                settings: {
                    placeholderText: placeholderText,
                    searchHighlight: false,
                    closeOnSelect: true,
                    maxValuesShown: 40,
                },
                events: {
                    addable: addable,
                    searchFilter: (option, search) => {
                        return true;
                    },
                    search: async (search, selected, catalog) => {
                        if (search === '') {
                            return catalog;
                        }
                        if (search.length < 3) {
                            throw globalThis.esupMessage('selectUser.minimumSearch');
                        }
                        let json;
                        try {
                            const params = new URLSearchParams({searchString: search});
                            const response = await fetch(url + '?' + params, {
                                headers: {Accept: 'application/json'}
                            });
                            if (!response.ok) throw new Error(`HTTP ${response.status}`);
                            json = await response.json();
                        } catch (error) {
                            throw globalThis.esupMessage('selectUser.searching');
                        }
                        const data = json.map(value => ({text: value, value}));
                        if (data.length === 0) throw globalThis.esupMessage('common.search.noResult');
                        return data;
                    }
                }
            });
            element.slim.render.content.main.querySelectorAll('.ss-search > input').forEach(input => {
                input.addEventListener('click', e => e.stopPropagation());
            });
            select.classList.remove("spinner-border");
        })

        root.querySelectorAll("select.es-slim-select-tags").forEach(element => {
            if (element.slimSelect || element.slim) return;
            const slim = initSelectTags(element);
            for (const control of [element, slim.render.main.main]) {
                for (const type of ['click', 'mousedown', 'mouseup', 'keydown']) {
                    control.addEventListener(type, event => event.stopPropagation());
                }
            }
        });

        root.querySelectorAll("select.es-slim-select-simple").forEach(element => {
            if (element.slimSelect || element.slim) return;
            let selectName = element.getAttribute('id');
            console.info("auto enable slim-select-simple for : " + selectName);
            let allowDeselect = Boolean(element.getAttribute('data-allow-deselect'));
            const selectElement = document.getElementById(selectName);
            if (element.classList.contains('es-sign-level-select')) {
                initSignLevelSelect(element);
                return;
            }
            const optionData = selectElement != null ? Array.from(selectElement.options).map(option => ({
                text: option.text,
                value: option.value,
                html: option.dataset.html || option.text,
                selected: option.selected || false,
                disabled: option.disabled || false,
                placeholder: option.dataset.placeholder === 'true'
            })) : [];
            createSlimSelect({
                select: '#' + selectName,
                data: optionData.some(option => option.html !== option.text) ? optionData : undefined,
                settings: {
                    showSearch: false,
                    searchHighlight: false,
                    allowDeselect: allowDeselect.valueOf(),
                    placeholderText: element.getAttribute('data-placeholder'),
                    closeOnSelect: true,
                },
            });
            for (const control of [element, element.slim.render.main.main]) {
                for (const type of ['click', 'mousedown', 'mouseup', 'keydown']) {
                    control.addEventListener(type, e => e.stopPropagation());
                }
            }
        });
    }

    enableTagColorPickers(root = document) {
        root.querySelectorAll('.tag-color').forEach(initTagColorPicker);
    }

    async onDocumentLoad() {
        console.info("global on load");
        await this.refreshUiFetchData();
        this.checkSelectUser();
        this.checkSlimSelect();
        this.enableTagColorPickers();
        this.adjustUi();
        this.sessionTimeout();
        await initRichTextEditors();
        document.documentElement.dataset.globalUiReady = 'true';
        document.dispatchEvent(new CustomEvent('globalUiReady'));
    }

    getSharedSessionExpiresAt() {
        const rawValue = window.localStorage.getItem(GlobalUi.sessionExpiresAtStorageKey);
        if (rawValue == null) {
            return null;
        }
        const expiresAt = Number.parseInt(rawValue, 10);
        return Number.isFinite(expiresAt) ? expiresAt : null;
    }

    updateSharedSessionExpiration() {
        const expiresAt = Date.now() + (this.maxInactiveInterval * 1000);
        window.localStorage.setItem(GlobalUi.sessionExpiresAtStorageKey, String(expiresAt));
        return expiresAt;
    }

    clearSessionTimeoutTimer() {
        if (this.sessionTimeoutId != null) {
            window.clearTimeout(this.sessionTimeoutId);
            this.sessionTimeoutId = null;
        }
    }

    bindSessionTimeoutStorageListener() {
        if (this.sessionTimeoutStorageListener != null) {
            return;
        }
        this.sessionTimeoutStorageListener = event => {
            if (event.storageArea !== window.localStorage) {
                return;
            }
            if (event.key === GlobalUi.sessionExpiresAtStorageKey) {
                this.scheduleSessionTimeoutFromSharedExpiration();
            }
            if (event.key === GlobalUi.sessionTimedOutAtStorageKey && event.newValue != null) {
                this.showSessionTimeoutModal();
            }
        };
        window.addEventListener('storage', this.sessionTimeoutStorageListener);
    }

    scheduleSessionTimeoutFromSharedExpiration() {
        this.clearSessionTimeoutTimer();
        if (this.sessionTimeoutTriggered) {
            return;
        }
        const expiresAt = this.getSharedSessionExpiresAt();
        if (expiresAt == null) {
            return;
        }
        const remainingMs = expiresAt - Date.now();
        if (remainingMs <= 0) {
            this.triggerSessionTimeout(true);
            return;
        }
        this.sessionTimeoutId = window.setTimeout(() => {
            this.triggerSessionTimeout(true);
        }, remainingMs);
    }

    showSessionTimeoutModal() {
        if (this.sessionTimeoutTriggered) {
            return false;
        }
        this.sessionTimeoutTriggered = true;
        this.clearSessionTimeoutTimer();
        document.dispatchEvent(new CustomEvent('esup-session-timeout'));
        const modal = document.getElementById('es-id-timeout-modal');
        if (modal) bootstrap.Modal.getOrCreateInstance(modal).show();
        return true;
    }

    async triggerSessionTimeout(shouldBroadcast = true) {
        if (!this.showSessionTimeoutModal()) {
            return;
        }
        if (shouldBroadcast) {
            window.localStorage.setItem(GlobalUi.sessionTimedOutAtStorageKey, String(Date.now()));
        }
        try {
            const response = await fetch('/ws-secure/timeout-logout', {
                method: 'POST',
                headers: this.getCsrfHeaders(),
                credentials: 'same-origin'
            });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
        } catch (error) {
            console.debug('Unable to force local logout on session timeout', error);
        }
    }

    sessionTimeout() {
        if (this.maxInactiveInterval == null || this.maxInactiveInterval <= 0) {
            return;
        }
        const timeoutModal = document.getElementById('es-id-timeout-modal');
        if (timeoutModal == null) {
            return;
        }

        this.sessionTimeoutTriggered = false;
        this.bindSessionTimeoutStorageListener();
        this.updateSharedSessionExpiration();
        this.scheduleSessionTimeoutFromSharedExpiration();

        this.sessionTimeoutAbortController?.abort();
        this.sessionTimeoutAbortController = new AbortController();
        timeoutModal.addEventListener('hidden.bs.modal', () => {
            window.location.href = '/logged-out';
        }, {signal: this.sessionTimeoutAbortController.signal});
    }

    bindKeyboardKeys() {
        window.addEventListener('keydown', function(event) {
            console.info('push ' + event.key + ' key');
            if (event.ctrlKey || event.metaKey) {
                switch (event.key.toLowerCase()) {
                    case 's':
                        event.preventDefault();
                        let saveButton = document.getElementById("saveButton");
                        if(saveButton) {
                            saveButton.click();
                        }
                        break;
                }
                switch (event.key) {
                    case 'Enter':
                        event.preventDefault();
                        let signLaunchButton = document.getElementById("es-id-signature-panel-submit");
                        if(signLaunchButton && !document.querySelector(".bootbox-alert")) {
                            signLaunchButton.click();
                        }
                        break;
                }
            } else {
                if(event.key === 'Enter' && event.target.nodeName !== "TEXTAREA") {
                    let saveCommentButton = document.getElementById("es-id-save-comment-button");
                    if(saveCommentButton && document.getElementById("es-id-postit-comment")?.value !== '') {
                        saveCommentButton.click();
                    }
                }
                if(event.key === 'Escape') {
                    let hideCommentButton = document.getElementById("es-id-hide-comment-button");
                    if(hideCommentButton) {
                        hideCommentButton.click();
                    }
                }
            }
        });
    }

    refreshClickableTd() {
        this.clickableTd = document.querySelectorAll(".es-clickable-td");
        this.clickableTdController?.abort();
        this.clickableTdController = new AbortController();
        this.clickableTd.forEach(cell => cell.addEventListener('click', function(e) {
            let test = document.querySelector(".card.show") != null;

            if (!test) {
                if (e.target.closest('.no-row-navigation, .es-participant-step-select, .es-participant-step-select-ui, .ss-main, .ss-content')) {
                    return;
                }
                let url = this.closest('tr')?.getAttribute('data-href');
                if (e.ctrlKey || e.metaKey) {
                    window.open(url, '_blank');
                } else {
                    window.location = url;
                }
            }
        }, {signal: this.clickableTdController.signal}));
    }
}

document.addEventListener('htmx:config:request', event => {
    const ctx = event.detail.ctx;
    if (ctx.sourceElement.id !== 'es-id-ui-fragments-cache') return;
    ctx.globalUi = ctx.sourceElement.esGlobalUi;
    ctx.uiRefresh = ctx.sourceElement.esUiRefresh;
});
document.addEventListener('htmx:after:swap', event => {
    initRgaaPages();
    const ctx = event.detail.ctx;
    if (!ctx.globalUi || !ctx.response?.raw.ok || ctx.error) return;
    if (ctx.uiApplied) return;
    ctx.uiApplied = true;
    try {
        const source = ctx.target.querySelector('[data-ui-bootstrap]');
        if (!source) throw new Error('Invalid UI fragment');
        const uiData = JSON.parse(source.dataset.uiBootstrap);
        if (uiData.currentUser != null) {
            uiData.currentUser.fragments = Object.fromEntries(Array.from(source.querySelectorAll('template[data-ui-target]'),
                template => [template.dataset.uiTarget, template.innerHTML]));
        }
        ctx.target.replaceChildren();
        ctx.globalUi.applyUiData(uiData);
    } catch (error) { ctx.error = error; }
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    if (ctx.uiRefresh) {
        if (!ctx.response?.raw.ok || ctx.error) console.debug('Unable to refresh UI data', ctx.error);
        ctx.uiRefresh();
    }
});
