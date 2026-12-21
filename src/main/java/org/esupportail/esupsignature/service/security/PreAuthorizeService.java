package org.esupportail.esupsignature.service.security;

import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.service.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class PreAuthorizeService {

    private final UserService userService;
    private final SignBookService signBookService;
    private final DataService dataService;
    private final SignRequestService signRequestService;
    private final DocumentService documentService;
    private final CommentService commentService;
    private final WorkflowService workflowService;
    private final FormService formService;
    private final ReportService reportService;
    private final UserShareService userShareService;

    public PreAuthorizeService(UserService userService, SignBookService signBookService, DataService dataService, SignRequestService signRequestService, DocumentService documentService, CommentService commentService, WorkflowService workflowService, FormService formService, ReportService reportService, UserShareService userShareService) {
        this.userService = userService;
        this.signBookService = signBookService;
        this.dataService = dataService;
        this.signRequestService = signRequestService;
        this.documentService = documentService;
        this.commentService = commentService;
        this.workflowService = workflowService;
        this.formService = formService;
        this.reportService = reportService;
        this.userShareService = userShareService;
    }

    public boolean notInShare(String userEppn, String authUserEppn) {
        return userEppn.equals(authUserEppn);
    }

    public boolean isManager(String userEppn) {
        if(userEppn != null) {
            User user = userService.getByEppn(userEppn);
            return !user.getManagersRoles().isEmpty();
        }
        return false;
    }

    public boolean workflowManage(Long id, String userEppn) {
        if(userEppn != null) {
            return workflowService.checkWorkflowManageRights(id, userEppn);
        }
        return false;
    }

    public boolean signBookView(Long id, String userEppn, String authUserEppn) {
        if(userEppn != null && authUserEppn != null) {
            return signBookService.checkUserViewRights(userEppn, authUserEppn, id);
        }
        return false;
    }

    public boolean documentCreator(Long documentId, String authUserEppn) {
        Document document = documentService.getById(documentId);
        SignRequest signRequest = signRequestService.getById(document.getParentId());
        return signRequest.getCreateBy().getEppn().equals(authUserEppn);
    }

    public boolean draftDocumentCreator(Long documentId, String userEppn) {
        if (documentId == null || userEppn == null) {
            return false;
        }
        Document document = documentService.getById(documentId);
        if (document == null || document.getParentId() == null) {
            return false;
        }
        SignRequest signRequest = signRequestService.getById(document.getParentId());
        return signRequest != null
                && SignRequestStatus.draft.equals(signRequest.getStatus())
                && signRequest.getParentSignBook() != null
                && signRequest.getParentSignBook().getCreateBy() != null
                && userEppn.equals(signRequest.getParentSignBook().getCreateBy().getEppn());
    }

    public boolean documentView(Long documentId, String userEppn, String authUserEppn) {
        Document document = documentService.getById(documentId);
        if(signRequestService.getById(document.getParentId()) != null) {
            return signRequestView(document.getParentId(), userEppn, authUserEppn);
        }
        return false;
    }

    public boolean signBookCreator(Long id, String userEppn) {
        SignBook signBook = signBookService.getById(id);
        return signBook != null && signBook.getCreateBy().getEppn().equals(userEppn);
    }

    public boolean signBookSendOtp(Long id, String userEppn) {
        SignBook signBook = signBookService.getById(id);
        User user = userService.getByEppn(userEppn);
        return signBook != null && (signBook.getCreateBy().getEppn().equals(userEppn)
                || signBook.getLiveWorkflow().getWorkflow().getManagers().contains(user.getEmail())
                || signBook.getLiveWorkflow().getWorkflow().getDashboardRoles().stream().anyMatch(user.getRoles()::contains)
                || user.getRoles().contains("ROLE_ADMIN"));
    }

    public boolean signBookDelete(Long id, String userEppn) {
        return userEppn != null && (signBookService.canInitiatorDelete(signBookService.getById(id), userEppn)
                || signBookManage(id, userEppn));
    }

    public boolean signBookManage(Long id, String userEppn) {
        if(userEppn != null) {
            return signBookService.checkUserManageRights(id, userEppn);
        }
        return false;
    }

    public boolean signBookUpdate(Long id, String userEppn) {
        if (userEppn != null) {
            return signBookService.checkUserUpdateRights(id, userEppn);
        }
        return false;
    }

    public boolean signRequestManager(Long id, String userEppn) {
        if(userEppn != null) {
            SignRequest signRequest = signRequestService.getById(id);
            if(signRequest != null) {
                return signBookService.checkUserManageRights(signRequest.getParentSignBook().getId(), userEppn);
            }
        }
        return false;
    }

    public boolean signRequestSpotUpdate(Long id, String userEppn) {
        return userEppn != null && signRequestService.canManageSpots(signRequestService.getById(id))
                && signRequestManager(id, userEppn);
    }

    public boolean signRequestCommentDelete(Long id, Long commentId, String userEppn) {
        if (userEppn == null || id == null || commentId == null) {
            return false;
        }
        SignRequest signRequest = signRequestService.getById(id);
        if (signRequest == null || signRequest.hasExpired()
                || (signRequest.getStatus() != SignRequestStatus.draft
                    && signRequest.getStatus() != SignRequestStatus.pending)) {
            return false;
        }
        Comment comment;
        try {
            comment = commentService.getById(commentId);
        } catch (RuntimeException e) {
            return false;
        }
        boolean commentBelongsToSignRequest = signRequest.getComments() != null
                && signRequest.getComments().contains(comment);
        boolean managerAllowed = signRequest.getCreateBy().getEppn().equals(userEppn)
                || isManager(userEppn, signRequest.getParentSignBook());
        boolean creatorAllowed = comment.getCreateBy() != null
                && userEppn.equals(comment.getCreateBy().getEppn());
        return commentBelongsToSignRequest && (managerAllowed || creatorAllowed);
    }

    public boolean signRequestDelete(Long id, String userEppn) {
        if(userEppn != null) {
            SignRequest signRequest = signRequestService.getById(id);
            if(signRequest != null) {
                boolean isManager = isManager(userEppn, signRequest.getParentSignBook());
                return signRequestService.canInitiatorDelete(signRequest, userEppn)
                        || signRequestService.isDeletetable(signRequest, userEppn) && (signRequest.getCreateBy().getEppn().equals(userEppn) || isManager);
            }
        }
        return false;
    }

    private boolean isManager(String userEppn, SignBook signRequest) {
        User user = userService.getByEppn(userEppn);
        boolean isManager = false;
        if (signRequest.getLiveWorkflow().getWorkflow() != null) {
            Workflow workflow = workflowService.getById(signRequest.getLiveWorkflow().getWorkflow().getId());
            isManager = workflow.getManagers().contains(user.getEmail());
        }
        return isManager;
    }

    public boolean signBookRestore(Long id, String userEppn) {
        if (userEppn != null) {
            SignBook signBook = signBookService.getById(id);
            if (signBook != null) {
                return signBook.getCreateBy().getEppn().equals(userEppn)
                        || (signBook.getLiveWorkflow() != null && signBook.getLiveWorkflow().getWorkflow() != null
                        && workflowManage(signBook.getLiveWorkflow().getWorkflow().getId(), userEppn));
            }
        }
        return false;
    }

    public boolean signBookOwner(Long id, String userEppn) {
        if(userEppn != null) {
            SignBook signBook = signBookService.getById(id);
            boolean isManager = isManager(userEppn, signBook);
            return signBook.getCreateBy().getEppn().equals(userEppn) || isManager;
        }
        return false;
    }

    public boolean signRequestRecipient(Long id, String userEppn) {
        if(userEppn != null) {
            User manager = userService.getByEppn(userEppn);
            SignRequest signRequest = signRequestService.getById(id);
            if (!signBookService.allowsOtpSession(signRequest.getParentSignBook().getId(), true)) {
                return false;
            }
            return (signRequest.getStatus().equals(SignRequestStatus.pending) &&
                    ((signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null && signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getManagers().contains(manager.getEmail())) || signRequestService.isUserInRecipients(signRequest, userEppn) || signRequest.getCreateBy().getEppn().equals(userEppn)))
                    || (signRequest.getStatus().equals(SignRequestStatus.draft) && signRequest.getCreateBy().getEppn().equals(userEppn));
        }
        return false;
    }

    public boolean signRequestAttachmentAdd(Long id, String userEppn) {
        SignRequest signRequest = signRequestService.getById(id);
        return userEppn != null && signRequest != null && signBookService.allowsOtpSession(signRequest.getParentSignBook().getId(), true)
                && signRequestService.canAddAttachment(id, userEppn);
    }

    public boolean signRequestRecipientAndViewers(Long id, String userEppn) {
        if(userEppn != null) {
            SignRequest signRequest = signRequestService.getById(id);
            if (!signBookService.allowsOtpSession(signRequest.getParentSignBook().getId(), false)) {
                return false;
            }
            return (signRequest.getStatus().equals(SignRequestStatus.pending) &&
                    (signRequestService.isUserInRecipients(signRequest, userEppn) || signRequest.getParentSignBook().getViewers().stream().anyMatch(u -> u.getEppn().equals(userEppn)) || signRequest.getCreateBy().getEppn().equals(userEppn)))
                    || (signRequest.getStatus().equals(SignRequestStatus.draft) && signRequest.getCreateBy().getEppn().equals(userEppn));
        }
        return false;
    }

    public boolean reportOwner(Long id, String userEppn) {
        if(userEppn != null) {
            Report report = reportService.getById(id);
            return report.getUser().getEppn().equals(userEppn);
        }
        return false;
    }

    public boolean signRequestView(Long id, String userEppn, String authUserEppn) {
        if(userEppn != null && authUserEppn != null) {
            SignRequest signRequest = signRequestService.getById(id);
            if (signRequest != null) {
                return checkUserViewRights(id, userEppn, authUserEppn) || signBookService.checkUserViewRights(userEppn, authUserEppn, signRequest.getParentSignBook().getId());
            }
        }
        return false;
    }

    public boolean signRequestLayeredDownload(Long id, int stepNumber, String userEppn, String authUserEppn) {
        if (!signRequestView(id, userEppn, authUserEppn)) {
            return false;
        }
        SignRequest signRequest = signRequestService.getById(id);
        return signRequestService.canDownloadLayeredPdfAtStep(signRequest, stepNumber);
    }

    public boolean attachmentCreator(Long id, String userEppn, String authUserEppn) {
        if(userEppn != null && authUserEppn != null) {
            User user = userService.getByEppn(userEppn);
            Document document = documentService.getById(id);
            if(document.getCreateBy().equals(user)) {
                return true;
            }
        }
        return false;
    }

    public boolean signRequestSign(Long id, String userEppn, String authUserEppn) {
        if(userEppn != null && authUserEppn != null) {
            SignRequest signRequest = signRequestService.getById(id);
            if(signRequest != null) {
                return signBookService.checkUserSignRights(signRequest, userEppn, authUserEppn);
            }
        }
        return false;
    }

    public boolean workflowEdit(Long id, String authUserEppn) {
        if (id != null && authUserEppn != null) {
            Workflow workflow = workflowService.getById(id);
            return workflow != null && workflow.getCreateBy() != null
                    && workflow.getCreateBy().getUserType() != UserType.system
                    && authUserEppn.equals(workflow.getCreateBy().getEppn());
        }
        return false;
    }

    public boolean workflowManager(Long id, String userEppn) {
        if(userEppn != null) {
            Workflow workflow = workflowService.getById(id);
            return workflow.getManagerRole() != null && userService.canManageRole(userEppn, workflow.getManagerRole());
        }
        return false;
    }

    public boolean formManager(Long id, String userEppn) {
        if(userEppn != null) {
            Form form = formService.getById(id);
            return form.getManagerRole() != null && userService.canManageRole(userEppn, form.getManagerRole());
        }
        return false;
    }

    public User checkShareForSignRequest(SignRequest signRequest, String authUserEppn) {
        SignBook signBook = signRequest.getParentSignBook();
        if(signBook != null) {
            List<UserShare> userShares = userShareService.getByToUsersEppnInAndShareTypesContains(Collections.singletonList(authUserEppn), ShareType.sign);
            for (UserShare userShare : userShares) {
                if (signBookService.checkUserSignRights(signRequest, userShare.getUser().getEppn(), authUserEppn)) {
                    return userShare.getUser();
                }
            }
        }
        return null;
    }

    public boolean checkUserViewRights(Long signRequestId, String userEppn, String authUserEppn) {
        if (signRequestId == null) {
            return false;
        }
        SignRequest signRequest = signRequestService.getById(signRequestId);
        if (signRequest == null) {
            return false;
        }
        return checkUserViewRights(signRequest, userEppn, authUserEppn);
    }

    public boolean checkUserViewRights(SignRequest signRequest, String userEppn, String authUserEppn) {
        if (signRequest == null || signRequest.getId() == null) {
            return false;
        }
        SignRequest managedSignRequest = signRequestService.getById(signRequest.getId());
        if (managedSignRequest == null
                || !signBookService.allowsOtpSession(managedSignRequest.getParentSignBook().getId(), false)) {
            return false;
        }
        if(userEppn != null && authUserEppn != null) {
            User user = userService.getByEppn(userEppn);
            if (!user.getUserType().equals(UserType.external) && (userEppn.equals(authUserEppn) || signBookService.checkAllShareTypesForSignRequest(userEppn, authUserEppn, managedSignRequest.getParentSignBook().getId()))) {
                List<SignRequest> signRequests = signRequestService.getByIdAndRecipient(managedSignRequest.getId(), userEppn);
                Data data = dataService.getBySignBook(managedSignRequest.getParentSignBook());
                User authUser = userService.getByEppn(authUserEppn);
                return (data != null && (data.getForm() != null && data.getForm().getWorkflow() != null && data.getForm().getWorkflow().getManagers().contains(authUser.getEmail())))
                        ||
                        (managedSignRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null && managedSignRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getManagers().contains(authUser.getEmail()))
                        || managedSignRequest.getCreateBy().getEppn().equals(userEppn)
                        || managedSignRequest.getParentSignBook().getViewers().contains(userService.getByEppn(authUserEppn))
                        || managedSignRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps().stream().map(LiveWorkflowStep::getUsers).anyMatch(users -> users.contains(user))
                        || !signRequests.isEmpty();
            }
        }
        return false;
    }

    public boolean commentCreator(Long postitId, String userEppn, Long signRequestId) {
        SignRequest signRequest = signRequestService.getById(signRequestId);
        return signRequest != null && signRequest.getComments().stream()
                .anyMatch(comment -> postitId.equals(comment.getId())) && commentCreator(postitId, userEppn);
    }

    public boolean commentCreator(Long postitId, String userEppn) {
        Comment comment = commentService.getById(postitId);
        return comment.getCreateBy().getEppn().equals(userEppn);
    }
}
