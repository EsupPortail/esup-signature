import {createSlimSelect, decorateSlimSelectValues, initOtpMethods} from "./SlimSelect.js?version=@resource.version@";
import {cloneTemplate} from "./DomTemplates.js?version=@resource.version@";
export default class SelectUser {

    constructor(selectName, limit, signRequestId, csrf) {
        console.info("init select-user : " + selectName);
        this.selectField = document.getElementById(selectName);
        this.externalUserIndex = 0;
        this.enableSms = this.getSessionStorageValue("enableSms");
        this.smsRequired = this.getSessionStorageValue("smsRequired");
        this.slimSelect = null;
        this.checkList = this.selectField.getAttribute("data-es-check-list");
        this.signRequestId = signRequestId;
        this.csrf = csrf;
        this.valuePrefix = "";
        this.limit = 99;
        this.flag = false;
        this.externalEmails = new Set();
        this.messages = document.getElementById("es-id-select-user-messages").dataset;
        let defaultValues = [];
        Array.from(this.selectField.options).forEach(option => {
            if (option.textContent !== "") {
                defaultValues.push({text: option.textContent, value: option.getAttribute('value'), selected: true});
            }
        });
        this.favorites = defaultValues;
        if(limit != null) {
            this.limit = limit;
        }
        this.createUserSelect(selectName,  this.valuePrefix);
        this.selectField.slim = this.slimSelect;
        this.itiErrorMap = ["Numéro invalide", "Pays invalide", "Trop court", "Trop long", "Numéro invalide"];
        this.initListeners();
        const loadingContainer = document.getElementById(selectName + '-loading');
        if (loadingContainer != null) {
            loadingContainer.classList.remove('es-user-select-loading');
            loadingContainer.setAttribute('aria-busy', 'false');
        }
    }

    initListeners() {
    }

    getSessionStorageValue(key) {
        const value = sessionStorage.getItem(key);
        if (value == null) {
            return null;
        }
        const trimmedValue = value.trim();
        if (trimmedValue === "") {
            return null;
        }
        try {
            return JSON.parse(trimmedValue);
        } catch (error) {
            return trimmedValue;
        }
    }

    createUserSelect(selectName, valuePrefix) {
        let controller = new AbortController();
        let placeHolder = this.selectField.getAttribute("data-placeholder");
        if (placeHolder === undefined || placeHolder === "" || placeHolder == null || placeHolder === "undefined") {
            if (this.limit > 1) {
                placeHolder = this.messages.placeholderMultiple;
            } else {
                placeHolder = this.messages.placeholderSingle;
            }
        }

        let modal = 'mobile';
        let contentLocation = document.body;
        const overlay = this.selectField.closest('.modal, .offcanvas');
        if (overlay != null) {
            modal = 'off';
            contentLocation = overlay;
        }
        this.slimSelect = createSlimSelect({
            select: document.getElementById(selectName),
            cssClasses: {
                main: 'es-select-users gap-2',
                content: 'es-select-users-content'
            },
            settings: {
                modal,
                contentLocation,
                placeholderText: this.escapeHtml(placeHolder),
                addableText: this.escapeHtml(this.messages.addExternal),
                searchText: this.messages.noResults,
                searchingText: this.messages.searching,
                searchPlaceholder: this.messages.searchPlaceholder,
                searchHighlight: false,
                closeOnSelect: true,
                maxSelected: this.limit,
                maxValuesShown: 40,
            },
            events: {
                beforeOpen: e => this.populateWithFavorites(),
                error: e => this.error(e),
                afterChange: e => {
                    this.displayTempUsers(e);
                },
                addable: e => this.validateEmail(e),
                searchFilter: (option, search) => {
                    return true;
                },
                search: async (search, selected, catalog) => {
                    controller.abort();
                    controller = new AbortController();
                    const searchSignal = controller.signal;
                    if (search === '') {
                        return catalog;
                    }
                    if (search.length < 3) throw this.messages.minimumSearch;
                    let json;
                    try {
                        const params = new URLSearchParams({searchString: search});
                        const response = await fetch('/user/users/search-user?' + params, {
                            headers: {Accept: 'application/json'},
                            signal: searchSignal
                        });
                        if (!response.ok) throw new Error(`HTTP ${response.status}`);
                        json = await response.json();
                        if (searchSignal.aborted) throw new DOMException('', 'AbortError');
                    } catch (error) {
                        // SlimSelect expects a rejected Promise; an obsolete query must not supply options.
                        throw this.messages.searching;
                    }
                    const data = json.map(user => {
                        let text = user.mail;
                        if (user.displayName && user.displayName !== user.mail) {
                            text = user.displayName + ' (' + user.mail + ')';
                        }
                        return this.createUserOption({
                            text,
                            value: valuePrefix + user.mail
                        });
                    });
                    this.flag = true;
                    if (data.length > 0) return data;
                    if (this.isValidEmail(search)) {
                        throw this.messages.emailNotFound;
                    }
                    throw this.messages.externalHelp;
                }
            }
        });
        const icon = cloneTemplate('es-id-icon-generic-template').firstElementChild;
        icon.className = 'fi fi-rr-users text-secondary flex-shrink-0 align-self-center d-flex align-items-center justify-content-center px-2 py-1';
        icon.setAttribute('aria-hidden', 'true');
        this.slimSelect.render.main.main.prepend(icon);
        this.slimSelect.setData(this.slimSelect.getData().map(option => this.createUserOption(option)));
        decorateSlimSelectValues(this.slimSelect, () => this.renderSelectedUsers());

    }

