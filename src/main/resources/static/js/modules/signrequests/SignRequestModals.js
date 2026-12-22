function initSidebarModals() {
    const sidebar = document.getElementById("es-id-sidebar");
    if (!sidebar) {
        return;
    }
    // Keep dialogs outside the offcanvas stacking context and hidden content.
    sidebar.querySelectorAll(".modal").forEach(modal => document.body.appendChild(modal));
    document.addEventListener("show.bs.modal", event => {
        if (!sidebar.classList.contains("show")) {
            return;
        }
        event.preventDefault();
        sidebar.addEventListener("hidden.bs.offcanvas", () => {
            bootstrap.Modal.getOrCreateInstance(event.target).show(event.relatedTarget);
        }, {once: true});
        bootstrap.Offcanvas.getOrCreateInstance(sidebar).hide();
    });
}

function cleanUrlParameter() {
    const urlParams = new URLSearchParams(window.location.search);
    if (!urlParams.has("attachment")) {
        return;
    }
    urlParams.delete("attachment");
    const newUrl = window.location.pathname + (urlParams.toString() ? "?" + urlParams.toString() : "");
    window.history.replaceState({}, document.title, newUrl);
}

function openAttachmentModalIfRequested() {
    const urlParams = new URLSearchParams(window.location.search);
    if (urlParams.get("attachment") !== "true") {
        return;
    }
    const attachmentModal = document.getElementById("es-id-attachment");
    if (!attachmentModal) {
        return;
    }
    const bsModal = new bootstrap.Modal(attachmentModal, {
        backdrop: "static",
        keyboard: false
    });
    bsModal.show();
    cleanUrlParameter();
    attachmentModal.addEventListener("hidden.bs.modal", cleanUrlParameter);
}

document.getElementById("es-id-sign-request-reload")?.addEventListener("click", () => {
    window.location.reload();
});

if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initSidebarModals, {once: true});
    document.addEventListener("DOMContentLoaded", openAttachmentModalIfRequested, {once: true});
} else {
    initSidebarModals();
    openAttachmentModalIfRequested();
}

const unsubscribeForm = document.getElementById("es-id-unsubscribe-form");
let unsubscribeConfirmed = false;
unsubscribeForm?.addEventListener("submit", event => {
    if (unsubscribeConfirmed) {
        return;
    }
    event.preventDefault();
    const submitter = event.submitter;
    esupDialog.confirm({
        title: unsubscribeForm.dataset.confirmTitle,
        message: unsubscribeForm.dataset.confirmMessage,
        relatedTarget: submitter || document.activeElement,
        buttons: {confirm: {label: unsubscribeForm.dataset.confirmTitle}},
        callback: confirmed => {
            if (confirmed && unsubscribeForm.isConnected) {
                unsubscribeConfirmed = true;
                try {
                    if (submitter) {
                        unsubscribeForm.requestSubmit(submitter);
                    } else {
                        unsubscribeForm.requestSubmit();
                    }
                } finally {
                    unsubscribeConfirmed = false;
                }
            }
        }
    });
});
