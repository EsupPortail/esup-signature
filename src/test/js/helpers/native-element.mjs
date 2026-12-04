// Small DOM-shaped fixture for unit tests; browser tests exercise real layout.
export function nativeElement(properties = {}) {
    const attributes = new Map();
    const classes = new Set();
    const element = Object.assign(new EventTarget(), {
        id: '', style: {}, dataset: {},
        children: [],
        contains(element) { return element === this || this.children.includes(element); },
        querySelectorAll() { return []; },
        append(element) { this.children.push(element); },
        classList: {
            add(...names) { names.forEach(name => classes.add(name)); },
            remove(...names) { names.forEach(name => classes.delete(name)); },
            contains(name) { return classes.has(name); },
            toggle(name, force) {
                let enabled = force;
                if (enabled === undefined) enabled = !classes.has(name);
                if (enabled) classes.add(name);
                else classes.delete(name);
                return enabled;
            }
        },
        setAttribute(name, value) {
            if (name === 'id') this.id = String(value);
            else attributes.set(name, String(value));
        },
        getAttribute(name) {
            if (name === 'id') return this.id;
            return attributes.get(name) ?? null;
        },
        hasAttribute(name) { return this.getAttribute(name) !== null; },
        removeAttribute(name) { attributes.delete(name); },
        getBoundingClientRect() { return {top: 0, left: 0, width: 0, height: 0}; }
    }, properties);
    return element;
}

export function computedStyle(element) {
    const style = {boxSizing: 'content-box', ...element.style};
    style.getPropertyValue = name => style[name.replace(/-([a-z])/g, (_, letter) => letter.toUpperCase())] ?? '';
    return style;
}
