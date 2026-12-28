# Backend Agent Context — INATrace Cacao (Fortaleza del Valle / UNOCACE)

> **Propósito:** Este archivo documenta las decisiones arquitectónicas, convenciones y reglas
> de este backend. Cualquier agente de IA o desarrollador que trabaje aquí **DEBE** leer este
> archivo antes de hacer cambios. Su objetivo es **evitar regresiones**.
>
> Este documento cubre lo **común** a ambas empresas (stack, convenciones de
> naming, reglas de migraciones). Para infraestructura y despliegue específicos
> de cada una, consultar directamente dentro de este repositorio:
> - [`AGENTS.md`](AGENTS.md) (invariantes rápidas de PostgreSQL 16, Flyway, Keycloak y cacao)
> - [`scripts/install/inatrace-install.sh`](scripts/install/inatrace-install.sh) (despliegue estándar en 8 fases y plantillas en `scripts/install/templates/`)
> - [`ci/fortaleza/README_POSTGRES_UPGRADE.md`](ci/fortaleza/README_POSTGRES_UPGRADE.md) y [`ci/fortaleza/docker-compose.yml`](ci/fortaleza/docker-compose.yml) (operación PostgreSQL 16 y despliegue Fortaleza)

---

## 1. Identidad del Proyecto

| Atributo | Valor |
|---|---|
| **Producto** | INATrace — Plataforma de Trazabilidad Agrícola |
| **Especialización** | Cacao (única). NO es multi-producto. |
| **Organización** | Fortaleza del Valle / UNOCACE |
| **Rama principal de trabajo** | `agstack_dev` |
| **Repositorio** | `Atijaguar-ec/backend` (GitHub) |

---

## 2. Stack Tecnológico

| Componente | Tecnología | Versión |
|---|---|---|
| **Lenguaje** | Java | 17 |
| **Framework** | Spring Boot | 3.3.3 |
| **Persistencia** | Hibernate / JPA | 6.x (Jakarta EE) |
| **Base de datos** | PostgreSQL | 16 (verificado en ambos servidores: `postgres:16.10` Fortaleza, `postgres:16-alpine` UNOCACE) |
| **Dialecto** | `CustomPostgreSQLDialect` | Registra funciones `MONTH`, `YEAR`, `WEEK` |
| **Migraciones** | Flyway | `flyway-database-postgresql` |
| **Autenticación** | Keycloak (OAuth2 Resource Server) | — |
| **Build** | Maven | — |

### Configuración de Naming y Schema
```properties
# Hibernate preserva los nombres Java tal cual (Facility → Facility).
# PostgreSQL foldea identificadores sin comillas a minúsculas → facility, stockorder, etc.
spring.jpa.hibernate.naming.physical-strategy = org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl
spring.jpa.hibernate.naming.implicit-strategy = org.hibernate.boot.model.naming.ImplicitNamingStrategyComponentPathImpl

# Hibernate crea/actualiza el esquema al arrancar; Flyway corre DESPUÉS para DDL adicional + seeds.
spring.jpa.properties.hibernate.hbm2ddl.auto = update

# Flyway
spring.flyway.baseline-on-migrate = true
spring.flyway.out-of-order = true
spring.flyway.validate-on-migrate = false
spring.flyway.table = schema_version
spring.flyway.locations = com.abelium.inatrace.db.migrations,classpath:/db/migrations
```

> **REGLA:** `hbm2ddl.auto = update` crea las tablas base al arrancar.
> Flyway se usa para DDL que Hibernate no puede inferir (defaults, constraints, seeds).
> Las migraciones Flyway deben ser **idempotentes** (`IF NOT EXISTS` / `IF EXISTS`).

---

## 3. Convenciones de Naming

### Base de datos (PostgreSQL) — TODO MINÚSCULAS
PostgreSQL foldea identificadores sin comillas a minúsculas. Hibernate envía los nombres Java
sin comillas, por lo que la tabla real siempre es lowercase:

| Java (entidad) | PostgreSQL (tabla real) |
|---|---|
| `Facility` | `facility` |
| `FacilityType` | `facilitytype` |
| `StockOrder` | `stockorder` |
| `UserCustomer` | `usercustomer` |
| `CertificationType` | `certificationtype` |

- **Tablas:** lowercase sin separadores → `stockorder`, `facilitytype`, `usercustomer`
- **Columnas:** lowercase sin separadores → `weeknumber`, `parcellot`, `organiccertification`
- **Foreign keys:** `{entidad_referenciada}_id` lowercase → `company_id`, `facilitytype_id`
- **Embeddables:** prefijo del campo + `_` → `farm_maxproductionquantity`, `bank_accountnumber`
- **Constraints:** `uk_{descripcion}` → `uk_certification_type_code`

> **REGLA CRÍTICA:** NUNCA usar doble-comillas (`"Facility"`) en migraciones Flyway SQL
> ni en Java migrations, **excepto** para palabras reservadas de PostgreSQL
> (ej: `"order"` en FacilityType). Usar siempre identificadores sin comillas en minúsculas.

### Código Java
- **Entidades:** PascalCase, mismo nombre que la tabla → `StockOrder.java`
- **Campos:** camelCase → `private Integer weekNumber;`
- **DTOs (API models):** Prefijo `Api` → `ApiStockOrder.java`
- **Mappers:** Sufijo `Mapper` → `StockOrderMapper.java`
- **Services:** Sufijo `Service` → `StockOrderService.java`
- **Controllers:** Sufijo `Controller` → `StockOrderController.java`
- **Repositorios:** Sufijo `Repository` → No se usan Spring Data repos; se usa `EntityManager` + Torpedo Query.

### Migraciones Flyway
- **SQL:** `V{YYYY_MM_DD_HH_MM}__{Descripcion}.sql` en `src/main/resources/db/migrations/`
- **Java:** `V{YYYY_MM_DD_HH_MM}__{Descripcion}.java` en `com.abelium.inatrace.db.migrations` (extienden `BaseJavaMigration`)
- **Sintaxis:** PostgreSQL nativo. **NUNCA** MySQL (`SET @var`, `PREPARE/EXECUTE`, `INFORMATION_SCHEMA`-MySQL-style).
- **Baseline limpio:** Las migraciones legadas de 2023 fueron eliminadas (2026-04-13). Solo existen migraciones V2026+.
- **Idempotencia obligatoria:** Todo `ALTER TABLE` debe usar `IF NOT EXISTS` / `IF EXISTS`.
- **Tablas/columnas en SQL Flyway:** Siempre lowercase sin comillas. Ej: `ALTER TABLE stockorder ADD COLUMN IF NOT EXISTS weeknumber INT;`

---

## 4. Campos de Cacao Agregados (Inventario de Referencia)

Estos campos fueron portados desde `staging` (MySQL) y adaptados a PostgreSQL.
**NO deben eliminarse ni modificarse sin revisión explícita.**

### `StockOrder`
| Campo | Tipo | Propósito |
|---|---|---|
| `weekNumber` | `Integer` | Semana de entrega (1–53), trazabilidad estacional |
| `parcelLot` | `String(255)` | Lote de parcela de origen |
| `variety` | `String(255)` | Variedad genética: `NACIONAL`/`CCN51`, o `"1"`/`"2"` con `numericVarietyOptions` (UNOCACE, §18) |
| `organicCertification` | `String(255)` | Certificación del lote: el **nombre ES** del catálogo, como texto (§18) |
| `moisturePercentage` | `BigDecimal` | Porcentaje de humedad medido |
| `moistureWeightDeduction` | `BigDecimal` | Deducción de peso por humedad |
| `netQuantity` | `BigDecimal(38,2)` | Peso neto tras descuentos |
| `finalPriceDiscount` | `BigDecimal(38,2)` | Descuento al precio final |

### `Facility`
| Campo | Tipo | Propósito |
|---|---|---|
| `level` | `Integer` | Nivel jerárquico del área |
| `displayFinalPriceDiscount` | `Boolean` | Flag: mostrar campo descuento en UI |
| `displayMoisturePercentage` | `Boolean` | Flag: mostrar campo humedad en UI |

### `FacilityType`
| Campo | Tipo | Propósito |
|---|---|---|
| `order` | `Integer` | Orden de despliegue visual en UI |

### `FarmInformation` (embebida en `UserCustomer`)
| Campo | Tipo | Propósito |
|---|---|---|
| `maxProductionQuantity` | `BigDecimal` | Capacidad máxima producción (qq) |

### `UserCustomer`
| Campo | Tipo | Propósito |
|---|---|---|
| `personType` | `PersonType` enum | `NATURAL` / `LEGAL` |
| `companyName` | `String` | Razón social (persona jurídica) |
| `legalRepresentative` | `String` | Representante legal |
| `status` | `UserCustomerStatus` enum | `ACTIVE`/`SUSPENDED`/`RETIRED`. **Nullable a propósito** (ver §12); nulo == `ACTIVE` |
| `statusReason` | `String(255)` | Motivo del último *cambio* de estado |
| `statusUpdateTimestamp` | `Instant` | Cuándo cambió el estado |
| `statusUpdatedBy` | `User` (FK) | Quién lo cambió |

Reglas del estado (2026-08-14):
- Transiciones válidas: `ACTIVE`↔`SUSPENDED`, ambos → `RETIRED`, y `RETIRED` → `ACTIVE`
  (el agricultor puede reincorporarse). **No** `RETIRED` → `SUSPENDED`.
  Validado en `UserCustomerStatus.canTransitionTo()`.
- La auditoría registra **cambios**, no altas: crear un agricultor `ACTIVE` deja
  los tres campos de auditoría nulos. Volver a `ACTIVE` **limpia** `statusReason`.
- `status` nulo entrante en un update **no toca** el estado actual (clientes que
  no gestionan el campo pueden seguir editando el resto).

### `Plot`
| Campo | Tipo | Propósito |
|---|---|---|
| `productionEstimate` | `BigDecimal` → `numeric(38,2)` | Estimación de producción (2 decimales) |
| `certificationType` | **FK a `CertificationType`** | Tipo de certificación de la parcela |
| `cocoaVariety` | `CocoaVariety` enum | `ORGANICO` / `CCN51` |

> **No conviertas `certificationType` en un enum.** Se intentó el 2026-08-14 y hubo
> que revertirlo: apunta al **catálogo administrable** `CertificationType`
> (Ajustes → Tipos de certificación), que es **el mismo** que alimenta el campo
> "Tipo de certificación" del formulario de Recepción. Un enum crea un vocabulario
> paralelo que diverge del catálogo en cuanto alguien renombra un valor en Ajustes.
> Si faltan valores, se agregan **desde Ajustes**, no tocando código.
>
> Ojo con la asimetría existente: Recepción guarda su certificación en
> `StockOrder.organicCertification` como **el nombre en texto**, no como FK. Es
> anterior y no se refactorizó; la parcela sí usa FK porque nació sin datos.

### Tablas Nuevas: `CertificationType` + `CertificationTypeTranslation`
Catálogo de certificaciones orgánicas y sellos ambientales con soporte i18n.

### Tabla Nueva: `PlotDeforestationAnalysis`
Resultado de los análisis de deforestación de Whisp por parcela (§14). Historial, no
una fila por parcela: el expediente EUDR tiene que poder mostrar qué decía el análisis
en la fecha de la compra. **Todas las columnas son nullable** (§12) y el índice
`idx_plotdeforestationanalysis_plot` lo crea la migración
`V2026_08_27_10_00__Add_Plot_Deforestation_Analysis`.

---

## 5. Lógica de Negocio Crítica

