# Upstream Delta Manifest — Backend (`espam/inatrace-backend`)

Lista cerrada de archivos del núcleo de AgStack cuya modificación está autorizada en `agstack_ec` / `ESPAM main`.
Cualquier cambio fuera de esta lista (y fuera de las rutas exclusivas de `ext`) hace fallar `scripts/ext/check-upstream-delta.sh`.

# Formato: `<ruta-relativa> | <motivo>`
pom.xml | Bloque delimitado al final de <dependencies> para spring-boot-starter-oauth2-resource-server y archunit-junit5
