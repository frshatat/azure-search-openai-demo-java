// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.common;

import com.azure.ai.openai.models.ChatRequestAssistantMessage;
import com.azure.ai.openai.models.ChatRequestMessage;
import com.azure.ai.openai.models.ChatRequestSystemMessage;
import com.azure.ai.openai.models.ChatRequestUserMessage;
import com.azure.ai.openai.models.ChatRole;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * Simple class to represent the chat history.
 * It also has utility methods to convert the chat history to OpenAI chat messages.
 */
@Data
@AllArgsConstructor
public class ChatGPTConversation {

    private List<ChatGPTMessage> messages;

    public List<ChatRequestMessage> toOpenAIChatMessages() {
        return this.messages.stream()
                .map(
                        message -> {

                            ChatRole role = ChatRole.fromString(
                                    message.role().toString());
                            ChatRequestMessage chatMessage = null;

                            if (role.equals(ChatRole.USER)) {
                                chatMessage = new ChatRequestUserMessage(message.content());
                            } else if (role.equals(ChatRole.ASSISTANT)) {
                                chatMessage = new ChatRequestAssistantMessage(message.content());
                            } else if (role.equals(ChatRole.SYSTEM)) {
                                chatMessage = new ChatRequestSystemMessage(message.content());
                            }
                            return chatMessage;
                        })
                .toList();
    }
}
