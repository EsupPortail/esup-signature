import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";
import {setStyles} from "../../utils/DomGeometry.js?version=@resource.version@";
export class SpotManager {

    static addControllers = new Map();

    constructor(state, options = {}) {
        this.state = state;
        this.spotAddEnabled = false;
        this.stepDefinitions = this.buildStepDefinitions();
        this.activeWorkspaceScope = [];
        this.preservedWorkspaceVisualScope = [];
        this.preservedSidebarScope = [];
        this.options = {
            spotAddNamespace: options.spotAddNamespace ?? ".spotManagerAdd",
            canAddSpot: options.canAddSpot ?? (() => false),
            getSpots: options.getSpots ?? (() => []),
            setSpots: options.setSpots ?? (() => {}),
            getCurrentSignRequestParamses: options.getCurrentSignRequestParamses ?? (() => []),
            setCurrentSignRequestParamses: options.setCurrentSignRequestParamses ?? (() => {}),
            getCurrentStepNumber: options.getCurrentStepNumber ?? (() => null),
            isSignable: options.isSignable ?? (() => false),
            getCurrentSignType: options.getCurrentSignType ?? (() => null),
            getUserName: options.getUserName ?? (() => null),
            getFormId: options.getFormId ?? (() => null),
            getSignRequestId: options.getSignRequestId ?? (() => null),
            getCsrf: options.getCsrf ?? (() => null),
            getPdfViewer: options.getPdfViewer ?? (() => null),
            setToolsDisabled: options.setToolsDisabled ?? (() => {}),
            setInsertActionsDisabled: options.setInsertActionsDisabled ?? (() => {}),
            setSignSpacesDroppableEnabled: options.setSignSpacesDroppableEnabled ?? (() => {}),
            setSpotActionButtonsDisabled: options.setSpotActionButtonsDisabled ?? (() => {}),
            exitCommentAddMode: options.exitCommentAddMode ?? (() => {}),
            startSpotPlacement: options.startSpotPlacement ?? (() => {}),
            refreshSignFields: options.refreshSignFields ?? (() => {}),
            refreshSpotActionAvailability: options.refreshSpotActionAvailability ?? (() => {}),
            removeSignSpaceBySpotId: options.removeSignSpaceBySpotId ?? (() => {}),
            lockSigns: options.lockSigns ?? (() => {}),
            getEditable: options.getEditable ?? (() => false)
        };
    }

    activateSpotAddMode() {
        this.spotAddEnabled = true;
        const pdfViewer = this.options.getPdfViewer();
        const workspace = document.getElementById("es-id-workspace-pdf");
        const sidebarRoots = document.querySelectorAll(".es-signrequest-main-content #es-id-sidebar, .es-signrequest-main-content > .es-sidebar");
        this.preservedSidebarScope = [];
        for (const root of sidebarRoots) {
            for (let element = root; element != null && !element.matches(".es-signrequest-main-content"); element = element.parentElement) {
                if (!this.preservedSidebarScope.includes(element)) this.preservedSidebarScope.push(element);
            }
        }
        const mainContent = workspace?.closest("#es-id-content");
        this.activeWorkspaceScope = [];
        if (mainContent != null && workspace != null) {
            this.activeWorkspaceScope = [...mainContent.children].filter(element => element !== workspace && element.contains(workspace));
        }
        this.preservedWorkspaceVisualScope = [];
        for (let element = workspace; element != null && element.id !== "es-id-content"; element = element.parentElement) {
            this.preservedWorkspaceVisualScope.push(element);
        }
        for (const element of this.activeWorkspaceScope) element.classList.add("es-spot-add-scope");
        document.body.classList.add("es-spot-add-mode");
        for (const element of document.querySelectorAll('.es-signrequest-main-content *')) element.style.pointerEvents = 'none';
        for (const element of document.querySelectorAll('#es-id-tools, #es-id-tools *')) element.style.pointerEvents = 'auto';
        for (const element of document.querySelectorAll('#es-id-workspace-pdf, #es-id-workspace-pdf *')) element.style.pointerEvents = 'auto';
        for (const element of this.preservedSidebarScope) {
            setStyles(element, {opacity: 1, filter: 'none', pointerEvents: 'auto'});
            for (const child of element.querySelectorAll('*')) child.style.pointerEvents = 'auto';
        }
        for (const element of this.preservedWorkspaceVisualScope) setStyles(element, {opacity: 1, filter: 'none'});
        for (const element of document.querySelectorAll("#es-id-cross_999999, #es-id-cross_999999 *")) element.style.pointerEvents = "auto";
        for (const element of document.querySelectorAll("#es-id-spot-modal, #es-id-spot-modal *")) element.style.pointerEvents = "auto";
        for (const element of document.querySelectorAll("#es-id-spot-modal .ss-main, #es-id-spot-modal .ss-main *, .ss-content, .ss-content *")) element.style.pointerEvents = "auto";
        for (const element of document.querySelectorAll(".textLayer")) element.classList.add("es-text-disable-selection");
    }