    static avatarHue(email) {
        const normalizedEmail = String(email ?? '').toLowerCase();
        let hash = 0;
        for (let index = 0; index < normalizedEmail.length; index++) {
            hash = (hash * 31 + normalizedEmail.charCodeAt(index)) | 0;
        }
        return (Math.abs(hash) % 360 * 137) % 360;
    }

    createUserOption(option) {
        if (option.placeholder) {
            return {...option, html: ''};
        }
        const email = String(option.value ?? '').slice(this.valuePrefix.length);
        const text = String(option.text ?? email).trim();
        const suffix = ' (' + email + ')';
        const name = text.endsWith(suffix) ? text.slice(0, -suffix.length).trim() : text;
        const words = name.split(/\s+/).filter(Boolean);
        const initials = ((name === email ? email.substring(0, 1)
            : (words[0]?.substring(0, 1) ?? '') + (words.length > 1 ? words[words.length - 1].substring(0, 1) : '')) || '?').toUpperCase();
        const hue = SelectUser.avatarHue(email);
        const external = this.externalEmails.has(email.toLowerCase());
        // SlimSelect expects a string; serialize a filled Thymeleaf template.
        const fragment = cloneTemplate('es-id-select-user-option-template');
        const node = fragment.firstElementChild;
        const avatar = node.querySelector('.es-select-user-avatar');
        avatar.style.backgroundColor = `hsl(${hue}, 70%, 75%)`;
        avatar.textContent = initials;
        node.querySelector('[data-user-name]').textContent = name || email;
        if (!external) node.querySelector('.badge').remove();
        const emailLabel = node.querySelector('small');
        if (name && name !== email) emailLabel.textContent = email;
        else emailLabel.remove();
        return {...option, html: node.outerHTML};
    }

    renderSelectedUsers() {
        // Multiple selected values use plain text; retain the user presentation.
        const options = this.slimSelect.getData();
        this.slimSelect.render.main.values.querySelectorAll('.ss-value').forEach(value => {
            const option = options.find(option => option.id === value.dataset.id);
            const text = value.querySelector('.ss-value-text');
            if (option && text) {
                text.innerHTML = this.createUserOption(option).html;
            }
            const removeButton = value.querySelector('.ss-value-delete');
            if (option && removeButton) {
                const icon = cloneTemplate('es-id-icon-trash-template').firstElementChild;
                icon.setAttribute('aria-hidden', 'true');
                removeButton.replaceChildren(icon);
                removeButton.classList.add('text-danger', 'd-flex', 'align-items-center', 'justify-content-center', 'align-self-stretch', 'px-2', 'py-1');
                const label = this.messages.removeUser + ' : ' + option.text;
                removeButton.setAttribute('aria-label', label);
                removeButton.title = label;
            }
        });
    }

    getSelected() {
        return this.slimSelect.getSelected();
    }

