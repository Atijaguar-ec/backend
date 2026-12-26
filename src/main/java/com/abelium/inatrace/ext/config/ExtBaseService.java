package com.abelium.inatrace.ext.config;

import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.common.BaseService;

public abstract class ExtBaseService extends BaseService {

    protected <T> T fetchEntity(Long id, Class<T> entityClass) throws ApiException {
        if (id == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, entityClass.getSimpleName() + " ID must be provided");
        }
        T entity = em.find(entityClass, id);
        if (entity == null) {
            throw new ApiException(ApiStatus.NOT_FOUND, entityClass.getSimpleName() + " not found: " + id);
        }
        return entity;
    }
}