    deactivateSpotAddMode() {
        this.spotAddEnabled = false;
        const pdfViewer = this.options.getPdfViewer();
        document.body.classList.remove("es-spot-add-mode");
        for (const element of this.activeWorkspaceScope) element.classList.remove("es-spot-add-scope");
        this.activeWorkspaceScope = [];
        for (const element of this.preservedWorkspaceVisualScope) setStyles(element, {opacity: '', filter: ''});
        this.preservedWorkspaceVisualScope = [];
        for (const element of this.preservedSidebarScope) {
            setStyles(element, {opacity: '', filter: '', pointerEvents: ''});
            for (const child of element.querySelectorAll('*')) child.style.pointerEvents = '';
        }
        this.preservedSidebarScope = [];
        if (pdfViewer?.pdfDiv != null) {
            pdfViewer.pdfDiv.style.cursor = 'default';
        }
        for (const element of document.querySelectorAll('.es-signrequest-main-content *')) element.style.pointerEvents = '';
        for (const element of document.querySelectorAll(".textLayer")) element.classList.remove("es-text-disable-selection");
    }

    exitSpotAddMode() {
        this.addController?.abort();
        this.options.setToolsDisabled(false);
        this.options.setInsertActionsDisabled(false);
        this.options.setSignSpacesDroppableEnabled(true);
        this.deactivateSpotAddMode();
        this.options.setSpotActionButtonsDisabled(false);
    }

    cancelSpotAddMode() {
        const deleteBtn = document.getElementById("es-id-delete-add-spot");
        if (deleteBtn != null) {
            deleteBtn.click();
            return;
        }
        this.exitSpotAddMode();
    }

    changeSpotStep() {
        const stepNumber = this.getSpotStepField()?.value;
        for (const element of document.querySelectorAll('[id^="liveStep-"] .es-step-vertical-content')) {
            element.classList.remove("bg-success", "bg-secondary-subtle");
            element.classList.add("bg-light");
        }
        for (const element of document.getElementById("liveStep-" + stepNumber)?.querySelectorAll(".es-step-vertical-content") ?? []) {
            element.classList.remove("bg-light", "bg-secondary-subtle");
            element.classList.add("bg-secondary");
        }
        this.refreshSpotRecipientOptions();
    }

    getSpotStepField() {
        return document.querySelector("[name='spotStepNumber']");
    }

    getSpotRecipientField() {
        return document.querySelector("[name='recipientId']");
    }

