package org.esupportail.esupsignature.dto.page.user.signbook;

public class ResumeStepDto {
    private int number;
    private String description;
    private String error;

    public ResumeStepDto(int number, String description, String error) {
        this.number = number;
        this.description = description;
        this.error = error;
    }

    public int getNumber() { return number; }
    public void setNumber(int number) { this.number = number; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public boolean isAvailable() { return error == null; }
}
