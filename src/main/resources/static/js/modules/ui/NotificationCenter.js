import {cloneTemplate} from "../utils/DomTemplates.js?version=@resource.version@";
import {Message} from "../../prototypes/Message.js?version=@resource.version@";

export default class NotificationCenter {

    constructor(message) {
        if (NotificationCenter.instance != null) {
            const normalizedMessage = NotificationCenter.instance.normalizeMessage(message);
            if (normalizedMessage != null) {
                NotificationCenter.instance.launch(normalizedMessage);
            }
            return NotificationCenter.instance;
        }

        this.notificationBackdrop = document.querySelector("#toast-backdrop, #notification-backdrop");
        this.inlineSnackbar = this.getInlineSnackbar();
        this.activeNotification = null;
        this.activeTimer = null;
        this.progressTimer = null;
        this.isBound = false;
        this.initialMessage = this.normalizeMessage(message);
        NotificationCenter.instance = this;
        this.init();
    }

    static getInstance() {
        if (NotificationCenter.instance == null) {
            new NotificationCenter();
        }
        return NotificationCenter.instance;
    }

    static show(message) {
        return NotificationCenter.getInstance().launch(message);
    }

    static showSnackbar(text, type = "info", options = {}) {
        return NotificationCenter.show({type, text, ...options});
    }