    buildStepDefinitions() {
        const rawSteps = Array.isArray(this.state?.signUiDto?.steps)
            ? this.state.signUiDto.steps
            : Array.isArray(this.state?.backDto?.steps)
                ? this.state.backDto.steps
                : [];
        if (rawSteps.length > 0) {
            return rawSteps.map((step, index) => ({
                stepNumber: String(index + 1),
                allSignToComplete: step?.allSignToComplete === true,
                multiSign: step?.multiSign !== false,
                recipients: Array.isArray(step?.recipients)
                    ? step.recipients
                        .filter(recipient => recipient?.id != null)
                        .map(recipient => ({
                            id: String(recipient.id),
                            userId: recipient?.user?.id != null ? String(recipient.user.id) : null,
                            label: recipient?.user?.email ?? `Destinataire #${recipient.id}`
                        }))
                    : []
            }));
        }

        const recipientOptions = this.getSpotRecipientField()?.querySelectorAll("option[data-step-number]") ?? [];
        const recipientsByStep = new Map();
        recipientOptions.forEach(option => {
            const stepNumber = option.getAttribute("data-step-number");
            const value = option.getAttribute("value");
            if (stepNumber == null || value == null || value === "") {
                return;
            }
            if (!recipientsByStep.has(stepNumber)) {
                recipientsByStep.set(stepNumber, []);
            }
            recipientsByStep.get(stepNumber).push({
                id: String(value),
                label: option.textContent
            });
        });

        const stepField = this.getSpotStepField();
        if (stepField == null) {
            return [];
        }

        const definitions = [];
        if (stepField.matches("select")) {
            stepField.querySelectorAll("option[value]").forEach(option => {
                const value = option.getAttribute("value") ?? "";
                if (value === "") {
                    return;
                }
                definitions.push({
                    stepNumber: String(value),
                    allSignToComplete: option.getAttribute("data-es-all-sign-to-complete") === "true",
                    multiSign: option.getAttribute("data-es-multi-sign") !== "false",
                    recipients: recipientsByStep.get(String(value)) ?? []
                });
            });
            return definitions;
        }

        return [{
            stepNumber: String(stepField.value ?? stepField.getAttribute("value") ?? "1"),
            allSignToComplete: stepField.getAttribute("data-es-all-sign-to-complete") === "true",
            multiSign: stepField.getAttribute("data-es-multi-sign") !== "false",
            recipients: recipientsByStep.get(String(stepField.value ?? stepField.getAttribute("value") ?? "1")) ?? []
        }];
    }

    getStepDefinition(stepNumber) {
        return this.stepDefinitions.find(step => step.stepNumber === String(stepNumber)) ?? null;
    }

    getStepRecipients(stepNumber) {
        return this.getStepDefinition(stepNumber)?.recipients ?? [];
    }

    getCurrentFrontUserId() {
        const candidates = [];
        candidates.push(this.state?.frontDto?.user?.id ?? null);
        candidates.push(this.state?.showDataFlow?.front?.user?.id ?? null);
        try {
            const rawUiMe = sessionStorage.getItem('uiMe');
            const uiMe = rawUiMe ? JSON.parse(rawUiMe) : null;
            candidates.push(uiMe?.user?.id ?? null);
            candidates.push(uiMe?.authUser?.id ?? null);
        } catch (error) {
            // Ignore malformed session data.
        }
        if (typeof window !== "undefined" && window.user != null) {
            candidates.push(window.user.id ?? null);
        }
        for (let i = 0; i < candidates.length; i++) {
            const parsedUserId = parseInt(candidates[i], 10);
            if (Number.isFinite(parsedUserId)) {
                return parsedUserId;
            }
        }
        return null;
    }

    getCurrentUserRecipientIds(stepNumber) {
        const currentUserId = this.getCurrentFrontUserId();
        if (!Number.isFinite(currentUserId)) {
            return new Set();
        }
        return new Set(
            this.getStepRecipients(stepNumber)
                .filter(recipient => parseInt(recipient?.userId, 10) === currentUserId)
                .map(recipient => parseInt(recipient?.id, 10))
                .filter(recipientId => Number.isFinite(recipientId))
        );
    }

    getSoleCurrentStepRecipientId(stepNumber) {
        const recipients = this.getStepRecipients(stepNumber)
            .map(recipient => parseInt(recipient?.id, 10))
            .filter(recipientId => Number.isFinite(recipientId));
        return recipients.length === 1 ? recipients[0] : null;
    }

