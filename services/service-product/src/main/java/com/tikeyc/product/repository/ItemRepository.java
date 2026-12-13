package com.tikeyc.product.repository;

import com.tikeyc.product.domain.es.ESItemEntity;
import jakarta.annotation.Resource;
import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;

import java.util.List;

@Resource
public interface ItemRepository extends ElasticsearchRepository<ESItemEntity, String> {
    List<ESItemEntity> getByName(String name);
}
