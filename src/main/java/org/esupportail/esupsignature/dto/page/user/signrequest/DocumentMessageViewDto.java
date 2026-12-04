package org.esupportail.esupsignature.dto.page.user.signrequest;

import java.util.Date;

public class DocumentMessageViewDto {
    private String viewId;
    private Long commentId;
    private String text;
    private String authorName;
    private Date createdAt;
    private String type;
    private String context;
    private boolean own;
    private boolean editable;
    private boolean deletable;
    private Integer pageNumber;
    private Integer posX;
    private Integer posY;

    public String getViewId() { return viewId; }
    public void setViewId(String viewId) { this.viewId = viewId; }

    public Long getCommentId() { return commentId; }
    public void setCommentId(Long commentId) { this.commentId = commentId; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }

    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getContext() { return context; }
    public void setContext(String context) { this.context = context; }

    public boolean isOwn() { return own; }
    public void setOwn(boolean own) { this.own = own; }

    public boolean isEditable() { return editable; }
    public void setEditable(boolean editable) { this.editable = editable; }

    public boolean isDeletable() { return deletable; }
    public void setDeletable(boolean deletable) { this.deletable = deletable; }

    public Integer getPageNumber() { return pageNumber; }
    public void setPageNumber(Integer pageNumber) { this.pageNumber = pageNumber; }

    public Integer getPosX() { return posX; }
    public void setPosX(Integer posX) { this.posX = posX; }

    public Integer getPosY() { return posY; }
    public void setPosY(Integer posY) { this.posY = posY; }
}
