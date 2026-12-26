package com.abelium.inatrace.ext.traceability;

import com.abelium.ext.entities.ExtProcessingSyncLedger;
import com.abelium.inatrace.api.ApiBaseEntity;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.ext.config.ExtBaseService;
import com.abelium.inatrace.components.processingorder.ProcessingOrderService;
import com.abelium.inatrace.components.processingorder.api.ApiProcessingOrder;
import com.abelium.inatrace.db.entities.processingaction.ProcessingAction;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.types.Language;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Idempotent REST contract replacing direct SQL inserts into {@code public.processingorder},
 * {@code transaction}, and {@code stockorder} from external industrial microservices (e.g. {@code ms-shrimp}).
 */
@Service
@Profile("ext")
public class ExtProcessingSyncService extends ExtBaseService {

    private final ProcessingOrderService processingOrderService;

    public ExtProcessingSyncService(ProcessingOrderService processingOrderService) {
        this.processingOrderService = processingOrderService;
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtProcessingSyncResponse syncProcessingOrder(String idempotencyKey,
                                                            ApiProcessingOrder payload,
                                                            CustomUserDetails user,
                                                            Language language) throws ApiException {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Idempotency-Key header (1..128 chars) is required");
        }
        if (payload == null || payload.getProcessingAction() == null || payload.getProcessingAction().getId() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "processingAction.id is required");
        }

        ProcessingAction action = fetchEntity(payload.getProcessingAction().getId(), ProcessingAction.class);
        Long companyId = action.getCompany().getId();

        ExtProcessingSyncLedger existing = em.find(ExtProcessingSyncLedger.class, idempotencyKey.trim());
        if (existing != null) {
            if (!companyId.equals(existing.getCompanyId())) {
                throw new ApiException(ApiStatus.CONFLICT,
                        "Idempotency-Key belongs to another tenant organization");
            }
            return new ApiExtProcessingSyncResponse(existing.getIdempotencyKey(), existing.getProcessingOrderId(), true);
        }

        ApiBaseEntity created = processingOrderService.createOrUpdateProcessingOrder(payload, user, language);
        ExtProcessingSyncLedger ledger = new ExtProcessingSyncLedger();
        ledger.setIdempotencyKey(idempotencyKey.trim());
        ledger.setCompanyId(companyId);
        ledger.setProcessingOrderId(created.getId());
        ledger.setCreatedAt(Instant.now());
        em.persist(ledger);
        em.flush();

        return new ApiExtProcessingSyncResponse(ledger.getIdempotencyKey(), created.getId(), false);
    }
}
