package org.esupportail.esupsignature.dto.page.user.signbook;

import java.util.List;

public class RequestTagSelectionDto {
    private List<SignBookTagColumnDto.TagDto> options = List.of();
    private List<Long> selectedIds = List.of();

    public List<SignBookTagColumnDto.TagDto> getOptions() { return options; }
    public void setOptions(List<SignBookTagColumnDto.TagDto> options) { this.options = options; }
    public List<Long> getSelectedIds() { return selectedIds; }
    public void setSelectedIds(List<Long> selectedIds) { this.selectedIds = selectedIds; }
}
