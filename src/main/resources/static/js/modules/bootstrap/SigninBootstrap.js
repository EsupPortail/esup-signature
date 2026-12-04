const skipLink = document.getElementById("es-skip-link");
const loginBlock = document.getElementById("es-id-login-block");

if (skipLink != null && loginBlock != null) {
    skipLink.setAttribute("href", window.location.pathname + window.location.search + "#es-id-login-block");
    skipLink.addEventListener("click", event => {
        if (event.defaultPrevented || event.button > 0 || event.ctrlKey || event.metaKey
                || event.altKey || event.shiftKey) return;
        let target = Array.from(loginBlock.querySelectorAll("button")).find(button =>
            !button.disabled && button.getClientRects().length > 0);
        if (target == null) {
            target = document.getElementById("es-id-captcha-input");
        }
        if (target != null && !target.disabled && target.getClientRects().length > 0) {
            event.preventDefault();
            target.focus();
        }
    });
}

document.addEventListener("click", event => {
    const button = event.target.closest(".es-auth-button[data-url]");
    if (!button) {
        return;
    }

    window.location.href = button.dataset.url;
});

const captchaForm = document.querySelector("#es-id-captcha-form");

if (captchaForm) {
    const captchaChallenge = captchaForm.querySelector("#es-id-captcha-challenge");
    const captchaInput = captchaForm.querySelector("#es-id-captcha-input");
    const captchaButton = captchaForm.querySelector("#es-id-captcha-button");
    const captchaMessage = captchaForm.querySelector("#es-id-captcha-message");
    let expectedResult;
    let numberOfTries = 0;

    function randomInteger(minimum, maximum) {
        return Math.floor(Math.random() * (maximum - minimum + 1)) + minimum;
    }

    function refreshChallenge() {
        const firstNumber = randomInteger(1, 9);
        const secondNumber = randomInteger(1, 9);
        expectedResult = firstNumber + secondNumber;
        captchaChallenge.textContent = `${firstNumber} + ${secondNumber} =`;
    }

    function showCaptchaError(message) {
        captchaInput.classList.add("is-invalid");
        captchaInput.setAttribute("aria-invalid", "true");
        captchaMessage.classList.add("text-danger");
        captchaMessage.textContent = message;
    }

    captchaForm.addEventListener("submit", event => {
        event.preventDefault();

        if (Number(captchaInput.value.trim()) === expectedResult) {
            captchaForm.classList.add("d-none");
            loginBlock.classList.remove("d-none");
            loginBlock.querySelector(".es-auth-button")?.focus();
            return;
        }

        numberOfTries++;
        captchaInput.value = "";

        if (numberOfTries >= 3) {
            showCaptchaError("Nombre maximal de tentatives atteint. Rechargez la page pour réessayer.");
            captchaInput.disabled = true;
            captchaButton.disabled = true;
            return;
        }

        showCaptchaError("Résultat incorrect, veuillez réessayer.");
        refreshChallenge();
        captchaInput.focus();
    });

    refreshChallenge();
}
