package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.Target;
import org.esupportail.esupsignature.entity.enums.DocumentIOType;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.exception.EsupSignatureRestException;
import org.esupportail.esupsignature.repository.TargetRepository;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessFactoryService;
import org.esupportail.esupsignature.service.utils.HttpAcceptUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

@Service
public class TargetService {

    private static final Logger logger = LoggerFactory.getLogger(TargetService.class);

    private final FsAccessFactoryService fsAccessFactoryService;
    private final TargetRepository targetRepository;
    private final MessageSource messageSource;
    @Value("${esup-signature.rest.connect-timeout:5000}")
    private int connectTimeout = 5000;
    @Value("${esup-signature.rest.read-timeout:10000}")
    private int readTimeout = 10000;

    public TargetService(FsAccessFactoryService fsAccessFactoryService, TargetRepository targetRepository, MessageSource messageSource) {
        this.fsAccessFactoryService = fsAccessFactoryService;
        this.targetRepository = targetRepository;
        this.messageSource = messageSource;
    }

    public Target getWorkflowTarget(Long workflowId, Long targetId) {
        return targetRepository.findByWorkflowIdAndTargetId(workflowId, targetId)
                .orElseThrow(() -> new AccessDeniedException("targetId"));
    }

    @Transactional
    public Target createTarget(String targetUri, Boolean sendDocument, Boolean sendReport, Boolean sendAttachment, Boolean sendZip) {
        Target target = new Target();
        target.setTargetUri(targetUri);
        target.setSendDocument(sendDocument);
        target.setSendReport(sendReport);
        target.setSendAttachment(sendAttachment);
        target.setSendZip(sendZip);
        targetRepository.save(target);
        return target;
    }

