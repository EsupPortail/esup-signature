import {syncSignLevelControls} from "../ui/SignLevelUi.js?version=@resource.version@";

window.toggleSignLevel = function() {
    const signTypeSelect = document.getElementById("es-id-wiz-sign-type-1");
    const signType = signTypeSelect?.value;
    const minSignLevelDiv = document.getElementById("es-id-wiz-sign-levels");
    const sealOptions = document.getElementById("es-id-wiz-seal-options");
    syncSignLevelControls(
        signTypeSelect,
        minSignLevelDiv,
        document.getElementById("es-id-wiz-min-sign-level-1"),
        document.getElementById("es-id-wiz-max-sign-level-1")
    );
    if (sealOptions != null) {
        if (signType === "visa") {
            sealOptions.style.display = '';
        } else {
            sealOptions.style.display = 'none';
        }
    }
};

queueMicrotask(() => window.toggleSignLevel());
