package org.esupportail.esupsignature.service.ui;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.esupportail.esupsignature.dto.ui.global.UiSearchRequest;
import org.esupportail.esupsignature.dto.ui.global.UiSearchResult;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HomeSearchTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(UiFetchService.class);
    private final UiFetchService search = mock(UiFetchService.class, CALLS_REAL_METHODS);
    private final SignBookService books = mock(SignBookService.class);
    private final WorkflowService workflows = mock(WorkflowService.class);
    private final FormService forms = mock(FormService.class);

    HomeSearchTest() {
        ReflectionTestUtils.setField(search, "signBookService", books);
        ReflectionTestUtils.setField(search, "workflowService", workflows);
        ReflectionTestUtils.setField(search, "formService", forms);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        ReflectionTestUtils.setField(search, "messageSource", messages);
        when(workflows.getWorkflowsByUser("owner", "viewer")).thenReturn(new LinkedHashSet<>());
        when(forms.getFormsByUser("owner", "viewer")).thenReturn(List.of());
    }

    @Test
    void emptySearchDoesNotLoadTheCatalogue() {
        assertThat(search.buildHomeSearchResults("owner", "viewer", List.of(), Locale.FRENCH)).isEmpty();
        assertThat(run("text:  ", "tag:")).isEmpty();
        verifyNoInteractions(books, workflows, forms);
    }

    @ParameterizedTest
    @ValueSource(strings = {"type:signBook", "type:signBookLight"})
    void documentFilterUsesTheSharedContextAndSearchesColonTextInTheDatabase(String type) {
        givenBooks(book(1L, "Contrat : Dupont", null), book(2L, "Autre contrat", null));
        List<UiSearchResult> results = run(type, "text:Contrat : Dupont");
        assertThat(results).extracting(UiSearchResult::getTitle).containsExactly("Contrat : Dupont");
        assertThat(results.getFirst().getType()).isEqualTo("signBook");
        verify(books).getSignBooks(eq("owner"), eq("viewer"), eq("all"), isNull(), isNull(),
                eq("Contrat : Dupont"), isNull(), isNull(), any(Pageable.class));
        verifyNoMoreInteractions(books);
    }

    @Test
    void documentsExposeTheExistingCreatorNameAndHandleMissingNames() {
        SignBook named = book(1L, "Demande 1", null);
        User creator = new User();
        creator.setFirstname("Jeanne");
        creator.setName("Dupont");
        named.setCreateBy(creator);
        SignBook missing = book(2L, "Demande 2", null);
        SignBook fallback = book(3L, "Demande 3", null);
        User unnamed = new User();
        unnamed.setEppn("creator@example.org");
        fallback.setCreateBy(unnamed);
        givenBooks(named, missing, fallback);
        assertThat(run("type:signBook", "text:Demande")).extracting(UiSearchResult::getCreateBy)
                .containsExactly("Jeanne Dupont", "", "creator@example.org");
    }

    @Test
    void formTitleMatchesEvenWhenItsDescriptionDoesNot() {
        Form form = new Form();
        form.setId(3L);
        form.setTitle("Convention de stage");
        form.setDescription("Dossier étudiant");
        when(forms.getFormsByUser("owner", "viewer")).thenReturn(List.of(form));
        assertThat(run("type:form", "text:Convention")).extracting(UiSearchResult::getTitle)
                .containsExactly("Convention de stage");
        verifyNoInteractions(books, workflows);
    }

    @Test
    void indirectDocumentsExplainTheirMatchAndDocumentsWithoutWorkflowAreSafe() {
        Workflow workflow = workflow(7L, "Convention", List.of());
        when(workflows.getWorkflowsByUser("owner", "viewer")).thenReturn(new LinkedHashSet<>(List.of(workflow)));
        givenBooks(book(1L, "Annexe financière", workflow), book(2L, "Convention de stage", null), book(3L, "Sans rapport", null));
        List<UiSearchResult> results = run("text:Convention");
        assertThat(results).extracting(UiSearchResult::getTitle)
                .containsExactly("Convention", "Annexe financière", "Convention de stage");
        assertThat(results.get(1).getRelatedTitle()).isEqualTo("Convention");
        assertThat(results.get(2).getRelatedTitle()).isNull();
        verify(books, times(1)).getSignBooks(eq("owner"), eq("viewer"), eq("all"), isNull(), isNull(),
                isNull(), isNull(), isNull(), any(Pageable.class));
        verifyNoMoreInteractions(books);
    }

    @Test
    void tagOnlySearchIncludesAllMatchingDocumentsAndRequiresEveryTag() {
        Tag rh = tag(1L, "RH");
        Tag finance = tag(2L, "Finance");
        Workflow available = workflow(7L, "Circuit disponible", List.of(rh, finance));
        Workflow other = workflow(8L, "Circuit historique", List.of(rh, finance));
        Workflow missingTag = workflow(9L, "RH uniquement", List.of(rh));
        when(workflows.getWorkflowsByUser("owner", "viewer")).thenReturn(new LinkedHashSet<>(List.of(available)));
        givenBooks(book(1L, "Premier", available), book(2L, "Deuxième", other), book(3L, "Exclu", missingTag));
        assertThat(run("type:signBook", "tag:1", "tag:2")).extracting(UiSearchResult::getTitle)
                .containsExactly("Premier", "Deuxième");
    }

    @Test
    void standaloneRequestsAreSearchableByTheirOwnTagsAndParent() {
        Tag parent = tag(1L, "Application");
        Tag child = tag(2L, "CRM");
        child.setParentTag(parent);
        SignBook standalone = book(1L, "Hors circuit", null);
        standalone.getTags().add(child);
        givenBooks(standalone, book(2L, "Sans tag", null));
        List<UiSearchResult> results = run("type:signBook", "tag:1");
        assertThat(results).extracting(UiSearchResult::getTitle).containsExactly("Hors circuit");
        assertThat(results.getFirst().getTags()).containsExactly(child);
    }

    @Test
    void parentTagSearchIncludesDescendantsAcrossWorkflowsFormsAndDocuments() {
        Tag root = tag(1L, "Formation");
        Tag child = tag(2L, "Alternance");
        Tag leaf = tag(3L, "Contrat");
        child.setParentTag(root);
        leaf.setParentTag(child);
        Workflow available = workflow(7L, "Circuit", List.of(leaf));
        Workflow unrelated = workflow(8L, "Autre", List.of(tag(4L, "Finance")));
        Form form = new Form();
        form.setId(9L);
        form.setTitle("Formulaire");
        form.setWorkflow(available);
        when(workflows.getWorkflowsByUser("owner", "viewer")).thenReturn(new LinkedHashSet<>(List.of(available, unrelated)));
        when(forms.getFormsByUser("owner", "viewer")).thenReturn(List.of(form));
        givenBooks(book(1L, "Document", available), book(2L, "Exclu", unrelated));
        assertThat(run("tag:1")).extracting(UiSearchResult::getTitle)
                .containsExactly("Circuit", "Formulaire", "Document");
        assertThat(available.getTags()).containsExactly(leaf);
        assertThat(run("tag:1", "tag:4")).isEmpty();
    }

    @Test
    void formAssociationUsesItsTitleAndPreservesTagData() {
        Workflow workflow = workflow(7L, "Accueil", List.of(tag(1L, "<img src=x onerror=alert(1)>")));
        Form form = new Form();
        form.setId(3L);
        form.setTitle("Convention");
        form.setWorkflow(workflow);
        when(forms.getFormsByUser("owner", "viewer")).thenReturn(List.of(form));
        givenBooks(book(1L, "Annexe", workflow));
        List<UiSearchResult> results = run("text:Convention");
        assertThat(results).hasSize(2);
        assertThat(results.get(1).getRelatedTitle()).isEqualTo("Convention");
        assertThat(results.get(1).getTags()).extracting(Tag::getName).containsExactly("<img src=x onerror=alert(1)>");
    }

    @Test
    void literalReservedPrefixesAreSearchTextAndStatusRemainsData() {
        givenBooks(book(1L, "tag:RH", null));
        List<UiSearchResult> results = search.buildHomeSearchResults("owner", "viewer",
                requests("type:signBook", "text:tag:RH"), Locale.ENGLISH);
        assertThat(results).hasSize(1);
        assertThat(results.getFirst().getStatus()).isEqualTo("pending");
    }

    private List<UiSearchResult> run(String... values) {
        return search.buildHomeSearchResults("owner", "viewer", requests(values), Locale.FRENCH);
    }

    private List<UiSearchRequest> requests(String... values) {
        return Arrays.stream(values).map(value -> {
            UiSearchRequest request = new UiSearchRequest();
            request.setValue(value);
            return request;
        }).toList();
    }

    private void givenBooks(SignBook... items) {
        when(books.getSignBooks(eq("owner"), eq("viewer"), eq("all"), isNull(), isNull(), nullable(String.class),
                isNull(), isNull(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(items)));
    }

    private Workflow workflow(Long id, String title, List<Tag> tags) {
        Workflow workflow = new Workflow();
        workflow.setId(id);
        workflow.setDescription(title);
        workflow.setTags(tags);
        return workflow;
    }

    private Tag tag(Long id, String name) {
        Tag tag = new Tag(name, "#abcdef");
        tag.setId(id);
        return tag;
    }

    private SignBook book(Long id, String title, Workflow workflow) {
        SignBook book = new SignBook();
        book.setId(id);
        book.setSubject(title);
        book.setStatus(SignRequestStatus.pending);
        book.setCreateDate(new Date(1_700_000_000_000L));
        if (workflow != null) {
            LiveWorkflow live = new LiveWorkflow();
            live.setWorkflow(workflow);
            book.setLiveWorkflow(live);
        }
        return book;
    }
}
