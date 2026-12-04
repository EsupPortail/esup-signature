function initPhoneInput(phoneInput) {
    if (!phoneInput || phoneInput.dataset.intlPhoneInitialized === "true" || typeof intlTelInput !== "function") {
        return;
    }
    const iti = intlTelInput(phoneInput, {
        allowedNumberTypes: ["FIXED_LINE", "MOBILE"],
        strictMode: true,
        separateDialCode: false,
        numberDisplayFormat: "NATIONAL",
        countryOrder: ["fr"],
        initialCountry: "fr",
        containerClass: "w-100",
        fullscreenParent: phoneInput.closest(".modal"),
        customPlaceholder: () => phoneInput.placeholder,
        uiTranslations: {searchPlaceholder: phoneInput.dataset.searchPlaceholder}
    });
    phoneInput.dataset.intlPhoneInitialized = "true";
    return iti;
}

function initPhoneInputs() {
    document.querySelectorAll(".js-intl-phone-input").forEach(initPhoneInput);
}

if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initPhoneInputs, {once: true});
} else {
    initPhoneInputs();
}


const resendOtpPhoneInputs = new Map();

document.querySelectorAll(".js-resend-otp-phone").forEach(input => {
    resendOtpPhoneInputs.set(input, initPhoneInput(input));
});

const replayModal = document.getElementById("es-replay-notif-modal");
replayModal?.addEventListener("show.bs.modal", event => {
    const recipientId = event.relatedTarget?.dataset.recipientId;
    const internalOnly = event.relatedTarget?.dataset.internalOnly === "true";
    const internalForm = document.getElementById("es-replay-notif-internal");
    internalForm?.classList.toggle("d-none", Boolean(recipientId));
    document.getElementById("es-replay-notif-confirm")?.classList.toggle("d-none", Boolean(recipientId));

    const externalForms = replayModal.querySelectorAll(".es-replay-notif-external");
    const footer = document.getElementById("es-replay-notif-footer");
    externalForms.forEach(form => {
        const formRecipientId = form.dataset.recipientId;
        const selected = formRecipientId === recipientId;
        form.classList.toggle("d-none", internalOnly || (Boolean(recipientId) && !selected));

        const actions = document.getElementById(`es-replay-notif-external-actions-${formRecipientId}`);
        const button = document.getElementById(`es-resend-access-link-confirm-${formRecipientId}`);
        if (selected || (!internalOnly && !recipientId && !internalForm && externalForms.length === 1)) {
            footer.append(button);
            actions.classList.add("d-none");
        } else {
            actions.append(button);
            actions.classList.remove("d-none");
        }
    });
});

replayModal?.addEventListener("submit", async event => {
    const form = event.target;
    if (!form.matches(".es-replay-notif-external")) {
        return;
    }
    event.preventDefault();

    const button = document.getElementById(`es-resend-access-link-confirm-${form.dataset.recipientId}`);
    if (button.disabled) {
        return;
    }
    const phoneInput = form.elements.namedItem("phone");
    const iti = resendOtpPhoneInputs.get(phoneInput);
    const parameters = new URLSearchParams(new FormData(form));
    if (iti) {
        parameters.set("phone", iti.getNumber());
    }
    const methods = form.elements.namedItem("allowedExternalAuths");
    if (methods) {
        parameters.set("allowedExternalAuths", parameters.getAll("allowedExternalAuths").join(","));
    }

    const confirmLabel = button.textContent;
    button.disabled = true;
    button.textContent = button.dataset.sending;
    try {
        const response = await fetch(form.action, {method: "POST", body: parameters});
        if (response.ok) {
            alert(button.dataset.success);
        } else {
            alert(button.dataset.error);
        }
    } catch (error) {
        console.error(error);
        alert(button.dataset.networkError);
    } finally {
        button.disabled = false;
        button.textContent = confirmLabel;
    }
});
