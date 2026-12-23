import {htmx} from '../utils/Htmx.js?version=@resource.version@';
import {initUserSettings} from './UserSettingsBootstrap.js?version=@resource.version@';
import ShareUi from '../ui/users/ShareUi.js?version=@resource.version@';
import {initUserReplace} from './UserReplaceBootstrap.js?version=@resource.version@';
import {initDssClientSettings} from './DssClientSettingsBootstrap.js?version=@resource.version@';
import {attachDirtyIndicator} from '../ui/DirtyIndicator.js?version=@resource.version@';

const root = document.getElementById('es-settings-workspace');
const panels = document.getElementById('es-user-settings-view');
const feedback = document.getElementById('es-settings-feedback');
const initialized = new WeakSet();
const dirtyIndicators = new WeakMap();
const loading = new Map();
const endpoints = new Map(Array.from(root.querySelectorAll('[data-settings-section]'), link => {
    const section = link.dataset.settingsSection;
    return [section, '/user/users/sections/' + section];
}));
endpoints.set('preferences', '/user/users/sections/preferences');
let activeSection = 'preferences';
let operationResultTimeout;
let operationResultRemovalTimeout;
const operationResultDismissDelay = 5000;
const operationResultFadeDelay = 200;

function panel(section) {
    return document.getElementById('es-settings-panel-' + section);
}

function revealFeedback() {
    if (!window.matchMedia('(min-width: 1200px)').matches) {
        bootstrap.Offcanvas.getOrCreateInstance(document.getElementById('es-id-float-buttons')).show();
    }
}

function showFeedback(message, reveal = true) {
    window.clearTimeout(operationResultTimeout);
    window.clearTimeout(operationResultRemovalTimeout);
    operationResultTimeout = undefined;
    operationResultRemovalTimeout = undefined;
    feedback.textContent = message;
    if (message && reveal) revealFeedback();
}

function fadeOutOperationResult() {
    window.clearTimeout(operationResultTimeout);
    window.clearTimeout(operationResultRemovalTimeout);
    operationResultTimeout = undefined;
    operationResultRemovalTimeout = undefined;
    const result = feedback.querySelector('#es-settings-operation-result');
    if (!result) return;
    result.classList.remove('show');
    const removeResult = () => {
        result.remove();
        window.clearTimeout(operationResultRemovalTimeout);
        operationResultRemovalTimeout = undefined;
    };
    result.addEventListener('transitionend', removeResult, {once: true});
    operationResultRemovalTimeout = window.setTimeout(removeResult, operationResultFadeDelay);
}

function scheduleOperationResultDismissal() {
    window.clearTimeout(operationResultTimeout);
    window.clearTimeout(operationResultRemovalTimeout);
    operationResultTimeout = undefined;
    operationResultRemovalTimeout = undefined;
    const result = feedback.querySelector('#es-settings-operation-result');
    if (!result) return;
    result.classList.add('fade', 'show');
    operationResultTimeout = window.setTimeout(fadeOutOperationResult, operationResultDismissDelay);
}

function dismissOperationResultOnChange(event) {
    if (event.isTrusted && event.target.closest('input, select, textarea, [contenteditable="true"]')) {
        fadeOutOperationResult();
    }
}

function updateDirtyStatus() {
    const currentPanel = panel(activeSection);
    let dirty = currentPanel?.querySelector('.es-form-dirty-indicator') != null;
    const preferencesDirty = document.getElementById('es-settings-save-icon').classList.contains('es-form-dirty-indicator');
    if (activeSection === 'preferences' && preferencesDirty) dirty = true;
    const saving = document.getElementById('es-settings-save').disabled;
    root.querySelectorAll('[data-settings-preferences-save]').forEach(saveButton => {
        const cardDirty = saveButton.dataset.settingsDirty === 'true';
        saveButton.classList.toggle('invisible', !cardDirty);
        const disabled = !cardDirty || saving;
        if (saveButton.disabled !== disabled) saveButton.disabled = disabled;
    });
    document.getElementById('es-settings-dirty-status').classList.toggle('d-none', !dirty);
    const mobileSaveBar = document.getElementById('es-settings-mobile-save-bar');
    const showMobileSave = activeSection === 'preferences' && dirty;
    mobileSaveBar.classList.toggle('d-none', !showMobileSave);
    mobileSaveBar.classList.toggle('d-flex', showMobileSave);
    const mobileSave = document.getElementById('es-settings-mobile-save');
    if (mobileSave.disabled !== saving) mobileSave.disabled = saving;
}

