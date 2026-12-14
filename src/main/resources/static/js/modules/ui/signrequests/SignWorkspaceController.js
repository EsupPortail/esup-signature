import {setVisible} from "../../utils/DomGeometry.js?version=@resource.version@";
import {SignKeyboardNavigation} from "./SignKeyboardNavigation.js?version=@resource.version@";
import {PdfViewer} from "../../utils/PdfViewer.js?version=@resource.version@";
import {SignPlacementController} from "./SignPlacementController.js?version=@resource.version@";
import {WheelDetector} from "../../utils/WheelDetector.js?version=@resource.version@";
import {SignToolbar} from "./SignToolbar.js?version=@resource.version@";
import {CommentManager} from "./CommentManager.js?version=@resource.version@";
import {SpotManager} from "./SpotManager.js?version=@resource.version@";
import {SignSpaceManager} from "./SignSpaceManager.js?version=@resource.version@";
import {PostitManager} from "./PostitManager.js?version=@resource.version@";
import {WorkspaceState} from "./WorkspaceState.js?version=@resource.version@";
import {SignatureImageResolver, SPECIAL_SIGN_IMAGE_NUMBERS} from "./SignatureImageResolver.js?version=@resource.version@";

export class SignWorkspaceController {

    static eventControllers = new Map();

