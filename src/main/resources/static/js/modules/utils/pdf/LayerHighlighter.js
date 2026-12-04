/**
 * LayerHighlighter - Met en évidence les annotations par calque OCG avec un voile ajouré
 * Utilise les métadonnées d'annotation pour matcher avec le calque
 */

class LayerHighlighter {
    constructor(viewer) {
        this.viewer = viewer;
        this.highlightGeneration = 0;
        this.highlightedLayers = new Set();
        this.highlightedAnnotationIds = new Map();
        this.backdropOpacity = 0.5;
    }

    /**
     * Récupérer les annotation IDs d'un calque spécifique
     * Utilise la référence OCG exposée par PDF.js, puis les métadonnées historiques
     */
    async getAnnotationIdsForLayer(pageNum, targetGroupId, targetLayerName) {
        if (!this.viewer.pdfDoc) {
            console.error('PDF non chargé');
            return [];
        }

        try {
            const page = await this.viewer.pdfDoc.getPage(pageNum);
            const annotations = await page.getAnnotations();

            const matchingAnnotationIds = [];

            for (const annotation of annotations) {
                const annotationId = annotation.id;
                const annotationLayerIds = this.viewer.layerController.extractAnnotationLayerIds(annotation);
                const optionalContentIds = [
                    annotation.oc?.id,
                    ...(Array.isArray(annotation.oc?.ids) ? annotation.oc.ids : [])
                ].filter(Boolean).map(String);
                if (optionalContentIds.includes(String(targetGroupId))
                        || annotationLayerIds.includes(targetLayerName)) {
                    matchingAnnotationIds.push(annotationId);
                }
            }

            return matchingAnnotationIds;

        } catch (err) {
            console.error(`Erreur page ${pageNum}:`, err);
            return [];
        }
    }

    /**
     * Highlight un calque
     */
    async highlightLayer(groupId) {
        const generation = this.highlightGeneration;
        const config = await this.viewer.optionalContentConfigPromise;
        if (!config) {
            console.error('Aucun calque disponible');
            return;
        }

        // Trouver le groupe
        let groupName = null;
        for (const [id, group] of config) {
            if (id === groupId) {
                groupName = group.name;
                break;
            }
        }

        if (!groupName) {
            console.error(`Groupe ${groupId} non trouvé`);
            return;
        }

        this.highlightedLayers.add(groupId);

        // Récupérer les annotations de ce calque pour chaque page
        const allAnnotationIds = [];
        for (let pageNum = 1; pageNum <= this.viewer.numPages; pageNum++) {
            const pageAnnotationIds = await this.getAnnotationIdsForLayer(pageNum, groupId, groupName);
            allAnnotationIds.push(...pageAnnotationIds);
        }

        if (generation !== this.highlightGeneration || allAnnotationIds.length === 0 || !this.highlightedLayers.has(groupId)) {
            return;
        }

        // Highlight dans le DOM
        this._highlightAnnotationsInDOM(groupId, allAnnotationIds);
    }

    /**
     * Assombrir les pages sauf les zones des annotations sélectionnées.
     * Les ouvertures préservent aussi les apparences dessinées dans le canvas PDF.
     */
    _highlightAnnotationsInDOM(groupId, annotationIds) {
        this.highlightedAnnotationIds.set(groupId, annotationIds);
        this.viewer.pdfDiv.querySelectorAll('.es-pdf-page').forEach(page => {
            this.updatePageBackdrop(page);
        });
    }

