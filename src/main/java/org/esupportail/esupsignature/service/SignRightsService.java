package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Action;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;

@Service
public class SignRightsService {

    private final UserShareService userShareService;

    public SignRightsService(UserShareService userShareService) {
        this.userShareService = userShareService;
    }

    Optional<Action> getRecipientAction(SignRequest signRequest, String userEppn) {
        if (signRequest == null || userEppn == null || signRequest.getRecipientHasSigned() == null || signRequest.getRecipientHasSigned().isEmpty()) {
            return Optional.empty();
        }
        return signRequest.getRecipientHasSigned().entrySet().stream()
                .filter(entry -> entry.getKey() != null
                        && entry.getKey().getUser() != null
                        && userEppn.equals(entry.getKey().getUser().getEppn())
                        && entry.getValue() != null)
                .max(Comparator.comparing(entry -> entry.getKey().getId(), Comparator.nullsFirst(Long::compareTo)))
                .map(Map.Entry::getValue);
    }

    /**
     * Vérifie si un utilisateur dispose des droits pour signer une demande de signature donnée.
     *
     * @param signRequest la demande de signature à vérifier
     * @param userEppn le eppn (identifiant unique) de l'utilisateur pour lequel les droits doivent être vérifiés
     * @param authUserEppn le eppn (identifiant unique) de l'utilisateur actuellement authentifié
     * @return true si l'utilisateur a les droits pour signer la demande de signature, false sinon
     */
    public boolean checkUserSignRights(SignRequest signRequest, String userEppn, String authUserEppn) {
        if (signRequest == null || signRequest.hasExpired()) return false;
        if(userEppn.equals(authUserEppn) || userShareService.checkShareForSignRequest(userEppn, authUserEppn, signRequest.getParentSignBook(), ShareType.sign)) {
            if(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null) {
                Optional<Recipient> recipient = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().stream()
                        .filter(r -> r.getUser() != null && userEppn.equals(r.getUser().getEppn()))
                        .findFirst();
                if (recipient.isPresent()
                        && (signRequest.getStatus().equals(SignRequestStatus.pending) || signRequest.getStatus().equals(SignRequestStatus.draft))
                        && !signRequest.getRecipientHasSigned().isEmpty()
                        && getRecipientAction(signRequest, userEppn)
                        .map(action -> ActionType.none.equals(action.getActionType()))
                        .orElse(false)) {
                    return true;
                }
            }
        }
        return false;
    }
}
