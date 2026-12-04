package org.esupportail.esupsignature.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.OneToOne;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceRetentionMappingTest {

    @Test
    void deletingARequestDoesNotCascadeToItsAuditTrail() throws NoSuchFieldException {
        OneToOne relation = SignRequest.class.getDeclaredField("auditTrail").getAnnotation(OneToOne.class);

        assertThat(relation).isNotNull();
        assertThat(Arrays.asList(relation.cascade())).containsExactly(CascadeType.DETACH);
        assertThat(relation.orphanRemoval()).isFalse();
    }

    @Test
    void businessLogKeepsOnlyTheRequestIdentifierWithoutForeignKeyRelation() throws NoSuchFieldException {
        assertThat(Log.class.getDeclaredField("signRequestId").getAnnotations()).isEmpty();
    }
}
