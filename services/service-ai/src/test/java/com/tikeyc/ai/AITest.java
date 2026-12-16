package com.tikeyc.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
public class AITest {

    @Autowired
    OpenAiEmbeddingModel openAiEmbeddingModel;

    @Test
    public void testEmbedding() {
        float[] embed = openAiEmbeddingModel.embed("你好");
        System.out.println(embed);
    }
}
