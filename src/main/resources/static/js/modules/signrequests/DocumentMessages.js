import {htmx} from "../utils/Htmx.js?version=@resource.version@";

const panel = document.getElementById('es-id-message-panel');
if (panel) {
    const body = document.getElementById('es-id-message-body');
    const headerToggle = document.getElementById('es-id-message-header-toggle');
    const headerLabel = document.getElementById('es-id-message-header-label');
    const pdfWorkspace = document.getElementById('es-id-workspace-pdf');
    const collapseIcon = document.getElementById('es-id-message-collapse-icon');
    const thread = document.getElementById('es-id-message-thread');
    const scroll = document.getElementById('es-id-message-scroll');
    const toggle = document.getElementById('es-id-message-toggle');
    const unread = document.getElementById('es-id-message-unread');
    const error = document.getElementById('es-id-message-error');
    const compose = document.getElementById('es-id-message-compose');
    const arrivalDot = document.getElementById('es-id-message-arrival-dot');
    const arrivalStatus = document.getElementById('es-id-message-arrival-status');
    const summary = document.getElementById('es-id-message-summary');
    const acknowledgement = document.getElementById('es-id-message-acknowledgement');
    let acknowledgementRequested = 0;
    let acknowledgedComment = 0;
    const actionsElement = document.getElementById('es-id-message-actions-modal');
    const actionsBody = document.getElementById('es-id-message-actions-body');
    const actionsError = document.getElementById('es-id-message-actions-error');
    let busy = false;
    let actionsOpen = false;
    let activeMessage = null;
    let actionsTrigger = null;
    let opened = false;
    let initialStatusRevealed = false;

    function incomingIds() {
        return new Set((document.getElementById('es-id-message-count').dataset.incomingIds ?? '').split(',').filter(Boolean));
    }

    let knownIncoming = incomingIds();
    let unreadIncoming = new Set();
    let incomingToReveal = null;
    let highlightedIncoming = null;
    let awaitingAcknowledgement = false;

    function updateIncomingBorder() {
        thread.querySelectorAll('.es-message').forEach(message => {
            const highlighted = message.dataset.commentId === highlightedIncoming;
            for (const className of ['border', 'border-2', 'border-success']) {
                message.classList.toggle(className, highlighted);
            }
        });
    }

    function showArrivalState() {
        const hasUnread = unreadIncoming.size > 0;
        arrivalDot.classList.toggle('d-none', !hasUnread);
        if (hasUnread) {
            arrivalStatus.textContent = panel.dataset.newMessageLabel;
        } else {
            arrivalStatus.textContent = '';
        }
    }

    function markRead() {
        if (panel.dataset.expanded !== 'true' || document.hidden || document.body.classList.contains('es-pdf-render-mode')
                || scroll.scrollHeight - scroll.scrollTop - scroll.clientHeight >= 40) return;
        if (!awaitingAcknowledgement) {
            const renderedIds = new Set(Array.from(thread.querySelectorAll('.es-message[data-own="false"][data-comment-id]'), message => message.dataset.commentId));
            unreadIncoming = new Set(Array.from(unreadIncoming).filter(id => !renderedIds.has(id)));
            showArrivalState();
        }
        if (acknowledgement) {
            const lastComment = Math.max(0, ...Array.from(thread.querySelectorAll('.es-message[data-comment-id]'), message => Number(message.dataset.commentId)));
            if (lastComment > acknowledgementRequested && lastComment > acknowledgedComment) {
                acknowledgementRequested = lastComment;
                document.getElementById('es-id-message-acknowledged-comment').value = String(lastComment);
                htmx.trigger(acknowledgement, 'es-messages-acknowledge');
            }
        }
    }

    function updateIncomingState() {
        const current = incomingIds();
        for (const id of current) {
            if (!knownIncoming.has(id)) {
                unreadIncoming.add(id);
                incomingToReveal = id;
                highlightedIncoming = id;
                awaitingAcknowledgement = true;
            }
        }
        unreadIncoming = new Set(Array.from(unreadIncoming).filter(id => current.has(id)));
        knownIncoming = current;
        if (!current.has(highlightedIncoming)) highlightedIncoming = null;
        updateIncomingBorder();
        summary.textContent = document.getElementById('es-id-message-count').dataset.countLabel;
        showArrivalState();
        updateAvailableHeight();
        if (incomingToReveal) {
            setOpen(true, false);
            if (document.getElementById('es-message-comment-' + incomingToReveal)) {
                scrollToEnd();
                incomingToReveal = null;
            }
        }
        markRead();
    }

    function scrollToEnd() {
        scroll.scrollTop = scroll.scrollHeight;
        unread.classList.add('d-none');
        markRead();
    }

    function refresh() {
        if (!busy && !actionsOpen && !document.hidden && !document.body.classList.contains('es-pdf-render-mode')) {
            if (panel.dataset.expanded === 'true') {
                htmx.trigger(thread, 'es-messages-refresh');
            } else {
                htmx.trigger(document.getElementById('es-id-message-count'), 'es-messages-count-refresh');
            }
        }
    }

    function setPixelProperty(element, name, value) {
        const pixels = value + 'px';
        if (element.style.getPropertyValue(name) !== pixels) {
            element.style.setProperty(name, pixels);
        }
    }

    function positionCapsule() {
        const overlay = document.getElementById('es-id-document-tools-overlay');
        const tools = document.getElementById('es-id-tools');
        if (overlay && tools && pdfWorkspace && panel.parentElement === overlay
            && window.matchMedia("(min-width: 992px)").matches) {
            const overlayRect = overlay.getBoundingClientRect();
            const workspaceRect = pdfWorkspace.getBoundingClientRect();
            const workspaceStyle = getComputedStyle(pdfWorkspace);
            const inset = parseFloat(getComputedStyle(panel).left);
            const right = Math.min(overlayRect.right, workspaceRect.left + pdfWorkspace.clientWidth - parseFloat(workspaceStyle.paddingRight));
            const availableWidth = Math.max(0, right - overlayRect.left - inset * 2);
            headerToggle.classList.replace('px-2', 'px-3');
            headerToggle.classList.replace('gap-1', 'gap-2');
            const labelRange = document.createRange();
            labelRange.selectNodeContents(headerLabel);
            const labelWidth = labelRange.getBoundingClientRect().width;
            const controlsWidth = document.getElementById('es-id-message-icon').getBoundingClientRect().width
                + document.getElementById('es-id-message-count').getBoundingClientRect().width
                + collapseIcon.getBoundingClientRect().width;
            const normalStyle = getComputedStyle(headerToggle);
            const normalMinimum = controlsWidth + labelWidth + parseFloat(normalStyle.paddingLeft)
                + parseFloat(normalStyle.paddingRight) + parseFloat(normalStyle.columnGap) * 3 + 2;
            headerToggle.classList.replace('px-3', 'px-2');
            headerToggle.classList.replace('gap-2', 'gap-1');
            const compactStyle = getComputedStyle(headerToggle);
            const compactMinimum = controlsWidth + parseFloat(compactStyle.paddingLeft)
                + parseFloat(compactStyle.paddingRight) + parseFloat(compactStyle.columnGap) * 3 + 2
                + Math.min(labelWidth, parseFloat(compactStyle.fontSize) * 1.5);
            const gap = 8;
            const toolsWidth = Math.min(600, Math.max(0, availableWidth - compactMinimum - gap));
            const width = Math.min(268, Math.max(0, availableWidth - toolsWidth - gap));
            if (width >= normalMinimum) {
                headerToggle.classList.replace('px-2', 'px-3');
                headerToggle.classList.replace('gap-1', 'gap-2');
            }
            let center = parseFloat(overlay.style.getPropertyValue('--es-document-tools-left'));
            if (!Number.isFinite(center)) center = overlayRect.width / 2;
            const toolsLeft = Math.max(inset + width + gap, Math.min(right - overlayRect.left - inset - toolsWidth, center - toolsWidth / 2));
            setPixelProperty(tools, '--es-message-tools-width', toolsWidth);
            setPixelProperty(tools, '--es-message-tools-offset', toolsLeft + toolsWidth / 2 - center);
            const toolsRect = tools.getBoundingClientRect();
            setPixelProperty(panel, '--es-message-capsule-top', toolsRect.top - overlayRect.top);
            setPixelProperty(panel, '--es-message-capsule-width', width);
        }
    }

    function updateAvailableHeight() {
        positionCapsule();
        const workspace = document.getElementById('es-id-workspace');
        if (workspace) {
            const workspaceRect = workspace.getBoundingClientRect();
            const panelRect = panel.getBoundingClientRect();
            setPixelProperty(panel, '--es-message-available-height', Math.max(0, workspaceRect.bottom - panelRect.bottom - 16));
            setPixelProperty(panel, '--es-message-available-width', Math.max(0, workspaceRect.right - panelRect.left - 8));
        }
    }

    function setOpen(open, refreshThread = true) {
        updateAvailableHeight();
        panel.dataset.expanded = String(open);
        body.classList.toggle('show', open);
        headerToggle.setAttribute('aria-expanded', String(open));
        toggle?.setAttribute('aria-expanded', String(open));
        collapseIcon.classList.toggle('fi-rr-angle-small-up', open);
        collapseIcon.classList.toggle('fi-rr-angle-small-down', !open);
        if (!open) {
            highlightedIncoming = null;
            updateIncomingBorder();
        }
        if (open && !opened) {
            opened = true;
            scrollToEnd();
        }
        if (open) markRead();
        if (open && refreshThread) refresh();
    }

    function prepareAnnotations() {
        thread.querySelectorAll('.es-message[data-page-number]').forEach(message => {
            message.tabIndex = 0;
            message.setAttribute('role', 'link');
            message.setAttribute('aria-label', panel.dataset.anchorLabel);
        });
    }

    function revealInitialStatusMessage() {
        if (initialStatusRevealed || document.body.classList.contains('es-pdf-render-mode')) return;
        initialStatusRevealed = true;
        const message = Array.from(thread.querySelectorAll('.es-message[data-message-type="refusal"], .es-message[data-message-type="expiration"]')).at(-1);
        if (!message) return;
        opened = true;
        setOpen(true, false);
        message.tabIndex = -1;
        message.focus({preventScroll: true});
        scroll.scrollTop += message.getBoundingClientRect().top - scroll.getBoundingClientRect().top - 16;
    }

    function focusAnnotation(message) {
        document.dispatchEvent(new CustomEvent('es-message-focus', {detail: {
            id: Number(message.dataset.commentId),
            pageNumber: Number(message.dataset.pageNumber),
            posX: Number(message.dataset.posX),
            posY: Number(message.dataset.posY)
        }}));
    }

    toggle?.addEventListener('click', () => {
        setOpen(panel.dataset.expanded !== 'true');
        if (panel.dataset.expanded === 'true') {
            textarea?.focus({preventScroll: true});
        }
    });
    headerToggle.addEventListener('click', () => setOpen(panel.dataset.expanded !== 'true'));
    document.getElementById('es-id-message-window-close').addEventListener('click', () => {
        setOpen(false);
        headerToggle.focus();
    });
    const textarea = document.getElementById('es-id-message-text');
    function resizeComposer() {
        if (textarea) {
            textarea.style.height = 'auto';
            textarea.style.height = Math.min(textarea.scrollHeight, 96) + 'px';
        }
    }
    textarea?.addEventListener('input', resizeComposer);
    document.addEventListener('es-messages-toggle', event => setOpen(event.detail.open));
    unread.addEventListener('click', scrollToEnd);
    function acknowledgeIncoming() {
        awaitingAcknowledgement = false;
        markRead();
    }
    panel.addEventListener('pointerdown', acknowledgeIncoming);
    panel.addEventListener('keydown', acknowledgeIncoming);
    scroll.addEventListener('scroll', () => {
        if (scroll.scrollHeight - scroll.scrollTop - scroll.clientHeight < 40) unread.classList.add('d-none');
        markRead();
    });
    panel.addEventListener('keydown', event => {
        if (event.key === 'Escape') {
            setOpen(false);
            headerToggle.focus();
        } else if ((event.key === 'Enter' || event.key === ' ') && event.target.matches('.es-message[data-page-number]')) {
            event.preventDefault();
            focusAnnotation(event.target);
        }
    });
    panel.addEventListener('click', event => {
        const menu = event.target.closest('.es-message-menu');
        if (menu) {
            activeMessage = menu.closest('.es-message');
            actionsTrigger = menu.id;
            actionsBody.replaceChildren(activeMessage.querySelector('template').content.cloneNode(true));
            actionsError.classList.add('d-none');
            htmx.process(actionsBody);
            bootstrap.Modal.getOrCreateInstance(actionsElement).show();
        } else if (!event.target.closest('button, a, input, textarea, form')) {
            const message = event.target.closest('.es-message[data-page-number]');
            if (message) focusAnnotation(message);
        }
    });
    actionsElement.addEventListener('show.bs.modal', () => { actionsOpen = true; });
    actionsElement.addEventListener('hidden.bs.modal', () => {
        actionsOpen = false;
        actionsBody.replaceChildren();
        activeMessage = null;
        document.getElementById(actionsTrigger)?.focus();
    });
    actionsBody.addEventListener('click', event => {
        if (event.target.closest('.es-message-locate') && activeMessage) {
            focusAnnotation(activeMessage);
            bootstrap.Modal.getInstance(actionsElement).hide();
        }
    });
    document.addEventListener('es-message-open', event => {
        setOpen(true, false);
        document.getElementById('es-message-comment-' + event.detail.id)?.scrollIntoView({block: 'nearest'});
    });
    document.addEventListener('htmx:config:request', event => {
        const ctx = event.detail.ctx;
        if (ctx.sourceElement === acknowledgement) return;
        if (panel.contains(ctx.sourceElement) || actionsElement.contains(ctx.sourceElement) || ctx.sourceElement.id === 'es-id-message-annotation') {
            ctx.documentMessages = true;
            ctx.messageAction = actionsElement.contains(ctx.sourceElement);
            ctx.messageCount = ctx.sourceElement.id === 'es-id-message-count';
            busy = true;
            error.classList.add('d-none');
            actionsError.classList.add('d-none');
        }
    });
    document.addEventListener('htmx:before:swap', event => {
        const ctx = event.detail.ctx;
        if (!ctx.documentMessages || ctx.messageCount) return;
        if (ctx.sourceElement === thread && actionsOpen) {
            event.preventDefault();
            return;
        }
        ctx.messagesScrollTop = scroll.scrollTop;
        ctx.messagesAtBottom = scroll.scrollHeight - scroll.scrollTop - scroll.clientHeight < 40;
        ctx.messagesBefore = thread.textContent;
    });
    document.addEventListener('htmx:after:swap', event => {
        const ctx = event.detail.ctx;
        if (!ctx.documentMessages || ctx.messagesApplied || !ctx.response?.raw.ok || ctx.error) return;
        ctx.messagesApplied = true;
        if (ctx.messageCount) {
            updateIncomingState();
            return;
        }
        prepareAnnotations();
        if (ctx.sourceElement === compose || ctx.sourceElement.id === 'es-id-message-annotation') {
            // Preserve text entered after the request started.
            const textarea = ctx.sourceElement.querySelector('textarea');
            if (textarea && textarea.value === ctx.request.body.get('comment')) {
                textarea.value = '';
                resizeComposer();
            }
            setOpen(true, false);
            scrollToEnd();
        } else if (ctx.messagesAtBottom) {
            scrollToEnd();
        } else {
            scroll.scrollTop = ctx.messagesScrollTop;
            if (ctx.messagesBefore !== thread.textContent) unread.classList.remove('d-none');
        }
        if (compose) {
            compose.classList.toggle('d-none', thread.querySelector('#es-id-message-list')?.dataset.writable !== 'true');
        }
        updateIncomingState();
        if (ctx.messageAction) bootstrap.Modal.getInstance(actionsElement)?.hide();
        document.dispatchEvent(new CustomEvent('es-messages-updated'));
    });
    document.addEventListener('htmx:finally:request', event => {
        const ctx = event.detail.ctx;
        if (ctx.sourceElement === acknowledgement) {
            if (ctx.response?.raw.ok && !ctx.error) {
                acknowledgedComment = Math.max(acknowledgedComment, Number(ctx.request.body.get('commentId')));
            }
            acknowledgementRequested = acknowledgedComment;
            return;
        }
        if (!ctx.documentMessages) return;
        busy = false;
        if (ctx.messageCount && ctx.response?.raw.ok && !ctx.error && incomingToReveal) refresh();
        if (!ctx.response?.raw.ok || ctx.error) {
            error.classList.remove('d-none');
            if (ctx.messageAction) actionsError.classList.remove('d-none');
        }
        if (ctx.sourceElement.id === 'es-id-message-annotation') {
            document.dispatchEvent(new CustomEvent('es-message-annotation-saved', {detail: {success: ctx.messagesApplied === true}}));
        }
    });
    const workspace = document.getElementById('es-id-workspace');
    let layoutAnimationFrame = null;
    function scheduleAvailableHeight() {
        if (layoutAnimationFrame != null) return;
        // Resize callbacks must not resize the observed toolbar in the same frame.
        layoutAnimationFrame = window.requestAnimationFrame(() => {
            layoutAnimationFrame = null;
            updateAvailableHeight();
        });
    }
    const resizeObserver = new ResizeObserver(scheduleAvailableHeight);
    if (workspace) resizeObserver.observe(workspace);
    if (pdfWorkspace) resizeObserver.observe(pdfWorkspace);
    const tools = document.getElementById('es-id-tools');
    if (tools) resizeObserver.observe(tools);
    const positionObserver = new MutationObserver(scheduleAvailableHeight);
    const overlay = document.getElementById('es-id-document-tools-overlay');
    if (overlay) positionObserver.observe(overlay, {attributes: true, attributeFilter: ['style']});
    window.addEventListener('resize', scheduleAvailableHeight);
    updateAvailableHeight();
    document.fonts.ready.then(updateAvailableHeight);
    document.addEventListener('es-signrequest-workspace-ready', () => {
        updateAvailableHeight();
        queueMicrotask(revealInitialStatusMessage);
        markRead();
        refresh();
    });
    prepareAnnotations();
    revealInitialStatusMessage();
    markRead();
    document.addEventListener('visibilitychange', () => {
        markRead();
        refresh();
    });
    const poll = window.setInterval(refresh, 10000);
    window.addEventListener('pagehide', () => {
        window.clearInterval(poll);
        resizeObserver.disconnect();
        positionObserver.disconnect();
        window.removeEventListener('resize', scheduleAvailableHeight);
        window.cancelAnimationFrame(layoutAnimationFrame);
    }, {once: true});
}
