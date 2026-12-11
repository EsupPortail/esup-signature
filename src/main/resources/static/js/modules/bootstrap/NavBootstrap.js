function initDssClientStatus() {
    const userInfos = document.getElementById("es-id-user-infos");
    const statusContainer = document.getElementById("es-id-navbar-dss-client-status");
    const statusIndicator = document.getElementById("es-id-navbar-dss-client-indicator");
    if (!userInfos || !statusContainer) {
        return;
    }

    let localClientAvailable = false;
    let connectedDssClient = statusIndicator?.classList.contains("text-bg-success") === true;
    const updateStatus = () => {
        const available = connectedDssClient || localClientAvailable;
        let badgeClass = "text-bg-secondary";
        let badgeLabel = globalThis.esupMessage("nav.status.disconnected");
        let statusLabel = globalThis.esupMessage("nav.dssClient.disconnected");
        if (available) {
            badgeClass = "text-bg-success";
            badgeLabel = globalThis.esupMessage("nav.status.connected");
            statusLabel = globalThis.esupMessage("nav.dssClient.connected");
        }
        const badge = statusContainer.querySelector(".badge");
        badge.textContent = badgeLabel;
        badge.className = `badge ${badgeClass}`;
        if (statusIndicator) {
            statusIndicator.classList.remove("text-bg-light", "text-muted");
            statusIndicator.classList.toggle("text-bg-success", available);
            statusIndicator.classList.toggle("text-bg-secondary", !available);
            statusIndicator.title = statusLabel;
            statusIndicator.querySelector(".visually-hidden").textContent = statusLabel;
        }
    };
    document.addEventListener("es:nexu-client-availability", event => {
        localClientAvailable = event.detail.available;
        updateStatus();
    });
    userInfos.addEventListener("show.bs.collapse", async () => {
        try {
            const response = await fetch("/nexu-sign/dss-client-status");
            if (!response.ok) {
                return;
            }
            const status = await response.json();
            connectedDssClient = status.hasConnectedDssClient;
            updateStatus();
        } catch (error) {
            console.debug(globalThis.esupMessage("nav.dssClient.statusUnavailable"), error);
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