function modalFeedback(form, result) {
    if (result.dataset.settingsSuccess !== 'true') result.className = 'alert alert-danger mb-0';
    const modal = form.closest('.modal');
    if (!modal) return;
    modal.querySelector('[data-settings-result]')?.remove();
    result.id = modal.id + '-result';
    modal.querySelector('.modal-body').prepend(result);
}

function initializeForms(currentPanel) {
    currentPanel.querySelectorAll('form').forEach(form => {
        if (form.getAttribute('id') === 'es-id-user-params-form' || dirtyIndicators.has(form)) return;
        if (form.esDirtyIndicator) {
            dirtyIndicators.set(form, form.esDirtyIndicator);
            return;
        }
        const saveButton = form.querySelector('[type="submit"], #es-id-submit-share');
        if (saveButton) dirtyIndicators.set(form, attachDirtyIndicator({form, saveButton, markCleanOnSubmit: false}));
    });
}

function initialize(currentPanel) {
    if (initialized.has(currentPanel)) return;
    initialized.add(currentPanel);
    const section = currentPanel.dataset.settingsPanel;
    currentPanel.hidden = section !== activeSection;
    if (section === 'preferences') initUserSettings();
    else if (section === 'delegations') new ShareUi();
    else if (section === 'remplacement') initUserReplace();
    else if (section === 'appareils') initDssClientSettings();
    initializeForms(currentPanel);
    document.dispatchEvent(new CustomEvent('es:user-settings-loaded', {detail: {root: currentPanel}}));
}

function show(section, focus = true) {
    if (section !== activeSection) {
        panel(activeSection)?.querySelectorAll('.modal.show').forEach(element => bootstrap.Modal.getInstance(element)?.hide());
    }
    activeSection = section;
    panels.querySelectorAll('[data-settings-panel]').forEach(element => {
        element.hidden = element.dataset.settingsPanel !== section;
    });
    root.querySelectorAll('[data-settings-section]').forEach(link => {
        const selected = link.dataset.settingsSection === section;
        link.classList.toggle('bg-body-secondary', selected);
        link.classList.toggle('fw-semibold', selected);
        if (selected) link.setAttribute('aria-current', 'page');
        else link.removeAttribute('aria-current');
    });
    const heading = document.getElementById('es-settings-heading-' + section);
    const breadcrumb = document.getElementById('es-id-user-settings-breadcrumb-title');
    const selectedLink = document.getElementById('es-settings-nav-' + section);
    if (heading) {
        breadcrumb.textContent = heading.querySelector('h1').textContent;
        if (focus) heading.focus({preventScroll: true});
    } else if (selectedLink) {
        breadcrumb.textContent = selectedLink.querySelector('.sidebar-label').textContent;
    }
    breadcrumb.parentElement.title = breadcrumb.textContent;
    bootstrap.Offcanvas.getInstance(document.getElementById('es-id-sidebar'))?.hide();
    updateDirtyStatus();
    if (section === 'preferences') window.userUi?.refreshSignaturePadLayout();
}

async function navigate(focus = true) {
    let section = location.hash.slice(1) || 'preferences';
    if (!endpoints.has(section)) section = 'preferences';
    let currentPanel = panel(section);
    if (currentPanel && !currentPanel.hasAttribute('aria-busy') && !initialized.has(currentPanel)) initialize(currentPanel);
    show(section, false);
    if (!currentPanel) {
        currentPanel = document.createElement('section');
        currentPanel.id = 'es-settings-panel-' + section;
        currentPanel.dataset.settingsPanel = section;
        currentPanel.setAttribute('aria-busy', 'true');
        panels.append(currentPanel);
    }
    if (!initialized.has(currentPanel)) {
        if (!loading.has(section)) {
            let endpoint = endpoints.get(section);
            if (section === 'delegations' && new URLSearchParams(location.search).has('edit')) {
                endpoint += '?' + new URLSearchParams({edit: new URLSearchParams(location.search).get('edit')});
            }
            loading.set(section, htmx.ajax('GET', endpoint, {
                target: currentPanel, select: '[data-settings-panel="' + section + '"]', swap: 'outerHTML'
            }).finally(() => loading.delete(section)));
        }
        try {
            await loading.get(section);
            currentPanel = panel(section);
            if (currentPanel.hasAttribute('aria-busy')) throw new Error('Missing settings panel');
            initialize(currentPanel);
        } catch (error) {
            currentPanel?.remove();
            showFeedback(panels.dataset.errorMessage);
            return;
        }
    }
    if ((location.hash.slice(1) || 'preferences') === section) show(section, focus);
}

