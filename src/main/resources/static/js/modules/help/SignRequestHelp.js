import {templateHtml} from "../utils/DomTemplates.js?version=@resource.version@";
import {createHelpTour} from "./HelpTour.js?version=@resource.version@";
import {markIntroAsRead} from "./HelpState.js?version=@resource.version@";

export class SignRequestHelp {

    constructor(doneTour, isOtp) {
        this.doneTour = doneTour;
        this.isOtp = isOtp;
        this.introReadMarked = false;
        this.steps = [];
        this.initListeners();
        this.initStep();
        this.driver = createHelpTour(() => this.markAsRead());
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
        markIntroAsRead('signRequestHelp', this.isOtp);
    }

    initStep() {
        this.steps.push({popover: {description: templateHtml("es-id-help-signrequesthelp-1-template")}});
        this.addStepIfElementExists('#es-id-nav-tools', {
            description: templateHtml("es-id-help-signrequesthelp-2-template")
        });
        this.addStepIfElementExists(['#sign-tools', '[id^="es-id-cross-tools_"]'], {
            description: templateHtml("es-id-help-signrequesthelp-3-template"), side: 'bottom'
        });
        this.addStepIfElementExists('#es-id-sidebar', {
            description: templateHtml("es-id-help-signrequesthelp-4-template"), side: 'right'
        });
        this.addStepIfElementExists(['#cross', '[id^="es-id-cross_"]'], {
            description: templateHtml("es-id-help-signrequesthelp-5-template"), side: 'bottom'
        });
        this.addStepIfElementExists('#es-id-sign-buttons', {
            description: templateHtml("es-id-help-signrequesthelp-6-template"), side: 'left'
        });
    }

    addStepIfElementExists(selectors, stepOptions) {
        const element = this.findFirstExistingElement(selectors);
        if (element == null) {
            return;
        }

        this.steps.push({
            popover: stepOptions,
            element: element
        });
    }

    findFirstExistingElement(selectors) {
        const selectorList = Array.isArray(selectors) ? selectors : [selectors];

        for (const selector of selectorList) {
            const candidates = Array.from(document.querySelectorAll(selector));
            const matchingElement = candidates.find(element => this.isHelpTargetVisible(element));
            if (matchingElement != null) {
                return matchingElement;
            }
        }

        return null;
    }

    isHelpTargetVisible(element) {
        if (element == null) {
            return false;
        }

        if (element.classList.contains('d-none')) {
            return false;
        }

        return Boolean(element.innerHTML?.trim());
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
