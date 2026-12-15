package com.tikeyc.ai.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tikeyc.ai.domain.dto.AIChatRequest;
import com.tikeyc.ai.domain.dto.AIChatResponse;
import com.tikeyc.ai.service.AIChatService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.AbstractChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;
import reactor.core.publisher.Flux;

import java.util.Map;

@Slf4j
@Service
public class AIChatServiceImpl implements AIChatService {

    /**
     * 图表生成的系统提示词：约定只输出一个 JSON 对象，便于后端反序列化为 AIChatResponse。
     * 配合 ResponseFormat JSON_OBJECT 由百炼模型约束输出为合法 JSON。
     */
    private static final String CHAT_SYSTEM_PROMPT = """
            你是数据可视化助手，负责根据用户需求生成 ECharts 5 的配置项。
            只返回一个 JSON 对象，不要 markdown 代码块，不要任何解释文字。
            JSON 结构必须是：{"title":"图表标题","description":"一句话说明","option":{ECharts 配置对象}}
            option 中必须包含可直接用于 echarts.setOption 的 tooltip、xAxis、yAxis、series 等字段。
            """;

    private static final String CHAT_PAGE_TEMPLATE = """
            <!DOCTYPE html>
            <html lang="zh-CN">
            <head>
              <meta charset="UTF-8">
              <title>__TITLE__</title>
              <script src="https://cdn.jsdelivr.net/npm/echarts@5.5.1/dist/echarts.min.js"></script>
            </head>
            <body>
              <div id="chart" style="width: 100%; height: 600px;"></div>
              <script>
                const chart = echarts.init(document.getElementById('chart'));
                chart.setOption(__OPTION__);
                window.addEventListener('resize', () => chart.resize());
              </script>
            </body>
            </html>
            """;

    @Autowired
    private ChatClient chatClient;

    @Autowired
    private ChatMemory chatMemory;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public String chat(String message, String conversationId) {
        if (!StringUtils.hasText(message)) {
            throw new IllegalArgumentException("message 不能为空");
        }
        return chatClient.prompt()
                .user(message)
                .advisors(a -> a.param(AbstractChatMemoryAdvisor.CHAT_MEMORY_CONVERSATION_ID_KEY, resolveConversationId(conversationId)))
                .call()
                .content();
    }

    @Override
    public Flux<String> streamChat(String message, String conversationId) {
        if (!StringUtils.hasText(message)) {
            throw new IllegalArgumentException("message 不能为空");
        }
        return chatClient.prompt()
                .user(message)
                .advisors(a -> a.param(AbstractChatMemoryAdvisor.CHAT_MEMORY_CONVERSATION_ID_KEY, resolveConversationId(conversationId)))
                .stream()
                .content();
    }

    @Override
    public void clearConversation(String conversationId) {
        chatMemory.clear(resolveConversationId(conversationId));
    }

    /** 未传会话 ID 时统一落入默认会话，避免产生空 key 的独立会话 */
    private String resolveConversationId(String conversationId) {
        return StringUtils.hasText(conversationId)
                ? conversationId
                : AbstractChatMemoryAdvisor.DEFAULT_CHAT_MEMORY_CONVERSATION_ID;
    }

    @Override
    public AIChatResponse generateChart(AIChatRequest request) {
        if (request == null || !StringUtils.hasText(request.getPrompt())) {
            throw new IllegalArgumentException("prompt 不能为空");
        }
        String content = chatClient.prompt()
                .system(CHAT_SYSTEM_PROMPT)
                .user(request.getPrompt())
                // responseFormat 会覆盖默认 option 中的同名项，其余参数（如 model）仍与默认配置合并
                .options(OpenAiChatOptions.builder()
                        .responseFormat(ResponseFormat.builder().type(ResponseFormat.Type.JSON_OBJECT).build())
                        .build())
                .call()
                .content();
        log.debug("chart model raw content: {}", content);
        return parseChartResponse(content);
    }

    @Override
    public String renderChartPage(AIChatRequest request) {
        AIChatResponse response = generateChart(request);
        String optionJson;
        try {
            optionJson = objectMapper.writeValueAsString(response.getOption());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("图表配置序列化失败", e);
        }
        // 避免 JSON 中出现 </script> 提前闭合页面里的 script 标签
        optionJson = optionJson.replace("</", "<\\/");
        String title = response.getTitle() == null ? "Spring AI Chart" : response.getTitle();
        return CHAT_PAGE_TEMPLATE
                .replace("__TITLE__", HtmlUtils.htmlEscape(title))
                .replace("__OPTION__", optionJson);
    }

    private AIChatResponse parseChartResponse(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new IllegalStateException("模型未返回任何内容");
        }
        String json = extractJson(raw);
        try {
            AIChatResponse response = objectMapper.readValue(json, AIChatResponse.class);
            if (response.getOption() == null || response.getOption().isEmpty()) {
                throw new IllegalStateException("模型返回的 JSON 缺少 option 字段: " + raw);
            }
            Map<String, Object> option = response.getOption();
            response.setOption(option);
            return response;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("模型返回的 JSON 无法解析: " + raw, e);
        }
    }

    /** 兼容模型偶尔仍然输出 ```json 代码块或前后带说明文字的情况，只截取最外层 JSON 对象 */
    private String extractJson(String raw) {
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            if (firstLineEnd >= 0) {
                text = text.substring(firstLineEnd + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
            text = text.trim();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }
}
