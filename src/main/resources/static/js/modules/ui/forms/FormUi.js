import {trackSectionNavigation} from "../SectionNavigation.js?version=@resource.version@";
import {attachDirtyIndicator} from "../DirtyIndicator.js?version=@resource.version@";

export class FormUi {

    constructor() {
        this.form = null;
        this.isInitialized = false;

        if (document.documentElement.dataset.globalUiReady === 'true') {
            queueMicrotask(() => this.initListeners());
            return;
        }

        document.addEventListener('globalUiReady', () => this.initListeners(), { once: true });
    }

    initListeners() {
        if (this.isInitialized) {
            return;
        }

        this.form = document.getElementById('es-id-form-update');
        const saveButton = document.getElementById('saveButton');

        if (!this.form || !saveButton) {
            return;
        }

        this.isInitialized = true;

        this.initSectionNavigation();
        const actionText = document.getElementById('es-id-action-text');
        this.initActionEditor(actionText);
        this.initSaveButton(saveButton);

        attachDirtyIndicator({
            form: this.form,
            saveButton,
            extraInputs: actionText ? [actionText] : []
        });
    }

    initSectionNavigation() {
        trackSectionNavigation('es-id-form-update-content', 'es-id-form-update-navigation-card', 'data-es-form-section');
        const navigation = document.getElementById('es-id-form-update-content');
        if (!navigation) {
            return;
        }

        navigation.addEventListener('click', event => {
            const button = event.target.closest('[data-es-form-section]');
            const section = button && document.getElementById(button.dataset.esFormSection);
            if (!section) {
                return;
            }

            navigation.scrollTo({
                top: navigation.scrollTop + section.getBoundingClientRect().top - navigation.getBoundingClientRect().top,
                behavior: 'smooth'
            });
        });
    }

    initActionEditor(actionText) {
        const actionEditor = document.getElementById('es-id-action-div');
        if (!actionText || !actionEditor || typeof ace === 'undefined') {
            return;
        }

        ace.require("ace/ext/language_tools");
        const editor = ace.edit(actionEditor, {
            mode: "ace/mode/javascript",
            autoScrollEditorIntoView: true,
            enableBasicAutocompletion: true,
            selectionStyle: "text"
        });

        actionText.hidden = true;
        editor.getSession().setValue(actionText.value);
        editor.getSession().on('change', () => {
            actionText.value = editor.getSession().getValue();
            actionText.dispatchEvent(new Event('change', {bubbles: true}));
        });
    }

    initSaveButton(saveButton) {
        saveButton.addEventListener('click', () => this.form.requestSubmit());
    }
}
