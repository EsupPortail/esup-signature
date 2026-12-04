function initDssClientStatus() {
    const userInfos = document.getElementById("es-id-user-infos");
    const statusContainer = document.getElementById("es-id-navbar-dss-client-status");
    const statusIndicator = document.getElementById("es-id-navbar-dss-client-indicator");
    if (!userInfos || !statusContainer) {
        return;
    }

    userInfos.addEventListener("show.bs.collapse", async () => {
        try {
            const response = await fetch("/nexu-sign/dss-client-status");
            if (!response.ok) {
                return;
            }
            const status = await response.json();
            const badge = statusContainer.querySelector(".badge");
            badge.textContent = status.hasConnectedDssClient
                ? globalThis.esupMessage("nav.status.connected", "Connecté")
                : globalThis.esupMessage("nav.status.disconnected", "Non connecté");
            badge.className = `badge ${status.hasConnectedDssClient ? "text-bg-success" : "text-bg-secondary"}`;
            if (statusIndicator) {
                const statusLabel = status.hasConnectedDssClient
                    ? globalThis.esupMessage("nav.dssClient.connected", "Esup-DSS-Client connecté")
                    : globalThis.esupMessage("nav.dssClient.disconnected", "Esup-DSS-Client non connecté");
                statusIndicator.classList.toggle("text-bg-success", status.hasConnectedDssClient);
                statusIndicator.classList.toggle("text-bg-secondary", !status.hasConnectedDssClient);
                statusIndicator.title = statusLabel;
                statusIndicator.querySelector(".visually-hidden").textContent = statusLabel;
            }
        } catch (error) {
            console.debug(globalThis.esupMessage("nav.dssClient.statusUnavailable", "Statut Esup-DSS-Client indisponible"), error);
        }
    });
}

document.addEventListener("DOMContentLoaded", () => {
    initDssClientStatus();
}, {once: true});

document.addEventListener("submit", event => {
    const form = event.target.closest("form.es-confirm-submit[data-confirm-message]");
    if (form != null && !window.confirm(form.dataset.confirmMessage)) {
        event.preventDefault();
    }
});
