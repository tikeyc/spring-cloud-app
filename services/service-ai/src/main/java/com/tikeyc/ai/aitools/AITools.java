package com.tikeyc.ai.aitools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class AITools {

    @Tool(description = "查询名称")
    public String queryName(@ToolParam(description = "名称") String name) {
        System.out.println("queryName: " + name);
        //TODO 查询数据库内容
        return name;
    }
}
