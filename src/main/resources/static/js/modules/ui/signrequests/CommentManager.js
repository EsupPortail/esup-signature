import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";
import {bringDocumentOverlayToFront} from "./DocumentOverlayStack.js?version=@resource.version@";
import {layoutSize, layoutPosition, setStyles} from "../../utils/DomGeometry.js?version=@resource.version@";
export class CommentManager {

    static bindings = new Map();
    static dialogControllers = new Map();

    static COMMENT_COORDINATE_MARGIN_X = 0;
    static COMMENT_COORDINATE_MARGIN_Y = 32;
    static COMMENT_TARGET_WIDTH = 200;
    static COMMENT_TARGET_HEIGHT = 100;

    constructor(state, options = {}) {
        this.state = state;
        this.positionLocked = false;
        this.commentSaving = false;
        this.dialogAnchor = null;
        this.activeWorkspaceScope = [];
        this.preservedWorkspaceVisualScope = [];
        this.preservedSidebarScope = [];
        this.options = {
            eventNamespace: options.eventNamespace ?? ".commentManager",
            commentDialogNamespace: options.commentDialogNamespace ?? ".commentManagerDialog",
            getPdfViewer: options.getPdfViewer ?? (() => null),
            getComments: options.getComments ?? (() => []),
            isEditable: options.isEditable ?? (() => false),
            isDisplayComments: options.isDisplayComments ?? (() => false),
            setDisplayComments: options.setDisplayComments ?? (() => {}),
            isAddSpotEnabled: options.isAddSpotEnabled ?? (() => false),
            setAddSpotEnabled: options.setAddSpotEnabled ?? (() => {}),
            isAddCommentEnabled: options.isAddCommentEnabled ?? (() => false),
            setAddCommentEnabled: options.setAddCommentEnabled ?? (() => {}),
            setToolsDisabled: options.setToolsDisabled ?? (() => {}),
            setInsertActionsDisabled: options.setInsertActionsDisabled ?? (() => {}),
            setSignSpacesDroppableEnabled: options.setSignSpacesDroppableEnabled ?? (() => {}),
            setCommentAddButtonsState: options.setCommentAddButtonsState ?? (() => {}),
            lockSigns: options.lockSigns ?? (() => {}),
            setPointItEnabled: options.setPointItEnabled ?? (() => {}),
            selectChangeMode: options.selectChangeMode ?? (() => {}),
            showAllPostits: options.showAllPostits ?? (() => {}),
            hideAllPostits: options.hideAllPostits ?? (() => {}),
            reloadPage: options.reloadPage ?? (() => document.location.reload()),
            restoreAddSpotButton: options.restoreAddSpotButton ?? (() => {}),
            signRequestId: options.signRequestId ?? (() => null),
            isOtp: options.isOtp ?? (() => false),
            csrf: options.csrf ?? (() => null),
            status: options.status ?? (() => null)
        };
    }

    bind(eventNamespace = this.options.eventNamespace) {
        CommentManager.bindings.get(eventNamespace)?.abort();
        this.bindingController?.abort();
        this.bindingController = new AbortController();
        CommentManager.bindings.set(eventNamespace, this.bindingController);
        const signal = this.bindingController.signal;
        for (const button of document.querySelectorAll(".toggleComments")) {
            button.addEventListener("click", () => {
                if (this.options.isDisplayComments()) this.hideComments();
                else this.showComments();
            }, {signal});
        }
        document.addEventListener('es-messages-updated', () => this.refresh(), {signal});
        document.addEventListener('es-message-focus', event => this.focusComment(event.detail), {signal});
        document.addEventListener('es-message-annotation-saved', event => {
            this.commentSaving = false;
            const saveButton = document.getElementById('es-id-save-comment-button');
            if (saveButton != null) {
                saveButton.disabled = false;
                saveButton.removeAttribute('aria-busy');
            }
            if (event.detail.success) {
                const text = document.getElementById('es-id-postit-comment');
                if (text != null) text.value = '';
                this.exitCommentAddMode();
                this.refresh();
            }
        }, {signal});
    }

