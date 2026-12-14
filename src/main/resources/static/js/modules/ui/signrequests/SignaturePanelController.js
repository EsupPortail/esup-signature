import {SignatureModeSelection} from './SignatureModeSelection.js?version=@resource.version@';
import {SignatureImageResolver, SPECIAL_SIGN_IMAGE_NUMBERS} from './SignatureImageResolver.js?version=@resource.version@';

/** Uses one responsive host for the docked panel and the mobile dialog. */
export class SignaturePanelController {
    constructor(ui) {
        this.ui = ui;
        this.host = document.getElementById('es-id-signature-panel-host');
        if (!this.host) return;
        this.modal = this.host;
        this.content = this.host.querySelector('.modal-content');
        this.dialog = this.content.parentElement;
        this.submit = document.getElementById('es-id-signature-panel-submit');
        this.bottomSubmit = document.getElementById('es-id-signature-panel-submit-bottom');
        this.submitHome = this.submit?.parentElement;
        this.footer = this.content.querySelector('.es-signature-panel-footer');
        this.requiredLevel = Number(document.getElementById('es-id-select-type-div')?.dataset.requiredLevel || 0);
        let storage;
        try { storage = window.localStorage; } catch { /* Optional preference. */ }
        this.storage = storage;
        this.visibilityStorageKey = `esup-signature.panel.hidden.${document.body.dataset.esupUserId}`;
        try { this.hiddenOnDesktop = storage?.getItem(this.visibilityStorageKey) === 'true'; }
        catch { this.hiddenOnDesktop = false; }
        this.selection = new SignatureModeSelection(storage, document.body.dataset.esupUserId);
        document.body.classList.add('es-signature-inspector');
        this.content.classList.add('es-signature-panel-content');
        this.bindPanel();
        this.host.addEventListener('signaturePanelVisibilityRequested', event => {
            this.setDesktopHidden(Boolean(event.detail?.hidden));
        });
        this.host.addEventListener('signatureModeFocusRequested', event => {
            if (this.ui.signatureFlowController.inFlight) return;
            event.preventDefault();
            this.openModal();
        });
        this.media = window.matchMedia('(min-width: 1400px)');
        this.media.addEventListener('change', () => this.placeContent());
        this.modal.addEventListener('shown.bs.modal', () => this.syncSubmitLabel());
        this.modal.addEventListener('hidden.bs.modal', () => {
            document.body.classList.remove('es-signature-panel-modal-mode');
            if (this.media.matches) this.modal.style.removeProperty('display');
            this.restoreSubmit();
            this.placeContent();
            this.submit?.focus();
        });
        this.placement = ui.workspace?.signPlacementController;
        this.placement?.addEventListener('signPlacementChanged', () => this.refresh());
        this.placeContent();
        this.refresh();
    }

    bindPanel() {
        this.handle = document.getElementById('es-id-signature-panel-handle');
        if (this.handle) {
            this.host.parentElement.append(this.handle);
            this.handle.addEventListener('click', () => {
                if (this.media.matches && !document.body.classList.contains('es-signature-panel-modal-mode')) {
                    const hidden = !this.hiddenOnDesktop;
                    this.setDesktopHidden(hidden);
                    if (this.ui.isPdf) {
                        if (hidden) {
                            this.ui.workspace?.pdfViewer?.fullWidth?.();
                        } else {
                            this.ui.workspace?.pdfViewer?.fullHeight?.();
                        }
                    }
                }
            });
        }
        this.bottomSubmit?.addEventListener('click', event => this.handlePrimaryLaunch(event));
        // The toolbar owns the standard launch action. Repeatable steps keep their dedicated choices.
        this.content.querySelector('#es-id-check-validate-advanced-sign-button')?.setAttribute('hidden', 'hidden');
        this.message = this.content.querySelector('#es-id-signature-mode-message');
        this.messageHome = this.message.parentElement;
        this.level = this.content.querySelector('#es-id-signature-mode-level');
        this.modeChoices = this.content.querySelector('#es-id-signature-mode-choices');
        this.elements = this.content.querySelector('#es-id-signature-elements-section');
        this.elementTemplate = this.content.querySelector('#es-id-signature-element-template');
        const rememberChoices = this.content.querySelector('#es-id-remember-signature-choices');
        if (rememberChoices) {
            rememberChoices.checked = this.selection.remember;
            rememberChoices.addEventListener('change', () => {
                this.selection.select(this.ui.getSelectedCertType());
                this.selection.setRemember(rememberChoices.checked);
                if (!rememberChoices.checked) {
                    this.ui.signatureFlowController.resetGotoNextPreference();
                    this.refresh();
                } else {
                    const flow = this.ui.signatureFlowController;
                    flow.storeGotoNextPreference(flow.getStoredGotoNextPreference());
                }
            });
        }
        this.modeChoices?.querySelectorAll('input').forEach(input => {
            input.addEventListener('change', () => {
                if (!input.checked) return;
                this.selection.select(input.value);
                this.ui.checkAfterChangeSignType();
                this.refresh();
            });
        });

        const signAllContainer = this.content.querySelector('#es-id-signature-sign-all-container');
        const signAll = this.content.querySelector('#es-id-signature-sign-all');
        if (this.ui.nbPendingSignRequests > 1) {
            signAllContainer.hidden = false;
            signAll.addEventListener('change', event => {
                this.ui.signatureFlowController.setContextualSignAll(event.currentTarget.checked);
            });
        }
        this.ui.signatureFlowController.initGotoNextPreferenceBinding('#es-id-sign-goto-next');
        const enableInfinite = document.getElementById('es-id-enable-infinite');
        if (enableInfinite != null) enableInfinite.onclick = event => {
            event.preventDefault();
            document.getElementById('es-id-infinite-form')?.classList.toggle('d-none');
        };
        this.elements.hidden = !this.ui.isPdf || this.ui.currentSignType === 'hiddenVisa';
    }

