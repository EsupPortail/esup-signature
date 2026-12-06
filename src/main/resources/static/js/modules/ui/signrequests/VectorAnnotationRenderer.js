const namespace = 'http://www.w3.org/2000/svg';
const heights = new Map([[-1, 205], [-2, 300], [-3, 300]]);

function element(name, attributes) {
    const node = document.createElementNS(namespace, name);
    for (const [key, value] of Object.entries(attributes)) node.setAttribute(key, value);
    return node;
}

export function annotationStrokeLimits(imageNumber, width, height) {
    const innerWidth = Math.max(0, width - 4);
    const innerHeight = Math.max(0, height - 4);
    // Keep the expansion below half the original contour thickness. Beyond this
    // point Flaticon corners merge even while their bounding box still fits.
    const iconHeight = heights.get(imageNumber);
    let maximum = 37.5 * Math.min(innerWidth / 312.5, innerHeight / (iconHeight + 12.5));
    maximum = Math.min(64, maximum);
    if (imageNumber === -4) maximum = Math.min(64, innerWidth / 2, innerHeight);
    return {minimum: Math.min(0.25, maximum), maximum};
}

export function annotationStrokeWidth(imageNumber, width, height, strokeWidth) {
    const limits = annotationStrokeLimits(imageNumber, width, height);
    let value = strokeWidth;
    if (!Number.isFinite(value) || value <= 0) {
        value = 2;
        if (imageNumber !== -4) {
            value = 25 * Math.min(Math.max(0, width - 4) / 300, Math.max(0, height - 4) / heights.get(imageNumber));
        }
    }
    return Math.max(limits.minimum, Math.min(value, limits.maximum));
}

export function renderVectorAnnotation(svg, imageNumber, width, height, strokeWidth) {
    svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
    const href = `/images/icons/vector-annotations.svg?version=@resource.version@#es-vector-annotation-${imageNumber}`;
    const thickness = annotationStrokeWidth(imageNumber, width, height, strokeWidth);
    const availableWidth = Math.max(0, width - 4);
    const availableHeight = Math.max(0, height - 4);
    svg.replaceChildren();
    if (availableWidth <= 0 || availableHeight <= 0) return;
    if (imageNumber === -4) {
        // Stretch only the flat middle of the Flaticon minus; keep both original caps.
        const scale = thickness / 26;
        const left = 13 * scale;
        const right = 12 * scale;
        const middle = Math.max(0, availableWidth - left - right);
        for (const slice of [
            {x: 2, width: left, start: 0, span: 13},
            {x: 2 + left, width: middle, start: 13, span: 275},
            {x: 2 + left + middle, width: right, start: 288, span: 12}
        ]) {
            const viewport = element('svg', {x: slice.x, y: (height - thickness) / 2,
                width: slice.width, height: thickness, viewBox: `${slice.start} 0 ${slice.span} 26`,
                preserveAspectRatio: 'none', overflow: 'hidden'});
            viewport.append(element('use', {href, width: 300, height: 26}));
            svg.append(viewport);
        }
        return;
    }
    const iconHeight = heights.get(imageNumber);
    let scale = Math.min(availableWidth / 300, availableHeight / iconHeight);
    let stroke = 0;
    if (Number.isFinite(strokeWidth) && strokeWidth > 0) {
        scale = Math.min((availableWidth - thickness) / 275, (availableHeight - thickness) / (iconHeight - 25));
        stroke = thickness / scale - 25;
    }
    const attributes = {href, x: (width - 300 * scale) / 2, y: (height - iconHeight * scale) / 2,
        width: 300 * scale, height: iconHeight * scale};
    const shape = element('use', attributes);
    let output = shape;
    if (stroke > 0) {
        shape.setAttribute('stroke', '#000');
        shape.setAttribute('stroke-width', stroke);
        shape.setAttribute('stroke-linejoin', 'round');
    } else if (stroke < 0) {
        // Erode the filled contour through a transparent mask, rather than painting white.
        const definitions = element('defs', {});
        const mask = element('mask', {id: `${svg.id}-stroke-mask`, maskUnits: 'userSpaceOnUse',
            x: 0, y: 0, width, height});
        mask.append(element('use', {...attributes, fill: '#fff', stroke: '#000',
            'stroke-width': -stroke, 'stroke-linejoin': 'round'}));
        definitions.append(mask);
        svg.append(definitions);
        // A mask on <use> would inherit its x/y translation a second time.
        output = element('g', {mask: `url(#${mask.id})`});
        output.append(shape);
    }
    svg.append(output);
}