    pointIt2(e) {
        const pdfViewer = this.options.getPdfViewer();
        let target = e.target;
        let page = target.closest('.es-pdf-page');
        if (page == null && this.options.isAddSpotEnabled()) {
            return;
        }
        if (page == null) {
            page = document.getElementById("es-id-page_" + pdfViewer.pageNum);
        }
        if (page == null) {
            return;
        }

        let pageNumber = page.getAttribute("page-num") || page.getAttribute("id")?.split("_")[1] || pdfViewer.pageNum;
        const pageRect = page.getBoundingClientRect();
        if (document.getElementById("es-id-comment-page-number") != null) document.getElementById("es-id-comment-page-number").value = pageNumber;
        let xPos = Math.round(e.clientX - pageRect.left);
        let yPos = Math.round(e.clientY - pageRect.top);
        if (this.options.isAddSpotEnabled()) {
            const correctedCoordinates = this.getCorrectedCommentCoordinates(pageNumber, xPos, yPos);
            xPos = correctedCoordinates.x * (pdfViewer.scale || 1);
            yPos = correctedCoordinates.y * (pdfViewer.scale || 1);
        }
        if (document.getElementById("es-id-comment-pos-x") != null) document.getElementById("es-id-comment-pos-x").value = xPos;
        if (document.getElementById("es-id-comment-pos-y") != null) document.getElementById("es-id-comment-pos-y").value = yPos;
        console.debug("debug - mouse pos : " + xPos + ", " + yPos);
    }

    async saveComment() {
        if (this.commentSaving) {
            return;
        }
        this.positionLocked = true;
        const addSpotEnabled = this.options.isAddSpotEnabled();
        const spotStepNumberVal = document.querySelector("[name='spotStepNumber']");
        if (addSpotEnabled && spotStepNumberVal?.value === "") {
            spotStepNumberVal.required = true;
            document.getElementById("es-id-submit-postit")?.click();
            return;
        }
        const postitComment = document.getElementById("es-id-postit-comment");
        if (!addSpotEnabled && postitComment?.value === '') {
            document.getElementById("es-id-submit-postit")?.click();
            return;
        }
        let xPos = parseInt(document.getElementById("es-id-comment-pos-x")?.value);
        let yPos = parseInt(document.getElementById("es-id-comment-pos-y")?.value);
        let spotStepNumber = "";
        if(addSpotEnabled) {
            spotStepNumber = spotStepNumberVal?.value;
            const scale = this.options.getPdfViewer()?.scale || 1;
            const correctedCoordinates = this.getCorrectedCommentCoordinates(document.getElementById("es-id-comment-page-number")?.value, xPos * scale, yPos * scale);
            xPos = correctedCoordinates.x;
            yPos = correctedCoordinates.y;
            if (document.getElementById("es-id-comment-pos-x") != null) document.getElementById("es-id-comment-pos-x").value = xPos;
            if (document.getElementById("es-id-comment-pos-y") != null) document.getElementById("es-id-comment-pos-y").value = yPos;
        }
        if (!addSpotEnabled && document.getElementById('es-id-message-annotation')) {
            document.getElementById('es-id-message-annotation-text').value = postitComment?.value;
            document.getElementById('es-id-message-annotation-page').value = document.getElementById("es-id-comment-page-number")?.value;
            document.getElementById('es-id-message-annotation-x').value = Math.round(xPos);
            document.getElementById('es-id-message-annotation-y').value = Math.round(yPos);
            this.commentSaving = true;
            const saveButton = document.getElementById('es-id-save-comment-button');
            if (saveButton != null) {
                saveButton.disabled = true;
                saveButton.setAttribute('aria-busy', 'true');
            }
            document.getElementById('es-id-message-annotation').requestSubmit();
            return;
        }
        const csrf = this.options.csrf();
        let commentUrlParams =
            "comment=" + encodeURIComponent(postitComment?.value) +
            "&commentPosX=" + Math.round(xPos) +
            "&commentPosY=" + Math.round(yPos) +
            "&commentPageNumber=" + document.getElementById("es-id-comment-page-number")?.value +
            "&spotStepNumber=" + spotStepNumber +
            "&" + csrf.parameterName + "=" + csrf.token;
        const postitDiv = document.getElementById("postit");
        if (postitDiv != null) {
            postitDiv.replaceChildren(cloneTemplate('es-id-spinner-template'));
        }
        let mode = this.options.isOtp() ? "otp" : "user";
        this.commentSaving = true;
        const saveButton = document.getElementById('es-id-save-comment-button');
        if (saveButton != null) {
            saveButton.disabled = true;
            saveButton.setAttribute('aria-busy', 'true');
        }
        try {
            const response = await fetch("/" + mode + "/signrequests/comment/" + this.options.signRequestId() + "?" + commentUrlParams, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                }
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            this.options.reloadPage();
        } catch (error) {
            console.debug('Request failed', error);
        } finally {
            this.commentSaving = false;
            const saveButton = document.getElementById('es-id-save-comment-button');
            if (saveButton != null) {
                saveButton.disabled = false;
                saveButton.removeAttribute('aria-busy');
            }
        }
    }

