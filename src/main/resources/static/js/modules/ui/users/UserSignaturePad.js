export class UserSignaturePad {

    constructor(name, minWidth, maxWidth) {
        console.info("Starting user signature pad tool");
        this.abortController = new AbortController();
        this.canvas = document.getElementById(name);
        this.signImageBase64 = document.getElementById("es-id-sign-image-base64");
        this.signImageBase64Val = null;
        this.resizeHandler = () => this.resizeCanvas();
        this.signaturePad = new SignaturePad(this.canvas, {
            minWidth: minWidth,
            maxWidth: maxWidth
        });
        this.firstClear = true;
        this.cachedData = [];
        this.pendingDirtyState = false;
        this.drawingLocked = false;
        this.initListeners();
        this.cachedWidth = null;
        this.cachedHeight = null;
        this.resizeCanvas();
    }

    initListeners() {
        const signal = this.abortController.signal;
        this.canvas.addEventListener('pointerdown', () => this.startSignatureInteraction(), {signal});
        this.canvas.addEventListener('pointerup', () => this.endSignatureInteraction(), {signal});
        this.canvas.addEventListener('pointerleave', () => this.cancelSignatureInteraction(), {signal});
        this.canvas.addEventListener('pointercancel', () => this.cancelSignatureInteraction(), {signal});
        document.getElementById('es-id-erase')?.addEventListener('click', () => this.clear(), {signal});
        window.addEventListener('resize', this.resizeHandler, {signal});
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', this.resizeHandler, {once: true, signal});
        }
    }

    destroy() {
        this.abortController.abort();
        this.signaturePad.off();
        this.signaturePad.clear();
    }

    setDrawingLocked(locked) {
        if (this.drawingLocked === locked) {
            return;
        }

        this.drawingLocked = locked;
        if (locked) {
            this.signaturePad.off();
            Object.assign(this.canvas.style, {
                cursor: "move",
                pointerEvents: "none"
            });
            return;
        }

        this.signaturePad.on();
        Object.assign(this.canvas.style, {
            cursor: "crosshair",
            pointerEvents: ""
        });
    }

    resizeCanvas() {
        if(this.canvas.offsetWidth !== this.cachedWidth || this.canvas.offsetHeight !== this.cachedHeight) {
            if (typeof this.signaturePad != 'undefined') {
                this.cachedData = this.signaturePad.toData();
            }
            this.cachedWidth = this.canvas.offsetWidth;
            this.cachedHeight = this.canvas.offsetHeight;
            let ratio = Math.max(window.devicePixelRatio || 1, 1);
            this.canvas.width = this.canvas.offsetWidth * ratio;
            this.canvas.height = this.canvas.offsetHeight * ratio;
            this.canvas.getContext("2d").scale(ratio, ratio);
            if (typeof this.signaturePad != 'undefined') {
                this.signaturePad.clear();
                if (Array.isArray(this.cachedData) && this.cachedData.length > 0) {
                    this.signaturePad.fromData(this.cachedData);
                    this.hidePlaceholder();
                } else if (this.signImageBase64Val) {
                    this.hidePlaceholder();
                } else {
                    this.showPlaceholder();
                }
            }
        }
    }

    checkSignatureUpdate() {
        if (!this.signaturePad.isEmpty()) {
            this.save();
        }
    }

    startSignatureInteraction() {
        if (this.drawingLocked) {
            return;
        }
        this.firstClearSignaturePad();
        this.markPendingDirtyState();
    }

    endSignatureInteraction() {
        if (this.drawingLocked) {
            return;
        }
        this.checkSignatureUpdate();
    }

    cancelSignatureInteraction() {
    }

    firstClearSignaturePad() {
        if (this.firstClear) {
            this.clear();
            this.firstClear = false;
        }
        this.hidePlaceholder();
    }

    save() {
        let imageBase64 = this.signaturePad.toDataURL("image/png");
        this.pendingDirtyState = false;
        this.setCanvasBackground('');
        this.updateSignImage(imageBase64);
        this.hidePlaceholder();
    }

    clear() {
        console.info("clear sign pad");
        this.setDrawingLocked(false);
        this.pendingDirtyState = false;
        this.signaturePad.clear();
        this.cachedData = [];
        this.setCanvasBackground('');
        this.updateSignImage('');
        this.showPlaceholder();
    }

    reset() {
        this.firstClear = true;
        this.updateSignImage('');
        this.canvas.style.background = '';
        this.clear();
    }

    hasPendingDirtyState() {
        return this.pendingDirtyState;
    }

    markPendingDirtyState() {
        if (this.pendingDirtyState) {
            return;
        }

        this.pendingDirtyState = true;
        this.dispatchDirtyRefresh();
    }

    dispatchDirtyRefresh() {
        if (this.signImageBase64 != null) {
            this.signImageBase64.dispatchEvent(new Event('input', {bubbles: true}));
            this.signImageBase64.dispatchEvent(new Event('change', {bubbles: true}));
        }
    }

    updateSignImage(value) {
        this.signImageBase64Val = value || null;
        if (this.signImageBase64 != null) {
            this.signImageBase64.value = value;
            this.dispatchDirtyRefresh();
        }
    }

    setCanvasBackground(imageBase64) {
        if (imageBase64) {
            Object.assign(this.canvas.style, {
                backgroundImage: `url("${imageBase64}")`,
                backgroundPosition: 'center',
                backgroundRepeat: 'no-repeat',
                backgroundSize: 'contain'
            });
            return;
        }

        Object.assign(this.canvas.style, {
            backgroundImage: '',
            backgroundPosition: '',
            backgroundRepeat: '',
            backgroundSize: '',
            background: ''
        });
    }

    loadImage(imageBase64) {
        if (!imageBase64) {
            this.clear();
            this.firstClear = true;
            return;
        }

        this.pendingDirtyState = false;
        this.firstClear = false;
        this.cachedData = [];
        this.signaturePad.clear();
        this.setCanvasBackground(imageBase64);
        this.updateSignImage(imageBase64);
        this.hidePlaceholder();
        this.setDrawingLocked(true);
    }

    getPlaceholderElements() {
        return document.querySelectorAll("#es-id-sign-pad-tip, #es-id-sign-pad .es-signature-pad-background");
    }

    showPlaceholder() {
        this.getPlaceholderElements().forEach(element => { element.style.display = ''; });
    }

    hidePlaceholder() {
        this.getPlaceholderElements().forEach(element => { element.style.display = 'none'; });
    }

}
