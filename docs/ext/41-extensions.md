# API Authorization Matrix — Extension Module (`@Profile("ext")`)

| Método | Ruta | Autorización | Cobertura de prueba |
|---|---|---|---|
| `GET` | `/api/ext/company/{id}/settings` | Miembro activo de empresa o `SYSTEM_ADMIN`/`REGIONAL_ADMIN` | `ExtIntakeAndCancellationTest`, `ExtApiAuthTest` |
| `PUT` | `/api/ext/company/{id}/settings` | `COMPANY_ADMIN` de la empresa o `SYSTEM_ADMIN`/`REGIONAL_ADMIN` | `ExtIntakeAndCancellationTest`, `ExtApiAuthTest` |
| `GET` | `/api/ext/company/{id}/plots/{plotId}/metadata` | Miembro activo de la empresa dueña del predio | `ExtIntakeAndCancellationTest` |
| `PUT` | `/api/ext/company/{id}/plots/{plotId}/metadata` | Miembro activo de la empresa dueña del predio | `ExtIntakeAndCancellationTest` |
| `PUT` | `/api/ext/stock-order` | Miembro activo de la empresa de la instalación | `ExtIntakeAndCancellationTest` |
| `GET` | `/api/ext/stock-order/{id}` | Miembro activo de la empresa propietaria | `ExtIntakeAndCancellationTest` |
| `GET` | `/api/ext/stock-order/quota-balance` | Miembro activo de la empresa propietaria | `ExtIntakeAndCancellationTest` |
| `POST` | `/api/ext/stock-order/{id}/cancel` | Miembro activo de la empresa propietaria (`available == fulfilled`) | `ExtIntakeAndCancellationTest` |
| `GET` | `/api/public/ext/delivery-receipt/{id}` | Público sin login solo si `enableDeliveryReceipt && enablePublicDeliveryReceipt` (`403` en caso contrario; sin PII) | `ExtIntakeAndCancellationTest`, `ExtApiAuthTest` |
| `GET` | `/api/ext/whisp/plots/{plotId}/analysis` | Miembro activo de la empresa dueña del predio | `ExtIntakeAndCancellationTest` |
| `POST` | `/api/ext/whisp/plots/{plotId}/analysis` | Miembro activo de la empresa dueña del predio | `ExtIntakeAndCancellationTest` |
| `POST` | `/api/ext/traceability/processing-sync` | Miembro/cuenta M2M de la empresa de `processingAction` + `Idempotency-Key` | `ExtProcessingSyncTest`, `ExtIntakeAndCancellationTest` |
| `POST` | `/api/ext/traceability/semi-product-sync` | Miembro/cuenta M2M de la empresa propietaria (auto-enlace idempotente a cadena de valor y acción) | `ExtProcessingSyncTest` |
| `POST` | `/api/ext/traceability/stock-order-adjust` | Miembro/cuenta M2M de la empresa propietaria (ajuste auditado de `totalQuantity`/`availableQuantity` sin SQL directo) | `ExtProcessingSyncTest` |
| `POST` | `/api/ext/traceability/stock-order-void` | Miembro/cuenta M2M de la empresa propietaria (anulación de sub-lotes `lotBase`/`lotBase-*` con marca en `ext_stock_order`) | `ExtProcessingSyncTest` |
