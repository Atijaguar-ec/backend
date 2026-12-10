package com.abelium.inatrace.tools;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Utilidades para comprobantes de entrega y configuraciones de lotes por empresa.
 *
 * El correlativo de entrega ("0001", "0002", ...) y la simplificación de semiproducto
 * a "Cacao" se leen de la columna jsonb {@code company.configuration}:
 * - {@code enableDeliveryReceipt} (o {@code deliveryReceiptSequence}): comprobante secuencial
 * - {@code simplifySemiProductToCacao} (o {@code genericCacaoDisplay}): mostrar "Cacao"
 * - {@code enableQuotaBalance}: control y visualización de cupo
 * - {@code quotaAlertThresholdPercent}: umbral de alerta de cupo (default: 80%)
 *
 * Ambas opciones están DESACTIVADAS por defecto (ausente o false = inactivo).
 * Cada tenant define su propia matriz y ninguna regla de un tenant aplica al otro:
 * UNOCACE y sus asociaciones filiales activan comprobante, cupo y simplificación a
 * "Cacao"; Fortaleza del Valle y sus organizaciones activan comprobante y cupo, y
 * tienen PROHIBIDA la simplificación a "Cacao". Ver los libros maestros en
 * docs/unocace/ y docs/fv/ antes de cambiar una configuración o escribir una migración.
 */
public final class DeliveryReceiptTools {

    public static final String DELIVERY_RECEIPT_CONFIG_KEY = "enableDeliveryReceipt";
    public static final String DELIVERY_RECEIPT_ALT_KEY = "deliveryReceiptSequence";
    public static final String SIMPLIFY_SEMI_PRODUCT_KEY = "simplifySemiProductToCacao";
    public static final String SIMPLIFY_SEMI_PRODUCT_ALT_KEY = "genericCacaoDisplay";
    public static final String QUOTA_BALANCE_CONFIG_KEY = "enableQuotaBalance";
    public static final String QUOTA_ALERT_THRESHOLD_KEY = "quotaAlertThresholdPercent";
    public static final String PUBLIC_DELIVERY_RECEIPT_CONFIG_KEY = "enablePublicDeliveryReceipt";
    public static final String QUOTA_BALANCE_BASIS_KEY = "quotaBalanceBasis";
    public static final String ALLOW_PAST_DELIVERY_DATES_KEY = "allowPastDeliveryDates";
    public static final BigDecimal DEFAULT_QUOTA_ALERT_THRESHOLD_PERCENT = new BigDecimal("80.00");

    private DeliveryReceiptTools() {
    }

    private static boolean isTruthy(Object val) {
        if (val == null) {
            return false;
        }
        if (val instanceof Boolean) {
            return (Boolean) val;
        }
        if (val instanceof Number) {
            return ((Number) val).intValue() == 1;
        }
        if (val instanceof String) {
            String s = ((String) val).trim().toLowerCase();
            return "true".equals(s) || "1".equals(s);
        }
        return false;
    }

    /**
     * Determina si la empresa tiene habilitada la generación y visualización de
     * comprobantes de entrega secuenciales ("0001", "0002", ...).
     */
    public static boolean deliveryReceiptEnabled(Map<String, Object> companyConfiguration) {
        if (companyConfiguration == null) {
            return false;
        }
        return isTruthy(companyConfiguration.get(DELIVERY_RECEIPT_CONFIG_KEY))
                || isTruthy(companyConfiguration.get(DELIVERY_RECEIPT_ALT_KEY));
    }

    /**
     * Determina si la empresa tiene habilitada la sustitución del nombre técnico
     * del semiproducto por la palabra "Cacao" en la vista básica de historial.
     */
    public static boolean simplifySemiProductEnabled(Map<String, Object> companyConfiguration) {
        if (companyConfiguration == null) {
            return false;
        }
        return isTruthy(companyConfiguration.get(SIMPLIFY_SEMI_PRODUCT_KEY))
                || isTruthy(companyConfiguration.get(SIMPLIFY_SEMI_PRODUCT_ALT_KEY));
    }