    canCurrentUserUseSpot(spot) {
        const spotStepNumber = parseInt(spot?.stepNumber, 10);
        const currentStepNumber = parseInt(this.options.getCurrentStepNumber(), 10);
        if (!Number.isFinite(spotStepNumber) || !Number.isFinite(currentStepNumber) || spotStepNumber !== currentStepNumber) {
            return false;
        }

        const spotRecipientId = parseInt(spot?.recipientId, 10);
        if (!Number.isFinite(spotRecipientId)) {
            return true;
        }

        const currentUserRecipientIds = this.getCurrentUserRecipientIds(spotStepNumber);
        if (currentUserRecipientIds.has(spotRecipientId)) {
            return true;
        }

        const currentParams = Array.isArray(this.options.getCurrentSignRequestParamses())
            ? this.options.getCurrentSignRequestParamses()
            : [];
        if (currentParams.some(param => parseInt(param?.recipientId, 10) === spotRecipientId)) {
            return true;
        }

        const soleRecipientId = this.getSoleCurrentStepRecipientId(spotStepNumber);
        return Number.isFinite(soleRecipientId)
            && soleRecipientId === spotRecipientId
            && this.options.isSignable();
    }

    getStepMetadata(stepNumber) {
        const stepDefinition = this.getStepDefinition(stepNumber);
        if (stepDefinition != null) {
            return {
                allSignToComplete: stepDefinition.allSignToComplete === true,
                multiSign: stepDefinition.multiSign !== false,
                recipientCount: stepDefinition.recipients.length
            };
        }

        const spotStepNumber = this.getSpotStepField();
        if (spotStepNumber == null) {
            return {allSignToComplete: false, multiSign: true, recipientCount: 0};
        }

        let source = spotStepNumber;
        if (spotStepNumber.matches("select")) {
            source = [...spotStepNumber.options].find(option => option.value === String(stepNumber));
            if (source == null) {
                return {allSignToComplete: false, multiSign: true, recipientCount: 0};
            }
        }

        const fallbackRecipients = [...(this.getSpotRecipientField()?.querySelectorAll("option[data-step-number]") ?? [])]
            .filter(option => option.dataset.stepNumber === String(stepNumber) && (option.getAttribute("value") ?? "") !== "").length;
        const recipientCount = parseInt(source.getAttribute("data-es-recipient-count"), 10);
        return {
            allSignToComplete: source.getAttribute("data-es-all-sign-to-complete") === "true",
            multiSign: source.getAttribute("data-es-multi-sign") !== "false",
            recipientCount: Number.isFinite(recipientCount) ? recipientCount : fallbackRecipients
        };
    }

    stepRequiresRecipientSelection(stepNumber) {
        const metadata = this.getStepMetadata(stepNumber);
        return metadata.recipientCount > 1 && metadata.allSignToComplete === true;
    }

    isStepAvailableForSpot(stepNumber) {
        const metadata = this.getStepMetadata(stepNumber);
        if (metadata.multiSign !== false) {
            return true;
        }
        const spots = Array.isArray(this.options.getSpots()) ? this.options.getSpots() : [];
        const stepSpots = spots.filter(spot => String(spot?.stepNumber ?? "") === String(stepNumber));
        if (!this.stepRequiresRecipientSelection(stepNumber)) {
            return stepSpots.length === 0;
        }
        if (stepSpots.some(spot => spot?.recipientId == null)) {
            return false;
        }
        const occupiedRecipientCount = new Set(
            stepSpots
                .map(spot => spot?.recipientId)
                .filter(recipientId => recipientId != null)
                .map(recipientId => String(recipientId))
        ).size;
        return metadata.recipientCount === 0 || occupiedRecipientCount < metadata.recipientCount;
    }

    hasAvailableSpotTarget() {
        const spotStepNumber = this.getSpotStepField();
        if (spotStepNumber == null) {
            return true;
        }
        if (!spotStepNumber.matches("select")) {
            return this.isStepAvailableForSpot(spotStepNumber.value ?? spotStepNumber.getAttribute("value") ?? "1");
        }
        return [...spotStepNumber.querySelectorAll("option[value]")]
            .some(option => {
                const value = option.getAttribute("value") ?? "";
                return value !== ""
                    && !option.matches("[data-placeholder='true']")
                    && this.isStepAvailableForSpot(value);
            });
    }

