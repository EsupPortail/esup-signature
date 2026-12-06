import {cpSync, mkdirSync, readFileSync, readdirSync, rmSync} from 'node:fs';
import {resolve, join} from 'node:path';
import {parseArgs} from 'node:util';
import {build} from 'esbuild';

const {values} = parseArgs({options: {
    output: {type: 'string', default: process.env.ESUP_FRONTEND_OUTPUT || 'target/generated-resources/frontend'},
    'test-output': {type: 'string', default: process.env.ESUP_FRONTEND_TEST_OUTPUT || 'target/generated-test-resources/frontend'}
}});
const packageJson = JSON.parse(readFileSync('package.json', 'utf8'));
// Keep browser distributions and their relative assets together.
const distributions = {
    overlayscrollbars: ['browser', 'styles'],
    'htmx.org': ['dist'],
    '@highlightjs/cdn-assets': ['highlight.min.js', 'languages/xml.min.js', 'styles'],
    konva: ['konva.min.js'],
    '@tarekraafat/autocomplete.js': ['dist'],
    sortablejs: ['Sortable.min.js'],
    'pdfjs-dist': ['legacy/build', 'legacy/web', 'wasm', 'cmaps', 'standard_fonts', 'iccs'],
    'driver.js': ['dist/driver.js.mjs', 'dist/driver.css'],
    echarts: ['dist/echarts.min.js'],
    moment: ['moment.js', 'locale/fr.js'],
    hammerjs: ['hammer.min.js'],
    bootstrap: ['dist/css/bootstrap.min.css', 'dist/js/bootstrap.bundle.min.js'],
    croppie: ['croppie.js', 'croppie.min.js', 'croppie.css'],
    'ace-builds': ['src-noconflict'],
    '@eonasdan/tempus-dominus': ['dist'],
    '@popperjs/core': ['dist'],
    'slim-select': ['dist'],
    '@melloware/coloris': ['dist'],
    signature_pad: ['dist'],
    'bs-stepper': ['dist'],
    'intl-tel-input': ['dist'],
    '@flaticon/flaticon-uicons': ['css'],
    'axe-core': ['axe.min.js', 'locales/fr.json']
};

for (const [dependencies, output] of [
    [packageJson.dependencies, values.output],
    [packageJson.devDependencies, values['test-output']]
]) {
    const vendor = resolve(output, 'static/vendor');
    rmSync(vendor, {recursive: true, force: true});
    for (const [name, version] of Object.entries(dependencies)) {
        const source = resolve('node_modules', name);
        const installed = JSON.parse(readFileSync(join(source, 'package.json'), 'utf8'));
        if (installed.version.replace(/^v/, '') !== version) {
            throw new Error(`Unexpected version: ${name}@${installed.version}, expected ${version}`);
        }
        if (!Object.hasOwn(distributions, name)) {
            continue;
        }
        const destination = join(vendor, name);
        mkdirSync(destination, {recursive: true});
        const licenses = readdirSync(source).filter(file => /^(license|licence|copying|notice)(\.|$)/i.test(file));
        for (const file of [...distributions[name], ...licenses]) {
            cpSync(join(source, file), join(destination, file), {recursive: true,
                filter: path => !path.endsWith('.map')});
        }
    }
}

await build({
    entryPoints: ['src/main/frontend/filepond.mjs'],
    bundle: true,
    format: 'esm',
    platform: 'browser',
    target: 'es2022',
    minify: true,
    legalComments: 'inline',
    plugins: [{
        name: 'filepond-hidden-measurement',
        setup(build) {
            build.onLoad({filter: /filepond\/esm\/elements\/attachments\/measurable\.js$/}, ({path}) => {
                const source = readFileSync(path, 'utf8');
                // FilePond 5.0.4 reports undefined bounds for initially hidden elements.
                // Keep observing them, but notify the views only when a measurement exists.
                const original = 'l.get(s).onmeasuresync?.(I), m.push(s), a.push(s), b && h();';
                if (!source.includes(original)) {
                    throw new Error('Review the FilePond hidden measurement patch after upgrading FilePond');
                }
                const replacement = `if (I != null) {
                    l.get(s).onmeasuresync?.(I);
                    m.push(s);
                }
                a.push(s);
                if (b) h();`;
                return {contents: source.replace(original, replacement), loader: 'js'};
            });
        }
    }],
    outfile: resolve(values.output, 'static/vendor/filepond/filepond.js')
});
cpSync('node_modules/filepond/LICENSE.md', resolve(values.output, 'static/vendor/filepond/LICENSE.md'));

// Bundle the npm entry points together so ProseMirror and Tiptap share one module instance.
const tiptap = await build({
    entryPoints: ['src/main/frontend/tiptap.mjs'],
    bundle: true,
    format: 'esm',
    platform: 'browser',
    target: 'es2022',
    minify: true,
    legalComments: 'inline',
    metafile: true,
    outfile: resolve(values.output, 'static/vendor/tiptap/tiptap.js')
});

const bundledPackages = new Set(Object.keys(tiptap.metafile.inputs)
    .filter(file => file.startsWith('node_modules/'))
    .map(file => file.match(/^node_modules\/(?:@[^/]+\/)?[^/]+/)[0]));
for (const directory of bundledPackages) {
    const source = resolve(directory);
    const {name} = JSON.parse(readFileSync(join(source, 'package.json'), 'utf8'));
    for (const file of readdirSync(source).filter(file => /^(license|licence|copying|notice)(\.|$)/i.test(file))) {
        const destination = resolve(values.output, 'static/vendor/tiptap/licenses', name, file);
        cpSync(join(source, file), destination, {recursive: true});
    }
}
