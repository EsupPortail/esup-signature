import assert from 'node:assert/strict';
import {execFile} from 'node:child_process';
import {existsSync, readFileSync, readdirSync} from 'node:fs';
import {createServer} from 'node:http';
import {homedir} from 'node:os';
import {extname, join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {promisify} from 'node:util';
import test from 'node:test';

const cache = join(homedir(), '.cache/ms-playwright');
let chromium = process.env.CHROMIUM_PATH;
if (!chromium && existsSync(cache)) {
    chromium = readdirSync(cache).filter(name => name.startsWith('chromium-'))
        .map(name => join(cache, name, 'chrome-linux64/chrome')).find(existsSync);
}
const project = fileURLToPath(new URL('../../../', import.meta.url));
const run = promisify(execFile);

function pdfFixture(parameters) {
    const stream = 'BT /F1 16 Tf 30 130 Td (Selection scale) Tj 0 -40 Td (Second line) Tj ET';
    const objects = [
        '<< /Type /Catalog /Pages 2 0 R >>',
        '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
        `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /UserUnit ${parameters.get('unit')} /Rotate ${parameters.get('rotation')} /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>`,
        `<< /Length ${stream.length} >>\nstream\n${stream}\nendstream`,
        '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>'
    ];
    let pdf = '%PDF-1.7\n';
    const offsets = [];
    for (const [index, object] of objects.entries()) {
        offsets.push(pdf.length);
        pdf += `${index + 1} 0 obj\n${object}\nendobj\n`;
    }
    const xref = pdf.length;
    pdf += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
    for (const offset of offsets) pdf += `${String(offset).padStart(10, '0')} 00000 n \n`;
    pdf += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF`;
    return pdf;
}

test('native PDF.js selection follows the rendered page, zoom, rotation and user unit', {skip: !chromium}, async () => {
    let barrier;
    const server = createServer((request, response) => {
        const url = new URL(request.url, 'http://localhost');
        if (url.pathname === '/wait-for-selection') {
            barrier = response;
            return;
        }
        if (url.pathname === '/selection-ready') {
            barrier.writeHead(204).end();
            response.writeHead(204).end();
            return;
        }
        if (url.pathname === '/fixture.pdf') {
            response.setHeader('Content-Type', 'application/pdf');
            response.end(pdfFixture(url.searchParams));
            return;
        }
        try {
            const types = {'.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.mjs': 'text/javascript'};
            response.setHeader('Content-Type', types[extname(url.pathname)] || 'application/octet-stream');
            response.end(readFileSync(join(project, url.pathname)));
        } catch {
            response.writeHead(404).end();
        }
    });
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    try {
        for (const [mode, scale, renderScale, unit, rotation] of [
            ['page', 2, 2, 1, 0], ['page', 3.2, 3.2, 1, 0],
            ['page', 1.25, 2, 1, 0], ['lazy', 1.25, 2, 1, 0],
            ['page', 2, 2, 1, 90], ['lazy', 2, 2, 1, 90],
            ['page', 2, 2, 2, 0], ['lazy', 2, 2, 2, 0]
        ]) {
            const parameters = new URLSearchParams({mode, scale, renderScale, unit, rotation});
            const url = `http://127.0.0.1:${server.address().port}/src/test/resources/pdf/text-selection.html?${parameters}`;
            const {stdout} = await run(chromium, ['--headless', '--no-sandbox', '--disable-gpu',
                '--virtual-time-budget=10000', '--dump-dom', url], {maxBuffer: 2 * 1024 * 1024, timeout: 20000});
            const output = stdout.match(/<pre id="es-test-result">([^<]*)<\/pre>/);
            assert.ok(output, String(parameters) + '\n' + stdout.slice(-1200));
            const result = JSON.parse(output[1]);
            assert.equal(result.error, undefined, result.error);
            assert.equal(result.results.length, 2, String(parameters));
            for (const span of result.results) {
                assert.equal(span.selected, span.text);
                assert.ok(Math.abs(span.fontSize - span.expectedFontSize) < 0.1, JSON.stringify({parameters: String(parameters), span}));
                assert.ok(Math.abs(span.length - span.expectedLength) < 1, JSON.stringify({parameters: String(parameters), span}));
                if (rotation === 0) assert.ok(Math.abs(span.left - span.expectedLeft) < 1, JSON.stringify(span));
            }
        }
    } finally {
        server.closeAllConnections();
        await new Promise(resolve => server.close(resolve));
    }
});
