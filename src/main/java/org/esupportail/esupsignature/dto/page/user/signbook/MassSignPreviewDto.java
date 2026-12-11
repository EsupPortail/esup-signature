package org.esupportail.esupsignature.dto.page.user.signbook;

import org.esupportail.esupsignature.entity.enums.ReportStatus;

import java.util.ArrayList;
import java.util.List;

public class MassSignPreviewDto {

    private List<SignBookDto> signBooks = new ArrayList<>();

    public List<SignBookDto> getSignBooks() {
        return signBooks;
    }

    public void setSignBooks(List<SignBookDto> signBooks) {
        this.signBooks = signBooks;
    }

    public List<Long> getValidIds() {
        List<Long> ids = new ArrayList<>();
        for (SignBookDto signBookDto : signBooks) {
            if (signBookDto.isValid()) {
                for (SignRequestDto signRequestDto : signBookDto.getSignRequests()) {
                    ids.add(signRequestDto.getId());
                }
            }
        }
        return ids;
    }

    public static class SignBookDto {
        private Long id;
        private String subject;
        private boolean valid = true;
        private List<SignRequestDto> signRequests = new ArrayList<>();

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getSubject() {
            return subject;
        }

        public void setSubject(String subject) {
            this.subject = subject;
        }

        public boolean isValid() {
            return valid;
        }

        public void setValid(boolean valid) {
            this.valid = valid;
        }

        public List<SignRequestDto> getSignRequests() {
            return signRequests;
        }

        public void setSignRequests(List<SignRequestDto> signRequests) {
            this.signRequests = signRequests;
        }

    }

    public static class SignRequestDto {
        private Long id;
        private List<String> fileNames = new ArrayList<>();
        private ReportStatus failure;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public List<String> getFileNames() {
            return fileNames;
        }

        public void setFileNames(List<String> fileNames) {
            this.fileNames = fileNames;
        }

        public ReportStatus getFailure() {
            return failure;
        }

        public void setFailure(ReportStatus failure) {
            this.failure = failure;
        }

    }
}
