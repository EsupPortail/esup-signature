package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.projection.jpa.SignRequestWorkflowProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.WsAccessTokenWorkflowProjectionDto;
import org.esupportail.esupsignature.dto.ui.global.WsAccessTokenViewDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WsAccessToken;
import org.esupportail.esupsignature.repository.WsAccessTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;

@Service
public class WsAccessTokenService {

    private final WsAccessTokenRepository wsAccessTokenRepository;

    private final SignRequestService signRequestService;

    private final WorkflowService workflowService;

    private final UserService userService;

    public WsAccessTokenService(WsAccessTokenRepository wsAccessTokenRepository, SignRequestService signRequestService, WorkflowService workflowService, UserService userService) {
        this.wsAccessTokenRepository = wsAccessTokenRepository;
        this.signRequestService = signRequestService;
        this.workflowService = workflowService;
        this.userService = userService;
    }

    @Transactional(readOnly = true)
    public boolean isAllAccess(String token) {
        return allAccess(token);
    }

    @Transactional(readOnly = true)
    public boolean isTokenExist(String token) {
        return allAccess(token) || (StringUtils.hasText(token) && wsAccessTokenRepository.existsByToken(token));
    }

    @Transactional(readOnly = true)
    public boolean createWorkflowAccess(String id, String token) {
        if (allAccess(token)) return true;
        Long workflowId = workflowService.getIdByIdOrToken(id);
        return StringUtils.hasText(token) && workflowId != null && wsAccessTokenRepository.existsCreateAccess(workflowId, token);
    }

    @Transactional(readOnly = true)
    public boolean workflowCsv(String id, String csvToken) {
        if (!StringUtils.hasText(csvToken)) {
            return false;
        }
        Workflow workflow = workflowService.getByIdOrToken(id);
        User user = userService.getByAccessToken(csvToken);
        return user != null && (workflow.getManagers().contains(user.getEmail()) || user.getRoles().contains(workflow.getManagerRole()));
    }

    @Transactional(readOnly = true)
    public boolean readWorkflowAccess(Long id, String token) {
        if (allAccess(token)) return true;
        SignRequestWorkflowProjectionDto context = signRequestService.getWorkflowContext(id);
        return StringUtils.hasText(token) && context != null && wsAccessTokenRepository.existsReadAccess(context.getWorkflowId(), token);
    }

    @Transactional(readOnly = true)
    public boolean updateWorkflowAccess(Long id, String token) {
        if (allAccess(token)) return true;
        SignRequestWorkflowProjectionDto context = signRequestService.getWorkflowContext(id);
        return StringUtils.hasText(token) && context != null && wsAccessTokenRepository.existsUpdateAccess(context.getWorkflowId(), token);
    }

    @Transactional(readOnly = true)
    public boolean allAccess(String token) {
        return !wsAccessTokenRepository.existsByTokenIsNotNull()
                || (StringUtils.hasText(token) && wsAccessTokenRepository.existsGlobalReadAccessByToken(token));
    }

    @Transactional(readOnly = true)
    public List<WsAccessTokenViewDto> getAllViews() {
        Map<Long, WsAccessTokenViewDto> views = new LinkedHashMap<>();
        for (WsAccessTokenWorkflowProjectionDto row : wsAccessTokenRepository.findAllViews()) {
            WsAccessTokenViewDto view = views.computeIfAbsent(row.getId(), id -> {
                WsAccessTokenViewDto dto = new WsAccessTokenViewDto();
                dto.setId(id);
                dto.setAppName(row.getAppName());
                dto.setToken(row.getToken());
                return dto;
            });
            if (row.getWorkflowId() != null) {
                view.getWorkflows().add(new WsAccessTokenViewDto.WorkflowDto(row.getWorkflowId(), row.getWorkflowDescription()));
            }
        }
        return new ArrayList<>(views.values());
    }

    @Transactional(readOnly = true)
    public boolean hasGlobalToken() {
        return wsAccessTokenRepository.existsByWorkflowsEmptyAndTokenIsNotNull();
    }

    @Transactional
    public void delete(Long wsAccessTokenId) {
        WsAccessToken wsAccessToken = wsAccessTokenRepository.findById(wsAccessTokenId).get();
        wsAccessTokenRepository.delete(wsAccessToken);
    }

    @Transactional
    public boolean createDefaultWsAccessToken() {
        if(!hasGlobalToken()) {
            WsAccessToken wsAccessToken = new WsAccessToken();
            wsAccessToken.setToken(UUID.randomUUID().toString());
            wsAccessTokenRepository.save(wsAccessToken);
            return true;
        }
        return false;
    }

    @Transactional
    public void createToken(String appName, List<Long> workflowIds) {
        WsAccessToken wsAccessToken = new WsAccessToken();
        wsAccessToken.setAppName(appName);
        if(workflowIds.stream().noneMatch(workflowId -> workflowId.equals(0L))) {
            for(Long workflowId : workflowIds) {
                wsAccessToken.getWorkflows().add(workflowService.getById(workflowId));
            }
        }
        wsAccessToken.setToken(UUID.randomUUID().toString());
        wsAccessTokenRepository.save(wsAccessToken);
    }

    @Transactional
    public void renew(Long wsAccessTokenId) {
        WsAccessToken wsAccessToken = wsAccessTokenRepository.findById(wsAccessTokenId).get();
        wsAccessToken.setToken(UUID.randomUUID().toString());
        wsAccessToken.setPublicAccess(false);
    }

    @Transactional
    public void updateToken(Long wsAccessTokenId, String appName, List<Long> workflowIds) {
        WsAccessToken wsAccessToken = wsAccessTokenRepository.findById(wsAccessTokenId).get();
        wsAccessToken.setAppName(appName);
        wsAccessToken.getWorkflows().clear();
        if(workflowIds.stream().noneMatch(workflowId -> workflowId.equals(0L))) {
            for(Long workflowId : workflowIds) {
                wsAccessToken.getWorkflows().add(workflowService.getById(workflowId));
            }
        }
    }

}
