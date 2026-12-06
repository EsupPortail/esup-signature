import {EventFactory} from "../../utils/EventFactory.js?version=@resource.version@";

export class UserSignatureCrop extends EventFactory {

    constructor() {
        super();
        console.info("Starting user signature crop tool");
        this.cropDiv = document.getElementById('es-id-crop-div');
        this.zoomLevel = 1;
        this.previewGeneration = 0;
        this.signPad = document.getElementById('es-id-sign-pad');
        this.signPadLabel = document.getElementById('es-id-sign-pad-label');
        this.zoomInButton = document.getElementById('es-id-crop-zoomin');
        this.zoomOutButton = document.getElementById('es-id-crop-zoomout');
        this.vanillaUpload = document.getElementById('es-id-vanilla-upload');
        this.vanillaRotate = document.getElementsByClassName('vanilla-rotate');
        this.vanillaCrop = document.getElementById('es-id-vanilla-crop');
        this.vanillaCroppie = new Croppie(this.vanillaCrop, {
            viewport: {
                width: 600,
                height: 300
            },
            boundary: {
                width: 604,
                height: 304
            },
            enableExif: true,
            enableOrientation: true,
            enableResize: false,
            enforceBoundary: false,
            mouseWheelZoom: true
        });
        this.events = {};
        this.signImageBase64 = "";
        this.initListeners();
    }

    initListeners() {
        Array.prototype.forEach.call(this.vanillaRotate, e => this.rotateListener(e));
        this.zoomInButton.addEventListener('click', () => this.zoomIn());
        this.zoomOutButton.addEventListener('click', () => this.zoomOut());
        this.vanillaUpload.addEventListener('change', () => this.readFile(this.vanillaUpload));
        this.vanillaCrop.addEventListener('update', () => this.update());
        document.getElementById('es-id-erase')?.addEventListener('click', () => this.reset());

    }

    rotateListener(item) {
        item.addEventListener('click', () => this.rotate(item));
    }

    update() {
        if (!this.vanillaCrop.classList.contains('good')) {
            return;
        }
        const generation = this.previewGeneration;
        this.getResult().then(result => {
            if (generation === this.previewGeneration && this.vanillaCrop.classList.contains('good')) {
                this.saveVanilla(result);
            }
        });
    }

    rotate(elem) {
        console.log(elem);
        const rotation = parseInt(elem.dataset.deg);
        console.info('rotate ' + rotation)
        this.vanillaCroppie.rotate(rotation);
    }

    zoomIn() {
        this.zoomLevel = this.zoomLevel + 0.05;
        this.zoom();
    }

    zoomOut() {
        this.zoomLevel = this.zoomLevel - 0.05;
        this.zoom();
    }

    zoom() {
        this.vanillaCroppie.setZoom(this.zoomLevel);
    }

    saveVanilla(result) {
        this.signImageBase64 = result;
        this.updateSignImageField(result);
        this.fireEvent("updated", [result]);
    }

    getResult() {
        return this.vanillaCroppie.result('base64');
    }

    bind(e) {
        this.loadImage(e.target.result);
    }

    loadImage(imageBase64) {
        if (!imageBase64) {
            return;
        }

        this.cropDiv.style.display = "block";
        this.previewGeneration++;
        if (this.signPad.closest('#es-id-sign-tabs-content') == null) {
            this.signPad.style.display = 'none';
            this.signPadLabel.style.display = 'none';
        }
        this.zoomLevel = 1;
        this.vanillaCrop.classList.add('good');
        this.vanillaCroppie.bind({
            url: imageBase64,
            orientation: 1,
            currentZoom: 1
        });
        this.fireEvent("started", ['ok']);
    }

    readFile(input) {
        this.cropDiv.style.display = "block";
        if (input.files) {
            if (input.files[0]) {
                let reader = new FileReader();
                reader.addEventListener('load', e => this.bind(e));
                reader.readAsDataURL(input.files[0]);
            }
        }
    }

    reset() {
        this.previewGeneration++;
        this.signImageBase64 = null;
        this.updateSignImageField('');
        this.cropDiv.style.display = "none";
        this.signPad.style.display = '';
        this.signPadLabel.style.display = '';
        this.vanillaUpload.value = '';
        this.zoomLevel = 1;
        this.vanillaCrop.classList.remove('good');
        this.vanillaCroppie.destroy();
        this.vanillaCroppie = new Croppie(this.vanillaCrop, {
            viewport: {
                width: 600,
                height: 300
            },
            boundary: {
                width: 604,
                height: 304
            },
            enableExif: true,
            enableOrientation: true,
            enableResize: false,
            enforceBoundary: false,
            mouseWheelZoom: true
        });
        this.fireEvent("updated", [null]);
    }

    updateSignImageField(value) {
        const signImageBase64Element = document.getElementById('es-id-sign-image-base64');
        if (signImageBase64Element == null) {
            return;
        }

        signImageBase64Element.value = value;
        signImageBase64Element.dispatchEvent(new Event('input', {bubbles: true}));
        signImageBase64Element.dispatchEvent(new Event('change', {bubbles: true}));
    }

}
