import {renderSignStepLabel} from "./SignStepLabel.js?version=@resource.version@";
import {setStyles} from "../../utils/DomGeometry.js?version=@resource.version@";
import {cloneTemplate} from "../../utils/DomTemplates.js?version=@resource.version@";
export class SignSpaceManager {

	static SIGNATURE_PLACEMENT_MARGIN = 2;
	static DISPLAY_MODE_USABLE = "usable";
	static DISPLAY_MODE_EDITABLE = "editable";
	static DISPLAY_MODE_GHOST = "ghost";

	constructor(state, options = {}) {
		this.state = state;
		this.listeners = new WeakMap();
		this.options = {
			getPdfViewer: options.getPdfViewer ?? (() => null),
			getSignPlacementController: options.getSignPlacementController ?? (() => null),
			getCurrentSignRequestParamses: options.getCurrentSignRequestParamses ?? (() => []),
			getSpots: options.getSpots ?? (() => []),
			getCurrentStepNumber: options.getCurrentStepNumber ?? (() => null),
			getStatus: options.getStatus ?? (() => null),
			isSignable: options.isSignable ?? (() => false),
			isManager: options.isManager ?? (() => false),
			isCreator: options.isCreator ?? (() => false),
			getBrowserZoom: options.getBrowserZoom ?? (() => 1),
			requestAddSign: options.requestAddSign ?? (() => {}),
			findSpotIdForSignParams: options.findSpotIdForSignParams ?? (() => null),
			filterSpotsNotCurrentStep: options.filterSpotsNotCurrentStep ?? (spots => spots),
			bindSignSpaceDelete: options.bindSignSpaceDelete ?? (() => {})
		};
	}

	canEditSignSpots() {
		return this.options.isManager() || this.options.isCreator();
	}