    syncSlimSelect(selectField, items, selectedValue) {
        const slim = selectField?.slim;
        if (slim != null && typeof slim.setData === "function") {
            items.forEach(item => {
                item.selected = item.value === selectedValue;
            });
            slim.setData(items);
            if (typeof slim.setSelected === "function") {
                slim.setSelected(selectedValue);
            }
        }
    }

    rebuildRecipientFieldOptions(recipientField, recipients, selectedValue, occupiedRecipientIds, hasGenericSpot, multiSign) {
        const options = cloneTemplate('es-id-spot-recipient-template');
        const slimData = [{
            text: options.firstElementChild.textContent,
            value: "",
            disabled: false,
            placeholder: true,
            selected: false
        }];

        recipients.forEach(recipient => {
            const value = String(recipient.id);
            const disabled = multiSign === false && (hasGenericSpot || occupiedRecipientIds.has(value));
            const option = cloneTemplate('es-id-spot-recipient-option-template').firstElementChild;
            option.value = value;
            option.disabled = disabled;
            option.textContent = recipient.label;
            options.append(option);
            slimData.push({
                text: recipient.label,
                value,
                disabled,
                placeholder: false,
                selected: false
            });
        });

        recipientField.replaceChildren(options);
        const nextValue = slimData.some(item => item.value === selectedValue && item.disabled !== true) ? selectedValue : "";
        recipientField.value = nextValue;
        this.syncSlimSelect(recipientField, slimData, nextValue);
        return nextValue;
    }

    refreshSpotRecipientOptions() {
        const recipientField = this.getSpotRecipientField();
        const recipientWrapper = document.getElementById("es-id-div-spot-recipient-id");
        const spotStepNumber = this.getSpotStepField();
        if (recipientField == null || recipientWrapper == null || spotStepNumber == null) {
            return;
        }

        const stepValue = spotStepNumber.value ?? "";
        const requiresRecipient = stepValue !== "" && this.stepRequiresRecipientSelection(stepValue);
        let nextValue = recipientField.value ?? "";
        const spots = Array.isArray(this.options.getSpots()) ? this.options.getSpots() : [];
        const stepSpots = spots.filter(spot => String(spot?.stepNumber ?? "") === String(stepValue));
        const hasGenericSpot = stepSpots.some(spot => spot?.recipientId == null);
        const occupiedRecipientIds = new Set(
            stepSpots
                .map(spot => spot?.recipientId)
                .filter(recipientId => recipientId != null)
                .map(recipientId => String(recipientId))
        );
        const recipients = requiresRecipient ? this.getStepRecipients(stepValue) : [];
        recipientField.required = requiresRecipient;
        recipientField.disabled = !requiresRecipient;
        recipientWrapper.classList.toggle("d-none", !requiresRecipient);
        if (!requiresRecipient) {
            nextValue = "";
            recipientField.replaceChildren(cloneTemplate('es-id-spot-recipient-template'));
            recipientField.value = "";
            this.syncSlimSelect(recipientField, [{
                text: recipientField.querySelector("option").textContent,
                value: "",
                disabled: false,
                placeholder: true,
                selected: false
            }], "");
            return;
        }

        const metadata = this.getStepMetadata(stepValue);
        nextValue = this.rebuildRecipientFieldOptions(recipientField, recipients, nextValue, occupiedRecipientIds, hasGenericSpot, metadata.multiSign);
        recipientField.value = nextValue;
    }

