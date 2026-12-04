package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;

import java.text.Normalizer;
import java.util.Locale;

/** Maps historical French action labels to the structured business vocabulary. */
public final class LegacyBusinessActionMapper {

    private LegacyBusinessActionMapper() {
    }

    public static BusinessActionType map(String action, SignRequestStatus finalStatus) {
        String value = normalize(action);
        if (value.contains("piece jointe")) {
            return value.contains("suppression") || value.contains("supprime")
                    ? BusinessActionType.ATTACHMENT_REMOVED : BusinessActionType.ATTACHMENT_ADDED;
        }
        if (value.contains("envoye pour signature") || value.contains("circuit demarre")) return BusinessActionType.REQUEST_SENT;
        if (value.contains("destinataire") || value.contains("transfert")) return BusinessActionType.RECIPIENTS_CHANGED;
        if (value.contains("etape")) return BusinessActionType.STEP_CHANGED;
        if (value.contains("restauration")) return BusinessActionType.REQUEST_RESTORED;
        if (value.contains("suppression definitive")) return BusinessActionType.REQUEST_DELETED;
        if (value.contains("corbeille") || value.contains("nettoyage des documents")) return BusinessActionType.REQUEST_TRASHED;
        if (value.contains("export") || value.contains("archive") || value.contains("fichiers nettoyes")) return BusinessActionType.DOCUMENT_EXPORTED;
        if (value.contains("refus")) return BusinessActionType.REQUEST_REFUSED;
        if (value.contains("termine") || value.contains("tous les documents sont signes")) return BusinessActionType.REQUEST_COMPLETED;
        if (value.equals("visa")) return BusinessActionType.VISA_APPLIED;
        if (value.contains("signature") || value.contains("preuve de signature")) return BusinessActionType.SIGNATURE_APPLIED;
        if (value.contains("comment")) return BusinessActionType.COMMENT_ADDED;
        if (value.contains("element") || value.contains("emplacement de signature")) return BusinessActionType.DOCUMENT_ANNOTATED;
        if (value.contains("creation")) return BusinessActionType.REQUEST_CREATED;

        if (finalStatus != null && finalStatus.isRefusedOrExpired()) return BusinessActionType.REQUEST_REFUSED;
        if (finalStatus == SignRequestStatus.completed) return BusinessActionType.REQUEST_COMPLETED;
        if (finalStatus == SignRequestStatus.exported) return BusinessActionType.DOCUMENT_EXPORTED;
        if (finalStatus == SignRequestStatus.deleted) return BusinessActionType.REQUEST_TRASHED;
        if (finalStatus == SignRequestStatus.pending) return BusinessActionType.REQUEST_SENT;
        if (finalStatus == SignRequestStatus.draft) return BusinessActionType.REQUEST_CREATED;
        if (finalStatus == SignRequestStatus.checked) return BusinessActionType.VISA_APPLIED;
        if (finalStatus == SignRequestStatus.signed) return BusinessActionType.SIGNATURE_APPLIED;
        throw new IllegalArgumentException("Unclassified business action: " + action);
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }
}
