import {cloneTemplate} from "../DomTemplates.js?version=@resource.version@";
export class PdfFormManager {

    constructor(viewer) {
        this.viewer = viewer;
        this.linkListeners = new WeakMap();
        this.fieldListeners = new WeakMap();
    }

    listenToSearchCompletion() {
        console.info("listen to search autocompletion");
        document.querySelectorAll(".search-completion").forEach(input => {
            let controller = new AbortController();
            if (input.dataset.esAutocompleteBound === "true") {
                return;
            }
            let serviceName = input.getAttribute("search-completion-service-name");
            let searchType = input.getAttribute("search-completion-type");
            let searchReturn = input.getAttribute("search-completion-return");
            esAutocomplete(input, {
                delay: 500,
                source: async function(request, respond) {
                    if(request.term.length > 2) {
                        controller.abort();
                        controller = new AbortController();
                        const signal = controller.signal;
                        try {
                            const params = new URLSearchParams({
                                searchType, searchString: request.term, serviceName, searchReturn, q: request.term
                            });
                            const url = '/user/users/search-extvalue?' + params;
                            const response = await fetch(url, {
                                method: 'GET',
                                headers: {
                                    'X-Requested-With': 'XMLHttpRequest',
                                    Accept: 'application/json'
                                },
                                signal: signal
                            });
                            if (!response.ok) {
                                throw new Error(`HTTP ${response.status}`);
                            }
                            const data = await response.json();
                            console.debug("debug - " + "search user " + request.term);
                            respond(data.map(function (item) {
                                return {
                                    label: item.text,
                                    value: item.value
                                };
                            }));
                        } catch (error) {
                            if (error.name !== 'AbortError') console.debug('Autocomplete failed', error);
                            respond([]);
                        }
                    } else {
                        controller.abort();
                        respond([]);
                    }
                }
            });
            input.dataset.esAutocompleteBound = "true";
        });
    }

    annotationLinkTargetBlank() {
        document.querySelectorAll('.linkAnnotation').forEach(link => {
            for (const child of link.children) child.setAttribute('target', '_blank');
            if (link.dataset.esDroppableBound === 'true') return;
            const markWarning = (event, ui) => {
                if (ui.draggable.id.startsWith('es-id-cross_')) ui.draggable.classList.add('es-cross-warning');
            };
            placementInteractions.drop(link, {
                tolerance: 'touch', drop: markWarning, over: markWarning,
                out(event, ui) {
                    if (ui.draggable.id.startsWith('es-id-cross_')) ui.draggable.classList.remove('es-cross-warning');
                }
            });
            link.dataset.esDroppableBound = 'true';
        });
    }

    annotationLinkRemove() {
        document.querySelectorAll('.linkAnnotation').forEach(link => {
            link.style.opacity = '0';
            link.addEventListener('click', event => event.preventDefault());
        });
    }

    promiseRenderForm(isField, page) {
        return page.getAnnotations().then(items => {
            this.renderPdfFormWithFields(items);
            return "Réussite";
        });
    }

    async promiseSaveValues() {
        console.log("save");
        console.info("launch save values");
        const tasks = [];
        for (let i = 1; i < this.viewer.pdfDoc.numPages + 1; i++) {
            tasks.push(this.viewer.pdfDoc.getPage(i).then(page => page.getAnnotations().then(items => this.saveValues(items))));
        }
        await Promise.all(tasks);
    }

    saveValues(items) {
        console.log("saving " + items.length + " fields");
        if(this.viewer.dataFields.length > 0) {
            for (let i = 0; i < this.viewer.dataFields.length; i++) {
                let dataField = this.viewer.dataFields[i];
                let item = items.filter(function (e) {
                    return e.fieldName != null && e.fieldName === dataField.name
                })[0];
                if (item != null && item.fieldName != null) {
                    this.saveValue(item);
                } else {
                    if(this.viewer.savedFields.get(dataField.name) == null) {
                        this.viewer.savedFields.set(dataField.name, dataField.defaultValue);
                    }
                }
            }
        } else {
            for (let i = 0; i < items.length; i++) {
                this.saveValue(items[i]);
            }
        }
    }