### Cálculo de Peso Neto (`StockOrderService`)
```
Entregado         = Bruto − Tara
DescuentoHumedad  = Entregado × Humedad / 100    (2 decimales, HALF_UP)
Net               = Entregado − DescuentoHumedad − PesoDañado
cost              = (pricePerUnit − damagedPriceDeduction) × (Net ?? totalQuantity) − finalPriceDiscount
```
- Método: `calculateNetQuantity(ApiStockOrder api, StockOrder entity)`.
- Se calcula automáticamente al guardar un `StockOrder` tipo `PURCHASE_ORDER`.
- `cost` no se redondea en Java: lo redondea la columna `numeric(38,2)` al persistir.
- ⚠️ Regla de UNOCACE (Trello #32): el descuento por humedad se aplica directamente sobre la cantidad entregada en baba (`Bruto - Tara`), y luego se resta la merma/peso dañado. Con $CL=100$, $DH=30\%$ y $DP=1$, $Neto = 100 - 30 - 1 = 69.00$ (no 69.30).
  El orden completo del guardado y lo que exige a los clientes está en §16.

### Orgánico y certificación por defecto (`StockOrderService`)
CCN51 (`"CCN51"` o `"2"`) sin `organic` enviado queda como no orgánica; si una entrega
no orgánica llega sin certificación, se completa con la primera no orgánica del
catálogo. Lo enviado se respeta. Detalle y trampas en §18.

### Reportes Agrupados (`GroupStockOrderService`)
Las queries JPQL de agrupación incluyen: `weekNumber`, `parcelLot`, `variety`,
`organicCertification`, `facilityName`, `farmerName` en los `SELECT` y `GROUP BY`.
La exportación Excel genera columnas adicionales para estos campos.

---

## 6. Reglas de Prohibición (Anti-Patrones)

### ❌ NUNCA hacer

1. **NO agregar lógica de camarón (shrimp).** Este backend es exclusivo de Cacao.
   El micro-frontend `shrimpMfe` es un proyecto separado que NO se despliega en staging/producción de Cacao.

2. **NO usar sintaxis MySQL en migraciones Flyway.**
   - ❌ `SET @var := ...`; `PREPARE ... EXECUTE`; `INFORMATION_SCHEMA` con `TABLE_SCHEMA = DATABASE()`
   - ✅ `ALTER TABLE stockorder ADD COLUMN IF NOT EXISTS weeknumber INT;`

3. **NO usar doble-comillas en identificadores SQL** (excepto palabras reservadas como `"order"`).
   - ❌ `ALTER TABLE "StockOrder" ADD COLUMN "weekNumber" INT;`
   - ✅ `ALTER TABLE stockorder ADD COLUMN IF NOT EXISTS weeknumber INT;`
   PostgreSQL foldea todo a lowercase; poner comillas fuerza case-sensitivity y rompe todo.

4. **NO eliminar campos de Cacao** del inventario de la sección 4 sin revisión explícita del equipo.

5. **NO usar `globally_quoted_identifiers = true`.**
   Esto quoteaba también `columnDefinition` (`"TEXT"`) causando errores de tipo PostgreSQL.
   Se documentó como anti-patrón el 2026-04-13.

6. **NO usar `TokenAuthenticationFilter` ni JWT local.**
   La autenticación se maneja vía `KeycloakJwtAuthenticationConverter` + Spring Security OAuth2 Resource Server.

7. **NO crear nuevas entidades de camarón** (`LaboratoryAnalysis`, `FieldInspection`,
   `ProcessingClassificationBatch`, etc.). Fueron eliminadas intencionalmente.

8. **NO agregar flags de proceso de camarón a `Facility`:**
   `isFieldInspection`, `isLaboratory`, `isClassificationProcess`, `isFreezingProcess`,
   `isCuttingProcess`, `isDeheadingProcess`, `isRestArea`, `isWashingArea`, `isTreatmentProcess`, `isTunnelFreezing`.

9. **NO usar `PersonType` con más valores que `NATURAL` y `LEGAL`.**
   No existen tipos intermedios.

10. **NO reintroducir `CompanyProcessingAction`** en esta fase.
    Fue evaluada y excluida del alcance de la versión premium Cacao.
    El sistema usa directamente la entidad `ProcessingAction` original.

11. **NO usar `CACAO` como valor de variable de entorno.** El valor interno
    correcto es `COCOA` (`INATRACE_PRODUCT_TYPE`, `PRIMARY_PRODUCT_TYPE`).
    `CACAO`/"Cacao" es únicamente texto de interfaz para el usuario final.
    Verificado 2026-07-28: `INATRACE_PRODUCT_TYPE` no lo lee ningún código del
    backend (dead config), y en frontend `normalizeProductType()` solo baja a
    minúsculas sin traducir sinónimos — un valor `CACAO` no rompe el nombre
    mostrado (cae al `default:` del switch) pero sí rompe comparaciones exactas
    como `isProductType('COCOA')` y la resolución de íconos. Ver
    `ina-docs/despliegue/matriz-fortaleza-unocace.md` sección 3 para el detalle
    completo y los archivos que hoy tienen el valor incorrecto.

---

## 6bis. Patrón CRUD de Catálogos (Codebook) — Checklist Obligatorio

> Aplica a cualquier controller bajo `components/codebook/*` (`FacilityType`,
> `MeasureUnitType`, `ProductType`, `CertificationType`,
> `ProcessingEvidenceType`, etc.) y a cualquiera nuevo que se agregue con el
> mismo patrón. Extraído en vivo el 2026-07-29 tras encadenar 6 bugs distintos
> al portar la administración de `CertificationType` — cada uno pasaba
> inadvertido porque el anterior lo enmascaraba (guardaba pero no cerraba el
> modal, o el modal cerraba pero mostraba datos vacíos, etc.). Revisar esta
> lista completa **antes** de dar por terminado un catálogo nuevo o portado,
> no solo hasta que "deje de tirar error".

1. **`createOrUpdate` DEBE devolver `ApiResponse<ApiBaseEntity>`, nunca la
   entidad completa directa.** El frontend (`type-detail-modal.component.ts`)
   chequea `res.status === 'OK'` para decidir si cierra el modal y dispara el
   `saveCallback` (que refresca la lista). Si el endpoint devuelve el DTO
   pelado, `res.status` no existe (o, peor, coincide por casualidad con un
   campo de la propia entidad llamado `status`, como el `ACTIVE`/`INACTIVE`
   de `CertificationType`) y esa condición nunca es `true`: el guardado
   funciona en la base, pero la UI queda como si nada hubiera pasado.
   ```java
   // ❌
   public ApiCertificationType createOrUpdate(...) { return service...; }
   // ✅ (patrón real de FacilityTypeController/ProductTypeController)
   public ApiResponse<ApiBaseEntity> createOrUpdate(...) { return new ApiResponse<>(service...); }
   ```

2. **`delete` DEBE devolver `ApiDefaultResponse`, nunca `void`.** Mismo
   motivo: el frontend espera `res.status === 'OK'` antes de refrescar tras
   borrar.

3. **El método HTTP debe coincidir exactamente con el cliente ya generado en
   `fe/apps/inatrace-fe/src/api/api/<Tipo>ControllerService.ts`.** No asumas
   `@PostMapping` para "crear o actualizar" solo porque es lo más intuitivo:
   la convención real de este cliente (generado por swagger-codegen) es
   `PUT`. Si el backend mapea `@PostMapping` y el cliente manda `PUT`, da
   `405 Method Not Allowed`. Revisar el `.service.ts` real antes de decidir.

4. **El listado paginado (`GET .../list`) debe usar el mapper "completo" (con
   `translations`), no el mapper "Base".** El modal de edición
   (`type-list.component.ts`'s `edit(type)`) recibe la FILA de esta lista
   directamente como `typeElement`, sin volver a pedir el detalle por id. Si
   el mapper de listado omite `translations` (como hace la variante "Base",
   pensada para dropdowns de solo-lectura), el formulario de edición se ve
   con la Etiqueta vacía en todos los idiomas aunque el dato exista en la
   base. Ver `ProductTypeService.getProductTypes` → `toApiProductTypeDetailed`
   como referencia correcta.

5. **El mapper de traducción debe caer al valor base de la entidad si no hay
   traducción para el idioma pedido — nunca a un objeto de traducción vacío
   recién creado.**
   ```java
   // ❌ (bug real en ProductTypeMapper hasta 2026-07-29)
   translation = ....findFirst().orElse(new ProductTypeTranslation());
   apiDto.setName(translation.getName()); // null si no hay traducción
   // ✅ (patrón correcto, ya en CertificationTypeMapper)
   apiDto.setName(translation != null ? translation.getName() : entity.getName());
   ```
   En UNOCACE, la mayoría de los registros migrados desde MySQL solo tienen
   traducción en **español**, ninguna en inglés — este bug se dispara casi
   siempre, no es un caso límite raro.

6. **`entity.getTranslations().clear()` + repoblar en la misma transacción
   requiere un `em.flush()` explícito entre medio**, si la colección tiene un
   unique constraint compuesto (ej. `(entity_id, language)`) con
   `orphanRemoval = true`. Sin el flush, Hibernate puede ejecutar el INSERT
   de la traducción nueva antes del DELETE de la vieja en el mismo flush
   automático, chocando contra el constraint (`duplicate key value violates
   unique constraint`) al reescribir el mismo idioma que ya existía.

7. **Cuidado con `GROUP BY` en el conteo paginado (Torpedo + `orderBy`) bajo
   Postgres estricto** — mismo síntoma que el bug de `DashboardService`
   documentado en la sección de Lógica de Negocio: una query de `COUNT`
   que hereda un `ORDER BY` de una columna no agregada falla en Postgres
   aunque fuera tolerado en MySQL. `PaginationTools.createPaginatedResponse`
   ya tiene un `catch` con fallback de conteo estimado para este caso, pero
   si ves este error en logs para un catálogo nuevo, vale la pena investigar
   la causa real en vez de confiar en el fallback silencioso.

---

## 7. Decisiones Arquitectónicas Documentadas

| Decisión | Razón | Fecha |
|---|---|---|
| Excluir `CompanyProcessingAction` | Solo era un CRUD de personalización por empresa; no es requerido para Cacao | 2026-04-09 |
| Excluir flags de camarón en `Facility` | Son específicos de la operativa camaronera (inspección, laboratorio, clasificación, congelado) | 2026-04-09 |
| Consolidar migraciones en 1 script PostgreSQL | Las migraciones de staging eran incrementales MySQL con muchos fixes/rollbacks; en Postgres partimos limpio | 2026-04-09 |
| Naming lowercase en PostgreSQL | `PhysicalNamingStrategyStandardImpl` sin quoting → PostgreSQL auto-foldea a lowercase. Elimina toda complejidad de comillas dobles | 2026-04-13 |
| Eliminar migraciones V2023 legacy | Eran `DROP COLUMN` de campos que ya no existen en los modelos Java; inútiles en un arranque limpio | 2026-04-13 |
| `hbm2ddl.auto = update` + Flyway | Hibernate crea el esquema base; Flyway aporta DDL idempotente y seeds como safety net | 2026-04-13 |
| Idiomas reducidos a EN/ES | Solo se soportan inglés y español en producción | 2026-04-09 |
| Eliminar `quality_document_id` de StockOrder | Era para documentos de laboratorio de camarón; no aplica a Cacao | 2026-04-09 |
| Migración de Infraestructura Staging a PostgreSQL | Se clona el PostgreSQL limpio en Port 5432 paralelo a MySQL en el Remote Server de `test/fortaleza` para compatibilidad dual | 2026-04-10 |

---

## 8. Herramientas de Sanitización de Datos (MySQL -> PostgreSQL)

El directorio `scripts/` contiene las herramientas en Python necesarias para lidiar con el despliegue a Staging/Producción cuando se requiere la data viva del antiguo entorno MySQL:

- **`migrate_all_cacao_data.py`:**
  Script Python diseñado para extraer datos en bruto desde MySQL vía SSH Tunnel. Contiene regras de sanitización críticas (ej. rechazar `LARVA_GROWING` y variables de camarón, mapear booleanos `BIT(1)` a Strings para Postgres, rellenar defaults `entityversion=0`). Desactiva foreign key checks vía `session_replication_role = 'replica'` temporalmente.
- **Flujo de Restore Seguro:**
  La infraestructura remota asimila de mejor forma el volcado (`pg_dump`) de un contenedor *PostgreSQL Local* pre-poblado por el script, que ejecutar la ingesta remota múltiple de diccionarios.

---

## 9. Estructura del Proyecto

```
backend/
├── src/main/java/com/abelium/inatrace/
│   ├── components/           # Controllers, Services, Mappers, DTOs (por dominio)
│   │   ├── agstack/          # Integración AgStack
│   │   ├── codebook/         # Catálogos (FacilityType, SemiProduct, CertificationType...)
│   │   ├── company/          # Empresa, UserCustomer, CompanyUser
│   │   ├── facility/         # Áreas / Centros de acopio
│   │   ├── groupstockorder/  # Reportes agrupados + Excel
│   │   ├── processingaction/ # Acciones de procesamiento
│   │   ├── product/          # Productos
│   │   ├── stockorder/       # Lotes de entrega (core de trazabilidad)
│   │   └── ...
│   ├── configuration/        # Spring Security (Keycloak), CustomPostgreSQLDialect
│   ├── db/
│   │   ├── base/             # BaseEntity, TimestampEntity
│   │   ├── entities/         # Entidades JPA
│   │   ├── enums/            # Enumeraciones
│   │   └── migrations/       # Migraciones Flyway Java (JpaMigration)
│   └── tools/                # PaginationTools, TorpedoProjector
├── src/main/resources/
│   ├── application.properties
│   ├── application-{dev,staging,prod}.properties
│   ├── db/migrations/        # Migraciones Flyway SQL
│   └── i18n/                 # Mensajes internacionalizados
└── pom.xml
```

---

## 10. Checklist Pre-Commit

Antes de hacer commit de cualquier cambio en el backend, verificar:

- [ ] ¿El cambio es exclusivo de Cacao? (No toca nada de camarón)
- [ ] ¿Las migraciones SQL son PostgreSQL nativo? (No MySQL)
- [ ] ¿Los nombres de tablas/columnas siguen las convenciones de la sección 3?
- [ ] ¿Se actualizaron los DTOs (`Api*`) correspondientes?
- [ ] ¿Se actualizaron los Mappers correspondientes?
- [ ] ¿Se actualizó este archivo `agent-context.md` si se agregaron campos/tablas?
- [ ] ¿El proyecto compila con `mvn clean compile`?
- [ ] **¿Toda columna nueva sobre una tabla con datos es `nullable`?** (§12 — una
      columna `NOT NULL` falla en silencio y la app arranca sin ella)
- [ ] Si la columna es nullable pero el dominio tiene un valor por defecto,
      ¿se normaliza el nulo **tanto en el getter como en la query SQL**? (§12.3)
- [ ] Si se agregaron claves i18n, ¿los acentos van como `\uXXXX`? (§13 — los
      `.properties` son ISO-8859-1)
- [ ] **¿Toda búsqueda de texto nueva usa `TorpedoFunction.lower()` en los dos
      lados?** (§15.3 — en PostgreSQL un `.like()` pelado ignora lo que el
      usuario escribió en minúscula, sin dar error). Verificar con:
      `grep -rn "\.like()" src/main/java --include="*.java" | grep -v "TorpedoFunction.lower"`
- [ ] Si el cambio agrega una opción por empresa, ¿la clave **ausente** reproduce
      exacto el comportamiento anterior? (§15.1)
- [ ] Si tocaste el cálculo de la semana, ¿actualizaste también
      `fe/src/app/shared-services/week-number.util.ts`? (§15.2 — son espejos y el
      backend es el que persiste)
- [ ] Tras desplegar: ¿el log **no** tiene `GenerationTarget encountered exception`
      y la columna **existe** en `information_schema.columns`? (§12.2)
- [ ] Si tocaste `createOrUpdateStockOrder`, `updateUserCustomer` o sus permisos,
      ¿revisaste el contrato de §16? El ERP contable de Fortaleza depende de ese
      comportamiento exacto: una validación nueva hace fallar compras que hoy pasan.

---

## 11. Despliegue a Producción Fortaleza — Trampas Verificadas en Vivo

> Extraído el **2026-08-06/07** durante el primer despliegue real a producción
> (`<PROD_HOST_NAME>`, `<PROD_INTERNAL_IP>` interno / `<PROD_PUBLIC_IP>` público) tras la
> migración a PostgreSQL 16 + Keycloak 26. Todo lo de abajo fue **verificado
> contra los servidores**, no inferido leyendo archivos. Varias afirmaciones
> aquí **contradicen** versiones anteriores de la documentación: cuando eso
> pasa, gana lo que está acá.

### 11.1 Los dos entornos de Fortaleza NO son intercambiables

| | Staging `<STAGING_HOST>` | Producción `<PROD_INTERNAL_HOST>` |
|---|---|---|
| Usuario SSH | `${SSH_STAGING_USER}` | `${SSH_PROD_USER}` |
| Base de datos app | `inatrace_fortaleza_stage` | `inatrace_prod_fortaleza` |
| Usuario de BD | `inatrace` | `inatrace_prod_fortaleza` |
| **Realm de Keycloak** | **`fortaleza`** | **`inatrace_fortaleza`** |
| `DB_VOLUME` | `/opt/inatrace/postgresql_data_test` | `/opt/inatrace/postgresql_data` |
| Almacenamiento de archivos | `/opt/inatrace/uploads` | `/opt/inatrace/file_storage` |
| Cómo despliega el Jenkinsfile | local al agente, solo `inatrace-backend` | remoto vía SSH, **todos** los servicios |

**Nunca copies configuración de un entorno al otro sin traducir estos valores.**
El realm en particular ha causado documentación equivocada dos veces: el
default `INATRACE_KEYCLOAK_ADMIN_REALM=${KEYCLOAK_ADMIN_REALM:-inatrace_fortaleza}`
del compose es **correcto para producción** y equivocado para staging.

### 11.2 El deploy a producción recrea la base de datos

El stage `🚀 Deploy Fortaleza` ejecuta, solo en la rama `main`:

```bash
docker compose up -d --remove-orphans --force-recreate
```

**Sin `--no-deps` y sin nombre de servicio** — o sea recrea `inatrace-postgres`,
`inatrace-keycloak` **y** `inatrace-backend`. Staging en cambio usa
`--no-deps ... inatrace-backend` y solo toca el backend.

Consecuencia crítica: si `DB_VOLUME` del `.env` no apunta **exactamente** al
directorio que el contenedor de Postgres usa hoy, el contenedor recreado
arranca sobre un data dir vacío y **la base de producción queda en blanco sin
ningún error visible**. Antes de cualquier deploy a `main`, correr:

```bash
python3 backend/scripts/fortaleza/preflight_prod.py \
    --ssh ${SSH_PROD_USER}@<PROD_PUBLIC_IP> -i <PATH_TO_SSH_KEY> --backup
```

Ese script (solo lectura salvo `--backup`) compara el `DB_VOLUME` del `.env`
contra el montaje real y aborta con código 1 si difieren. Vive en
`backend/scripts/`, que **está en `.gitignore` completo** — no aparece en el
repo; si no lo encontrás, hay que recrearlo.

### 11.3 `environment{}` de Jenkins pisa las asignaciones en runtime

Bug real que impidió el primer deploy a producción (corregido en `cf75f374`):
`DB_BACKUP_STATUS` estaba declarado en el bloque `environment{}` del
Jenkinsfile. **Jenkins reinyecta ese bloque en cada stage**, así que la
asignación `env.DB_BACKUP_STATUS = 'COMPLETADO'` hecha dentro del stage de
backup quedaba pisada al entrar al stage siguiente, y la guarda de aprobación
abortaba el despliegue aunque el respaldo se hubiera creado correctamente.

**Regla:** cualquier variable que un stage deba modificar en runtime va
inicializada en un bloque `script`, **nunca** en `environment{}`.

### 11.4 Heredocs hacia SSH: comillar el delimitador

El stage de backup usaba `cat <<EOSSH` (sin comillar) mientras el de deploy
usaba `cat <<'EOSSH'` (comillado). Sin comillar, el `$(du -h ...)` de la
verificación se ejecutaba **en el agente Jenkins** en vez del servidor remoto,
donde el archivo no existe — ensuciando el log con
`du: cannot access ... No such file or directory` y mostrando el tamaño vacío.

Ojo con la interacción de Groovy: dentro de `sh '''...'''`, Groovy procesa
`\$` y lo convierte en `$` **antes** de que el shell lo vea, así que escapar
con backslash no protege nada. **Siempre comillar el delimitador**
(`<<'EOSSH'`) y pasar las variables por el entorno del `ssh`:

```groovy
cat <<'EOSSH' | ssh ${SSH_OPTS} "${TARGET}" "VAR='${VAR}' bash -s"
```

### 11.5 Los archivos subidos NO se migran con la base de datos

Producción tenía **53 registros en `document`** pero **1 solo archivo** en
`/opt/inatrace/file_storage`. El endpoint `/api/public/image/{key}` devolvía
500 con `java.nio.file.NoSuchFileException`. La migración copió las filas de
la BD pero no el contenido del disco.

Al migrar o clonar un entorno, **el `pg_dump` no alcanza**: hay que copiar
también el árbol de almacenamiento, respetando que la ruta difiere por entorno
(ver 11.1). Estructura: `GENERAL/` (documentos) e `IMAGE/` con las variantes
`SMALL`, `MEDIUM`, `LARGE`, `XLARGE`, `XXLARGE` más el archivo base.

`GENERAL/` en producción pertenece a `root`, así que escribir ahí requiere
`sudo` (que pide contraseña en ese host); `IMAGE/` pertenece a `administrador`
y sí es escribible por SSH.

### 11.6 Exposición de puertos: no confiar en el compose ni en UFW

El compose versionado no declara `ports:` para Postgres, pero el contenedor que
corría en producción **sí publicaba `0.0.0.0:5432`** — se había creado con una
versión anterior del archivo. Docker inserta sus reglas de iptables **antes**
que UFW, así que el firewall puede parecer cerrado y el puerto estar abierto a
Internet igual.

**Verificá siempre con `docker ps --format '{{.Names}}\t{{.Ports}}'` en el
servidor, no leyendo el compose.** El deploy del 2026-08-07 cerró esa
exposición al recrear el contenedor.

### 11.7 🐛 ABIERTO: consultas con `GROUP BY` que funcionaban en MySQL

En producción se disparan continuamente, en cada carga de la pantalla de
Entregas:

```
SQLState: 42803
ERROR: column "so1_0.productiondate" must appear in the GROUP BY clause or be used in an aggregate function
ERROR: column "so1_0.updatetimestamp" must appear in the GROUP BY clause or be used in an aggregate function
```

MySQL tolera columnas no agregadas en `GROUP BY`; **PostgreSQL es estricto y
las rechaza**. Ya hubo un arreglo previo de esta misma familia (`f422aaf7`,
agregación del Dashboard).

Estado: **sin resolver**. Candidatos revisados:
`components/groupstockorder/GroupStockOrderService.java` (su `SELECT` y su
`GROUP BY` sí coinciden, así que la sospecha principal es el `ORDER BY`
dinámico construido con `request.sortBy`, que puede referenciar una columna
ausente del `GROUP BY`) y `components/dashboard/DashboardService.java`.

Al investigarlo: **no asumas que el `SELECT` es el culpable**; revisá el
`ORDER BY` armado dinámicamente y confirmá contra el SQL real que emite
Hibernate, no contra el JPQL del código.

### 11.8 Infraestructura del agente Jenkins

Jenkins corre en el servidor de **staging** (`<STAGING_HOST>`), no en uno
dedicado. Dos jobs: `Deploy-Backend` y `Deploy-Frontend`, ambos manuales con
parámetro `BRANCH` (`staging` o `main`) — no hay trigger automático por push.

Presiones observadas el 2026-08-07: `/var` al 86% (≈10 GB solo de build cache
de Docker) y swap al 76%. Un reinicio del servicio Jenkins durante un build de
Angular mató el `docker build` con `context canceled`; el pipeline lo reporta
como fallo del despliegue, pero **no es un problema del código**. Antes de
culpar a un cambio, revisá si hubo `Resuming build ... after Jenkins restart`
en el log.


---

## 12. Migraciones de esquema: `hbm2ddl` gana la carrera a Flyway

> Extraído en vivo el 2026-08-14 tras un **500 en producción-staging de
> UNOCACE**. Documentado porque el modo de fallo es silencioso: la aplicación
> arranca sana y el error recién aparece cuando un usuario entra a la pantalla.

### 12.1 La trampa

`application.properties` tiene **dos mecanismos de esquema activos a la vez**:

```properties
spring.jpa.properties.hibernate.hbm2ddl.auto = update   # línea 60
spring.flyway.locations = com.abelium.inatrace.db.migrations, ...  # línea 71
```

El Flyway "custom" de este proyecto (`JpaMigrationStrategy`) recibe un
`EntityManagerFactory` **ya construido**, y construirlo dispara primero el
`hbm2ddl.auto=update` de Hibernate. O sea: **Hibernate intenta reconciliar el
esquema desde el mapeo de la entidad ANTES de que cualquier clase
`JpaMigration` llegue a ejecutarse.**

Consecuencia concreta, verificada en vivo: se agregó

```java
@Column(length = Lengths.ENUM, nullable = false)   // ❌
private UserCustomerStatus status = UserCustomerStatus.ACTIVE;
```

Hibernate generó `alter table usercustomer add column status varchar(40) not null`,
Postgres lo **rechazó** porque la tabla ya tenía 979 filas (no se puede agregar
`NOT NULL` sin default a una tabla poblada), Hibernate **solo lo registró como
`WARN` y siguió arrancando**, y la columna nunca se creó. La app quedó healthy;
el `500` recién apareció al abrir la pantalla de Agricultores:

```
ERROR: column uc1_0.status does not exist
```

### 12.2 Reglas

1. **Toda columna nueva sobre una tabla con datos va `nullable`.** Sin
   excepciones. Si conceptualmente no admite nulos, normalizá el nulo en el
   getter de la entidad y en las queries (ver 12.3), no en el DDL.
2. **Un `WARN` de `GenerationTarget encountered exception` en el arranque es un
   fallo de esquema**, no ruido. Verificalo así tras cualquier despliegue que
   agregue columnas:
   ```bash
   docker logs <contenedor-be> 2>&1 | grep -i "GenerationTarget encountered exception"
   ```
3. **No confíes en que tu `JpaMigration` corrió.** Verificá contra la BD real:
   ```sql
   SELECT column_name FROM information_schema.columns WHERE table_name = 'x';
   ```

### 12.3 El nulo tiene que normalizarse en DOS lugares, no en uno

Si una columna queda nullable pero el dominio dice "nulo == valor por defecto",
hay **dos caminos independientes** que leen ese dato y ambos necesitan la regla:

- **En memoria** — el getter de la entidad:
  ```java
  public UserCustomerStatus getStatus() {
      return status != null ? status : UserCustomerStatus.ACTIVE;
  }
  ```
- **En SQL** — Torpedo consulta la **columna cruda**; el default del getter no
  llega ahí. Ver `CompanyService.userCustomerStatusCondition()`:
  ```java
  equalsWanted.or(Torpedo.condition(userCustomer.getStatus()).isNull())
  ```

Olvidar el segundo hace que **todos los registros previos a la feature
desaparezcan en silencio** de cualquier pantalla que filtre por ese campo.

### 12.4 El resolver custom de Flyway puede no estar corriendo nunca

En UNOCACE staging, `schema_version` tiene **solo la fila `<< Flyway Baseline >>`**:
ninguna clase `JpaMigration` se ejecutó jamás ahí, ni siquiera las de julio. Las
columnas existen únicamente porque son nullable y las creó `hbm2ddl`.

**Implicación práctica:** escribí las migraciones `JpaMigration` de todos modos
(son el registro de intención y sirven en instalaciones limpias), pero **el
diseño no puede depender de que corran**. Por eso la regla 12.2.1 y la
normalización de 12.3 no son redundancia: son el mecanismo real.

---

## 13. Encoding de los bundles i18n (`.properties`)

> Extraído el 2026-08-14. Casi se despliega texto con mojibake.

`messages_{en,es,de,rw}.properties` son **ISO-8859-1**, y
`ResourceBundleMessageSource` (ver `CustomLanguageConfiguration`) los lee como
tal — no define `setDefaultEncoding`.

**Escribir acentos como UTF-8 directo produce mojibake** (`Estimación` →
`EstimaciÃ³n`). Los acentos van como escapes `\uXXXX`, que es el estilo de las
claves preexistentes:

```properties
export.plots.column.productionEstimate.label=Estimación de producción
```

Verificación (emula el lector de `java.util.Properties`):

```bash
python3 -c "
props={}
for line in open('src/main/resources/i18n/messages_es.properties', encoding='iso-8859-1'):
    if '=' in line and not line.startswith('#'):
        k,v=line.rstrip('\n').split('=',1)
        props[k]=v.encode('latin-1','backslashreplace').decode('unicode_escape')
print(props['export.plots.column.productionEstimate.label'])"
```

Cuidado adicional: un enum cuyo nombre supere **40 caracteres** no entra en
`Lengths.ENUM`. `PlotCertificationType.ORGANICO_UE_NOP_BIOSUISSE_NATURLAND_FAIRTRADE_SPP`
tiene 49 y usa `Lengths.DEFAULT` — si se declara con `Lengths.ENUM` se trunca.

---

## 14. Integraciones geoespaciales: AgStack + Whisp

> Escrito el **2026-08-27** al conectar Whisp; revisado el **2026-08-31**. Lo marcado
> como *verificado* se probó contra la API pública real, no contra la documentación.
> Lo marcado como *supuesto* NO se comprobó: tratarlo como pendiente, no como hecho.

| | |
|---|---|
| 14.1 | Cómo encajan AgStack y Whisp, y las dos vías hacia Whisp |
| 14.2 | Hechos verificados de la API de Whisp |
| 14.3 | Hechos verificados de AgStack — **empezar acá si algo falla** |
| 14.4 | La cadena completa, verificada en vivo el 2026-08-31 |
| 14.5 | Reglas de diseño |
| 14.6 | Configuración por entorno |
| 14.7 | Endpoints |

**Si el Geo-ID no se genera**, la escalera de diagnóstico está en §14.3 punto 3 y el modo
de fallo silencioso en §14.5. Guía operativa para humanos:
`ina-docs/operacion/analisis-deforestacion-whisp.md`.

### 14.1 Cómo encajan las dos piezas

```
Parcela (coordenadas)
   └─ AgStack  /register-field-boundary  →  geoId  (columna plot.geoid)
        └─ Whisp  /submit/geo-ids  (o /submit/wkt)  →  token de job
              └─ Whisp  /status/{token}  →  indicadores EUDR  →  plotdeforestationanalysis
```

AgStack **no** hace análisis de deforestación: solo registra el polígono y devuelve un
identificador global (`geoId`). El análisis lo hace Whisp (Open Foris / Forest Data
Partnership). Antes de 2026-08-27 el backend solo tenía la primera mitad.

No busques una implementación de referencia en el proyecto original: los tres repos
oficiales de INATrace —hoy en la organización `agstack` de GitHub, no en `INATrace`—
tampoco tienen integración por API con Whisp, pese a que el material de difusión del
proyecto la anuncia. Verificado el 2026-08-28 sobre `agstack/inatrace-backend`,
`agstack/inatrace-mobile` y `agstack/inatrace-frontend`.

> **Ojo: ya existe una segunda vía hacia Whisp, en el frontend.** El popup de cada
> parcela en el mapa (`shared/map/map.component.ts`) tiene un botón *Open in Whisp* que
> abre un modal con un `<iframe>` a
> `https://whisp.earthmap.org/?aoi=WHISP&boundary&geoId=...&layers={JRCForestMask,CocoaETH,OilPalmFDAP}&scripts={WhispSummary}&statisticsOpen=true`.
> Es **verificación visual**: no guarda nada, no deja fecha ni evidencia, y sólo aparece
> si la parcela tiene `geoId`. Ese botón es también el consumidor del endpoint
> `POST /company/userCustomers/{id}/plots/{plotId}/updateGeoID` (botón *Refresh* cuando
> falta el `geoId`). La integración por API de §14 no lo reemplaza: lo convierte en
> resultado almacenado y auditable. Verificado el 2026-08-28 leyendo el frontend.

### 14.2 Hechos verificados de la API de Whisp

1. **La cabecera es `x-api-key`**, y la key la emite la app web de Whisp desde la página
   de cuenta. Los tokens de Keycloak **no** sirven. Verificado: una key inválida
   responde `401 {"code":"auth_invalid_api_key","message":"Invalid or expired API key."}`.
2. **`/result-fields/lookup-datasets` devuelve CSV, no JSON**, a diferencia de todos los
   demás endpoints (que responden el sobre `{code, message, cause, data}`). Verificado:
   `HTTP 200`, 246 líneas, sin comillas. `WhispClientService.parseCsv()` lo convierte a
   JSON para que el resto del backend solo vea JSON.
3. **Un token es un job, no una parcela.** Un envío en lote devuelve un solo token con
   todas las features dentro. Por eso hoy se envía **una parcela por job**: repartir las
   features de un lote entre parcelas sin un `externalIdColumn` bien atado es una
   fuente silenciosa de resultados cruzados.
4. **Los resultados de Whisp son efímeros** (los snapshots de progreso expiran a los 10
   minutos). Persistir el resultado no es una optimización: es la única copia.
5. **Enviar por geo id exige además la cabecera `x-geoid-token`.** Que ese token sea el
   de AgStack es un **supuesto, no un hecho verificado**. En contra juega un dato duro:
   `GET /api/config` (público) declara `"geoidBaseUrl": "https://data.apps.fao.org/geoid"`,
   o sea que **Whisp resuelve los geo id contra un servicio de la FAO, no contra
   `api-ar.agstack.org`**. No está garantizado que un identificador registrado en AgStack
   sea resoluble ahí. Por eso `WhispAnalysisService` degrada a polígono cuando Whisp
   rechaza el geo id: la geometría es la misma y la parcela no se queda sin analizar.
6. El análisis es **asíncrono** (`analysisOptions.async = true`): submit encola y
   devuelve token, `/status/{token}` responde `202` con `percent` mientras corre y `200`
   con un `FeatureCollection` cuando termina.
7. **`GET /api/config` es público y no pide key.** Es el chequeo de alcanzabilidad más
   barato. Verificado el 2026-08-31, devuelve:
   `geometryLimitSync 250`, `geometryLimitAsync 5000`, `analysisTimeoutSyncSeconds 60`,
   `analysisTimeoutAsyncSeconds 600`, `maxRequestBodySizeKb 10240`,
   `openforisWhispVersion 3.0.0a17`, `geoidBaseUrl https://data.apps.fao.org/geoid`.
   Los límites de geometrías por job son el techo real de cualquier envío en lote futuro.
8. **La API distingue dos fallos de credencial**, y conviene no confundirlos al depurar:
   sin cabecera devuelve `401 auth_missing_api_key` ("API key is required for this
   request"), con una key que no sirve devuelve `401 auth_invalid_api_key`.

### 14.3 Hechos verificados de AgStack

1. **Las credenciales que emite la web de AgStack NO son las que consume este código.**
   `user-registry.agstack.org` → "Generate API Key and Client Secret" entrega un par
   (API Key hexadecimal + Client Secret) que se valida en
   `GET /verify-api-secret-keys` con las cabeceras `API-KEY` y `CLIENT-SECRET`. Pero
   `AgStackClientTokenManager` hace `POST {loginBaseURL}/login` con `{email, password}`
   y espera `access_token`. **Poner la API Key en el `.env` no habilita nada.** Esta
   confusión costó una sesión entera el 2026-08-30/31.
2. **El flujo correcto lo dio el soporte de AgStack por correo** (hilo del 1-9 de octubre
   de 2025, `docs/2026/Gmail-API Keys.pdf`). Son **dos pasos**, y el API Key / Client
   Secret **no intervienen en ninguno**:

   1. `POST` con `{email, password}` -> devuelve `access_token` y `refresh_token`.
   2. `POST https://api-ar.agstack.org/register-field-boundary` con
      `Authorization: Bearer <access_token>` y `{s2_index, wkt}`.

   Se intento exactamente lo contrario --mandar `API-KEY` y `CLIENT-SECRET` como cabeceras
   a `register-field-boundary`-- y devolvio **401**. Esa es la trampa: la web entrega esas
   credenciales pero la API de registro no las acepta.

   **El `access_token` del login si caduca** (el ejemplo del soporte trae `exp` a 4 horas)
   y su `sub` es un UUID de usuario, no el dominio. Por eso queda descartada la idea de
   usar el Client Secret como Bearer: aunque es un JWT sin caducidad, su `sub` es el
   dominio y no el UUID que el registro espera. El refresco cada 3 h de
   `AgStackClientTokenManager` es correcto.

3. **Cual host para el login: `user-registry.agstack.org`, no `api.terrapipe.io`.**
   El ejemplo del soporte usa `POST https://api.terrapipe.io/` --- la **raiz**, sin path.
   Pero este codigo hace `POST {loginBaseURL}/login`, y verificado el 2026-08-31:

   | Llamada | Respuesta |
   |---|---|
   | `POST https://user-registry.agstack.org/login` | `400 {"message":"Invalid request or missing credentials"}` |
   | `POST https://api.terrapipe.io/` | `400 {"message":"Invalid request or missing credentials"}` |
   | `POST https://api.terrapipe.io/login` | **404 Not Found** |

   Los dos primeros son la misma aplicacion con el mismo contrato; en `user-registry` la
   vista esta montada en `/` **y** en `/login` (ver su `app.py`), en terrapipe solo en `/`.
   Con `loginBaseURL = https://api.terrapipe.io` este cliente pegaria contra un 404.

   ```properties
   INATrace.agstack.baseURL      = https://api-ar.agstack.org
   INATrace.agstack.loginBaseURL = https://user-registry.agstack.org
   ```

   **Validado en vivo el 2026-08-31** desde el servidor de staging de UNOCACE: los tres
   hosts (`user-registry.agstack.org/login`, `api.terrapipe.io/` y `api-ar.agstack.org/login`)
   llegan al mismo servicio de autenticacion y responden identico. La configuracion de
   arriba es la correcta para este cliente.

   **Escalera de diagnostico del login**, util porque los codigos distinguen la causa:

   | Respuesta | Significa |
   |---|---|
   | `400 {"message":"Invalid request or missing credentials"}` | El cuerpo no llego o esta mal formado |
   | `401 {"message":"Incorrect Password!"}` | El correo existe, la clave no es la buena |
   | `404` HTML | Host/ruta equivocados (p.ej. `api.terrapipe.io/login`) |
   | `200` con `access_token` | Correcto |

   Que diga "Incorrect Password!" y no "usuario no encontrado" es informacion: confirma
   que el correo esta registrado y que el problema es solo la clave.

4. **El asset registry rechaza campos de mas de 1000 acres (~405 ha)**, confirmado por el
   soporte: fue la causa real del primer fallo reportado, con un WKT de prueba de
   **30.415 acres**. Devuelve **HTTP 200** (no un error) con
   `{"Field area (acres)": ..., "message": "Cannot register a field with Area greater than 1000 acres"}`
   y **sin `Geo Id`**. `generatePlotGeoID` lo registra en el log y devuelve `null`.
5. **Las tres respuestas de `register-field-boundary`**, confirmadas por el soporte, son
   justo las que mapea `ApiRegisterFieldBoundaryResponse`: `200` con `"Geo Id"` al
   registrar; `400` con `"matched geo ids"` si el poligono ya estaba registrado; y `200`
   con solo `message` si excede el area. El DTO existente es correcto.
4. **Las dos URLs son hosts distintos, y ni el upstream ni la documentación lo dicen.**
   El template de `agstack/inatrace-backend` trae las cuatro propiedades vacías, su
   `ci/.env` versionado no tiene ninguna clave `AGSTACK_*`, y ni el README ni la
   documentación técnica mencionan un solo dominio. Resuelto el 2026-08-31 probando ambos
   `/login` con credenciales basura:

   | Host | Respuesta a `POST /login` |
   |---|---|
   | `https://user-registry.agstack.org` | `400 {"message":"Invalid request or missing credentials"}` |
   | `https://api-ar.agstack.org` | sin respuesta (HTTP 000) |

   El primero devuelve JSON con el campo `message`, que es exactamente lo que mapea
   `ApiLoginErrorResponse` y consume el `.onStatus(BAD_REQUEST, ...)` del cliente. Por lo
   tanto:

   ```properties
   INATrace.agstack.baseURL      = https://api-ar.agstack.org        # register-field-boundary
   INATrace.agstack.loginBaseURL = https://user-registry.agstack.org # login
   ```

   El host del asset registry está vivo (`/swagger/` responde 200; `/health` no existe).
   **Pendiente:** que unas credenciales reales sean aceptadas. Lo verificado es la forma
   de la respuesta, no el login completo.
5. **El cliente AgStack del upstream es byte-idéntico al de este fork** antes de las
   correcciones del 2026-08-27 (`diff` sobre `AgStackClientService` y
   `AgStackClientTokenManager`, rama `main`, push del 2026-08-30). Los seis defectos
   corregidos en §14.5 **siguen presentes upstream**: no eran una degradación local.

### 14.4 Cadena completa verificada en vivo

**2026-08-31, UNOCACE staging, parcela 616** (agricultor 523, 1,51 ha, 47 vertices):
AgStack registro el poligono y devolvio
`b3eb95f47f201e73c8a88cbe46078ae13dd6510cd0767f0bd33c8c310244d0d3`, y el visor de Whisp
lo resolvio y dibujo la parcela correcta con las capas de palma, JRC y cacao ETH.

Dos cosas que esto zanja:

- **El `geoId` de AgStack SI es resoluble por Whisp**, pese a que `/api/config` declare
  `geoidBaseUrl` apuntando a la FAO. Ojo al alcance: lo probado es el **visor**
  (`whisp.earthmap.org`), no el endpoint `/submit/geo-ids` de la API. Siguen siendo dos
  caminos distintos y el segundo continua sin verificar.
- **La configuracion de §14.3 punto 3 es la correcta.** Con `baseURL` en
  `api-ar.agstack.org` y `loginBaseURL` en `user-registry.agstack.org`, el login pasa y
  el registro devuelve `Geo Id`.

**Lo que hizo falta para llegar aca**, en orden: las cuatro variables en el `.env` del
servidor (no en el workflow de develop), la contrasena correcta de la cuenta AgStack --la
primera dio `401 Incorrect Password!`--, recrear el contenedor, y **recargar la pagina**
por el bug del globo descrito abajo.

**Bug del frontend corregido el 2026-08-31** (`fe`, `map.component.ts`): el HTML del globo
se arma una sola vez al crear el marcador. Si la parcela no tenia `geoId` en ese momento,
el boton *Open in Whisp* no se generaba ni se le registraba el listener, y `refreshGeoId`
solo reemplazaba el boton por el texto del identificador. Resultado: el usuario veia el
Geo-ID recien creado sin nada que pulsar hasta recargar. Ahora `showGeoIdInPopup()` deja
el globo igual que si la parcela hubiera llegado con `geoId`.

### 14.5 Reglas

- **Nunca llamar a Whisp dentro de una transacción.** Un análisis tarda minutos. Por eso
  `WhispAnalysisService` (orquestación, sin transacción) y `WhispPersistenceService`
  (`@Transactional`) son **beans distintos**: el proxy de Spring no aplica
  `@Transactional` a una llamada interna del mismo bean, y así la llamada HTTP queda
  entre dos transacciones cortas en vez de mantener una conexión abierta.
- **Los nombres de columna de Whisp cambian entre versiones** (`Ind_1_treecover` pasó a
  `Ind_01_treecover`). `WhispAnalysisMapper` busca sin distinguir mayúsculas y cae a una
  regla por substring; lo que no matchea **no se pierde**: el conjunto completo de
  propiedades queda en `resultjson` y se devuelve al cliente en `results`.
- **Una caída de Whisp no es un análisis fallido.** Al refrescar un job, si Whisp no
  responde se deja el estado guardado como está y el motivo viaja solo en esa respuesta.
  Marcarlo `FAILED` perdería un job que probablemente termine bien.
- **Toda integración opcional se apaga sola si no está configurada.** `isEnabled()` en
  ambos clientes; sin credenciales `generatePlotGeoID` devuelve `null` sin intentar el
  login (antes hacía un login fallido por cada parcela guardada).
- **Cuidado: esa misma guarda produce un silencio total en la UI.** Sin AgStack
  configurado, el botón *Refresh* del mapa llama al backend, recibe `200` con `geoId`
  nulo, y el frontend hace `if (data.geoId) {...}` **sin rama `else`**: ni error, ni
  mensaje, ni cambio visual. Y en el log tampoco hay rastro, porque la guarda evita la
  llamada. Si alguien reporta "el botón no hace nada", ese es el primer sospechoso —
  verificar con `docker exec <be> env | grep AGSTACK` antes de buscar en el código.
- **Todo `.block()` lleva timeout.** Sin él, el hilo de la petición espera para siempre
  cuando el servicio externo deja de responder y el pool de Hikari se drena.

### 14.6 Configuración

```properties
INATrace.whisp.baseURL = https://whisp.openforis.org/api   # instancia pública
INATrace.whisp.apiKey  =                                    # vacío = integración apagada
```

La aplicación lee `INATRACE_WHISP_APIKEY` / `INATRACE_WHISP_BASEURL` (relaxed binding de
Spring). Pero **ese no es el nombre que se escribe a mano en ningún lado**: los compose lo
mapean desde un nombre más corto. La cadena completa es:

| Dónde | Nombre | Quién lo pone |
|---|---|---|
| `.env` del servidor | `WHISP_API_KEY`, `AGSTACK_EMAIL`, `AGSTACK_PASSWORD`, ... | a mano |
| compose | `INATRACE_WHISP_APIKEY=${WHISP_API_KEY:-}` | ya versionado |
| aplicación | `INATrace.whisp.apiKey` | Spring lo resuelve |

Entornos reales, verificado el 2026-08-31:

- **UNOCACE staging** (`ci/unocace/docker-compose.yml`) — es el que **auto-despliega con
  push a `staging`**. El pipeline sí sincroniza el compose al servidor, pero **no
  reescribe el `.env`**: sólo actualiza `IMAGE_NAME` y `TAG`. Los valores se ponen a mano
  en `/opt/inatrace-test/.env` y se recrea el contenedor.
- **Fortaleza** (`ci/fortaleza/docker-compose.yml`) — producción, vía Jenkins.
- **`.github/workflows/deploy-backend-develop.yml` NO cuenta.** Lleva la línea del secret
  `DEV_WHISP_API_KEY`, pero sólo se dispara con push a `develop`, y GitHub Actions ejecuta
  la copia del workflow **de la rama pusheada** — donde esa línea no existe. Además
  `develop` está congelada desde 2025-12-19 y sigue en MySQL. Esa línea nunca se ejecuta.

Diagnóstico sin tocar la base de datos: `GET /whisp/status` dice si hay key, si el
servicio responde y si se puede enviar por geo id o solo por polígono.

### 14.7 Endpoints

| Método | Ruta | Qué hace |
|---|---|---|
| `POST` | `/whisp/plots/{plotId}/analysis` | Encola el análisis de la parcela |
| `GET` | `/whisp/plots/{plotId}/analysis` | Último análisis; refresca desde Whisp si el job sigue corriendo |
| `GET` | `/whisp/schemas` | Catálogo de datasets y campos (los "esquemas de análisis") |
| `GET` | `/whisp/status` | Configuración y alcanzabilidad de la conexión |

---

## 15. Configuración por empresa, semanas y búsquedas

> Escrito el **2026-09-04**, al implementar los pedidos de Fortaleza. Lo marcado
> como *verificado* se comprobó con tests o con datos reales ese día.

### 15.1 `company.configuration` es el lugar de las opciones por cliente

Columna **jsonb libre** (`Map<String,Object>` en `Company`, línea ~168). Agregar
una opción por empresa **no requiere migración ni tocar el modelo de la API**: se
lee con `company.getConfiguration()` y se administra desde el frontend. El
espejo, con la lista de claves vigentes, está en `fe/agent-context.md` §14.1.

La regla al agregar la próxima: **el valor ausente tiene que reproducir exacto el
comportamiento anterior**. Si no, cambiaste el sistema para todas las empresas
sin querer.

Ojo, conviven dos mecanismos de configuración por cliente y no son lo mismo:

- **`company.configuration`** (este): datos que un administrador cambia desde la
  aplicación, sin desplegar.
- **`application-<cliente>.properties`** (perfiles Spring, agregados por otro
  frente en 2026-09): configuración de despliegue.

Antes de agregar algo, decidí en cuál de los dos vive. No dupliques.

### 15.2 Numeración de semanas: `WeekNumberTools`

Fortaleza no usa ISO-8601: su semana 1 empieza el **primer lunes de enero** y
corre de lunes a viernes. El esquema sale de `configuration.weekNumberingScheme`;
sin la clave se usa ISO, que es lo que ve el resto.

- **Este cálculo es el que manda.** `createOrUpdateStockOrder` recalcula la
  semana y **descarta lo que manda el frontend** cuando hay fecha de producción.
  Antes de 2026-09-04 imponía ISO siempre, y por eso un arreglo solo en el
  cliente no se guardaba nunca. `fe/src/app/shared-services/week-number.util.ts`
  repite el cálculo para mostrarlo: **si cambiás la regla acá, cambiala allá**.
- **Sábado y domingo devuelven `null`** bajo `FIRST_MONDAY` (no se trabaja). En
  ese caso se respeta el número que el usuario haya escrito a mano. No lo
  "arregles" devolviendo un número.
- Expresar la regla como "primer lunes del año" y no como una fecha ancla
  guardada es deliberado: se recalcula sola cada enero.
- `WeekNumberToolsTest` cubre el caso reportado, el límite de fin de año (el 1 de
  enero de 2027 es la semana 52 de 2026), los fines de semana, el ciclo de
  colores y el retorno a ISO sin configuración. **Verificado**, y además las dos
  implementaciones se compararon sobre las 1.827 fechas de 2024 a 2028: cero
  diferencias.

### 15.3 PostgreSQL distingue mayúsculas en `LIKE` — MySQL no

**La trampa más cara de la migración, y la más fácil de repetir.** MySQL comparaba
texto ignorando mayúsculas por defecto; PostgreSQL **no**. Todas las búsquedas
escritas para el motor anterior quedaron rotas en silencio: la tabla no
encontraba nada escrito en minúscula.

Se corrigieron las **35 búsquedas de los 8 servicios** el 2026-09-04. La forma
correcta, que ya existía en `CompanyService.getUserCustomersForCompanyAndType`:

```java
Torpedo.condition(TorpedoFunction.lower(proxy.getName())).like().any(query.toLowerCase())
```

**Toda búsqueda de texto nueva tiene que ir así.** Un `.like()` sin `lower()`
compila, corre y devuelve resultados — solo que ignora lo que el usuario escribió
en minúscula. No hay error que lo delate. Para verificar que no se coló ninguna:

```bash
grep -rn "\.like()" src/main/java --include="*.java" | grep -v "TorpedoFunction.lower"
```

**Lo que esto NO cubre: las tildes.** Pasar a minúscula no convierte "efraín" en
"efrain". Haría falta la extensión `unaccent` de PostgreSQL, que **no está
instalada** y necesita superusuario y migración. Sigue pendiente de decisión.

### 15.4 Export a Excel: la columna de color va al final

`GroupStockOrderService` agrega "Color de Semana" **al final** cuando la empresa
tiene `weekColorCodes`, y solo entonces. Dos razones que conviene no deshacer:
agregarla al final no corre las columnas que ya consume quien usa el archivo, y
la condición mantiene el export del resto byte a byte igual.

Los estilos de celda se crean **una sola vez fuera del bucle**: POI crea un
objeto por llamada y Excel tiene un tope de estilos por libro, así que crear uno
por celda infla el archivo hasta romperlo.

### 15.5 Dos tests fallan de antes y no son tuyos

`INATraceBackendApplicationTests.contextLoads` y `GroupStockOrderServiceTest` son
`@SpringBootTest`: levantan el contexto completo y **necesitan base de datos
real**, así que fallan en cualquier máquina sin una. Verificado el 2026-09-04
corriéndolos sobre el código sin cambios. Los otros 31 tests pasan. Antes de
culpar a tu cambio por un `mvn test` en rojo, mirá si son solo esos dos.

---

## 16. Contrato de compras y socios para integraciones externas

> Escrito el **2026-09-15**, al revisar el código para la integración con el sistema
> contable de Fortaleza del Valle. La especificación completa está en el workspace
> `giz`, en `docs/fv/especificacion_interoperabilidad_contable_inatrace_fortaleza.md`.
> Todo lo de esta sección se **verificó** en el código ese día, y los datos en la base
> de staging de Fortaleza (solo lectura).

Un sistema externo (el ERP) va a llamar a estos endpoints con un usuario técnico.
Lo que sigue es comportamiento del que **depende**. Cambiarlo no es un refactor: es
un cambio de contrato, y hay que avisar y actualizar la especificación.

### 16.1 Orden real de `createOrUpdateStockOrder` (`PURCHASE_ORDER`)

1. `calculateNetQuantity`: `netQuantity` y `moistureWeightDeduction` (§5).
2. `calculateQuantities`: **exige `api.totalQuantity` y `api.fulfilledQuantity`
   no nulos** ("Total quantity cannot be null!", "Fulfilled quantity cannot be
   null!") **antes** de que nada los calcule. Con ese valor fija `fulfilledQuantity`
   y, en compras nuevas, `availableQuantity`.
3. `switch PURCHASE_ORDER`: **recalcula** `totalQuantity = bruto − tara − merma`,
   pisando lo recibido, y luego `cost`, `balance` y `paid`.

Consecuencias:

- **Los clientes están obligados a enviar `totalQuantity` y `fulfilledQuantity`**,
  aunque el servidor recalcule el total. El ERP envía ambos con `bruto − tara − merma`.
- `availableQuantity` sale del `totalQuantity` **del cliente**. La web envía
  `bruto − tara`, sin merma, así que en sus compras con merma
  `availableQuantity > totalQuantity` (1 caso en staging). Para saber si una compra
  ya se procesó, compara `availableQuantity` con `fulfilledQuantity`, no con `totalQuantity`.
- Si reordenas los pasos para calcular el total antes de validar, el cambio es
  bienvenido, pero no quites la aceptación de los dos campos: el ERP los seguirá enviando.
- `measureUnitType` enviado se **ignora**: la unidad sale del semiproducto.
- La semana se recalcula con `WeekNumberTools` (§15.2), salvo sábado y domingo
  con `FIRST_MONDAY`, donde se guarda el `weekNumber` recibido.
- Toda compra con precio queda con `balance = cost` y `paid = 0` si no hay pagos
  registrados: las 113 compras de Fortaleza en staging aparecen como pendientes.

### 16.2 Lo que la API **no** valida (y los clientes compensan)

| Falta de validación | Dónde | Riesgo |
| :--- | :--- | :--- |
| Estado del productor (`SUSPENDED`/`RETIRED`) | `createOrUpdateStockOrder` | Compras a socios bloqueados. Solo la web filtra. |
| Que `producerUserCustomer` pertenezca a la empresa de la instalación | `fetchEntity(..., UserCustomer.class)` sin chequeo | **Multiempresa CEDIA**: un id equivocado asigna la compra a un socio de otra organización. |
| Que el semiproducto esté habilitado en la instalación | — | La compra se guarda con un producto que la instalación no maneja. |
| Unicidad de `identifier` o idempotencia | — | Un reintento duplica compras. El ERP busca su `ERP:{id}` en `comments` antes de reintentar. |
| Unicidad de `farmerCompanyInternalId` por empresa | `addUserCustomer` | Socios duplicados. |

Agregar cualquiera de estas validaciones es **correcto y deseable** (brechas
B-03, B-05, B-12 y B-16 de la especificación). Pero cambia el contrato: devuelve el
mensaje en un `ApiException` claro, avisa al equipo del ERP y actualiza la
especificación.

### 16.3 `PUT /api/company/userCustomers/edit` — semántica de nulos

- **Lista u objeto nulo** (`plots`, `certifications`, `associations`,
  `cooperatives`, `bank`, `farm`, `location.address.country`) → `NullPointerException`
  y **error 500**, sin guardar.
- **Lista vacía** → **borra** lo que haya: parcelas con su georreferenciación y
  certificaciones. Un cliente que reutilice el cuerpo del alta (`"plots": []`)
  borra las parcelas del socio.
- **`status` nulo → no cambia el estado.** El ERP omite `status` a propósito, para
  no revertir una suspensión hecha entre su lectura y su escritura. **No cambies la
  semántica de `status` nulo.**

Si conviertes los nulos en "sin cambios" (brecha B-17), es una mejora compatible.
Convertir la lista vacía en "sin cambios" **no** lo es: la web la usa para borrar.

### 16.4 Permisos y autenticación

- `DELETE /api/chain/stock-order/{id}` exige **`COMPANY_ADMIN`** o administrador del
  sistema (`checkUserIfCompanyEnrolledAndAdminOrSystemAdmin`). Tampoco impide
  borrar compras ya usadas en un proceso.
- El JWT se resuelve por el claim `email`, con `preferred_username` como respaldo, y
  el usuario se busca con **`fetchUserByEmail`**. Una cuenta de servicio de Keycloak
  (`service-account-<cliente>`, sin email) recibe 401, salvo que el cliente tenga un
  *mapper* que emita el email del usuario técnico.

### 16.5 Columnas que usa el ERP

Verificado con `information_schema` en staging: `cost`, `netquantity` y
`totalquantity` son `numeric(38,2)`; `comments`, `identifier` y `parcellot` son
`varchar(255)`.

- `comments` lleva un texto estructurado del ERP:
  `LC:{estab}-{punto}-{secuencial}|CA:{clave de acceso}|ERP:{id}`. Es la única llave
  entre la liquidación SRI y la compra. **No lo reutilices** ni lo trunques.
- `parcelLot` es texto libre y hoy mezcla nombre de parcela, posición y número
  escrito a mano (ver `fe/agent-context.md` §15.4). La solución de fondo es una FK
  `plot_id` (brecha B-01). No asumas que `parcelLot` identifica una parcela.
- `usercustomer.status` está en **NULL** para los socios anteriores a la migración de
  estados (los 873 de Fortaleza). El getter lo normaliza a `ACTIVE`; en SQL usa
  `coalesce(status, 'ACTIVE')` (misma regla de §12.3).

---

## 17. Sacos de salida de un procesamiento (`repackedOutputs`)

> Escrito el **2026-09-15**, tras encontrar en producción de Fortaleza un lote que
> subía de peso cada vez que se editaba. La causa está en el código base de INATrace
> (viene del original de 2021), así que **afecta a todas las empresas**, no solo a
> Fortaleza: cualquier acción de procesamiento cuyo semiproducto de salida tenga
> `repackedOutputs` con `maxOutputWeight` parte el lote en varios `StockOrder`
> ("sacos"), y todas caían en lo mismo.

### 17.1 Qué es un saco y por qué hay muchos `StockOrder` por lote

Cuando el semiproducto de salida tiene `repackedOutputs`, la salida de un
`ProcessingOrder` **no es un `StockOrder`, son N**: uno por saco, cada uno con
`sacNumber` y con el mismo `repackedOriginStockOrderId` (un UUID que genera el
frontend para agruparlos). El peso del lote es la **suma** de los sacos; el campo
"cantidad de salida" del formulario es solo una ayuda de pantalla y no se guarda.

### 17.2 La trampa: quitar un saco no lo borraba

`ProcessingOrder.targetStockOrders` es `@OneToMany(mappedBy = "processingOrder")`
**sin `orphanRemoval`** ([ProcessingOrder.java](src/main/java/com/abelium/inatrace/db/entities/processingorder/ProcessingOrder.java)).
Hasta el 2026-09-15, `createOrUpdateProcessingOrder` calculaba los sacos que ya no
venían en la petición y solo hacía `entity.getTargetStockOrders().removeAll(...)`:
eso **no genera ningún DELETE**. El saco seguía en la base, con su
`processingorder_id` y su cantidad disponible, y la API respondía **200**.

Consecuencia real (Fortaleza, lote `2026-34-02`): el usuario dejó unas pocas filas
y agregó 14 sacos nuevos; se crearon los 14 y no se borró ninguno de los 42
anteriores → **42 + 14 = 56 sacos, 3.864 kg** cuando el lote debía pesar ~1.000 kg.
Editando otra vez solo se actualizaban las filas que quedaban, así que el peso casi
no bajaba y los `sacNumber` quedaban repetidos.

### 17.3 Reglas al tocar este código

1. **Los sacos quitados se borran con `em.remove`**, no basta con sacarlos de la
   colección. Si alguien reescribe este bloque con `removeAll` a secas, vuelve el
   fallo.
2. **En `TRANSFER` nunca se borra el destino.** Ahí el `StockOrder` destino **es el
   mismo de origen** (la validación exige el mismo ID, ver el `case TRANSFER` de
   `createOrUpdateProcessingOrder`). Borrarlo eliminaría la entrega original del
   socio. Al 2026-09-15 había 31 transferencias con varios destinos en Fortaleza,
   así que no es un caso raro. El borrado solo aplica a `PROCESSING`,
   `FINAL_PROCESSING` y `GENERATE_QR_CODE`.
3. **Antes de borrar, verificar que el saco no se usó:** cantidad consumida
   (`totalQuantity > availableQuantity`), pagos asociados, o transacciones que lo
   tengan como `sourceStockOrder`. Si se usó, `VALIDATION_ERROR`; nunca un OK falso.
   La validación vieja comparaba al revés (`total - available < 0`) y no bloqueaba
   nunca: no la "restaures" por parecer equivalente.
4. **El orden de los sacos importa.** `targetStockOrders` es un `Set` (`HashSet`):
   el orden cambia entre lecturas. `ProcessingOrderMapper` los ordena por
   `sacNumber` y luego por `id`. Sin ese orden, el usuario edita filas distintas
   cada vez que abre la pantalla y termina pisando sacos al azar.
   Lo cubre `ProcessingOrderMapperTest`.

### 17.4 Cómo detectar lotes ya dañados (cualquier empresa)

Los números de saco repetidos son la huella del fallo:

```sql
select so.company_id, so.processingorder_id, so.internallotnumber,
       count(*) sacos, count(distinct so.sacnumber) numeros_distintos,
       sum(so.totalquantity) peso
from stockorder so
where so.processingorder_id is not null and so.sacnumber is not null
group by 1,2,3
having count(*) <> count(distinct so.sacnumber)
order by 1,2;
```

Al 2026-09-15 en producción de Fortaleza salían `2026-34-01` (33 sacos, 26 números)
y `2026-34-02` (56 sacos, 35 números). Corregirlos es trabajo de datos aparte: el
arreglo del código no deshace lo ya guardado.

---

## 18. Variedad 1/2 y certificación no orgánica "Convencional" (UNOCACE)

> Escrito el **2026-09-16** (commit `1bd38c1e`, junto con el frontend `bc1fee1e`).
> *Verificado* ese día con `StockOrderServiceTest` y en `inatrace_unocace_stage`.
> Espejo del frontend: `fe/agent-context.md` §17. Plan, decisiones y conteos:
> `docs/cambios/2026-09-16-unocace-variedad-y-certificaciones-plan.md`.

### 18.1 Dónde vive cada dato

| Dato | Tabla/columna | Forma |
|---|---|---|
| Variedad de la parcela | `plot.cocoavariety` | enum `ORGANICO`/`CCN51`. La pantalla muestra 1/2; **no** migres a números |
| Certificación de la parcela | `plot.certificationtype_id` | FK: renombrar el catálogo no rompe nada |
| Variedad de la entrega | `stockorder.variety` | texto: `"1"`/`"2"` con `numericVarietyOptions`; si no, `NACIONAL`/`CCN51` |
| Certificación de la entrega | `stockorder.organiccertification` | **texto con el nombre ES**: renombrar el catálogo **no** actualiza las entregas |
| Nombre que se muestra | `certificationtypetranslation.name` | **no** `certificationtype.name`: `CertificationTypeMapper` elige la traducción. Al renombrar, actualizá las dos tablas |

### 18.2 Reglas de `StockOrderService` (bloque tras `setVariety`)

- `isCcn51Variety()` acepta `"CCN51"` **y** `"2"`. Antes solo comparaba `"CCN51"`,
  así que las entregas de UNOCACE (que guardan `"2"`) nunca entraban a la regla.
- **Ya no se fuerza `organic = true` para CCN51.** Ese forzado (commit `f422aaf7`)
  contradecía al frontend: guardaba "Orgánico: Sí" con una certificación de
  transición. Ahora CCN51 con `organic == null` pasa a `false`, y un valor enviado
  se respeta.
- `defaultNonOrganicCertificationName()` busca en `CertificationType.findAllActive`
  (ordenado por `code`) la primera cuyo **nombre ES** cumpla
  `isNonOrganicCertificationName()`. Si no hay ninguna, devuelve `null`. **No
  vuelvas a poner un nombre literal**: el `"Transición / Fairtrade / SPP"` que había
  dejó de existir con el catálogo nuevo.
- `isNonOrganicCertificationName()` reconoce
  `convencional | conventional | transicion | transition` (NFD, sin marcas, en
  minúscula). **Tiene que coincidir con `isNonOrganicCertification()` del frontend.**
- Solo se completa la certificación si viene vacía. Este código corre para
  **cualquier** `StockOrder` que pase por aquí; en Fortaleza no aplica, porque su
  frontend siempre manda `organic = true` y una certificación.

### 18.3 Tests

`StockOrderServiceTest` (unitario, sin Spring): 5/5 el 2026-09-16.

```bash
mvn -q -o test -Dtest=StockOrderServiceTest -Dsurefire.failIfNoSpecifiedTests=false
```

`-q` no imprime nada si todo pasa: mirá
`target/surefire-reports/com.abelium.inatrace.components.stockorder.StockOrderServiceTest.txt`.

### 18.4 Script de datos (solo UNOCACE)

`scripts/unocace/sql/2026-09-16-catalogo-certificaciones-y-variedad.sql`. **No está en
git**: el `.gitignore` excluye `scripts/*`, porque ahí vive el dump de producción de
UNOCACE. La copia está en la máquina de Álvaro y el procedimiento, en el plan de `docs/`.

- Renombra por **código** (no por id ni por nombre):
  - `NATURLAND_FT_SPP` → `ORGANICO_UE_NOP_BIOSUISSE_NATURLAND_FT_SPP`
  - `BIOSUISSE_FT_SPP` → `ORGANICO_UE_NOP_BIOSUISSE_FT_SPP`
  - `FAIRTRADE_SPP` → `ORGANICO_UE_NOP_FT_SPP`
  - `TRANSICION_FT_SPP` → `CONVENCIONAL_FT`
  
  También pasa las parcelas de `FAIRTRADE` ("Comercio Justo") a `CONVENCIONAL_FT` y
  deja `FAIRTRADE` en `INACTIVE`.
- Actualiza las traducciones ES y EN, renombra el texto de las entregas, pone
  `organic = false` en las "Convencional Fairtrade", activa `numericVarietyOptions` en
  **todas** las empresas y pasa la variedad de las entregas de `NACIONAL`/`CCN51` a
  `1`/`2`.
- Es idempotente y aborta si no existe la empresa `UNOCACE`. **Nunca en Fortaleza.**
- Hay que correrlo **después** de desplegar este código: con el catálogo nuevo y el
  código viejo, el combo de entregas no orgánicas queda vacío.
- Ejecutado en pruebas el 2026-09-16. Respaldo en el servidor de staging:
  `/root/respaldos/antes-catalogo-certificaciones-20260916_133707.dump`.
- Replicado y ejecutado en producción el 2026-10-29 con respaldo previo:
  `/root/respaldos/inatrace_prod_unocace_antes_certificaciones_20261029_112555.dump`.
  Se actualizaron `certificationtype`, `certificationtypetranslation` (ES: 'Comercio Justo convencional'),
  `stockorder` (entregas y variedad a 1/2) y `company.configuration` desactivando `parcelLotFreeText`
  para restaurar el selector de parcela y auto-completado de variedad y certificación.

### 18.5 Antes de tocar esto, revisá

```bash
grep -rn "organicCertification\|isNonOrganic\|isCcn51" src/main/java ../fe/apps/inatrace-fe/src/app
```

Además del código, dependen del texto guardado:
- las vistas de BI `bi.fact_cacao_purchase` y `bi.rpt_cacao_compras_certificadas`,
  que agrupan por el texto;
- `GroupStockOrderService` (export agrupado);
- `batch-history` y el PDF del frontend, que lo muestran crudo.


---

## 19. Importación masiva de polígonos (GeoJSON)

> Escrito el **2026-09-16**. Espejo del frontend: `fe/agent-context.md` §19. Plan,
> datos y decisiones: `docs/cambios/2026-09-16-unocace-reemplazo-poligonos.md`.
> *Verificado* ese día con los tests unitarios y con el archivo real de UNOCACE
> (104 polígonos de 2 de Mayo) contra una **copia** de `inatrace_unocace_stage`:
> vista previa, rechazos y aplicación. La copia se borró al terminar.

UNOCACE pidió borrar todos los polígonos cargados y dejar solo los validados en campo
(pilotaje con la asociación 2 de Mayo). No se hace por SQL: hay un endpoint con vista
previa, y la pantalla *Agricultores → Importar polígonos (GeoJSON)* lo usa.

### 19.1 Piezas

| Pieza | Qué hace |
|---|---|
| `POST /api/company/{id}/plots/import-geojson` | Solo `SYSTEM_ADMIN`. Multipart `file` + `scope`, `apply`, `skipInvalidFeatures`, `expectedPlotsToDelete`, `expectedPlotsToCreate` |
| `plotimport/PlotGeoJsonReader` | Lee el `FeatureCollection`; errores de archivo → `ApiException`, errores de un elemento → quedan en el elemento |
| `plotimport/PlotGeoJsonImportPlanner` | Puro, sin BD: empareja agricultores, decide lotes, incidencias y qué empresas se reemplazan |
| `plotimport/PlotGeoJsonImportService` | Carga el alcance, aplica el plan en **una** transacción y genera los Geo-ID después del commit |
| `agstack/PlotGeoIdGenerator` | La generación de Geo-ID que antes era privada de `CompanyService`; la usan todos los caminos que crean lotes |

### 19.2 Reglas del archivo (formato de las capas GIS de UNOCACE)

- `ID_INTERNO` = `UserCustomer.farmerCompanyInternalId`, sin distinguir mayúsculas ni
  espacios alrededor. **No** se quita el prefijo `MY`: `0906065859` y `MY0906065859`
  son agricultores distintos en la BD (hay un duplicado de Manuel Avilés así).
- `COD_LOTE` → nombre del lote (obligatorio y único por agricultor).
- `HECTAREA` → tamaño; si falta o es ≤ 0, se usa el área geodésica del polígono.
- `CULTIVOPRI` → cultivo por **nombre** de `ProductType` ("CACAO CCN51", "CACAO
  NACIONAL", como hizo la migración) y variedad: CCN51 → `CCN51`, Nacional →
  `ORGANICO` (= variedad 1, ver §18). Si no coincide, el tipo de producto del
  agricultor con menor id.
- Se aceptan `Polygon`, `MultiPolygon` **de una sola parte** (QGIS exporta así) y
  `Point`. Se rechazan multipartes, huecos, coordenadas fuera de rango y un `crs` que
  no sea WGS 84 (un UTM se guardaría como basura).
- El anillo se guarda **cerrado** (primer vértice repetido), como los 727 de 728 lotes
  que ya había; `PlotGeometryTools` acepta ambos.

### 19.3 Alcance y seguridad

- Los agricultores se buscan en la empresa seleccionada **y sus empresas conectadas**
  (las que comparten un producto con ella: en UNOCACE, las 20 asociaciones). No sirve
  `getAssociations`: las asociaciones de UNOCACE son `PRODUCER`, no `ASSOCIATION`.
- `scope = COMPANY_AND_CONNECTED` borra los lotes de todas esas empresas;
  `MATCHED_COMPANIES` solo los de las empresas que reciben lotes del archivo. Usá el
  segundo para cargar la próxima asociación validada **sin borrar 2 de Mayo**.
- Sin `apply=true` no se guarda nada. Para aplicar hay que mandar los
  `plotsToDelete`/`plotsToCreate` de la vista previa; si cambiaron, se rechaza.
- Con incidencias no se aplica, salvo `skipInvalidFeatures=true` explícito.
- Borrado con JPQL masivo en orden `PlotDeforestationAnalysis` → `PlotCoordinate` →
  `Plot` (un `DELETE` JPQL **no** aplica cascadas) y luego `em.clear()`. No cambies a
  `em.remove` sobre lotes que siguen en `UserCustomer.plots` (EAGER, `orphanRemoval`):
  Hibernate falla con "deleted object would be re-saved by cascade".
- Ninguna otra tabla referencia `plot` por FK. `stockorder.parcellot` es texto sin
  FK (nombre del lote, o la posición "1", "2"… en los datos viejos; ver
  `fe/agent-context.md` §12): las entregas existentes no cambian. No las "arregles".
- **Sin lote no se vende** (`fe/agent-context.md` §12.1). Tras un reemplazo con
  `COMPANY_AND_CONNECTED`, los agricultores de las empresas que no recibieron lotes
  no pueden registrar entregas hasta que se carguen los suyos (o se active
  `parcelLotFreeText` en esa empresa). En UNOCACE, el 2026-09-16, ninguna empresa lo
  tenía activo.
- Se pierden los datos que solo vivían en el lote: certificación, variedad, estimado
  de producción, plantas, Geo-ID y análisis Whisp. UNOCACE decidió recargarlos.

### 19.4 Geo-ID después del commit

Con AgStack configurado (UNOCACE lo está), `apply` registra un
`afterCommit` que genera los Geo-ID en **un** hilo propio (`plot-geoid-backfill`),
uno por lote, cada escritura en su propia transacción corta. La respuesta dice cuántos
quedaron pendientes (`geoIdsPending`) y el log cierra con
`Plot GeoJSON import: generated X of Y AgStack geo ids`. No lo muevas dentro de la
transacción (§14.5): 100 llamadas HTTP tardan minutos. Si el contenedor se reinicia en
medio, los que falten se generan desde el mapa (*Actualizar*).

### 19.4-bis Los mensajes de error van traducidos

> Añadido el **2026-10-22**, tras el reporte de UNOCACE («no puedo cargar polígonos»):
> el aviso salía en inglés y al operador no le decía nada.

Un problema **del archivo entero** viaja como `ApiException`, que lleva texto plano y
no una clave, y el frontend lo pinta tal cual en el toast. Por eso se traduce aquí,
con las claves `plotImport.*` de `i18n/messages_{en,es,de,rw}.properties` y el
envoltorio `plotimport/PlotImportMessages` (`MessageSource` + `Language`). Las
incidencias **por elemento** no: viajan como `PlotGeoJsonImportIssueType` y las
traduce el frontend (`issueLabel()`).

- `uploadGeoData` e `import-geojson` leen la cabecera `language`; el
  `LanguageInterceptor` del frontend la manda en toda petición (`ES` por defecto).
- El bundle se lee como **ISO-8859-1**: `CustomLanguageConfiguration` no fija
  `defaultEncoding`, y hay líneas antiguas en Latin-1 que se romperían si se cambiara.
  Escribe los acentos como `\uXXXX`, nunca el carácter crudo.
- Con argumentos, el valor pasa por `MessageFormat`: un apóstrofo literal se escribe
  doble (`''`), como en la clave `plotImport.error.unsupportedCrs` del inglés.
- El rechazo por CRS es el que más se ve: QGIS exportando en UTM 17S (EPSG:32717)
  en vez de WGS 84. Ahora lo dice en castellano y nombra el sistema.

### 19.5 Arreglos en la subida por agricultor (`uploadGeoData`)

- Ignoraba en silencio todo `MultiPolygon`: con el archivo de UNOCACE respondía OK y
  no creaba nada. Ahora usa el mismo lector y rechaza el archivo si algún elemento no
  se puede guardar.
- Calculaba el área como `m² / 1000`: los tamaños salían **10 veces** más grandes.
  Ahora `m² / 10 000`. Los lotes subidos antes por esa vía conservan el tamaño malo.
- Si el agricultor no tenía tipo de producto, fallaba con `IndexOutOfBounds`.
- **Reconocimiento de propiedades GIS (2026-10-29):**
  - `plotName`: extrae `COD_LOTE` (o variantes `LOTE`, `CODIGO_LOTE`, `ID_DE_UN`, `NAME`, `NOMBRE`, `PLOT_NAME` de forma insensible a mayúsculas), con fallback a `"Plot " + index`.
  - `crop` y `cocoaVariety`: extrae `CULTIVOPRI` (o variantes `CULTIVOGEN`, `CULTIVO`, `CROP`, `VARIEDAD`, `VARIETY`), mapea contra el catálogo de `ProductType` (ej. `CACAO CCN51`, `CACAO NACIONAL`) y asigna `cocoaVariety` (`CCN51` / `ORGANICO`) usando `PlotGeoJsonImportPlanner.cocoaVariety`.
  - `size`: extrae `HECTAREA` (o variantes `HA`, `AREA`, `SIZE`, `SUPERFICIE`) si es $> 0$, con fallback al área geodésica.
  - `createUserCustomerPlot` ahora persiste `cocoaVariety`, `productionEstimate` y `certificationType`.

### 19.6 Pruebas

```bash
mvn -q -o test -Dtest='PlotGeoJson*Test' -Dsurefire.failIfNoSpecifiedTests=false
```

16 tests (lector 10, planificador 6). Dos de los del lector comprueban la traducción
(§19.4-bis) contra el bundle real, no un doble: afirman el texto exacto en castellano
y en inglés, así que una clave que falte o esté mal escrita los pone en rojo.

Los JPQL solo se prueban contra una base real: el procedimiento con una copia de la BD
y un túnel SSH está en el plan de `docs/`.

---

## 20. Orden Manual de Campos Dinámicos de Evidencia (`sortOrder`) (2026-09-29)

### 20.1 Problema
Al crear o ejecutar un proceso de transformación (ej. Exportación o Secado), los campos dinámicos
de evidencia (PEF) se mostraban en orden no determinista o según el ID de inserción, impidiendo
definir una secuencia lógica de captura para los operarios.

### 20.2 Implementación
1. **Migración Flyway:** `src/main/resources/db/migration/V7__add_sortorder_to_processingactionpef.sql`:
   ```sql
   ALTER TABLE processingactionpef ADD COLUMN IF NOT EXISTS sortorder INTEGER NULL;
   ```
2. **Entidad JPA:** `ProcessingActionPEF.java` incluye el campo `@Column(name = "sortorder") private Integer sortOrder;`
   con sus respectivos getters/setters.
3. **DTO de API:** `ApiProcessingEvidenceField.java` incorpora `private Integer sortOrder;`.
4. **Mapeador y Servicio:**
   - `ProcessingActionMapper.java`: al convertir a DTO, ordena `requiredEvidenceFields` por `sortOrder`
     ascendente (`Comparator.comparing(ApiProcessingEvidenceField::getSortOrder, Comparator.nullsLast(Comparator.naturalOrder()))`).
   - `ProcessingActionService.java`: al guardar/actualizar la acción de proceso, persiste el valor de
     `sortOrder` en cada relación `ProcessingActionPEF`.

---

## 21. Trazabilidad EUDR: Grafo de Lotes vs. Parcelas, TRACES-NT y Automatización QR

### 21.1 Distinción Ontológica Estricta: `Plot` vs `StockOrder`
En el lenguaje coloquial rural se suele denominar "lote de terreno" a la finca o predio. En el backend de INATrace esta confusión genera defectos severos de integridad:
- **`Plot` (Parcela / Predio agrícola):** Entidad `com.abelium.inatrace.db.entities.common.Plot`. Representa la tierra física donde se cultiva el cacao. Contiene coordenadas WGS84 (`List<PlotCoordinate>`), área en hectáreas (`size`), agricultor dueño (`UserCustomer`), `geoId` de AgStack y análisis satelital (`PlotDeforestationAnalysis`). **Una parcela nunca se vende ni se ensaca directamente.**
- **`StockOrder` (Lote físico / comercial):** Entidad `com.abelium.inatrace.db.entities.stockorder.StockOrder`. Representa el cacao acopiado o procesado (ej. 200 sacos de cacao seco fermentado listo para exportar). Contiene peso neto (`amount`), unidad (`MeasureUnitType`), tipo de producto (`ProductType`), almacén (`Facility`) e identificador público (`qrCodeTag`). **Un lote de salida es casi siempre una mezcla agregada de múltiples parcelas.**

### 21.2 Grafo de Trazabilidad (DAG) y Reconstrucción Retrospectiva
La trazabilidad en INATrace es un Grafo Acíclico Dirigido:
$$\text{Plot} \longleftrightarrow \text{Transaction} \longleftrightarrow \text{ProcessingOrder} \longleftrightarrow \text{StockOrder}$$
Para emitir una Declaración de Debida Diligencia (DDS) en TRACES-UE o generar la vista B2C, el backend debe navegar el grafo hacia atrás (*backward trace*) desde el `StockOrder` final pasando por las órdenes de procesamiento intermedias hasta obtener la lista exhaustiva de `Plot` y productores involucrados.

### 21.3 Automatización del Identificador de Lote (`qrCodeTag`)
- **Problema histórico verificado:** El 100% de los lotes auditados (911 de 911 en UNOCACE y Fortaleza del Valle) tenían `qrCodeTag = null` porque el sistema dependía de ingreso manual.
- **Regla técnica:** Al crear o cerrar un `StockOrder` de salida en `ProcessingOrderService` (etapa final de secado o ensacado), el backend debe autogenerar un UUID v4 determinista si el campo está vacío:
  ```java
  if (StringUtils.isBlank(stockOrder.getQrCodeTag())) {
      stockOrder.setQrCodeTag(UUID.randomUUID().toString());
  }
  ```
- **Doble propósito:**
  1. **B2B / Regulatorio:** Clave de correlación unívoca e inmutable para TRACES-NT / aduanas europeas (DDS).
  2. **B2C / Consumidor Final:** Genera el código QR público que se imprime en sacos/empaques y redirige al portal `/b2c` sin autenticación.

### 21.4 Contrato Regulatorio EUDR (Reglamento UE 2023/1115)
- **Fecha de corte de no deforestación:** **31 de diciembre de 2020**. Tierras deforestadas con posterioridad a esta fecha no pueden exportar cacao a la Unión Europea.
- **Geolocalización en Datum WGS84 (EPSG:4326):**
  - Predios $\le 4.0$ ha: se permite centroide (punto latitud/longitud con al menos 6 decimales).
  - Predios $> 4.0$ ha: **estrictamente obligatorio** polígono cerrado (`PlotGeometryTools.closedRing()`).
- **Interoperabilidad TRACES-NT:** El conector debe generar esquemas **JSON-LD** para la API de DG SANTE con: RUC exportador, UUID del lote (`qrCodeTag`), peso neto en kg, código territorial DPA INEC de 6 dígitos y lista georreferenciada de parcelas.

### 21.5 Integración Satelital Whisp / AgStack (Activos Preexistentes)
- **Persistencia en BD:** Ya existe la tabla `plotdeforestationanalysis` y la entidad `PlotDeforestationAnalysis.java` con índices (`V2026_08_27_10_00__Add_Plot_Deforestation_Analysis.java`).
- **Servicio:** `WhispAnalysisService.java` implementa la consulta y refresco de jobs asíncronos contra la API de Whisp.
- **Regla anti-regresión:** **NO** crear tablas duplicadas ni alterar la entidad existente. La tarea pendiente del nuevo alcance es acoplar estos dictámenes al reporte DDS de TRACES-UE y mostrarlos en el frontend.

### 21.6 Límite Contractual: GS1 EPCIS 2.0 vs. TRACES-NT
- GS1 EPCIS 2.0 es **únicamente un marco conceptual de eventos (Quién, Qué, Dónde, Cuándo, Por qué)**.
- **PROHIBIDO** comprometer o implementar un servidor GS1 EPCIS 2.0 en el backend o imponer membresías GLN/GTIN a las cooperativas. Las únicas salidas formales son **JSON-LD para TRACES-NT** y **CSV delimitado por ';' con UTF-8 BOM para Agrocalidad GUIA** (`bi.rpt_cacao_agrocalidad_guia`, ADR-BI-001).

### 21.7 Invariantes de Arquitectura (ADRs Obligatorios)
- **ADR-007:** Una instancia física y una base de datos PostgreSQL 16 por organización (Fortaleza en ESPAM/CEDIA; UNOCACE en Hetzner).
- **ADR-008:** Solo Flyway modifica el esquema. `spring.jpa.hibernate.ddl-auto = validate` obligatorio en todos los ambientes.
- **ADR-010:** Una sola canalización CI/CD y artefacto Docker estándar parametrizado por `org.env`.
- **ADR-016:** `shrimpMfe` y `ms-shrimp` están estrictamente excluidos de los despliegues de cacao.

---

## 22. Dominio UNOCACE: Control de Cupo Anual, Umbral Configurable y Salvaguarda Multi-Tenant

### 22.1 Aislamiento Multi-Tenant mediante `company.configuration`
- **Principio:** Ninguna funcionalidad de UNOCACE debe afectar las operaciones ni bases de datos de Fortaleza del Valle.
- Las capacidades de UNOCACE se gobiernan por claves en `public.company.configuration`:
  - `enableDeliveryReceipt`: habilita correlativo numérico secuencial a 4 dígitos ("0001", "0002", ...).
  - `simplifySemiProductToCacao`: simplifica el nombre a "Cacao" en vistas estándar.
  - `enableQuotaBalance`: activa cálculo y validación de saldo de cupo.
  - `quotaAlertThresholdPercent`: porcentaje de alerta preventiva (default: `80.00`).
- **Nivel Instalación:** `facility.displayquotabalance` (`true` en UNOCACE, `false` en FV).
- **Lógica en Backend:** `DeliveryReceiptTools.quotaBalanceEnabled(company.getConfiguration())`. Si devuelve `false` (caso Fortaleza del Valle), `getQuotaBalance()` retorna DTO inactivo sin cómputos, y `validateQuotaBalanceForPurchaseOrder()` no realiza ninguna validación ni bloqueo.

### 22.2 Reglas de Negocio del Cupo Anual
1. **Ventana Temporal Estricta:** El cupo aplica únicamente al **año calendario de la fecha de producción/entrega** (`01/01/{yr}` a `31/12/{yr}`). NUNCA cruzar períodos anuales.
2. **Cálculo de Consumo:** Se totalizan las entregas activas tipo `PURCHASE_ORDER` del productor para ese año calendario y empresa, restándolas del cupo inicial asignado en quintales ($1\text{ qq} = 100\text{ lb}$).
3. **Alerta Preventiva Dinámica:** Si `(totalDelivered + currentDelivery) / initialQuota >= quotaAlertThresholdPercent / 100`, el backend marca `isNearLimit: true`. No bloquea la entrega.
4. **Bloqueo Mandatorio al 100%:** Si `currentDelivery > remainingBalance` o `remainingBalance <= 0`, `validateQuotaBalanceForPurchaseOrder(...)` lanza `ApiException(ApiStatus.VALIDATION_ERROR, ...)` bloqueando la persistencia en base de datos.

### 22.3 Migraciones Flyway y Parser Test
- Migraciones relacionadas: `V4` (columna `deliveryreceipt`), `V5` (correlativos y config UNOCACE), `V6` (columna `displayquotabalance` y `enableQuotaBalance`), `V8` (umbral al 80% y purga explícita en FV).
- **Regla Anti-Regresión:** Toda migración SQL en `src/main/resources/db/migration/` debe registrarse en `FlywayMigrationParseTest.java` y pasar en verde.

---

## 23. Anulación de Entregas y Órdenes de Stock (`StockOrder` Status y Auditoría) (2026-10-08)

### 23.1 Problema
Anteriormente, una entrega o movimiento erróneo no podía cancelarse de forma trazable en el sistema. Los operarios debían recurrir a ajustes manuales o modificaciones directas en base de datos, lo que corrompía los correlativos secuenciales y la auditoría.

### 23.2 Implementación
1. **Migración Flyway:** `src/main/resources/db/migration/V9__add_stockorder_cancellation.sql`:
   ```sql
   ALTER TABLE public.stockorder ADD COLUMN IF NOT EXISTS status character varying(40) DEFAULT 'ACTIVE';
   ALTER TABLE public.stockorder ADD COLUMN IF NOT EXISTS cancellationreason character varying(255);
   ALTER TABLE public.stockorder ADD COLUMN IF NOT EXISTS cancellationtimestamp timestamp(6) with time zone;
   ALTER TABLE public.stockorder ADD COLUMN IF NOT EXISTS canceledby_id bigint;
   ```
   - Registra foreign key condicional a `public."User"(id)`.
   - Crea índices en `(canceledby_id)` y `(company_id, status)`.
   - Replica los campos en `stockorder_aud` para la auditoría de Hibernate Envers.
2. **Entidad JPA:** `StockOrder.java`:
   - Campos: `status` (`ACTIVE` / `CANCELED`), `cancellationReason`, `cancellationTimestamp`, y relación `@ManyToOne` `canceledBy`.
3. **Reglas de Negocio en Servicios:**
   - **Exclusión de Stock Disponible:** Toda orden con `status = 'CANCELED'` se excluye automáticamente de consultas de stock disponible y procesos de transformación de lotes.
   - **Cómputo de Cupo:** En `QuotaBalanceService` / `StockOrderService`, las entregas canceladas **no** restan cupo al agricultor.
   - **Inmutabilidad:** Una orden cancelada no puede ser reactivada ni modificada en sus valores físicos (pesos, precios, productor).

---

## 24. Endpoint Público de Comprobante de Entrega por Código QR (`/api/public/delivery-receipt/{id}`) (2026-10-08)

### 24.1 Problema
Productores y transportistas necesitan consultar los datos de recepción y pesaje en sus dispositivos móviles mediante el código QR impreso en el ticket térmico, sin necesidad de tener credenciales de usuario en INATrace (Keycloak). Sin embargo, cada organización decide si permite o no esta trazabilidad abierta (ej. UNOCACE sí, Fortaleza del Valle no).

### 24.2 Implementación
1. **Migración Flyway:** `src/main/resources/db/migration/V10__add_public_delivery_receipt_config.sql`:
   - Habilita `enablePublicDeliveryReceipt: true` en el JSONB `configuration` de todas las organizaciones de UNOCACE.
   - Purga la clave `enablePublicDeliveryReceipt` de Fortaleza del Valle para mantener el acceso privado por defecto.
2. **Controlador Público:** `PublicController.java`:
   - Endpoint: `GET /api/public/delivery-receipt/{id}` marcado con `@PermitAll` / sin interceptor de seguridad Bearer.
   - Invoca `StockOrderService.getPublicDeliveryReceipt(id, language)`.
3. **Validación de Seguridad y Tenant Gate:**
   - `StockOrderService` recupera la orden y consulta la empresa propietaria:
     ```java
     if (!DeliveryReceiptTools.isPublicDeliveryReceiptEnabled(stockOrder.getCompany().getConfiguration())) {
         throw new ApiException(ApiStatus.FORBIDDEN, "Public delivery receipt is disabled for this organization");
     }
     ```
   - Si la empresa tiene deshabilitado el acceso público, el endpoint rechaza con `403 Forbidden`.
   - El payload retornado (`ApiStockOrder`) sanitiza información sensible interna y sólo expone los datos necesarios para el comprobante (productor, lote, peso bruto/tara/neto, humedad, precio, fecha).

---

## 25. Estimación de Producción en Parcelas (`UserCustomerPlot.maxProductionQuantity`): Unidad Quintales (qq) (2026-10-08)

### 25.1 Problema
En el formulario del agricultor, el campo "Estimación de producción" se guardaba como un número plano (`maxProductionQuantity`) sin unidad visible. Los usuarios asumían que eran sacos de 69 kg o kilogramos, cuando en el modelo de cacao ecuatoriano las entregas de acopio y cupo se operan en quintales (1 qq = 100 libras).

### 25.2 Convención y Reglas de Negocio
1. **Unidad Canónica:** El campo numérico `maxProductionQuantity` en `UserCustomerPlot` y `Plot` representa **Quintales (qq)**.
2. **Relación con Cupo de Entrega:**
   $$\text{Cupo disponible en libras} = \text{maxProductionQuantity (qq)} \times 100\text{ lb/qq}$$
3. **Exportaciones Excel/CSV:** Los reportes y exportadores de datos de parcelas y agricultores deben utilizar explícitamente el encabezado:
   `Estimación de producción (qq)` para evitar ambigüedad con kilogramos o sacos.

---

## 26. Consultas de Paginación y Conteo sin ORDER BY (Prevención de `UnexpectedRollbackException`) (2026-10-08)

### 26.1 Problema
Al paginar listados ordenados por columnas específicas (ej. lotes o entregas ordenadas por fecha/código), las consultas de conteo (`count(*)`) generadas por Torpedo / Spring Data arrastraban la cláusula `ORDER BY`. En PostgreSQL, un `ORDER BY` en una consulta de conteo con agregaciones o proyecciones complejas genera un error de sintaxis SQL que marca la transacción como rollback-only, lanzando un `UnexpectedRollbackException: Transaction silently rolled back`.

### 26.2 Solución en `PaginationTools.java` y `TorpedoProjector.java`
- Se normalizó el generador de consultas de conteo para despojar rigurosamente toda cláusula `ORDER BY` antes de ejecutar el `count(*)`:
  ```java
  // PaginationTools limpia la consulta antes de contar
  query = stripOrderBy(query);
  ```
- **Regla Anti-Regresión:** Toda nueva consulta paginada que utilice `TorpedoQuery` o HQL/JPQL nativo debe validar que el `countQuery` no contenga cláusula `ORDER BY`. Ver tests unitarios en `PaginationToolsTest.java`.

---

## 27. Interoperabilidad con ERP Contable, Báscula y Trazabilidad Pública QR (Fortaleza del Valle — 2026-10-09)

### 27.1 Contexto
Fortaleza del Valle (Empresa ID: 5) integra su sistema contable y de báscula externa directamente con los endpoints REST de INATrace para registrar liquidaciones de compra de Cacao en Baba (`PUT /api/chain/stock-order`), consultar saldos de cupo anual (`GET /api/chain/stock-order/quota-balance`) y permitir la consulta pública de comprobantes mediante códigos QR en tickets térmicos (`GET /api/public/delivery-receipt/{id}`).

### 27.2 Reglas Técnicas y de Negocio
1. **Parcela Obligatoria (`parcelLotFreeText = false`):**
   - Configuración en `company.configuration`: `"parcelLotFreeText": false`.
   - `StockOrderService` valida que el campo `parcelLot` coincida exactamente con el nombre de una parcela registrada en `Plot` para el agricultor en la empresa. No se admiten strings genéricos ("1", "Lote 1", etc.). Si el socio no tiene parcelas o no coincide, rechaza con `400 VALIDATION_ERROR`.
2. **Unidad Oficial: Libras (`PESOLIBRA`):**
   - Para Cacao en Baba (`semiProduct.id = 1`), los pesajes cuantitativos viajan en Libras.
   - Si la báscula física lee en kilogramos, debe convertirse en origen: $\text{libras} = \text{round}(\text{kg} \times 2.20462, 2)$.
3. **Control de Cupo Anual de Producción (`enableQuotaBalance = true`):**
   - Se evalúa contra el año calendario de la entrega (`01/01/{año}` a `31/12/{año}`).
   - La estimación de la parcela está en Quintales ($1\text{ qq} = 100\text{ lb}$). Se multiplica por 100 para evaluar el saldo en libras.
   - Si `totalDelivered + currentDelivery > initialQuotaInUnit`, rechaza con `400 VALIDATION_ERROR`.
4. **Seguridad OAuth2 y Cuentas Técnicas en Base de Datos:**
   - `KeycloakJwtAuthenticationConverter` extrae el `preferred_username` del JWT y exige que el usuario exista en la tabla `"User"` de PostgreSQL y posea rol `COMPANY_ADMIN` en `companyuser` para la empresa 5.
   - Cuentas aprovisionadas: `service-account-inatrace-backend` y `service-account-erp-contable`.
5. **Idempotencia y Conciliación SRI en `comments`:**
   - Toda compra lleva: `LC:{estab}-{pto}-{secuencial}|CA:{clave_acceso_49d}|ERP:{id_interno_erp}`.
   - Permite consultar `GET /api/chain/stock-order/list/company/5` para evitar duplicar pesajes ante caídas de red.
6. **Trazabilidad Pública QR sin Login:**
   - `company.configuration` en Empresa 5 contiene `"enableDeliveryReceipt": true` y `"enablePublicDeliveryReceipt": true`.
   - Permite la lectura anónima en `GET /api/public/delivery-receipt/{id}` (`@PermitAll`).





---

## 28. Aislamiento de Configuración por Tenant: Nunca Decidir el Tenant por el Nombre de la Empresa (2026-10-16)

### 28.1 Problema
Las migraciones `V4` a `V10` identificaban al tenant con una coincidencia de texto sobre `company.name` / `company.abbreviation`, bajo la premisa *"toda empresa que no se llame FORTALEZA es UNOCACE"*:

```sql
WHERE NOT (upper(name) LIKE '%FORTALEZA%' OR upper(abbreviation) LIKE '%FDV%' ...)
```

Esa premisa es falsa. Backend y frontend son un único código desplegado a **dos servidores y bases independientes** (`inatrace_unocace` e `inatrace_fortaleza`), cada uno con su propia lógica y sus propios datos. Cada base contiene a su organización matriz **y a todas sus organizaciones socias**, que no repiten el nombre de la matriz. En la base de Fortaleza del Valle el resultado fue un daño simétrico:

| Empresa en la base de FV | Efecto del `LIKE` |
| :--- | :--- |
| `ASOCIACION AGRICOLA VALLE DEL CARRIZAL`, `ASOCIACIÓN AGRÍCOLA RÍO GRANDE`, `ASOCIACIÓN AGRÍCOLA AROMA DE QUIROGA` | Tratadas como UNOCACE: recibieron `simplifySemiProductToCacao`, `quotaAlertThresholdPercent` y correlativos de comprobante en sus compras históricas (`V5` paso 3). |
| `FORTALEZA DEL VALLE`, `Corporación Fortaleza del Valle`, `ASOCIACIÓN AGRÍCOLA FORTALEZA DE GUARUMAL` | Tratadas como "a excluir": se les **borraron** `enableQuotaBalance`, `enableDeliveryReceipt` y `enablePublicDeliveryReceipt`, que el libro maestro de FV exige en `true`, y se apagó `displayquotabalance` en sus centros de acopio. |

### 28.2 Regla
1. **Cada tenant es un servidor y una base independientes, y maneja su propia lógica y sus propios datos.** UNOCACE y sus 21 asociaciones filiales viven en el servidor de UNOCACE con la matriz de UNOCACE; Fortaleza del Valle y todas sus organizaciones viven en el servidor de FV con la matriz de FV. Ninguna regla ni configuración de un tenant aplica al otro. El esquema (DDL) es lo único común.
2. **Está prohibido el patrón `WHERE NOT (name LIKE '%<otro tenant>%')`** para delimitar el alcance de una migración. Las organizaciones socias no repiten el nombre de su matriz, así que el `LIKE` las clasifica en el tenant equivocado.
3. **Aislamiento de migraciones de datos por placeholder `${tenant}` (no usar rangos altos `V1101+`/`V1201+`):**
   - Con `spring.flyway.out-of-order = false` y `validate-on-migrate = true`, aplicar una versión alta (`V1101`/`V1201`) en `db/tenant/*` bloquearía el arranque en cualquier migración común posterior (`V19+`) porque quedaría marcada como *ignored / out-of-order*.
   - Por contrato, toda migración SQL sigue numeración lineal única en `classpath:db/migration/V<N>__*.sql` y las escrituras específicas de un tenant se acotan con el placeholder de Flyway `${tenant}` (`WHERE '${tenant}' = 'unocace'` o `'fortaleza'`, ver `V18__enable_net_quota_basis_for_unocace_tenant.sql` y `src/main/resources/db/tenant/README.md`).
   - `application.properties` define `spring.flyway.placeholders.tenant = none` por defecto; cada despliegue fija `SPRING_FLYWAY_PLACEHOLDERS_TENANT=unocace` o `fortaleza`. `FlywayMigrationParseTest` prohíbe añadir archivos `.sql` en `db/tenant/{fv,unocace}`.
4. **Requisito de despliegue:** Verificar en `docker-compose.yml` / Jenkins que `SPRING_FLYWAY_PLACEHOLDERS_TENANT` esté presente (`unocace` en `ci/unocace/*`, `fortaleza` en `ci/fortaleza/*` y `ci/Jenkinsfile`) y revisar la línea de Flyway en los logs tras cada despliegue.
5. En migraciones de datos, conservar la compatibilidad de las claves duales que lee `DeliveryReceiptTools` (`enableDeliveryReceipt` / `deliveryReceiptSequence`, `simplifySemiProductToCacao` / `genericCacaoDisplay`), sin usar `WHERE name LIKE '%...%'`.
6. Las claves con dos nombres aceptados por `DeliveryReceiptTools` deben tratarse en pareja: `enableDeliveryReceipt` / `deliveryReceiptSequence` y `simplifySemiProductToCacao` / `genericCacaoDisplay`.
7. **Base limpia:** en una instalación nueva no hay empresas cuando corren las migraciones, así que ninguna matriz de tenant se escribe sola. La configuración inicial de la organización es parte del alta, no de Flyway (ver `docs/tecnico/guia-instalacion-base-limpia.md`).

### 28.3 Matriz de Configuración por Tenant

| Clave | UNOCACE | Fortaleza del Valle |
| :--- | :--- | :--- |
| `enableDeliveryReceipt` | `true` | `true` |
| `enablePublicDeliveryReceipt` | `true` | `true` |
| `enableQuotaBalance` | `true` | `true` |
| `simplifySemiProductToCacao` | `true` (exclusivo) | **prohibido** |
| `quotaAlertThresholdPercent` | `80.0` | ausente (default del código: `80.00`) |
| `parcelLotFreeText` | `true` (texto libre) | `false` (parcela estricta) |
| `numericVarietyOptions` | `true` (`1` / `2`) | ausente (100% Nacional) |
| `onlyNacionalVariety` | ausente | `true` |

### 28.4 Corrección: `V11__align_fv_tenant_configuration.sql`
Repara la base de FV sin tocar la de UNOCACE y sin modificar `V4`-`V10` (Flyway valida sus checksums). Es idempotente y actúa en tres pasos:
1. Retira de toda la base de FV las claves exclusivas de UNOCACE (`simplifySemiProductToCacao`, `genericCacaoDisplay`, `numericVarietyOptions`, `quotaAlertThresholdPercent`).
2. Garantiza la matriz de FV en todas sus organizaciones con el operador `||`, que conserva el resto de la configuración existente (p. ej. `onlyOrganicProduction`).
3. Restituye `facility.displayquotabalance = true` en los centros de acopio de las empresas con cupo activo.

**Pendiente deliberadamente fuera de la migración:** los correlativos que `V5` escribió en `stockorder.deliveryreceipt` de las compras históricas de las asociaciones de FV. `generateNextDeliveryReceipt` asigna `MAX(deliveryreceipt) + 1` por empresa, de modo que un relleno retroactivo de las empresas que quedaron sin numerar (ids 1, 5 y 7 en la base de stage) duplicaría números si ya se emitió alguno en caliente. Requiere decisión funcional sobre si se renumera por completo o se numera a continuación del máximo actual.

---

## 29. Secuencias de Hibernate tras la migración MySQL → PostgreSQL: el caso `revinfo` (2026-10-24)

### 29.1 Síntoma

Desde el 2026-10-22, en la producción nueva de UNOCACE:

```
DataIntegrityViolationException: duplicate key value violates unique constraint "revinfo_pkey"
  Detail: Key (rev)=(1) already exists.   ... luego (2), (3), (4) ...
```

20 peticiones murieron con un 500. Los controladores afectados, por frecuencia:
`CompanyController.updateUserCustomer` (9), `CompanyController.uploadUserCustomerGeoData`
(8) y `StockOrderController.createOrUpdateStockOrder` (3). Es decir: **editar un
agricultor, subir polígonos y guardar una entrega**. El reporte de campo fue «no puedo
cargar polígonos»; el CRS del archivo no tenía nada que ver.

### 29.2 Causa

`CustomRevisionEntity` extiende `DefaultRevisionEntity`, cuyo id lo asigna el
`OrderedSequenceGenerator` de Envers con el optimizador *pooled*. Ese optimizador
interpreta el valor que devuelve `nextval` como el **techo** del bloque y reparte
`(valor - incremento, valor]`.

En producción la secuencia quedó así tras migrar los datos:

| | |
|---|---|
| `revinfo_seq` | `start=1`, `increment_by=50`, `last_value=51` |
| `revinfo` | 36 filas, `rev` de 1 a 36, la más nueva de 2026-03-13 (migrada de MySQL) |

Con `nextval = 51` el bloque repartido es `(1, 51]`, o sea 2…51. Los primeros 35 ya
existían. No es que la secuencia estuviera *atrasada* —51 > 36—: es que el **bloque**
empieza dentro del rango ocupado.

### 29.3 Arreglo

```sql
SELECT setval('revinfo_seq', (SELECT COALESCE(MAX(rev),0) FROM revinfo) + 50, true);
```

Y **reiniciar el backend**: el bloque vive en memoria del JVM y sin reinicio sigue
chocando aunque la secuencia ya esté bien.

### 29.4 Qué revisar en la próxima migración

- El barrido de secuencias desfasadas (`last_value < max(columna)`) **no detecta esto**:
  la secuencia iba por delante. Hay que comparar contra el **inicio del bloque**
  (`last_value - increment_by`), no contra `last_value`.
- `plot_aud` llegó **vacía** de la migración: no hay histórico de auditoría de parcelas
  anterior al 2026-10-19. El respaldo es la única vía de recuperación de esos datos.
- La tabla de historial de Flyway se llama **`schema_version`**
  (`spring.flyway.table`), no `flyway_schema_history`.

---

## 30. Interoperabilidad Mieru Cacao (Japón / JICA) y API REST de Integración v1 (2026-11-04)

### 30.1 Contexto del Negocio y Alcance
UNOCACE exporta lotes de cacao seco y fermentado a compradores en Japón en el marco de proyectos de cooperación con JICA y la plataforma **Mieru Cacao** (Shinmei Co., Ltd.). Para automatizar la sincronización de trazabilidad y debida diligencia de no deforestación (EUDR 2023/1115 y estándares japoneses de compra sostenible) sin ingreso manual de datos, se habilitó la API REST unidireccional y de solo lectura bajo el prefijo `/api/integration/v1/`.

### 30.2 Decisiones de Arquitectura (ADRs)
1. **`ADR-017`: Gateway Dedicado `/api/integration/v1`**
   - Paquete: `com.abelium.inatrace.components.integration.v1`.
   - Mapeo Dual: `@RequestMapping({"/api/integration/v1", "/integration/v1"})` para desacoplamiento absoluto de capas Nginx y del frontend web de INATrace.
   - Formato Contractual: Respuestas estándar `ApiResponse<T>`, nombres de atributos serializados en `snake_case` explícito mediante `@JsonProperty`, paginación estándar `ApiIntegrationPage<T>`.

2. **`ADR-018`: Seguridad M2M y Aislamiento Estricto Multi-Tenant**
   - Autenticación: Keycloak OAuth2 Client Credentials (`service-account-mieru-cacao`).
   - Base de Datos: Usuario técnico en `"User"` con rol `USER` (respetando la restricción CHECK `role = ANY (ARRAY['USER', 'SYSTEM_ADMIN', 'REGIONAL_ADMIN']))`) y registro en `companyuser` con rol `COMPANY_USER` asociado a UNOCACE (Empresa ID 12).
   - Aislamiento Multi-Tenant: El endpoint valida la lista blanca de empresas a las que el usuario técnico tiene acceso (`IntegrationV1Service.getAuthorizedCompanyIds`). Si una petición solicita `company_id=5` (Fortaleza del Valle) con credenciales de UNOCACE, o consulta registros ajenos a su organización, el backend responde de inmediato con `HTTP 403 Forbidden` (`FORBIDDEN_TENANT_ACCESS`).

3. **`ADR-019`: Trazabilidad Retrospectiva del Grafo DAG (`LotCompositionService`)**
   - Los lotes exportados provienen de procesos físicos sucesivos (fermentación, secado y mezcla).
   - El servicio `LotCompositionService` realiza una navegación recursiva en reversa a través de `ProcessingOrder.inputTransactions` ➔ `Transaction.sourceStockOrder` hasta alcanzar las órdenes de compra individuales (`OrderType.PURCHASE_ORDER`), con control de ciclos (`visited` sets) y límite de profundidad de 10 niveles.
   - Se expone la lista verídica de compras de origen (`source_deliveries`) con los pesos reales de báscula en libras (LB) y números de comprobante secuencial, eliminando balance de masas o prorrateos ficticios que falseen auditorías.

4. **`ADR-020`: Sincronización Incremental (Flyway V15) y Detección de Bajas**
   - Migración Flyway: `V15__add_usercustomer_timestamps.sql` añade `creationtimestamp` y `updatetimestamp` (`timestamp(6) with time zone NULL`) a `usercustomer` y a la tabla de Envers `usercustomer_aud` (satisfaciendo `ddl-auto=validate`).
   - Entidad: `UserCustomer` extiende `TimestampEntity`.
   - Índices B-Tree: `idx_usercustomer_update_ts`, `idx_stockorder_update_ts`, `idx_plot_lastupdated`.
   - Consulta Incremental de Productores: La condición evalúa tanto al agricultor como a sus parcelas secundarias:
     `WHERE c.updateTimestamp >= :since OR c.creationTimestamp >= :since OR EXISTS (SELECT 1 FROM Plot p2 WHERE p2.farmer.id = c.id AND p2.lastUpdated >= :sinceDate)`
   - Detección de Bajas (`/deletions`): Reporta órdenes canceladas (`status = 'CANCELED'`) como entidad `delivery` o `shipment`, y bajas físicas capturadas en Hibernate Envers (`revtype = 2` en `plot_aud` y `usercustomer_aud`).

### 30.3 Gobernanza LOPDP y Privacidad
- **Exclusión Financiera Absoluta:** En `/deliveries`, los campos `pricePerUnit`, `cost`, `paid`, `balance`, `damagedPriceDeduction` y montos liquidados están totalmente excluidos del DTO y de la serialización JSON.
- **Sanitización de Datos Personales:** En `/farmers`, se excluyen cuentas bancarias (`bank`), números de teléfono personales (`phone`) y correos electrónicos personales (`email`).
- **Geometrías WGS84:** Las coordenadas de parcelas se emiten como Polígono GeoJSON con orientación antihoraria (RFC 7946, regla de la mano derecha) y coordenadas redondeadas a 6 decimales. Si una parcela no tiene polígono completo ($\ge 3$ puntos), hace fallback seguro a `Point` o `null`.

### 30.4 Inventario de Endpoints (`/api/integration/v1`)
| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/companies` | Organizaciones autorizadas para el cliente M2M |
| `GET` | `/facilities` | Centros de acopio y bodegas con georreferenciación |
| `GET` | `/reference-data` | Catálogos dinámicos (unidades, factores, variedades, certificaciones) |
| `GET` | `/farmers` | Padrón de productores y parcelas con polígonos GeoJSON |
| `GET` | `/farmers/{id}` | Detalle individual de productor y parcelas |
| `GET` | `/deliveries` | Compras en báscula (cacao en baba) con pesos y comprobante |
| `GET` | `/deliveries/{id}` | Detalle individual de entrega |
| `GET` | `/shipments` | Lotes de exportación procesados (cacao seco) y códigos de lote |
| `GET` | `/shipments/{id}/composition` | Descomposición retrospectiva DAG a entregas de origen |
| `GET` | `/deletions` | Registro de cancelaciones lógicas y bajas físicas |

### 30.5 Harness de Protección Anti-Regresiones
- **Flyway Parser Test:** `FlywayMigrationParseTest.java` valida en cada build que `V15__add_usercustomer_timestamps.sql` parsee sin errores en el dialecto PostgreSQL.
- **Integration Test Suite:** `IntegrationV1ControllerTest.java` (21 pruebas unitarias e integración) verifica permanentemente:
  1. Aislamiento multi-tenant (rechazo 403 `FORBIDDEN_TENANT_ACCESS` ante tenants no autorizados).
  2. Sync incremental con `updated_since` y detección de cambios en parcelas secundarias.
  3. Omisión estricta de precios y cuentas bancarias bajo LOPDP.
  4. Fallback y validación de geometrías GeoJSON Point y Polygon.
  5. Descomposición DAG multidimensional hasta órdenes `PURCHASE_ORDER`.
  6. Identificación de bajas físicas y lógicas en `/deletions`.


---

## 31. Gateway BI Embedded SDK (`/api/bi/*`), Auditoría, Métricas y Despliegue Jenkins Staging (2026-11-19)

> **Fuente canónica de reglas BI de cacao:** [`inatrace-bi/AGENTS.md`](../inatrace-bi/AGENTS.md) y `inatrace-bi/docs/adr/ADR-BI-005-superset-embedded-sdk-y-estudio.md` (`ADR-BI-004`). Este documento describe únicamente el contrato del código en `backend/`.

### 31.1 Principio Cero Público y Arquitectura de Gateway
El consumo y administración de tableros de Apache Superset 6.0.0 en Fortaleza del Valle opera bajo acceso **100% autenticado** (cero endpoints públicos, jamás incluir `/api/bi/**` en `SpringSecurityConfig.permitAll()`).
- **Paquete:** `com.abelium.inatrace.components.bi` (`BiReportsController`, `BiReportsService`, `BiOfficialCatalog`, `SupersetClient`, `BiSupersetProperties`, `BiReportException` y DTOs en `.api`).
- **Controlador (`BiReportsController.java`):**
  - `GET /api/bi/dashboards?companyId={id}` (`@PreAuthorize("hasAnyAuthority('USER', 'SYSTEM_ADMIN', 'REGIONAL_ADMIN')")`, `@RequireCompanyAccess`): lista tableros autorizados (7 oficiales de `BiOfficialCatalog` + personalizados de `company.configuration.customBiDashboards` filtrados por rol efectivo y empresa) con `Cache-Control: no-store, must-revalidate` y `Pragma: no-cache`.
  - `POST /api/bi/guest-token` (`USER`, `REGIONAL_ADMIN`, `SYSTEM_ADMIN` + `@RequireCompanyAccess`): emite token temporal `X-GuestToken` (rol `EmbeddedGuest` en Superset) con cabeceras `no-store`. Valida antes que el tablero exista, pertenezca a la empresa/rol, no sea `compras-certificadas` en Fortaleza y autorice `allowedPortalOrigin` en `/embedded`.
  - `POST /api/bi/custom-dashboards` (`SYSTEM_ADMIN`, `REGIONAL_ADMIN` + `@RequireCompanyAccess`): rechaza prefijo reservado `<org>-cacao-` (`422`), exige gráficos guardados con `query_context` (`422`), exige que todos los datasets pertenezcan a la lista blanca `bi.*` autorizada (`5` vistas en Fortaleza), valida `allowed_domains` y persiste en `company.configuration.customBiDashboards`.
  - `DELETE /api/bi/custom-dashboards/{slug}?companyId={id}` (`SYSTEM_ADMIN`, `REGIONAL_ADMIN` + `@RequireCompanyAccess`): elimina únicamente tableros personalizados (bloquea oficiales con `403`).

### 31.2 Endurecimiento, Auditoría y Resiliencia (`SupersetClient` y `BiReportsService`)
- **Anti-SSRF y path-traversal:** `SupersetClient.validateSlugSegment()` exige `^[a-z0-9][a-z0-9-]{1,120}$` (HTTP `400 VALIDATION_ERROR` si falla) y construye las URIs con `UriBuilder` parametrizado.
- **Mapeo de timeouts e indisponibilidad:** `SupersetClient` captura `WebClientResponseException`, `WebClientRequestException` y `RuntimeException` (timeouts de `.block()`) devolviendo `BiReportException(HttpStatus.SERVICE_UNAVAILABLE, ApiStatus.UPSTREAM_HTTP_ERROR)` en lugar de HTTP 500; renueva automáticamente el JWT técnico de `bi_embed_service` ante `401` enviando CSRF + cookie de sesión para `guest_token`.
- **Observabilidad sin fugas:** `BiReportsService` registra logs estructurados sanitizados `BI_AUDIT action=... user=... role=... companyId=... slug=... outcome=... durationMs=...` (prohibido loguear tokens o contraseñas) e incrementa contadores Micrometer (`inatrace.bi.guest_token.requests`, `inatrace.bi.custom_dashboard.mutations`). Injecta `ObjectProvider<MeterRegistry>` conservando el constructor de 4 argumentos para compatibilidad de pruebas.
- **Preservación en actualizaciones de empresa:** `CompanyApiTools.mergePreservedBiConfiguration()` conserva `company.configuration.customBiDashboards` cuando el formulario de detalle de empresa omite esa clave.

### 31.3 Cableado Crítico de Staging con Jenkins (`ci/Jenkinsfile` y `ci/fortaleza/docker-compose.yml`)
- **Trampa resuelta:** `ci/Jenkinsfile` despliega staging con `SPRING_PROFILES_ACTIVE=staging` (no `fortaleza`) y levanta el contenedor desde `ci/fortaleza/docker-compose.yml`. Sin passthrough en el compose, `application-fortaleza.properties` nunca entraba en vigor y `/api/bi/guest-token` respondía `503`.
- **Regla vigente:** `ci/fortaleza/docker-compose.yml` reenvía todas las variables `INATRACE_BI_SUPERSET_*` a `inatrace-backend`. En staging (`FORTALEZA_ENV == 'test'`), `ci/Jenkinsfile` inyecta los defaults no secretos (incluido `INATRACE_BI_SUPERSET_INTERNAL_URL=http://inatrace-bi-superset-fortaleza:8088/bi` con el sufijo `/bi`); solo `INATRACE_BI_SUPERSET_SERVICE_PASSWORD` debe residir en el secreto `fortaleza-env-staging` de Jenkins. En producción queda fail-closed si no se configuran URL interna y contraseña.
- **Pruebas:** `BiReportsServiceTest`, `BiReportsControllerSecurityTest`, `SupersetClientResilienceTest`, `CompanyApiToolsConfigurationMergeTest` (incluidas en `mvn -B clean verify -Dspring.profiles.active=test -Djacoco.skip=false`).
- **Archivo secreto `fortaleza-env-staging` (Secret file en Jenkins):** No se versiona en Git; una copia local sincronizada con `INATRACE_BI_SUPERSET_SERVICE_PASSWORD` se mantiene en `ci/fortaleza/fortaleza-env-staging.env` (`0600`), bloqueada en `.gitignore` mediante `**/*.env` y `ci/fortaleza/fortaleza-env-staging.env` para cargarse en *Jenkins → Credentials → `fortaleza-env-staging` → Update → Change File*.
- **Copia runtime en servidor staging (`190.15.143.254`):** Reside en `/home/giz/inatrace-bi/fortaleza/superset/.be-staging-runtime.env` (`0600`). En refrescos de BD debe preservarse deteniendo e iniciando `inatrace-be` (`docker stop`/`start` sin recrear), o usarse con `--env-file ... up -d --no-deps --force-recreate inatrace-backend` si un `Deploy-Backend` previo sobrescribió el contenedor antes de actualizar la credencial en Jenkins.

## 32. Flujo de Ventas / Despachos Comerciales (`ProductOrder`, `SHIPMENT`, `FINAL_PROCESSING` y Regla Multi-Empresa) (2026-12)

- **Resolución Multi-Empresa de Bodegas Vendibles (`FacilityService` + `ProductCompany`):**
  - `FacilityService.listAvailableSellingFacilitiesForCompany()` (`GET /api/facility/list/company/{id}/available-selling`, usado por el selector **`Pedido de`** en `+ Pedir producto final`) invoca `ProductCompany.getProductCompaniesByAssociationType`, el cual exige **`pc.company.id <> :companyId`** y recorre la cadena `BUYER -> EXPORTER -> PRODUCER` filtrando por `facility.isPublic = true` (`isDeactivated <> TRUE`) y match de `semiProductId` o `finalProductId`.
  - Consecuencia operativa: una empresa con rol `BUYER` **nunca** ve sus propias bodegas en **`Pedido de`**. En el modelo nativo de INATrace (validado en Fortaleza staging), una empresa planta/exportadora (`Corporación Fortaleza del Valle`, `company_id = 5`, roles `OWNER`, `PRODUCER`, `EXPORTER` en `Cacao Ecuador` y bodegas públicas `47`/`51` con `isPublic = true`) recibe pedidos desde una empresa compradora/comercializadora (`EmpresaCacao`, `company_id = 2`, rol `BUYER`, catálogo `CompanyCustomer`, área `13` con `facilityfinalproduct` y acciones `SHIPMENT` con `finalProductAction = true`).
- **Creación de Órdenes (`ProductOrderService` + `ProcessingOrderService.createOrUpdateQuoteOrder`):**
  - `POST /api/chain/product-order` crea `ProductOrder` y por cada línea invoca `ProcessingOrderService` generando un `StockOrder` con `OrderType.GENERAL_ORDER`.
  - Si `apiStockOrder.getQuoteFacility()` llega `null` (por estar vacío **`Pedido de`** en un intento desde la misma empresa sin `EXPORTER` externo), `ProductOrderService` / `StockOrderService` lanza `NullPointerException` (`HTTP 500`).
  - `ProcessingOrderService` autogenera `qrCodeTag` (UUID v4) en lotes de salida `FINAL_PROCESSING` y en consolidaciones/despachos `SHIPMENT` con `finalProduct != null`.
- **Dependencia Crítica de `Flyway V17` en `fortaleza-staging`:**
  - Mientras `inatrace-be` en staging corra una imagen anterior a `origin/staging` (`test-8faec659`), persiste en PostgreSQL el constraint heredado `uklae52wbqdt21qdpy0h3igwi4g` (`UNIQUE (consumercompanycustomer_id)` en `stockorder`), lo que bloquea crear múltiples ítems de venta o múltiples órdenes para el mismo `CompanyCustomer`.
  - El despliegue de `backend` rama `staging` aplica **Flyway `V16`** (sincronización de secuencias `IDENTITY`/`revinfo_seq`) y **Flyway `V17`** (`V17__drop_accidental_hibernate6_unique_constraints.sql` junto con `@ManyToOne` en `StockOrder.consumerCompanyCustomer`), habilitando múltiples líneas/ventas por cliente.

## 33. Workflows de Producción UNOCACE y Catálogo BI Cupos Orgánicos (2026-12-15 / 2026-12-28)

- **CI/CD automático a producción en `main` (`2026-12-15`):** `.github/workflows/deploy-backend-unocace-prod.yml` automatiza el despliegue de UNOCACE producción (`PROD_UNOCACE_HOST`, `/opt/inatrace/prod`) al hacer push a `main` (o `workflow_dispatch`). Incluye gate obligatorio `mvn clean test -B` contra PostgreSQL 16, respaldo previo automático (`pg_dump -Fc` + `app.jar` en `/opt/inatrace/backups/backend-ci/`), preservación de `docker-compose.prod.yml` y `.env`, construcción local y recreación con Compose. Todo cambio debe validarse previamente en `staging`.
- **Aislamiento cross-tenant en `BiOfficialCatalog.java` (`ec865505`, `2026-12-28`):** el catálogo exclusivo de UNOCACE quedó realineado a **`7` tableros y `13` datasets**, incorporando **Control de Cupos Orgánicos UE 2018/848** (token `"cupos-organicos"` junto a `"compras-certificadas"`) en el fallback y guardas cross-tenant (`BiOfficialCatalogTest`, `BiReportsServiceTest`), manteniendo ambos estrictamente ocultos/prohibidos para Fortaleza del Valle. El tablero separado EUDR fue retirado por no ser solicitado en los Excel (el funcional denomina **"el que envía para EUDR"** a **Compras Certificadas**, 20 cols en libras). **UAT aprobado por el funcional en `unocace-staging` el `2026-12-28`.**

