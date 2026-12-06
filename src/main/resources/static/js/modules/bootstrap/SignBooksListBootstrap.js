import {ListSignBooksUi} from "../ui/signbooks/ListSignBooksUi.js?version=@resource.version@";

const mode = document.body.dataset.signbooksMode ?? "user";
const signbooksPath = document.body.dataset.signbooksPath ?? `/${mode}/signbooks`;
const preferenceStorageKey = `esup-${mode}-signbooks-display-mode`;

const mobileViewport = mode === "user" ? window.matchMedia("(max-width: 575.98px)") : null;

function readStoragePreference() {
    try {
        return window.localStorage.getItem(preferenceStorageKey);
    } catch (error) {
        console.debug("LocalStorage indisponible pour la préférence d’affichage des signbooks", error);
        return null;
    }
}

function applyDisplayModePreference() {
    if (window.location.pathname !== signbooksPath) {
        return false;
    }

    const params = new URLSearchParams(window.location.search);
    let changed = false;
    if (mobileViewport?.matches) {
        if (params.get("mobileInfiniteScrolling") !== "true") {
            params.set("mobileInfiniteScrolling", "true");
            changed = true;
        }
    } else {
        if (mobileViewport && params.has("mobileInfiniteScrolling")) {
            params.delete("mobileInfiniteScrolling");
            changed = true;
        }

        const storedMode = readStoragePreference();
        if (storedMode === "infinite" || storedMode === "pagination") {
            const resolvedInfiniteScrolling = String(storedMode === "infinite");
            if (params.get("infiniteScrolling") !== resolvedInfiniteScrolling) {
                params.set("infiniteScrolling", resolvedInfiniteScrolling);
                changed = true;
            }
        }
    }

    if (changed) {
        params.delete("page");
        const queryString = params.toString();
        window.location.replace(window.location.pathname + (queryString ? "?" + queryString : ""));
    }
    return changed;
}

function metaContent(name) {
    return document.querySelector(`meta[name="${name}"]`)?.getAttribute("content") ?? "";
}

function mountDeleteModals() {
    const tableBody = document.getElementById("es-id-sign-request-table");
    const modalHost = document.getElementById("es-id-signbook-delete-modals");
    if (!tableBody || !modalHost) {
        return;
    }

    tableBody.querySelectorAll(".es-signbook-delete-modal-template").forEach(template => {
        const modal = template.content.firstElementChild;
        let trigger;
        modal.addEventListener("show.bs.modal", event => {
            trigger = event.relatedTarget;
        });
        modal.addEventListener("hidden.bs.modal", () => {
            if (!trigger?.isConnected) {
                return;
            }
            const menu = trigger.closest(".dropdown-menu");
            if (menu && !menu.classList.contains("show")) {
                bootstrap.Dropdown.getOrCreateInstance(menu.previousElementSibling).show();
            }
            trigger.focus({preventScroll: true});
        });
        modalHost.append(modal);
        template.remove();
    });
}

function initSignBooksList() {
    mountDeleteModals();
    document.addEventListener("htmx:after:swap", event => {
        if (event.detail.ctx.listSignBooksUi) {
            mountDeleteModals();
        }
    });

    const dataset = document.body.dataset;
    const csrf = {
        headerName: metaContent("_csrf_header"),
        parameterName: metaContent("_csrf_parameter"),
        token: metaContent("_csrf")
    };

    new ListSignBooksUi(
        dataset.statusFilter,
        dataset.infiniteScrolling === "true",
        csrf,
        mode,
        {
            preferenceStorageKey: mobileViewport?.matches ? null : preferenceStorageKey,
            signbooksPath,
            toggleSelector: "#es-id-signbooks-display-mode-switch"
        }
    );
}

mobileViewport?.addEventListener("change", applyDisplayModePreference);

if (!applyDisplayModePreference()) {
    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", initSignBooksList, {once: true});
    } else {
        initSignBooksList();
    }
}

document.getElementById("es-id-signbooks-reload")?.addEventListener("click", () => {
    window.location.reload();
});

document.getElementById("es-id-signbooks-reports")?.addEventListener("click", () => {
    window.location.href = "/user/reports";
});

const confirmedEmptyTrashForms = new WeakSet();

document.addEventListener("submit", event => {
    const form = event.target.closest("form.es-empty-trash-form");
    if (form == null || confirmedEmptyTrashForms.delete(form)) {
        return;
    }

    event.preventDefault();
    const submitter = event.submitter;
    const title = form.dataset.confirmTitle;
    esupDialog.confirm({
        dialogType: "delete",
        title,
        message: form.dataset.confirmMessage,
        relatedTarget: submitter || document.activeElement,
        buttons: {confirm: {label: title}},
        callback: confirmed => {
            if (confirmed && form.isConnected) {
                confirmedEmptyTrashForms.add(form);
                try {
                    form.requestSubmit(submitter);
                } finally {
                    confirmedEmptyTrashForms.delete(form);
                }
            }
        }
    });
});
