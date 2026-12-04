package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class LegacyBusinessActionMapperTest {

    @ParameterizedTest
    @MethodSource("historicalActions")
    void mapsHistoricalLabelsToStableTypes(String label, SignRequestStatus status, BusinessActionType expected) {
        assertThat(LegacyBusinessActionMapper.map(label, status)).isEqualTo(expected);
    }

    private static Stream<Arguments> historicalActions() {
        return Stream.of(
                Arguments.of("Création de la demande 12", SignRequestStatus.draft, BusinessActionType.REQUEST_CREATED),
                Arguments.of("Envoyé pour signature", SignRequestStatus.pending, BusinessActionType.REQUEST_SENT),
                Arguments.of("Ajout de l'étape 2", SignRequestStatus.draft, BusinessActionType.STEP_CHANGED),
                Arguments.of("Apposition de la signature", SignRequestStatus.pending, BusinessActionType.SIGNATURE_APPLIED),
                Arguments.of("Visa", SignRequestStatus.checked, BusinessActionType.VISA_APPLIED),
                Arguments.of("Refusé", SignRequestStatus.refused, BusinessActionType.REQUEST_REFUSED),
                Arguments.of("Terminé", SignRequestStatus.completed, BusinessActionType.REQUEST_COMPLETED),
                Arguments.of("Exporté vers toutes les destinations", SignRequestStatus.exported, BusinessActionType.DOCUMENT_EXPORTED),
                Arguments.of("Mise à la corbeille de la demande par l'utilisateur", SignRequestStatus.deleted, BusinessActionType.REQUEST_TRASHED),
                Arguments.of("Suppression définitive", SignRequestStatus.deleted, BusinessActionType.REQUEST_DELETED),
                Arguments.of("Modification des destinataires de l'étape 1", SignRequestStatus.pending, BusinessActionType.RECIPIENTS_CHANGED),
                Arguments.of("Ajout d'un commentaire", SignRequestStatus.pending, BusinessActionType.COMMENT_ADDED),
                Arguments.of("Ajout d'une pièce jointe", SignRequestStatus.pending, BusinessActionType.ATTACHMENT_ADDED),
                Arguments.of("Suppression d'une pièce jointe", SignRequestStatus.pending, BusinessActionType.ATTACHMENT_REMOVED),
                Arguments.of("Restauration par l'utilisateur", SignRequestStatus.draft, BusinessActionType.REQUEST_RESTORED),
                Arguments.of("Ajout d'un élément", SignRequestStatus.pending, BusinessActionType.DOCUMENT_ANNOTATED)
        );
    }
}