	initSignFields() {
		const signSpotsToDisplay = this.getSignSpotDisplays();
		const pdfViewer = this.options.getPdfViewer();
		if (pdfViewer == null) {
			return;
		}
		for (let i = 0; i < signSpotsToDisplay.length; i++) {
			const {signParams: currentSignRequestParams, displayMode, signIndex} = signSpotsToDisplay[i];
			const isSignableField = displayMode === SignSpaceManager.DISPLAY_MODE_USABLE;
			const isGhostField = displayMode === SignSpaceManager.DISPLAY_MODE_GHOST;
			const signSpaceId = this.getSignSpaceId(currentSignRequestParams, signIndex ?? i, isSignableField);
			let signSpaceDiv = document.getElementById(signSpaceId);
			const documentOverlayZIndex = signSpaceDiv?.style.getPropertyValue('--es-document-overlay-z-index')
				|| currentSignRequestParams.documentOverlayZIndex;

			if(signSpaceDiv != null) {
				this.listeners.get(signSpaceDiv)?.abort();
				try {
					if (signSpaceDiv.classList.contains("es-placement-droppable")) {
						placementInteractions.drop(signSpaceDiv, "destroy");
					}
				} catch (error) {
					// Ignore partially initialized droppable widgets.
				}
				signSpaceDiv.remove();
			}
			if (this.shouldHideSpotSignSpace(currentSignRequestParams)) {
				continue;
			}
			const spotId = this.options.findSpotIdForSignParams(currentSignRequestParams);
			let cssClasses = "es-sign-space";
			if (isSignableField) {
				cssClasses += " es-sign-field";
				if (currentSignRequestParams.ready) {
					cssClasses += " es-sign-field-dropped";
				}
			} else if (isGhostField) {
				cssClasses += " sign-space-ghost";
			}
			const rawStepNumber = currentSignRequestParams?.stepNumber;
			const resolvedStepNumber = Number.isFinite(parseInt(rawStepNumber, 10))
				? parseInt(rawStepNumber, 10)
				: parseInt(this.options.getCurrentStepNumber(), 10);

            const slot = cloneTemplate('es-id-sign-space-template').firstElementChild;
            slot.id = signSpaceId;
            slot.title += ' : ' + (currentSignRequestParams.comment || '');
            slot.className = cssClasses;
            if (!(this.options.isManager() && !isGhostField && spotId != null)) slot.querySelector('button').remove();
            const data = {esDisplayMode: displayMode, esSpotId: spotId ?? '', esStepNumber: Number.isFinite(resolvedStepNumber) ? resolvedStepNumber : '', esPosPage: currentSignRequestParams.signPageNumber, esPosX: currentSignRequestParams.xPos, esSignName: currentSignRequestParams.pdSignatureFieldName || '', esPosY: currentSignRequestParams.yPos, esSignWidth: currentSignRequestParams.signWidth, esSignHeight: currentSignRequestParams.signHeight};
            Object.assign(slot.dataset, data);
            if (currentSignRequestParams.recipientId != null) {
                slot.dataset.esRecipientId = currentSignRequestParams.recipientId;
            }
            if (documentOverlayZIndex && !isGhostField) {
                slot.style.setProperty('--es-document-overlay-z-index', documentOverlayZIndex);
            }
            document.getElementById('es-id-pdf').append(slot);
			signSpaceDiv = slot;
			const controller = new AbortController();
			this.listeners.set(slot, controller);

			if (isSignableField) {
				signSpaceDiv.addEventListener("click", () => this.options.requestAddSign(signIndex), {signal: controller.signal});
				this.renderSignSpaceContent(signSpaceDiv, {
					isSignableField: true,
					ready: currentSignRequestParams.ready === true
				});
				this.makeItDroppable(signSpaceDiv);
			} else {
				const stepNumberFromDom = parseInt(signSpaceDiv?.getAttribute("data-es-step-number"), 10);
				this.renderSignSpaceContent(signSpaceDiv, {
					isSignableField: false,
					stepNumber: stepNumberFromDom
				});
				if (!isGhostField && Number.isFinite(stepNumberFromDom)) {
					signSpaceDiv.addEventListener("mouseenter", () => this.highlightLiveStep(stepNumberFromDom), {signal: controller.signal});
					signSpaceDiv.addEventListener("mouseleave", () => this.resetLiveStepHighlight(), {signal: controller.signal});
				}
			}

			if (this.options.isManager() && !isGhostField) {
				this.options.bindSignSpaceDelete(signSpaceDiv, controller.signal);
			}
			if (signSpaceDiv != null) { signSpaceDiv.hidden = false; signSpaceDiv.style.display = ''; }
			const pageTop = pdfViewer.getPageTopInPdf(currentSignRequestParams.signPageNumber);
			const pageLeft = pdfViewer.getPageLeftInPdf(currentSignRequestParams.signPageNumber);
			const xPos = Math.round(currentSignRequestParams.xPos * pdfViewer.scale + pageLeft);
			const yPos = Math.round(currentSignRequestParams.yPos * pdfViewer.scale + pageTop);
			setStyles(signSpaceDiv, {left: xPos});
			setStyles(signSpaceDiv, {top: yPos});
			const renderedWidth = Math.round(currentSignRequestParams.signWidth * pdfViewer.scale * this.options.getBrowserZoom());
			const renderedHeight = Math.round(currentSignRequestParams.signHeight * pdfViewer.scale * this.options.getBrowserZoom());
			setStyles(signSpaceDiv, {width: renderedWidth + "px"});
			setStyles(signSpaceDiv, {height: renderedHeight + "px"});
			this.updateSignSpaceFontSize(signSpaceDiv, renderedHeight);
		}
	}

	renderSignSpaceContent(signSpaceDiv, { isSignableField = false, ready = false, stepNumber = null } = {}) {
		signSpaceDiv.querySelectorAll(":scope > .es-sign-content").forEach(element => element.remove());
		this.updateSignSpaceDeleteButtonVisibility(signSpaceDiv, {
			isSignableField,
			ready
		});
		if (isSignableField) {
			if (!ready) {
				signSpaceDiv.append(cloneTemplate('es-id-sign-space-own-template'));
			}
		} else {
			const parsedStepNumber = parseInt(stepNumber, 10);
            const content = cloneTemplate('es-id-sign-space-content-template');
            if (Number.isFinite(parsedStepNumber)) {
                renderSignStepLabel(content, parsedStepNumber, signSpaceDiv.dataset.esRecipientId);
            }
            signSpaceDiv.append(content);
		}
		this.updateSignSpaceFontSize(signSpaceDiv);
	}

	updateSignSpaceDeleteButtonVisibility(signSpaceDiv, { isSignableField = false, ready = false } = {}) {
		const deleteBtn = signSpaceDiv.querySelector(":scope > .es-slot-delete-btn");
		if (deleteBtn == null) {
			return;
		}
		if (isSignableField) {
			deleteBtn.style.display = '';
			if (ready) deleteBtn.style.display = 'none';
			return;
		}
		deleteBtn.style.display = '';
	}

	updateSignSpaceFontSize(signSpaceDiv, renderedHeight = null) {
		const effectiveHeight = Number.isFinite(renderedHeight)
			? renderedHeight
			: parseInt(getComputedStyle(signSpaceDiv).getPropertyValue("height"), 10);
		if (!Number.isFinite(effectiveHeight)) {
			return;
		}
		setStyles(signSpaceDiv, {fontSize: Math.round(effectiveHeight / 8) + "px"});
	}

