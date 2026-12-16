package com.tikeyc.ai.repository;

import org.springframework.ai.chat.messages.Message;

import java.util.List;

public interface ChatHistoryRepository {
    void save(String type, String chatId);

    List<String> getChatIds(String type);

    List<Message> getChatHistory(String chatId);
}
