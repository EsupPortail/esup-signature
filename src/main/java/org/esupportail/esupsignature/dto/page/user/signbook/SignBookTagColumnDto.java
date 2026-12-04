package org.esupportail.esupsignature.dto.page.user.signbook;

import java.util.List;

public class SignBookTagColumnDto {
    private Long id;
    private String name;
    private List<TagDto> tags;
    private Long selectedTagId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public List<TagDto> getTags() { return tags; }
    public void setTags(List<TagDto> tags) { this.tags = tags; }
    public Long getSelectedTagId() { return selectedTagId; }
    public void setSelectedTagId(Long selectedTagId) { this.selectedTagId = selectedTagId; }

    public static class TagDto {
        private Long id;
        private String name;
        private String color;

        public TagDto(Long id, String name, String color) {
            this.id = id;
            this.name = name;
            this.color = color;
        }

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getColor() { return color; }
        public void setColor(String color) { this.color = color; }
    }
}