	getSignSpaceId(signParams, index, isSignableField) {
		if (isSignableField) {
			return "es-id-sign-space_" + index;
		}
		const spotId = this.options.findSpotIdForSignParams(signParams);
		if (spotId != null) {
			return "es-id-sign-space_spot_" + spotId;
		}
		return "es-id-sign-space_readonly_" + index;
	}

	prepareSignSpotDisplayLists() {
		if (!this.canDisplaySignSpots()) {
			return {usable: [], editable: [], ghost: []};
		}

		const currentParams = Array.isArray(this.options.getCurrentSignRequestParamses()) ? this.options.getCurrentSignRequestParamses() : [];
		const spots = Array.isArray(this.options.getSpots()) ? this.options.getSpots() : [];
		const usable = this.options.isSignable() ? currentParams : [];
		const remainingSpots = this.options.isManager()
			? spots
			: usable.length > 0
				? this.options.filterSpotsNotCurrentStep(spots)
				: spots;

		if (this.canEditSignSpots()) {
			return {usable, editable: remainingSpots, ghost: []};
		}

		return {usable, editable: [], ghost: remainingSpots};
	}

	canDisplaySignSpots() {
		const status = this.options.getStatus();
		return status === "draft" || status === "pending";
	}

	getSignSpotDisplays() {
		const lists = this.prepareSignSpotDisplayLists();
		const prioritizedDisplays = [
			...lists.usable.map((signParams, signIndex) => ({signParams, displayMode: SignSpaceManager.DISPLAY_MODE_USABLE, signIndex})),
			...lists.editable.map(signParams => ({signParams, displayMode: SignSpaceManager.DISPLAY_MODE_EDITABLE})),
			...lists.ghost.map(signParams => ({signParams, displayMode: SignSpaceManager.DISPLAY_MODE_GHOST}))
		];

		return prioritizedDisplays.filter((display, index, displays) =>
			displays.findIndex(candidate => this.areSameSignSpots(candidate.signParams, display.signParams)) === index
		);
	}

	areSameSignSpots(first, second) {
		const firstId = parseInt(first?.id, 10);
		const secondId = parseInt(second?.id, 10);
		if (Number.isFinite(firstId) && Number.isFinite(secondId) && firstId === secondId) {
			return true;
		}

		const geometryProperties = ["signPageNumber", "xPos", "yPos", "signWidth", "signHeight"];
		return geometryProperties.every(property => {
			const firstValue = parseInt(first?.[property], 10);
			const secondValue = parseInt(second?.[property], 10);
			return Number.isFinite(firstValue) && Number.isFinite(secondValue) && firstValue === secondValue;
		});
	}

	refreshSignFields() {
		const pdfViewer = this.options.getPdfViewer();
		if (pdfViewer == null) {
			return;
		}
		document.querySelectorAll(".es-sign-space").forEach(element => {
			const signSpaceDiv = element;
			const signHeight = parseFloat(signSpaceDiv?.getAttribute("data-es-sign-height"));
			const renderedHeight = Math.round(signHeight * pdfViewer.scale);
			const renderedWidth = Math.round(parseFloat(signSpaceDiv?.getAttribute("data-es-sign-width")) * pdfViewer.scale);
			setStyles(signSpaceDiv, {width: renderedWidth + "px"});
			setStyles(signSpaceDiv, {height: renderedHeight + "px"});
			const pageNum = parseInt(signSpaceDiv?.getAttribute("data-es-pos-page"), 10);
			const pageTop = pdfViewer.getPageTopInPdf(pageNum);
			const pageLeft = pdfViewer.getPageLeftInPdf(pageNum);
			setStyles(signSpaceDiv, {left: signSpaceDiv?.getAttribute("data-es-pos-x") * pdfViewer.scale + pageLeft + 'px'});
			setStyles(signSpaceDiv, {top: signSpaceDiv?.getAttribute("data-es-pos-y") * pdfViewer.scale + pageTop + 'px'});
			this.updateSignSpaceFontSize(signSpaceDiv, renderedHeight);
		});
	}

	findPlacedSignRequestParams(draggableId) {
		const signPlacementController = this.options.getSignPlacementController();
		if (signPlacementController == null || signPlacementController.signRequestParamses == null) {
			return null;
		}
		const allParams = Array.from(signPlacementController.signRequestParamses.values());
		for (let i = 0; i < allParams.length; i++) {
			const signRequestParams = allParams[i];
			const cross = signRequestParams?.cross;
			if (cross != null && cross.id === draggableId) {
				return signRequestParams;
			}
		}
		return null;
	}

