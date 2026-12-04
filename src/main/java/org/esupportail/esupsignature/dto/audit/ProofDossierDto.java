package org.esupportail.esupsignature.dto.audit;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/** Read-only export model. It does not alter the persisted evidence. */
public class ProofDossierDto {
    private String id;
    private String generatedAt;
    private String documentName;
    private long documentSize;
    private int signatureCount;
    private int eventCount;
    private String validationStatus;
    private List<String> reservations;
    private List<Section> sections;
    private List<Evidence> evidence;

    public ProofDossierDto() {
    }

    public ProofDossierDto(String id, String generatedAt, String documentName, long documentSize, int signatureCount, int eventCount, String validationStatus, List<String> reservations, List<Section> sections, List<Evidence> evidence) {
        this.id = id;
        this.generatedAt = generatedAt;
        this.documentName = documentName;
        this.documentSize = documentSize;
        this.signatureCount = signatureCount;
        this.eventCount = eventCount;
        this.validationStatus = validationStatus;
        this.reservations = reservations;
        this.sections = sections;
        this.evidence = evidence;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(String generatedAt) { this.generatedAt = generatedAt; }
    public String getDocumentName() { return documentName; }
    public void setDocumentName(String documentName) { this.documentName = documentName; }
    public long getDocumentSize() { return documentSize; }
    public void setDocumentSize(long documentSize) { this.documentSize = documentSize; }
    public int getSignatureCount() { return signatureCount; }
    public void setSignatureCount(int signatureCount) { this.signatureCount = signatureCount; }
    public int getEventCount() { return eventCount; }
    public void setEventCount(int eventCount) { this.eventCount = eventCount; }
    public String getValidationStatus() { return validationStatus; }
    public void setValidationStatus(String validationStatus) { this.validationStatus = validationStatus; }
    public List<String> getReservations() { return reservations; }
    public void setReservations(List<String> reservations) { this.reservations = reservations; }
    public List<Section> getSections() { return sections; }
    public void setSections(List<Section> sections) { this.sections = sections; }
    public List<Evidence> getEvidence() { return evidence; }
    public void setEvidence(List<Evidence> evidence) { this.evidence = evidence; }

    public static class Section {
        private int number;
        private List<Block> blocks;

        public Section() {
        }

        public Section(int number, List<Block> blocks) {
            this.number = number;
            this.blocks = blocks;
        }

        public int getNumber() { return number; }
        public void setNumber(int number) { this.number = number; }
        public List<Block> getBlocks() { return blocks; }
        public void setBlocks(List<Block> blocks) { this.blocks = blocks; }
    }

    public static class Block {
        private String identifier;
        private List<Field> fields;

        public Block() {
        }

        public Block(String identifier, List<Field> fields) {
            this.identifier = identifier;
            this.fields = fields;
        }

        public String getIdentifier() { return identifier; }
        public void setIdentifier(String identifier) { this.identifier = identifier; }
        public List<Field> getFields() { return fields; }
        public void setFields(List<Field> fields) { this.fields = fields; }
    }

    public static class Field {
        private String key;
        private String messageKey;
        private Object value;
        private String source;
        private String nature;
        private String requirement;
        private String status;

        public Field() {
        }

        public Field(String key, Object value, String source, String nature, String requirement, String status) {
            this.key = key;
            this.value = value;
            this.source = source;
            this.nature = nature;
            this.requirement = requirement;
            this.status = status;
        }

        @JsonIgnore
        public String getMessageKey() { return messageKey; }
        public void setMessageKey(String messageKey) { this.messageKey = messageKey; }
        public String getKey() { return key; }
        public void setKey(String key) { this.key = key; }
        public Object getValue() { return value; }
        public void setValue(Object value) { this.value = value; }
        public String getNature() { return nature; }
        public void setNature(String nature) { this.nature = nature; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public String getRequirement() { return requirement; }
        public void setRequirement(String requirement) { this.requirement = requirement; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class Evidence {
        private String name;
        private String mediaType;
        private long size;
        private String sha3_256;

        public Evidence() {
        }

        public Evidence(String name, String mediaType, long size, String sha3_256) {
            this.name = name;
            this.mediaType = mediaType;
            this.size = size;
            this.sha3_256 = sha3_256;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getMediaType() { return mediaType; }
        public void setMediaType(String mediaType) { this.mediaType = mediaType; }
        public long getSize() { return size; }
        public void setSize(long size) { this.size = size; }
        public String getSha3_256() { return sha3_256; }
        public void setSha3_256(String sha3_256) { this.sha3_256 = sha3_256; }
    }
}
