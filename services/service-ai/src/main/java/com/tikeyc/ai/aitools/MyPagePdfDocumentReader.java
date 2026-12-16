package com.tikeyc.ai.aitools;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.ExtractedTextFormatter;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
public class MyPagePdfDocumentReader {

    @Autowired
    private VectorStore vectorStore;

    List<Document> getDocsFromPdf(String filePath) {
        PagePdfDocumentReader pdfReader = new PagePdfDocumentReader(filePath != null ? filePath : "classpath:/sample1.pdf",
                PdfDocumentReaderConfig.builder()
                        .withPageTopMargin(0)
                        .withPageExtractedTextFormatter(ExtractedTextFormatter.builder()
                                .withNumberOfTopTextLinesToDelete(0)
                                .build())
                        .withPagesPerDocument(1) // 每一页作为一个文档
                        .build()
        );

        return pdfReader.read();
    }


    public void writePdfFile2VectorStore(Resource resource) {
        PagePdfDocumentReader reader = new PagePdfDocumentReader(
                resource,
                PdfDocumentReaderConfig.builder()
                        .withPageTopMargin(0)
                        .withPageExtractedTextFormatter(ExtractedTextFormatter.builder()
                                .withNumberOfTopTextLinesToDelete(0)
                                .build())
                        .withPagesPerDocument(1) // 每一页作为一个文档
                        .build()
        );
        List<Document> documents = reader.read();
        // 将文档存入向量数据库
        vectorStore.add(documents);
    }

    public List<Document> similaritySearchToVectorStore(String query) {
        SearchRequest searchRequest = SearchRequest.builder()
                .query(query)
                .topK(1)
                .similarityThreshold(0.7)
                // https://docs.spring.io/spring-ai/reference/api/vectordbs.html#metadata-filters
//                .filterExpression("metadata.type == 'pdf'")
                .build();
        return similaritySearchToVectorStore(searchRequest);
    }

    public List<Document> similaritySearchToVectorStore(SearchRequest searchRequest) {
        List<Document> documents = vectorStore.similaritySearch(searchRequest);
        if (documents == null || documents.size() == 0) {
            return Collections.emptyList();
        }
        for (Document document : documents) {
            System.out.println(document.getId() + " " + document.getText() + " " + document.getScore());
        }
        return documents;
    }
}
