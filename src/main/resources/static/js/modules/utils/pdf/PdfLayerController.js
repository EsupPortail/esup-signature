export class PdfLayerController {

    constructor(viewer) {
        this.viewer = viewer;
        this.highlightGeneration = 0;
        this.observedAnnotationLayers = new WeakSet();
        this.localAnnotationCleanups = new WeakMap();
        this.recipientHighlightCounts = new WeakMap();
    }

    async applyLinkAnnotationsVisibility() {
        if (!this.viewer.pdfDoc) {
            return;
        }
        const config = await Promise.resolve(this.viewer._optionalContentConfigPromise);
        if (!config) {
            return;
        }

        const visibleLayerNames = new Set();
        for (const [id, group] of config) {
            if (group?.visible) {
                visibleLayerNames.add(group.name);
            }
        }

        const tasks = [];
        for (let pageNum = 1; pageNum <= this.viewer.numPages; pageNum++) {
            tasks.push(this.applyLinkAnnotationsVisibilityForPage(pageNum, visibleLayerNames));
        }
        await Promise.all(tasks);
    }

    async applyLinkAnnotationsVisibilityForPage(pageNum, visibleLayerNames) {
        const pageContainer = document.getElementById(`es-id-page_${pageNum}`);
        if (!pageContainer) {
            return;
        }
        const annotationLayer = pageContainer.querySelector('.annotationLayer');
        if (!annotationLayer) {
            return;
        }
        this.setupMetadataPopupFormatting(annotationLayer);

        if (visibleLayerNames == null) {
            const config = await Promise.resolve(this.viewer._optionalContentConfigPromise);
            if (!config) {
                return;
            }
            visibleLayerNames = new Set();
            for (const [id, group] of config) {
                if (group?.visible) {
                    visibleLayerNames.add(group.name);
                }
            }
        }

        const page = await this.viewer.pdfDoc.getPage(pageNum);
        const annotations = await page.getAnnotations();
        const annotationsById = new Map();
        annotations.forEach(annotation => {
            if (annotation?.id != null) {
                annotationsById.set(String(annotation.id), annotation);
            }
        });

        annotationLayer.querySelectorAll('section[data-annotation-id]:not(.popupAnnotation)').forEach(section => {
            const annotation = annotationsById.get(String(section.dataset.annotationId));
            if (!annotation) {
                if (section.classList.contains('linkAnnotation')) {
                    section.style.removeProperty('display');
                }
                return;
            }

            if (section.classList.contains('linkAnnotation')) {
                this.setupLocalSignatureLink(section, annotation);
            } else {
                this.setupLocalAnnotationHighlight(section, annotation);
            }

            const layerIds = this.extractAnnotationLayerIds(annotation);
            if (!layerIds.length) {
                if (section.classList.contains('linkAnnotation')) {
                    section.style.removeProperty('display');
                }
                return;
            }

            const shouldDisplay = layerIds.some(layerId => visibleLayerNames.has(layerId));
            if (!shouldDisplay && section.dataset.esLocalSignature === 'true') {
                const link = section.querySelector('a');
                bootstrap.Popover.getInstance(link)?.hide();
            } else if (!shouldDisplay) {
                this.localAnnotationCleanups.get(section)?.();
            }
            section.style.display = shouldDisplay ? '' : 'none';
        });
    }

    extractAnnotationLayerIds(annotation) {
        const layerIds = new Set();
        if (!annotation) {
            return [];
        }

        [annotation.annotationName, annotation.name, annotation.ocgName, annotation.layerName].forEach(value => {
            if (typeof value === 'string' && value.trim()) {
                layerIds.add(value.trim());
            }
        });

        [annotation.contents, annotation.contentsObj?.str, annotation.title].forEach(value => {
            if (typeof value !== 'string' || !value.trim()) {
                return;
            }
            try {
                const parsed = JSON.parse(value);
                if (parsed?.layer_id) {
                    layerIds.add(String(parsed.layer_id).trim());
                }
            } catch (e) {
                const match = value.match(/"layer_id"\s*:\s*"([^"]+)"/);
                if (match?.[1]) {
                    layerIds.add(match[1].trim());
                }
            }
        });

        return Array.from(layerIds);
    }

    isLocalSignature(metadata, href, issuer) {
        if (!issuer || !metadata) {
            return false;
        }
        try {
            const local = new URL(issuer);
            const control = new URL(href);
            const signatureIssuer = new URL(metadata.issuer || metadata.control);
            const basePath = local.pathname.replace(/\/$/, '');
            return signatureIssuer.origin === local.origin
                && (!metadata.issuer || signatureIssuer.pathname.replace(/\/$/, '') === basePath)
                && control.origin === local.origin
                && control.pathname.startsWith(`${basePath}/public/control/`);
        } catch (e) {
            return false;
        }
    }

    setupLocalSignatureLink(section, annotation) {
        if (section.dataset.esLocalSignature === 'true') {
            return;
        }
        const link = section.querySelector('a[href]');
        const metadata = this.parseApplicationMetadata(annotation.contentsObj?.str)
            || this.parseApplicationMetadata(annotation.contents);
        if (!link || !this.isLocalSignature(metadata, link.href, document.body.dataset.esupSignatureIssuer)) {
            return;
        }
        section.dataset.esLocalSignature = 'true';
        section.dataset.esLocalAnnotation = 'true';
        const signature = Array.from(document.querySelectorAll('#es-id-details-signatures [data-signature-id]'))
            .find(card => metadata.proof_id && card.dataset.signatureId === metadata.proof_id);
        const highlight = this.createRecipientHighlight(metadata);
        const content = signature ? signature.querySelector('.card-body').cloneNode(true)
            : this.createMetadataList(metadata);
        content.querySelectorAll('[id]').forEach(element => element.removeAttribute('id'));
        content.querySelectorAll('.flex-md-row').forEach(element => {
            element.classList.remove('flex-md-row', 'align-items-md-center');
        });
        // The control URL is already represented by the information shown here.
        content.querySelectorAll('a').forEach(anchor => anchor.replaceWith(anchor.textContent));
        // PDF.js sets the control URL as the link title; Bootstrap would use it as the header.
        link.removeAttribute('title');
        link.removeAttribute('data-bs-original-title');
        const popover = new bootstrap.Popover(link, {
            trigger: 'hover focus',
            placement: 'auto',
            container: 'body',
            customClass: 'es-signature-popover',
            html: true,
            content
        });
        link.addEventListener('click', event => {
            event.preventDefault();
            event.stopImmediatePropagation();
            popover.show();
        }, true);
        link.removeAttribute('href');
        link.removeAttribute('target');
        link.setAttribute('role', 'button');
        link.tabIndex = 0;
        link.addEventListener('keydown', event => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                popover.show();
            } else if (event.key === 'Escape') {
                popover.hide();
            }
        });
        link.addEventListener('shown.bs.popover', () => highlight(true));
        link.addEventListener('hidden.bs.popover', () => highlight(false));
        this.localAnnotationCleanups.set(section, () => {
            highlight(false);
            popover.dispose();
        });
    }

    createRecipientHighlight(metadata) {
        const recipients = Array.from(document.querySelectorAll('.recipient-name, .es-recipient-status')).filter(recipient => {
            if (metadata.proof_id && recipient.dataset.signatureId === metadata.proof_id) {
                return true;
            }
            const recipientLayer = recipient.closest('[data-layer-id]')?.dataset.layerId;
            const actionRecipients = metadata.layer_id?.match(/_recipients_([0-9-]*)_action_/);
            if (actionRecipients) {
                const recipientId = recipient.closest('.es-recipient-layer')?.dataset.recipientId;
                return this.extractStableLayerStepId(recipientLayer) === this.extractStableLayerStepId(metadata.layer_id)
                    && actionRecipients[1].split('-').includes(String(recipientId));
            }
            const stepId = this.extractStableLayerStepId(metadata.layer_id);
            return metadata.email && recipient.dataset.recipientEmail === metadata.email
                && (recipientLayer === metadata.layer_id
                    || (stepId != null && this.extractStableLayerStepId(recipientLayer) === stepId));
        });
        let highlighted = false;
        return active => {
            if (highlighted === active) {
                return;
            }
            highlighted = active;
            recipients.forEach(recipient => {
                const count = (this.recipientHighlightCounts.get(recipient) || 0) + (active ? 1 : -1);
                this.recipientHighlightCounts.set(recipient, count);
                recipient.parentNode.classList.toggle('bg-light', count === 0);
                recipient.parentNode.classList.toggle('bg-primary-subtle', count > 0);
            });
        };
    }

    setupLocalAnnotationHighlight(section, annotation) {
        if (section.dataset.esLocalAnnotation === 'true') {
            return;
        }
        const metadata = this.parseApplicationMetadata(annotation.contentsObj?.str)
            || this.parseApplicationMetadata(annotation.contents);
        if (!this.isLocalSignature(metadata, metadata?.control, document.body.dataset.esupSignatureIssuer)) {
            return;
        }
        section.dataset.esLocalAnnotation = 'true';
        const highlight = this.createRecipientHighlight(metadata);
        section.addEventListener('mouseenter', () => highlight(true));
        section.addEventListener('mouseleave', () => highlight(false));
        section.addEventListener('focusin', () => highlight(true));
        section.addEventListener('focusout', () => highlight(false));
        this.localAnnotationCleanups.set(section, () => highlight(false));
    }

    disposeLocalAnnotationInteractions(container) {
        container.querySelectorAll('[data-es-local-annotation]').forEach(section => {
            this.localAnnotationCleanups.get(section)?.();
            this.localAnnotationCleanups.delete(section);
        });
    }

    setupMetadataPopupFormatting(annotationLayer) {
        this.formatApplicationMetadataPopups(annotationLayer);
        if (this.observedAnnotationLayers.has(annotationLayer)) {
            return;
        }
        this.observedAnnotationLayers.add(annotationLayer);
        const observer = new MutationObserver(() => this.formatApplicationMetadataPopups(annotationLayer));
        observer.observe(annotationLayer, {
            childList: true,
            subtree: true
        });
    }

    formatApplicationMetadataPopups(annotationLayer) {
        annotationLayer.querySelectorAll('.popupContent').forEach(popupContent => {
            if (popupContent.dataset.esMetadataFormatted === 'true') {
                return;
            }
            const metadata = this.parseApplicationMetadata(popupContent.textContent);
            if (!metadata) {
                return;
            }
            popupContent.replaceChildren(this.createMetadataList(metadata));
            popupContent.classList.add('es-metadata-popup-content');
            popupContent.dataset.esMetadataFormatted = 'true';
        });
    }

    parseApplicationMetadata(content) {
        if (typeof content !== 'string' || !content.trim()) {
            return null;
        }
        try {
            const metadata = JSON.parse(content.replace(/\u00a0/g, ' ').trim());
            if (metadata?.type !== 'Signature calligraphique'
                    || typeof metadata.control !== 'string'
                    || typeof metadata.layer_id !== 'string') {
                return null;
            }
            return metadata;
        } catch (e) {
            return null;
        }
    }

    createMetadataList(metadata) {
        const labels = [
            ['type', 'Type'],
            ['person', 'Personne'],
            ['date', 'Date'],
            ['depuis', 'Depuis'],
            ['control', 'Contrôle'],
            ['layer_id', 'Calque']
        ];
        const list = document.createElement('dl');
        list.className = 'es-metadata-popup-list';
        labels.forEach(([key, label]) => {
            const rawValue = metadata[key];
            if (rawValue == null || rawValue === '') {
                return;
            }
            const term = document.createElement('dt');
            term.textContent = label;
            const value = document.createElement('dd');
            if (key === 'control') {
                const link = document.createElement('a');
                link.href = rawValue;
                link.target = '_blank';
                link.rel = 'noopener noreferrer';
                link.textContent = rawValue;
                value.append(link);
            } else {
                value.textContent = rawValue;
            }
            list.append(term, value);
        });
        return list;
    }

    isApplicationLayerName(layerName) {
        if (typeof layerName !== 'string' || !layerName.trim()) {
            return false;
        }
        return /^layer_\d+(_recipients_[0-9-]*_action_[0-9a-f-]+)?$/.test(layerName)
            || /^sign_\d+_.+/.test(layerName)
            || /^SignStep_\d+_.+/.test(layerName);
    }

    getApplicationLayers(config) {
        const layers = [];
        if (!config) {
            return layers;
        }
        for (const [id, group] of config) {
            if (group?.name && this.isApplicationLayerName(group.name)) {
                layers.push({ id, name: group.name, visible: group.visible });
            }
        }
        return layers;
    }

    resolveLayerName(stepNumber, requestedLayerName, layers) {
        if (requestedLayerName) {
            const exactMatch = layers.find(group => group.name === requestedLayerName);
            if (exactMatch) {
                return exactMatch.name;
            }
            const requestedLayerId = Number.parseInt(String(requestedLayerName).replace('layer_', ''), 10);
            if (!Number.isNaN(requestedLayerId)) {
                const compatibleMatch = layers.find(group => {
                    const liveWorkflowStepId = this.extractStableLayerStepId(group.name);
                    return liveWorkflowStepId === requestedLayerId;
                });
                if (compatibleMatch) {
                    return compatibleMatch.name;
                }
            }

            return null;
        }
        return layers[stepNumber - 1]?.name || null;
    }

    extractStableLayerStepId(layerName) {
        if (typeof layerName !== 'string') {
            return null;
        }
        let match = layerName.match(/^layer_(\d+)(?:_recipients_|$)/);
        if (match) {
            return Number.parseInt(match[1], 10);
        }
        match = layerName.match(/^sign_(\d+)_/);
        if (match) {
            return Number.parseInt(match[1], 10);
        }
        return null;
    }

    resolveLayerNames(stepNumber, requestedLayerName, layers, recipientId = null) {
        const stepId = this.extractStableLayerStepId(requestedLayerName);
        if (stepId == null) {
            const name = this.resolveLayerName(stepNumber, requestedLayerName, layers);
            return layers.filter(group => group.name === name).map(group => group.name);
        }
        // An action requested by its exact name must remain individually selectable.
        if (requestedLayerName.includes('_action_') && recipientId == null) {
            return layers.filter(group => group.name === requestedLayerName).map(group => group.name);
        }
        return layers.filter(group => {
            if (this.extractStableLayerStepId(group.name) !== stepId) {
                return false;
            }
            const recipients = group.name.match(/_recipients_([0-9-]*)_action_/);
            if (recipientId != null && recipients) {
                return recipients[1].split('-').includes(String(recipientId));
            }
            return true;
        }).map(group => group.name);
    }

    async showLayerByStep(stepNumber, solo, layerName = null) {
        if (!this.viewer.pdfDoc) {
            return;
        }
        try {
            const config = await this.viewer.pdfDoc.getOptionalContentConfig().catch(e => {
                console.error("Error getting optional content config: " + e);
                return null;
            });
            if (!config) {
                return;
            }
            const allGroups = this.getApplicationLayers(config);
            const selectedNames = this.resolveLayerNames(stepNumber, layerName, allGroups);
            const resolvedLayerName = layerName || selectedNames[0];
            if (!selectedNames.length && stepNumber !== 0) {
                console.warn(`showLayerByStep: layer introuvable pour step=${stepNumber}, layerName=${layerName}`);
                return;
            }
            if(solo) {
                allGroups.forEach((group) => {
                    const shouldBeVisible = selectedNames.includes(group.name);
                    config.setVisibility(group.id, shouldBeVisible);
                });
            } else {
                allGroups.forEach((group) => {
                    const selectedGroupIndex = allGroups.reduce((last, candidate, index) => {
                        if (selectedNames.includes(candidate.name)) {
                            return index;
                        }
                        return last;
                    }, -1);
                    const currentGroupIndex = allGroups.findIndex(candidate => candidate.name === group.name);
                    const shouldBeVisible = stepNumber === 0 ? false : (selectedGroupIndex >= 0 && currentGroupIndex <= selectedGroupIndex);
                    config.setVisibility(group.id, shouldBeVisible);
                });
            }
            this.viewer.optionalContentConfigPromise = Promise.resolve(config);
            this.viewer._activeLayerView = { stepNumber, solo, layerId: resolvedLayerName };
            this.updateLayerButtonsState();
        } catch(err) {
            console.error('Erreur showLayerByStep:', err);
        }
    }

    updateLayerButtonsState() {
        const onClasses = ['active', 'bg-primary-subtle', 'text-primary', 'border', 'border-primary-subtle'];
        document.querySelectorAll('.display-layer-btn, .toggle-layer-btn').forEach(button => button.classList.remove(...onClasses));

        if (!this.viewer._activeLayerView) {
            return;
        }

        const selector = this.viewer._activeLayerView.solo
            ? `.toggle-layer-btn[data-layer-id="${this.viewer._activeLayerView.layerId}"]`
            : `.display-layer-btn[data-layer-id="${this.viewer._activeLayerView.layerId}"]`;

        document.querySelectorAll(selector).forEach(button => button.classList.add(...onClasses));
    }

    async showAllLayers() {
        if (!this.viewer.pdfDoc) {
            return;
        }
        try {
            const config = await this.viewer.pdfDoc.getOptionalContentConfig().catch(e => {
                console.error("Error getting optional content config: " + e);
                return null;
            });
            if (!config) {
                return;
            }
            for (const group of this.getApplicationLayers(config)) {
                config.setVisibility(group.id, true);
            }
            this.viewer.optionalContentConfigPromise = Promise.resolve(config);
            this.viewer._activeLayerView = null;
            this.updateLayerButtonsState();
        } catch(err) {
            console.error('Erreur showAllLayers:', err);
        }
    }

    async toggleLayerByStep(stepNumber, solo, layerId = null) {
        if (this.viewer._activeLayerView
            && this.viewer._activeLayerView.solo === solo
            && this.viewer._activeLayerView.layerId === (layerId || this.viewer._activeLayerView.layerId)) {
            await this.showAllLayers();
            return;
        }
        await this.showLayerByStep(stepNumber, solo, layerId);
    }

    async findSignatureLayer(proofId) {
        if (!proofId || !this.viewer.pdfDoc) {
            return null;
        }
        for (let pageNumber = 1; pageNumber <= this.viewer.numPages; pageNumber++) {
            const page = await this.viewer.pdfDoc.getPage(pageNumber);
            const annotations = await page.getAnnotations();
            for (const annotation of annotations) {
                for (const content of [annotation.contents, annotation.contentsObj?.str]) {
                    const metadata = this.parseApplicationMetadata(content);
                    if (metadata?.proof_id === proofId) {
                        return metadata.layer_id;
                    }
                }
            }
        }
        return null;
    }

    async highlightStep(stepNumber, layerId = null, recipientId = null) {
        const generation = ++this.highlightGeneration;
        if (!this.viewer.highlighter) {
            console.error('highlightStep: LayerHighlighter non initialisé');
            return;
        }

        try {
            const config = await Promise.resolve(this.viewer._optionalContentConfigPromise).catch(e => {
                console.error("Error resolving optionalContentConfigPromise: " + e);
                return null;
            });
            if (!config) {
                console.warn('highlightStep: Aucun calque disponible');
                return;
            }
            if (generation !== this.highlightGeneration) {
                return;
            }
            const allGroups = this.getApplicationLayers(config);

            const selectedNames = this.resolveLayerNames(stepNumber, layerId, allGroups, recipientId);
            this.viewer.highlighter.clearHighlights();
            for (const group of allGroups) {
                if (generation !== this.highlightGeneration) {
                    return;
                }
                if (selectedNames.includes(group.name)) {
                    await this.viewer.highlighter.highlightLayer(group.id);
                }
            }
        } catch(err) {
            console.error('highlightStep error:', err);
        }
    }

    clearHighlight() {
        this.highlightGeneration++;
        if (this.viewer.highlighter) {
            this.viewer.highlighter.clearHighlights();
        }
    }
}
