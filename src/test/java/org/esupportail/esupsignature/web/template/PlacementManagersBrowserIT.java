package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacementManagersBrowserIT {
    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private final List<String> errors = new ArrayList<>();
    private final List<String> jqueryRequests = new ArrayList<>();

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

    @BeforeEach
    void open() throws Exception {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.onRequest(request -> {
            if (request.url().toLowerCase().contains("jquery")) jqueryRequests.add(request.url());
        });
        String templates = new ClassPathResource("templates/fragments/signatures/placement-templates.html")
                .getContentAsString(StandardCharsets.UTF_8);
        String html = """
                <div id="es-id-content" class="es-signrequest-main-content">
                  <div id="es-test-layout"><div id="es-id-workspace-pdf">
                    <div id="es-id-tools"><button id="es-id-add-comment-button" class="toggleComments">Toggle</button></div>
                    <div id="es-id-pdf" style="position:relative;width:900px;height:1200px">
                      <div id="es-id-page_1" class="es-pdf-page" page-num="1" style="position:absolute;left:30px;top:40px;width:800px;height:1000px"></div>
                      <div id="es-id-comment-div" style="position:absolute;display:none">
                        <input id="es-id-comment-pos-x"><input id="es-id-comment-pos-y"><input id="es-id-comment-page-number" value="1">
                        <textarea id="es-id-postit-comment"></textarea><button id="es-id-save-comment-button">Save</button>
                        <button id="es-id-hide-comment-button">Cancel</button><button id="es-id-submit-postit">Submit</button>
                      </div>
                      <div id="es-test-text-layer" class="textLayer"></div>
                    </div>
                  </div></div>
                  <aside id="es-id-sidebar"><button id="es-test-sidebar-button">Sidebar</button></aside>
                  <div id="es-test-other">Other content</div>
                </div>
                <div id="es-id-div-spot-step-number"><select id="es-id-spot-step-number" name="spotStepNumber">
                  <option value="" data-placeholder="true">Choose</option>
                  <option value="1" data-es-all-sign-to-complete="true" data-es-multi-sign="false">Step 1</option>
                  <option value="2" data-es-multi-sign="true">Step 2</option>
                </select></div>
                <div id="es-id-div-spot-recipient-id"><select id="es-id-spot-recipient-id" name="recipientId">
                  <option value="">Choose</option><option value="11" data-step-number="1">Alice</option>
                  <option value="12" data-step-number="1">Bob</option>
                </select></div>
                <div id="liveStep-1"><div id="es-test-step-content" class="es-step-vertical-content bg-success"></div></div>
                """ + templates;
        page.route("http://managers.test/**", route -> {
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
        page.navigate("http://managers.test/");
        page.evaluate("""
                async () => {
                    const {CommentManager} = await import('/js/modules/ui/signrequests/CommentManager.js?version=@resource.version@');
                    const {SpotManager} = await import('/js/modules/ui/signrequests/SpotManager.js?version=@resource.version@');
                    window.CommentManager = CommentManager;
                    window.SpotManager = SpotManager;
                    window.viewer = {scale: 1.5, pageNum: 1, pdfDiv: document.getElementById('es-id-pdf'),
                        getPageTopInPdf: () => 1200, getPageLeftInPdf: () => 30, animateScrollToPosition: top => { window.focusTop = top; }};
                    window.addComment = false;
                    window.displayComments = false;
                    window.spots = [];
                    window.params = [];
                    window.refreshes = 0;
                    window.starts = 0;
                    window.reloads = 0;
                    window.comments = new CommentManager({}, {getPdfViewer: () => viewer,
                        isAddCommentEnabled: () => addComment, setAddCommentEnabled: value => { addComment = value; },
                        isDisplayComments: () => displayComments, setDisplayComments: value => {displayComments = value;},
                        csrf: () => ({parameterName: '_csrf', token: 'test-csrf'}), signRequestId: () => 42,
                        isOtp: () => true, reloadPage: () => {reloads++;}});
                    window.spotManager = new SpotManager({}, {getPdfViewer: () => viewer,
                        canAddSpot: () => true, exitCommentAddMode: () => comments.exitCommentAddMode(),
                        startSpotPlacement: () => { starts++; }, getSpots: () => spots, setSpots: value => {spots = value;},
                        getCurrentSignRequestParamses: () => params, setCurrentSignRequestParamses: value => {params = value;},
                        getCurrentStepNumber: () => 1, isSignable: () => true,
                        refreshSignFields: () => {refreshes++;}, getCsrf: () => ({parameterName: '_csrf', token: 'test-csrf'}),
                        getSignRequestId: () => 42, getCurrentSignType: () => 'signature', getUserName: () => 'alice', getFormId: () => 9});
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
    }

    @AfterEach
    void closePage() {
        try {
            assertEquals(List.of(), errors);
            assertEquals(List.of(), jqueryRequests);
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
        } finally {
            page.context().close();
        }
    }

    @Test
    void commentDialogKeepsCoordinatesAcrossZoomAndRestoresTheWorkspaceOnEscape() {
        page.evaluate("comments.enableCommentAdd()");
        assertThat(page.locator("#es-test-layout")).hasClass("es-spot-add-scope");
        assertThat(page.locator("#es-test-other")).hasCSS("pointer-events", "none");
        assertThat(page.locator("#es-test-sidebar-button")).hasCSS("pointer-events", "auto");
        assertThat(page.locator("#es-test-text-layer")).hasClass("textLayer es-text-disable-selection");
        page.evaluate("""
                () => {
                    const page = document.getElementById('es-id-page_1');
                    const rect = page.getBoundingClientRect();
                    page.dispatchEvent(new MouseEvent('click', {bubbles: true, clientX: rect.left + 150, clientY: rect.top + 180}));
                }
                """);
        assertThat(page.locator("#es-id-comment-pos-x")).hasValue("100");
        assertThat(page.locator("#es-id-comment-pos-y")).hasValue("152");
        assertThat(page.locator("#es-id-comment-div")).hasCSS("left", "180px");
        assertThat(page.locator("#es-id-comment-div")).hasCSS("top", "220px");
        page.evaluate("viewer.scale = 2; comments.refresh()");
        assertThat(page.locator("#es-id-comment-div")).hasCSS("left", "230px");
        assertThat(page.locator("#es-id-comment-div")).hasCSS("top", "280px");
        assertEquals(List.of(30, 40), page.evaluate("Object.values(comments.getPageOffsets(1)).reverse()"));
        page.keyboard().press("Escape");
        assertThat(page.locator("#es-id-comment-div")).isHidden();
        assertThat(page.locator("#es-test-layout")).hasAttribute("class", "");
        assertThat(page.locator("#es-test-other")).hasCSS("pointer-events", "auto");
        assertEquals(false, page.evaluate("addComment"));
        page.evaluate("comments.enableCommentAdd(); comments.destroy()");
        page.keyboard().press("Escape");
        assertEquals(true, page.evaluate("addComment"));
        page.evaluate("comments.exitCommentAddMode()");
    }

    @Test
    void commentEventsUseNativeDetailsAndReplacePreviousBindings() {
        page.evaluate("""
                () => {
                    window.oldRefreshes = 0;
                    comments.refresh = () => oldRefreshes++;
                    comments.bind();
                    const replacement = new CommentManager({}, {getPdfViewer: () => viewer});
                    replacement.refresh = () => refreshes++;
                    replacement.bind(); replacement.bind();
                    window.replacement = replacement;
                    document.dispatchEvent(new CustomEvent('es-messages-updated'));
                }
                """);
        assertEquals(0, ((Number) page.evaluate("oldRefreshes")).intValue());
        assertEquals(1, ((Number) page.evaluate("refreshes")).intValue());
        page.evaluate("""
                () => {
                    document.getElementById('es-id-postit-comment').value = 'Keep on failure';
                    document.getElementById('es-id-save-comment-button').disabled = true;
                    replacement.commentSaving = true;
                    document.dispatchEvent(new CustomEvent('es-message-annotation-saved', {detail: {success: false}}));
                }
                """);
        assertThat(page.locator("#es-id-postit-comment")).hasValue("Keep on failure");
        assertThat(page.locator("#es-id-save-comment-button")).isEnabled();
        page.evaluate("replacement.destroy(); document.dispatchEvent(new CustomEvent('es-messages-updated'))");
        assertEquals(1, ((Number) page.evaluate("refreshes")).intValue());
    }

    @Test
    void legacyCommentPostKeepsTheOtpQueryAndReleasesTheSaveLock() {
        List<String> requests = new ArrayList<>();
        page.route("http://managers.test/otp/signrequests/comment/**", route -> {
            requests.add(route.request().method() + " " + URI.create(route.request().url()).getRawQuery());
            assertEquals("XMLHttpRequest", route.request().headers().get("x-requested-with"));
            route.fulfill(new Route.FulfillOptions().setStatus(204));
        });
        page.evaluate("""
                async () => {
                    document.getElementById('es-id-postit-comment').value = 'A & B';
                    document.getElementById('es-id-comment-pos-x').value = '40';
                    document.getElementById('es-id-comment-pos-y').value = '60';
                    await Promise.all([comments.saveComment(), comments.saveComment()]);
                }
                """);
        assertEquals(List.of("POST comment=A%20%26%20B&commentPosX=40&commentPosY=60&commentPageNumber=1&spotStepNumber=&_csrf=test-csrf"), requests);
        assertEquals(1, ((Number) page.evaluate("reloads")).intValue());
        assertThat(page.locator("#es-id-save-comment-button")).isEnabled();
        assertEquals(false, page.evaluate("comments.commentSaving"));
    }

    @Test
    void recipientAndStepOptionsStayConsistentWithSavedAndDeletedSpots() {
        page.evaluate("document.getElementById('es-id-spot-step-number').value = '1'; spotManager.changeSpotStep()");
        assertThat(page.locator("#es-id-spot-recipient-id")).isEnabled();
        assertThat(page.locator("#es-id-spot-recipient-id option")).hasCount(3);
        assertThat(page.locator("#es-test-step-content")).hasClass("es-step-vertical-content bg-secondary");
        page.evaluate("spotManager.onSpotSaved({id: '7', signPageNumber: '1', xPos: '20', yPos: '30', signWidth: '200', signHeight: '100', stepNumber: '1', recipientId: '11'})");
        assertThat(page.locator("#es-id-spot-recipient-id option[value='11']")).isDisabled();
        assertThat(page.locator("#es-id-spot-recipient-id option[value='12']")).isEnabled();
        assertEquals(true, page.evaluate("spotManager.hasAvailableSpotTarget()"));
        page.evaluate("spotManager.onSpotSaved({id: 8, stepNumber: 1, recipientId: 12})");
        assertThat(page.locator("#es-id-spot-step-number option[value='1']")).isDisabled();
        assertThat(page.locator("#es-id-spot-recipient-id")).isDisabled();
        page.evaluate("spotManager.onSpotDeleted(7); document.getElementById('es-id-spot-step-number').value = '1'; spotManager.changeSpotStep()");
        assertThat(page.locator("#es-id-spot-step-number option[value='1']")).isEnabled();
        assertThat(page.locator("#es-id-spot-recipient-id option[value='11']")).isEnabled();
        assertEquals(1, ((Number) page.evaluate("spots.length")).intValue());
        assertEquals(2, ((Number) page.evaluate("refreshes")).intValue());
    }

    @Test
    void slimSelectKeepsItsDataAndSelectionInSyncWithRecipientAvailability() {
        page.addScriptTag(new Page.AddScriptTagOptions().setUrl("/vendor/slim-select/dist/slimselect.js"));
        page.evaluate("""
                () => {
                    const step = document.getElementById('es-id-spot-step-number');
                    const recipient = document.getElementById('es-id-spot-recipient-id');
                    step.slim = new SlimSelect({select: step});
                    recipient.slim = new SlimSelect({select: recipient});
                    step.slim.setSelected('1');
                    spotManager.refreshSpotStepOptions();
                    recipient.slim.setSelected('12');
                    spotManager.refreshSpotRecipientOptions();
                }
                """);
        assertEquals(List.of("12"), page.evaluate("document.getElementById('es-id-spot-recipient-id').slim.getSelected()"));
        page.evaluate("spots = [{id: 7, stepNumber: 1, recipientId: 12}]; spotManager.refreshSpotRecipientOptions()");
        assertEquals(List.of(""), page.evaluate("document.getElementById('es-id-spot-recipient-id').slim.getSelected()"));
        assertEquals(true, page.evaluate("document.getElementById('es-id-spot-recipient-id').slim.getData().find(item => item.value === '12').disabled"));
        page.evaluate("spots.push({id: 8, stepNumber: 1, recipientId: 11}); spotManager.refreshSpotStepOptions()");
        assertEquals(List.of(""), page.evaluate("document.getElementById('es-id-spot-step-number').slim.getSelected()"));
        assertEquals(true, page.evaluate("document.getElementById('es-id-spot-step-number').slim.getData().find(item => item.value === '1').disabled"));
        page.evaluate("document.getElementById('es-id-spot-step-number').slim.destroy(); document.getElementById('es-id-spot-recipient-id').slim.destroy()");
    }

    @Test
    void hiddenStepAndDtoRecipientsPreserveTheCurrentUsersSlotEligibility() {
        assertEquals(true, page.evaluate("""
                () => {
                    const select = document.getElementById('es-id-spot-step-number');
                    const hidden = document.createElement('input');
                    hidden.id = 'es-id-spot-step-number-hidden'; hidden.type = 'hidden'; hidden.name = 'spotStepNumber'; hidden.value = '1';
                    hidden.dataset.esAllSignToComplete = 'true'; hidden.dataset.esMultiSign = 'false';
                    select.replaceWith(hidden);
                    const fallback = new SpotManager({});
                    const fromDto = new SpotManager({frontDto: {user: {id: 100}}, signUiDto: {steps: [
                        {allSignToComplete: true, multiSign: false, recipients: [
                            {id: 11, user: {id: 100, email: 'alice@example.org'}},
                            {id: 12, user: {id: 200, email: 'bob@example.org'}}]}]}}, spotManager.options);
                    fallback.refreshSpotStepOptions();
                    fromDto.refreshSpotStepOptions();
                    return fallback.getStepMetadata(1).recipientCount === 2
                        && fromDto.canCurrentUserUseSpot({stepNumber: 1, recipientId: 11})
                        && !fromDto.canCurrentUserUseSpot({stepNumber: 1, recipientId: 12})
                        && !fromDto.canCurrentUserUseSpot({stepNumber: 2, recipientId: 11})
                        && fromDto.getStepRecipients(1)[0].label === 'alice@example.org'
                        && fromDto.getSpotStepField() === hidden;
                }
                """));
    }

    @Test
    void spotModeRestoresTheWorkspaceAndCancelsOnceAcrossRepeatedInitializations() {
        page.evaluate("spotManager.enableSpotAdd(); spotManager.enableSpotAdd()");
        assertEquals(2, ((Number) page.evaluate("starts")).intValue());
        assertThat(page.locator("#es-test-layout")).hasClass("es-spot-add-scope");
        assertThat(page.locator("#es-test-sidebar-button")).hasCSS("pointer-events", "auto");
        assertThat(page.locator("#es-test-other")).hasCSS("pointer-events", "none");
        page.evaluate("""
                () => {
                    window.cancellations = 0;
                    document.body.insertAdjacentHTML('beforeend', '<button id="es-id-delete-add-spot"><i id="es-test-delete-icon"></i></button>');
                    document.getElementById('es-id-delete-add-spot').addEventListener('click', () => cancellations++);
                }
                """);
        page.keyboard().press("Escape");
        assertEquals(1, ((Number) page.evaluate("cancellations")).intValue());
        assertEquals(false, page.evaluate("spotManager.spotAddEnabled"));
        assertThat(page.locator("#es-test-other")).hasCSS("pointer-events", "auto");
        page.evaluate("spotManager.enableSpotAdd(); spotManager.destroy()");
        page.keyboard().press("Escape");
        assertEquals(1, ((Number) page.evaluate("cancellations")).intValue());
        assertEquals(false, page.evaluate("spotManager.spotAddEnabled"));
    }

    @Test
    void slotDeletePreservesUserAndFormEndpointsAndHonoursTheAbortSignal() {
        List<String> requests = new ArrayList<>();
        page.route("http://managers.test/**/delete-spot/**", route -> {
            requests.add(route.request().method() + " " + URI.create(route.request().url()).getPath()
                    + "?" + URI.create(route.request().url()).getRawQuery());
            route.fulfill(new Route.FulfillOptions().setStatus(204));
        });
        page.evaluate("""
                () => {
                    window.esupMessage = key => key;
                    window.esupDialog = {confirm: options => options.callback(true)};
                    window.attachSlot = () => {
                        const slot = document.createElement('div'); slot.id = 'es-test-slot'; slot.dataset.esSpotId = '7';
                        slot.innerHTML = '<button class="es-slot-delete-btn">Delete</button>';
                        document.body.append(slot);
                        window.slotController = new AbortController();
                        spotManager.bindSignSpaceDelete(slot, slotController.signal);
                    };
                    attachSlot();
                }
                """);
        page.locator("#es-test-slot button").click();
        assertThat(page.locator("#es-test-slot")).hasCount(0);
        page.evaluate("spotManager.options.getCurrentSignType = () => 'form'; attachSlot()");
        page.locator("#es-test-slot button").click();
        assertThat(page.locator("#es-test-slot")).hasCount(0);
        assertEquals(List.of("DELETE /ws-secure/global/delete-spot/42/7?_csrf=test-csrf",
                "DELETE /alice/forms/delete-spot/9/7?_csrf=test-csrf"), requests);
        page.evaluate("attachSlot(); slotController.abort()");
        page.locator("#es-test-slot button").click();
        assertThat(page.locator("#es-test-slot")).hasCount(1);
        assertEquals(2, requests.size());
    }
}
