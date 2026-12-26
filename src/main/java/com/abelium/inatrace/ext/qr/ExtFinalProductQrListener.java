package com.abelium.inatrace.ext.qr;

import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import org.hibernate.event.spi.PreInsertEvent;
import org.hibernate.event.spi.PreInsertEventListener;

import java.util.UUID;

/**
 * Automatically populates {@code StockOrder.qrCodeTag} with a UUID v4 whenever a final-product
 * lot is created without an explicit tag.
 */
public class ExtFinalProductQrListener implements PreInsertEventListener {

    private static final long serialVersionUID = 1L;

    @Override
    public boolean onPreInsert(PreInsertEvent event) {
        if (event.getEntity() instanceof StockOrder stockOrder) {
            boolean isFinalLot = stockOrder.getFinalProduct() != null
                    || stockOrder.getQrCodeTagFinalProduct() != null;
            if (isFinalLot && (stockOrder.getQrCodeTag() == null || stockOrder.getQrCodeTag().isBlank())) {
                String generated = UUID.randomUUID().toString();
                stockOrder.setQrCodeTag(generated);
                String[] propertyNames = event.getPersister().getPropertyNames();
                Object[] state = event.getState();
                for (int i = 0; i < propertyNames.length; i++) {
                    if ("qrCodeTag".equals(propertyNames[i])) {
                        state[i] = generated;
                        break;
                    }
                }
            }
        }
        return false;
    }
}
