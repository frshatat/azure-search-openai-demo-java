// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Response model for PSA document generation, includes both text response and file download information
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PSADocumentResponse(
    @JsonProperty("message") String message,
    @JsonProperty("has_document") boolean hasDocument,
    @JsonProperty("document_url") String documentUrl,
    @JsonProperty("document_filename") String documentFilename,
    @JsonProperty("document_type") String documentType
) {
    
    public static PSADocumentResponse withDocument(String message, String documentUrl, String filename) {
        return new PSADocumentResponse(message, true, documentUrl, filename, "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }
    
    public static PSADocumentResponse withoutDocument(String message) {
        return new PSADocumentResponse(message, false, null, null, null);
    }
}