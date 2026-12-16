package com.tikeyc.ai;

import com.tikeyc.ai.aitools.MyPagePdfDocumentReader;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.util.List;

@SpringBootTest
public class AITest {

    @Autowired
    OpenAiEmbeddingModel openAiEmbeddingModel;

    @Autowired
    MyPagePdfDocumentReader myPagePdfDocumentReader;

    @Test
    public void testEmbedding() {
        float[] embed = openAiEmbeddingModel.embed("你好");
        System.out.println(embed);
    }

    @Test
    public void testReadPdf() {
        // 将 aiiin.pdf 每一页解析为文档并写入向量库
        Resource resource = new ClassPathResource("pdf/aiiin.pdf");
        myPagePdfDocumentReader.writePdfFile2VectorStore(resource);

        // 向量检索验证写入结果
        List<Document> documents = myPagePdfDocumentReader.similaritySearchToVectorStore("JWT 登录态 redis");
        System.out.println("相似性检索结果数: " + documents.size());
    }

}