    constructor(workspaceStateInput, csrf, signatureUiConfig = null) {
        const workspaceState = workspaceStateInput instanceof WorkspaceState
            ? workspaceStateInput
            : WorkspaceState.from(workspaceStateInput, null);
        const {showDataFlow, signUiDto} = workspaceState.toWorkspaceContext();
        const domSignRequestId = document.body?.dataset?.esupSignrequestId ?? null;
        const id = signUiDto.signRequestId ?? (domSignRequestId && domSignRequestId !== "0" ? domSignRequestId : null);
        const hasResolvedSignRequestId = id != null && id !== "";
        const hasPdfWorkspace = document.getElementById("es-id-workspace-pdf") != null && document.getElementById("es-id-pdf") != null;
        const isPdf = (Boolean(signUiDto.pdf) || hasPdfWorkspace) && hasResolvedSignRequestId;
        if (domSignRequestId != null && domSignRequestId !== "0" && signUiDto.signRequestId == null) {
            console.warn("Le DTO front ne fournit pas signRequestId. L'id de la page est utilisé pour initialiser le workspace.", domSignRequestId);
        }
        if (hasPdfWorkspace && !signUiDto.pdf && hasResolvedSignRequestId) {
            console.warn("Le DTO front indique pdf=false alors que le DOM contient un workspace PDF. Le viewer PDF est forcé côté client.");
        }
        if ((Boolean(signUiDto.pdf) || hasPdfWorkspace) && !hasResolvedSignRequestId) {
            console.error("Impossible d'initialiser le viewer PDF : aucun signRequestId disponible dans le DTO ni dans le DOM.");
        }
        const hasSignableActions = document.getElementById("es-id-signature-panel-submit") != null;
        const signable = Boolean(signUiDto.signable) || hasSignableActions;
        if (hasSignableActions && !signUiDto.signable) {
            console.warn("Le DTO front indique signable=false alors que le DOM contient les actions de signature. Le mode signable est forcé côté client.");
        }
        const dataId = signUiDto.dataId;
        const formId = signUiDto.formId;
        const currentSignRequestParamses = signUiDto.currentSignRequestParamses;
        const signImageNumber = signUiDto.signImageNumber;
        const currentSignType = signUiDto.currentSignType;
        const editable = signUiDto.editable;
        const comments = signUiDto.comments;
        const spots = signUiDto.spots;
        const currentStepNumber = signUiDto.currentStepNumber;
        const currentStepMultiSign = signUiDto.currentStepMultiSign;
        const currentStepSingleSignWithAnnotation = signUiDto.currentStepSingleSignWithAnnotation;
        const workflowAvailable = signUiDto.workflowAvailable;
        const signImages = signUiDto.signImages;
        const userName = signUiDto.userName;
        const authUserName = signUiDto.authUserName;
        const fields = signUiDto.fields;
        const stepRepeatable = signUiDto.stepRepeatable;
        const status = signUiDto.status;
        const action = signUiDto.action;
        const notSigned = signUiDto.notSigned;
        const isOtp = signUiDto.otp;
        const restore = signUiDto.restore;
        const phone = signUiDto.phone;
        const isManager = signUiDto.manager;
        console.info("Starting workspace UI");
        this.ready = false;
        this.formInitialized = false;
        this.isPdf = isPdf;
        this.pdfRenderComplete = !isPdf;
        this.pdfRenderScope = [];
        this.isOtp = isOtp;
        this.phone = phone;
        this.changeModeSelector = null;
        this.action = action;
        this.dataId = dataId;
        this.formId = formId;
        this.userName = userName;
        this.workflow = workflowAvailable;
        this.signImageNumber = signImageNumber;
        this.restore = restore;
        this.comments = comments;
        this.spots = spots;
        this.notSigned = notSigned;
        this.signable = signable;
        this.editable = editable;
        this.isManager = isManager;
        this.spotAddAllowed = currentSignType === 'form' ? isManager : signUiDto.spotAddAllowed === true;
        this.signRequestId = id;
        this.currentSignType = currentSignType;
        this.currentStepNumber = currentStepNumber;
        this.stepRepeatable = stepRepeatable;
        this.status = status;
        this.csrf = csrf;
        this.signatureUiConfig = signatureUiConfig;
        this.currentStepMultiSign = currentStepMultiSign;
        this.forcePageNum = null;
        this.first = true;
        this.actionInitialyzed = false;
        this.scrollTop = 0;
        this.refreshWorkspaceTimer = null;
        this.nextCommand = "none";
        this.dataSavePromise = Promise.resolve();
        this.dataDraftSavePromise = Promise.resolve();
        this.toolsLoadingStateReleased = false;
        this.draftRestorationStarted = false;
        this.draftRestorationComplete = !isPdf || !signable;
        this.draftRestorationPromise = null;
        this.state = workspaceState;
        this.showDataFlow = showDataFlow;
        this.eventNamespace = ".workspacePdf";
        SignWorkspaceController.eventControllers.get(this.eventNamespace)?.abort();
        this.eventController = new AbortController();
        this.eventController.signal.addEventListener('abort', () => {
            this.listenersController?.abort();
            this.contentController?.abort();
            clearTimeout(this.resizeTimer);
            clearTimeout(this.refreshWorkspaceTimer);
        }, {once: true});
        SignWorkspaceController.eventControllers.set(this.eventNamespace, this.eventController);
        this.commentDialogNamespace = ".workspacePdfCommentAdd";
        this.spotAddNamespace = ".workspacePdfSpotAdd";
        this.postitManager = new PostitManager(this.state, {
            getComments: () => this.comments
        });
        this.displayComments = this.shouldDisplayCommentsOnLoad(comments);
        if(fields != null) {
            for (let i = 0; i < fields.length; i++) {
                let field = fields[i];
                if (field.workflowSteps != null && field.workflowSteps.includes(currentStepNumber) && field.required) {
                    this.forcePageNum = field.page;
                    break;
                }
            }
        }
        if (this.isPdf) {
            if(currentSignType === "form") {
                this.pdfViewer = new PdfViewer('/' + userName + '/forms/get-file/' + id, signable, editable, currentStepNumber, this.forcePageNum, fields, true, {autoStart: false});
            } else {
                this.pdfViewer = new PdfViewer('/ws-secure/global/get-last-file-pdf/' + id, signable, editable, currentStepNumber, this.forcePageNum, fields, !editable, {autoStart: false});
            }
        }
        this.signPlacementController = new SignPlacementController(
            currentSignType,
            currentSignRequestParamses,
            currentStepMultiSign,
            currentStepSingleSignWithAnnotation,
            signImageNumber,
            signImages,
            userName, authUserName, signable, this.forcePageNum, this.isOtp, this.phone, this.csrf, this.signatureUiConfig, this.isPdf, this.signRequestId, editable);
        this.signPlacementController.addEventListener("spotSaved", spotData => this.onSpotSaved(spotData));
        this.signPlacementController.addEventListener("spotDeleted", spotId => this.onSpotDeleted(spotId));
        this.signPlacementController.addEventListener("signPlacementChanged", () => this.updateAnnotationActionButtonsAvailability());
        this.placementPastePromise = Promise.resolve();
        this.signPlacementController.addEventListener("pastePlacement", params => this.queuePasteSignPlacement(params));
        this.currentSignRequestParamses = currentSignRequestParamses;
        this.wheelDetector = new WheelDetector();
        this.addSpotEnabled = false;
        this.addCommentEnabled = false;
        this.nextCommand = "none";
        this.toolbar = new SignToolbar({
            eventNamespace: ".workspacePdfToolbar",
            onAddComment: () => this.enableCommentAdd(),
            onAddSpot: () => this.enableSpotAdd(),
            onRequestSignatureStep: () => this.signPlacementController.requestSignatureStep(),
            onAddSign: event => this.addSign(undefined, event),
            onAddParaph: () => this.addParaph(),
            onAddCheck: () => this.signPlacementController.addCheckImage(this.pdfViewer.pageNum),
            onAddTimes: () => this.signPlacementController.addTimesImage(this.pdfViewer.pageNum),
            onAddCircle: () => this.signPlacementController.addCircleImage(this.pdfViewer.pageNum),
            onAddMinus: () => this.signPlacementController.addMinusImage(this.pdfViewer.pageNum),
            onAddText: () => this.signPlacementController.addText(this.pdfViewer.pageNum)
        });
        this.commentManager = new CommentManager(this.state, {
            eventNamespace: this.eventNamespace,
            commentDialogNamespace: this.commentDialogNamespace,
            getPdfViewer: () => this.pdfViewer,
            getComments: () => this.comments,
            isEditable: () => this.editable,
            isDisplayComments: () => this.displayComments,
            setDisplayComments: value => { this.displayComments = value; },
            isAddSpotEnabled: () => this.addSpotEnabled,
            setAddSpotEnabled: value => { this.addSpotEnabled = value; },
            isAddCommentEnabled: () => this.addCommentEnabled,
            setAddCommentEnabled: value => { this.addCommentEnabled = value; },
            setToolsDisabled: disabled => this.setToolsBarDisabled(disabled),
            setInsertActionsDisabled: disabled => this.toolbar.setInsertActionsDisabled(disabled),
            setSignSpacesDroppableEnabled: enabled => this.setSignSpacesDroppableEnabled(enabled),
            setCommentAddButtonsState: enabled => this.setCommentAddButtonsState(enabled),
            lockSigns: () => this.signPlacementController.lockSigns(),
            setPointItEnabled: enabled => { this.signPlacementController.pointItEnable = enabled; },
            selectChangeMode: value => {
                if (this.changeModeSelector != null) {
                    this.changeModeSelector.setSelected(value);
                }
            },
            showAllPostits: () => this.showAllPostits(),
            hideAllPostits: () => this.hideAllPostits(),
            reloadPage: () => document.location.reload(),
            restoreAddSpotButton: () => this.updateAnnotationActionButtonsAvailability(),
            signRequestId: () => this.signRequestId,
            isOtp: () => this.isOtp,
            csrf: () => this.csrf,
            status: () => this.status
        });
        this.spotManager = new SpotManager(this.state, {
            spotAddNamespace: this.spotAddNamespace,
            canAddSpot: () => this.spotAddAllowed,
            getSpots: () => this.spots,
            setSpots: spots => { this.spots = spots; },
            getCurrentSignRequestParamses: () => this.currentSignRequestParamses,
            setCurrentSignRequestParamses: params => {
                this.currentSignRequestParamses = params;
                this.signPlacementController.currentSignRequestParamses = params;
            },
            getCurrentStepNumber: () => this.currentStepNumber,
            isSignable: () => this.signable,
            getCurrentSignType: () => this.currentSignType,
            getUserName: () => this.userName,
            getFormId: () => this.formId,
            getSignRequestId: () => this.signRequestId,
            getCsrf: () => this.csrf,
            getPdfViewer: () => this.pdfViewer,
            setToolsDisabled: disabled => this.setToolsBarDisabled(disabled),
            setInsertActionsDisabled: disabled => this.toolbar.setInsertActionsDisabled(disabled),
            setSignSpacesDroppableEnabled: enabled => this.setSignSpacesDroppableEnabled(enabled),
            setSpotActionButtonsDisabled: disabled => this.setSpotActionButtonsDisabled(disabled),
            exitCommentAddMode: () => this.exitCommentAddMode(),
            startSpotPlacement: () => this.signPlacementController.addSign(this.pdfViewer.pageNum, false, 999999, null, 'spot'),
            refreshSignFields: () => this.initSignFields(),
            refreshSpotActionAvailability: () => this.updateAnnotationActionButtonsAvailability(),
            removeSignSpaceBySpotId: spotId => document.getElementById("es-id-sign-space_spot_" + spotId)?.remove()
        });
        this.signSpaceManager = new SignSpaceManager(this.state, {
            getPdfViewer: () => this.pdfViewer,
            getSignPlacementController: () => this.signPlacementController,
            getCurrentSignRequestParamses: () => this.currentSignRequestParamses,
            getSpots: () => this.spots,
            getCurrentStepNumber: () => this.currentStepNumber,
            getStatus: () => this.status,
            isSignable: () => this.signable,
            isManager: () => this.isManager,
            isCreator: () => this.isCurrentUserCreator(),
            getBrowserZoom: () => this.getBrowserZoom(),
            requestAddSign: signIndex => this.addSign(signIndex),
            findSpotIdForSignParams: signParams => this.findSpotIdForSignParams(signParams),
            filterSpotsNotCurrentStep: spotsToFilter => this.filterSpotsNotCurrentStep(spotsToFilter),
            bindSignSpaceDelete: (signSpaceDiv, signal) => this.bindSignSpaceDelete(signSpaceDiv, signal)
        });
        this.initChangeModeSelector();
        this.initDataFields(fields);
        this.wsTabs = document.querySelectorAll(".es-signrequest-workspace-header");
        this.keyboardNavigation = new SignKeyboardNavigation(this);
        this.lastWidth = window.innerWidth;
        this.lastHeight = window.innerHeight;
        if(this.wsTabs.length) {
            this.autocollapse();
            let self = this;
            const THRESHOLD = 100;
            const DEBOUNCE_DELAY = 100;
            window.addEventListener('resize', () => {
                    clearTimeout(this.resizeTimer);
                    this.resizeTimer = setTimeout(() => {
                        const w = window.innerWidth;
                        const h = window.innerHeight;
                        const deltaW = Math.abs(w - self.lastWidth);
                        const deltaH = Math.abs(h - self.lastHeight);
                        if (w === self.lastWidth || (deltaW < THRESHOLD && deltaH < THRESHOLD)) return;
                        self.autocollapse();
                        self.lastWidth = w;
                        self.lastHeight = h;
                    }, DEBOUNCE_DELAY);
                }, {signal: this.eventController.signal});
        }
        let root = document.querySelector(':root');
        root.setAttribute("style", "scroll-behavior: auto;");
        this.initListeners();
        this.postitManager.applyVisibility(this.displayComments);
        if (this.isPdf) {
            this.signPlacementController.updateScales(this.pdfViewer.scale);
            this.pdfViewer.loadDocumentWhenReady();
        } else {
            this.initWorkspace();
        }
    }