	placeSignOnOverlappingSignSpace(signRequestParams, options) {
		const cross = signRequestParams?.cross;
		if (cross == null || !(cross?.classList.contains("drop-sign") ?? false) || signRequestParams?.signSpace != null) {
			return false;
		}

		const crossRect = cross.getBoundingClientRect?.();
		if (crossRect == null) {
			return false;
		}

		let bestMatch = null;
		let bestOverlapArea = 0;
		document.querySelectorAll(".es-sign-space.es-sign-field").forEach(element => {
			const signSpaceDiv = element;
			if (signSpaceDiv.getClientRects().length === 0 || signSpaceDiv?.dataset.locked != null) {
				return;
			}
			const rect = element.getBoundingClientRect?.();
			if (rect == null) {
				return;
			}
			const overlapWidth = Math.max(0, Math.min(crossRect.right, rect.right) - Math.max(crossRect.left, rect.left));
			const overlapHeight = Math.max(0, Math.min(crossRect.bottom, rect.bottom) - Math.max(crossRect.top, rect.top));
			const overlapArea = overlapWidth * overlapHeight;
			if (overlapArea > bestOverlapArea) {
				bestOverlapArea = overlapArea;
				bestMatch = signSpaceDiv;
			}
		});

		if (bestMatch == null || bestOverlapArea <= 0) {
			return false;
		}

		return this.applySignRequestParamsToSignSpace(bestMatch, signRequestParams, options);
	}

	scrollToPlacedSignSpace(signSpaceDiv, pdfViewer) {
		if (signSpaceDiv == null || pdfViewer == null) {
			return;
		}
		const pageNum = parseInt(signSpaceDiv?.getAttribute("data-es-pos-page"), 10);
		const signSpaceTop = parseInt(getComputedStyle(signSpaceDiv).getPropertyValue("top"), 10);
		const pageTop = Number.isFinite(pageNum) && typeof pdfViewer.getPageTopInPdf === "function"
			? pdfViewer.getPageTopInPdf(pageNum)
			: 0;
		const targetTop = Number.isFinite(signSpaceTop)
			? Math.max(0, signSpaceTop - 120)
			: Math.max(0, pageTop - 40);
		if (typeof pdfViewer.animateScrollToPosition === "function") {
			pdfViewer.animateScrollToPosition(targetTop);
		}
	}

	applySignRequestParamsToSignSpace(signSpaceDiv, signRequestParams, { scrollToSlot = true } = {}) {
		const signPlacementController = this.options.getSignPlacementController();
		const pdfViewer = this.options.getPdfViewer();
		if (signPlacementController == null || pdfViewer == null || signSpaceDiv == null || signRequestParams == null) {
			return false;
		}
		const cross = signRequestParams.cross;
		if (cross == null) {
			return false;
		}
		const pageNum = Number.parseInt(signSpaceDiv?.getAttribute("data-es-pos-page"), 10);
		const targetX = Number.parseFloat(signSpaceDiv?.getAttribute("data-es-pos-x"));
		const targetY = Number.parseFloat(signSpaceDiv?.getAttribute("data-es-pos-y"));
		const slotWidth = Number.parseFloat(signSpaceDiv?.getAttribute("data-es-sign-width"));
		const slotHeight = Number.parseFloat(signSpaceDiv?.getAttribute("data-es-sign-height"));
		if (!Number.isFinite(pageNum) || !Number.isFinite(targetX) || !Number.isFinite(targetY)
			|| !signRequestParams.fitToSignSpace(slotWidth, slotHeight, SignSpaceManager.SIGNATURE_PLACEMENT_MARGIN)) {
			return false;
		}

		signRequestParams.signPageNumber = pageNum;
		signRequestParams.xPos = targetX;
		signRequestParams.yPos = targetY;
		cross?.setAttribute("page", pageNum);
		signRequestParams.firstLaunch = false;
		signRequestParams.updateScale(pdfViewer.scale);

		signRequestParams.inside = signRequestParams.isInsideCurrentPage();
		if (!signRequestParams.inside) {
			signRequestParams.refreshVisualState();
			signPlacementController.refreshSteps();
			return false;
		}

		signSpaceDiv.dataset.locked = cross.id;
		signSpaceDiv?.classList.remove("es-sign-field");
		signSpaceDiv?.classList.add("es-sign-field-dropped");
		setStyles(signSpaceDiv, {pointerEvents: "none"});
		this.renderSignSpaceContent(signSpaceDiv, {
			isSignableField: true,
			ready: true
		});
		signRequestParams.signSpace = signSpaceDiv;
		signRequestParams.dropped = true;

		const slotIndex = parseInt(signSpaceDiv?.getAttribute("id")?.match(/^es-id-sign-space_(\d+)$/)?.[1], 10);
		if (Number.isFinite(slotIndex) && signPlacementController.currentSignRequestParamses?.[slotIndex] != null) {
			signPlacementController.currentSignRequestParamses[slotIndex].ready = true;
		}
		signRequestParams.ready = true;
		if (typeof signRequestParams.refreshVisualState === "function") {
			signRequestParams.refreshVisualState();
		}
		if (typeof signPlacementController.refreshSteps === "function") {
			signPlacementController.refreshSteps();
		}
		if (scrollToSlot) {
			window.requestAnimationFrame?.(() => this.scrollToPlacedSignSpace(signSpaceDiv, pdfViewer));
		}
		return true;
	}

