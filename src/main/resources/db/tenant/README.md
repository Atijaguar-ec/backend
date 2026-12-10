# Migraciones de datos por tenant

UNOCACE y Fortaleza del Valle corren en **servidores y bases independientes**, cada uno con
su propia lógica y sus propios datos. El esquema es común a los dos; la configuración y los
datos no lo son.

## Contrato vigente (numeración lineal + placeholder `${tenant}`)

> **⚠️ Por qué NO usar rangos altos (`V1101+`, `V1201+`) en `db/tenant/*`:**
> Con `spring.flyway.out-of-order = false` y `validate-on-migrate = true` (configuración estándar
> en `application.properties`), si se aplica una versión `V1201` o `V1101`, cualquier migración
> común posterior con versión secuencial (`V18`, `V19`, ...) queda detectada como *ignored / out-of-order*
> y **bloquea el arranque del backend** en la siguiente actualización. Además, las carpetas
> `db/tenant/*` solo entran si el perfil `unocace`/`fortaleza` está activo.

Por eso todas las migraciones viven en **`classpath:db/migration/V<N>__*.sql`** con numeración
lineal única, y las migraciones de **datos exclusivos de un tenant** se acotan mediante el
placeholder de Flyway `${tenant}`:

```sql
-- Ejemplo (ver V18__enable_net_quota_basis_for_unocace_tenant.sql)
UPDATE public.company
SET configuration = COALESCE(configuration, '{}'::jsonb) || '{"miClave": true}'::jsonb
WHERE '${tenant}' = 'unocace';
```

| Entorno | Variable `SPRING_FLYWAY_PLACEHOLDERS_TENANT` | Efecto |
| :--- | :--- | :--- |
| Default / pruebas | `none` (`application.properties`) | No muta filas específicas de un tenant |
| UNOCACE (staging y prod) | `unocace` | Aplica solo bloques `'${tenant}' = 'unocace'` |
| Fortaleza del Valle | `fortaleza` | Aplica solo bloques `'${tenant}' = 'fortaleza'` |

Las carpetas `db/tenant/fv` y `db/tenant/unocace` se conservan vacías únicamente por compatibilidad
de rutas; `FlywayMigrationParseTest` falla si se añade cualquier `.sql` dentro de ellas.

## Prohibido

Delimitar el alcance de una migración por el nombre de la empresa:

```sql
-- NUNCA
WHERE NOT (upper(name) LIKE '%FORTALEZA%' OR upper(abbreviation) LIKE '%FDV%')
```

Fue el origen de la regresión que corrige `V11__align_fv_tenant_configuration.sql`: las
organizaciones socias de un tenant no repiten el nombre de su matriz, así que el `LIKE`
las clasifica en el tenant equivocado. Ver `agent-context.md`, sección 28.

## Requisito de despliegue

Verificar siempre en `docker-compose.yml` / `.env` que `SPRING_FLYWAY_PLACEHOLDERS_TENANT`
esté fijada al slug del tenant (`unocace` o `fortaleza`) antes de arrancar con nuevas migraciones
de datos, y confirmar en el log de Flyway las migraciones aplicadas.