    focusComment(message) {
        const pdfViewer = this.options.getPdfViewer();
        if (!pdfViewer) return;
        this.options.setDisplayComments(true);
        this.refresh();
        const offsets = this.getPageOffsets(message.pageNumber);
        pdfViewer.animateScrollToPosition(Math.max(0, offsets.top + message.posY * pdfViewer.scale - 80));
        for (const element of document.querySelectorAll('.es-circle')) element.classList.remove('es-circle-background');
        document.getElementById('es-message-point-' + message.id)?.classList.add('es-circle-background');
    }

    getPageOffsets(pageNum) {
        const pdfViewer = this.options.getPdfViewer();
        const normalizedPage = Number.parseInt(pageNum, 10) || 1;
        const page = document.getElementById("es-id-page_" + normalizedPage);
        if (page != null) {
            return {
                top: Math.round(layoutPosition(page).top ?? 0),
                left: Math.round(layoutPosition(page).left ?? 0)
            };
        }
        return {
            top: pdfViewer.getPageTopInPdf(normalizedPage),
            left: pdfViewer.getPageLeftInPdf(normalizedPage)
        };
    }

    getCommentDialogCssPosition(pageNum, renderedX, renderedY) {
        const normalizedPage = Number.parseInt(pageNum, 10) || 1;
        const page = document.getElementById("es-id-page_" + normalizedPage);
        if (page == null) {
            return {
                left: Math.round(renderedX || 0),
                top: Math.round(renderedY || 0)
            };
        }
        return {
            left: Math.round(page.offsetLeft + (renderedX || 0)),
            top: Math.round(page.offsetTop + (renderedY || 0))
        };
    }

    getDialogAxisBounds(pageStart, pageSize, dialogSize, startMargin, endMargin = startMargin) {
        const safeSpace = Math.max(pageSize - startMargin - endMargin, 0);
        if (dialogSize >= safeSpace) {
            const centeredValue = Math.round(pageStart + Math.max((pageSize - dialogSize) / 2, 0));
            return {
                min: centeredValue,
                max: centeredValue
            };
        }
        return {
            min: Math.round(pageStart + startMargin),
            max: Math.round(pageStart + pageSize - dialogSize - endMargin)
        };
    }

    clampDialogCoordinate(value, bounds) {
        return Math.round(Math.min(Math.max(value, bounds.min), bounds.max));
    }

