package com.tikeyc.ai.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AIChatResponse {
    /** 图表标题 */
    private String title;
    /** 一句话说明 */
    private String description;
    /** ECharts 5 的 option，前端可直接传给 echarts.setOption */
    private Map<String, Object> option;
}
