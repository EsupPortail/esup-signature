import {createSlimSelect} from "../utils/SlimSelect.js?version=@resource.version@";
export function syncSignTypeDescription(signTypeSelect) {
    if (!signTypeSelect) {
        return;
    }

    const descriptionsContainer = signTypeSelect
        .closest('.form-group')
        ?.querySelector('[data-es-sign-type-descriptions]');
    if (!descriptionsContainer) {
        return;
    }

    descriptionsContainer.querySelectorAll('[data-es-sign-type-description]').forEach(description => {
        description.classList.toggle('d-none', description.dataset.esSignTypeDescription !== signTypeSelect.value);
    });
}

export function syncSignLevelControls(signTypeSelect, levelsContainer, minLevelSelect, maxLevelSelect) {
    syncSignTypeDescription(signTypeSelect);
    if (!signTypeSelect || !levelsContainer || !minLevelSelect || !maxLevelSelect) {
        return;
    }

    const signType = signTypeSelect.value;
    const hidden = signType === "hiddenVisa";
    const lockedToSimple = signType === "visa" || hidden;

    levelsContainer.classList.toggle("d-none", hidden);
    levelsContainer.style.display = hidden ? "none" : "";

    if (lockedToSimple) {
        minLevelSelect.value = "simple";
        maxLevelSelect.value = "simple";
    }

    syncSignLevelRange(minLevelSelect, maxLevelSelect, lockedToSimple);
}

export function syncSignLevelRange(minLevelSelect, maxLevelSelect, lockedToSimple = false) {
    const signLevelRanks = {
        simple: 2,
        advanced: 3,
        qualified: 4
    };
    const minLevelRank = signLevelRanks[minLevelSelect.value] ?? 0;

    Array.from(minLevelSelect.options).forEach(option => {
        const disabled = lockedToSimple && option.value !== "simple";
        if (option.disabled !== disabled) option.disabled = disabled;
    });
    Array.from(maxLevelSelect.options).forEach(option => {
        const optionRank = signLevelRanks[option.value] ?? 0;
        const disabled = (lockedToSimple && option.value !== "simple") || optionRank < minLevelRank;
        if (option.disabled !== disabled) option.disabled = disabled;
    });

    if ((signLevelRanks[maxLevelSelect.value] ?? 0) < minLevelRank) {
        maxLevelSelect.value = minLevelSelect.value;
    }
    initSignLevelSelect(minLevelSelect);
    initSignLevelSelect(maxLevelSelect);
}

export function initSignLevelSelect(select) {
    if (!select.classList.contains('es-sign-level-select') || select.slim || typeof SlimSelect === 'undefined') {
        return;
    }
    createSlimSelect({
        select,
        settings: {
            showSearch: false,
            allowDeselect: false,
            closeOnSelect: true,
            contentPosition: 'relative',
            contentLocation: select.parentElement
        }
    });
}