    getCorrectedCommentCoordinates(pageNum, renderedX, renderedY) {
        const pdfViewer = this.options.getPdfViewer();
        const normalizedPage = Number.parseInt(pageNum, 10) || 1;
        const page = document.getElementById("es-id-page_" + normalizedPage);
        if (page == null || pdfViewer?.scale == null || pdfViewer.scale === 0) {
            return {
                x: Math.round((renderedX || 0) / (pdfViewer?.scale || 1)),
                y: Math.round((renderedY || 0) / (pdfViewer?.scale || 1))
            };
        }
        if (!this.options.isAddSpotEnabled()) {
            const scale = pdfViewer.scale;
            const correctedRenderedX = (renderedX || 0) + (CommentManager.COMMENT_COORDINATE_MARGIN_X * scale);
            const correctedRenderedY = (renderedY || 0) + (CommentManager.COMMENT_COORDINATE_MARGIN_Y * scale);
            const pageWidth = layoutSize(page, "width", true) || 0;
            const pageHeight = layoutSize(page, "height", true) || 0;
            return {
                x: Math.round(this.clampDialogCoordinate(correctedRenderedX, {min: 0, max: pageWidth}) / scale),
                y: Math.round(this.clampDialogCoordinate(correctedRenderedY, {min: 0, max: pageHeight}) / scale)
            };
        }
        const pageWidth = layoutSize(page, "width", true) || 0;
        const pageHeight = layoutSize(page, "height", true) || 0;
        const targetWidth = CommentManager.COMMENT_TARGET_WIDTH * pdfViewer.scale;
        const targetHeight = CommentManager.COMMENT_TARGET_HEIGHT * pdfViewer.scale;
        const xBounds = this.getDialogAxisBounds(
            0,
            pageWidth,
            targetWidth,
            CommentManager.COMMENT_COORDINATE_MARGIN_X * pdfViewer.scale,
            CommentManager.COMMENT_COORDINATE_MARGIN_X * pdfViewer.scale
        );
        const yBounds = this.getDialogAxisBounds(
            0,
            pageHeight,
            targetHeight,
            CommentManager.COMMENT_COORDINATE_MARGIN_X * pdfViewer.scale,
            CommentManager.COMMENT_COORDINATE_MARGIN_X * pdfViewer.scale
        );
        const clampedRenderedX = this.clampDialogCoordinate(renderedX || 0, xBounds);
        const clampedRenderedY = this.clampDialogCoordinate(renderedY || 0, yBounds);
        return {
            x: Math.round(clampedRenderedX / pdfViewer.scale),
            y: Math.round(clampedRenderedY / pdfViewer.scale)
        };
    }

    applyCorrectedCommentCoordinates(pageNum, renderedX, renderedY) {
        const correctedCoordinates = this.getCorrectedCommentCoordinates(pageNum, renderedX, renderedY);
        if (document.getElementById("es-id-comment-pos-x") != null) document.getElementById("es-id-comment-pos-x").value = correctedCoordinates.x;
        if (document.getElementById("es-id-comment-pos-y") != null) document.getElementById("es-id-comment-pos-y").value = correctedCoordinates.y;
        return correctedCoordinates;
    }

    setDialogAnchor(pageNum, renderedX, renderedY) {
        const pdfViewer = this.options.getPdfViewer();
        const scale = pdfViewer?.scale || 1;
        this.dialogAnchor = {
            pageNum: Number.parseInt(pageNum, 10) || 1,
            x: Math.round((renderedX || 0) / scale),
            y: Math.round((renderedY || 0) / scale)
        };
    }

    getDialogAnchorRendered(pageNum) {
        const pdfViewer = this.options.getPdfViewer();
        const scale = pdfViewer?.scale || 1;
        const normalizedPage = Number.parseInt(pageNum, 10) || 1;
        if (this.dialogAnchor?.pageNum === normalizedPage) {
            return {
                x: this.dialogAnchor.x * scale,
                y: this.dialogAnchor.y * scale
            };
        }
        return {
            x: (parseInt(document.getElementById("es-id-comment-pos-x")?.value, 10) || 0) * scale,
            y: (parseInt(document.getElementById("es-id-comment-pos-y")?.value, 10) || 0) * scale
        };
    }

    clearDialogAnchor() {
        this.dialogAnchor = null;
    }

