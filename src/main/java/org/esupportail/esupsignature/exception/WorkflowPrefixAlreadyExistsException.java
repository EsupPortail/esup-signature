package org.esupportail.esupsignature.exception;

import java.io.Serial;

public class WorkflowPrefixAlreadyExistsException extends EsupSignatureRuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public WorkflowPrefixAlreadyExistsException() {
        super("wizard.save.prefix-already-exists");
    }
}