    placeContent() {
        const modalOpen = this.modal.classList.contains('show');
        if (this.media.matches && modalOpen && !this.hiddenOnDesktop) {
            if (this.content.contains(document.activeElement)) document.activeElement.blur();
            bootstrap.Modal.getInstance(this.modal)?.hide();
            this.modal.classList.remove('show');
            this.modal.style.removeProperty('display');
            this.modal.setAttribute('aria-hidden', 'true');
            document.body.classList.remove('modal-open', 'es-signrequest-sidepanel-open', 'es-signature-panel-modal-mode');
            document.body.style.removeProperty('overflow');
            document.querySelectorAll('.modal-backdrop').forEach(backdrop => backdrop.remove());
        }
        if (this.media.matches) {
            if (!modalOpen || !this.hiddenOnDesktop) this.restoreSubmit();
            this.host.removeAttribute('aria-hidden');
        } else {
            this.host.setAttribute('aria-hidden', 'true');
        }
        if (!this.modal.classList.contains('show')) {
            this.host.setAttribute('role', 'region');
            this.host.removeAttribute('aria-modal');
        }
        this.host.hidden = !modalOpen && (!this.media.matches || this.hiddenOnDesktop);
        this.placeModeMessage();
        if (this.bottomSubmit) this.bottomSubmit.parentElement.hidden = !this.ui.isPdf || !this.media.matches || modalOpen || this.hiddenOnDesktop;
        document.body.classList.toggle('es-signature-panel-hidden', this.hiddenOnDesktop);
        if (this.handle) {
            let label = this.handle.dataset.fullwidthLabel;
            let icon = 'fi fi-rr-angle-small-right';
            if (this.hiddenOnDesktop) {
                label = this.handle.dataset.fullheightLabel;
                icon = 'fi fi-rr-angle-small-left';
            }
            this.handle.title = label;
            this.handle.setAttribute('aria-label', label);
            this.handle.querySelector('i').className = icon;
        }
        this.syncLaunchState();
        const signingTip = document.getElementById('es-id-signing-tip-pdf');
        if (signingTip) {
            signingTip.textContent = this.media.matches && !this.hiddenOnDesktop
                ? signingTip.dataset.panelTip : signingTip.dataset.fullwidthTip;
        }
        window.dispatchEvent(new Event('resize'));
        window.requestAnimationFrame(() => this.ui.workspace?.pdfViewer?.constrainZoomToWorkspace?.());
    }

    openModal() {
        if (this.bottomSubmit) this.bottomSubmit.parentElement.hidden = true;
        if (this.media.matches) document.body.classList.add('es-signature-panel-modal-mode');
        if (this.submit && this.footer) this.footer.append(this.submit);
        this.host.setAttribute('role', 'dialog');
        this.host.hidden = false;
        this.placeModeMessage();
        bootstrap.Modal.getOrCreateInstance(this.modal).show();
        this.syncLaunchState();
    }