    initListeners() {
        const eventNamespace = this.eventNamespace;
        this.listenersController?.abort();
        this.listenersController = new AbortController();
        if (this.isPdf) {
            [
                ['#es-id-prev', 'click', () => {
                    this.pdfViewer.prevPage();
                    this.updateAnnotationActionButtonsAvailability();
                }],
                ['#es-id-next', 'click', () => {
                    this.pdfViewer.nextPage();
                    this.updateAnnotationActionButtonsAvailability();
                }],
                ['#es-id-end-button', 'click', () => {
                    this.pdfViewer.nextPage();
                    this.updateAnnotationActionButtonsAvailability();
                }],
                [`[name='spotStepNumber']`, 'change', () => this.changeSpotStep()]
            ].forEach(([selector, event, handler]) => document.querySelectorAll(selector).forEach(element => {
                element.addEventListener(event, handler, {signal: this.listenersController.signal});
            }));
            [
                ['renderStarted', () => this.beginPdfRender()],
                ['renderFinished', async () => {
                    this.initSignWorkspace();
                    this.setPdfRenderComplete(true);
                    await this.restoreDraftSignRequestParams();
                    this.releaseToolsLoadingState();
                }],
                ['renderComplete', () => this.completePdfRender()],
                ['renderFailed', error => this.handlePdfRenderFailure(error)],
                ['scaleChange', () => this.refreshWorkspace()],
                ['change', () => this.saveData()]
            ].forEach(([event, handler]) => this.pdfViewer.addEventListener(event, handler));
            this.setPdfRenderComplete(Boolean(this.pdfViewer.renderComplete));
            if (this.currentSignType !== "form") {
                this.pdfViewer.addEventListener('reachEnd', () => this.markAsViewed());
            }
            this.commentManager.bind(eventNamespace);
        }
        this.toolbar.bind();
        this.refreshToolbarAccessibility();
        this.updateAnnotationActionButtonsAvailability();
        this.postitManager.bind();
    }

    toggleDNone(selectors, hidden) {
        document.querySelectorAll(selectors.join(', ')).forEach(element => element.classList.toggle('d-none', hidden));
    }

    ensureWorkspaceReady(onReady = null) {
        if (this.ready) {
            return;
        }
        this.ready = true;
        this.enableSignMode();
        onReady?.();
    }

    bindWheelEvents() {
        [
            ["down", e => {
                this.pdfViewer.checkCurrentPage(e);
                this.updateAnnotationActionButtonsAvailability();
            }],
            ["up", e => {
                this.pdfViewer.checkCurrentPage(e);
                this.updateAnnotationActionButtonsAvailability();
            }],
            ["zoomin", e => this.pdfViewer.zoomOut(e)],
            ["zoomout", e => this.pdfViewer.zoomIn(e)],
            ["zoominit", e => this.pdfViewer.zoomInit(e)]
        ].forEach(([event, handler]) => this.wheelDetector.addEventListener(event, handler));
    }

    hasCertifiedVisualSignature() {
        return !this.notSigned && this.signPlacementController.signsList.length > 0;
    }

    hasValidSelectedCertType(certTypeInputs = document.querySelectorAll("input[name='certType']")) {
        if (!certTypeInputs.length) return true;
        if (typeof this.signPlacementController?.hasValidSelectedCertType === "function") {
            return this.signPlacementController.hasValidSelectedCertType();
        }
        return Array.from(certTypeInputs).some(input => input.checked && !input.matches(':disabled'));
    }

    resolveTargetSign(forceSignNumber) {
        let signNum = forceSignNumber;
        if (signNum == null) {
            signNum = this.currentSignRequestParamses.findIndex(signRequestParams => !signRequestParams.ready);
            if (signNum >= 0) {
                this.signPlacementController.currentSignRequestParamsNum = signNum;
            } else {
                signNum = null;
            }
        }
        return {
            signNum,
            targetPageNumber: this.currentSignRequestParamses?.[signNum]?.signPageNumber ?? this.pdfViewer.pageNum
        };
    }

    activateSignPlacement(signRequestParams, signNum) {
        if (signRequestParams == null) {
            this.signPlacementController?.clearRequestedSignatureStep?.();
            return;
        }
        if (Number.isFinite(signNum)) {
            this.signSpaceManager.placeSignOnSlot(signNum, signRequestParams);
            this.updateAnnotationActionButtonsAvailability();
            return;
        }
        if (typeof this.signSpaceManager?.placeSignOnOverlappingSignSpace === "function"
            && this.signSpaceManager.placeSignOnOverlappingSignSpace(signRequestParams)) {
            this.updateAnnotationActionButtonsAvailability();
            return;
        }
        if (typeof signRequestParams.activatePlacement === "function") {
            const activatePlacement = () => signRequestParams.activatePlacement();
            activatePlacement();
            window.requestAnimationFrame?.(() => {
                if (!signRequestParams.locked) activatePlacement();
            });
        }
        this.updateAnnotationActionButtonsAvailability();
    }

    shouldDisplayCommentsOnLoad(comments = this.comments) {
        if (this.postitManager != null && typeof this.postitManager.shouldDisplayOnLoad === 'function') {
            return this.postitManager.shouldDisplayOnLoad(comments);
        }
        if (Array.isArray(comments) && comments.length > 0) {
            return true;
        }
        return document.querySelector('.es-postit-global') != null;
    }

    async markAsViewed() {
        document.getElementById("es-id-end-button")?.classList.remove("es-form-dirty-indicator");
        try {
            const response = await fetch("/ws-secure/global/viewed/" + this.signRequestId + "?" + this.csrf.parameterName + "=" + this.csrf.token, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                }
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            document.querySelectorAll(".not-viewed").forEach(element => element.remove());
        } catch (error) {
            console.debug('Request failed', error);
        }
    }

    initSignFields() {
        return this.signSpaceManager.initSignFields();
    }

    filterSpotsNotCurrentStep(spots) {
        return this.spotManager.filterSpotsNotCurrentStep(spots);
    }

    isCurrentUserCreator() {
        const creator = this.state?.frontDto?.creator ?? this.showDataFlow?.front?.creator ?? null;
        const candidates = [
            this.state?.frontDto?.user ?? null,
            this.state?.frontDto?.authUser ?? null,
            this.showDataFlow?.front?.user ?? null,
            this.showDataFlow?.front?.authUser ?? null,
            (typeof window !== "undefined" && window.user != null) ? window.user : null
        ].filter(candidate => candidate != null);

        const creatorId = Number.parseInt(creator?.id, 10);
        const creatorEppn = creator?.eppn ?? null;
        for (let i = 0; i < candidates.length; i++) {
            const candidate = candidates[i];
            const candidateId = Number.parseInt(candidate?.id, 10);
            if (Number.isFinite(creatorId) && Number.isFinite(candidateId) && creatorId === candidateId) {
                return true;
            }
            if (creatorEppn != null && candidate?.eppn != null && creatorEppn === candidate.eppn) {
                return true;
            }
        }
        return false;
    }

    findSpotIdForSignParams(signParams) {
        return this.spotManager.findSpotIdForSignParams(signParams);
    }

    onSpotSaved(spotData) {
        return this.spotManager.onSpotSaved(spotData);
    }

    onSpotDeleted(spotId) {
        return this.spotManager.onSpotDeleted(spotId);
    }

    bindSignSpaceDelete(signSpaceDiv, signal) {
        return this.spotManager.bindSignSpaceDelete(signSpaceDiv, signal);
    }

    refreshSignFields() {
        return this.signSpaceManager.refreshSignFields();
    }

