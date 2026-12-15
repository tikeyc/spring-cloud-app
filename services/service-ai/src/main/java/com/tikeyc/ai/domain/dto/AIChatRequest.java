package com.tikeyc.ai.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AIChatRequest {
    /** 用户的图表需求描述，例如：“生成近五年销售额柱状图” */
    private String prompt;
}