    /**
     * Determina si la empresa tiene habilitado el control y visualización de
     * saldo de cupo en entregas (enableQuotaBalance).
     */
    public static boolean quotaBalanceEnabled(Map<String, Object> companyConfiguration) {
        if (companyConfiguration == null) {
            return false;
        }
        return isTruthy(companyConfiguration.get(QUOTA_BALANCE_CONFIG_KEY));
    }

    /**
     * Obtiene el umbral porcentual de alerta de cupo configurado para la empresa
     * (por defecto 80.00%).
     */
    public static BigDecimal getQuotaAlertThresholdPercent(Map<String, Object> companyConfiguration) {
        if (companyConfiguration == null) {
            return DEFAULT_QUOTA_ALERT_THRESHOLD_PERCENT;
        }
        Object val = companyConfiguration.get(QUOTA_ALERT_THRESHOLD_KEY);
        if (val == null) {
            return DEFAULT_QUOTA_ALERT_THRESHOLD_PERCENT;
        }
        try {
            BigDecimal parsed;
            if (val instanceof Number) {
                parsed = new BigDecimal(val.toString()).setScale(2, RoundingMode.HALF_UP);
            } else if (val instanceof String) {
                String s = ((String) val).trim();
                if (s.isEmpty()) {
                    return DEFAULT_QUOTA_ALERT_THRESHOLD_PERCENT;
                }
                parsed = new BigDecimal(s).setScale(2, RoundingMode.HALF_UP);
            } else {
                return DEFAULT_QUOTA_ALERT_THRESHOLD_PERCENT;
            }
            if (parsed.compareTo(BigDecimal.ZERO) > 0 && parsed.compareTo(new BigDecimal("100.00")) <= 0) {
                return parsed;
            }
        } catch (Exception ignored) {
        }
        return DEFAULT_QUOTA_ALERT_THRESHOLD_PERCENT;
    }

    /**
     * Formatea un número secuencial con relleno de ceros a 4 dígitos ("0001", "0002", ...).
     */
    public static String formatSequence(long sequence) {
        if (sequence <= 0) {
            return null;
        }
        return String.format("%04d", sequence);
    }

    /**
     * Determina si la empresa tiene habilitada la consulta pública del comprobante
     * de entrega vía código QR sin requerir inicio de sesión.
     */
    public static boolean isPublicDeliveryReceiptEnabled(Map<String, Object> companyConfiguration) {
        if (companyConfiguration == null) {
            return false;
        }
        return isTruthy(companyConfiguration.get(PUBLIC_DELIVERY_RECEIPT_CONFIG_KEY));
    }

    /**
     * Determina si el cálculo y validación de saldo de cupo debe evaluarse sobre el
     * peso neto (descontando humedad y defectos) en lugar de la cantidad bruta registrada.
     * Devuelve {@code true} únicamente si {@code quotaBalanceBasis} es {@code "NET"}.
     */
    public static boolean quotaBalanceUsesNetWeight(Map<String, Object> companyConfiguration) {
        if (companyConfiguration == null) {
            return false;
        }
        Object val = companyConfiguration.get(QUOTA_BALANCE_BASIS_KEY);
        if (val instanceof String) {
            return "NET".equalsIgnoreCase(((String) val).trim());
        }
        return false;
    }

    /**
     * Determina si se permite registrar entregas con fecha anterior a la actual.
     * Por defecto es {@code true} (si la configuración o la clave están ausentes/null)
     * para preservar la compatibilidad con organizaciones existentes (ej. Fortaleza del Valle).
     */
    public static boolean allowPastDeliveryDates(Map<String, Object> companyConfiguration) {
        if (companyConfiguration == null) {
            return true;
        }
        Object val = companyConfiguration.get(ALLOW_PAST_DELIVERY_DATES_KEY);
        if (val == null) {
            return true;
        }
        return isTruthy(val);
    }
}
