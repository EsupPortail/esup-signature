import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

// Use the Playwright installation already provided by the browser test environment.
test('button spinners remain centered without shifting labels and disabled buttons reject repeated clicks',
    {skip: !process.env.PLAYWRIGHT_MODULE}, async () => {
        const {chromium} = await import(process.env.PLAYWRIGHT_MODULE);
        const browser = await chromium.launch({headless: true});
        try {
            const page = await browser.newPage();
            await page.setContent('<button id="es-id-send-draft-button" class="btn"><span class="send-form-spinner es-spinner es-spinner-sm d-none"></span><span>Draft</span></button><button id="es-id-send-pending-button" class="btn"><span class="send-form-spinner es-spinner es-spinner-sm d-none"></span><span>Send document</span></button>');
            await page.addStyleTag({content: '.btn{padding:12px 24px}.d-none{display:none!important}'});
            await page.addStyleTag({content: readFileSync(new URL('../../main/resources/static/css/overrides.css', import.meta.url), 'utf8')});
            const wizard = readFileSync(new URL('../../main/resources/static/js/modules/ui/WizUi.js', import.meta.url), 'utf8')
                .replace(/^import .*;\n/gm, '').replace('export class WizUi', 'window.WizUi = class WizUi');
            await page.addScriptTag({content: wizard});
            const before = await page.locator('#es-id-send-pending-button').boundingBox();
            await page.evaluate(() => {
                window.submissions = 0;
                window.ui = Object.create(window.WizUi.prototype);
                window.ui.div = document.body;
                document.getElementById('es-id-send-pending-button').addEventListener('click', event => {
                    window.submissions++;
                    window.ui.disableButtons(event.currentTarget);
                    window.ui.disableButtons();
                });
                document.getElementById('es-id-send-pending-button').click();
                document.getElementById('es-id-send-pending-button').click();
            });
            const after = await page.locator('#es-id-send-pending-button').boundingBox();
            const spinner = await page.locator('#es-id-send-pending-button .es-spinner').boundingBox();
            assert.equal(await page.locator('#es-id-send-draft-button').isDisabled(), true);
            assert.equal(await page.locator('#es-id-send-draft-button .es-spinner').isVisible(), false);
            assert.deepEqual(after, before);
            assert.ok(Math.abs(spinner.x + spinner.width / 2 - after.x - after.width / 2) < 1);
            assert.ok(Math.abs(spinner.y + spinner.height / 2 - after.y - after.height / 2) < 1);
            assert.equal(await page.evaluate(() => window.submissions), 1);
            await page.evaluate(() => window.ui.enableButtons());
            assert.equal(await page.locator('#es-id-send-pending-button').isEnabled(), true);
            assert.equal(await page.locator('#es-id-send-pending-button .es-spinner').isVisible(), false);
            await page.evaluate(() => {
                const draft = document.getElementById('es-id-send-draft-button');
                draft.addEventListener('click', event => {
                    window.ui.disableButtons(event.currentTarget);
                    window.ui.disableButtons();
                });
                draft.click();
            });
            assert.equal(await page.locator('#es-id-send-draft-button .es-spinner').isVisible(), true);
            assert.equal(await page.locator('#es-id-send-pending-button .es-spinner').isVisible(), false);
            assert.equal(await page.locator('#es-id-send-pending-button').isDisabled(), true);

        } finally {
            await browser.close();
        }
    });
