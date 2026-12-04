
export class WorkflowManualAdd {

    constructor() {

        this.initListeners();

    }

    initListeners() {
        document.getElementById("es-id-description")?.addEventListener('input', () => this.computeName());
    }

    computeName() {
        const title = document.getElementById("es-id-title");
        if (title != null) {
            title.value = document.getElementById("es-id-description").value.toLowerCase().replace(/[\W_]/g, "_");
        }
    }
}