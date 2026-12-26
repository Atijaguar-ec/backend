# Upstream Drain Map — Backend (`espam/inatrace-backend`)

Mapa de retiro progresivo (*Upstream-First*) de subpaquetes `ext` candidatos a incorporarse en `agstack/inatrace-backend`.
Cuando AgStack incorpora una capacidad en `vX.Y.Z`, el PR `upgrade/vX.Y.Z` retira el paquete local correspondiente.

| ID | Paquete local en `ext` | Artefacto SQL asociado | Rama candidata | Estado upstream | Acción al fusionarse en AgStack |
|---|---|---|---|---|---|
| U-BE-01 | `com.abelium.inatrace.ext.whisp` | `ext_plot_deforestation_analysis` | `contrib/whisp-persistence` | Pendiente PR `v3.1+` | Migrar filas a tabla oficial y eliminar `ext.whisp`. |
| U-BE-02 | `com.abelium.inatrace.ext.qr` | `StockOrder.qrCodeTag` | `contrib/auto-final-qr-uuid` | Pendiente PR `v3.1+` | Eliminar `ExtHibernateCustomizer` y `ExtFinalProductQrListener`. |
| U-BE-03 | `com.abelium.inatrace.ext.cancellation` | `ext_stock_order.canceled_*` | `contrib/stock-order-cancel` | Pendiente PR `v3.1+` | Redirigir endpoint o retirar `ext.cancellation`. |
| U-BE-04 | `com.abelium.inatrace.ext.auth` (guardia pasiva) | *(ninguno)* | `contrib/conditional-native-auth` | Pendiente PR (2 líneas `@ConditionalOnProperty`) | Simplificar `FilterRegistrationBean` en `ExtKeycloakSecurityConfig`. |