    resolvePreferredSignImageNumber() {
        const storedSignNumber = Number.parseInt(localStorage.getItem('signNumber'), 10);
        const candidates = [
            this.state?.frontDto?.user?.defaultSignImageNumber,
            this.showDataFlow?.front?.user?.defaultSignImageNumber,
            this.signImageNumber
        ];
        try {
            const rawUiMe = sessionStorage.getItem('uiMe');
            const uiMe = rawUiMe ? JSON.parse(rawUiMe) : null;
            candidates.unshift(uiMe?.user?.defaultSignImageNumber ?? null);
        } catch (error) {
            console.debug('Unable to read default sign image from session UI payload', error);
        }
        for (let i = 0; i < candidates.length; i++) {
            const parsedSignImageNumber = Number.parseInt(candidates[i], 10);
            const resolvedSignImageNumber = this.resolveSelectableSignImageNumber(parsedSignImageNumber);
            if (resolvedSignImageNumber != null) {
                return resolvedSignImageNumber;
            }
        }
        const resolvedStoredSignNumber = this.resolveSelectableSignImageNumber(storedSignNumber);
        if (this.restore && resolvedStoredSignNumber != null) {
            return resolvedStoredSignNumber;
        }
        return this.getFirstSelectableSignImageNumber();
    }

    getSelectableSignImageNumbers() {
        return SignatureImageResolver.getSelectableSignImageNumbers(
            this.signPlacementController?.signImages,
            {
                generatedSignImageNumber: this.signPlacementController?.generatedSignImageNumber,
                parapheSignImageNumber: this.signPlacementController?.parapheSignImageNumber
            }
        );
    }

    isSelectableSignImageNumber(signImageNumber) {
        return this.getSelectableSignImageNumbers().includes(signImageNumber);
    }

    resolveSelectableSignImageNumber(signImageNumber) {
        const normalizedSignImageNumber = Number.parseInt(signImageNumber, 10);
        if (!Number.isFinite(normalizedSignImageNumber)) {
            return null;
        }
        const specialSignImageNumbers = {
            generatedSignImageNumber: this.signPlacementController?.generatedSignImageNumber,
            parapheSignImageNumber: this.signPlacementController?.parapheSignImageNumber
        };
        const {
            requestedSignImageNumber,
            resolvedImageNumber
        } = SignatureImageResolver.resolveImageRequest(
            normalizedSignImageNumber,
            this.signPlacementController?.signImages,
            specialSignImageNumbers
        );
        return this.isSelectableSignImageNumber(requestedSignImageNumber)
            && this.signPlacementController?.signImages?.[resolvedImageNumber] != null
            ? requestedSignImageNumber
            : null;
    }

    getFirstSelectableSignImageNumber() {
        return this.getSelectableSignImageNumbers()[0] ?? null;
    }

