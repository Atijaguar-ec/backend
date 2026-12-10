-- Activa quotaBalanceBasis=NET (tarjeta #33.1) SOLO en el servidor de UNOCACE.
-- Alcance por placeholder de Flyway ${tenant} (env SPRING_FLYWAY_PLACEHOLDERS_TENANT),
-- nunca por nombre de empresa (ver db/tenant/README.md). En FV ${tenant}=none -> 0 filas.
UPDATE public.company
SET configuration = COALESCE(configuration, '{}'::jsonb) || '{"quotaBalanceBasis": "NET"}'::jsonb
WHERE '${tenant}' = 'unocace'
  AND (configuration ->> 'quotaBalanceBasis') IS NULL;