    refreshSpotStepOptions() {
        const spotStepNumber = this.getSpotStepField();
        if (spotStepNumber == null || spotStepNumber.getAttribute("type") === "hidden") {
            this.refreshSpotRecipientOptions();
            return;
        }

        const spots = Array.isArray(this.options.getSpots()) ? this.options.getSpots() : [];

        let nextValue = spotStepNumber.value ?? "";
        const slimData = [];

        spotStepNumber.querySelectorAll("option").forEach(option => {
            const value = option.getAttribute("value") ?? "";
            const isPlaceholder = option.matches("[data-placeholder='true']");
            const stepSpots = spots.filter(spot => String(spot?.stepNumber ?? "") === value);
            let shouldDisable = false;
            if (!isPlaceholder && value !== "") {
                const metadata = this.getStepMetadata(value);
                if (metadata.multiSign === false && this.stepRequiresRecipientSelection(value)) {
                    const hasGenericSpot = stepSpots.some(spot => spot?.recipientId == null);
                    const occupiedRecipientCount = new Set(
                        stepSpots
                            .map(spot => spot?.recipientId)
                            .filter(recipientId => recipientId != null)
                            .map(recipientId => String(recipientId))
                    ).size;
                    shouldDisable = hasGenericSpot || (metadata.recipientCount > 0 && occupiedRecipientCount >= metadata.recipientCount);
                } else if (metadata.multiSign === false) {
                    shouldDisable = stepSpots.length > 0;
                }
            }
            option.disabled = shouldDisable;
            slimData.push({
                text: option.textContent,
                value: value,
                disabled: shouldDisable,
                placeholder: isPlaceholder,
                selected: false
            });
            if (value === nextValue && shouldDisable) {
                nextValue = "";
            }
        });

        spotStepNumber.value = nextValue;
        this.syncSlimSelect(spotStepNumber, slimData, nextValue);
        this.refreshSpotRecipientOptions();
    }

    filterSpotsNotCurrentStep(spots) {
        const currentStep = parseInt(this.options.getCurrentStepNumber(), 10);
        if (!Number.isFinite(currentStep)) {
            return spots;
        }
        return spots.filter(spot => {
            const step = parseInt(spot?.stepNumber, 10);
            if (!Number.isFinite(step)) {
                return true;
            }
            return step > currentStep;
        });
    }

    findSpotIdForSignParams(signParams) {
        if (signParams != null && signParams.id != null && Number.isFinite(parseInt(signParams.id, 10))) {
            return parseInt(signParams.id, 10);
        }
        const spots = this.options.getSpots();
        if (!Array.isArray(spots)) {
            return null;
        }
        const page = parseInt(signParams.signPageNumber, 10);
        const x = parseInt(signParams.xPos, 10);
        const y = parseInt(signParams.yPos, 10);
        const width = parseInt(signParams.signWidth, 10);
        const height = parseInt(signParams.signHeight, 10);
        for (let i = 0; i < spots.length; i++) {
            const spot = spots[i];
            const samePosition = parseInt(spot.signPageNumber, 10) === page && parseInt(spot.xPos, 10) === x && parseInt(spot.yPos, 10) === y;
            const sameSize = !Number.isFinite(width) || !Number.isFinite(height)
                || (parseInt(spot.signWidth, 10) === width && parseInt(spot.signHeight, 10) === height);
            if (samePosition && sameSize) {
                return spot.id;
            }
        }
        return null;
    }

    onSpotSaved(spotData) {
        if (spotData == null) {
            return;
        }
        const spots = Array.isArray(this.options.getSpots()) ? [...this.options.getSpots()] : [];
        for (const element of document.querySelectorAll(".es-step-vertical-content")) {
            element.classList.remove("bg-success", "bg-secondary-subtle");
            element.classList.add("bg-light");
        }
        this.exitSpotAddMode();

        const spotId = parseInt(spotData.id, 10);
        const spotStep = parseInt(spotData.stepNumber, 10);
        const normalizedSpot = {
            id: spotId,
            signPageNumber: parseInt(spotData.signPageNumber, 10),
            xPos: parseInt(spotData.xPos, 10),
            yPos: parseInt(spotData.yPos, 10),
            signWidth: parseInt(spotData.signWidth, 10),
            signHeight: parseInt(spotData.signHeight, 10),
            stepNumber: spotStep,
            recipientId: spotData.recipientId != null && Number.isFinite(parseInt(spotData.recipientId, 10))
                ? parseInt(spotData.recipientId, 10)
                : null
        };

        const existingSpotIdx = spots.findIndex(spot => parseInt(spot?.id, 10) === spotId);
        if (existingSpotIdx >= 0) {
            spots[existingSpotIdx] = {...spots[existingSpotIdx], ...normalizedSpot};
        } else {
            spots.push(normalizedSpot);
        }
        this.options.setSpots(spots);
        this.refreshSpotStepOptions();
        this.options.refreshSpotActionAvailability();

        if (this.options.isSignable() && this.canCurrentUserUseSpot(normalizedSpot)) {
            this.options.removeSignSpaceBySpotId(spotId);
            const currentParams = Array.isArray(this.options.getCurrentSignRequestParamses())
                ? [...this.options.getCurrentSignRequestParamses()]
                : [];
            const alreadyCurrent = currentParams.some(param => parseInt(param?.id, 10) === spotId);
            if (!alreadyCurrent) {
                currentParams.push({...normalizedSpot, ready: false, documentOverlayZIndex: spotData.documentOverlayZIndex});
                this.options.setCurrentSignRequestParamses(currentParams);
            }
        }
        this.options.refreshSignFields();
    }

