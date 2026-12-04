function updatePdfAlertsIndicator() {
    const hasPdfAlerts = document.querySelector(".es-pdf-alert-marker") != null;
    if (!hasPdfAlerts) {
        return;
    }
    document.getElementById("es-id-display-pdf-alerts-dropdown")?.classList.remove("d-none");
    document.getElementById("es-id-infos-btn")?.classList.add("es-form-dirty-indicator");
}

document.getElementById("es-id-infos-btn")?.addEventListener("click", event => {
    event.currentTarget.classList.remove("es-form-dirty-indicator");
});

if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", updatePdfAlertsIndicator, {once: true});
} else {
    updatePdfAlertsIndicator();
}
