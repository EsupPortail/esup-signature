let documentOverlayZIndex = 1027;

export function bringDocumentOverlayToFront(element) {
    element.style.setProperty('--es-document-overlay-z-index', ++documentOverlayZIndex);
}