    saveValue(item) {
        if (item == null || item.fieldName == null) return;
        const fields = Array.from(document.getElementsByName(item.fieldName));
        const input = fields[0];
        if (input == null) return;
        if (input instanceof HTMLSelectElement && !input.multiple && input.selectedIndex < 0) return;
        let value = input.value;
        if (input.type === 'checkbox') {
            value = 'off';
            if (input.checked) value = 'on';
        } else if (input.type === 'radio') {
            const checked = fields.find(field => field.checked);
            if (checked == null) return;
            value = checked.value;
        } else if (input instanceof HTMLSelectElement && input.multiple) {
            value = Array.from(input.selectedOptions, option => option.value);
        }
        this.viewer.savedFields.set(item.fieldName, value);
    }

    async promiseRestoreValue() {
        if(this.viewer.savedFields.size === 0) {
            await this.promiseSaveValues();
        }
        const tasks = [];
        for(let i = 1; i < this.viewer.pdfDoc.numPages + 1; i++) {
            tasks.push(this.viewer.pdfDoc.getPage(i).then(page => page.getAnnotations().then(items => this.restoreValues(items))));
        }
        await Promise.all(tasks);
        this.viewer.fireEvent("render", ['end']);
    }

    restoreValues(items) {
        for (const item of items) {
            if (item.fieldName == null) continue;
            const inputName = item.fieldName.split(/\$|#|!/)[0];
            const savedValue = this.viewer.savedFields.get(item.fieldName);
            for (const input of document.getElementsByName(inputName)) {
                if (input.type === 'checkbox') {
                    if (savedValue != null) input.checked = savedValue === 'on';
                } else if (input.type === 'radio') {
                    if (input.value === item.buttonValue && savedValue === input.value) input.checked = true;
                } else if (input instanceof HTMLSelectElement && input.multiple) {
                    for (const option of input.options) option.selected = Array.isArray(savedValue) && savedValue.includes(option.value);
                } else if (savedValue != null || input instanceof HTMLSelectElement) {
                    input.value = savedValue ?? '';
                }
            }
        }
    }

    async renderPdfFormWithFields(items) {
        const bindChange = (input, type) => {
            this.fieldListeners.get(input)?.abort();
            const controller = new AbortController();
            this.fieldListeners.set(input, controller);
            input.addEventListener(type, () => {
                if (type === 'input') {
                    clearTimeout(this.viewer.timer);
                    this.viewer.timer = setTimeout(() => this.viewer.fireEvent("change", ['checked']), 500);
                } else {
                    this.viewer.fireEvent("change", ['checked']);
                }
            }, {signal: controller.signal});
        };
        let datePickerIndex = 40;
        console.debug("debug - " + "rending pdfForm items");
        let signFieldNumber = 0;
        for (let i = 0; i < items.length; i++) {
            if(items[i].fieldType === undefined) {
                if(items[i].title && items[i].title.toLowerCase().includes('sign')) {
                    signFieldNumber = signFieldNumber + 1;
                    document.querySelectorAll('.popupWrapper').forEach(element => element.remove());
                }
                continue;
            }
            let inputName = items[i].fieldName.split(/\$|#|!/)[0];
            let dataField;
            if(this.viewer.dataFields != null && items[i].fieldName != null) {
                dataField = this.viewer.dataFields.filter(obj => {
                    return obj.name === inputName
                })[0];
            }
            const section = document.querySelector('section[data-annotation-id="' + CSS.escape(items[i].id) + '"]');
            if (section == null) continue;
            const fieldDomId = "es-id-pdf-field-" + items[i].id;
            if (!section.classList.contains("radioButton") && !section.classList.contains("checkBox")) {
                // Text fields use editable HTML controls instead of their PDF appearance.
                section.querySelectorAll(':scope > canvas').forEach(canvas => canvas.remove());
                section.classList.remove("hasOwnCanvas");
            }
            let inputField = section.querySelector(':scope > input');
            if (inputField != null) {
                if (inputField.type !== "radio" && inputField.type !== "checkbox") {
                    inputField.classList.add("es-field-type-text");
                }
                if (inputField.type === "radio") {
                    inputField.value = items[i].buttonValue ?? '';
                }
                bindChange(inputField, "input");
                inputField.removeAttribute("hidden");
                if (dataField == null) continue;
                this.disableInput(inputField, dataField, items[i].readOnly);
                if (this.viewer.disableAllFields) continue;
                inputField.setAttribute('name', inputName);
                inputField.setAttribute('placeholder', " ");
                inputField.removeAttribute("maxlength");
                inputField.setAttribute('id', fieldDomId);
                inputField.setAttribute('title', dataField.description ?? '');
                if (dataField.favorisable && !document.getElementById(fieldDomId + "-completion")) {
                    let sendField = inputField;
                    try {
                        const response = await fetch('/ws-secure/ui/favorites/fields/' + dataField.id, {
                            method: 'GET',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                                Accept: "application/json"
                            }
                        });
                        if (!response.ok) {
                            throw new Error(`HTTP ${response.status}`);
                        }
                        const payload = await response.json();
                        this.autocomplete(payload, sendField);
                    } catch (error) {
                        console.debug('Request failed', error);
                    }
                }
                if (inputField.type !== "radio") {
                    inputField.value = items[i].fieldValue ?? '';
                    if (dataField.editable && dataField.defaultValue != null) {
                        inputField.value = dataField.defaultValue;
                    }
                }
                if (dataField.editable) {
                    this.enableInputField(inputField, dataField)
                }

                if (dataField.searchServiceName) {
                    inputField.classList.add("search-completion");
                    inputField.setAttribute("search-completion-service-name", dataField.searchServiceName ?? '');
                    inputField.setAttribute("search-completion-return", dataField.searchReturn ?? '');
                    inputField.setAttribute("search-completion-type", dataField.searchType ?? '');
                }

                if (dataField.type === "number") {
                    inputField.type = "number";
                }

                if (dataField.type === "link") {
                    this.viewer.linkFieldValidator.ensureLinkFieldStyles();
                    inputField.classList.add("field-type-link", "pdf-link-input");

                    const currentValue = (items[i].fieldValue && items[i].fieldValue.length)
                        ? items[i].fieldValue
                        : (dataField.defaultValue || '');

                    const testerId = fieldDomId + "-test";
                    const disabledLinkId = fieldDomId + "-link";
                    section.style.overflow = 'visible';
                    section.querySelectorAll('#' + CSS.escape(testerId) + ', #' + CSS.escape(disabledLinkId)).forEach(element => element.remove());

                    if (this.isFieldEnable(dataField)) {
                        inputField.setAttribute('type', 'url');
                        inputField.setAttribute('inputmode', 'url');
                        inputField.setAttribute('placeholder', 'https://exemple.org');
                        inputField.style.display = '';
                        if (currentValue) {
                            inputField.value = currentValue ?? '';
                        }

                        const tester = cloneTemplate('es-id-pdf-link-test-template').firstElementChild;
                        tester.id = testerId;
                        section.append(tester);

                        const getLiveInputField = () => {
                            const liveInput = document.getElementById(fieldDomId);
                            if (liveInput != null) {
                                return liveInput;
                            }
                            return section.querySelector(':scope > input');
                        };

                        const updateLinkState = () => {
                            const liveInput = getLiveInputField();
                            const value = (liveInput?.value || '').trim();
                            const element = liveInput;
                            const normalizedValue = this.viewer.linkFieldValidator.normalizeLinkValue(value);
                            const currentState = this.viewer.linkValidationStates.get(inputName);

                            if (!value) {
                                this.viewer.linkFieldValidator.clearLinkReachabilityCheck(inputName);
                                this.viewer.linkValidationStates.set(inputName, {
                                    status: 'empty',
                                    value: '',
                                    normalizedValue: ''
                                });
                                tester.disabled = true;
                                tester.dataset.href = '';
                                liveInput.classList.remove("pdf-link-invalid", "pdf-link-valid");
                                if (element && typeof element.setCustomValidity === 'function') {
                                    element.setCustomValidity('');
                                }
                                return;
                            }

                            if (!this.viewer.linkFieldValidator.isValidLinkValue(value)) {
                                this.viewer.linkFieldValidator.clearLinkReachabilityCheck(inputName);
                                this.viewer.linkValidationStates.set(inputName, {
                                    status: 'format-invalid',
                                    value: value,
                                    normalizedValue: ''
                                });
                                liveInput.classList.add("pdf-link-invalid");
                                liveInput.classList.remove("pdf-link-valid");
                                tester.disabled = true;
                                tester.dataset.href = '';
                                if (element && typeof element.setCustomValidity === 'function') {
                                    element.setCustomValidity('URL invalide');
                                }
                                return;
                            }

                            if (currentState && currentState.normalizedValue === normalizedValue) {
                                if (currentState.status === 'reachable') {
                                    tester.disabled = false;
                                    tester.dataset.href = currentState.normalizedValue || '';
                                    liveInput.classList.remove("pdf-link-invalid"); liveInput.classList.add("pdf-link-valid");
                                    if (element && typeof element.setCustomValidity === 'function') {
                                        element.setCustomValidity('');
                                    }
                                    return;
                                }
                                if (currentState.status === 'checking') {
                                    tester.disabled = true;
                                    tester.dataset.href = '';
                                    liveInput.classList.remove("pdf-link-invalid", "pdf-link-valid");
                                    if (element && typeof element.setCustomValidity === 'function') {
                                        element.setCustomValidity('Vérification du lien en cours');
                                    }
                                    return;
                                }
                                if (currentState.status === 'unreachable') {
                                    tester.disabled = true;
                                    tester.dataset.href = '';
                                    liveInput.classList.add("pdf-link-invalid"); liveInput.classList.remove("pdf-link-valid");
                                    if (element && typeof element.setCustomValidity === 'function') {
                                        element.setCustomValidity('Lien inaccessible');
                                    }
                                    return;
                                }
                            }

                            this.viewer.linkFieldValidator.scheduleLinkReachabilityCheck(inputName, value, (state) => {
                                const currentInput = getLiveInputField();
                                const currentElement = currentInput;

                                if (state.status === 'checking') {
                                    tester.disabled = true;
                                    tester.dataset.href = '';
                                    currentInput.classList.remove("pdf-link-invalid", "pdf-link-valid");
                                    if (currentElement && typeof currentElement.setCustomValidity === 'function') {
                                        currentElement.setCustomValidity('Vérification du lien en cours');
                                    }
                                    return;
                                }

                                if (state.status === 'reachable') {
                                    tester.disabled = false;
                                    tester.dataset.href = state.normalizedValue || '';
                                    currentInput.classList.remove("pdf-link-invalid"); currentInput.classList.add("pdf-link-valid");
                                    if (currentElement && typeof currentElement.setCustomValidity === 'function') {
                                        currentElement.setCustomValidity('');
                                    }
                                    return;
                                }

                                tester.disabled = true;
                                tester.dataset.href = '';
                                currentInput.classList.add("pdf-link-invalid"); currentInput.classList.remove("pdf-link-valid");
                                if (currentElement && typeof currentElement.setCustomValidity === 'function') {
                                    currentElement.setCustomValidity('Lien inaccessible');
                                }
                            });
                        };

                        this.linkListeners.get(section)?.abort();
                        const linkController = new AbortController();
                        this.linkListeners.set(section, linkController);
                        for (const type of ['input', 'keyup', 'change', 'focusout']) {
                            section.addEventListener(type, event => {
                                if (event.target.id === fieldDomId) updateLinkState();
                            }, {signal: linkController.signal});
                        }

                        tester.addEventListener("mousedown", (e) => {
                            e.preventDefault();
                        });
                        tester.addEventListener("click", (e) => {
                            e.preventDefault();
                            const href = tester.dataset.href;
                            if (!href) {
                                return;
                            }
                            window.open(href, '_blank', 'noopener,noreferrer');
                        });

                        updateLinkState();
                    } else {
                        inputField.setAttribute('type', 'url');
                        inputField.setAttribute('inputmode', 'url');
                        inputField.style.display = '';
                        inputField.readOnly = true;
                        inputField.disabled = false;
                        inputField.classList.remove("es-disabled-field", "es-disable-selection");
                        inputField.parentElement.classList.remove("es-disable-div-selection");
                        inputField.classList.add("pdf-link-disabled-input");
                        const rawValue = (currentValue || '').trim();
                        const valid = this.viewer.linkFieldValidator.isValidLinkValue(rawValue);
                        const href = valid ? this.viewer.linkFieldValidator.normalizeLinkValue(rawValue) : '#';
                        const label = valid ? 'Ouvrir le lien' : 'Lien indisponible';
                        const linkButton = cloneTemplate('es-id-pdf-link-display-template').firstElementChild;

                        linkButton.id = disabledLinkId;
                        linkButton.setAttribute('href', href);
                        linkButton.textContent = label;

                        if (!valid) {
                            linkButton.classList.add("is-disabled");
                            linkButton.addEventListener("click", (e) => e.preventDefault());
                        }

                        this.linkListeners.get(inputField)?.abort();
                        const disabledLinkController = new AbortController();
                        this.linkListeners.set(inputField, disabledLinkController);
                        if (valid) {
                            inputField.setAttribute('title', rawValue ?? '');
                            inputField.addEventListener("click", (e) => {
                                e.preventDefault();
                                window.open(href, '_blank', 'noopener,noreferrer');
                            }, {signal: disabledLinkController.signal});
                            inputField.addEventListener("keydown", (e) => {
                                if (e.key === 'Enter' || e.key === ' ') {
                                    e.preventDefault();
                                    window.open(href, '_blank', 'noopener,noreferrer');
                                }
                            }, {signal: disabledLinkController.signal});
                        }

                        section.append(linkButton);
                    }

                    if (this.isFieldEnable(dataField)) {
                        if (dataField.required) {
                            inputField.required = true;
                            inputField.classList.add("es-required-field");
                        } else {
                            inputField.required = false;
                            inputField.classList.remove("es-required-field");
                        }
                    } else {
                        inputField.required = false;
                    }
                }

                if (dataField.type === "radio") {
                    inputField.classList.add("es-field-type-radio");
                    if (this.isFieldEnable(dataField)) {
                        if (dataField.required) {
                            inputField.parentElement.classList.add("es-required-field");
                        }
                    }
                    if (dataField.defaultValue === items[i].buttonValue) {
                        inputField.setAttribute("checked", "checked");
                        inputField.checked = true;
                    }
                    bindChange(inputField, "click");
                }
                if (dataField.type === 'checkbox') {
                    inputField.classList.add("es-field-type-checkbox");
                    inputField.value = 'on';
                    if (dataField.defaultValue === 'on') {
                        inputField.setAttribute("checked", "checked");
                        inputField.checked = true;
                    }
                    bindChange(inputField, "click");
                }

                if (dataField.type === "date") {
                    datePickerIndex--;
                    const inputElement = inputField;

                    const picker = new tempusDominus.TempusDominus(inputElement, {
                        localization: {
                            today: 'Aller à aujourd\'hui',
                            clear: 'Effacer la sélection',
                            close: 'Fermer le sélecteur',
                            selectMonth: 'Sélectionner le mois',
                            previousMonth: 'Mois précédent',
                            nextMonth: 'Mois suivant',
                            selectYear: 'Sélectionner l\'année',
                            previousYear: 'Année précédente',
                            nextYear: 'Année suivante',
                            selectDecade: 'Sélectionner la décennie',
                            previousDecade: 'Décennie précédente',
                            nextDecade: 'Décennie suivante',
                            previousCentury: 'Siècle précédent',
                            nextCentury: 'Siècle suivant',
                            pickHour: 'Choisir l\'heure',
                            incrementHour: 'Augmenter l\'heure',
                            decrementHour: 'Diminuer l\'heure',
                            pickMinute: 'Choisir les minutes',
                            incrementMinute: 'Augmenter les minutes',
                            decrementMinute: 'Diminuer les minutes',
                            pickSecond: 'Choisir les secondes',
                            incrementSecond: 'Augmenter les secondes',
                            decrementSecond: 'Diminuer les secondes',
                            toggleMeridiem: 'Basculer AM/PM',
                            selectTime: 'Sélectionner l\'heure',
                            selectDate: 'Sélectionner la date',
                            locale: 'fr',
                            startOfTheWeek: 1,
                            format: 'dd/MM/yyyy',
                            toggleAriaLabel: 'Modifier la date',
                        },
                        display: {
                            icons: {
                                time: 'fi fi-rr-clock',
                                date: 'fi fi-rr-calendar-day',
                                up: 'fi fi-rr-angle-small-up',
                                down: 'fi fi-rr-angle-small-down',
                                previous: 'fi fi-rr-angle-small-left',
                                next: 'fi fi-rr-angle-small-right',
                                today: 'fi fi-rr-calendar-check',
                                clear: 'fi fi-rr-empty-set',
                                close: 'fi fi-rr-check'
                            },
                            components: {
                                calendar: true,
                                date: true,
                                month: true,
                                year: true,
                                decades: false,
                                clock: false,
                                hours: false,
                                minutes: false,
                                seconds: false
                            },
                            toolbarPlacement: 'bottom',
                            buttons: {
                                today: true,
                                clear: true,
                                close: true
                            }
                        }
                    });

                    inputField.addEventListener("focus", function () {
                        section.style.zIndex = String(datePickerIndex + 2000);
                    });
                    inputField.addEventListener("focusout", function () {
                        section.style.zIndex = '4';
                    });

                    inputElement.addEventListener('change', (e) => {
                        this.viewer.fireEvent("change", ['date']);
                    });
                }

                if (dataField.type === "time") {
                    datePickerIndex--;
                    const inputElement = inputField;

                    const picker = new tempusDominus.TempusDominus(inputElement, {
                        localization: {
                            locale: 'fr',
                            format: 'HH:mm',
                        },
                        stepping: 5,
                        display: {
                            viewMode: 'clock',
                            icons: {
                                time: 'fi fi-rr-clock',
                                date: 'fi fi-rr-calendar-day',
                                up: 'fi fi-rr-angle-small-up',
                                down: 'fi fi-rr-angle-small-down',
                                previous: 'fi fi-rr-angle-small-left',
                                next: 'fi fi-rr-angle-small-right',
                                today: 'fi fi-rr-calendar-check',
                                clear: 'fi fi-rr-trash',
                                close: 'fi fi-rr-check'
                            },
                            components: {
                                calendar: false,
                                date: false,
                                month: false,
                                year: false,
                                decades: false,
                                clock: true,
                                hours: true,
                                minutes: true,
                                seconds: false
                            },
                            toolbarPlacement: 'bottom',
                            buttons: {
                                today: true,
                                clear: true,
                                close: true
                            }
                        }
                    });

                    inputField.addEventListener("focus", function () {
                        section.style.zIndex = String(datePickerIndex + 2000);
                    });
                    inputField.addEventListener("focusout", function () {
                        section.style.zIndex = String(datePickerIndex);
                    });

                    inputElement.addEventListener('change', (e) => {
                        this.viewer.fireEvent("change", ['time']);
                    });
                }
            }

            inputField = section.querySelector(':scope > textarea');
            if (inputField != null) {
                inputField.classList.add("es-field-type-textarea");
                bindChange(inputField, "input");
                inputField.removeAttribute("hidden");
                if(dataField == null) continue;
                this.disableInput(inputField, dataField, items[i].readOnly);
                if(this.viewer.disableAllFields) continue;
                let sendField = inputField;
                if (dataField.favorisable) {
                    try {
                        const response = await fetch('/ws-secure/ui/favorites/fields/' + dataField.id, {
                            method: 'GET',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                                Accept: "application/json"
                            }
                        });
                        if (!response.ok) {
                            throw new Error(`HTTP ${response.status}`);
                        }
                        const payload = await response.json();
                        this.autocomplete(payload, sendField);
                    } catch (error) {
                        console.debug('Request failed', error);
                    }
                }
                inputField.setAttribute('name', inputName);
                inputField.setAttribute('placeholder', " ");
                inputField.removeAttribute("maxlength");
                inputField.setAttribute('id', fieldDomId);
                if (this.isFieldEnable(dataField)) {
                    if(dataField.defaultValue != null) {
                        inputField.value = dataField.defaultValue ?? '';
                    }
                    this.enableInputField(inputField, dataField)
                }
            }

            inputField = section.querySelector(':scope > select');
            if (inputField != null) {
                inputField.classList.add("es-field-type-select");
                bindChange(inputField, "change");
                if(dataField == null) continue;
                this.disableInput(inputField, dataField, items[i].readOnly);
                inputField.removeAttribute("hidden");
                if(this.viewer.disableAllFields) continue;
                inputField.removeAttribute('size');
                inputField.setAttribute('name', inputName);
                inputField.setAttribute('id', fieldDomId);
                if (dataField.editable) {
                    inputField.value = dataField.defaultValue ?? '';
                    this.enableInputField(inputField, dataField)
                }
            }
        }
        console.debug("debug - " + ">>End compute field");
        document.querySelectorAll(".annotationLayer").forEach(element => element.classList.remove("d-none"));
        this.listenToSearchCompletion();
    }