    updatePageBackdrop(page) {
        const previousBackdrops = Array.from(page.querySelectorAll('.es-layer-backdrop'));
        const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
        let initialOpacity = 0;
        for (const backdrop of previousBackdrops) {
            initialOpacity = Math.max(initialOpacity, Number(getComputedStyle(backdrop).opacity));
            if (this.highlightedAnnotationIds.size === 0 && !reducedMotion) {
                if (backdrop.dataset.fading !== 'true') {
                    backdrop.dataset.fading = 'true';
                    const animation = backdrop.animate([{opacity: initialOpacity}, {opacity: 0}],
                        {duration: 160, easing: 'ease-out', fill: 'forwards'});
                    animation.onfinish = () => backdrop.remove();
                }
            } else {
                backdrop.remove();
            }
        }
        if (this.highlightedAnnotationIds.size === 0) {
            return;
        }
        const pageDiv = page.querySelector('.page');
        const annotationLayer = page.querySelector('.annotationLayer');
        if (!pageDiv || !annotationLayer) {
            return;
        }
        const pageRect = pageDiv.getBoundingClientRect();
        if (!pageRect.width || !pageRect.height) {
            return;
        }

        const namespace = 'http://www.w3.org/2000/svg';
        const backdrop = document.createElementNS(namespace, 'svg');
        backdrop.id = `es-id-layer-backdrop-${page.id}`;
        backdrop.classList.add('es-layer-backdrop');
        backdrop.setAttribute('viewBox', '0 0 1 1');
        backdrop.setAttribute('preserveAspectRatio', 'none');
        backdrop.setAttribute('aria-hidden', 'true');
        Object.assign(backdrop.style, {
            position: 'absolute', inset: '0', width: '100%', height: '100%',
            pointerEvents: 'none', zIndex: '5'
        });

        const mask = document.createElementNS(namespace, 'mask');
        mask.id = `${backdrop.id}-mask`;
        mask.setAttribute('maskUnits', 'userSpaceOnUse');
        mask.setAttribute('x', '0');
        mask.setAttribute('y', '0');
        mask.setAttribute('width', '1');
        mask.setAttribute('height', '1');
        const createRect = (x, y, width, height, fill) => {
            const rect = document.createElementNS(namespace, 'rect');
            for (const [name, value] of Object.entries({x, y, width, height, fill})) {
                rect.setAttribute(name, value);
            }
            return rect;
        };
        mask.appendChild(createRect(0, 0, 1, 1, 'white'));
        const annotationIds = new Set([...this.highlightedAnnotationIds.values()].flat());
        annotationLayer.querySelectorAll('section[data-annotation-id]').forEach(section => {
            if (!annotationIds.has(section.dataset.annotationId) || section.hidden) {
                return;
            }
            const rect = section.getBoundingClientRect();
            mask.appendChild(createRect(
                (rect.left - pageRect.left) / pageRect.width,
                (rect.top - pageRect.top) / pageRect.height,
                rect.width / pageRect.width, rect.height / pageRect.height, 'black'
            ));
        });
        const defs = document.createElementNS(namespace, 'defs');
        defs.appendChild(mask);
        backdrop.appendChild(defs);
        const shade = createRect(0, 0, 1, 1, 'black');
        shade.setAttribute('fill-opacity', this.backdropOpacity);
        shade.setAttribute('mask', `url(#${mask.id})`);
        backdrop.appendChild(shade);
        pageDiv.appendChild(backdrop);
        if (!reducedMotion) {
            backdrop.animate([{opacity: initialOpacity}, {opacity: 1}], {duration: 160, easing: 'ease-out'});
        }
    }

    /**
     * Supprimer le voile ou rétablir les ouvertures des calques encore sélectionnés.
     */
    removeHighlight(groupId = null) {
        if (groupId !== null) {
            this.highlightedLayers.delete(groupId);
            this.highlightedAnnotationIds.delete(groupId);
        } else {
            this.highlightedLayers.clear();
            this.highlightedAnnotationIds.clear();
        }
        this.viewer.pdfDiv.querySelectorAll('.es-pdf-page').forEach(page => {
            this.updatePageBackdrop(page);
        });
    }

    clearHighlights() {
        this.highlightGeneration++;
        this.removeHighlight();
    }

}

export { LayerHighlighter };
