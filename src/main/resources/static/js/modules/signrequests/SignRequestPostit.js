const unevaluatedInlineMarker = "[[";

function metaContent(name) {
    return document.querySelector(`meta[name="${name}"]`)?.getAttribute("content") ?? "";
}

function showPostitSnackbar(message, type) {
    if (typeof window.showSnackbar === "function") {
        window.showSnackbar(message, type, {delay: type === "dark" ? 2000 : 4000});
    } else {
        console[type === "error" ? "error" : "info"](message);
    }
}

function isInvalidPostitId(postitId) {
    return !postitId || /\$\{/.test(postitId) || postitId.includes(unevaluatedInlineMarker);
}

function postitUrl(action, postitId) {
    const profilePath = document.body.dataset.esupSignrequestProfilePath || "user";
    const signRequestId = document.body.dataset.esupSignrequestId || "0";
    return `/${profilePath}/signrequests/comment-ajax/${signRequestId}/${action}/${postitId}`;
}

function csrfHeaders() {
    return {
        [metaContent("_csrf_header") || "X-CSRF-TOKEN"]: metaContent("_csrf"),
        "Accept": "application/json",
        "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8",
        "X-Requested-With": "XMLHttpRequest"
    };
}

window.postitSaveAjax = async function(event, button) {
    if (event) {
        event.preventDefault();
        event.stopPropagation();
    }
    const saveBtn = button || (event?.target ? event.target.closest(".postit-save-ajax") : null);
    if (!saveBtn) return false;
    const container = saveBtn.closest(".es-postit-edit-form");
    if (!container) return false;
    const textarea = container.querySelector('textarea[name="comment"]') || container.querySelector("textarea");
    const postitId = saveBtn.dataset.postitId || container.dataset.postitId || (container.id || "").replace("postit-", "") || "";
    if (isInvalidPostitId(postitId)) return false;
    saveBtn.disabled = true;
    let errorMessage = "Erreur lors de la mise à jour du postit";
    try {
        const resp = await fetch(postitUrl("update", postitId), {
            method: "POST",
            redirect: "error",
            headers: csrfHeaders(),
            body: new URLSearchParams({comment: textarea ? textarea.value : ""}).toString()
        });
        if (!resp.ok) {
            const payload = await resp.json();
            errorMessage = payload.message || errorMessage;
            throw new Error(`HTTP ${resp.status}`);
        }
        const payload = await resp.json();
        saveBtn.classList.add("disabled");
        setTimeout(() => saveBtn.classList.remove("disabled"), 800);
        showPostitSnackbar(payload.message || "Post-it modifié", "success");
    } catch (error) {
        console.error(error);
        showPostitSnackbar(errorMessage, "error");
    } finally {
        saveBtn.disabled = false;
    }
    return false;
};

window.postitDeleteAjax = async function(event, button) {
    if (event) {
        event.preventDefault();
        event.stopPropagation();
    }
    const delBtn = button || (event?.target ? event.target.closest(".postit-delete-ajax") : null);
    if (!delBtn) return false;
    if (!confirm("Confirmez-vous la suppression ?")) return false;
    const postitId = delBtn.dataset.postitId || "";
    if (isInvalidPostitId(postitId)) return false;
    delBtn.disabled = true;
    let errorMessage = "Erreur lors de la suppression du postit";
    try {
        const resp = await fetch(postitUrl("delete", postitId), {
            method: "POST",
            redirect: "error",
            headers: csrfHeaders(),
            body: ""
        });
        if (!resp.ok) {
            const payload = await resp.json();
            errorMessage = payload.message || errorMessage;
            throw new Error(`HTTP ${resp.status}`);
        }
        const payload = await resp.json();
        delBtn.closest(".es-postit-global")?.remove();
        showPostitSnackbar(payload.message || "Post-it supprimé", "dark");
    } catch (error) {
        console.error(error);
        showPostitSnackbar(errorMessage, "error");
    } finally {
        delBtn.disabled = false;
    }
    return false;
};

document.addEventListener("click", event => {
    const saveBtn = event.target.closest(".postit-save-ajax");
    if (saveBtn) {
        window.postitSaveAjax(event, saveBtn);
        return;
    }
    const delBtn = event.target.closest(".postit-delete-ajax");
    if (delBtn) {
        window.postitDeleteAjax(event, delBtn);
    }
});
