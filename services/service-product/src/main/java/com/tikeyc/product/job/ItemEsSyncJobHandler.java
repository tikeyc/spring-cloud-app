package com.tikeyc.product.job;

import com.tikeyc.product.service.ItemService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 定时任务示例：把 item 表中所有在售商品全量同步到 ES。
 * 调度中心「任务管理」中 JobHandler 填 itemEsSyncJob，执行器选择 service-product-executor。
 */
@Slf4j
@Component
public class ItemEsSyncJobHandler {

    @Resource
    private ItemService itemService;

    @XxlJob("itemEsSyncJob")
    public void itemEsSync() throws Exception {
        String param = XxlJobHelper.getJobParam();
        XxlJobHelper.log("开始全量同步商品到 ES，任务参数：{}", param);
        int count = itemService.importActiveItemDocuments();
        log.info("itemEsSyncJob 执行完成，共写入 {} 条商品文档", count);
        XxlJobHelper.log("同步完成，共写入 {} 条商品文档", count);
    }
}