    onSpotDeleted(spotId) {
        const parsedId = parseInt(spotId, 10);
        if (!Number.isFinite(parsedId)) {
            return;
        }
        const spots = Array.isArray(this.options.getSpots())
            ? this.options.getSpots().filter(spot => parseInt(spot?.id, 10) !== parsedId)
            : [];
        const currentParams = Array.isArray(this.options.getCurrentSignRequestParamses())
            ? this.options.getCurrentSignRequestParamses().filter(param => parseInt(param?.id, 10) !== parsedId)
            : [];
        this.options.setSpots(spots);
        this.options.setCurrentSignRequestParamses(currentParams);
        this.refreshSpotStepOptions();
        this.options.refreshSpotActionAvailability();
    }

    bindSignSpaceDelete(signSpaceDiv, signal) {
        const spotId = parseInt(signSpaceDiv.getAttribute("data-es-spot-id"), 10);
        const deleteBtn = signSpaceDiv.querySelector(".es-slot-delete-btn");
        if (!Number.isFinite(spotId) || deleteBtn == null) {
            return;
        }
        deleteBtn.addEventListener('click', e => {
            e.stopPropagation();
            esupDialog.confirm({
                dialogType: 'delete',
                message: globalThis.esupMessage('dialog.message.deleteSpot'),
                callback: async result => {
                    if (!result) {
                        return;
                    }
                    const csrf = this.options.getCsrf();
                    let url = "/ws-secure/global/delete-spot/" + this.options.getSignRequestId() + "/" + spotId + "?" + csrf.parameterName + "=" + csrf.token;
                    if (this.options.getCurrentSignType() === "form") {
                        url = "/" + this.options.getUserName() + "/forms/delete-spot/" + this.options.getFormId() + "/" + spotId + "?" + csrf.parameterName + "=" + csrf.token;
                    }
                    try {
                        const response = await fetch(url, {
                            method: 'DELETE',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                            }
                        });
                        if (!response.ok) {
                            throw new Error(`HTTP ${response.status}`);
                        }
                        signSpaceDiv.remove();
                        this.onSpotDeleted(spotId);
                    } catch (error) {
                        console.debug('Request failed', error);
                    }
                }
            });
        }, {signal});
    }

    enableSpotAdd() {
        if (!this.options.canAddSpot()) {
            return;
        }
        this.options.exitCommentAddMode();
        this.exitSpotAddMode();
        this.refreshSpotStepOptions();
        this.options.setInsertActionsDisabled(true);
        this.options.setSignSpacesDroppableEnabled(false);
        this.activateSpotAddMode();
        SpotManager.addControllers.get(this.options.spotAddNamespace)?.abort();
        this.addController = new AbortController();
        SpotManager.addControllers.set(this.options.spotAddNamespace, this.addController);
        const signal = this.addController.signal;
        document.addEventListener("click", event => {
            if (event.target.closest("#es-id-delete-add-spot") != null) this.exitSpotAddMode();
        }, {signal});
        document.addEventListener("keydown", event => {
            if (event.key === "Escape") {
                event.preventDefault();
                this.cancelSpotAddMode();
            }
        }, {signal});
        document.getElementById("commentHelp")?.remove();
        this.options.setSpotActionButtonsDisabled(true);
        this.options.startSpotPlacement();
    }

    destroy() {
        this.addController?.abort();
        this.deactivateSpotAddMode();
    }

}
