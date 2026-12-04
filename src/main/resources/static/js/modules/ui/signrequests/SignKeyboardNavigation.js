function isAvailable(element) {
    return element != null && !element.disabled && element.getAttribute('aria-disabled') !== 'true'
        && !element.closest('[hidden], [inert], [aria-hidden="true"]')
        && element.getClientRects().length > 0 && window.getComputedStyle(element).visibility !== 'hidden';
}

export function focusSignatureMode() {
    const group = document.getElementById('es-id-signature-mode-choices');
    if (group == null) return false;
    const inputs = Array.from(group.querySelectorAll('input[name="certType"]'));
    const radios = inputs.filter(isAvailable);
    const radio = radios.find(input => input.checked) ?? radios[0];
    if (radio == null) {
        const host = document.getElementById('es-id-signature-panel-host');
        if (host != null && inputs.some(input => !input.disabled)) {
            return !host.dispatchEvent(new CustomEvent('signatureModeFocusRequested', {cancelable: true}));
        }
        return false;
    }
    radio.focus();
    return document.activeElement === radio;
}

export function focusSignatureSubmit(attempts = 10, origin = document.activeElement) {
    for (const id of ['es-id-signature-panel-submit-bottom', 'es-id-signature-panel-submit']) {
        const button = document.getElementById(id);
        if (isAvailable(button)) {
            button.focus();
            if (document.activeElement === button) return true;
        }
    }
    if (attempts > 0) {
        window.setTimeout(() => {
            if (document.activeElement === origin) focusSignatureSubmit(attempts - 1, origin);
        }, 60);
    }
    return false;
}

