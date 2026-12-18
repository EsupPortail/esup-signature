package org.esupportail.esupsignature.dto.ui.global;

import com.fasterxml.jackson.annotation.JsonProperty;

public class UiErrorDto {

    String msg;
    String url;
    String lineNumber;
    String columnNumber;
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    Object error;

    public String getMsg() {
        return msg;
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getLineNumber() {
        return lineNumber;
    }

    public void setLineNumber(String lineNumber) {
        this.lineNumber = lineNumber;
    }

    public String getColumnNumber() {
        return columnNumber;
    }

    public void setColumnNumber(String columnNumber) {
        this.columnNumber = columnNumber;
    }

    public Object getError() {
        return error;
    }

    public void setError(Object error) {
        this.error = error;
    }

    public String toString() {
        String errorDetails = "";
        if (error instanceof String) {
            String stack = (String) error;
            errorDetails = "\nerror : " + stack.substring(0, Math.min(stack.length(), 8192));
        }
        return "\n" +
                "{msg : " + msg + "\n" +
                "url : " + url + ", line : " + lineNumber + ", col : " + columnNumber + errorDetails + "}";
    }

}