    async loadGeneratedSignImageFallback() {
        try {
            const response = await fetch('/ws-secure/ui/signatures/default-image', {
                method: 'GET',
                credentials: 'same-origin',
                cache: 'no-store'
            });
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}`);
            }
            const blob = await response.blob();
            if (!blob.type.startsWith('image/')) {
                throw new Error(`Type de contenu inattendu : ${blob.type || 'inconnu'}`);
            }
            const dataUrl = await new Promise((resolve, reject) => {
                const reader = new FileReader();
                reader.onload = () => resolve(reader.result);
                reader.onerror = () => reject(reader.error ?? new Error("Lecture de l'image impossible"));
                reader.readAsDataURL(blob);
            });
            const base64 = typeof dataUrl === 'string' ? dataUrl.split(',', 2)[1] : null;
            if (!base64) {
                throw new Error("L'image générée est vide");
            }

            // With a single image the resolver deterministically identifies index 0
            // as the generated signature, independently of stale uiMe metadata.
            this.signPlacementController.applyUserSignatureState({
                signImages: [base64],
                signImageIds: []
            });
            return SPECIAL_SIGN_IMAGE_NUMBERS.GENERATED;
        } catch (error) {
            console.error("Impossible de recharger l'image de signature générée", error);
            return null;
        }
    }

    async resolveSignImageNumberForInsertion() {
        const resolvedSignImageNumber = this.resolvePreferredSignImageNumber();
        if (Number.isFinite(resolvedSignImageNumber)) {
            return resolvedSignImageNumber;
        }
        return this.loadGeneratedSignImageFallback();
    }

    async addSign(forceSignNumber, event) {
        const keyboardContext = this.keyboardNavigation?.insertionContext(event);
        if (this.hasCertifiedVisualSignature()) {
            this.signPlacementController?.clearRequestedSignatureStep?.();
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.certifiedDocument')});
            return;
        }
        this.pdfViewer.annotationLinkRemove();
        const {signNum, targetPageNumber} = this.resolveTargetSign(forceSignNumber);
        const persistedSignImageNumber = await this.signPlacementController?.persistMobileSignaturePreviews?.();
        const resolvedSignImageNumber = Number.isFinite(persistedSignImageNumber)
            ? persistedSignImageNumber
            : await this.resolveSignImageNumberForInsertion();
        if (!Number.isFinite(resolvedSignImageNumber)) {
            esupDialog.alert({dialogType: 'error', message: globalThis.esupMessage('dialog.message.signatureImageFailed')});
            this.signPlacementController?.clearRequestedSignatureStep?.();
            return;
        }
        this.signImageNumber = resolvedSignImageNumber;
        const signRequestParams = await this.signPlacementController.addSign(
            targetPageNumber,
            this.restore,
            resolvedSignImageNumber,
            signNum,
            'signature'
        );
        this.activateSignPlacement(signRequestParams, signNum);
        if (keyboardContext != null) {
            this.keyboardNavigation.completeInsertion(signRequestParams, keyboardContext);
        }
    }

    async addParaph() {
        if (this.hasCertifiedVisualSignature()) {
            esupDialog.alert({dialogType: 'warning', message: globalThis.esupMessage('dialog.message.certifiedDocument')});
            return;
        }
        const srp = await this.signPlacementController.addSign(this.pdfViewer.pageNum, false, 999997, null, 'paraph');
        if (srp != null && typeof srp.initParaph === 'function') {
            srp.initParaph();
        }
    }

    initWorkspace() {
        console.info("init workspace");
        this.ensureWorkspaceReady();
        this.releaseToolsLoadingState();
    }

    initSignWorkspace() {
        console.info("init sign workspace");
        this.ensureWorkspaceReady(() => this.bindWheelEvents());
        this.refreshAfterPageChange();
        this.initForm();
        this.contentController?.abort();
        this.contentController = new AbortController();
        document.getElementById('es-id-content')?.addEventListener('mousedown',
            () => this.signPlacementController.lockSigns(), {signal: this.contentController.signal});
        this.signPlacementController.updateScales(this.pdfViewer.scale);
    }

    async restoreDraftSignRequestParams() {
        if (this.draftRestorationComplete) {
            return;
        }
        if (this.draftRestorationStarted) {
            return this.draftRestorationPromise;
        }
        this.draftRestorationStarted = true;
        this.signPlacementController.setDraftRestoreInProgress(true);
        this.draftRestorationPromise = this.fetchDraftSignRequestParams()
            .then(async draftSignRequestParams => {
                for (const draftSignRequestParam of draftSignRequestParams) {
                    const signRequestParams = await this.restoreDraftSignRequestParam(draftSignRequestParam);
                    if (signRequestParams == null) {
                        continue;
                    }
                    const placedOnSignSpace = this.signSpaceManager.placeSignOnOverlappingSignSpace(signRequestParams, {
                        scrollToSlot: false
                    });
                    if (!placedOnSignSpace) {
                        signRequestParams.simulateDrop();
                    }
                    signRequestParams.lock();
                }
                this.signPlacementController.refreshSteps();
                this.updateAnnotationActionButtonsAvailability();
            })
            .catch(error => console.error("Unable to restore signature draft", error))
            .finally(() => {
                this.signPlacementController.setDraftRestoreInProgress(false);
                this.draftRestorationComplete = true;
            });
        return this.draftRestorationPromise;
    }

    async fetchDraftSignRequestParams() {
        const profilePath = document.body.dataset.esupSignrequestProfilePath || "user";
        const response = await fetch(`/${profilePath}/signrequests/${this.signRequestId}/draft`, {
            method: "GET",
            credentials: "same-origin",
            cache: "no-store",
            headers: {
                "Accept": "application/json"
            }
        });
        if (!response.ok) {
            throw new Error(`Unable to load signature draft: HTTP ${response.status}`);
        }
        const draftSignRequestParams = await response.json();
        return Array.isArray(draftSignRequestParams) ? draftSignRequestParams : [];
    }

    queuePasteSignPlacement(params) {
        const pastedParams = {...params, signPageNumber: this.pdfViewer.pageNum};
        this.placementPastePromise = this.placementPastePromise
            .then(() => this.pasteSignPlacement(pastedParams))
            .catch(error => console.error("Unable to paste signature placement", error));
    }

    async pasteSignPlacement(params) {
        if (!this.isPdf || !this.pdfRenderComplete || this.addSpotEnabled || this.addCommentEnabled) {
            return;
        }
        const placement = await this.restoreDraftSignRequestParam(params);
        if (placement == null) {
            return;
        }
        placement.placeNearCopySource(params.xPos, params.yPos);
        placement.simulateDrop();
        placement.activatePlacement();
        placement.cross.focus({preventScroll: true});
        this.signPlacementController.scheduleDraftSave();
        this.updateAnnotationActionButtonsAvailability();
    }

    async restoreDraftSignRequestParam(draftSignRequestParam) {
        const page = Number.parseInt(draftSignRequestParam?.signPageNumber, 10) || 1;
        const signImageNumber = draftSignRequestParam?.signImageNumber == null
            ? null
            : Number.parseInt(draftSignRequestParam.signImageNumber, 10);
        let signRequestParams;
        if (draftSignRequestParam?.textPart != null) {
            signRequestParams = await this.signPlacementController.addText(page, draftSignRequestParam);
        } else {
            const isParaph = signImageNumber === SPECIAL_SIGN_IMAGE_NUMBERS.PARAPHE;
            signRequestParams = await this.signPlacementController.addSign(
                page,
                true,
                signImageNumber,
                null,
                isParaph ? 'paraph' : signImageNumber != null && signImageNumber >= 0 ? 'signature' : 'annotation',
                draftSignRequestParam
            );
            if (isParaph) {
                signRequestParams?.initParaph(true);
            }
        }
        signRequestParams?.restorePlacementAppearance?.(draftSignRequestParam);
        return signRequestParams;
    }

    releaseToolsLoadingState() {
        if (this.isPdf && (this.pdfViewer?.renderFailed || !this.pdfViewer?.renderComplete)) {
            return;
        }
        if (this.toolsLoadingStateReleased) {
            return;
        }
        if (!this.draftRestorationComplete) {
            return;
        }
        this.toolsLoadingStateReleased = true;
        this.setToolsBarDisabled(false);
        this.updateAnnotationActionButtonsAvailability();
        this.refreshToolbarAccessibility();
        this.setPdfRenderMode(false);
        document.dispatchEvent(new CustomEvent('es-signrequest-workspace-ready'));
        window.requestAnimationFrame(() => {
            const addButton = document.getElementById('es-id-add-sign-button');
            if (addButton != null && !addButton.disabled && document.activeElement === document.body) {
                if (this.keyboardNavigation != null) this.keyboardNavigation.initialSkipPending = true;
                addButton.focus({preventScroll: true});
            }
        });
    }

    refreshToolbarAccessibility() {
        if (this.toolbar != null && typeof this.toolbar.refreshAccessibility === 'function') {
            this.toolbar.refreshAccessibility();
        }
    }

    setPdfRenderComplete(complete) {
        this.pdfRenderComplete = Boolean(complete);
        this.updateAnnotationActionButtonsAvailability();
    }

    beginPdfRender() {
        document.getElementById("es-id-pdf-render-error")?.remove();
        this.toolsLoadingStateReleased = false;
        this.setPdfRenderMode(true);
        this.setToolsBarDisabled(true);
        this.setPdfRenderComplete(false);
    }

    setPdfRenderMode(enabled) {
        const active = Boolean(enabled);
        document.body.classList.toggle("es-pdf-render-mode", active);
        document.querySelectorAll('#es-id-workspace, #es-id-nav-tools, #es-id-document-tools-overlay, #es-id-signature-panel-host').forEach(element => {
            element.inert = active;
        });
        if (active) {
            const workspace = document.getElementById("es-id-workspace-pdf");
            const mainContent = workspace?.closest("#es-id-content");
            this.pdfRenderScope = [];
            if (mainContent != null && workspace != null) {
                this.pdfRenderScope = [...mainContent.children].filter(element => element !== workspace && element.contains(workspace));
            }
            for (const element of this.pdfRenderScope) element.classList.add("es-pdf-render-scope");
            return;
        }
        for (const element of this.pdfRenderScope ?? []) element.classList.remove("es-pdf-render-scope");
        this.pdfRenderScope = [];
    }

    completePdfRender() {
        if (this.pdfViewer?.renderFailed) {
            return;
        }
        this.setPdfRenderComplete(true);
        this.releaseToolsLoadingState();
    }

    handlePdfRenderFailure(error) {
        const diagnostic = this.getPdfRenderDiagnostic(error);
        console.error("Echec du rendu PDF dans le workspace", {error, diagnostic});
        this.toolsLoadingStateReleased = false;
        this.setPdfRenderComplete(false);
        this.setPdfRenderMode(true);
        this.setToolsBarDisabled(true);
        this.refreshToolbarAccessibility();
        this.showPdfRenderError(error, diagnostic);
        document.getElementById('es-id-workspace')?.removeAttribute('inert');
        this.updateAnnotationActionButtonsAvailability();
    }

    getPdfRenderDiagnostic(error) {
        const userAgent = navigator.userAgent || "indisponible";
        const firefoxMatch = userAgent.match(/Firefox\/(\d+(?:\.\d+)?)/i);
        const firefoxVersion = firefoxMatch?.[1] ?? null;
        const errorName = typeof error?.name === "string" && error.name.trim() !== ""
            ? error.name.trim()
            : "Erreur inconnue";
        const errorMessage = typeof error?.message === "string" && error.message.trim() !== ""
            ? error.message.trim()
            : (typeof error === "string" && error.trim() !== "" ? error.trim() : "Aucun détail fourni");
        const pdfJsVersion = globalThis.pdfjsLib?.version || "non chargée";
        let probableCause = "Le chargement ou le rendu du document a échoué.";

        if (errorName === "InvalidPDFException") {
            probableCause = "Le fichier reçu n’est pas un document PDF valide ou il est endommagé.";
        } else if (errorName === "MissingPDFException") {
            probableCause = "Le document PDF demandé est introuvable ou n’a pas été renvoyé par le serveur.";
        } else if (errorName === "PasswordException") {
            probableCause = "Le document PDF est protégé par un mot de passe que l’application ne peut pas fournir.";
        } else if (errorName === "UnexpectedResponseException") {
            probableCause = "Le serveur a renvoyé une réponse inattendue à la place du document PDF.";
        } else if (window.esupPdfCompatibility?.incompatible) {
            probableCause = document.getElementById('es-id-pdf-compatibility-messages').getAttribute('data-browser-error');
        }

        return {
            probableCause,
            technicalDetail: `${errorName} : ${errorMessage}`,
            browser: firefoxVersion == null ? userAgent : `Firefox ${firefoxVersion} — ${userAgent}`,
            pdfJsVersion
        };
    }

    showPdfRenderError(error, diagnostic = this.getPdfRenderDiagnostic(error)) {
        if (document.getElementById("es-id-pdf-render-error") != null) {
            return;
        }
        const pdfElement = document.getElementById("es-id-pdf");
        if (pdfElement == null) {
            return;
        }
        const alert = document.createElement("div");
        alert.id = "es-id-pdf-render-error";
        alert.className = "alert alert-danger m-3";
        alert.setAttribute("role", "alert");
        alert.style.whiteSpace = "pre-line";
        alert.textContent = [
            "Impossible d’afficher le document PDF.",
            `Cause probable : ${diagnostic.probableCause}`,
            "Rechargez la page. Si le problème persiste, transmettez les informations suivantes au support informatique :",
            `Erreur : ${diagnostic.technicalDetail}`,
            `Navigateur : ${diagnostic.browser}`,
            `PDF.js : ${diagnostic.pdfJsVersion}`
        ].join("\n");
        pdfElement.prepend(alert);
        if (this.pdfViewer?.pdfDiv != null) this.pdfViewer.pdfDiv.style.opacity = '1';
    }

    canUseDocumentPlacementActions() {
        return (!this.isPdf || this.pdfRenderComplete)
            && !this.addCommentEnabled
            && !this.addSpotEnabled
            && !document.body.classList.contains("es-spot-add-mode")
            && !this.hasActiveSignRequestParams();
    }

    canUseCommentAction() {
        return this.editable && this.canUseDocumentPlacementActions();
    }

    canUseSpotAction() {
        return this.spotAddAllowed
            && this.canUseDocumentPlacementActions()
            && (this.spotManager == null || this.spotManager.hasAvailableSpotTarget());
    }

    hasActiveSignRequestParams() {
        if (this.signPlacementController?.signRequestParamses == null) {
            return false;
        }
        return Array.from(this.signPlacementController.signRequestParamses.values()).some(signRequestParams => {
            const signImageNumber = parseInt(signRequestParams?.signImageNumber, 10);
            return signRequestParams?.isSign === true
                && signImageNumber !== 999999;
        });
    }

    updateAnnotationActionButtonsAvailability() {
        if (this.toolbar == null) {
            return;
        }
        if (this.addCommentEnabled) {
            this.toolbar.setCommentAddActive(true);
            return;
        }
        if (this.spotManager?.spotAddEnabled) {
            this.toolbar.setSpotAddActive(true);
            return;
        }
        this.toolbar.setAnnotationActionButtonsDisabled(
            !this.canUseSpotAction(),
            !this.canUseCommentAction()
        );
    }

    initForm() {
        console.info("init form");
        if(!this.formInitialized) {
            this.formInitialized = true;
            if (!this.editable) {
                this.disableForm();
            }
        }
    }

    saveData() {
        this.dataSavePromise = Promise.resolve(this.dataSavePromise).catch(() => {}).then(async () => {
            const promises = [];
            for (let i = 1; i <= this.pdfViewer.pdfDoc.numPages; i++) {
                promises.push(this.pdfViewer.pdfDoc.getPage(i)
                    .then(page => page.getAnnotations())
                    .then(items => this.pdfViewer.saveValues(items)));
            }
            await Promise.all(promises);
            await this.pushData(false);
        });
        return this.dataSavePromise.catch(error => console.error('Erreur lors de la sauvegarde:', error));
    }

    async waitForDraftSaves() {
        let pending;
        do {
            // Let scheduled placement saves join their queue before reading it.
            await Promise.resolve();
            pending = [this.dataSavePromise, this.dataDraftSavePromise, this.signPlacementController?.draftSavePromise];
            await Promise.all(pending);
        } while (pending[0] !== this.dataSavePromise
            || pending[1] !== this.dataDraftSavePromise
            || pending[2] !== this.signPlacementController?.draftSavePromise);
    }

    async pushData(redirect) {
        console.debug("debug - " + "push data");
        let formData = {};
        this.pdfViewer.dataFields.forEach(dataField => {
            formData[dataField.name] = this.pdfViewer.savedFields.get(dataField.name);
        });

        if (redirect || this.formId != null) {
            let json = JSON.stringify(formData);
            const dataId = document.getElementById('dataId');
            try {
                const response = await fetch('/user/datas/form/' + this.formId + '?' + this.csrf.parameterName + '=' + this.csrf.token + '&dataId=' + this.dataId, {
                    method: 'POST',
                    headers: {
                        'X-Requested-With': 'XMLHttpRequest',
                        Accept: "application/json",
                        'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8'
                    },
                    body: new URLSearchParams({
                        'formData': json
                    })
                });
                if (!response.ok) {
                    throw new Error(`HTTP ${response.status}`);
                }
                const payload = await response.json();
                if (dataId) dataId.value = payload;
                if (redirect) {
                    location.href = "/user/datas/" + payload + "/update";
                }
            } catch (error) {
                console.debug('Request failed', error);
            }
        } else if (this.signable) {
            const profilePath = document.body.dataset.esupSignrequestProfilePath || "user";
            const body = JSON.stringify(formData);
            this.dataDraftSavePromise = this.dataDraftSavePromise.catch(() => {}).then(async () => {
                const response = await fetch(`/${profilePath}/signrequests/${this.signRequestId}/draft-datas`, {
                    method: "PUT",
                    credentials: "same-origin",
                    headers: {
                        [this.csrf?.headerName || "X-CSRF-TOKEN"]: this.csrf?.token ?? "",
                        "Content-Type": "application/json"
                    },
                    body
                });
                if (!response.ok) {
                    throw new Error(`HTTP ${response.status}`);
                }
            });
            await this.dataDraftSavePromise;
        }
        this.executeNextCommand();
    }

    executeNextCommand() {
        if (this.nextCommand === "next") {
            this.pdfViewer.nextPage();
        } else if (this.nextCommand === "prev") {
            this.pdfViewer.prevPage()
        }
        this.nextCommand = "none";
    }

    initDataFields() {
        if (this.pdfViewer?.dataFields.length > 0 && this.pdfViewer.dataFields[0].defaultValue != null) {
            this.pdfViewer.dataFields.forEach(dataField => this.pdfViewer.savedFields.set(dataField.name, dataField.defaultValue));
        }
    }

    checkSignsPositions() {
        if (this.signPlacementController.getActiveSigns().length === 0) {
            return 0;
        }
        const unfilledSlot = this.signPlacementController.findUnfilledSignatureSlot();
        if (unfilledSlot >= 0) {
            return unfilledSlot;
        }
        return null;
    }

    disableForm() {
        document.querySelectorAll('#es-id-sign-form input, #es-id-sign-form select, #es-id-sign-form textarea, #es-id-sign-form button')
            .forEach(element => {
                if (['button', 'submit', 'reset'].includes(element.type)) return;
                element.disabled = true;
            });
    }

    refreshWorkspace() {
        console.info("refresh workspace");
        clearTimeout(this.refreshWorkspaceTimer);
        this.refreshWorkspaceTimer = setTimeout(() => {
            if (!this.pdfViewer.applyScaleWithoutRerender()) {
                this.pdfViewer.startRender();
            } else {
                this.signPlacementController.updateScales(this.pdfViewer.scale);
                this.refreshSignFields();
                this.commentManager.refresh();
            }
            localStorage.setItem("scale", this.pdfViewer.scale);
        }, 75);
    }

    refreshAfterPageChange() {
        console.debug("debug - " + "refresh comments and sign pos" + this.pdfViewer.pageNum);
        this.commentManager.refresh();
        if(this.status === "pending") {
            this.initFormAction();
        }
        if(this.first) {
            this.initSignFields();
        } else {
            this.refreshSignFields();
        }
        this.pdfViewer.pdfDiv.style.opacity = '1';
        this.first = false;
    }

    enableSignMode() {
        console.info("apply unified workspace ui");
        this.disableAllModes();
        this.setToolsBarDisabled(this.isPdf && !this.pdfRenderComplete);
        this.refreshToolbarAccessibility();
        this.setSignSpacesDroppableEnabled(true);
        this.signPlacementController.pointItEnable = false;
        if (this.status === 'deleted') {
            document.getElementById('es-id-workspace-pdf')?.classList.add('alert-danger');
        }

        if (this.signable) {
            this.toggleDNone(['#sign-tools', '#signTools', '#es-id-signature-panel-submit', '#es-id-add-sign-button', '#addParaphButton', '#visaLaunchButton', '#es-id-sign-buttons', '#es-id-forward-button-wrapper', '#es-id-refuse-launch-button', '#es-id-trash-launch-button'], false);
        }

        if (this.editable || this.isManager) {
            setVisible(document.getElementById('es-id-comments-tools'), true);
        }

        if (this.editable) {
            document.querySelectorAll('#es-id-insert-btn-div, #insert-btn').forEach(element => setVisible(element, true));
            this.toggleDNone(['#addCommentButton2', '#postit', '#commentHelp'], false);
        }

        if (this.spotAddAllowed) {
            this.toggleDNone(['#es-id-add-spot-button2'], false);
        }

        if (this.displayComments) {
            document.querySelectorAll('.es-circle').forEach(element => {
                setVisible(element, true);
                element.style.width = '0px';
            });
            this.showAllPostits();
        } else {
            document.querySelectorAll(".es-circle").forEach(element => setVisible(element, false));
            this.hideAllPostits();
        }

        document.querySelectorAll(".es-sign-space").forEach(element => setVisible(element, true));

        document.querySelectorAll('#infos').forEach(element => setVisible(element, true));
        document.querySelectorAll('#es-id-insert-btn-div, #insert-btn').forEach(element => setVisible(element, this.editable));
        document.getElementById('insert-btn')?.classList.remove("btn-warning");
        this.refreshToolbarAccessibility();
        if (this.isPdf) {
            this.pdfViewer.scrollToPage(this.forcePageNum && this.currentSignRequestParamses?.[0] != null ? this.forcePageNum : 1);
        }
        document.getElementById("es-id-cross_999999")?.remove();
        this.updateAnnotationActionButtonsAvailability();
        if (this.isPdf) {
            this.refreshAfterPageChange();
        }
    }

    disableAllModes() {
        document.getElementById('commentModeButton')?.classList.remove('btn-outline-warning');
        document.getElementById('signModeButton')?.classList.remove('btn-outline-success');
        document.getElementById('readModeButton')?.classList.remove('btn-outline-secondary');
        this.toggleDNone(['#addCommentButton2', '#es-id-add-spot-button2', '#es-id-signature-panel-submit', '#es-id-forward-button-wrapper', '#es-id-add-sign-button', '#addParaphButton', '#visaLaunchButton', '#es-id-refuse-launch-button', '#commentHelp', '#sign-tools', '#signTools'], true);
        document.querySelectorAll('#es-id-comments-tools, #infos, #postit, #refusetools, #es-id-insert-btn-div').forEach(element => setVisible(element, false));
        const pdf = document.getElementById('es-id-pdf');
        if (pdf) pdf.style.cursor = 'default';
        document.querySelectorAll(".es-spot, .es-circle").forEach(element => setVisible(element, false));
        this.hideAllPostits();
    }

    hideAllPostits() {
        return this.postitManager.hideAll();
    }

    showAllPostits() {
        return this.postitManager.showAll();
    }

    enableCommentAdd(e) {
        if (this.addCommentEnabled) {
            return this.exitCommentAddMode();
        }
        if (!this.canUseCommentAction()) {
            return;
        }
        return this.commentManager.enableCommentAdd(e);
    }

    setCommentAddButtonsState(enabled) {
        this.toolbar.setCommentAddActive(enabled);
        if (!enabled) {
            this.updateAnnotationActionButtonsAvailability();
        }
    }

    exitCommentAddMode() {
        return this.commentManager.exitCommentAddMode();
    }

    enableSpotAdd() {
        if (this.spotManager?.spotAddEnabled) {
            return this.spotManager.cancelSpotAddMode();
        }
        if (!this.canUseSpotAction()) {
            return;
        }
        return this.spotManager.enableSpotAdd();
    }

    setSpotActionButtonsDisabled(disabled) {
        if (disabled) {
            this.toolbar.setSpotAddActive(true);
            return;
        }
        this.toolbar.setSpotAddActive(false);
        this.updateAnnotationActionButtonsAvailability();
    }

    shouldKeepToolsEnabledDuringPdfRender() {
        return ['completed', 'exported', 'refused', 'expired'].includes(this.status);
    }

    setToolsBarDisabled(disabled) {
        this.toolbar.setToolsDisabled(disabled && !this.shouldKeepToolsEnabledDuringPdfRender());
    }

    setSignSpacesDroppableEnabled(enabled) {
        return this.signSpaceManager.setSignSpacesDroppableEnabled(enabled);
    }

    changeSpotStep() {
        return this.spotManager.changeSpotStep();
    }

    initChangeModeSelector() {
        document.getElementById("changeMode1")?.addEventListener("click", () => {
            this.displayComments = !this.displayComments;
            this.enableSignMode();
        }, {signal: this.eventController.signal});
        document.getElementById("changeMode2")?.addEventListener("click", () => this.enableSignMode(), {signal: this.eventController.signal});
    }

    initFormAction() {
        if(this.actionInitialyzed) {
            console.debug("Form action script already initialized", {signRequestId: this.signRequestId});
            return;
        }
        if(!this.action) {
            console.debug("No form action script declared for this sign request", {signRequestId: this.signRequestId});
            return;
        }
        if(!this.signRequestId) {
            console.warn("Unable to load form action script: missing signRequestId");
            return;
        }
        this.actionInitialyzed = true;
        const script = document.createElement("script");
        const profilePath = this.isOtp ? "otp" : "user";
        script.src = `/${profilePath}/signrequests/${encodeURIComponent(this.signRequestId)}/form-action.js`;
        script.async = false;
        console.debug("Loading form action script", {src: script.src, profilePath, signRequestId: this.signRequestId});
        script.onload = () => {
            console.debug("Form action script loaded", {src: script.src, signRequestId: this.signRequestId});
        };
        script.onerror = () => {
            this.actionInitialyzed = false;
            console.error("Impossible de charger l'action javascript du formulaire", script.src);
        };
        document.head.appendChild(script);
    }

    autocollapse() {
        document.querySelectorAll('.es-signrequest-workspace-header').forEach(tabs => this.autocollapseTabs(tabs));
    }

    autocollapseTabs(tabs) {
        const dropdownBefore = tabs?.querySelector(':scope > li.es-signrequest-tabs-dropdown-before');
        const dropdownAfter = tabs?.querySelector(':scope > li.es-signrequest-tabs-dropdown-after');
        const beforeItems = Array.from(dropdownBefore?.querySelectorAll('.es-signrequest-tabs-dropdown > li') || []);
        const afterItems = Array.from(dropdownAfter?.querySelectorAll('.es-signrequest-tabs-dropdown > li') || []);
        if (tabs == null) {
            return;
        }

        let signingTip = null;
        if (tabs.id === 'ws-tabs' && document.getElementById('es-id-signing-tip-pdf')) {
            signingTip = document.getElementById('es-id-signing-tip');
            signingTip?.classList.add('d-none', 'text-nowrap');
        }

        tabs.classList.add('es-tabs-calculating');
        tabs.setAttribute('aria-busy', 'true');
        try {
        const fileTabs = Array.from(tabs.querySelectorAll(':scope > li.file-tab'));
        if (fileTabs.length === 0) {
            dropdownBefore?.classList.remove('d-none');
            dropdownAfter?.classList.remove('d-none');
            return;
        }

        const maxWidth = tabs.getBoundingClientRect().width;
        const outerWidth = element => {
            const rect = element.getBoundingClientRect();
            const style = window.getComputedStyle(element);
            return rect.width + parseFloat(style.marginLeft || 0) + parseFloat(style.marginRight || 0);
        };
        const currentTabIndex = parseInt(tabs.dataset.esCurrentTabIndex || '0', 10);
        const hasPreviousDocs = beforeItems.some(item => parseInt(item.dataset.esTabIndex || '-1', 10) < currentTabIndex);
        const hasNextDocs = afterItems.some(item => parseInt(item.dataset.esTabIndex || '-1', 10) > currentTabIndex);

        fileTabs.forEach(tab => tab.classList.remove('es-tab-overflow-hidden'));
        dropdownBefore?.classList.toggle('d-none', !hasPreviousDocs);
        dropdownAfter?.classList.toggle('d-none', !hasNextDocs);

        if (window.getComputedStyle(fileTabs[0]).display === 'none') {
            beforeItems.forEach(item => {
                const tabIndex = parseInt(item.dataset.esTabIndex || '-1', 10);
                item.classList.toggle('es-tab-overflow-hidden', tabIndex < 0 || tabIndex >= currentTabIndex);
            });
            afterItems.forEach(item => {
                const tabIndex = parseInt(item.dataset.esTabIndex || '-1', 10);
                item.classList.toggle('es-tab-overflow-hidden', tabIndex < currentTabIndex);
            });
            dropdownBefore?.classList.remove('d-none');
            dropdownAfter?.classList.remove('d-none');
            if (beforeItems.every(item => item.classList.contains('es-tab-overflow-hidden'))) {
                dropdownBefore?.classList.add('d-none');
            }
            if (afterItems.every(item => item.classList.contains('es-tab-overflow-hidden'))) {
                dropdownAfter?.classList.add('d-none');
            }
            return;
        }

        const fileTabWidths = fileTabs.map(outerWidth);
        const fixedWidth = Array.from(tabs.children)
            .filter(li => !li.classList.contains('file-tab') && !li.classList.contains('es-skeleton-tabs'))
            .reduce((total, li) => total + outerWidth(li), 0);
        const availableWidth = maxWidth - fixedWidth;
        const currentCandidateIndex = Math.max(0, fileTabs.findIndex(tab => {
            return parseInt(tab.dataset.esTabIndex || '-1', 10) === currentTabIndex;
        }));

        const visibleIndexes = new Set();
        let usedWidth = 0;
        const currentTabWidth = fileTabWidths[currentCandidateIndex] || 0;
        if (currentTabWidth <= availableWidth) {
            visibleIndexes.add(currentCandidateIndex);
            usedWidth = currentTabWidth;
        }
        let left = currentCandidateIndex - 1;
        let right = currentCandidateIndex + 1;

        while (visibleIndexes.size > 0 && (left >= 0 || right < fileTabs.length)) {
            const candidateIndexes = [];
            if (left >= 0) {
                candidateIndexes.push(left);
            }
            if (right < fileTabs.length) {
                candidateIndexes.push(right);
            }
            candidateIndexes.sort((a, b) => Math.abs(a - currentCandidateIndex) - Math.abs(b - currentCandidateIndex));

            const candidateIndex = candidateIndexes.find(index => {
                return usedWidth + (fileTabWidths[index] || 0) <= availableWidth;
            });
            if (candidateIndex == null) {
                break;
            }

            const candidateWidth = fileTabWidths[candidateIndex] || 0;
            visibleIndexes.add(candidateIndex);
            usedWidth += candidateWidth;
            if (candidateIndex === left) {
                left--;
            } else {
                right++;
            }
        }

        fileTabs.forEach((tab, index) => {
            tab.classList.toggle('es-tab-overflow-hidden', !visibleIndexes.has(index));
        });

        const visibleTabIndexes = Array.from(visibleIndexes).map(index => {
            return parseInt(fileTabs[index].dataset.esTabIndex || '-1', 10);
        }).filter(index => index >= 0);
        const firstVisibleTabIndex = visibleTabIndexes.length > 0 ? Math.min(...visibleTabIndexes) : currentTabIndex;
        const lastVisibleTabIndex = visibleTabIndexes.length > 0 ? Math.max(...visibleTabIndexes) : currentTabIndex - 1;

        beforeItems.forEach(item => {
            const tabIndex = parseInt(item.dataset.esTabIndex || '-1', 10);
            item.classList.toggle('es-tab-overflow-hidden', tabIndex < 0 || tabIndex >= firstVisibleTabIndex);
        });
        afterItems.forEach(item => {
            const tabIndex = parseInt(item.dataset.esTabIndex || '-1', 10);
            item.classList.toggle('es-tab-overflow-hidden', tabIndex < 0 || tabIndex <= lastVisibleTabIndex);
        });

        const visibleBeforeItems = beforeItems.filter(item => !item.classList.contains('es-tab-overflow-hidden')).length;
        const visibleAfterItems = afterItems.filter(item => !item.classList.contains('es-tab-overflow-hidden')).length;

        if (dropdownBefore != null) {
            dropdownBefore.classList.toggle('d-none', visibleBeforeItems === 0);
        }
        if (dropdownAfter != null) {
            dropdownAfter.classList.toggle('d-none', visibleAfterItems === 0);
        }
        } finally {
            tabs.classList.remove('es-tabs-loading', 'es-tabs-calculating');
            tabs.setAttribute('aria-busy', 'false');
            if (signingTip) {
                // Keep the tabs selected with the full available width; the tip only uses spare space.
                const tabsWidth = tabs.getBoundingClientRect().width;
                const usedWidth = Array.from(tabs.children).reduce((total, tab) => {
                    const style = window.getComputedStyle(tab);
                    if (style.display === 'none') {
                        return total;
                    }
                    return total + tab.getBoundingClientRect().width
                        + parseFloat(style.marginLeft || 0) + parseFloat(style.marginRight || 0);
                }, 0);
                signingTip.classList.remove('d-none');
                const tipStyle = window.getComputedStyle(signingTip);
                const tipWidth = signingTip.getBoundingClientRect().width
                    + parseFloat(tipStyle.marginLeft || 0) + parseFloat(tipStyle.marginRight || 0);
                signingTip.classList.toggle('d-none', usedWidth + tipWidth > tabsWidth);
            }
        }
    }

    getBrowserZoom() {
        return 1 || 1;
    }

    destroy() {
        this.keyboardNavigation?.destroy();
        this.eventController?.abort();
        this.listenersController?.abort();
        this.contentController?.abort();
        clearTimeout(this.resizeTimer);
        clearTimeout(this.refreshWorkspaceTimer);
        if (SignWorkspaceController.eventControllers.get(this.eventNamespace) === this.eventController) {
            SignWorkspaceController.eventControllers.delete(this.eventNamespace);
        }
        const pdf = document.getElementById('es-id-pdf');
        if (pdf) pdf.style.cursor = 'default';
        if (this.signPlacementController != null && typeof this.signPlacementController.destroy === 'function') {
            this.signPlacementController.destroy();
        }
        if (this.toolbar != null && typeof this.toolbar.destroy === 'function') {
            this.toolbar.destroy();
        }
        if (this.postitManager != null && typeof this.postitManager.destroy === 'function') {
            this.postitManager.destroy();
        }
        if (this.commentManager != null && typeof this.commentManager.destroy === 'function') {
            this.commentManager.destroy();
        }
        if (this.spotManager != null && typeof this.spotManager.destroy === 'function') {
            this.spotManager.destroy();
        }
        if (this.signSpaceManager != null && typeof this.signSpaceManager.destroy === 'function') {
            this.signSpaceManager.destroy();
        }
    }

}
