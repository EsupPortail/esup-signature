import {templateHtml} from "../utils/DomTemplates.js?version=@resource.version@";
import {createHelpTour} from "./HelpTour.js?version=@resource.version@";
import {markIntroAsRead} from "./HelpState.js?version=@resource.version@";

export class UserParamsHelp {

    constructor(doneTour, isOtp) {
        this.doneTour = doneTour;
        this.isOtp = isOtp;
        this.introReadMarked = false;
        this.steps = [];
        this.initListeners();
        this.initStep();
        this.driver = createHelpTour(() => this.markAsRead(), 0.8, true);
        this.driver.setSteps(this.steps);
    }

    initListeners() {
        document.getElementById("es-id-help-start-button")?.addEventListener('click', () => this.start());
    }

    markAsRead() {
        if (this.introReadMarked) {
            return;
        }

        this.introReadMarked = true;
        this.doneTour = true;
        markIntroAsRead('userSettingsHelp', this.isOtp);
    }

    initStep() {

        this.steps.push({popover: {description: templateHtml('es-id-help-userparamshelp-1-template')}});
        const sections = ['preferences', 'delegations', 'remplacement', 'saisies', 'appareils'];
        sections.forEach((section, index) => {
            const element = document.getElementById('es-settings-nav-' + section);
            if (element) {
                const step = {
                    popover: {description: templateHtml('es-id-help-userparamshelp-' + (index + 2) + '-template')}
                };
                const bounds = element.getBoundingClientRect();
                if (bounds.width > 0 && bounds.right > 0 && bounds.left < window.innerWidth) {
                    step.element = element;
                }
                this.steps.push(step);
            }
        });
        this.steps.push({popover: {description: templateHtml('es-id-help-userparamshelp-7-template')}});
    }

    autoStart() {
        if (!this.doneTour) {
            this.driver.drive();
        }
    }

    start() {
        const modal = document.getElementById('es-id-help-modal');
        if (modal != null) {
            bootstrap.Modal.getOrCreateInstance(modal).hide();
        }
        this.driver.drive();
    }

}
