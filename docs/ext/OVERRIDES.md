# Monitored Core Overrides — Backend (`espam/inatrace-backend`)

Clases del core extendidas mediante `@Primary` en `com.abelium.inatrace.ext`.
Si AgStack modifica cualquiera de estos archivos en `upstream/main` o en una nueva etiqueta `vX.Y.Z`,
`scripts/ext/check-forked-sources.sh` detiene la fusión y muestra el `git diff` exacto para revisión obligatoria.

# Formato: `<git-blob-sha1>\t<ruta-core>\t<clase-ext-dependiente>`
3a6b6849a91de5474a6b5e41815c5b6d9707043d	src/main/java/com/abelium/inatrace/components/stockorder/StockOrderService.java	com.abelium.inatrace.ext.quota.ExtQuotaGuardStockOrderService
6960fe837f6b397253e5a8f4fe4f8e546b0aaea8	src/main/java/com/abelium/inatrace/security/configuration/SpringSecurityConfig.java	com.abelium.inatrace.ext.auth.ExtKeycloakSecurityConfig
dec97955d53dfec5891df816faa687f3d0eb8f81	src/main/java/com/abelium/inatrace/security/configuration/TokenAuthenticationFilter.java	com.abelium.inatrace.ext.auth.ExtKeycloakSecurityConfig
