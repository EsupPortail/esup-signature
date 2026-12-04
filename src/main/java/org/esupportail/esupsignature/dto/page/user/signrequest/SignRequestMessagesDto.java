package org.esupportail.esupsignature.dto.page.user.signrequest;

import java.util.List;

public class SignRequestMessagesDto {
    private Long signRequestId;
    private boolean readable;
    private boolean writable;
    private List<DocumentMessageViewDto> messages;

    public Long getSignRequestId() { return signRequestId; }
    public void setSignRequestId(Long signRequestId) { this.signRequestId = signRequestId; }

    public boolean isReadable() { return readable; }
    public void setReadable(boolean readable) { this.readable = readable; }

    public boolean isWritable() { return writable; }
    public void setWritable(boolean writable) { this.writable = writable; }

    public List<DocumentMessageViewDto> getMessages() { return messages; }
    public void setMessages(List<DocumentMessageViewDto> messages) { this.messages = messages; }
}