export class SignKeyboardNavigation {
    constructor(workspace) {
        this.workspace = workspace;
        this.addButton = document.getElementById('es-id-add-sign-button');
        this.pdf = document.getElementById('es-id-pdf');
        if (this.pdf != null && /^#(es-id-page-text_\d+|es-id-add-sign-button|es-skip-target)$/.test(window.location.hash)) {
            const target = document.getElementById(window.location.hash.slice(1));
            if (target != null && document.activeElement === target) target.blur();
            window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search);
        }
        this.status = document.getElementById('es-id-sign-keyboard-status');
        this.skipLink = document.getElementById('es-skip-link');
        this.skipLinkHref = this.skipLink?.getAttribute('href');
        this.initialSkipPending = false;
        this.skipFocusPending = false;
        if (this.skipLink != null && this.pdf != null) {
            this.skipLink.hidden = false;
            this.skipLink.tabIndex = 1;
        }
        this.signatureLink = document.getElementById('es-id-document-signature-link');
        this.documentNavigationLink = document.getElementById('es-id-document-navigation-link');
        this.pageFocusRequest = 0;
        this.lastReadPage = 0;
        this.documentTraversed = false;
        this.handleKeydown = event => this.onKeydown(event);
        this.handleKeyup = event => {
            if (event.key !== 'Tab' || !this.skipFocusPending) return;
            this.skipFocusPending = false;
            this.initialSkipPending = false;
            if (document.activeElement === this.addButton && isAvailable(this.skipLink)) {
                this.skipLink.focus({preventScroll: true});
            }
        };
        this.handlePointerdown = () => {
            this.initialSkipPending = false;
            this.skipFocusPending = false;
            this.resetReading();
        };
        this.handleDocumentLink = event => {
            if (event.defaultPrevented || event.button > 0 || event.ctrlKey || event.metaKey
                    || event.altKey || event.shiftKey) return;
            event.preventDefault();
            this.resetReading();
            if (this.focusPage(1)) {
                this.lastReadPage = 1;
            } else {
                document.getElementById('es-skip-target')?.focus({preventScroll: true});
            }
        };
        this.handleSignatureLink = event => {
            if (event.defaultPrevented || event.button > 0 || event.ctrlKey || event.metaKey
                    || event.altKey || event.shiftKey) return;
            event.preventDefault();
            if (isAvailable(this.addButton)) this.addButton.focus({preventScroll: true});
        };
        this.handleWorkspaceReady = () => {
            if (this.skipLink != null && this.pdf != null && this.skipLinkHref != null) {
                this.skipLink.setAttribute('href', this.skipLinkHref.split('#')[0] + '#es-id-page-text_1');
            }
        };
        this.handleFocusin = event => {
            if (event.target !== this.addButton) this.initialSkipPending = false;
            const page = event.target.closest('.es-pdf-page');
            if (page != null && this.pdf?.contains(page)) {
                const number = Number(page.getAttribute('page-num'));
                if (number === 1) {
                    this.lastReadPage = 1;
                } else if (number === this.lastReadPage + 1) {
                    this.lastReadPage = number;
                } else if (number !== this.lastReadPage) {
                    this.lastReadPage = 0;
                }
                this.documentTraversed = false;
            } else if (event.target === this.signatureLink) {
                this.documentTraversed = this.lastReadPage === this.workspace.pdfViewer?.numPages;
            } else if (event.target !== this.addButton) {
                this.resetReading();
            }
        };
        document.addEventListener('keydown', this.handleKeydown, true);
        document.addEventListener('keyup', this.handleKeyup, true);
        document.addEventListener('pointerdown', this.handlePointerdown, true);
        document.addEventListener('focusin', this.handleFocusin);
        if (this.pdf != null) {
            this.skipLink?.addEventListener('click', this.handleDocumentLink);
            this.documentNavigationLink?.addEventListener('click', this.handleDocumentLink);
            this.signatureLink?.addEventListener('click', this.handleSignatureLink);
            document.addEventListener('es-signrequest-workspace-ready', this.handleWorkspaceReady);
            if (document.getElementById('es-id-page-text_1') != null) this.handleWorkspaceReady();
        }
    }

    resetReading() {
        this.lastReadPage = 0;
        this.documentTraversed = false;
    }

    insertionContext(event) {
        const keyboard = event?.detail === 0 && event.currentTarget === this.addButton;
        const bottomRight = keyboard && this.documentTraversed;
        this.resetReading();
        if (keyboard && this.status) this.status.textContent = '';
        return {keyboard, bottomRight};
    }

    focusPage(number) {
        const page = document.getElementById('es-id-page_' + number);
        if (page == null) return false;
        const request = ++this.pageFocusRequest;
        const focusText = () => {
            const textLayer = document.getElementById('es-id-page-text_' + number);
            if (textLayer == null) return false;
            this.workspace.pdfViewer.scrollToPage(number);
            textLayer.focus({preventScroll: true});
            return document.activeElement === textLayer;
        };
        if (document.getElementById('es-id-page-text_' + number) != null
                && this.workspace.pdfViewer?.textLayerPageNums?.has(number)) return focusText();
        const origin = document.activeElement;
        const rendering = this.workspace.pdfViewer?.rendererController?.ensureTextLayer(number);
        if (rendering == null) return false;
        rendering.then(() => {
            if (request === this.pageFocusRequest && document.activeElement === origin) focusText();
        }).catch(error => console.debug(error));
        return true;
    }

    onKeydown(event) {
        if (event.key === 'Tab' && !event.shiftKey
                && !event.ctrlKey && !event.altKey && !event.metaKey) {
            if (this.initialSkipPending && event.target === this.addButton && isAvailable(this.skipLink)) {
                event.preventDefault();
                // Transfer focus after Tab is released so screen readers can announce the link.
                this.skipFocusPending = true;
                return;
            }
            if (event.target === this.skipLink) {
                if (focusSignatureMode()) {
                    event.preventDefault();
                    this.resetReading();
                    this.pageFocusRequest++;
                    return;
                }
            }
        }
        if (event.key === 'Escape' && this.pdf?.contains(event.target)
                && event.target.closest('.es-pdf-page') != null
                && event.target.closest('.es-cross, input, textarea, select, button, [contenteditable="true"]') == null
                && this.signatureLink != null) {
            event.preventDefault();
            this.signatureLink.focus({preventScroll: true});
            return;
        }
        if (this.addButton == null || event.key !== 'Tab' || !event.shiftKey
                || event.ctrlKey || event.altKey || event.metaKey) return;
        if (event.target.matches('.es-cross[role="application"]')) {
            event.preventDefault();
            this.workspace.signPlacementController.lockSigns();
            this.addButton.focus({preventScroll: true});
        }
    }

    completeInsertion(signature, context) {
        if (!context.keyboard || signature == null) return;
        if (signature.signSpace != null || context.bottomRight) {
            if (signature.signSpace == null) {
                signature.positionBottomRight(this.workspace.pdfViewer.numPages);
                this.announce('lastPage');
            } else {
                this.announce('slot');
            }
            signature.lock();
            if (context.bottomRight && focusSignatureMode()) return;
            focusSignatureSubmit();
            return;
        }
        const cross = signature.cross;
        cross.setAttribute('role', 'application');
        cross.setAttribute('aria-labelledby', 'es-id-placement-keyboard-label');
        cross.setAttribute('aria-describedby', 'es-id-placement-keyboard-help');
        cross.focus({preventScroll: true});
    }

    announce(message) {
        if (this.status) this.status.textContent = this.status.dataset[message] ?? '';
    }

    destroy() {
        this.skipLink?.removeEventListener('click', this.handleDocumentLink);
        document.removeEventListener('es-signrequest-workspace-ready', this.handleWorkspaceReady);
        if (this.skipLink != null && this.skipLinkHref != null) this.skipLink.setAttribute('href', this.skipLinkHref);
        this.documentNavigationLink?.removeEventListener('click', this.handleDocumentLink);
        this.signatureLink?.removeEventListener('click', this.handleSignatureLink);
        this.pageFocusRequest++;
        document.removeEventListener('keydown', this.handleKeydown, true);
        document.removeEventListener('keyup', this.handleKeyup, true);
        document.removeEventListener('pointerdown', this.handlePointerdown, true);
        document.removeEventListener('focusin', this.handleFocusin);
    }
}
