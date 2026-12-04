document.getElementById("es-id-print-last-file-button")?.addEventListener("click", event => {
    const printUrl = event.currentTarget.dataset.printUrl;
    if (!printUrl) {
        return;
    }
    const printWindow = window.open(printUrl, "", "");
    if (printWindow != null) {
        setTimeout(() => printWindow.print(), 500);
    }
});