    refresh() {
        const pdfViewer = this.options.getPdfViewer();
        const panel = document.getElementById('es-id-message-panel');
        const pdf = document.getElementById('es-id-pdf');
        if (panel && pdf && pdfViewer) {
            const currentIds = new Set();
            panel.querySelectorAll('.es-message[data-page-number]').forEach(message => {
                const id = message.dataset.commentId;
                currentIds.add('es-message-point-' + id);
                let point = document.getElementById('es-message-point-' + id);
                if (!point) {
                    point = document.createElement('button');
                    point.id = 'es-message-point-' + id;
                    point.type = 'button';
                    point.className = 'es-circle btn p-1 border-0';
                    const icon = document.createElement('i');
                    icon.className = 'fi fi-sr-comment fs-3';
                    icon.style.color = '#0b6155';
                    point.append(icon);
                    const highlightComment = () => {
                        document.getElementById('es-message-comment-' + id)?.classList.toggle(
                            'bg-success-subtle', point.matches(':hover, :focus')
                        );
                    };
                    for (const eventName of ['mouseenter', 'mouseleave', 'focus', 'blur']) {
                        point.addEventListener(eventName, highlightComment);
                    }
                    point.addEventListener('click', event => {
                        event.stopPropagation();
                        document.dispatchEvent(new CustomEvent('es-message-open', {detail: {id}}));
                    });
                    bringDocumentOverlayToFront(point);
                    pdf.append(point);
                }
                point.title = message.querySelector('.es-message-text').textContent;
                point.setAttribute('aria-label', point.title);
                const offsets = this.getPageOffsets(message.dataset.pageNumber);
                point.style.left = (Number(message.dataset.posX) * pdfViewer.scale + offsets.left) + 'px';
                point.style.top = (Number(message.dataset.posY) * pdfViewer.scale - 48 + offsets.top) + 'px';
                if (this.options.isEditable() || this.options.isDisplayComments()) {
                    point.style.display = 'block';
                } else {
                    point.style.display = 'none';
                }
            });
            pdf.querySelectorAll('.es-circle').forEach(point => {
                if (!currentIds.has(point.id)) point.remove();
            });
        }

        const postitForm = document.getElementById("es-id-comment-div");
        if (postitForm != null && postitForm.getClientRects().length > 0) {
            const commentPageNumber = document.getElementById("es-id-comment-page-number")?.value;
            const anchor = this.getDialogAnchorRendered(commentPageNumber);
            const cssPos = this.getCommentDialogCssPosition(commentPageNumber, anchor.x, anchor.y);
            setStyles(postitForm, cssPos);
            for (const field of postitForm.querySelectorAll('input, textarea, select, button')) field.disabled = false;
        }
    }

    displayDialogBox() {
        const pdfViewer = this.options.getPdfViewer();
        this.positionLocked = true;
        this.pdfMoveController?.abort();
        const comment = document.getElementById("es-id-comment-div");
        if (comment != null && comment.getClientRects().length > 0) {
            return;
        }
        this.options.setPointItEnabled(false);
        setStyles(document.getElementById('es-id-pdf'), {cursor: 'default'});
        const commentPosX = document.getElementById("es-id-comment-pos-x");
        const commentPosY = document.getElementById("es-id-comment-pos-y");
        let commentPageNumber = document.getElementById("es-id-comment-page-number")?.value;
        const clickedRenderedX = parseInt(commentPosX?.value, 10) || 0;
        const clickedRenderedY = parseInt(commentPosY?.value, 10) || 0;
        this.setDialogAnchor(commentPageNumber, clickedRenderedX, clickedRenderedY);
        let xPos = clickedRenderedX / pdfViewer.scale;
        let yPos = clickedRenderedY / pdfViewer.scale;
        if (commentPosX != null) commentPosX.value = Math.round(xPos);
        if (commentPosY != null) commentPosY.value = Math.round(yPos);
        this.applyCorrectedCommentCoordinates(commentPageNumber, clickedRenderedX, clickedRenderedY);
        const cssPos = this.getCommentDialogCssPosition(commentPageNumber, clickedRenderedX, clickedRenderedY);
        setStyles(comment, cssPos);
        const text = document.getElementById("es-id-postit-comment");
        if (text != null) text.disabled = false;
        const step = document.querySelector("[name='spotStepNumber']");
        if (step != null) step.disabled = false;
        bringDocumentOverlayToFront(comment);
        setStyles(comment, {display: 'block'});
        this.options.lockSigns();
    }

