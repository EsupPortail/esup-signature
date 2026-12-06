import SelectUser from "../utils/SelectUser.js?version=@resource.version@";
import {syncSignLevelControls} from "../ui/SignLevelUi.js?version=@resource.version@";

function metaContent(name) {
    return document.querySelector(`meta[name="${name}"]`)?.getAttribute("content") ?? "";
}

const csrf = {
    headerName: metaContent("_csrf_header"),
    parameterName: metaContent("_csrf_parameter"),
    token: metaContent("_csrf")
};

if (document.getElementById("es-id-side-recipients-emails")) {
    new SelectUser("es-id-side-recipients-emails", null, null, csrf);
}

const addStepModal = document.getElementById("es-id-add-step");
const autoSignCheckbox = document.getElementById("es-id-auto-sign");
const stepNumberInput = document.getElementById("es-id-step-number");
const positionLabel = document.getElementById("es-id-add-step-position-label");
const recipientsDiv = document.getElementById("es-id-recipients-div");
const recipientsSelect = document.getElementById("es-id-side-recipients-emails");
const allSignDiv = document.getElementById("es-id-all-sign-to-complete-div");
const signTypeDiv = document.getElementById("es-id-sign-type-div");
const signTypeSelect = document.getElementById("es-id-sign-type-id");
const signLevelsDiv = document.getElementById("es-id-sign-levels-div");
const minSignLevelSelect = document.getElementById("minSignLevel-1");
const maxSignLevelSelect = document.getElementById("maxSignLevel-1");

function updateSignLevelControls() {
    syncSignLevelControls(
        signTypeSelect,
        signLevelsDiv,
        minSignLevelSelect,
        maxSignLevelSelect
    );
}

function updateAddStepPositionLabel(stepNumber) {
    if (!positionLabel) {
        return;
    }
    if (stepNumber === 0) {
        positionLabel.textContent = "L’étape sera ajoutée au début du circuit.";
    } else if (stepNumber === -1) {
        positionLabel.textContent = "L’étape sera ajoutée à la fin du circuit.";
    } else {
        positionLabel.textContent = "L’étape sera ajoutée après l’étape " + stepNumber + ".";
    }
}

function toggleAddStepAutoSign(isChecked) {
    allSignDiv?.classList.toggle("d-none", isChecked);
    signTypeDiv?.classList.toggle("d-none", isChecked);
    recipientsDiv?.classList.toggle("d-none", isChecked);
    if (recipientsSelect != null) {
        recipientsSelect.required = !isChecked;
    }
}

autoSignCheckbox?.addEventListener("change", function() {
    if (this.checked) {
        esupDialog.confirm({
            dialogType: 'warning',
            message: globalThis.esupMessage('dialog.message.discardStepSettings'),
            callback: result => {
                if (result) {
                    toggleAddStepAutoSign(true);
                } else {
                    autoSignCheckbox.checked = false;
                    toggleAddStepAutoSign(false);
                }
            }
        });
    } else {
        toggleAddStepAutoSign(false);
    }
});

addStepModal?.addEventListener("show.bs.modal", event => {
    const trigger = event.relatedTarget;
    const requestedStepNumber = Number.parseInt(trigger?.getAttribute("data-step-number") ?? "-1", 10);
    const normalizedStepNumber = Number.isNaN(requestedStepNumber) ? -1 : requestedStepNumber;
    stepNumberInput.value = normalizedStepNumber;
    updateAddStepPositionLabel(normalizedStepNumber);
    toggleAddStepAutoSign(autoSignCheckbox?.checked === true);
    updateSignLevelControls();
});

signTypeSelect?.addEventListener("change", updateSignLevelControls);
minSignLevelSelect?.addEventListener("change", updateSignLevelControls);
updateAddStepPositionLabel(Number.parseInt(stepNumberInput?.value ?? "-1", 10));
toggleAddStepAutoSign(autoSignCheckbox?.checked === true);
updateSignLevelControls();
