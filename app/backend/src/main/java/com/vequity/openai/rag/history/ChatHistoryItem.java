package com.vequity.openai.rag.history;

import com.azure.spring.data.cosmos.core.mapping.Container;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;

@Container(containerName = "chat-history-v2",
        hierarchicalPartitionKeyPaths= {
        "/entraOid",
        "/sessionId"
})
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = Session.class, name = "session"),
        @JsonSubTypes.Type(value = MessagePair.class, name = "message_pair")
})
@Data
@NoArgsConstructor
public abstract class ChatHistoryItem {
    @Id
    private String id;
    private String version;

    @JsonProperty("entra_oid")
    private String entraOid;
    @JsonProperty("session_id")
    private String sessionId;

    private String type;
}
