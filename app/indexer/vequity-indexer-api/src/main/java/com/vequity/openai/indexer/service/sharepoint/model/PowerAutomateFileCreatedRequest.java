package com.vequity.openai.indexer.service.sharepoint.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PowerAutomateFileCreatedRequest(
    @JsonProperty("driveId") String driveId,
    @JsonProperty("itemId") String itemId
) {}