    placeModeMessage() {
        if (!this.ui.isPdf) {
            const signingTip = document.getElementById('es-id-signing-tip');
            if (signingTip && !signingTip.contains(this.message)) {
                this.panelMessage = this.message.cloneNode(true);
                this.panelMessage.id = 'es-id-signature-panel-mode-message';
                this.panelMessage.className = 'border border-danger-subtle rounded-3 bg-danger-subtle text-danger-emphasis p-3 mb-2 small';
                this.content.querySelector('#es-id-signature-mode-content').append(this.panelMessage);
                this.signingTipHome = signingTip.parentElement;
                const message = document.createElement('span');
                message.id = this.message.id;
                message.textContent = this.message.textContent;
                message.hidden = this.message.hidden;
                this.message.remove();
                this.message = message;
                signingTip.append(message);
            }
            if (signingTip) {
                const danger = !this.message.hidden;
                signingTip.classList.toggle('bg-danger-subtle', danger);
                signingTip.classList.toggle('text-danger-emphasis', danger);
                signingTip.classList.toggle('border-danger-subtle', danger);
                signingTip.classList.toggle('bg-light', !danger);
                signingTip.classList.toggle('text-primary-emphasis', !danger);
                const icon = signingTip.querySelector('i');
                if (icon) {
                    icon.classList.toggle('text-danger-emphasis', danger);
                    icon.classList.toggle('text-info-emphasis', !danger);
                }
                if (!this.media.matches && !this.message.hidden) {
                    document.getElementById('es-id-nav-tools')?.after(signingTip);
                } else if (this.signingTipHome && signingTip.parentElement !== this.signingTipHome) {
                    this.signingTipHome.append(signingTip);
                }
                for (const child of signingTip.querySelectorAll('span')) {
                    if (child !== this.message) child.hidden = !this.message.hidden;
                }
            }
            if (this.panelMessage) {
                this.panelMessage.textContent = this.message.textContent;
                this.panelMessage.hidden = this.message.hidden;
            }
            return;
        }
        if (this.host.hidden) {
            const toolbar = document.getElementById('es-id-nav-tools');
            if (toolbar && toolbar.nextElementSibling !== this.message) {
                toolbar.after(this.message);
            }
        } else if (this.message.parentElement !== this.messageHome) {
            this.messageHome.append(this.message);
        }
    }

    restoreSubmit() {
        if (this.submit && this.submitHome && this.submit.parentElement !== this.submitHome) {
            this.submitHome.append(this.submit);
        }
    }

    setDesktopHidden(hidden) {
        this.hiddenOnDesktop = Boolean(hidden);
        try { this.storage?.setItem(this.visibilityStorageKey, String(this.hiddenOnDesktop)); }
        catch { /* Optional preference. */ }
        this.placeContent();
    }

    syncSubmitLabel() {
        const label = this.submit?.querySelector('.es-signature-submit-label');
        if (!label) return;
        const open = (this.media.matches && !this.hiddenOnDesktop) || this.modal.classList.contains('show');
        label.textContent = open ? this.submit.dataset.openLabel : this.submit.dataset.closedLabel;
    }

    open(showOptions = false) {
        if (showOptions) this.content.querySelector('#es-id-signature-extra-options').open = true;
        if (this.media.matches) {
            if (this.hiddenOnDesktop) {
                this.openModal();
            } else {
                this.content.querySelector(showOptions ? '#es-id-signature-extra-options summary' : 'input[name="certType"]:checked, summary')?.focus();
            }
        } else {
            this.openModal();
        }
    }

    handlePrimaryLaunch(event) {
        event?.preventDefault();
        const selectedMode = this.ui.getSelectedCertType();
        this.selection.select(selectedMode);
        this.selection.commit(selectedMode);
        if ((this.hiddenOnDesktop || !this.media.matches) && !this.modal.classList.contains('show')) {
            if (!this.canSign()) {
                this.openModal();
            } else {
                this.ui.signatureFlowController.launchWithPanelPreflight();
            }
            return;
        }
        this.ui.signatureFlowController.launchFromPanel();
    }

    showAttachmentWarning() {
        const options = this.content.querySelector('#es-id-signature-extra-options');
        options.open = true;
        options.querySelector('#es-id-signature-attachment-ack').hidden = false;
    }

