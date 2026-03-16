package com.vequity.openai.rag.history;

import com.vequity.openai.rag.model.ChatAppResponse;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false, onlyExplicitlyIncluded = true)
public class MessagePair extends ChatHistoryItem {
    @EqualsAndHashCode.Include
    private String question;
    @EqualsAndHashCode.Include
    private ChatAppResponse response;
}
