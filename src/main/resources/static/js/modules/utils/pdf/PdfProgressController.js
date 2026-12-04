export class PdfProgressController {

    constructor(viewer) {
        this.viewer = viewer;
        this.pdfDiv = viewer.pdfDiv;
    }

    getMessage(key) {
        return document.getElementById('es-id-pdf-loading-status')?.dataset[key] ?? '';
    }

    announce(text) {
        const status = document.getElementById('es-id-pdf-loading-status');
        if (status != null && status.textContent !== text) status.textContent = text;
    }

    startProgress() {
        document.getElementById("es-id-pdf-progress-bar")?.classList.add("es-progress-visible");
        this.pdfDiv?.setAttribute('aria-busy', 'true');
        this.setProgressBarState("bg-dark");
        const text = this.getMessage('loading');
        this.updateProgress(5, text, true);
        this.announce(text);
    }

    stopProgress() {
        this.pdfDiv?.setAttribute('aria-busy', 'false');
        document.getElementById("es-id-pdf-progress-bar")?.classList.remove("es-progress-visible");
        this.setProgressBarState("bg-dark");
        const text = this.getMessage('complete');
        this.updateProgress(100, text, false);
        this.announce(text);
    }

    resetProgress() {
        document.getElementById("es-id-pdf-progress-bar")?.classList.remove("es-progress-visible");
        this.setProgressBarState("bg-dark");
        this.updateProgress(0, "", false);
    }

    failProgress(text = this.getMessage('error')) {
        this.pdfDiv?.setAttribute('aria-busy', 'false');
        document.getElementById("es-id-pdf-progress-bar")?.classList.add("es-progress-visible");
        this.setProgressBarState("bg-danger");
        this.updateProgress(100, text, false);
        this.announce(text);
    }

    setProgressBarState(stateClass) {
        document.querySelectorAll('#es-id-pdf-progress-bar .progress-bar').forEach(bar => {
            bar.classList.remove('bg-dark', 'bg-danger', 'bg-warning', 'bg-success');
            bar.classList.add(stateClass);
        });
    }

    updateRenderProgress() {
        let progress = 0;
        if (this.viewer.numPages > 0) progress = Math.round(this.viewer.renderedPages / this.viewer.numPages * 100);
        const text = this.getMessage('page').replace('{0}', this.viewer.renderedPages).replace('{1}', this.viewer.numPages);
        this.updateProgress(progress, text, this.viewer.renderedPages < this.viewer.numPages);
    }

    updateProgress(progress, text, animated) {
        document.querySelectorAll('#es-id-pdf-progress-bar .progress-bar').forEach(bar => {
            bar.classList.toggle('progress-bar-striped', animated);
            bar.classList.toggle('progress-bar-animated', animated);
            bar.style.width = progress + '%';
            bar.setAttribute('aria-valuenow', String(progress));
        });
        const label = document.getElementById('es-id-pdf-progress-label');
        if (label) label.textContent = text;
    }
}
