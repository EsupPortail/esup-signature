import {SignUi} from "../ui/signrequests/SignUi.js?version=@resource.version@";
import {SignUiFrontDto} from "../ui/signrequests/dto/SignUiFrontDto.js?version=@resource.version@";

function metaContent(name) {
    return document.querySelector(`meta[name="${name}"]`)?.getAttribute("content") ?? "";
}

function parseJsonTextarea(id, fallback) {
    const value = document.getElementById(id)?.value;
    if (value == null || value === "") {
        return fallback;
    }
    try {
        return JSON.parse(value);
    } catch (error) {
        console.error("Unable to parse JSON from " + id, error);
        return fallback;
    }
}

function releaseWorkspaceTabsLoadingState() {
    document.querySelectorAll('.es-signrequest-workspace-header').forEach(tabs => {
        tabs.classList.remove('es-tabs-loading', 'es-tabs-calculating');
    });
}

const csrf = {
    headerName: metaContent("_csrf_header"),
    parameterName: metaContent("_csrf_parameter"),
    token: metaContent("_csrf")
};
const favoriteSignRequestParamsElement = document.getElementById("es-id-favorite-signrequest-params-json");

if (favoriteSignRequestParamsElement) {
    const signRequestProfilePath = document.body.dataset.esupSignrequestProfilePath || "user";
    const signRequestId = document.body.dataset.esupSignrequestId || "0";
    const favoriteSignRequestParamsJson = favoriteSignRequestParamsElement.value || "{}";
    const signatureUiConfig = parseJsonTextarea("es-id-signature-ui-config-json", null);
    const signRequestFrontUrl = `/${signRequestProfilePath}/signrequests/${signRequestId}/front`;

    sessionStorage.setItem("favoriteSignRequestParams", favoriteSignRequestParamsJson);
    sessionStorage.setItem("defaultSignatureParams", JSON.stringify(parseJsonTextarea("es-id-default-signature-params-json", null)));

    try {
        const response = await fetch(signRequestFrontUrl, {
            cache: "no-store",
            headers: {
                "Accept": "application/json"
            }
        });
        if (!response.ok) {
            throw new Error("HTTP " + response.status);
        }
        const data = await response.json();
        new SignUi(SignUiFrontDto.from(data), csrf, signatureUiConfig);
    } catch (error) {
        console.error("Impossible de charger le bootstrap front de signature", error);
        esupDialog.alert({dialogType: 'error', message: globalThis.esupMessage('dialog.message.signatureUiFailed')});
    } finally {
        releaseWorkspaceTabsLoadingState();
    }
} else {
    releaseWorkspaceTabsLoadingState();
}
