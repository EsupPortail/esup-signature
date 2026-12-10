import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';

for (const kind of ['form', 'workflow']) {
    test(`${kind} navigation follows scrolling, including the last section`, () => {
        const listeners = {};
        let click;
        let resize;
        const container = {
            scrollTop: 0, clientTop: 0, clientHeight: 300, scrollHeight: 700,
            getBoundingClientRect: () => ({top: 100}),
            addEventListener: (event, listener) => { listeners[event] = listener; }
        };
        const sections = [0, 300, 600].map(top => ({
            getBoundingClientRect: () => ({top: 100 + top - container.scrollTop})
        }));
        const buttons = sections.map((section, index) => ({
            classes: new Set(), attributes: {},
            getAttribute: () => `section-${index}`,
            setAttribute(name, value) { this.attributes[name] = value; },
            removeAttribute(name) { delete this.attributes[name]; }
        }));
        buttons.forEach(button => {
            button.classList = {toggle: (name, selected) => {
                if (selected) {
                    button.classes.add(name);
                } else {
                    button.classes.delete(name);
                }
            }};
        });
        const elements = {
            [`es-id-${kind}-update-content`]: container,
            [`es-id-${kind}-update-navigation-card`]: {
                querySelectorAll: () => buttons,
                contains: target => buttons.includes(target),
                addEventListener: (event, listener) => { click = listener; }
            }
        };
        sections.forEach((section, index) => { elements[`section-${index}`] = section; });
        const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/SectionNavigation.js', import.meta.url), 'utf8');
        const context = {
            document: {getElementById: id => elements[id]},
            window: {addEventListener: (event, listener) => { resize = listener; }}
        };
        runInNewContext(source.replace('export function', 'function'), context);
        context.trackSectionNavigation(`es-id-${kind}-update-content`, `es-id-${kind}-update-navigation-card`, 'data-section');
        const assertActive = index => {
            assert.deepEqual(buttons.map(button => button.classes.has('bg-secondary-subtle')), buttons.map((button, i) => i === index));
            assert.ok(buttons.every(button => !button.classes.has('active')));
            assert.equal(buttons[index].attributes['aria-current'], 'location');
            assert.equal(buttons.filter(button => button.attributes['aria-current']).length, 1);
        };
        assertActive(0);
        container.scrollTop = 320;
        listeners.scroll();
        assertActive(1);
        container.scrollTop = 400;
        listeners.scroll();
        assertActive(2);
        container.scrollTop = 0;
        listeners.scroll();
        assertActive(0);
        container.scrollTop = 320;
        resize();
        assertActive(1);

        // The middle section and last section share the same clamped scroll destination.
        click({target: {closest: () => buttons[1]}});
        container.scrollTop = 400;
        listeners.scroll();
        assertActive(1);
        // Clicking again at the bottom must work even when no scroll event occurs.
        click({target: {closest: () => buttons[2]}});
        assertActive(2);
        click({target: {closest: () => buttons[1]}});
        assertActive(1);
        listeners.pointerdown({target: buttons[1]});
        assertActive(1);
        for (const gesture of [
            () => listeners.wheel(),
            () => listeners.touchstart(),
            () => listeners.keydown({key: 'PageDown'}),
            () => listeners.pointerdown({target: container})
        ]) {
            click({target: {closest: () => buttons[1]}});
            assertActive(1);
            gesture();
            assertActive(2);
        }
    });
}
