package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.repository.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.Workflow;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookTagColumnDto;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TagServiceTest {
    private TagRepository repository;
    private TagService service;

    @BeforeEach
    void setup() {
        repository = mock(TagRepository.class);
        service = new TagService(repository);
    }

    @Test
    void displayedTagNamesCapitalizeOnlyEachTagsFirstLetter() {
        Tag parent = tag(1L, "équipes RH");
        Tag child = tag(2L, "gestion de paie");
        child.setParentTag(parent);
        assertThat(service.getDisplayName(parent)).isEqualTo("Équipes RH");
        assertThat(service.getDisplayName(child)).isEqualTo("Équipes RH - Gestion de paie");
        assertThat(child.getName()).isEqualTo("gestion de paie");
    }

    @Test
    void hierarchyMovesAndDetachesWithoutChangingIdentity() {
        Tag parent = tag(1L, "Formation");
        Tag child = tag(2L, "Alternance");
        parent.setColor("#345678");
        when(repository.findById(1L)).thenReturn(Optional.of(parent));
        when(repository.findById(2L)).thenReturn(Optional.of(child));
        service.updateTag(2L, new Tag("Alternance", "blue"), 1L);
        assertThat(service.getDisplayName(child)).isEqualTo("Formation - Alternance");
        assertThat(child.getId()).isEqualTo(2L);
        assertThat(child.getColor()).isEqualTo("#345678");
        parent.setColor("#234567");
        assertThat(child.getDisplayColor()).isEqualTo("#234567");
        service.updateTag(2L, new Tag("Alternance", "blue"), null);
        assertThat(child.getParentTag()).isNull();
        assertThat(child.getColor()).isEqualTo("blue");
    }

    @Test
    void rejectsSelfParentDescendantAndExistingCycle() {
        Tag parent = tag(1L, "Formation");
        Tag child = tag(2L, "Alternance");
        child.setParentTag(parent);
        when(repository.findById(1L)).thenReturn(Optional.of(parent));
        when(repository.findById(2L)).thenReturn(Optional.of(child));
        assertThatThrownBy(() -> service.updateTag(1L, parent, 1L))
                .hasMessage("admin.tags.error.cycle");
        assertThatThrownBy(() -> service.updateTag(1L, parent, 2L))
                .hasMessage("admin.tags.error.cycle");
        parent.setParentTag(child);
        assertThatThrownBy(() -> service.createTag(new Tag(), 2L))
                .hasMessage("admin.tags.error.cycle");
        assertThat(service.getDisplayName(child)).isEqualTo("Formation - Alternance");
    }

    @Test
    void rejectsGrandchildrenAndMovingAParentBelowAnotherRoot() {
        Tag root = tag(1L, "Formation");
        Tag child = tag(2L, "Alternance");
        child.setParentTag(root);
        Tag otherRoot = tag(3L, "Autre");
        when(repository.findById(1L)).thenReturn(Optional.of(root));
        when(repository.findById(2L)).thenReturn(Optional.of(child));
        when(repository.findById(3L)).thenReturn(Optional.of(otherRoot));
        when(repository.existsByParentTagId(1L)).thenReturn(true);
        assertThatThrownBy(() -> service.createTag(new Tag("Sous-niveau", "blue"), 2L))
                .hasMessage("admin.tags.error.depth");
        assertThatThrownBy(() -> service.updateTag(3L, otherRoot, 2L))
                .hasMessage("admin.tags.error.depth");
        assertThatThrownBy(() -> service.updateTag(1L, root, 3L))
                .hasMessage("admin.tags.error.depth");
        assertThat(root.getParentTag()).isNull();
        assertThat(otherRoot.getParentTag()).isNull();
        verify(repository, never()).save(any());
        service.updateTag(1L, new Tag("Formation renommée", "blue"), null);
        assertThat(root.getName()).isEqualTo("Formation renommée");
    }

    @Test
    void creationValidatesParentAndResetsSubmittedIdentity() {
        Tag parent = tag(1L, "Formation");
        when(repository.findById(1L)).thenReturn(Optional.of(parent));
        when(repository.save(any(Tag.class))).thenAnswer(invocation -> invocation.getArgument(0));
        Tag child = tag(99L, "Alternance");
        child.setColor("#123456");
        child.setParentTag(parent);
        service.createTag(child, 1L);
        assertThat(child.getId()).isNull();
        assertThat(child.getParentTag()).isSameAs(parent);
        assertThat(child.getColor()).isEqualTo(parent.getColor());
        assertThatThrownBy(() -> service.createTag(new Tag(), 10L))
                .hasMessage("admin.tags.error.parent");
    }

    @Test
    void preventsDeletingParentsAndTagsAssociatedWithWorkflows() {
        Tag tag = tag(1L, "Formation");
        when(repository.findById(1L)).thenReturn(Optional.of(tag));
        when(repository.existsByParentTagId(1L)).thenReturn(true);
        assertThatThrownBy(() -> service.deleteTag(1L)).hasMessage("admin.tags.error.used");
        when(repository.existsByParentTagId(1L)).thenReturn(false);
        when(repository.isUsedByWorkflow(1L)).thenReturn(true);
        assertThatThrownBy(() -> service.deleteTag(1L)).hasMessage("admin.tags.error.used");
        verify(repository, never()).delete(any());
        when(repository.isUsedByWorkflow(1L)).thenReturn(false);
        service.deleteTag(1L);
        verify(repository).delete(tag);
    }

    @Test
    void filtersMatchAncestorsAtEveryDepthAndRequireEverySelectedBranch() {
        Tag root = tag(1L, "Formation");
        Tag child = tag(2L, "Alternance");
        Tag leaf = tag(3L, "Contrat");
        Tag other = tag(4L, "Finance");
        child.setParentTag(root);
        leaf.setParentTag(child);
        List<Tag> assigned = List.of(leaf);
        assertThat(TagService.matchesTags(assigned, List.of(1L))).isTrue();
        assertThat(TagService.matchesTags(assigned, List.of(2L, 3L))).isTrue();
        assertThat(TagService.matchesTags(assigned, List.of(1L, 4L))).isFalse();
        assertThat(TagService.matchesTags(List.of(leaf, other), List.of(1L, 4L))).isTrue();
        assertThat(TagService.matchesTags(List.of(root), List.of(3L))).isFalse();
        assertThat(TagService.matchesTags(null, List.of(1L))).isFalse();
        assertThat(TagService.matchesTags(List.of(), List.of())).isTrue();
        root.setParentTag(leaf);
        assertThat(TagService.matchesTags(assigned, List.of(99L))).isFalse();
        assertThat(assigned).containsExactly(leaf);
    }

    @Test
    void columnsIncludeOnlyRootsAndPreserveLegacyDescendants() {
        Tag application = tag(10L, "Application");
        Tag crm = tag(11L, "CRM");
        Tag type = tag(12L, "Type");
        Tag certificate = tag(13L, "Certificat");
        Tag simple = tag(14L, "Urgent");
        crm.setParentTag(application);
        type.setParentTag(application);
        certificate.setParentTag(type);
        when(repository.findAll(Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(application, crm, type, certificate, simple)));
        List<SignBookTagColumnDto> columns = service.getSignBookTagColumns(Map.of(10L, 12L));
        assertThat(columns).extracting(SignBookTagColumnDto::getId).containsExactly(10L);
        assertThat(columns.get(0).getTags()).extracting(SignBookTagColumnDto.TagDto::getName)
                .containsExactly("CRM", "Type", "Type - Certificat");
        assertThat(columns.get(0).getSelectedTagId()).isEqualTo(12L);
        assertThat(service.getTagFilterBranches(Map.of(10L, 12L))).containsExactly(List.of(12L, 13L));
        assertThat(service.getTagFilterBranches(Map.of(12L, 11L))).containsExactly(List.of());
        Map<Long, List<SignBookTagColumnDto.TagDto>> values = TagService.getTagColumnValues(List.of(certificate));
        assertThat(values.get(10L)).extracting(SignBookTagColumnDto.TagDto::getName).containsExactly("Type - Certificat");
        assertThat(values).doesNotContainKeys(12L, 13L);
        assertThat(service.getTagFilterBranches(Map.of(12L, 13L))).containsExactly(List.of());
    }

    @Test
    void columnFiltersIgnoreUnrelatedParametersAndRejectMalformedOrStaleSelections() {
        assertThat(service.getColumnFilters(Map.of("page", "2", "tagFilter.10", "11", "tagFilter.12", "")))
                .isEqualTo(Map.of(10L, 11L));
        assertThat(service.getColumnFilters(Map.of("tagFilter.bad", "value"))).isEqualTo(Map.of(-1L, -1L));
        assertThat(service.getTagFilterBranches(Map.of())).isEmpty();
    }

    @Test
    void workflowParentsCanBeKeptOrRemovedButCannotBeNewlyAssigned() {
        Tag parent = tag(1L, "Application");
        Tag child = tag(2L, "CRM");
        child.setParentTag(parent);
        when(repository.findParentTagIds()).thenReturn(Set.of(1L));
        when(repository.findAll(Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(parent, child)));
        assertThatThrownBy(() -> service.validateWorkflowTags(List.of(parent), List.of()))
                .hasMessage("admin.tags.error.workflowParent");
        service.validateWorkflowTags(List.of(parent, child), List.of(parent));
        service.validateWorkflowTags(List.of(child), List.of(parent));
        assertThat(service.getWorkflowTagOptions(List.of())).containsExactly(child);
        assertThat(service.getWorkflowTagOptions(List.of(parent))).containsExactly(parent, child);
    }

    @Test
    void requestPermissionCanOnlyBeSavedOnAnExistingParent() {
        Tag parent = tag(1L, "Application");
        Tag child = tag(2L, "CRM");
        child.setParentTag(parent);
        Tag submitted = new Tag("Updated", "blue");
        submitted.setAvailableForRequests(true);
        when(repository.findById(1L)).thenReturn(Optional.of(parent));
        when(repository.findById(2L)).thenReturn(Optional.of(child));
        when(repository.existsByParentTagId(1L)).thenReturn(true);
        service.updateTag(1L, submitted, null);
        assertThat(parent.isAvailableForRequests()).isTrue();
        service.updateTag(2L, submitted, 1L);
        assertThat(child.isAvailableForRequests()).isFalse();
        submitted.setAvailableForRequests(true);
        service.createTag(submitted, null);
        assertThat(submitted.isAvailableForRequests()).isFalse();
    }

    @Test
    void requestTagsRequireAnAuthorizedParentAndKeepExistingAssignmentsAfterRevocation() {
        Tag parent = tag(1L, "Application");
        Tag child = tag(2L, "CRM");
        child.setParentTag(parent);
        Tag simple = tag(3L, "Urgent");
        child.setAvailableForRequests(true);
        simple.setAvailableForRequests(true);
        SignBook signBook = new SignBook();
        when(repository.findParentTagIds()).thenReturn(Set.of(1L));
        when(repository.findWithParentByIdIn(any())).thenAnswer(invocation -> {
            java.util.Collection<Long> ids = invocation.getArgument(0);
            return List.of(parent, child, simple).stream().filter(tag -> ids.contains(tag.getId())).toList();
        });
        assertThatThrownBy(() -> service.resolveRequestTags(signBook, List.of(2L)))
                .hasMessage("signbooks.tags.error.forbidden");
        assertThatThrownBy(() -> service.resolveRequestTags(signBook, List.of(3L)))
                .hasMessage("signbooks.tags.error.forbidden");
        parent.setAvailableForRequests(true);
        assertThat(service.resolveRequestTags(signBook, List.of(2L, 2L))).containsExactly(child);
        assertThat(service.resolveRequestTags(signBook, List.of(999L, 2L), true)).containsExactly(child);
        assertThat(service.resolveRequestTags(signBook, List.of(999L), true)).isEmpty();
        assertThatThrownBy(() -> service.resolveRequestTags(signBook, List.of(999L)))
                .hasMessage("signbooks.tags.error.forbidden");
        assertThatThrownBy(() -> service.resolveRequestTags(signBook, List.of(1L), true))
                .hasMessage("signbooks.tags.error.forbidden");
        signBook.getTags().add(child);
        parent.setAvailableForRequests(false);
        assertThat(service.resolveRequestTags(signBook, List.of(2L))).containsExactly(child);
        assertThat(service.resolveRequestTags(signBook, null)).isEmpty();
        assertThat(signBook.getTags()).containsExactly(child);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(new Workflow());
        signBook.setLiveWorkflow(liveWorkflow);
        assertThatThrownBy(() -> service.resolveRequestTags(signBook, List.of(2L)))
                .hasMessage("signbooks.tags.error.workflow");
        verify(repository, never()).findById(any());
    }

    @Test
    void requestAssociationsPreventDeletingTheirTag() {
        Tag tag = tag(1L, "Urgent");
        when(repository.findById(1L)).thenReturn(Optional.of(tag));
        when(repository.isUsedBySignBook(1L)).thenReturn(true);
        assertThatThrownBy(() -> service.deleteTag(1L)).hasMessage("admin.tags.error.used");
        verify(repository, never()).delete(any());
    }

    private Tag tag(Long id, String name) {
        Tag tag = new Tag(name, "blue");
        tag.setId(id);
        return tag;
    }
}
