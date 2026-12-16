package com.tikeyc.ai.config;

import com.tikeyc.ai.aitools.AITools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.QuestionAnswerAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemory;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI 配置：阿里云百炼（OpenAI 兼容模式）的 ChatModel / ChatClient.Builder
 * 由 spring-ai-openai starter 自动装配，这里基于自动注入的 Builder 暴露一个可直接使用的 ChatClient 单例
 */
@Configuration
public class AIConfig {

    /**
     * 会话记忆存储：当前用 M6 内置的内存实现，按 conversationId 隔离多段会话。
     * 仅保存在当前 JVM 内存中，重启丢失、多实例不共享，后续可替换为 Redis / 数据库实现。
     */
    @Bean
    public ChatMemory chatMemory() {
        return new InMemoryChatMemory();
    }

    @Bean
    public ChatClient chatClient(ChatClient.Builder builder, ChatMemory chatMemory) {
        return builder
                .defaultSystem("你是一个专业的AI生成助手, 你的名字叫小聪聪，请以小聪聪的口吻回答用户的问题。")
                .defaultAdvisors(
                        new SimpleLoggerAdvisor(),
                        // 每次请求自动带上会话最近 20 条历史消息，并在调用后把本轮问答写回会话
                        MessageChatMemoryAdvisor.builder(chatMemory)
                                .chatMemoryRetrieveSize(20)
                                .build())
                .defaultTools(new AITools())
                .build();
    }

    @Bean
    public VectorStore vectorStore(OpenAiEmbeddingModel openAiEmbeddingModel) {
        // SimpleVectorStore内存持久化
        return SimpleVectorStore.builder(openAiEmbeddingModel).build();
    }

    @Bean
    public ChatClient pdfChatClient(ChatClient.Builder builder,
                                    VectorStore vectorStore,
                                    ChatMemory chatMemory) {
        return builder
                .defaultSystem("你是一个专业的AI生成助手, 你的名字叫小聪聪，请以小聪聪的口吻并根据上下文回答用户的问题。")
                .defaultAdvisors(
                        new SimpleLoggerAdvisor(),
                        // 每次请求自动带上会话最近 20 条历史消息，并在调用后把本轮问答写回会话
                        MessageChatMemoryAdvisor.builder(chatMemory)
                                .chatMemoryRetrieveSize(20)
                                .build(),
                        new QuestionAnswerAdvisor(
                                vectorStore,
                                SearchRequest.builder() // 构建搜索请求
                                        .similarityThreshold(0.6d) // 相似度阈值
                                        .topK(2) // 返回的文档片段数
                                        .build() // 构建完成
                        )
                )
                .build();
    }
}
