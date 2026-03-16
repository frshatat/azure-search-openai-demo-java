package com.vequity.openai.indexer.service.dataverse.model;

import java.util.List;
import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/**
 * Simple collection model for Dataverse pagination.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataverseEntityCollection {

    private List<DataverseEntity> entities;
    private String nextLink;

    // Utility method (Lombok handles getters/setters)
    public boolean hasNextPage() {
        return nextLink != null && !nextLink.trim().isEmpty();
    }
}