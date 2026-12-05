import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync} from 'node:fs';
import {homedir, tmpdir} from 'node:os';
import {join} from 'node:path';

const cache = join(homedir(), '.cache/ms-playwright');
let chromium = process.env.CHROMIUM_PATH;
if (!chromium && existsSync(cache)) {
    chromium = readdirSync(cache).filter(name => name.startsWith('chromium-'))
        .map(name => join(cache, name, 'chrome-linux64/chrome')).find(existsSync);
}
const resources = new URL('../../main/resources/static/', import.meta.url);
const manager = readFileSync(new URL('js/modules/utils/pdf/PdfFormManager.js', resources), 'utf8')
    .replace(/^import .*;$/gm, '').replace('export class ', 'class ');
const styles = [
    readFileSync('node_modules/bootstrap/dist/css/bootstrap.min.css', 'utf8'),
    readFileSync('node_modules/pdfjs-dist/legacy/web/pdf_viewer.css', 'utf8'),
    ...['colors.css', 'style.css', 'overrides.css'].map(name => readFileSync(new URL('css/' + name, resources), 'utf8'))
].join('\n');

for (const mode of ['form', 'disabled-form', 'outside-workflow']) {
    test(`PDF.js button appearances and interaction are preserved in ${mode}`, {skip: !chromium}, () => {
        const directory = mkdtempSync(join(tmpdir(), 'es-pdf-buttons-'));
        try {
            writeFileSync(join(directory, 'test.html'), `<style>${styles}</style>
                <div id="es-test-layer" class="annotationLayer" style="width:200px;height:200px;--scale-factor:3.2;--total-scale-factor:3.2">
                <section id="es-test-radio-section" data-annotation-id="radio" class="buttonWidgetAnnotation radioButton" style="width:32px;height:32px">
                    <canvas width="32" height="32" data-canvas-name="checked" class="annotationContent"></canvas>
                    <canvas width="32" height="32" data-canvas-name="unchecked" class="annotationContent"></canvas>
                    <input type="radio" tabindex="0" name="Situation" value="A" required checked>
                </section>
                <section id="es-test-second-radio-section" data-annotation-id="second-radio" class="buttonWidgetAnnotation radioButton" style="left:40px;width:32px;height:32px">
                    <canvas width="32" height="32" data-canvas-name="checked" class="annotationContent"></canvas>
                    <canvas width="32" height="32" data-canvas-name="unchecked" class="annotationContent"></canvas>
                    <input type="radio" tabindex="0" name="Situation" value="B" required>
                </section>
                <section id="es-test-checkbox-section" data-annotation-id="checkbox" class="buttonWidgetAnnotation checkBox" style="top:40px;width:32px;height:32px">
                    <canvas width="32" height="32" data-canvas-name="checked" class="annotationContent"></canvas>
                    <canvas width="32" height="32" data-canvas-name="unchecked" class="annotationContent"></canvas>
                    <input type="checkbox" tabindex="0" name="Agreement" required>
                </section></div><pre id="es-test-result"></pre>
                <script>${manager}
                (async () => {
                    const fields = [
                        {name:'Situation', type:'radio', defaultValue:'A', editable:true, required:true},
                        {name:'Agreement', type:'checkbox', defaultValue:'off', editable:true, required:true}
                    ];
                    const viewer = {dataFields: fields, disableAllFields: ${mode === 'disabled-form'}, fireEvent() {}, savedFields: new Map()};
                    if (${mode === 'outside-workflow'}) viewer.dataFields = [];
                    const manager = new PdfFormManager(viewer);
                    const items = [
                        {id:'radio', fieldName:'Situation', fieldType:'Btn', radioButton:true, buttonValue:'A', fieldValue:'A'},
                        {id:'second-radio', fieldName:'Situation', fieldType:'Btn', radioButton:true, buttonValue:'B', fieldValue:'A'},
                        {id:'checkbox', fieldName:'Agreement', fieldType:'Btn', checkBox:true, fieldValue:'Off'}
                    ];
                    await manager.renderPdfFormWithFields(items);
                    const result = [];
                    for (const section of document.querySelectorAll('section')) {
                        const input = section.querySelector('input');
                        const highlighted = getComputedStyle(section.querySelector('[data-canvas-name="checked"]')).filter !== 'none';
                        const before = input.checked;
                        const requiredOutlineWidth = getComputedStyle(input).outlineWidth;
                        input.click();
                        const after = input.checked;
                        input.focus();
                        const checkedCanvas = section.querySelector('[data-canvas-name="checked"]');
                        const uncheckedCanvas = section.querySelector('[data-canvas-name="unchecked"]');
                        const style = getComputedStyle(input);
                        result.push({
                            type: input.type, value: input.value, textClass: input.classList.contains('es-field-type-text'),
                            disabled: input.disabled, required: input.required, before, after, highlighted, requiredOutlineWidth,
                            focusedFilter: getComputedStyle(checkedCanvas).filter,
                            uncheckedFilter: getComputedStyle(uncheckedCanvas).filter,
                            nativeRadioFilter: getComputedStyle(section).getPropertyValue('--annotation-unfocused-field-filter').includes('pdfjsFillableField'),
                            checkedRadius: getComputedStyle(checkedCanvas).borderRadius,
                            uncheckedRadius: getComputedStyle(uncheckedCanvas).borderRadius,
                            checkedClip: getComputedStyle(checkedCanvas).clipPath,
                            uncheckedClip: getComputedStyle(uncheckedCanvas).clipPath,
                            checkedCanvas: getComputedStyle(checkedCanvas).display,
                            uncheckedCanvas: getComputedStyle(uncheckedCanvas).display,
                            outlineWidth: style.outlineWidth, background: style.backgroundColor,
                            focusShadow: style.boxShadow, focusOutline: style.outlineStyle, borderColor: style.borderColor
                        });
                    }
                    manager.saveValues(items);
                    manager.restoreValues(items);
                    const selected = [...document.querySelectorAll('input[type="radio"]:checked')].map(input => input.value);
                    const checkboxSection = document.getElementById('es-test-checkbox-section');
                    const checkbox = checkboxSection.querySelector('input');
                    const filters = [];
                    for (const checked of [false, true]) {
                        checkbox.checked = checked;
                        checkbox.blur();
                        filters.push({checked, focused:false,
                            checkedFilter:getComputedStyle(checkboxSection.querySelector('[data-canvas-name="checked"]')).filter,
                            uncheckedFilter:getComputedStyle(checkboxSection.querySelector('[data-canvas-name="unchecked"]')).filter});
                        if (!checkbox.disabled) {
                            checkbox.focus();
                            filters.push({checked, focused:true,
                                checkedFilter:getComputedStyle(checkboxSection.querySelector('[data-canvas-name="checked"]')).filter,
                                uncheckedFilter:getComputedStyle(checkboxSection.querySelector('[data-canvas-name="unchecked"]')).filter});
                        }
                    }
                    checkbox.blur();
                    const checkedFilter = getComputedStyle(checkboxSection.querySelector('[data-canvas-name="checked"]')).filter;
                    const contrast = checkedFilter.split('contrast(')[1].split(')')[0];
                    const filter = getComputedStyle(document.getElementById('es-test-checkbox-section'))
                        .getPropertyValue('--annotation-unfocused-field-filter');
                    const definition = filter.slice(filter.indexOf('<svg'), filter.lastIndexOf('</svg>') + 6);
                    const svg = definition.replace('<svg ', '<svg width="20" height="20" ')
                        .replace('</svg>', '<g style="filter:contrast(' + contrast + ') url(#es-pdf-checkbox-highlight)"><rect width="20" height="20" fill="white"/><rect width="10" height="10" fill="rgb(46,52,54)"/></g></svg>');
                    const image = new Image();
                    image.src = 'data:image/svg+xml,' + encodeURIComponent(svg);
                    await image.decode();
                    const probe = document.createElement('canvas');
                    probe.width = 20;
                    probe.height = 20;
                    const context = probe.getContext('2d');
                    context.drawImage(image, 0, 0);
                    const ink = [...context.getImageData(5, 5, 1, 1).data];
                    const background = [...context.getImageData(15, 15, 1, 1).data];
                    document.getElementById('es-test-result').textContent = JSON.stringify({buttons:result, selected, filters, ink, background});
                })().catch(error => document.getElementById('es-test-result').textContent = JSON.stringify({error:error.message}));
                </script>`);
            const output = execFileSync(chromium, ['--headless', '--no-sandbox', '--disable-gpu', '--virtual-time-budget=1000', '--dump-dom',
                'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'], maxBuffer: 4 * 1024 * 1024});
            const parsed = JSON.parse(output.match(/<pre id="es-test-result">([^<]*)<\/pre>/)[1]);
            assert.equal(parsed.error, undefined, parsed.error);
            assert.deepEqual(parsed.ink, [0, 0, 0, 255]);
            assert.deepEqual(parsed.background, [222, 229, 255, 255]);
            for (const state of parsed.filters) {
                assert.equal(state.checkedFilter.startsWith('contrast(3)'), state.checked);
                assert.equal(state.uncheckedFilter.includes('contrast('), false);
                if (state.checked) {
                    assert.equal(state.checkedFilter.includes('url('), mode !== 'disabled-form' && !state.focused);
                }
            }
            const result = parsed.buttons;
            assert.equal(result.length, 3);
            assert.deepEqual(result.filter(button => button.type === 'radio').map(button => button.value), ['A', 'B']);
            if (mode !== 'disabled-form') {
                assert.deepEqual(parsed.selected, ['B']);
            } else {
                assert.deepEqual(parsed.selected, ['A']);
            }
            for (const button of result) {
                assert.equal(button.textClass, false);
                assert.equal(button.highlighted, mode !== 'disabled-form');
                let expectedFilter = 'none';
                if (button.type === 'checkbox' && button.after) expectedFilter = 'contrast(3)';
                assert.equal(button.focusedFilter, expectedFilter);
                assert.equal(button.uncheckedFilter.includes('contrast('), false);
                assert.equal(button.nativeRadioFilter, button.type === 'radio');
                let expectedRadius = '0px';
                let expectedClip = 'none';
                if (button.type === 'radio') {
                    expectedRadius = '50%';
                    expectedClip = 'inset(0px round 50%)';
                }
                assert.equal(button.checkedRadius, expectedRadius);
                assert.equal(button.uncheckedRadius, expectedRadius);
                assert.equal(button.checkedClip, expectedClip);
                assert.equal(button.uncheckedClip, expectedClip);
                assert.equal(button.disabled, mode === 'disabled-form');
                assert.equal(button.required, mode !== 'disabled-form');
                if (button.required && !button.disabled) {
                    assert.equal(button.requiredOutlineWidth, '3px');
                }
                if (button.after) {
                    assert.equal(button.checkedCanvas, 'block');
                    assert.equal(button.uncheckedCanvas, 'none');
                } else {
                    assert.equal(button.checkedCanvas, 'none');
                    assert.equal(button.uncheckedCanvas, 'block');
                }
                assert.equal(button.focusShadow, 'none');
                if (button.disabled) {
                    assert.equal(button.borderColor, 'rgba(0, 0, 0, 0)');
                } else {
                    assert.equal(button.focusOutline, 'solid');
                }
                assert.notEqual(button.outlineWidth, '3.2px');
                assert.notEqual(button.background, 'rgba(255, 0, 0, 0.3)');
                if (mode !== 'disabled-form' && (button.type === 'checkbox' || button.value === 'B')) {
                    assert.equal(button.before, false);
                    assert.equal(button.after, true);
                } else {
                    assert.equal(button.after, button.before);
                }
            }
        } finally {
            rmSync(directory, {recursive: true, force: true});
        }
    });
}
