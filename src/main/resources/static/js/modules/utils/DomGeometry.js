// Layout measurements deliberately exclude ancestor transforms (PDF zoom).
export function layoutSize(element, dimension, outer = false) {
    if (element == null) return 0;
    const style = getComputedStyle(element);
    let sides = ['Left', 'Right'];
    if (dimension === 'height') sides = ['Top', 'Bottom'];
    const padding = sides.reduce((sum, side) => sum + (parseFloat(style['padding' + side]) || 0), 0);
    const border = sides.reduce((sum, side) => sum + (parseFloat(style['border' + side + 'Width']) || 0), 0);
    let size = parseFloat(style[dimension]);
    if (!Number.isFinite(size)) {
        if (dimension === 'width') size = element.offsetWidth;
        else size = element.offsetHeight;
        if (!outer) size -= padding + border;
    } else if (outer && style.boxSizing !== 'border-box') size += padding + border;
    else if (!outer && style.boxSizing === 'border-box') size -= padding + border;
    return size;
}

export function layoutPosition(element) {
    if (element == null) return {left: 0, top: 0};
    const style = getComputedStyle(element);
    return {
        left: element.offsetLeft - (parseFloat(style.marginLeft) || 0),
        top: element.offsetTop - (parseFloat(style.marginTop) || 0)
    };
}

export function setStyles(element, styles) {
    if (element == null) return;
    for (const [name, value] of Object.entries(styles)) {
        const property = name.replace(/-([a-z])/g, (_, letter) => letter.toUpperCase());
        let cssValue = value;
        if (typeof value === 'number' && !['opacity', 'zIndex', 'lineHeight', 'fontWeight', 'order', 'flexGrow', 'flexShrink'].includes(property)) {
            cssValue = value + 'px';
        }
        element.style[property] = cssValue;
    }
}

// Retain inline layout (notably flex) when temporarily hiding workspace controls.
const visibleDisplays = new WeakMap();

export function setVisible(element, visible) {
    if (element == null) return;
    if (!visible) {
        if (element.style.display !== 'none') visibleDisplays.set(element, element.style.display);
        element.style.display = 'none';
        return;
    }
    if (element.style.display === 'none') element.style.display = visibleDisplays.get(element) ?? '';
    if (getComputedStyle(element).display === 'none') element.style.display = 'revert';
}