    init() {
        const initialize = () => {
            this.inlineSnackbar = this.getInlineSnackbar();
            this.bindListeners();
            this.displayNewsMessages();
            if (this.initialMessage != null) {
                const message = this.initialMessage;
                this.initialMessage = null;
                this.launch(message);
            }
        };
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', initialize, {once: true});
        } else {
            initialize();
        }
    }

    bindListeners() {
        if (this.isBound) return;
        this.isBound = true;
        document.addEventListener('click', event => {
            const dismiss = event.target.closest("[data-es-dismiss='notification'], [data-bs-dismiss='toast']");
            if (!dismiss) return;
            const notification = dismiss.closest('.es-notification, .es-toast');
            if (notification) this.hideElement(notification);
            else this.hideInlineSnackbar();
        });
        this.notificationBackdrop?.addEventListener('click', () => {
            if (this.notificationBackdrop.classList.contains('es-backdrop')) this.hideCurrentNotification();
        });
        document.addEventListener('esup:notify', event => this.launch(event.detail));
        window.esupNotification = this;
        window.esupToast = this;
        window.showNotification = message => NotificationCenter.show(message);
        window.showSnackbar = (text, type = 'info', options = {}) => NotificationCenter.showSnackbar(text, type, options);
    }

    getInlineSnackbar() {
        return document.querySelector("#es-id-snackbar, .es-notification--snackbar");
    }

    getPanelSelector() {
        return ".es-notification--panel, .es-toast";
    }

    normalizeMessage(message) {
        if (message == null || message === "" || message === "null") {
            return null;
        }

        if (message instanceof Message) {
            return message;
        }

        if (typeof message === "string") {
            return new Message({
                type: "info",
                text: message
            });
        }

        return new Message(message);
    }

    displayNewsMessages() {
        const messages = Array.from(document.querySelectorAll('[data-es-news-message]'));
        const showNext = () => {
            const source = messages.shift();
            if (!source) {
                return;
            }
            const title = document.getElementById(source.id.replace('news-message-', 'news-message-title-'));
            const content = document.getElementById(source.id.replace('news-message-', 'news-message-content-'));
            const button = document.getElementById(source.id.replace('es-id-news-message-', 'markAsReadButton_'));
            esupDialog.dialog({
                dialogType: 'info',
                className: 'es-modal-news',
                title: document.createTextNode(title.textContent.trim()),
                message: content,
                buttons: {
                    confirm: {element: button, className: 'btn-primary'}
                },
                onHidden: showNext
            });
            source.remove();
        };
        showNext();
    }

    launch(message) {
        const normalizedMessage = this.normalizeMessage(message);
        if (normalizedMessage == null || normalizedMessage.text == null || normalizedMessage.text === "") {
            return null;
        }

        if ((this.inlineSnackbar ?? this.getInlineSnackbar()) == null && document.readyState === "loading") {
            this.initialMessage = normalizedMessage;
            return null;
        }

        console.info("display notification : " + normalizedMessage.type + " " + normalizedMessage.text);
        this.hideAll();

        if (["custom", "help"].includes(normalizedMessage.type)) {
            return this.launchPanel(normalizedMessage);
        }

        return this.launchInlineSnackbar(normalizedMessage);
    }

    launchPanel(message) {
        const panel = document.querySelector("[data-es-notification-kind='" + message.type + "'], #toast-" + message.type);
        const panelMessage = panel?.querySelector("#message-" + message.type);
        if (panel == null || panelMessage == null) {
            return this.launchInlineSnackbar(message);
        }

        if (message.type === "custom") {
            const details = cloneTemplate('es-id-notification-details-template');
            details.querySelector('pre').textContent = message.text;
            panelMessage.replaceChildren(details);
        } else {
            panelMessage.innerHTML = message.text;
        }

        this.showElement(panel);
        return panel;
    }

    launchInlineSnackbar(message) {
        const snackbar = this.inlineSnackbar ?? this.getInlineSnackbar();
        if (snackbar == null) {
            return null;
        }

        snackbar.innerHTML = message.text;
        snackbar.classList.remove(...this.getSnackbarStateClasses());
        snackbar.classList.add("show", ...this.getSnackbarVariantClasses(message.type));
        snackbar.setAttribute("aria-hidden", "false");

        this.activeNotification = snackbar;

        const explicitDelay = Number.parseInt(message.delay, 10);
        const delay = Number.isFinite(explicitDelay)
            ? explicitDelay
            : this.getDelay(snackbar, this.getDefaultDelay(message.type));
        if (delay > 0) {
            this.activeTimer = window.setTimeout(() => {
                this.hideInlineSnackbar();
            }, delay);
        }

        return snackbar;
    }

    getSnackbarStateClasses() {
        return [
            "snackbar-error",
            "snackbar-warning",
            "snackbar-success",
            "snackbar-info",
            "snackbar-custom",
            "is-error",
            "is-warning",
            "is-success",
            "is-info",
            "is-custom"
        ];
    }

    getSnackbarVariantClasses(type) {
        switch (type) {
            case "error":
                return ["snackbar-error", "is-error"];
            case "warn":
                return ["snackbar-warning", "is-warning"];
            case "success":
                return ["snackbar-success", "is-success"];
            case "custom":
                return ["snackbar-custom", "is-custom"];
            case "info":
            default:
                return ["snackbar-info", "is-info"];
        }
    }

    getDefaultDelay(type) {
        switch (type) {
            case "error":
                return 4000;
            case "warn":
                return 10000;
            case "success":
                return 2000;
            case "info":
            default:
                return 3000;
        }
    }

    getDelay(element, fallback = 0) {
        const rawDelay = element.getAttribute("data-es-delay") ?? element.getAttribute("data-bs-delay");
        const delay = Number.parseInt(rawDelay, 10);
        return Number.isFinite(delay) ? delay : fallback;
    }

    showElement(element) {
        if (element == null) {
            return;
        }

        const delay = this.getDelay(element);
        const withBackdrop = element.getAttribute("data-es-backdrop") === "true";
        element.classList.add('show');
        element.setAttribute('aria-hidden', 'false');
        element.style.zIndex = '10000';

        this.activeNotification = element;

        if (withBackdrop) {
            this.showBackdrop();
        }

        this.setUpProgressBar(element, delay);

        if (delay > 0 && delay < 999999999) {
            this.activeTimer = window.setTimeout(() => {
                this.hideElement(element);
            }, delay);
        }
    }

    showBackdrop() {
        this.notificationBackdrop?.classList.add('es-backdrop');
    }

    hideBackdrop() {
        this.notificationBackdrop?.classList.remove('es-backdrop');
    }

    isInlineSnackbarElement(element) {
        const snackbar = this.inlineSnackbar ?? this.getInlineSnackbar();
        return element != null && snackbar != null && (element === snackbar || element.classList?.contains("es-notification--snackbar"));
    }

    hideCurrentNotification() {
        if (this.activeNotification == null) {
            return;
        }

        if (this.isInlineSnackbarElement(this.activeNotification)) {
            this.hideInlineSnackbar();
            return;
        }

        this.hideElement(this.activeNotification);
    }

    hideAll() {
        this.clearTimers();
        this.hideInlineSnackbar(false);
        document.querySelectorAll(this.getPanelSelector()).forEach(element => {
            element.classList.remove('show');
            element.setAttribute('aria-hidden', 'true');
            element.style.zIndex = '-1';
            element.querySelectorAll('progress').forEach(progress => progress.value = 0);
        });
        this.hideBackdrop();
        this.activeNotification = null;
    }

    hideElement(element) {
        if (element == null) {
            return;
        }

        this.clearTimers();
        element.classList.remove('show');
        element.setAttribute('aria-hidden', 'true');
        element.style.zIndex = '-1';
        element.querySelectorAll('progress').forEach(progress => progress.value = 0);
        this.hideBackdrop();
        if (this.activeNotification === element) {
            this.activeNotification = null;
        }
    }

    hideInlineSnackbar(clearState = true) {
        const snackbar = this.inlineSnackbar ?? this.getInlineSnackbar();
        if (snackbar == null) {
            return;
        }

        snackbar.classList.remove("show", ...this.getSnackbarStateClasses());
        snackbar.setAttribute("aria-hidden", "true");

        if (clearState && this.activeNotification === snackbar) {
            this.clearTimers();
            this.activeNotification = null;
        }
    }

    clearTimers() {
        if (this.activeTimer != null) {
            window.clearTimeout(this.activeTimer);
            this.activeTimer = null;
        }
        if (this.progressTimer != null) {
            window.clearInterval(this.progressTimer);
            this.progressTimer = null;
        }
    }

    setUpProgressBar(element, delay) {
        const progressBar = element.querySelector("progress");
        if (progressBar == null) {
            return;
        }

        if (!Number.isFinite(delay) || delay <= 0 || delay >= 999999999) {
            progressBar.max = 1;
            progressBar.value = 0;
            return;
        }

        const startedAt = Date.now();
        progressBar.max = delay;
        progressBar.value = delay;

        this.progressTimer = window.setInterval(() => {
            const remaining = Math.max(delay - (Date.now() - startedAt), 0);
            progressBar.value = remaining;
            if (remaining === 0 && this.progressTimer != null) {
                window.clearInterval(this.progressTimer);
                this.progressTimer = null;
            }
        }, 50);
    }

}

NotificationCenter.instance = null;


