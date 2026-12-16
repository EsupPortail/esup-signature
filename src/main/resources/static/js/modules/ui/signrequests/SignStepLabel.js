export function getSignStepLabel(stepNumber, fallbackLabel = '') {
    const parsedStepNumber = parseInt(stepNumber, 10);
    if (!Number.isFinite(parsedStepNumber)) {
        return '';
    }
    const label = document.getElementById('es-sign-step-labels')
        ?.querySelector(`[data-es-step-number="${parsedStepNumber}"]`)?.textContent?.trim();
    if (label) {
        return label;
    }
    return fallbackLabel.replace('{0}', String(parsedStepNumber));
}

export function renderSignStepLabel(content, stepNumber, recipientId) {
    const text = content.querySelector('.es-sign-text');
    const stepLabel = getSignStepLabel(stepNumber, text.dataset.stepLabel);
    content.querySelector('[data-sign-step]').textContent = ' ' + stepLabel;
    const recipient = content.querySelector('[data-sign-recipient]');
    const parsedRecipientId = parseInt(recipientId, 10);
    const parsedStepNumber = parseInt(stepNumber, 10);
    let recipientName = '';
    if (Number.isFinite(parsedRecipientId) && Number.isFinite(parsedStepNumber)) {
        recipientName = document.getElementById('es-sign-step-labels')
            ?.querySelector(`[data-es-recipient-step-number="${parsedStepNumber}"][data-es-recipient-id="${parsedRecipientId}"]`)?.textContent?.trim() ?? '';
    }
    if (recipient != null) {
        recipient.hidden = !recipientName;
        recipient.querySelector('[data-sign-recipient-name]').textContent = recipientName;
    }
}