async function refresh(section) {
    const current = panel(section);
    if (!current) return;
    let target = current;
    let selector = '[data-settings-panel="' + section + '"]';
    let endpoint = endpoints.get(section);
    if (section === 'delegations') {
        target = document.getElementById('es-settings-delegations-list');
        selector = '#es-settings-delegations-list';
    } else if (section === 'saisies') {
        target = document.getElementById('es-settings-memorized-sections');
        selector = '#es-settings-memorized-sections';
    } else if (section === 'appareils') {
        target = document.getElementById('es-settings-device-list');
        selector = '#es-settings-device-list';
        endpoint += '/list';
    } else if (section === 'preferences') {
        document.dispatchEvent(new CustomEvent('es:user-settings-saved'));
        return;
    }
    await htmx.ajax('GET', endpoint, {target, select: selector, swap: 'outerHTML'});
    initialize(panel(section));
    show(activeSection, false);
}

root.addEventListener('click', async event => {
    const action = event.target.closest('[data-settings-action]');
    if (action) {
        event.preventDefault();
        const section = action.dataset.settingsAction;
        if (!endpoints.has(section)) return;
        if (location.hash !== '#' + section) history.pushState(history.state, '', '#' + section);
        await navigate();
        if (panel(section)?.hidden !== false) return;
        const drawer = bootstrap.Offcanvas.getInstance(document.getElementById('es-id-float-buttons'));
        if (drawer && document.getElementById('es-id-float-buttons').classList.contains('show')) {
            await new Promise(resolve => {
                document.getElementById('es-id-float-buttons').addEventListener('hidden.bs.offcanvas', resolve, {once: true});
                drawer.hide();
            });
        }
        if (section === 'preferences') window.userUi.save();
        else if (section === 'saisies') document.getElementById('es-personal-property-add')?.click();
        else {
            const modalIds = {delegations: 'es-id-new-share-modal', remplacement: 'es-id-new-replace-modal', appareils: 'es-id-dss-client-pairing-modal'};
            bootstrap.Modal.getOrCreateInstance(document.getElementById(modalIds[section])).show(action);
        }
        return;
    }
    const link = event.target.closest('[data-settings-section]');
    if (!link || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    const hash = '#' + link.dataset.settingsSection;
    if (location.hash === hash) navigate();
    else location.hash = hash;
});
window.addEventListener('hashchange', () => navigate());

const skipLink = document.getElementById('es-skip-link');
skipLink?.addEventListener('click', event => {
    if (event.defaultPrevented || event.button > 0 || event.ctrlKey || event.metaKey
            || event.altKey || event.shiftKey) return;
    event.preventDefault();
    document.getElementById('es-skip-target')?.focus({preventScroll: true});
});

root.addEventListener('input', dismissOperationResultOnChange);
root.addEventListener('change', dismissOperationResultOnChange);
root.addEventListener('click', event => {
    if (event.isTrusted && event.target.closest(
        '#es-settings-save-information, #es-personal-property-add, [data-remove-personal-property-row], [data-clear-personal-property-value]'
    )) {
        fadeOutOperationResult();
    }
});

document.addEventListener('show.bs.modal', event => {
    if (event.target.id !== 'es-id-test-keystore') return;
    const password = document.getElementById('es-id-test-keystore-password');
    if (password) password.parentElement.hidden = false;
    const submit = document.getElementById('es-test-keystore-submit');
    if (submit) submit.hidden = false;
    document.getElementById('es-id-test-keystore-result')?.remove();
});

// Existing forms keep their server contracts; only their response is local to this workspace.
document.addEventListener('submit', event => {
    const form = event.target;
    const submitter = event.submitter;
    if (!form.closest('#es-settings-workspace') && !submitter?.closest('#es-settings-workspace')) return;
    if (form.matches('[hx-post], [hx\\:post], [hx-put], [hx-delete], [hx-patch]')) return;
    event.preventDefault();
    if (form.dataset.confirmMessage && !window.confirm(form.dataset.confirmMessage)) return;
    if (form.dataset.settingsSubmitting === 'true') return;
    const sourcePanel = form.closest('[data-settings-panel]') || submitter?.closest('[data-settings-panel]');
    const section = sourcePanel?.dataset.settingsPanel || activeSection;
    let action = form.action;
    let method = form.method;
    if (submitter?.hasAttribute('formaction')) action = submitter.formAction;
    if (submitter?.hasAttribute('formmethod')) method = submitter.formMethod;
    const source = submitter || Array.from(form.querySelectorAll('[type="submit"]')).find(button => button.form === form) || form;
    htmx.ajax(method.toUpperCase(), action, {
        source, event, target: feedback, swap: 'innerHTML', esSettingsOperation: {form, section}
    });
});

document.addEventListener('htmx:config:request', event => {
    const operation = event.detail.ctx.esSettingsOperation;
    if (operation) event.detail.ctx.request.headers['X-ES-Settings'] = 'true';
});
document.addEventListener('htmx:before:request', event => {
    const operation = event.detail.ctx.esSettingsOperation;
    if (!operation) return;
    operation.form.dataset.settingsSubmitting = 'true';
    operation.form.inert = true;
    const modal = operation.form.closest('.modal');
    modal?.querySelector('[data-settings-result]')?.remove();
    if (modal) document.getElementById(modal.id + '-error')?.remove();
    if (operation.form.getAttribute('id') === 'es-id-user-params-form') document.getElementById('es-settings-save').disabled = true;
});
document.addEventListener('htmx:after:swap', async event => {
    const operation = event.detail.ctx?.esSettingsOperation;
    if (!operation) {
        const currentPanel = event.detail.ctx?.target?.closest('[data-settings-panel]');
        if (currentPanel) initializeForms(currentPanel);
        return;
    }
    const result = feedback.querySelector('[data-settings-result]');
    if (!result) return;
    const {form, section} = operation;
    if (result.dataset.settingsSuccess !== 'true') {
        modalFeedback(form, result);
        return;
    }
    if (result.dataset.settingsCustom === 'true') {
        const summary = result.dataset.settingsSummary;
        modalFeedback(form, result);
        showFeedback(summary, false);
        form.reset();
        const password = form.querySelector('#es-id-test-keystore-password');
        if (password) password.parentElement.hidden = true;
        const submit = form.querySelector('#es-test-keystore-submit');
        if (submit) submit.hidden = true;
        dirtyIndicators.get(form)?.markClean();
        return;
    }
    scheduleOperationResultDismissal();
    const modal = form.closest('.modal');
    let closed = Promise.resolve();
    if (modal?.classList.contains('show')) {
        closed = new Promise(resolve => modal.addEventListener('hidden.bs.modal', resolve, {once: true}));
        bootstrap.Modal.getInstance(modal)?.hide();
    }
    if (form.getAttribute('id') === 'es-id-user-params-form') {
        window.userUi.userSignatureCrop.reset();
        window.userUi.userSignaturePad.clear();
        form.querySelectorAll('input[type="file"]').forEach(input => { input.value = ''; });
        document.getElementById('es-id-mobile-sign-token').value = '';
        window.userUi.markSettingsClean();
    } else if (modal) {
        form.reset();
        form.querySelectorAll('select').forEach(select => {
            const slim = select.slimSelect || select.slim;
            if (slim) slim.setSelected(Array.from(select.selectedOptions, option => option.value));
            select.dispatchEvent(new Event('change', {bubbles: true}));
        });
        dirtyIndicators.get(form)?.markClean();
    }
    if (result.dataset.settingsAccessToken) document.getElementById('es-id-csv-token').value = result.dataset.settingsAccessToken;
    try {
        await closed;
        await refresh(section);
    } catch (error) {
        showFeedback(panels.dataset.errorMessage);
    }
    updateDirtyStatus();
    revealFeedback();
});
document.addEventListener('htmx:finally:request', event => {
    const ctx = event.detail.ctx;
    const operation = ctx?.esSettingsOperation;
    if (!operation) {
        if (ctx?.sourceElement?.closest('#es-settings-workspace') && (ctx.error || !ctx.response?.raw.ok)) {
            showFeedback(panels.dataset.errorMessage);
        }
        return;
    }
    operation.form.inert = false;
    delete operation.form.dataset.settingsSubmitting;
    if (operation.form.getAttribute('id') === 'es-id-user-params-form') document.getElementById('es-settings-save').disabled = false;
    if (ctx.error || !ctx.response?.raw.ok) {
        const modal = operation.form.closest('.modal');
        showFeedback(panels.dataset.errorMessage, !modal?.classList.contains('show'));
        if (modal) {
            const message = document.createElement('p');
            message.id = modal.id + '-error';
            message.className = 'alert alert-danger';
            message.textContent = panels.dataset.errorMessage;
            document.getElementById(message.id)?.remove();
            modal.querySelector('.modal-body').prepend(message);
        }
    }
});
document.addEventListener('es:settings-devices-changed', () => refresh('appareils').catch(() => {
    showFeedback(panels.dataset.errorMessage);
}));
window.addEventListener('beforeunload', event => {
    if (root.querySelector('.es-form-dirty-indicator')) { event.preventDefault(); event.returnValue = ''; }
});
new MutationObserver(updateDirtyStatus).observe(root, {attributes: true, attributeFilter: ['class', 'disabled', 'data-settings-dirty'], subtree: true});
navigate(false);