    modes() {
        return Array.from(this.modeChoices?.querySelectorAll('input[name="certType"]') || []).map(input => ({
            value: input.value, level: Number(input.dataset.level),
            available: input.dataset.modeAvailable === 'true'
        }));
    }

    refresh() {
        if (this.refreshing || !this.selection) return;
        this.refreshing = true;
        const modes = this.modes();
        const chosen = this.ui.signatureFlowController.inFlight
            ? modes.find(mode => mode.value === this.ui.getSelectedCertType())
            : this.selection.choose(modes, this.requiredLevel);
        const value = chosen?.value || '';
        if (this.ui.getSelectedCertType() !== value) {
            this.ui.selectCertType(value);
            if (value) this.ui.checkAfterChangeSignType();
        }
        const blocked = this.ui.currentSignType !== 'hiddenVisa' && !chosen;
        const messages = this.content.querySelector('#es-id-select-type-div')?.dataset;
        const message = blocked ? messages?.noCompatibleModeMessage || '' : '';
        this.message.textContent = message;
        this.message.hidden = !message;
        this.placeModeMessage();
        this.renderModeChoices(modes, value);
        this.renderElements();
        this.syncLaunchState();
        this.ui.updateSignTypeLabel();
        this.refreshing = false;
    }

    canSign() {
        return this.ui.currentSignType === 'hiddenVisa'
            || this.selection.compatible(this.modes().find(mode => mode.value === this.ui.getSelectedCertType()), this.requiredLevel);
    }

    syncLaunchState() {
        const busy = Boolean(this.ui.signatureFlowController.inFlight);
        const launchButton = document.getElementById('es-id-signature-panel-submit');
        if (launchButton != null) {
            launchButton.disabled = busy;
            launchButton.setAttribute('aria-disabled', String(busy));
        }
        this.modeChoices?.querySelectorAll('input').forEach(input => input.disabled = busy || input.dataset.compatible !== 'true');
        const submit = this.submit;
        if (submit) {
            const canSign = this.canSign();
            const opensUnavailableModes = this.host.hidden && !canSign;
            submit.disabled = busy || (!opensUnavailableModes && (!canSign || Boolean(this.placement?.hasInvalidSignaturePlacement())));
        }
        if (this.bottomSubmit) {
            this.bottomSubmit.disabled = submit?.disabled ?? true;
            this.bottomSubmit.setAttribute('aria-disabled', String(this.bottomSubmit.disabled));
        }
        this.content.classList.toggle('es-signature-busy', busy);
        this.content.inert = busy;
        document.getElementById('es-id-sign-action-buttons')?.setAttribute('aria-busy', String(busy));
        this.syncSubmitLabel();
    }

    renderModeChoices(modes, selectedValue) {
        if (!this.modeChoices) return;
        const modesByValue = new Map(modes.map(mode => [mode.value, mode]));
        this.modeChoices.querySelectorAll('[data-signature-mode]').forEach(row => {
            const input = row.querySelector('input');
            const mode = modesByValue.get(input.value);
            const compatible = this.selection.compatible(mode, this.requiredLevel);
            input.checked = input.value === selectedValue;
            input.disabled = !compatible || this.ui.signatureFlowController.inFlight;
            input.dataset.compatible = String(compatible);
            row.classList.toggle('active', input.checked);
            row.hidden = !mode || (!compatible
                && !(mode.value === 'nexuCert' && mode.level >= this.requiredLevel));
        });
    }

