(() => {
    const message = key => globalThis.esupMessage(key);
    const appearances = {
        info: ['info', 'info', 'dialog.title.info'],
        confirm: ['primary', 'interrogation', 'dialog.title.confirm'],
        warning: ['warning', 'exclamation', 'dialog.title.warning'],
        error: ['danger', 'circle-xmark', 'dialog.title.error'],
        success: ['success', 'check-circle', 'dialog.title.success'],
        delete: ['danger', 'trash', 'common.action.delete'],
        password: ['primary', 'lock', 'client.flow.passwordTitle'],
        progress: ['info', 'hourglass-end', 'dialog.title.progress'],
        restore: ['primary', 'refresh', 'dialog.action.restore']
    };
    let count = 0;

    function element(tag, className, id) {
        const node = document.createElement(tag);
        node.className = className;
        if (id) {
            node.id = id;
        }
        return node;
    }

    function appendContent(target, content) {
        if (content instanceof Node) {
            target.append(content);
        } else if (content != null) {
            const template = document.createElement('template');
            template.innerHTML = content;
            target.append(template.content);
        }
    }

    function open(options, kind = 'dialog') {
        if (typeof options === 'string' || options instanceof Node) {
            options = {message: options};
        }
        let type = options.dialogType;
        if (!type) {
            type = 'info';
            if (kind === 'confirm') {
                type = 'confirm';
            } else if (kind === 'prompt') {
                type = 'password';
            }
        }
        let variant = options.variant || 'message';
        if (!options.variant && (kind === 'prompt' || (kind === 'dialog' && ['password', 'confirm', 'delete', 'restore'].includes(type)))) {
            variant = 'action';
        }
        const [color, iconName, titleKey] = appearances[type];
        const id = options.id || 'es-modal-' + ++count;
        const modal = element('div', 'bootbox modal fade bootbox-' + kind, id);
        modal.classList.add('es-modal-' + variant);
        if (options.className) {
            modal.classList.add(...options.className.split(' ').filter(Boolean));
        }
        modal.tabIndex = -1;
        const titleId = options.titleId || id + '-title';
        modal.setAttribute('aria-labelledby', titleId);
        const dialog = element('div', 'modal-dialog modal-dialog-scrollable', id + '-dialog');
        if (['lg', 'large'].includes(options.size)) {
            dialog.classList.add('modal-lg');
        } else if (['sm', 'small'].includes(options.size)) {
            dialog.classList.add('modal-sm');
        } else if (['xl', 'extra-large'].includes(options.size)) {
            dialog.classList.add('modal-xl');
        }
        const content = element('div', 'modal-content', id + '-content');
        const body = element('div', 'modal-body', id + '-body');
        const bodyContent = element('div', 'bootbox-body text-body-secondary text-break', id + '-message');
        const title = element('h5', 'bootbox-title d-flex align-items-center fw-semibold mb-0 text-body text-break flex-grow-1', titleId);
        const badge = element('span', 'bootbox-title-icon d-inline-flex align-items-center justify-content-center rounded-3 flex-shrink-0 lh-1 bg-' + color + '-subtle text-' + color + '-emphasis');
        badge.setAttribute('aria-hidden', 'true');
        badge.append(element('i', 'fi fi-rr-' + iconName));
        const titleText = document.createElement('span');
        appendContent(titleText, options.title || message(titleKey));
        const controls = element('div', 'es-dialog-heading d-flex align-items-center gap-2 mb-2', id + '-controls');
        controls.dataset.esDialogVariant = variant;
        title.append(titleText);
        controls.append(badge, title);
        bodyContent.append(controls);
        if (kind !== 'prompt') {
            appendContent(bodyContent, options.message);
        }
        let input;
        let acceptButton;
        if (kind === 'prompt') {
            const form = element('form', 'bootbox-form');
            const promptMessage = element('div', 'bootbox-prompt-message', id + '-prompt-message');
            appendContent(promptMessage, options.message);
            form.append(promptMessage);
            input = element('input', 'bootbox-input bootbox-input-' + options.inputType + ' form-control', id + '-input');
            input.type = options.inputType || 'text';
            input.autocomplete = 'off';
            input.value = options.value || '';
            input.setAttribute('aria-labelledby', titleId);
            form.append(input);
            bodyContent.append(form);
            form.addEventListener('submit', event => {
                event.preventDefault();
                acceptButton.click();
            });
        }
        let settled = false;
        let instance;
        let shown = false;
        let pendingHide = false;
        function hide() {
            if (shown) {
                instance.hide();
            } else {
                pendingHide = true;
            }
        }
        function finish(action, event) {
            if (settled) {
                return;
            }
            let result;
            if (kind === 'confirm') {
                result = action === 'confirm';
            } else if (kind === 'prompt') {
                result = null;
                if (action === 'confirm') {
                    result = input.value;
                }
            }
            let callback = options.callback;
            if (kind === 'dialog') {
                callback = options.buttons?.[action]?.callback;
            }
            if (callback?.call(modal, result, event) === false) {
                return;
            }
            settled = true;
            hide();
        }
        if (options.closeButton !== false) {
            const close = element('button', 'bootbox-close-button close btn-close d-block ms-auto flex-shrink-0', id + '-close');
            close.type = 'button';
            close.setAttribute('aria-label', message('common.action.close'));
            close.addEventListener('click', event => finish('cancel', event));
            controls.append(close);
        }
        body.append(bodyContent);
        content.append(body);
        let buttons = options.buttons || {};
        if (kind !== 'dialog') {
            buttons = {};
            if (kind !== 'alert') {
                buttons.cancel = {label: message('common.action.cancel'), ...options.buttons?.cancel};
            }
            let label = message('common.action.confirm');
            if (kind === 'alert') {
                label = message('common.action.close');
            } else if (type === 'delete') {
                label = message('common.action.delete');
            } else if (type === 'restore') {
                label = message('dialog.action.restore');
            }
            let action = 'confirm';
            if (kind === 'alert') {
                action = 'ok';
            }
            buttons[action] = {label, className: 'btn-primary', ...options.buttons?.[action]};
        }
        if (Object.keys(buttons).length) {
            const footer = element('div', 'modal-footer flex-nowrap gap-2 border-0', id + '-footer');
            for (const [action, config] of Object.entries(buttons)) {
                let className = config.className || 'btn-secondary';
                if (action === 'cancel' && !className.includes('btn-primary')) {
                    className = 'btn-outline-secondary';
                } else if (kind !== 'dialog' && action !== 'cancel' && type === 'delete') {
                    className = 'btn-danger';
                }
                const button = config.element || document.createElement('button');
                button.className = 'btn ' + className + ' m-0 text-break';
                button.id = config.id || button.id || id + '-' + action;
                button.classList.add('bootbox-' + action);
                if (action === 'confirm' || action === 'ok') {
                    button.classList.add('bootbox-accept');
                    acceptButton = button;
                }
                button.type = 'button';
                if (config.label != null) {
                    button.replaceChildren();
                    appendContent(button, config.label);
                }
                button.addEventListener('click', event => finish(action, event));
                footer.append(button);
            }
            content.append(footer);
        }
        dialog.append(content);
        modal.append(dialog);
        const previousFocus = options.relatedTarget || document.activeElement;
        document.body.append(modal);
        instance = new bootstrap.Modal(modal, {backdrop: options.backdrop !== false, keyboard: false, focus: true});
        modal.addEventListener('keydown', event => {
            if (event.key === 'Escape') {
                event.preventDefault();
                event.stopImmediatePropagation();
                if (kind !== 'dialog') {
                    finish('cancel', event);
                }
            }
        }, {capture: true});
        modal.addEventListener('click', event => {
            if (event.target === modal) {
                event.stopImmediatePropagation();
                if (options.backdrop !== false && kind !== 'dialog') {
                    finish('cancel', event);
                }
            }
        }, {capture: true});
        modal.addEventListener('show.bs.modal', event => options.onShow?.call(modal, event));
        modal.addEventListener('shown.bs.modal', event => {
            shown = true;
            if (pendingHide) {
                hide();
                return;
            }
            (input || acceptButton)?.focus();
            options.onShown?.call(modal, event);
        });
        modal.addEventListener('hidden.bs.modal', event => {
            instance.dispose();
            modal.remove();
            if (document.querySelector('.modal.show')) {
                document.body.classList.add('modal-open');
            } else if (previousFocus?.isConnected) {
                previousFocus.focus();
            }
            options.onHidden?.call(modal, event);
        });
        modal.dismiss = hide;
        instance.show(options.relatedTarget);
        return modal;
    }

    globalThis.esupDialog = {
        alert: options => open(options, 'alert'),
        confirm: options => open(options, 'confirm'),
        prompt: options => open(options, 'prompt'),
        dialog: options => open(options)
    };
})();
