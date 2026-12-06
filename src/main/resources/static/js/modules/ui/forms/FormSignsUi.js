import {Message} from "../../../prototypes/Message.js?version=@resource.version@";
import NotificationCenter from "../NotificationCenter.js?version=@resource.version@";
import {attachDirtyIndicator} from "../DirtyIndicator.js?version=@resource.version@";

export default class FormSignsUi {

    constructor(domain, formId, csrf) {
        console.info("Starting Form Signs UI");
        this.notificationCenter = new NotificationCenter();
        this.dirtyIndicator = null;
        this.domain = domain;
        this.formId = formId;
        this.csrf = csrf;
        this.initListeners();
    }

    initListeners() {
        document.getElementById('saveButton')?.addEventListener('click', () => this.save());
        this.initDirtyIndicator();
    }

    initDirtyIndicator() {
        if (this.dirtyIndicator != null) {
            return;
        }

        const formContainer = document.querySelector('#es-id-update-signs-modal .modal-content');
        const saveButton = document.getElementById('saveButton');

        if (!formContainer || !saveButton) {
            return;
        }

        this.dirtyIndicator = attachDirtyIndicator({
            form: formContainer,
            saveButton
        });
    }

    async save() {
        let self = this;
        let srpMap = [];
        document.querySelectorAll('select[id^="srp_"]').forEach(select => {
            const option = select.selectedOptions[0];
            let value = null;
            if (option != null && !option.disabled && !option.parentElement.matches('optgroup:disabled')) value = option.value;
            srpMap.push(select.id.split('_')[1], value);
        });
        try {
            const response = await fetch("/" + self.domain + "/forms/update-signs-order/" + self.formId + "?" + this.csrf.parameterName + "=" + this.csrf.token, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                },
                body: new URLSearchParams({
                    "srpMap": JSON.stringify(srpMap)
                })
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            self.dirtyIndicator?.markClean();
            document.location.reload();
        } catch (data) {
            let message = new Message();
            message.type = "error";
            message.text = "Problème lors de l'enregistrement";
            message.object = null;
            self.notificationCenter.launch(message);
        }
    }
}