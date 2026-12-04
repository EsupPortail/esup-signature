package org.esupportail.esupsignature.dto.ui.global;

import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.WorkflowStep;
import java.util.Map;
import java.util.List;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.dto.projection.jpa.WorkflowStepUserProjectionDto;

public class WorkflowStepUserDto {
    private Long id;
    private String eppn;
    private String email;
    private String firstname;
    private String name;
    private String hidedPhone;
    private UserType userType;
    private WorkflowStepUserDto currentReplaceByUser;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getEppn() { return eppn; }
    public void setEppn(String eppn) { this.eppn = eppn; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getFirstname() { return firstname; }
    public void setFirstname(String firstname) { this.firstname = firstname; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getHidedPhone() { return hidedPhone; }
    public void setHidedPhone(String hidedPhone) { this.hidedPhone = hidedPhone; }

    public UserType getUserType() { return userType; }
    public void setUserType(UserType userType) { this.userType = userType; }

    public WorkflowStepUserDto getCurrentReplaceByUser() { return currentReplaceByUser; }
    public void setCurrentReplaceByUser(WorkflowStepUserDto currentReplaceByUser) { this.currentReplaceByUser = currentReplaceByUser; }

    public static List<WorkflowStepUserDto> forStep(WorkflowStep step, Map<WorkflowStep, List<WorkflowStepUserDto>> rows) {
        return rows.getOrDefault(step, List.of());
    }

    public static WorkflowStepUserDto from(User user) {
        WorkflowStepUserDto dto = snapshot(user);
        User replacement = user.getCurrentReplaceByUser();
        if (replacement != null) {
            dto.setCurrentReplaceByUser(snapshot(replacement));
        }
        return dto;
    }

    private static WorkflowStepUserDto snapshot(User user) {
        WorkflowStepUserDto dto = new WorkflowStepUserDto();
        dto.setId(user.getId());
        dto.setEppn(user.getEppn());
        dto.setEmail(user.getEmail());
        dto.setFirstname(user.getFirstname());
        dto.setName(user.getName());
        dto.setHidedPhone(user.getHidedPhone());
        dto.setUserType(user.getUserType());
        return dto;
    }

    public static WorkflowStepUserDto from(WorkflowStepUserProjectionDto row) {
        WorkflowStepUserDto dto = new WorkflowStepUserDto();
        dto.setId(row.getId());
        dto.setEppn(row.getEppn());
        dto.setEmail(row.getEmail());
        dto.setFirstname(row.getFirstname());
        dto.setName(row.getName());
        dto.setHidedPhone(maskPhone(row.getPhone()));
        dto.setUserType(row.getUserType());
        if (row.getReplacementId() != null) {
            WorkflowStepUserDto replacement = new WorkflowStepUserDto();
            replacement.setId(row.getReplacementId());
            replacement.setEppn(row.getReplacementEppn());
            replacement.setEmail(row.getReplacementEmail());
            replacement.setFirstname(row.getReplacementFirstname());
            replacement.setName(row.getReplacementName());
            replacement.setHidedPhone(maskPhone(row.getReplacementPhone()));
            replacement.setUserType(row.getReplacementUserType());
            dto.setCurrentReplaceByUser(replacement);
        }
        return dto;
    }

    private static String maskPhone(String phone) {
        if (phone != null && phone.length() > 4) {
            return "*".repeat(phone.length() - 4) + phone.substring(phone.length() - 4);
        }
        return "";
    }
}
