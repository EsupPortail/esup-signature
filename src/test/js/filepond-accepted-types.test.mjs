import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

for (const template of ['wiz-self-sign', 'wiz-fast-sign', 'wiz-workflow-sign']) {
    test(`${template} allows PDF and ZIP in both FilePond type validators`, () => {
        const source = readFileSync(new URL(`../../main/resources/templates/user/wizard/${template}.html`, import.meta.url), 'utf8');
        const match = source.match(/th:accept="\$\{globalProperties\.pdfOnly\} \? '([^']+)' : ''"/);
        assert.ok(match, 'The file filter must remain conditional on pdfOnly');
        const accepted = match[1].split(',');
        // FilePond checks explicit extensions independently from MIME types.
        assert.deepEqual(accepted.filter(value => value.startsWith('.')).sort(), ['.pdf', '.zip']);
        assert.deepEqual(accepted.filter(value => !value.startsWith('.')).sort(), ['application/pdf', 'application/zip']);
    });
}
