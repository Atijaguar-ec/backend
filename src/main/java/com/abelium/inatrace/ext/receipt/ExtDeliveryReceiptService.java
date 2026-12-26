package com.abelium.inatrace.ext.receipt;

import com.abelium.ext.entities.ExtDeliveryReceiptSequence;
import com.abelium.ext.entities.ExtDeliveryReceiptSequenceId;
import com.abelium.ext.entities.ExtStockOrder;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.common.BaseService;
import com.abelium.inatrace.db.entities.common.UserCustomer;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.ext.settings.ApiExtCompanySettings;
import com.abelium.inatrace.ext.settings.ExtCompanySettingsService;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("ext")
public class ExtDeliveryReceiptService extends BaseService {

    private final ExtCompanySettingsService settingsService;

    public ExtDeliveryReceiptService(ExtCompanySettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @Transactional
    public String allocateNextReceiptNumber(Long companyId, int year, String prefix) {
        ExtDeliveryReceiptSequenceId id = new ExtDeliveryReceiptSequenceId(companyId, year);
        ExtDeliveryReceiptSequence seq = em.find(ExtDeliveryReceiptSequence.class, id, LockModeType.PESSIMISTIC_WRITE);
        long next;
        if (seq == null) {
            next = 1L;
            seq = new ExtDeliveryReceiptSequence(id, next);
            em.persist(seq);
        } else {
            next = seq.getLastNumber() + 1L;
            seq.setLastNumber(next);
        }
        return String.format("%s-%d-%06d", prefix, year, next);
    }

    @Transactional
    public ApiPublicDeliveryReceipt getPublicReceipt(Long stockOrderId) throws ApiException {
        StockOrder order = em.find(StockOrder.class, stockOrderId);
        if (order == null || order.getCompany() == null) {
            throw new ApiException(ApiStatus.NOT_FOUND, "Delivery receipt not found");
        }

        ApiExtCompanySettings settings = settingsService.loadSettingsInternal(order.getCompany().getId());
        if (!Boolean.TRUE.equals(settings.getEnableDeliveryReceipt())
                || !Boolean.TRUE.equals(settings.getEnablePublicDeliveryReceipt())) {
            throw new ApiException(ApiStatus.UNAUTHORIZED,
                    "Public QR delivery receipt access is disabled for this organization");
        }

        ExtStockOrder ext = em.find(ExtStockOrder.class, stockOrderId);
        if (ext != null && ext.getCanceledAt() != null) {
            throw new ApiException(ApiStatus.NOT_FOUND, "Delivery receipt was canceled");
        }

        ApiPublicDeliveryReceipt dto = new ApiPublicDeliveryReceipt();
        dto.setStockOrderId(order.getId());
        dto.setReceiptNumber(ext != null ? ext.getReceiptNumber() : null);
        dto.setCompanyName(order.getCompany().getName());
        dto.setFacilityName(order.getFacility() != null ? order.getFacility().getName() : null);
        dto.setLotIdentifier(order.getIdentifier() != null ? order.getIdentifier() : order.getInternalLotNumber());
        if (order.getSemiProduct() != null) {
            dto.setProductLabel(order.getSemiProduct().getName());
        } else if (order.getFinalProduct() != null) {
            dto.setProductLabel(order.getFinalProduct().getName());
        }
        if (order.getMeasurementUnitType() != null) {
            dto.setMeasureUnitCode(order.getMeasurementUnitType().getCode());
        }
        dto.setParcelLot(ext != null ? ext.getParcelLot() : null);
        dto.setProducerInitials(anonymizeFarmer(order.getProducerUserCustomer()));
        dto.setVarietyCode(ext != null ? ext.getVarietyCode() : null);
        dto.setDeliveryDate(order.getDeliveryTime() != null ? order.getDeliveryTime() : order.getProductionDate());
        dto.setGrossQuantity(order.getTotalGrossQuantity());
        dto.setTare(order.getTare());
        dto.setMoisturePercentage(ext != null ? ext.getMoisturePercentage() : null);
        dto.setDamagedWeightDeduction(order.getDamagedWeightDeduction());
        dto.setNetQuantity(order.getTotalQuantity());
        dto.setOrganic(order.getOrganic());
        return dto;
    }

    private String anonymizeFarmer(UserCustomer farmer) {
        if (farmer == null) {
            return null;
        }
        String n = farmer.getName() != null && !farmer.getName().isBlank()
                ? farmer.getName().trim().substring(0, 1).toUpperCase() + "."
                : "";
        String s = farmer.getSurname() != null && !farmer.getSurname().isBlank()
                ? farmer.getSurname().trim().substring(0, 1).toUpperCase() + "."
                : "";
        String combined = (n + (n.isEmpty() || s.isEmpty() ? "" : " ") + s).trim();
        return combined.isEmpty() ? null : combined;
    }
}
