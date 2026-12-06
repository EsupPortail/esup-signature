import {syncSignLevelRange} from "../ui/SignLevelUi.js?version=@resource.version@";

document.addEventListener("click", event => {
    const showTrigger = event.target.closest(".js-step-menu-show");
    if (showTrigger) {
        const target = document.getElementById(showTrigger.dataset.menuTarget);
        if (target) {
            target.style.display = '';
            if (getComputedStyle(target).display === 'none') {
                target.style.display = 'block';
            }
        }
        return;
    }

    const confirmSubmit = event.target.closest(".js-confirm-submit");
    if (confirmSubmit && !confirm(confirmSubmit.dataset.confirmMessage || "Confirmez-vous cette action ?")) {
        event.preventDefault();
    }
});

document.addEventListener("click", event => {
    if (event.target.closest(".js-stop-propagation")) {
        event.stopPropagation();
    }
});


document.querySelectorAll('.es-step-sign-levels').forEach(container => {
    const stepNumber = container.dataset.esStepNumber;
    const minimum = document.getElementById(`es-id-update-step-min-level-${stepNumber}`);
    const maximum = document.getElementById(`es-id-update-step-max-level-${stepNumber}`);
    const syncLevels = () => syncSignLevelRange(minimum, maximum);
    minimum.addEventListener('change', syncLevels);
    syncLevels();
});
