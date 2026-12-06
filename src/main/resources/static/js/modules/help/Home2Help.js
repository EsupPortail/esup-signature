import {templateHtml} from "../utils/DomTemplates.js?version=@resource.version@";
import {createHelpTour} from "./HelpTour.js?version=@resource.version@";
import {markIntroAsRead} from "./HelpState.js?version=@resource.version@";

export class Home2Help {

    constructor(doneTour) {
        this.doneTour = doneTour;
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
        markIntroAsRead('home2Help');
    }

    initStep() {
        this.steps.push({
            element: '#es-id-header',
            popover: {description: templateHtml("es-id-help-home2help-1-template")}
        });
        if (document.getElementById("es-id-navbar-buttons")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-navbar-buttons',
                popover: {description: templateHtml("es-id-help-home2help-2-template")}
            });
        }
        if (document.getElementById("es-id-user-buttons")?.innerHTML.trim()) {

            this.steps.push({
                element: '#es-id-user-buttons',
                popover: {description: templateHtml("es-id-help-home2help-3-template"), side: 'left'}
            });
        }
        if (document.getElementById("es-id-new-self-sign")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-new-self-sign',
                popover: {description: templateHtml("es-id-help-home2help-4-template"), side: 'right'}
            });
        }
        if (document.getElementById("es-id-new-fast-sign")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-new-fast-sign',
                popover: {description: templateHtml("es-id-help-home2help-5-template"), side: 'right'}
            });
        }
        if (document.getElementById("es-id-start-wizard-custom-button")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-start-wizard-custom-button',
                popover: {description: templateHtml("es-id-help-home2help-6-template"), side: 'right'}
            });
        }
        if (document.getElementById("es-id-all-modal-button")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-all-modal-button',
                popover: {description: templateHtml("es-id-help-home2help-7-template"), side: 'right'}
            });
        }
        if (document.getElementById("newSignDemand")?.innerHTML.trim()) {
            this.steps.push({
                element: '#newSignDemand',
                popover: {description: templateHtml("es-id-help-home2help-8-template"), side: 'right'}
            });
        }
        if (document.getElementById("es-id-shortcuts")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-shortcuts',
                popover: {description: templateHtml("es-id-help-home2help-9-template"), side: 'right'}
            });
        }
        if (document.getElementById("es-id-to-sign-list")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-to-sign-list',
                popover: {description: templateHtml("es-id-help-home2help-10-template"), side: 'right'}
            });
        }
        if (document.getElementById("es-id-my-favorites")?.innerHTML.trim()) {
            this.steps.push({
                element: '#es-id-my-favorites',
                popover: {description: templateHtml("es-id-help-home2help-11-template"), side: 'right'}
            });
        }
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
