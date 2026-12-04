package org.esupportail.esupsignature.service.utils.file;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.repository.SignBookRepository;

import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class NamingTemplate {
    private static final Pattern VARIABLE = Pattern.compile("\\[([\\w.-]+)]");

    private final SignBook signBook;
    private final SignRequest signRequest;
    private final User user;
    private final IntSupplier order;
    private final Date date = new Date();
    private final Map<String, String> values = new HashMap<>();

    public NamingTemplate(SignBook signBook, SignRequest signRequest, User user, IntSupplier order) {
        this.signBook = signBook;
        this.signRequest = signRequest;
        this.user = user;
        this.order = order;
    }

    public static int workflowOrder(SignBookRepository signBookRepository, Workflow workflow) {
        if (workflow != null && !Boolean.TRUE.equals(workflow.getFromCode())) {
            return signBookRepository.countByLiveWorkflowWorkflow(workflow);
        }
        return 0;
    }

    public String render(String template) {
        return replaceVariables(template, UnaryOperator.identity());
    }

    public String render(String template, Locale locale, Object[] args) {
        if (args.length == 0) {
            return render(template);
        }
        List<Object> arguments = new ArrayList<>(Arrays.asList(args));
        String pattern = replaceVariables(template, value -> {
            int index = arguments.size();
            arguments.add(value);
            return "{" + index + "}";
        });
        return new MessageFormat(pattern, locale).format(arguments.toArray());
    }

    private String replaceVariables(String template, UnaryOperator<String> replacement) {
        return VARIABLE.matcher(template).replaceAll(match -> {
            String value = values.computeIfAbsent(match.group(1), this::resolve);
            if (value == null) {
                return Matcher.quoteReplacement(match.group());
            }
            return Matcher.quoteReplacement(replacement.apply(value));
        });
    }

    private String resolve(String variable) {
        return switch (variable) {
            case "originalFileName" -> originalFileName();
            case "signedFileName" -> signedFileName();
            case "fileNameOnly" -> FilenameUtils.getBaseName(fileName());
            case "fileExtension" -> FilenameUtils.getExtension(fileName());
            case "title" -> title();
            case "id" -> id();
            case "workflowName", "worflowName" -> workflowName();
            case "user.name" -> userName();
            case "user.eppn" -> userEppn();
            case "user.initials" -> initials();
            case "UUID" -> UUID.randomUUID().toString();
            case "order" -> Integer.toString(order.getAsInt());
            case "timestamp" -> Long.toString(date.getTime());
            case "date-fr" -> new SimpleDateFormat("ddMMyyyyhhmm").format(date);
            case "date-en" -> new SimpleDateFormat("yyyyMMddhhmm").format(date);
            default -> null;
        };
    }

    private String originalFileName() {
        if (signRequest != null) {
            return firstFileName(signRequest.getOriginalDocuments());
        }
        return "";
    }

    private String signedFileName() {
        if (signRequest != null) {
            return firstFileName(signRequest.getSignedDocuments());
        }
        return "";
    }

    private String fileName() {
        String signedFileName = signedFileName();
        if (!signedFileName.isEmpty()) {
            return signedFileName;
        }
        return originalFileName();
    }

    private String firstFileName(List<Document> documents) {
        if (documents != null && !documents.isEmpty() && documents.getFirst() != null) {
            return StringUtils.defaultString(documents.getFirst().getFileName());
        }
        return "";
    }

    private String title() {
        if (signBook != null) {
            return StringUtils.defaultString(signBook.getSubject());
        }
        return "";
    }

    private String id() {
        if (signRequest != null) {
            return Objects.toString(signRequest.getId(), "");
        }
        if (signBook != null) {
            return Objects.toString(signBook.getId(), "");
        }
        return "";
    }

    private String workflowName() {
        if (signBook != null) {
            return StringUtils.defaultString(signBook.getWorkflowName());
        }
        return "";
    }

    private String userName() {
        if (user != null) {
            return (StringUtils.defaultString(user.getFirstname()) + " " + StringUtils.defaultString(user.getName())).trim();
        }
        return "";
    }

    private String userEppn() {
        if (user != null) {
            return StringUtils.defaultString(user.getEppn());
        }
        return "";
    }

    private String initials() {
        if (user != null) {
            return (StringUtils.left(StringUtils.defaultString(user.getName()), 1)
                    + StringUtils.left(StringUtils.defaultString(user.getFirstname()), 1)).toUpperCase(Locale.ROOT);
        }
        return "";
    }
}
