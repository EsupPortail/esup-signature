package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.BoundingBox;
import org.jsoup.Jsoup;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignaturePlacementInteropBrowserIT {
    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private final List<String> errors = new ArrayList<>();

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        browser.close();
        playwright.close();
    }

    @AfterEach
    void closePage() {
        if (page == null) return;
        try {
            assertEquals(List.of(), errors);
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
        } finally {
            page.context().close();
        }
    }

    @Test
    void newAndRestoredSlotsUseStepNamesAndNumberedFallbacks() throws Exception {
        open();
        page.evaluate("""
                async () => {
                    const {SignSpaceManager} = await import('/js/modules/ui/signrequests/SignSpaceManager.js?version=@resource.version@');
                    const labels = document.createElement('div');
                    labels.id = 'es-sign-step-labels';
                    labels.hidden = true;
                    const label = document.createElement('span');
                    label.dataset.esStepNumber = '2';
                    label.textContent = 'Pour l’étape 2 : Validation <direction>';
                    labels.append(label);
                    const recipient = document.createElement('span');
                    recipient.dataset.esRecipientStepNumber = '2';
                    recipient.dataset.esRecipientId = '11';
                    recipient.textContent = 'Alice <Martin>';
                    labels.append(recipient);
                    document.body.append(labels);
                    document.getElementById('es-id-sign-space-content-template').content
                        .querySelector('.es-sign-text').dataset.stepLabel = 'Pour l’étape {0}';
                    const slot = document.createElement('div');
                    slot.id = 'es-test-named-slot';
                    slot.dataset.esRecipientId = '11';
                    document.body.append(slot);
                    const manager = new SignSpaceManager({});
                    manager.updateSignSpaceFontSize = () => {};
                    manager.renderSignSpaceContent(slot, {stepNumber: 2});
                    window.labelManager = manager;
                }
                """);
        assertThat(page.locator("#es-test-named-slot [data-sign-step]")).hasText("Pour l’étape 2 : Validation <direction>");
        assertThat(page.locator("#es-test-named-slot direction")).hasCount(0);
        assertThat(page.locator("#es-test-named-slot [data-sign-recipient]")).isVisible();
        assertThat(page.locator("#es-test-named-slot [data-sign-recipient-name]")).hasText("Alice <Martin>");
        assertThat(page.locator("#es-test-named-slot [data-sign-recipient] br")).hasCount(1);
        assertThat(page.locator("#es-test-named-slot Martin")).hasCount(0);
        page.evaluate("params.spotStepNumber = 2; params.spotRecipientId = 11; params.transformToDisplayedSpot(77)");
        assertThat(page.locator("#es-id-sign-space_spot_77 [data-sign-step]")).hasText("Pour l’étape 2 : Validation <direction>");
        assertThat(page.locator("#es-id-sign-space_spot_77 [data-sign-recipient-name]")).hasText("Alice <Martin>");
        assertThat(page.locator("#es-id-sign-space_spot_77")).hasAttribute("data-es-step-number", "2");
        page.evaluate("labelManager.renderSignSpaceContent(document.getElementById('es-test-named-slot'), {stepNumber: 3})");
        assertThat(page.locator("#es-test-named-slot [data-sign-step]")).hasText("Pour l’étape 3");
        assertThat(page.locator("#es-test-named-slot [data-sign-recipient]")).isHidden();
        page.evaluate("delete document.getElementById('es-test-named-slot').dataset.esRecipientId; labelManager.renderSignSpaceContent(document.getElementById('es-test-named-slot'), {stepNumber: 2})");
        assertThat(page.locator("#es-test-named-slot [data-sign-step]")).hasText("Pour l’étape 2 : Validation <direction>");
        assertThat(page.locator("#es-test-named-slot [data-sign-recipient]")).isHidden();
    }

    @Test
    void nativeAllPagesCopiesRemainUniqueAcrossZoomAndRepeatedToggles() throws Exception {
        open();
        for (int attempt = 0; attempt < 3; attempt++) {
            page.evaluate("document.getElementById('es-id-all-pages_native').click()");
            assertThat(page.locator(".cross-ghost_native")).hasCount(2);
            page.evaluate("params.updateScale(1.5)");
            assertThat(page.locator(".cross-ghost_native")).hasCount(2);
            assertEquals(true, page.evaluate("""
                    () => [...document.querySelectorAll('.cross-ghost_native')].every(copy =>
                        !copy.id && copy.querySelectorAll('[id], .es-cross-tools, .es-placement-transformer').length === 0)
                    """));
            page.evaluate("document.getElementById('es-id-all-pages_native').click()");
            assertThat(page.locator(".cross-ghost_native")).hasCount(0);
        }
        page.evaluate("params.deletePlacement(); params.destroy()");
        assertThat(page.locator("#es-id-cross_native, .cross-ghost_native, #es-id-pdf .es-placement-transformer")).hasCount(0);
        assertEquals(true, page.evaluate("params.abortController.signal.aborted"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"signature", "visa", "text", "rectangle", "ellipse", "arrow", "line", "spot"})
    void touchSelectsLockedPlacementsAndShowsTheirResizeHandles(String mode) throws Exception {
        open(true, mode);
        page.evaluate("params.lock()");
        assertEquals(true, page.evaluate("params.locked"));
        page.waitForFunction("""
                () => {
                    const element = params.cross;
                    const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                    const transformer = stage.findOne('Transformer');
                    return transformer.borderStroke() === '#0d6efd' && transformer.borderStrokeWidth() === 2
                        && transformer.opacity() === 0.5
                        && !transformer.resizeEnabled()
                        && getComputedStyle(stage.container()).filter === 'none';
                }
                """);
        BoundingBox cross = page.locator("#es-id-cross_native").boundingBox();
        page.touchscreen().tap(cross.x + cross.width / 2, cross.y + cross.height / 2);
        assertEquals(false, page.evaluate("params.locked"));
        page.waitForFunction("""
                () => {
                    const stage = Konva.stages.find(stage => stage.container().parentElement === params.cross);
                    const transformer = stage.findOne('Transformer');
                    return transformer.resizeEnabled() && transformer.opacity() === 1
                        && transformer.findOne('.middle-right').isVisible();
                }
                """);
        if (!mode.equals("spot")) {
            assertThat(page.locator("#es-id-cross-tools_native")).isVisible();
        }
        page.evaluate("params.lock()");
        page.waitForFunction("() => !Konva.stages.find(stage => stage.container().parentElement === params.cross).findOne('Transformer').resizeEnabled()");
        assertEquals(false, page.evaluate("""
                () => Konva.stages.find(stage => stage.container().parentElement === params.cross)
                    .findOne('Transformer').resizeEnabled()
                """));
    }

    @Test
    void touchResizeUsesTheNativeKonvaAnchorHitArea() throws Exception {
        open(true, "signature");
        page.evaluate("params.lock()");
        BoundingBox cross = page.locator("#es-id-cross_native").boundingBox();
        page.touchscreen().tap(cross.x + cross.width / 2, cross.y + cross.height / 2);
        page.waitForFunction("() => Konva.stages.find(stage => stage.container().parentElement === params.cross).findOne('Transformer').resizeEnabled()");
        assertTrue((Boolean) page.evaluate("""
                () => {
                    const element = params.cross;
                    const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                    const anchor = stage.findOne('.middle-right');
                    const anchorRect = anchor.getClientRect({relativeTo: stage});
                    return anchor.hitStrokeWidth() === 10 && anchorRect.height < 16
                        && stage.getIntersection({x: anchorRect.x + anchorRect.width / 2,
                            y: anchorRect.y + anchorRect.height / 2 + 8}) === anchor;
                }
                """));
    }

    @Test
    void mouseSelectionDoesNotReachTheWorkspaceLockHandler() throws Exception {
        open();
        page.evaluate("""
                params.lock();
                document.body.addEventListener('mousedown', () => params.lock());
                """);
        BoundingBox cross = page.locator("#es-id-cross_native").boundingBox();
        page.mouse().move(cross.x + cross.width / 2, cross.y + cross.height / 2);
        page.mouse().down();
        assertEquals(false, page.evaluate("params.locked"));
        assertEquals(true, page.evaluate("""
                () => {
                    const stage = Konva.stages.find(stage => stage.container().parentElement === params.cross);
                    return ['top-center', 'top-right', 'middle-right', 'bottom-right',
                        'bottom-center', 'bottom-left', 'middle-left', 'top-left']
                        .every(anchor => stage.findOne('Transformer').enabledAnchors().includes(anchor));
                }
                """));
        page.mouse().up();
        assertEquals(false, page.evaluate("params.locked"));
    }

    @Test
    void nativePasteRestoresPlacementFocusAndSchedulesDraftSave() throws Exception {
        open();
        page.evaluate("""
                async () => {
                    const {SignWorkspaceController} = await import('/js/modules/ui/signrequests/SignWorkspaceController.js?version=@resource.version@');
                    window.savedDrafts = 0;
                    window.refreshedActions = 0;
                    const workspace = {isPdf: true, pdfRenderComplete: true,
                        restoreDraftSignRequestParam: async () => params,
                        signPlacementController: {scheduleDraftSave() { savedDrafts++; }},
                        updateAnnotationActionButtonsAvailability() { refreshedActions++; }};
                    await SignWorkspaceController.prototype.pasteSignPlacement.call(workspace, {xPos: 50, yPos: 60});
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertThat(page.locator("#es-id-cross_native")).isFocused();
        assertEquals(1, ((Number) page.evaluate("savedDrafts")).intValue());
        assertEquals(1, ((Number) page.evaluate("refreshedActions")).intValue());
    }

    @Test
    void nativePlacementControllerInsertsDeletesAndDisposesClipboardListener() throws Exception {
        open();
        page.evaluate("""
                async () => {
                    const {SignPlacementController} = await import('/js/modules/ui/signrequests/SignPlacementController.js?version=@resource.version@');
                    document.body.insertAdjacentHTML('afterbegin', '<button id="es-id-add-sign-button"><span id="es-id-add-sign-button-count"><span class="es-add-sign-count"></span><span class="visually-hidden"></span></span></button><div id="es-id-forward-button-wrapper" data-disabled-title="Disabled"><a id="es-id-forward-btn"></a></div>');
                    const image = document.createElement('canvas');
                    image.width = 200; image.height = 100;
                    const images = [image.toDataURL().split(',')[1], image.toDataURL().split(',')[1]];
                    window.placement = new SignPlacementController('signature', [], false, true, 0, images,
                        'Alice', 'Alice', true, false, false, null, {});
                    placement.currentScale = 1;
                    window.inserted = await placement.addSign(1, false, 0, null, 'signature',
                        {signImageNumber: 0, signWidth: 200, signHeight: 100, signScale: 0.5,
                            xPos: 50, yPos: 60, addImage: true, addExtra: false});
                    window.pasteCount = 0;
                    placement.addEventListener('pastePlacement', () => pasteCount++);
                    placement.copySignPlacement(inserted);
                    document.activeElement?.blur();
                    document.dispatchEvent(new KeyboardEvent('keydown', {key: 'v', ctrlKey: true, bubbles: true, cancelable: true}));
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertEquals(1, ((Number) page.evaluate("pasteCount")).intValue());
        assertThat(page.locator("#es-id-add-sign-button-count")).isHidden();
        assertThat(page.locator("#es-id-add-sign-button-count .es-add-sign-count")).hasText("");
        assertThat(page.locator("#es-id-forward-btn")).hasAttribute("aria-disabled", "true");
        assertEquals(true, page.evaluate("placement.deleteSignPlacement(inserted.id)"));
        assertThat(page.locator("#es-id-cross_0")).hasCount(0);
        assertThat(page.locator("#es-id-add-sign-button-count .es-add-sign-count")).hasText("");
        page.evaluate("() => { placement.currentSignRequestParamses = [{ready: false}]; placement.syncAddSignButtonState(); }");
        assertThat(page.locator("#es-id-add-sign-button-count")).isVisible();
        assertThat(page.locator("#es-id-add-sign-button-count .es-add-sign-count")).hasText("0/1");
        page.evaluate("() => { placement.currentSignRequestParamses[0].ready = true; placement.syncAddSignButtonState(); }");
        assertThat(page.locator("#es-id-add-sign-button-count .es-add-sign-count")).hasText("1/1");
        page.evaluate("""
                () => {
                    placement.destroy();
                    document.dispatchEvent(new KeyboardEvent('keydown', {key: 'v', ctrlKey: true, bubbles: true, cancelable: true}));
                }
                """);
        assertEquals(1, ((Number) page.evaluate("pasteCount")).intValue());
    }

    @Test
    void nativeSlotsKeepScaleAndRemoveListenersOnReplacementAndDestroy() throws Exception {
        open();
        page.evaluate("""
                async () => {
                    const {SignSpaceManager} = await import('/js/modules/ui/signrequests/SignSpaceManager.js?version=@resource.version@');
                    const {SpotManager} = await import('/js/modules/ui/signrequests/SpotManager.js?version=@resource.version@');
                    window.slotClicks = 0;
                    window.deleteClicks = 0;
                    window.esupMessage = key => key;
                    window.esupDialog = {confirm: () => deleteClicks++};
                    const model = {signPageNumber: 1, xPos: 100, yPos: 160, signWidth: 150, signHeight: 80};
                    window.manager = new SignSpaceManager({}, {getPdfViewer: () => ({scale: 1.5,
                        getPageTopInPdf: () => 20, getPageLeftInPdf: () => 10}),
                        getCurrentSignRequestParamses: () => [model], getStatus: () => 'pending',
                        isSignable: () => true, isManager: () => true, findSpotIdForSignParams: () => 17,
                        bindSignSpaceDelete: (slot, signal) => SpotManager.prototype.bindSignSpaceDelete.call({}, slot, signal),
                        requestAddSign: () => slotClicks++});
                    manager.initSignFields();
                    window.oldSlot = document.getElementById('es-id-sign-space_0');
                    manager.initSignFields();
                    oldSlot.click();
                    oldSlot.querySelector('button').click();
                    document.getElementById('es-id-sign-space_0').querySelector('button').click();
                    document.getElementById('es-id-sign-space_0').click();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertEquals(1, ((Number) page.evaluate("slotClicks")).intValue());
        assertEquals(1, ((Number) page.evaluate("deleteClicks")).intValue());
        assertThat(page.locator("#es-id-sign-space_0")).hasCSS("left", "160px");
        assertThat(page.locator("#es-id-sign-space_0")).hasCSS("top", "260px");
        assertThat(page.locator("#es-id-sign-space_0")).hasCSS("width", "225px");
        page.evaluate("manager.destroy(); document.getElementById('es-id-sign-space_0').click(); document.getElementById('es-id-sign-space_0').querySelector('button').click()");
        assertEquals(1, ((Number) page.evaluate("slotClicks")).intValue());
        assertEquals(1, ((Number) page.evaluate("deleteClicks")).intValue());
    }

    @Test
    void nativeSignatureFlowPreservesSuccessfulControlsAndThePlacementContract() throws Exception {
        open();
        page.evaluate("""
                async () => {
                    const {SignatureFlowController} = await import('/js/modules/ui/signrequests/SignatureFlowController.js?version=@resource.version@');
                    const {SignUi} = await import('/js/modules/ui/signrequests/SignUi.js?version=@resource.version@');
                    document.body.insertAdjacentHTML('beforeend', '<form id="es-id-sign-form"><input name="same" value="first"><input name="same" value="last"><input name="disabled" disabled value="excluded"><fieldset disabled><input name="fieldset" value="excluded"></fieldset><input type="checkbox" name="checked" value="yes" checked><input type="checkbox" name="unchecked" value="no"><input name="commentIgnored" value="excluded"><textarea name="multiline"></textarea><select name="multiple" multiple><option value="A" selected>A</option><option value="B" selected>B</option></select><input type="file" name="file"><button name="submitter" value="excluded"></button></form><textarea id="es-id-sign-comment">Comment</textarea><select id="es-id-seal-certificat"><option value="certificate">Certificate</option></select>');
                    document.querySelector('[name="multiline"]').value = 'First' + String.fromCharCode(10) + 'Second';
                    const ui = {state: {}, isPdf: true, currentSignType: 'signature', formId: 7,
                        workspace: {waitForDraftSaves: () => Promise.resolve(),
                            signPlacementController: {signRequestParamses: new Map([[params.id, params]])},
                            pdfViewer: {rotation: 0, savedFields: new Map([['acroForm', ['A', 'B']]])}},
                        getSelectedCertType: () => 'imageStamp', signatureUiConfig: {},
                        normalizeInteger: SignUi.prototype.normalizeInteger, normalizeFloat: SignUi.prototype.normalizeFloat,
                        signComment: document.getElementById('es-id-sign-comment')};
                    const flow = new SignatureFlowController(ui);
                    flow.sendData = payload => window.submittedPayload = payload;
                    await flow.submitSignRequest();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertEquals(List.of("certType", "comment", "formData", "password", "sealCertificat", "signAll", "signRequestParams"),
                page.evaluate("Object.keys(submittedPayload).sort()"));
        assertEquals("Comment", page.evaluate("submittedPayload.comment"));
        assertEquals("certificate", page.evaluate("submittedPayload.sealCertificat"));
        assertEquals("imageStamp", page.evaluate("submittedPayload.certType"));
        assertEquals(true, page.evaluate("""
                () => {
                    const form = JSON.parse(submittedPayload.formData);
                    const sign = JSON.parse(submittedPayload.signRequestParams)[0];
                    return form.same === 'last' && form.checked === 'yes' && form.multiple === 'B'
                        && form.multiline === 'First' + String.fromCharCode(13, 10) + 'Second'
                        && JSON.stringify(form.acroForm) === '["A","B"]'
                        && ['disabled', 'fieldset', 'unchecked', 'commentIgnored', 'file', 'submitter'].every(name => !(name in form))
                        && sign.signPageNumber === 1 && sign.signScale === 0.5 && sign.addImage === true
                        && sign.signWidth === 200 && sign.signHeight === 100 && sign.signImageNumber === 0
                        && !('cross' in sign) && !('abortController' in sign);
                }
                """));
    }

    @Test
    void nativeDraftRestorationLoadsOnceAndKeepsPlacementCoordinatesAndAppearance() throws Exception {
        open();
        List<String> requests = new ArrayList<>();
        page.route("**/otp/signrequests/42/draft", route -> {
            requests.add(route.request().method());
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("""
                    [{"signPageNumber":2,"signImageNumber":0,"xPos":70,"yPos":90,"signScale":0.5,
                      "signWidth":200,"signHeight":100,"addImage":true,"addExtra":false,"allPages":false}]
                    """));
        });
        page.evaluate("""
                async () => {
                    const {SignWorkspaceController} = await import('/js/modules/ui/signrequests/SignWorkspaceController.js?version=@resource.version@');
                    const {SignPlacementController} = await import('/js/modules/ui/signrequests/SignPlacementController.js?version=@resource.version@');
                    const image = document.createElement('canvas'); image.width = 200; image.height = 100;
                    params.destroy(); params.cross.remove();
                    document.body.dataset.esupSignrequestProfilePath = 'otp';
                    window.placement = new SignPlacementController('imageStamp', [], true, false, 0,
                        [image.toDataURL().split(',')[1], image.toDataURL().split(',')[1]], 'Alice', 'Alice', true, null, true, null, {}, null, true, 42);
                    placement.updateScales(1.5);
                    window.workspace = Object.create(SignWorkspaceController.prototype);
                    Object.assign(workspace, {signRequestId: 42, signPlacementController: placement,
                        signSpaceManager: {placeSignOnOverlappingSignSpace() {return false;}},
                        updateAnnotationActionButtonsAvailability() {}});
                    await Promise.all([workspace.restoreDraftSignRequestParams(), workspace.restoreDraftSignRequestParams()]);
                    await workspace.restoreDraftSignRequestParams();
                    window.restored = [...placement.signRequestParamses.values()][0];
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertEquals(List.of("GET"), requests);
        assertEquals(1, page.evaluate("placement.signRequestParamses.size"));
        assertEquals(true, page.evaluate("workspace.draftRestorationComplete && !placement.draftRestoreInProgress && restored.locked"));
        assertEquals(true, page.evaluate("restored.signPageNumber === 2 && restored.xPos === 70 && restored.yPos === 90 && restored.signScale === 0.5"));
        assertEquals(150, ((Number) page.evaluate("parseFloat(restored.cross.style.width)")).doubleValue(), 1);
        assertEquals(75, ((Number) page.evaluate("parseFloat(restored.cross.style.height)")).doubleValue(), 1);
        page.evaluate("workspace.destroy()");
    }

    @Test
    void nativeSlotsAcceptPlacementsAndReleaseTheirLockOnDetachAndDelete() throws Exception {
        open();
        page.evaluate("""
                async () => {
                    const {SignSpaceManager} = await import('/js/modules/ui/signrequests/SignSpaceManager.js?version=@resource.version@');
                    const slot = window.slot = document.createElement('div');
                    slot.id = 'es-id-sign-space_0';
                    slot.className = 'es-sign-space es-sign-field';
                    Object.assign(slot.dataset, {esPosPage: '1', esPosX: '200', esPosY: '160', esSignWidth: '150', esSignHeight: '80'});
                    Object.assign(slot.style, {position: 'absolute', left: '200px', top: '160px', width: '150px', height: '80px'});
                    document.getElementById('es-id-pdf').append(slot);
                    params.cross.classList.add('drop-sign');
                    window.dragStops = [];
                    params.addEventListener('dragStop', () => dragStops.push({
                        dropped: params.dropped, slot: params.signSpace?.id
                    }));
                    const placement = {signRequestParamses: new Map([[params.id, params]]),
                        currentSignRequestParamses: [{ready: false}], refreshSteps() {}};
                    const viewer = {scale: 1};
                    window.manager = new SignSpaceManager({}, {getSignPlacementController: () => placement, getPdfViewer: () => viewer});
                    manager.makeItDroppable(slot);
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        BoundingBox cross = page.locator("#es-id-cross_native").boundingBox();
        BoundingBox target = page.locator("#es-id-sign-space_0").boundingBox();
        page.mouse().move(cross.x + cross.width / 2, cross.y + cross.height / 2);
        page.mouse().down();
        page.mouse().move(target.x + target.width / 2, target.y + target.height / 2,
                new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10));
        assertEquals(0, page.evaluate("dragStops.length"));
        page.mouse().up();
        assertEquals(1, page.evaluate("dragStops.length"));
        assertEquals(true, page.evaluate("dragStops[0].dropped"));
        assertEquals("es-id-sign-space_0", page.evaluate("dragStops[0].slot"));
        assertEquals(true, page.evaluate("() => params.cross instanceof HTMLElement && params.signSpace === slot && params.ready && params.dropped"));
        assertEquals("es-id-cross_native", page.locator("#es-id-sign-space_0").getAttribute("data-locked"));
        assertEquals(0, ((Number) page.evaluate("params.detachFromCurrentSignSpace()")).intValue());
        assertEquals(null, page.locator("#es-id-sign-space_0").getAttribute("data-locked"));
        assertThat(page.locator("#es-id-sign-space_0")).hasCSS("pointer-events", "auto");
        assertTrue((Boolean) page.evaluate("manager.placeSignOnSlot(0, params)"));
        page.evaluate("params.deletePlacement()");
        assertThat(page.locator("#es-id-cross_native")).hasCount(0);
        assertEquals(null, page.locator("#es-id-sign-space_0").getAttribute("data-locked"));
        assertThat(page.locator("#es-id-sign-space_0")).hasClass("es-sign-space es-placement-droppable es-sign-field");
    }

    @Test
    void nativePostitsKeepDragResizeCompactPositionsAndDisposeRepeatedBindings() throws Exception {
        openPostits();
        assertEquals(true, page.evaluate("postits.shouldDisplayOnLoad()"));
        page.evaluate("postits.bind(); postits.showAll(); postits.bind(); postits.showAll()");
        assertThat(page.locator("#es-test-postit-10 > .es-placement-transformer")).hasCount(1);
        BoundingBox header = page.locator("#es-test-postit-10 .es-postit-header").boundingBox();
        page.mouse().move(header.x + 130, header.y + 15);
        page.mouse().down();
        page.mouse().move(header.x + 210, header.y + 65, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10));
        page.mouse().up();
        assertEquals(180, ((Number) page.evaluate("parseFloat(document.getElementById('es-test-postit-10').style.left)")).doubleValue(), 1);
        assertEquals(150, ((Number) page.evaluate("parseFloat(document.getElementById('es-test-postit-10').style.top)")).doubleValue(), 1);
        assertThat(page.locator("#es-test-postit-10")).hasCSS("z-index", "1001");
        assertThat(page.locator("#es-test-postit-2")).hasCSS("opacity", "0.9");
        BoundingBox handle = anchorBounds("es-test-postit-10", "middle-right");
        page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
        page.mouse().down();
        page.mouse().move(handle.x + handle.width / 2 + 50, handle.y + handle.height / 2,
                new com.microsoft.playwright.Mouse.MoveOptions().setSteps(8));
        page.mouse().up();
        assertEquals(290, ((Number) page.evaluate("document.getElementById('es-test-postit-10').offsetWidth")).intValue(), 2);
        page.locator("#es-test-postit-10 .postit-global-close").click();
        assertThat(page.locator("#es-test-postit-10")).hasClass(java.util.regex.Pattern.compile(".*es-postit-small.*"));
        assertThat(page.locator("#es-test-postit-10")).hasCSS("left", "20px");
        assertThat(page.locator("#es-test-postit-10")).hasCSS("top", "80px");
        assertThat(page.locator("#es-test-postit-10 .postit-global-close")).hasAttribute("aria-expanded", "false");
        assertThat(page.locator("#es-test-postit-10 .postit-global-close")).hasAttribute("title", "Expand");
        assertEquals(false, page.evaluate("""
                () => {
                    const element = document.getElementById('es-test-postit-10');
                    const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                    return stage.findOne('Transformer').findOne('.middle-right').isVisible();
                }
                """));
        page.evaluate("postits.showAll()");
        header = page.locator("#es-test-postit-10 .es-postit-header").boundingBox();
        page.mouse().move(header.x + 130, header.y + 15);
        page.mouse().down();
        page.mouse().move(header.x + 190, header.y + 40);
        page.mouse().up();
        assertThat(page.locator("#es-test-postit-10")).hasCSS("left", "20px");
        page.locator("#es-test-postit-10 .postit-global-close").click();
        assertThat(page.locator("#es-test-postit-10")).hasCSS("left", "180px");
        assertThat(page.locator("#es-test-postit-10")).hasCSS("top", "150px");
        assertThat(page.locator("#es-test-postit-10 .postit-global-close")).hasAttribute("aria-expanded", "true");
        page.evaluate("postits.hideAll()");
        assertThat(page.locator("#es-test-postit-10")).isHidden();
        page.evaluate("postits.showAll(); postits.destroy()");
        assertThat(page.locator(".es-postit-global > .es-placement-transformer, [id^='es-placement-scene-']")).hasCount(0);
        page.locator("#es-test-postit-10 .postit-global-close").click();
        assertThat(page.locator("#es-test-postit-10 .postit-global-close")).hasAttribute("aria-expanded", "true");
        assertEquals(0, ((Number) page.evaluate("postits.controllers.size")).intValue());
    }

    @Test
    void nativePostitsCopyTextareaAndReadOnlyTextWithClipboardFallback() throws Exception {
        openPostits();
        page.evaluate("""
                () => {
                    window.copies = [];
                    window.notices = [];
                    Object.defineProperty(navigator, 'clipboard', {configurable: true,
                        value: {writeText: async text => copies.push(text)}});
                    postits.showSnackbarMessage = message => notices.push(message);
                    postits.bind();
                    postits.bind();
                }
                """);
        page.locator("#es-test-postit-10 .postit-copy").click();
        assertEquals(List.of("Editable\ntext"), page.evaluate("copies"));
        page.locator("#es-test-postit-2 .postit-copy").click();
        assertEquals(List.of("Editable\ntext", "Read only text"), page.evaluate("copies"));
        page.evaluate("""
                () => {
                    Object.defineProperty(navigator, 'clipboard', {configurable: true,
                        value: {writeText: async () => { throw new Error('clipboard unavailable'); }}});
                    document.execCommand = command => {
                        if (command === 'copy') copies.push(document.activeElement.value);
                        return true;
                    };
                }
                """);
        page.locator("#es-test-postit-10 .postit-copy").click();
        assertEquals(List.of("Editable\ntext", "Read only text", "Editable\ntext"), page.evaluate("copies"));
        assertThat(page.locator("body > textarea")).hasCount(0);
        page.evaluate("Object.defineProperty(navigator, 'clipboard', {configurable: true, value: undefined})");
        page.locator("#es-test-postit-2 .postit-copy").click();
        assertEquals(4, ((Number) page.evaluate("notices.length")).intValue());
        page.evaluate("postits.destroy()");
        page.locator("#es-test-postit-2 .postit-copy").click();
        assertEquals(4, ((Number) page.evaluate("copies.length")).intValue());
    }

    private void openPostits() throws Exception {
        open();
        page.evaluate("""
                async () => {
                    const {PostitManager} = await import('/js/modules/ui/signrequests/PostitManager.js?version=@resource.version@');
                    document.body.classList.add('es-signrequest-page');
                    for (const [index, id] of ['postit-comment', 'es-test-postit-2', 'es-test-postit-10'].entries()) {
                        const postit = document.createElement('div');
                        postit.id = id;
                        postit.className = 'es-postit-global';
                        Object.assign(postit.style, {position: 'absolute', left: (700 - index * 300) + 'px',
                            top: '100px', width: '240px', height: '240px'});
                        postit.innerHTML = '<div class="es-postit-header" style="height:40px"><button class="postit-global-close" data-expand-label="Expand" data-collapse-label="Collapse" aria-expanded="true"><i class="fi-rr-minus"></i></button><button class="postit-copy">Copy</button></div>';
                        if (index === 2) postit.innerHTML += '<div class="es-postit-content overflow-hidden"><textarea class="es-postitarea">Editable\\ntext</textarea></div>';
                        else postit.innerHTML += '<div class="es-postit-content overflow-hidden"><p class="es-postitarea">Read only text</p></div>';
                        document.body.append(postit);
                    }
                    window.postits = new PostitManager({});
                    postits.bind();
                    postits.showAll();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
    }

    private void open() throws Exception {
        open(false, "signature");
    }

    private BoundingBox anchorBounds(String elementId, String anchorName) {
        Map<?, ?> bounds = (Map<?, ?>) page.evaluate("""
                ({elementId, anchorName}) => {
                    const element = document.getElementById(elementId);
                    const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                    const anchorBounds = stage.findOne('.' + anchorName).getClientRect({relativeTo: stage});
                    const stageBounds = stage.container().getBoundingClientRect();
                    const scaleX = stageBounds.width / stage.width();
                    const scaleY = stageBounds.height / stage.height();
                    return {x: stageBounds.left + anchorBounds.x * scaleX,
                        y: stageBounds.top + anchorBounds.y * scaleY,
                        width: anchorBounds.width * scaleX, height: anchorBounds.height * scaleY};
                }
                """, Map.of("elementId", elementId, "anchorName", anchorName));
        BoundingBox result = new BoundingBox();
        result.x = ((Number) bounds.get("x")).doubleValue();
        result.y = ((Number) bounds.get("y")).doubleValue();
        result.width = ((Number) bounds.get("width")).doubleValue();
        result.height = ((Number) bounds.get("height")).doubleValue();
        return result;
    }

    private void open(boolean touch, String mode) throws Exception {
        Browser.NewContextOptions contextOptions = new Browser.NewContextOptions();
        if (touch) {
            contextOptions.setHasTouch(true).setViewportSize(390, 844);
        }
        page = browser.newContext(contextOptions).newPage();
        page.onPageError(errors::add);
        String tools = Jsoup.parse(new ClassPathResource("templates/user/signrequests/includes/workspace.html")
                .getContentAsString(StandardCharsets.UTF_8)).getElementById("es-id-cross-tools_x").outerHtml();
        String templates = new ClassPathResource("templates/fragments/signatures/placement-templates.html")
                .getContentAsString(StandardCharsets.UTF_8);
        String html = "<div id='es-id-pdf' style='position:relative;width:800px;height:3000px'>"
                + "<div id='es-id-page_1' class='es-pdf-page' page-num='1' style='position:relative;width:800px;height:1000px'></div>"
                + "<div id='es-id-page_2' class='es-pdf-page' page-num='2' style='position:relative;width:800px;height:1000px'></div>"
                + "<div id='es-id-page_3' class='es-pdf-page' page-num='3' style='position:relative;width:800px;height:1000px'></div></div>"
                + tools + templates;
        page.route("http://placement.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(html));
                else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) resource = PlaywrightTestSupport.vendorResource(path);
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(
                            new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8)));
                }
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        });
        page.navigate("http://placement.test/");

        List<String> scripts = new ArrayList<>();
        scripts.add("static/vendor/konva/konva.min.js");
        scripts.add("static/vendor/moment/moment.js");
        for (String script : scripts) page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                new ClassPathResource(script).getContentAsString(StandardCharsets.UTF_8)));
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(
                "static/js/modules/utils/PlacementInteractions.js").getContentAsString(StandardCharsets.UTF_8)));
        page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource(
                "static/vendor/bootstrap/dist/css/bootstrap.min.css").getContentAsString(StandardCharsets.UTF_8)));
        page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource("static/css/style.css")
                .getContentAsString(StandardCharsets.UTF_8)));
        page.evaluate("""
                async mode => {
                    const {SignRequestParams} = await import('/js/prototypes/SignRequestParams.js?version=@resource.version@');
                    const image = document.createElement('canvas');
                    image.width = 200;
                    image.height = 100;
                    let images = [image.toDataURL().split(',')[1]];
                    if (mode === 'spot') {
                        images = 999999;
                    }
                    window.params = new SignRequestParams(false, {xPos: 50, yPos: 60, signScale: 0.5,
                        addExtra: false, addImage: true}, 'native', 1, 1, 'Alice', 'Alice', false, mode === 'signature',
                        mode === 'visa', false, null, false, images, 0, {}, 'signature', {}, 10, null);
                    const annotations = {rectangle: -1, ellipse: -2, arrow: -3, line: -4};
                    if (mode === 'text') {
                        params.turnToText();
                    } else if (mode !== 'spot') {
                        await params.changeSignImage(annotations[mode] ?? 0);
                    }
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()), mode);
    }
}
