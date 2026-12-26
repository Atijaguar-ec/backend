package com.abelium.inatrace.ext.cancellation;

import com.abelium.ext.entities.ExtStockOrder;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.ext.config.ExtBaseService;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.ext.intake.ApiExtStockOrderResponse;
import com.abelium.inatrace.ext.intake.ExtStockOrderFacadeService;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.security.utils.PermissionsUtil;
import com.abelium.inatrace.types.Language;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;

@Service
@Profile("ext")
public class ExtStockOrderCancellationService extends ExtBaseService {

    private final ExtStockOrderFacadeService facadeService;

    public ExtStockOrderCancellationService(ExtStockOrderFacadeService facadeService) {
        this.facadeService = facadeService;
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtStockOrderResponse cancelStockOrder(Long stockOrderId,
                                                     ApiExtCancellationRequest request,
                                                     CustomUserDetails user,
                                                     Language language) throws ApiException {
        if (request == null || request.getReason() == null || request.getReason().isBlank()) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Cancellation reason is required");
        }
        StockOrder stockOrder = fetchEntity(stockOrderId, StockOrder.class);
        PermissionsUtil.checkUserIfCompanyEnrolled(stockOrder.getCompany().getUsers().stream().toList(), user);

        ExtStockOrder ext = em.find(ExtStockOrder.class, stockOrderId);
        if (ext != null && ext.getCanceledAt() != null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Stock order is already canceled");
        }

        BigDecimal available = stockOrder.getAvailableQuantity() != null ? stockOrder.getAvailableQuantity() : BigDecimal.ZERO;
        BigDecimal fulfilled = stockOrder.getFulfilledQuantity() != null ? stockOrder.getFulfilledQuantity() : BigDecimal.ZERO;
        if (available.compareTo(fulfilled) != 0) {
            throw new ApiException(ApiStatus.INVALID_REQUEST,
                    "Cannot cancel stock order because part or all of its quantity has already been processed");
        }

        stockOrder.setAvailable(false);
        stockOrder.setAvailableQuantity(BigDecimal.ZERO);

        if (ext == null) {
            ext = new ExtStockOrder();
            ext.setStockOrderId(stockOrderId);
            ext.setCanceledAt(Instant.now());
            ext.setCancellationReason(request.getReason().trim());
            ext.setCanceledByUserId(user.getUserId());
            em.persist(ext);
        } else {
            ext.setCanceledAt(Instant.now());
            ext.setCancellationReason(request.getReason().trim());
            ext.setCanceledByUserId(user.getUserId());
        }
        em.flush();

        return facadeService.getExtStockOrder(stockOrderId, user, language);
    }
}
