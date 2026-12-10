ARG ES_VERSION=8.15.3
FROM elasticsearch:${ES_VERSION}

ARG ES_VERSION=8.15.3
RUN bin/elasticsearch-plugin install --batch \
    https://get.infini.cloud/elasticsearch/analysis-ik/${ES_VERSION}
