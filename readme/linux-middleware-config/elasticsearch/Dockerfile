# 在官方镜像基础上安装 IK 中文分词插件
# ES 主版本需与插件版本严格一致，通过构建参数 ES_VERSION 控制
ARG ES_VERSION=8.15.3
FROM elasticsearch:${ES_VERSION}

# 重新声明构建参数，供后续 RUN 使用（ARG 在 FROM 之后需再次声明才可见）
ARG ES_VERSION=8.15.3
# --batch 表示非交互安装；插件下载地址按版本号拼接
RUN bin/elasticsearch-plugin install --batch \
    https://get.infini.cloud/elasticsearch/analysis-ik/${ES_VERSION}