    renderElements() {
        const container = this.elements.querySelector('.es-signature-elements');
        const placedElements = Array.from(this.placement?.signRequestParamses?.values?.() || []);
        const signs = (placedElements.length > 0 ? placedElements : this.placement?.getActiveSigns?.() || [])
            .filter(sign => Number.parseInt(sign?.signImageNumber, 10) !== SPECIAL_SIGN_IMAGE_NUMBERS.SPOT);
        // Do not replace focused controls when a drag only changes launch readiness.
        const state = signs.map(sign => [
            sign.id,
            sign.signPageNumber,
            Math.round(Number(sign.xPos) || 0),
            Math.round(Number(sign.yPos) || 0),
            sign.signImageNumber,
            sign.textPart
        ].join(':')).join('|');
        if (state === this.elementsState) return;
        this.elementsState = state;
        container.querySelectorAll('.es-signature-element-card').forEach(card => card.remove());
        container.querySelector('.es-signature-elements-empty').hidden = signs.length > 0;
        signs.forEach(sign => {
            const element = this.describeElement(sign);
            const card = this.elementTemplate.content.firstElementChild.cloneNode(true);
            card.querySelector('.es-signature-element-title').textContent = element.title;
            card.querySelector('.es-signature-element-page').textContent = `${this.elementTemplate.dataset.page} ${sign.signPageNumber}`;
            card.querySelector('.es-signature-element-coordinates').textContent =
                `${this.elementTemplate.dataset.coordinates} : X ${Math.round(Number(sign.xPos) || 0)}, Y ${Math.round(Number(sign.yPos) || 0)}`;

            const image = card.querySelector('.es-signature-element-preview img');
            const textPreview = card.querySelector('.es-signature-element-text');
            const fallback = card.querySelector('.es-signature-element-fallback');
            const previewSource = this.getPreviewSource(sign);
            fallback.className = `fi ${element.fallbackIcon} es-signature-element-fallback`;
            if (previewSource) {
                image.src = previewSource;
                image.alt = element.previewAlt;
                image.hidden = true;
                fallback.hidden = false;
            } else if (element.type === 'text') {
                textPreview.textContent = sign.textPart || this.elementTemplate.dataset.text;
                textPreview.hidden = false;
            }

            card.querySelector('.es-signature-element-view').onclick = () => {
                const focus = () => this.placement?.focusSignPlacement(sign.id);
                if (this.modal.classList.contains('show')) {
                    this.modal.addEventListener('hidden.bs.modal', focus, {once: true});
                    bootstrap.Modal.getOrCreateInstance(this.modal).hide();
                } else focus();
            };
            card.querySelector('.es-signature-element-remove').onclick =
                () => this.placement?.deleteSignPlacement(sign.id);
            container.append(card);
        });
    }

    describeElement(sign) {
        const imageNumber = Number.parseInt(sign.signImageNumber, 10);
        const specialIndexes = {
            generatedSignImageNumber: this.placement?.generatedSignImageNumber,
            parapheSignImageNumber: this.placement?.parapheSignImageNumber
        };
        if (SignatureImageResolver.isParapheSignImageNumber(imageNumber, specialIndexes)) {
            return {type: 'paraph', title: this.elementTemplate.dataset.paraph, previewAlt: this.elementTemplate.dataset.paraph, fallbackIcon: 'fi-rr-signature'};
        }
        const annotations = new Map([
            [-1, {title: this.elementTemplate.dataset.check, previewAlt: this.elementTemplate.dataset.check, fallbackIcon: 'fi-rr-check'}],
            [-2, {title: this.elementTemplate.dataset.times, previewAlt: this.elementTemplate.dataset.times, fallbackIcon: 'fi-rr-cross'}],
            [-3, {title: this.elementTemplate.dataset.circle, previewAlt: this.elementTemplate.dataset.circle, fallbackIcon: 'fi-rr-circle'}],
            [-4, {title: this.elementTemplate.dataset.minus, previewAlt: this.elementTemplate.dataset.minus, fallbackIcon: 'fi-rr-minus'}]
        ]);
        if (annotations.has(imageNumber)) {
            return {type: 'annotation', ...annotations.get(imageNumber)};
        }
        if (sign.textareaPart != null || sign.textPart != null) {
            return {type: 'text', title: this.elementTemplate.dataset.text, previewAlt: '', fallbackIcon: 'fi-rr-text'};
        }
        return {
            type: 'signature',
            title: this.elementTemplate.dataset.signature,
            previewAlt: this.elementTemplate.dataset.signature,
            fallbackIcon: 'fi-rr-signature'
        };
    }

    getPreviewSource(sign) {
        const cross = sign.cross;
        const background = cross ? window.getComputedStyle(cross).backgroundImage : '';
        const match = background?.match(/^url\(["']?(.*?)["']?\)$/);
        if (match?.[1]) return match[1];

        const canvas = sign.canvas || sign.cross?.querySelector('canvas');
        if (canvas instanceof HTMLCanvasElement && canvas.width && canvas.height) {
            try { return canvas.toDataURL(); } catch { /* The fallback icon remains available. */ }
        }
        const imageNumber = Number.parseInt(sign.signImageNumber, 10);
        const encoded = imageNumber >= 0 ? sign.signImages?.[imageNumber] : null;
        return encoded ? `data:image/jpeg;base64,${encoded}` : '';
    }
}