    hideComment(e) {
        e.stopPropagation();
        this.exitCommentAddMode();
    }

    showComments() {
        document.getElementById("postit")?.classList.remove("d-none");
        document.getElementById("commentHelp")?.classList.remove("d-none");
        this.options.setDisplayComments(true);
        this.options.setPointItEnabled(true);
        this.options.selectChangeMode("comment");
        document.dispatchEvent(new CustomEvent('es-messages-toggle', {detail: {open: true}}));
        this.refresh();
        for (const point of document.querySelectorAll(".es-circle")) setStyles(point, {display: 'block', width: '0px'});
        this.options.showAllPostits();
    }

    hideComments() {
        document.getElementById("postit")?.classList.add("d-none");
        document.getElementById("commentHelp")?.classList.add("d-none");
        this.options.setDisplayComments(false);
        this.options.setPointItEnabled(false);
        this.options.selectChangeMode(null);
        document.dispatchEvent(new CustomEvent('es-messages-toggle', {detail: {open: false}}));
        for (const point of document.querySelectorAll(".es-circle")) setStyles(point, {display: 'none', width: ''});
        this.options.hideAllPostits();
    }

    activateAddCommentMode() {
        const postit = document.getElementById("postit");
        postit?.classList.remove("alert-success");
        postit?.classList.add("alert-warning");
        this.options.setAddCommentEnabled(true);
        const png = '/images/icons/rr-comment-32.png';
        const workspace = document.getElementById("es-id-workspace-pdf");
        const sidebarRoots = document.querySelectorAll(".es-signrequest-main-content #es-id-sidebar, .es-signrequest-main-content > .es-sidebar");
        this.preservedSidebarScope = [];
        for (const root of sidebarRoots) {
            for (let element = root; element != null && !element.matches(".es-signrequest-main-content"); element = element.parentElement) {
                if (!this.preservedSidebarScope.includes(element)) this.preservedSidebarScope.push(element);
            }
        }
        const mainContent = workspace?.closest("#es-id-content");
        this.activeWorkspaceScope = [];
        if (mainContent != null && workspace != null) {
            this.activeWorkspaceScope = [...mainContent.children].filter(element => element !== workspace && element.contains(workspace));
        }
        this.preservedWorkspaceVisualScope = [];
        for (let element = workspace; element != null && element.id !== "es-id-content"; element = element.parentElement) {
            this.preservedWorkspaceVisualScope.push(element);
        }
        for (const element of this.activeWorkspaceScope) element.classList.add("es-spot-add-scope");
        document.body.classList.add("es-spot-add-mode");
        for (const element of document.querySelectorAll('.es-signrequest-main-content *')) element.style.pointerEvents = 'none';
        for (const element of document.querySelectorAll('#es-id-tools, #es-id-tools *')) element.style.pointerEvents = 'auto';
        for (const element of this.preservedSidebarScope) {
            setStyles(element, {opacity: 1, filter: 'none', pointerEvents: 'auto'});
            for (const child of element.querySelectorAll('*')) child.style.pointerEvents = 'auto';
        }
        for (const element of this.preservedWorkspaceVisualScope) setStyles(element, {opacity: 1, filter: 'none'});
        Object.assign(this.options.getPdfViewer().pdfDiv.style, {
            pointerEvents: 'auto',
            cursor: `url("${png}"), auto`
        });
        for (const element of document.querySelectorAll("#es-id-add-comment-button, #addCommentButton2")) element.style.pointerEvents = "auto";
        for (const element of document.querySelectorAll("#es-id-comment-div, #es-id-comment-div *")) element.style.pointerEvents = "auto";
        setStyles(document.getElementById("es-id-div-spot-step-number"), {display: "none"});
        const text = document.getElementById("es-id-postit-comment");
        if (text != null) text.required = true;
        for (const element of document.querySelectorAll(".textLayer")) element.classList.add("es-text-disable-selection");
    }