    async displayTempUsers(e) {
        if(this.checkList !== "false") {
            if (this.selectField.getAttribute('id') === 'es-id-recipients-emails') {
                if (this.slimSelect.getSelected().length > 0) {

                    [document.getElementById('es-id-end-workflow-sign')].filter(Boolean).forEach(element => {
                        element.style.display = 'none';
                    });
                    [document.getElementById('end')].filter(Boolean).forEach(element => {
                        element.style.display = 'none';
                    });
                } else {

                    [document.getElementById('es-id-end-workflow-sign')].filter(Boolean).forEach(element => {
                        element.style.display = '';
                    });
                    [document.getElementById('end')].filter(Boolean).forEach(element => {
                        element.style.display = '';
                    });
                }
            }
            const selectedOption = e[e.length - 1];
            if (this.flag === true && selectedOption != null && selectedOption.data?.manualEmail !== "true") {
                let text = selectedOption.value;
                console.info("check : " + text);
                if (text != null && !text.includes('(')) {
                    try {
                        const response = await fetch('/user/users/search-user-list?' + new URLSearchParams({
                            searchString: text
                        }), {
                            method: 'GET',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                                Accept: 'application/json',
                                'Content-Type': "application/json"
                            }
                        });
                        if (!response.ok) {
                            const error = new Error(`HTTP ${response.status}`);
                            error.status = response.status;
                            throw error;
                        }
                        const payload = await response.json();
                        if (this.addListMembers(payload, text)) {
                            return;
                        }
                    } catch (error) {
                        this.displayExternalsError(error);
                        return;
                    }
                }
            }
            let recipientEmails;
            if (Array.isArray(this.slimSelect.getSelected())) {
                recipientEmails = this.slimSelect.getSelected();
            } else {
                recipientEmails = new Array(this.slimSelect.getSelected());
            }
            if(this.selectField.getAttribute('data-es-check-external') !== "false") {
                const allSignToComplete = document.getElementById(this.selectField.getAttribute('data-es-all-sign-to-complete-id'));
                if (allSignToComplete != null) {
                    allSignToComplete.style.display = 'none';
                    if (recipientEmails.length > 1) allSignToComplete.style.display = '';
                }
                if (this.csrf) {
                    let csrf = this.csrf;
                    try {
                        const response = await fetch("/ws-secure/ui/temp-users/check?" + csrf.parameterName + "=" + csrf.token, {
                            method: 'POST',
                            headers: {
                                'X-Requested-With': 'XMLHttpRequest',
                                Accept: 'application/json',
                                'Content-Type': "application/json"
                            },
                            body: JSON.stringify(recipientEmails)
                        });
                        if (!response.ok) {
                            const error = new Error(`HTTP ${response.status}`);
                            error.status = response.status;
                            if (response.headers.get('content-type')?.includes('application/json')) {
                                error.responseJSON = await response.json();
                            }
                            throw error;
                        }
                        const datas = await response.json();
                        this.displayTempUsersSuccess(datas);
                    } catch (e) {
                        this.displayExternalsError(e);
                    }
                }
            }

        }
    }

    displayExternalsError(e) {
        const container = SelectUser.getExternalUsersContainer(this.selectField.getAttribute("id"));
        if (container == null) {
            return;
        }
        const errorId = "es-id-external-users-error-" + this.selectField.getAttribute("id").slice("es-id-".length);
        if (document.getElementById(errorId) == null) {
            let templateId = 'es-id-external-user-retry-template';
            if (e.status === 500) {
                templateId = 'es-id-external-user-error-template';
            }
            const fragment = cloneTemplate(templateId);
            fragment.firstElementChild.id = errorId;
            const detail = fragment.querySelector('[data-error-detail]');
            if (detail) detail.textContent = e.responseJSON?.message || '';
            container.append(fragment);
        }
    }

    addListMembers(data, selectValue) {
        if (data.length > 10) {
            alert(this.messages.listTooLarge);
            return false;
        }
        if(data.length > 0) {
            this.flag = false;
            let arrayTexts = [];
            let arrayValues = [];
            let prevData = this.slimSelect.getSelected()
            if (Array.isArray(prevData)) {
                for (let i = 0; i < prevData.length; i++) {
                    let onePrevData = prevData[i];
                    if (onePrevData !== selectValue && onePrevData !== "undefined" && onePrevData !== "") {
                        arrayTexts.push({
                            text: onePrevData,
                            value: onePrevData,
                            display: true
                        });
                        arrayValues.push(onePrevData);
                    }
                }
            } else {
                arrayTexts.push({
                    text: prevData,
                    value: prevData,
                    display: true
                });
                arrayValues.push(prevData);
            }
            for (let i = 0; i < data.length; i++) {
                if(!arrayValues.includes(this.valuePrefix + data[i])) {
                    arrayTexts.push({text: data[i], value: this.valuePrefix + data[i], display: true})
                    arrayValues.push(this.valuePrefix + data[i]);
                }
            }
            this.slimSelect.setData(arrayTexts.map(option => this.createUserOption(option)));
            this.slimSelect.setSelected(arrayValues);
            return true;
        }
        return false;
    }

    displayTempUsersSuccess(datas) {
        console.log("display temp users in " + this.selectField.getAttribute("id"));
        const tempUsersDiv = SelectUser.getExternalUsersContainer(this.selectField.getAttribute("id"));
        const users = datas.filter(data => data?.email);
        const emails = new Set(users.map(data => data.email.toLowerCase()));
        const existingEmails = new Set();
        Array.from(tempUsersDiv.children).forEach(card => {
            const email = card.dataset.esExternalEmail?.toLowerCase();
            if (email && emails.has(email)) {
                existingEmails.add(email);
            } else {
                card.querySelectorAll('select[data-field="otp-methods"]').forEach(select => select.slim?.destroy());
                card.remove();
            }
        });
        users.forEach(data => {
            this.externalEmails.add(data.email.toLowerCase());
        });
        this.slimSelect.setData(this.slimSelect.getData().map(option => this.createUserOption(option)));
        users.forEach(data => {
            const email = data.email.toLowerCase();
            if (!existingEmails.has(email)) {
                this.appendTempUser(data);
                existingEmails.add(email);
            }
        });
    }

    static getExternalUsersContainer(selectId) {
        return document.getElementById(selectId + "-external-users");
    }

    static requirePhoneForPin(methods, phone) {
        const update = () => {
            phone.required = Array.from(methods.selectedOptions).some(option => option.value === "sms");
        };
        methods.addEventListener("change", update);
        update();
    }

    static getExternalUserInfo(selectId, email) {
        const container = SelectUser.getExternalUsersContainer(selectId);
        const card = Array.from(container?.children ?? []).find(element => element.dataset.esExternalEmail === email);
        const field = suffix => card == null ? null : document.getElementById(card.id + "-" + suffix);
        const methods = field("otp-methods");
        const info = {
            name: field("name")?.value,
            firstName: field("firstname")?.value,
            phone: field("phone")?.value,
            forceSms: field("force-sms")?.checked
        };
        if (methods != null) {
            info.allowedExternalAuths = Array.from(methods.selectedOptions, option => option.value).join(',');
        }
        return info;
    }

    escapeHtml(value) {
        return String(value ?? "")
            .replaceAll("&", "&amp;")
            .replaceAll("<", "&lt;")
            .replaceAll(">", "&gt;")
            .replaceAll('"', "&quot;")
            .replaceAll("'", "&#39;");
    }

    appendTempUser(data) {
        if (data == null || data.email == null) {
            return;
        }
        const email = data.email;
        const id = "es-id-external-user-" + this.selectField.getAttribute("id").slice("es-id-".length) + "-" + this.externalUserIndex++;
        const fragment = cloneTemplate('es-id-external-user-template');
        const card = fragment.firstElementChild;
        card.id = id;
        card.dataset.esExternalEmail = email;
        const methodsTemplate = this.selectField.parentElement.querySelector('template[data-es-external-auth-template]');
        if (methodsTemplate != null) {
            card.append(methodsTemplate.content.cloneNode(true));
        }
        card.querySelector('[data-external-email]').textContent = email;
        card.querySelectorAll('[data-field]').forEach(field => field.id = id + '-' + field.dataset.field);
        card.querySelectorAll('[data-for]').forEach(label => label.htmlFor = id + '-' + label.dataset.for);
        const values = {email, name: data.name || '', firstname: data.firstname || '', phone: data.hidedPhone || ''};
        Object.entries(values).forEach(([key, value]) => card.querySelector('[data-field="' + key + '"]').value = value);
        const methods = card.querySelector('[data-field="otp-methods"]');
        const hidedPhone = data.hidedPhone || '';
        if (this.enableSms == null || this.enableSms === 'EMAIL') {
            card.querySelector('[data-external-phone]').remove();
            card.querySelector('[data-external-sms]').remove();
        } else if (this.smsRequired) {
            const phone = card.querySelector('[data-field="phone"]');
            if (methods != null) {
                SelectUser.requirePhoneForPin(methods, phone);
            } else {
                phone.required = true;
            }
            card.querySelector('[data-external-sms]').remove();
        }
        SelectUser.getExternalUsersContainer(this.selectField.getAttribute('id')).append(fragment);
        if (methods != null) initOtpMethods(methods);
        let phonesInput = document.getElementById(id + "-phone");
        if(phonesInput != null) {
            let iti = intlTelInput(phonesInput, {
                allowedNumberTypes: ["FIXED_LINE", "MOBILE"],
                strictMode: true,
                separateDialCode: false,
                numberDisplayFormat: "NATIONAL",
                countryOrder: ["fr"],
                initialCountry: "fr",
                customPlaceholder: (selectedCountryPlaceholder, selectedCountryData) => "Saisir un numéro",
                uiTranslations: {searchPlaceholder: "Rechercher"},
            });
            if (hidedPhone === "") {
                iti.setSelectedCountry("fr");
            }
            this.validatePhone(iti, id)
            phonesInput.addEventListener("focusout", e => this.validatePhone(iti, id));
        }
    }

    validatePhone(iti, id) {
        const errorMsg = document.getElementById(id + "-phone-error");
        const validMsg = document.getElementById(id + "-phone-valid");
        if(iti.isValidNumber()) {
            errorMsg.classList.add("d-none");
            validMsg.classList.remove("d-none");
            document.getElementById(id + "-phone").value = iti.getNumber();
        } else {
            errorMsg.textContent = this.itiErrorMap[iti.getValidationError()];
            // errorMsg.classList.remove("d-none");
            // validMsg.classList.add("d-none");
        }
    }

    isValidEmail(email) {
        const re = /^(([^<>()\[\]\\.,;:\s@"]+(\.[^<>()\[\]\\.,;:\s@"]+)*)|(".+"))@((\[[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}\])|(([a-zA-Z\-0-9]+\.)+[a-zA-Z]{2,}))$/;
        return re.test(String(email).toLowerCase());
    }

    validateEmail(email) {
        if (this.isValidEmail(email)) {
            const value = this.valuePrefix + email;
            const searchOption = this.slimSelect.getData().find(option => option.value === value);
            // Restore options hidden by the active search before SlimSelect adds and selects the address.
            this.slimSelect.clearSearch();
            const existingOption = this.slimSelect.getData().find(option => option.value === value) ?? searchOption;
            if (existingOption != null) {
                return existingOption;
            }
            let emailObject = {
                text: email,
                value,
                data: {manualEmail: "true"}
            };
            return this.createUserOption(emailObject);
        }
        return false;
    }

    setFavorites(response) {
        if(response.length > 0) {
            let favorites = this.slimSelect.getData();
            for (let j = 0; j < response.length; j++) {
                let user = response[j];
                let prefixedValue = this.valuePrefix + user.email;
                if (this.favorites.filter(f => f.value === prefixedValue).length === 0) {
                    if(favorites.filter(f => f.value === prefixedValue).length === 0) {
                        favorites.push(this.createUserOption({
                            text: [user.firstname, user.name].filter(Boolean).join(" ") + " (" + user.email + ")",
                            value: prefixedValue,
                            selected: false
                        }));
                    }
                }
                if(favorites.length > 0) {
                    this.slimSelect.setData(favorites.map(option => this.createUserOption(option)));
                }
            }
        }
    }

    async populateWithFavorites() {
        try {
            const response = await fetch("/ws-secure/ui/favorites/users", {
                method: 'GET',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    Accept: 'application/json',
                    'Content-Type': "application/json"
                }
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            const payload = await response.json();
            this.setFavorites(payload);
        } catch (error) {
            console.debug('Request failed', error);
        }
    }

    error(e) {
        console.error(e);
    }
}