	placeSignOnSlot(slotIndex, signRequestParams) {
		const signSpaceDiv = document.getElementById("es-id-sign-space_" + slotIndex);
		if (signSpaceDiv == null) {
			return false;
		}
		return this.applySignRequestParamsToSignSpace(signSpaceDiv, signRequestParams);
	}

	makeItDroppable(signSpaceDiv) {
		const signPlacementController = this.options.getSignPlacementController();
		const pdfViewer = this.options.getPdfViewer();
		if (signPlacementController == null || pdfViewer == null) {
			return;
		}
		const manager = this;
		placementInteractions.drop(signSpaceDiv, {
			tolerance: "touch",
			hoverClass: "es-placement-droppable-hover",
			accept: ".drop-sign",
			drop: function (event, ui) {
				if (this.dataset.locked != null) {
					return;
				}
				const signRequestParams = manager.findPlacedSignRequestParams(ui.draggable.id);
				if (signRequestParams != null) {
					manager.applySignRequestParamsToSignSpace(this, signRequestParams);
				}
			}
		});
	}

	setSignSpacesDroppableEnabled(enabled) {
		document.querySelectorAll(".es-sign-space").forEach(element => {
			const signSpace = element;
			if (signSpace.classList.contains("es-placement-droppable")) {
				try {
					let command = "disable";
					if (enabled) command = "enable";
					placementInteractions.drop(signSpace, command);
				} catch (error) {
					// Ignore non-initialized droppable elements.
				}
			}
			signSpace?.classList.toggle("sign-space-disabled", !enabled);
		});
	}

	highlightLiveStep(stepNumber) {
		const parsedStepNumber = parseInt(stepNumber, 10);
		if (!Number.isFinite(parsedStepNumber)) {
			return;
		}
		this.resetLiveStepHighlight();
		const liveStep = document.getElementById("liveStep-" + parsedStepNumber);
		if (liveStep != null) {
			liveStep.querySelectorAll(".es-step-vertical-content").forEach(element => element.classList.add("es-step-vertical-content-hover"));
		}
	}

	resetLiveStepHighlight() {
		document.querySelectorAll("[id^='liveStep-'] .es-step-vertical-content").forEach(element => element.classList.remove("es-step-vertical-content-hover"));
	}

	destroy() {
		document.querySelectorAll(".es-sign-space").forEach(element => {
			const signSpace = element;
			this.listeners.get(signSpace)?.abort();
			try {
				if (signSpace.classList.contains("es-placement-droppable")) {
					placementInteractions.drop(signSpace, "destroy");
				}
			} catch (error) {
				// Ignore partially initialized droppable widgets.
			}
		});
	}

	isSpotParamAlreadyUsed(signParams) {
		const spotId = this.options.findSpotIdForSignParams(signParams);
		return spotId != null && signParams?.ready === true;
	}

	isSpotFromPreviousStep(signParams) {
		const spotId = this.options.findSpotIdForSignParams(signParams);
		if (spotId == null) {
			return false;
		}
		const spotStep = parseInt(signParams?.stepNumber, 10);
		const currentStep = parseInt(this.options.getCurrentStepNumber(), 10);
		return Number.isFinite(spotStep)
			&& Number.isFinite(currentStep)
			&& spotStep < currentStep;
	}

	shouldHideSpotSignSpace(signParams) {
		return this.isSpotFromPreviousStep(signParams)
			|| (!this.options.isManager() && this.isSpotParamAlreadyUsed(signParams));
	}
}
