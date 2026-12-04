let iti = null;

function initPhoneInput() {
    const phoneInput = document.getElementById("es-id-otp-phone");
    if (phoneInput == null || typeof intlTelInput !== "function") {
        return;
    }

    phoneInput.addEventListener("focus", () => {
        if (phoneInput.value.includes("*")) {
            phoneInput.value = "";
        }
    });

    iti = intlTelInput(phoneInput, {
        allowedNumberTypes: ["FIXED_LINE", "MOBILE"],
        strictMode: true,
        separateDialCode: false,
        initialCountry: "fr",
        numberDisplayFormat: "NATIONAL",
        countryOrder: ["fr"],
        customPlaceholder: () => phoneInput.placeholder,
        uiTranslations: {searchPlaceholder: phoneInput.dataset.searchPlaceholder},
    });
}

function initPhoneForm() {
    document.getElementById("es-id-otp-phone-form")?.addEventListener("submit", async function(e) {
        e.preventDefault();
        const form = e.currentTarget;
        const phoneInput = form.querySelector("#es-id-otp-phone");
        const sendCode = form.querySelector("#es-id-otp-send-code");
        if (phoneInput != null) {
            phoneInput.disabled = true;
        }
        sendCode.disabled = true;
        const formData = new FormData();

        if (iti != null && phoneInput != null && !phoneInput.value.includes("*")) {
            formData.append("phone", iti.getNumber());
        } else {
            formData.append("phone", "");
        }
        formData.append("urlId", form.querySelector("[name=\"urlId\"]").value);
        formData.append("_csrf", form.querySelector("[name=\"_csrf\"]").value);
        const passwordInput = document.getElementById("es-id-otp-password");
        try {
            const response = await fetch("/otp-access/phone", {
                method: "POST",
                headers: {
                    "X-CSRF-TOKEN": formData.get("_csrf")
                },
                body: formData
            });
            if (!response.ok) throw new Error(await response.text());
            const data = await response.json();
            const prefix = document.getElementById("es-id-otp-prefix");
            prefix.classList.add("invisible");
            if (/^[0-9]{3}$/.test(data.prefix)) {
                prefix.textContent = data.prefix + " -";
                prefix.classList.remove("invisible");
            }
            if (data.message !== "") {
                esupDialog.alert({
                    dialogType: 'confirm',
                    message: data.message,
                    callback: function () {
                        passwordInput.disabled = false;
                        document.getElementById("es-id-otp-confirm").disabled = false;
                        setTimeout(() => {
                            passwordInput.focus();
                        }, 50);
                    }
                });
            }
        } catch (error) {
            esupDialog.alert({
                dialogType: 'error',
                message: error.message,
                callback: function () {
                    if (phoneInput != null) {
                        phoneInput.disabled = false;
                    }
                    sendCode.disabled = false;
                }
            });
        }
    });
}

document.addEventListener("DOMContentLoaded", () => {
    initPhoneInput();
    initPhoneForm();
}, {once: true});
