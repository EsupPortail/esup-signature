import {Home2Help} from "../help/Home2Help.js?version=@resource.version@";
import {HomeUi} from "../ui/HomeUi.js?version=@resource.version@";
import {syncSignLevelControls} from "../ui/SignLevelUi.js?version=@resource.version@";

function readUiMe() {
    try {
        const rawUiMe = sessionStorage.getItem("uiMe");
        return rawUiMe ? JSON.parse(rawUiMe) : null;
    } catch (e) {
        return null;
    }
}

function startHelp(setting) {
    const help2 = new Home2Help(setting);
    help2.autoStart();
}

function waitForFreshUiMe(callback) {
    if (document.documentElement.dataset.globalUiReady === "true") {
        callback(readUiMe());
        return;
    }

    function onUiMeLoaded(event) {
        document.removeEventListener("globalUiReady", onGlobalUiReady);
        callback(event.detail ?? null);
    }

    function onGlobalUiReady() {
        document.removeEventListener("uiMeLoaded", onUiMeLoaded);
        callback(readUiMe());
    }

    document.addEventListener("uiMeLoaded", onUiMeLoaded, {once: true});
    document.addEventListener("globalUiReady", onGlobalUiReady, {once: true});
}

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

new HomeUi();

if (document.body?.dataset.esupHomeHelpEnabled === "true") {
    waitForFreshUiMe(uiMe => startHelp(uiMe?.uiParams?.home2Help ?? null));
}
