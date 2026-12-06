import {driver} from '/vendor/driver.js/dist/driver.js.mjs?version=@resource.version@';
import {cloneTemplate, templateHtml} from '../utils/DomTemplates.js?version=@resource.version@';

export function createHelpTour(onComplete, overlayOpacity = 0.3, disableActiveInteraction = false) {
    return driver({
        overlayOpacity,
        disableActiveInteraction,
        allowClose: true,
        allowKeyboardControl: true,
        showButtons: ['previous', 'next', 'close'],
        popoverClass: 'es-help-tour',
        nextBtnText: templateHtml('es-help-settings-next-template'),
        prevBtnText: templateHtml('es-help-settings-prev-template'),
        doneBtnText: templateHtml('es-help-settings-done-template'),
        closeBtnLabel: cloneTemplate('es-help-close-template').textContent.trim(),
        onHighlightStarted: () => window.scrollTo(0, 0),
        onDestroyed: (element, step, {reason}) => {
            if (reason === 'done') {
                onComplete();
            }
        },
        onPopoverRender: (popover, {driver}) => {
            for (const button of [popover.previousButton, popover.nextButton]) {
                button.classList.remove('driver-popover-footer-btn');
                button.classList.add('btn', 'btn-sm', 'btn-light', 'ms-1', 'btn-outline-dark');
            }
            const navigation = document.createElement('nav');
            navigation.id = 'es-help-tour-steps';
            navigation.className = 'd-flex flex-wrap justify-content-center gap-2 my-3';
            navigation.setAttribute('aria-label', cloneTemplate('es-help-steps-template').textContent.trim());
            const stepLabel = cloneTemplate('es-help-step-template').textContent.trim();
            driver.getConfig().steps.forEach((step, index) => {
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'btn btn-sm rounded-circle p-1';
                button.setAttribute('aria-label', stepLabel.replace('{0}', String(index + 1)));
                button.title = button.getAttribute('aria-label');
                if (index === driver.getActiveIndex()) {
                    button.classList.add('btn-secondary');
                    button.setAttribute('aria-current', 'step');
                } else {
                    button.classList.add('btn-outline-secondary');
                }
                button.addEventListener('click', () => driver.moveTo(index));
                navigation.append(button);
            });
            popover.description.after(navigation);
        }
    });
}
