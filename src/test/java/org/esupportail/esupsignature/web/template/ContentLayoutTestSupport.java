package org.esupportail.esupsignature.web.template;

import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.springframework.context.MessageSource;
import org.thymeleaf.IEngineConfiguration;
import org.thymeleaf.context.IContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresource.ITemplateResource;
import org.thymeleaf.templateresource.StringTemplateResource;

import java.util.Map;

final class ContentLayoutTestSupport {
    private ContentLayoutTestSupport() {
    }

    static String render(String source, IContext context) {
        return render(source, context, Map.of());
    }

    static String render(String source, IContext context, Map<String, String> fragments) {
        return render(source, context, fragments, null);
    }

    static String render(String source, IContext context, Map<String, String> fragments, MessageSource messages) {
        ClassLoaderTemplateResolver resources = new ClassLoaderTemplateResolver() {
            @Override
            protected ITemplateResource computeTemplateResource(IEngineConfiguration configuration, String ownerTemplate,
                    String template, String resourceName, String characterEncoding, Map<String, Object> attributes) {
                if (template.equals("content-fixture")) {
                    return new StringTemplateResource(source);
                }
                if (fragments.containsKey(template)) {
                    return new StringTemplateResource(fragments.get(template));
                }
                return super.computeTemplateResource(configuration, ownerTemplate, template, resourceName, characterEncoding, attributes);
            }
        };
        resources.setPrefix("templates/");
        resources.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.setTemplateResolver(resources);
        if (messages != null) {
            engine.setTemplateEngineMessageSource(messages);
        }
        return engine.process("content-fixture", context);
    }
}