    public void sendRest(String target, String signRequestId, String status, String step, String userEppn, String comment) throws EsupSignatureFsException {
        ResponseEntity<String> response;
        if (connectTimeout <= 0 || readTimeout <= 0) {
            throw new IllegalStateException(messageSource.getMessage("target.rest.invalidTimeout", null, LocaleContextHolder.getLocale()));
        }
        SimpleClientHttpRequestFactory simpleClientHttpRequestFactory = new SimpleClientHttpRequestFactory();
        simpleClientHttpRequestFactory.setConnectTimeout(connectTimeout);
        simpleClientHttpRequestFactory.setReadTimeout(readTimeout);
        DefaultUriBuilderFactory defaultUriBuilderFactory = new DefaultUriBuilderFactory();
        defaultUriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.URI_COMPONENT);
        RestClient restClient = RestClient.builder()
                .uriBuilderFactory(defaultUriBuilderFactory)
                .requestFactory(simpleClientHttpRequestFactory)
                .defaultStatusHandler(new DefaultResponseErrorHandler())
                .build();
        UriComponents targetUri = UriComponentsBuilder.fromUriString(target)
                .queryParam("signRequestId", signRequestId)
                .queryParam("status", status)
                .queryParam("step", step)
                .queryParam("userEppn", userEppn)
                .queryParam("comment", comment)
                .build();
        boolean sendOk = false;
        try {
            response = restClient.get().uri(targetUri.toUri())
                    .accept(HttpAcceptUtils.forResponseType(String.class))
                    .retrieve().toEntity(String.class);
            if(response.getStatusCode().equals(HttpStatus.OK)) {
                sendOk = true;
            } else {
                logger.error("REST GET failed for host {}, request {}, status {}, step {}: HTTP {}", targetUri.getHost(), signRequestId, status, step, response.getStatusCode());
            }
        } catch (Exception e) {
            logger.error("REST GET failed for host {}, request {}, status {}, step {}", targetUri.getHost(), signRequestId, status, step, e);
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ObjectMapper objectMapper = new ObjectMapper();
            HttpEntity<String> postRequest = new HttpEntity<>(objectMapper.writeValueAsString(targetUri.getQueryParams().toSingleValueMap()), headers);
            response = restClient.post().uri(target)
                    .headers(httpHeaders -> httpHeaders.addAll(postRequest.getHeaders()))
                    .body(postRequest.getBody())
                    .accept(HttpAcceptUtils.forResponseType(String.class))
                    .retrieve().toEntity(String.class);
            if(response.getStatusCode().equals(HttpStatus.OK)) {
                sendOk = true;
            } else {
                logger.error("REST POST failed for host {}, request {}, status {}, step {}: HTTP {}", targetUri.getHost(), signRequestId, status, step, response.getStatusCode());
            }
        } catch (Exception e) {
            logger.error("REST POST failed for host {}, request {}, status {}, step {}", targetUri.getHost(), signRequestId, status, step, e);
        }
        if(!sendOk) {
            throw new EsupSignatureRestException(messageSource.getMessage("target.rest.unavailable", null, LocaleContextHolder.getLocale()));
        }
    }

    @Transactional
    public void copyTargets(List<Target> targets, SignBook signBook, List<String> targetEmails) throws EsupSignatureFsException {
        for(Target target : targets) {
            if(signBook.getLiveWorkflow().getTargets().stream().noneMatch(t -> t != null && t.getTargetUri().equals(target.getTargetUri()))
                    && target.getTargetUri() != null && !target.getTargetUri().isEmpty() && !target.getTargetUri().equals("mailto:")
                    && fsAccessFactoryService.getPathIOType(target.getTargetUri()) != DocumentIOType.mail) {
                signBook.getLiveWorkflow().getTargets().add(createTarget(target.getTargetUri(), target.getSendDocument(), target.getSendReport(), target.getSendAttachment(), target.getSendZip()));
            }
        }
        signBook.getLiveWorkflow().getTargets().addAll(addTargetEmails(targetEmails, targets));
    }

    @Transactional
    public List<Target> addTargetEmails(List<String> targetEmails, List<Target> targets) throws EsupSignatureFsException {
        List<Target> targetsCreated = new ArrayList<>();
        List<String> targetEmailsToAdd = new ArrayList<>();
        for(Target target1 : targets) {
            if(!target1.getTargetUri().equals("mailto:") && fsAccessFactoryService.getPathIOType(target1.getTargetUri()).equals(DocumentIOType.mail)) {
                for(String targetEmail : target1.getTargetUri().replace("mailto:", "").split(",")) {
                    if (!targetEmailsToAdd.toString().contains(targetEmail)) {
                        targetEmailsToAdd.add(targetEmail);
                        targetsCreated.add(createTarget("mailto:" + targetEmail, target1.getSendDocument(), target1.getSendReport(), target1.getSendAttachment(), target1.getSendZip()));
                    }
                }
            }
        }
        if(targetEmails != null) {
            for (String targetEmail : targetEmails) {
                if (!targetEmailsToAdd.toString().contains(targetEmail)) {
                    targetEmailsToAdd.add(targetEmail);
                    targetsCreated.add(createTarget("mailto:" + targetEmail, true, false, false, false));
                }
            }
        }
        return targetsCreated;
    }

    public void delete(Target target) {
        targetRepository.delete(target);
    }

    @Transactional
    public void toggleSendDocument(Long workflowId, Long targetId) {
        Target target = getWorkflowTarget(workflowId, targetId);
        target.setSendDocument(!target.getSendDocument());
        checkSendZip(target);
    }

    @Transactional
    public void toggleSendReport(Long workflowId, Long targetId) {
        Target target = getWorkflowTarget(workflowId, targetId);
        target.setSendReport(!target.getSendReport());
        checkSendZip(target);
    }

    @Transactional
    public void toggleSendAttachment(Long workflowId, Long targetId) {
        Target target = getWorkflowTarget(workflowId, targetId);
        target.setSendAttachment(!target.getSendAttachment());
        checkSendZip(target);
    }

    public void checkSendZip(Target target) {
        if(!target.getSendAttachment() && !target.getSendReport() && ! target.getSendDocument()) {
            target.setSendZip(false);
        }
    }

    @Transactional
    public void toggleSendZip(Long workflowId, Long targetId) {
        Target target = getWorkflowTarget(workflowId, targetId);
        target.setSendZip(!target.getSendZip());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void forceSave(Target target) {
        targetRepository.save(target);
    }

}