    deactivateAddCommentMode() {
        this.options.setAddCommentEnabled(false);
        document.body.classList.remove("es-spot-add-mode");
        for (const element of this.activeWorkspaceScope) element.classList.remove("es-spot-add-scope");
        this.activeWorkspaceScope = [];
        for (const element of this.preservedWorkspaceVisualScope) setStyles(element, {opacity: '', filter: ''});
        this.preservedWorkspaceVisualScope = [];
        for (const element of this.preservedSidebarScope) {
            setStyles(element, {opacity: '', filter: '', pointerEvents: ''});
            for (const child of element.querySelectorAll('*')) child.style.pointerEvents = '';
        }
        this.preservedSidebarScope = [];
        this.options.getPdfViewer().pdfDiv.style.cursor = 'default';
        for (const element of document.querySelectorAll('.es-signrequest-main-content *')) element.style.pointerEvents = '';
        setStyles(document.getElementById("es-id-div-spot-step-number"), {display: ""});
        for (const element of document.querySelectorAll(".textLayer")) element.classList.remove("es-text-disable-selection");
    }

    enableCommentAdd() {
        this.positionLocked = false;
        if (this.options.isAddCommentEnabled()) {
            this.exitCommentAddMode();
            return;
        }

        this.exitCommentAddMode();
        this.options.setSignSpacesDroppableEnabled(false);
        this.options.setInsertActionsDisabled(true);
        this.activateAddCommentMode();
        this.options.setAddSpotEnabled(false);

        CommentManager.dialogControllers.get(this.options.commentDialogNamespace)?.abort();
        this.dialogController = new AbortController();
        CommentManager.dialogControllers.set(this.options.commentDialogNamespace, this.dialogController);
        this.pdfMoveController = new AbortController();
        const signal = this.dialogController.signal;
        let last = 0;
        const pdf = document.getElementById('es-id-pdf');
        pdf?.addEventListener('click', event => this.handlePdfClick(event), {signal});
        pdf?.addEventListener('mousemove', event => {
            const now = performance.now();
            if (now - last < 50) return;
            last = now;
            this.handlePdfMove(event);
        }, {signal: this.pdfMoveController.signal});
        signal.addEventListener('abort', () => this.pdfMoveController.abort(), {once: true});
        document.addEventListener('keydown', event => {
            if (event.key === 'Escape') {
                event.preventDefault();
                this.exitCommentAddMode();
            }
        }, {signal});
        this.options.setCommentAddButtonsState(true);
        document.getElementById('es-id-save-comment-button')?.addEventListener('click', () => this.saveComment(), {signal});
        document.getElementById('es-id-hide-comment-button')?.addEventListener('click', event => this.hideComment(event), {signal});
    }

    exitCommentAddMode() {
        this.positionLocked = false;
        this.clearDialogAnchor();
        this.dialogController?.abort();
        this.pdfMoveController?.abort();
        setStyles(document.getElementById("es-id-comment-div"), {display: 'none'});
        this.options.setToolsDisabled(false);
        this.options.setInsertActionsDisabled(false);
        this.options.setSignSpacesDroppableEnabled(true);
        this.deactivateAddCommentMode();
        this.options.setAddSpotEnabled(false);
        this.options.setCommentAddButtonsState(false);
    }

    handlePdfClick(e) {
        if (this.positionLocked) {
            return;
        }
        this.options.lockSigns();
        if (this.options.isAddSpotEnabled() || this.options.isAddCommentEnabled()) {
            this.pointIt2(e);
            this.displayDialogBox();
        }
    }

    handlePdfMove(e) {
        if (this.positionLocked) {
            return;
        }
        if (this.options.isAddSpotEnabled() || this.options.isAddCommentEnabled()) {
            this.pointIt2(e);
        }
    }

    destroy() {
        this.bindingController?.abort();
        this.dialogController?.abort();
        this.pdfMoveController?.abort();
    }

}
