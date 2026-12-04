package org.esupportail.esupsignature.web.controller.admin;

import org.thymeleaf.spring6.SpringTemplateEngine;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.jsoup.nodes.Document;
import org.jsoup.Jsoup;
import java.util.Locale;
import java.util.Set;

import java.util.List;
import java.util.Map;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.repository.TagRepository;
import org.esupportail.esupsignature.service.TagService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.bind.WebDataBinder;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TagAdminControllerTest {
    @Test
    void requestTagWidgetIsAbsentWhenNoOptionsAreAvailable() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("selection", new org.esupportail.esupsignature.dto.page.user.signbook.RequestTagSelectionDto());
        context.setVariable("selectId", "es-test-request-tags");
        assertThat(Jsoup.parse(engine.process("fragments/widgets/tags", Set.of("requestTags"), context)).select("select, label")).isEmpty();
    }

    @Test
    void workflowEditorWarnsAboutExistingParentAssociations() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        Tag parent = new Tag("Application", "blue");
        parent.setId(1L);
        Tag child = new Tag("CRM", "red");
        child.setId(2L);
        context.setVariable("allTags", List.of(parent, child));
        context.setVariable("selectedTagIds", List.of(1L));
        context.setVariable("parentTagIds", Set.of(1L));
        Document document = Jsoup.parse(engine.process("admin/workflows/update", Set.of("#es-id-workflow-section-tags"), context));
        assertThat(document.select(".alert-warning")).hasSize(1);
        assertThat(document.select(".alert-warning strong").text()).isEqualTo("Application");
        assertThat(document.select("#es-id-tags option[selected]").attr("value")).isEqualTo("1");
        context.setVariable("selectedTagIds", List.of(2L));
        document = Jsoup.parse(engine.process("admin/workflows/update", Set.of("#es-id-workflow-section-tags"), context));
        assertThat(document.select(".alert-warning")).isEmpty();
    }

    @Test
    void parentSelectorAlwaysRendersEscapedPaths() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        Tag parent = new Tag("Formation <test>", "blue");
        parent.setId(1L);
        context.setVariable("parentTags", List.of(parent));
        context.setVariable("tagLabels", Map.of(1L, "Formation <test>"));
        String html = engine.process("admin/tags/list", Set.of("#es-tag-new-parent-group"), context);
        Document document = Jsoup.parse(html);
        assertThat(document.select("#es-tag-new-parent option[value=1]").text()).isEqualTo("Formation <test>");
        assertThat(document.select("#es-tag-new-parent test")).isEmpty();

    }

    @Test
    void hierarchyKeepsPaginationAndSuppliesOnlyRootParents() {
        TagRepository repository = mock(TagRepository.class);
        TagService service = new TagService(repository);
        Tag parent = new Tag("Formation", "blue");
        parent.setId(1L);
        Tag child = new Tag("Alternance", "green");
        child.setId(2L);
        child.setParentTag(parent);
        Pageable pageable = PageRequest.of(1, 1);
        when(repository.findAll(Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(child, parent)));
        ExtendedModelMap model = new ExtendedModelMap();
        new TagAdminController(service, new StaticMessageSource()).list(model, pageable);
        assertThat(model.get("parentTags")).isEqualTo(List.of(parent));
        assertThat(((PageImpl<?>) model.get("tags")).getContent().get(0)).isSameAs(child);
        assertThat(model.get("tagLabels")).isEqualTo(Map.of(1L, "Formation", 2L, "Formation - Alternance"));
    }

    @Test
    void emptyHierarchyKeepsParentSelectorAvailable() {
        TagRepository repository = mock(TagRepository.class);
        TagService service = new TagService(repository);
        when(repository.findAll(Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        ExtendedModelMap model = new ExtendedModelMap();
        new TagAdminController(service, new StaticMessageSource()).list(model, PageRequest.of(0, 10));
        assertThat(model.get("parentTags")).isEqualTo(List.of());
        assertThat(((PageImpl<?>) model.get("tags")).getTotalElements()).isZero();
        assertThat(model.get("tagLabels")).isEqualTo(Map.of());
    }

    @Test
    void bindingCannotOverwriteIdentityOrBypassParentValidation() {
        Tag tag = new Tag();
        WebDataBinder binder = new WebDataBinder(tag);
        new TagAdminController(null, new StaticMessageSource()).initBinder(binder);
        binder.bind(new MutablePropertyValues(Map.of("name", "Formation", "id", "99", "parentTag.id", "99")));
        assertThat(tag.getName()).isEqualTo("Formation");
        assertThat(tag.getId()).isNull();
        assertThat(tag.getParentTag()).isNull();
    }
}