    isFieldEnable(dataField) {
        return dataField.editable && !dataField.readOnly;
    }

    enableInputField(inputField, dataField) {
        if (!dataField.required) {
            inputField.required = false;
            inputField.classList.remove("es-required-field");
        } else {
            inputField.required = true;
            inputField.classList.add("es-required-field");
        }
        if (!dataField.readOnly) {
            inputField.disabled = false;
            inputField.classList.remove("es-disabled-field", "es-disable-selection");
        }
        inputField.setAttribute('title', dataField.description ?? '');
    }

    disableInput(inputField, dataField, readOnly) {
        if (readOnly || dataField == null || dataField.readOnly || this.viewer.disableAllFields || !this.isFieldEnable(dataField)) {
            inputField.classList.add("es-disabled-field", "es-disable-selection");
            inputField.disabled = true;
            inputField.required = false;
            inputField.parentElement.classList.add("es-disable-div-selection");
        }
    }

    autocomplete(response, inputField) {
        const completionId = inputField.getAttribute('id') + "-completion";
        document.getElementById(completionId)?.remove();
        const div = cloneTemplate('es-id-pdf-autocomplete-template').firstElementChild;
        div.id = completionId;
        inputField.after(div);
        esAutocomplete(inputField, {
            delay: 500,
            source: response,
            appendTo: "#" + CSS.escape(completionId),
            minLength:0
        });
    }

