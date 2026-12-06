import NotificationCenter from "../NotificationCenter.js?version=@resource.version@";

export class PostitManager {

	static bindings = new WeakMap();
	static expandedPositions = new WeakMap();

	constructor(state, options = {}) {
		this.state = state;
		this.options = {
			postitSelector: options.postitSelector ?? ".es-postit-global",
			getComments: options.getComments ?? (() => [])
		};
		this.controllers = new Set();
	}

	shouldDisplayOnLoad(comments = this.options.getComments()) {
		if (Array.isArray(comments) && comments.length > 0) {
			return true;
		}
		return document.querySelector(this.options.postitSelector) != null;
	}

	bind() {
		for (const button of document.querySelectorAll(".postit-global-close, .postit-copy")) {
			const signal = this.bindElement(button);
			button.addEventListener("click", event => {
				if (button.matches(".postit-global-close")) {
					this.toggleCompactMode(button);
				} else {
					this.copyPostitText(event);
				}
			}, {signal});
		}
	}

	bindElement(element) {
		const previous = PostitManager.bindings.get(element);
		previous?.abort();
		this.controllers.delete(previous);
		const controller = new AbortController();
		PostitManager.bindings.set(element, controller);
		this.controllers.add(controller);
		return controller.signal;
	}

	applyVisibility(visible) {
		this.setVisibility(visible);
	}

	hideAll() {
		this.setVisibility(false);
	}

	showAll() {
		this.setVisibility(true);
		for (const postit of document.querySelectorAll(this.options.postitSelector)) {
			const signal = this.bindElement(postit);
			globalThis.placementInteractions?.drag(postit, {
				handle: ".es-postit-header",
				disabled: postit.classList.contains("es-postit-small")
			});
			postit.addEventListener("mousedown", () => {
				for (const element of document.querySelectorAll(this.options.postitSelector)) {
					element.style.zIndex = "1000";
					element.style.opacity = "0.9";
					if (element.id === postit.id) {
						element.style.zIndex = "1001";
						element.style.opacity = "1";
					}
				}
			}, {signal});
			globalThis.placementInteractions?.resize(postit, {
				aspectRatio: false,
				minWidth: 215,
				minHeight: 215,
				disabled: postit.classList.contains("es-postit-small")
			});
		}
	}

	toggleCompactMode(button) {
		PostitManager.toggleCompactMode(button, this.options.postitSelector);
	}

	static toggleCompactMode(button, postitSelector = ".es-postit-global") {
		const postit = button.closest(postitSelector);
		if (postit == null) return;
		const compact = !postit.classList.contains("es-postit-small");
		if (compact) {
			PostitManager.expandedPositions.set(postit, {left: postit.style.left, top: postit.style.top});
			const postits = Array.from(postit.parentElement.querySelectorAll(postitSelector));
			postits.sort((first, second) => {
				if (first.id === "postit-comment") return -1;
				if (second.id === "postit-comment") return 1;
				return first.id.localeCompare(second.id, undefined, {numeric: true});
			});
			const index = postits.indexOf(postit);
			postit.style.left = index * 10 + "px";
			postit.style.top = index * 40 + "px";
		} else {
			Object.assign(postit.style, PostitManager.expandedPositions.get(postit) ?? {});
			PostitManager.expandedPositions.delete(postit);
		}
		let command = "enable";
		let cursor = "";
		let label = button.dataset.collapseLabel;
		if (compact) {
			command = "disable";
			cursor = "default";
			label = button.dataset.expandLabel;
		}
		globalThis.placementInteractions?.drag(postit, command);
		globalThis.placementInteractions?.resize(postit, command);
		postit.classList.toggle("es-postit-small", compact);
		for (const header of postit.querySelectorAll(".es-postit-header")) header.style.cursor = cursor;
		button.setAttribute("aria-expanded", String(!compact));
		button.setAttribute("aria-label", label);
		button.title = label;
		for (const icon of button.querySelectorAll("i")) {
			icon.classList.toggle("fi-rr-minus", !compact);
			icon.classList.toggle("fi-rr-plus", compact);
		}
	}

	async copyPostitText(e) {
		const postitTextNode = e.currentTarget.closest(this.options.postitSelector)?.querySelector(".es-postitarea");
		let text = postitTextNode?.textContent ?? "";
		if (postitTextNode?.matches("textarea")) text = postitTextNode.value;
		try {
			if (navigator.clipboard && navigator.clipboard.writeText) {
				await navigator.clipboard.writeText(text);
				this.showSnackbarMessage("Texte copié dans le presse-papier");
			} else {
				this.copyWithFallback(text);
			}
		} catch (err) {
			console.warn("Erreur clipboard, utilisation du fallback :", err);
			this.copyWithFallback(text);
		}
	}

	showSnackbarMessage(message) {
		NotificationCenter.showSnackbar(message, "success");
	}

	setVisibility(visible) {
		for (const element of document.querySelectorAll(this.options.postitSelector)) {
			element.classList.toggle("d-none", !visible);
		}
	}

	copyWithFallback(text) {
		let tempTextarea = document.createElement("textarea");
		tempTextarea.value = text;
		document.body.appendChild(tempTextarea);
		tempTextarea.style.position = "absolute";
		tempTextarea.style.left = "-9999px";
		tempTextarea.select();
		tempTextarea.setSelectionRange(0, 99999);

		try {
			let success = document.execCommand("copy");
			this.showSnackbarMessage(success ? "Texte copié..." : "Échec de la copie");
		} catch (error) {
			console.error("Impossible de copier le texte :", error);
			this.showSnackbarMessage("Erreur : Impossible de copier le texte");
		}

		document.body.removeChild(tempTextarea);
	}

	destroy() {
		for (const controller of this.controllers) controller.abort();
		this.controllers.clear();
		for (const postit of document.querySelectorAll(this.options.postitSelector)) {
			globalThis.placementInteractions?.drag(postit, "destroy");
			globalThis.placementInteractions?.resize(postit, "destroy");
		}
	}

}