    checkForm() {
        return new Promise((resolve, reject) => {
            let formData = new Map();
            console.info("check data name");
            let self = this;
            let resolveOk = "ok";
            let warningFields = [];
            self.viewer.dataFields.forEach(item => {
                let savedField = self.viewer.savedFields.get(item.name)
                formData[item.name] = savedField;
                item.validationError = null;
                const isMissingRequiredValue = item.required && self.isFieldEnable(item) &&
                    (!savedField || (savedField === "off" && item.type === "checkbox"));
                const isInvalidLinkValue = item.type === "link" && self.isFieldEnable(item)
                    && !!savedField && !self.viewer.linkFieldValidator.isValidLinkValue(savedField);
                const linkValidationState = item.type === "link"
                    ? self.viewer.linkValidationStates.get(item.name)
                    : null;
                const isUnverifiedOrUnreachableLink = item.type === "link" && self.isFieldEnable(item)
                    && !!savedField
                    && self.viewer.linkFieldValidator.isValidLinkValue(savedField)
                    && (!linkValidationState || !['reachable'].includes(linkValidationState.status));

                if (isMissingRequiredValue || isInvalidLinkValue || isUnverifiedOrUnreachableLink) {
                    if (isInvalidLinkValue) {
                        item.validationError = 'invalid_link';
                    } else if (isUnverifiedOrUnreachableLink) {
                        item.validationError = linkValidationState?.status === 'checking'
                            ? 'checking_link'
                            : 'unreachable_link';
                    } else {
                        item.validationError = 'required';
                    }
                    let addWarning = true;
                    for(let i = 0; i < warningFields.length; i++) {
                        if(warningFields[i].name === item.name) {
                            addWarning = false;
                        }
                    }
                    if(addWarning) {
                        warningFields.push(item);
                    }
                }
            });
            if (warningFields.length > 0) {
                warningFields.sort((a, b) => a.compareByPage(b))
                const message = cloneTemplate('es-id-pdf-required-template').firstElementChild;
                const list = message.querySelector('ul');
                warningFields.forEach(field => {
                    const item = cloneTemplate('es-id-pdf-field-error-template').firstElementChild;
                    const errors = {invalid_link: item.dataset.invalidLink, checking_link: item.dataset.checkingLink, unreachable_link: item.dataset.unreachableLink};
                    item.textContent = field.description || field.name || '';
                    if (errors[field.validationError]) item.textContent += ' : ' + errors[field.validationError];
                    if (field.page != null) item.textContent += ' (' + item.dataset.pageLabel + ' ' + (field.page + 1) + ')';
                    list.append(item);
                });
                esupDialog.alert({
                    dialogType: 'warning',
                    message: message,
                    callback: function () {
                        const field = document.getElementsByName(warningFields[0].name)[0];
                        setTimeout(function () {
                            self.viewer.navigationController.focusField(field)
                        }, 100);
                    }
                });
                resolveOk = warningFields[0].name;
                const modal = document.getElementById('es-id-send-modal');
                if (modal != null) bootstrap.Modal.getOrCreateInstance(modal).hide();
            }
            resolve(resolveOk);
        });
    }

}
