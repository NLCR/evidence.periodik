# PerMonik - nástroj pro porovnávání exemplářů regionálních mutací periodik

Realizováno za podpory projektu IN-PROVE : budování INtegrovaného prostředí pro PRůzkum, Ochranu, Výzkum a Evidenci novodobých knihovních fondů (DG16P02H020), který je financován z dotačního mechanismu Ministerstva kultury ČR NAKI.

## Lokální vývoj

Lokální stack vyžaduje Docker Desktop s Docker Compose 2.32 nebo novějším. Verzi lze ověřit příkazem:

```bash
docker compose version
```

Vytvořte lokální `.env.local` podle `.env.example` a vyplňte všechny hodnoty. Náhodné secrets lze vygenerovat například pomocí:

```bash
openssl rand -base64 48
```

For `CORE_EXPORT_GRPC_TOKEN`, use `openssl rand -hex 32` instead. This separate,
mandatory credential is supplied only to core and export. Never commit the populated
`.env.local` or reuse the identity JWT secret.

Celý backendový stack se spustí příkazem:

```bash
docker compose --env-file .env.local up --build --watch
```

Stejný příkaz včetně kontroly dostupnosti Dockeru poskytuje skript:

```bash
./start-local.sh
```

První build vytvoří společný Java 25 development image a naplní oddělené Gradle cache. Další spuštění a inkrementální kompilace jsou rychlejší.

| Služba | Lokální adresa |
| --- | --- |
| Admin frontend | `http://localhost:3000` |
| Core API | `http://localhost:8080` |
| Identity gateway | `http://localhost:8081` |
| Export API | `http://localhost:8082` |
| Identity PostgreSQL | `localhost:5433` |
| Export PostgreSQL | `localhost:5434` |
| Redis | `localhost:6379` |
| Solr | `http://localhost:8983` |

### Local memory limits

Each backend development container is limited to 2 GiB, including the application,
Gradle and hot-reload compilation. `JAVA_TOOL_OPTIONS` caps each JVM heap at
512 MiB; this also applies to processes started by Compose Watch.

The frontend container is limited to 2 GiB, with Node old-space capped at 1 GiB
per process. Solr remains limited to 2 GiB with a 1 GiB heap, PostgreSQL to
512 MiB per database and Redis to 100 MiB. Container limits are ceilings, not
reserved memory; the Docker Desktop VM memory limit still bounds the whole stack.
Restart Compose Watch through `./start-local.sh` to apply changed limits and env.

Deployment images use Jib's `configurationName` set to Spring Boot's standard
`productionRuntimeClasspath`, excluding development-only dependencies such as
DevTools without an extra extension. Local `bootRun` and Compose Watch retain
DevTools for hot reload.

Admin varianta frontendu je součástí lokálního Compose stacku a běží přes Vite. Gateway ji načítá přímo z kontejneru `permonik-web`. Public varianta se v lokálním Compose nespouští.

### Solr authentication

Set `SOLR_USERNAME` and `SOLR_PASSWORD` in the ignored `.env.local` file. The username
accepts letters, digits, `_`, `.`, `@` and `-`; generate a password with
`openssl rand -hex 32`. Compose supplies the same account to Solr and core API.
The Solr Admin UI at `http://localhost:8983` requires these credentials too.

Solr stays in user-managed mode and keeps its existing indexes in `solr-data/`.
The shared `scripts/start-solr.sh` generates `solr-data/data/security.json` from
the env values, storing only a salted password hash. Restarting replaces that authentication file;
rotate the account in `.env.local`, not through the Solr user-management API.

Both local and test Compose mount this same script read-only. When copying the
test Compose file to a server, also copy `scripts/start-solr.sh` into a `scripts/`
directory next to it. Credentials remain in the server-local environment settings.

After adding or changing credentials, restart Compose Watch through
`./start-local.sh` so both containers receive the updated environment. Backend
source changes continue to use Watch sync and DevTools; no manual image rebuild
is needed. If running core API directly from an IDE, supply the same credentials
in its run environment.

Frontend lze v případě potřeby spustit také samostatně mimo Compose:

```bash
cd permonik-web
yarn install
yarn dev
```

### Hot reload backendu

Backendové služby běží ve vývojovém kontejneru přes Gradle `bootRun`. Compose Watch při změně pod `src`:

1. synchronizuje změněné soubory do kontejneru,
2. spustí `classes` pouze pro změněný Gradle modul,
3. aktualizuje `.reloadtrigger`,
4. nechá Spring DevTools restartovat aplikační context bez restartu kontejneru.

`initial_sync` před zahájením sledování srovná zdroje na hostu s již existujícím kontejnerem. Chrání hlavně spuštění přes samostatné `docker compose watch --no-up`; při čerstvém `up --build --watch` jde o bezpečnostní pojistku.

Změna Gradle konfigurace restartuje příslušný vývojový kontejner. Změna development Dockerfile vyžaduje nový `docker compose up --build --watch`.

### Hot reload frontendu

Compose Watch synchronizuje změny z `permonik-web` do Node 24 Alpine development kontejneru a Vite je aplikuje přes HMR. `node_modules`, lokální Yarn cache a build outputs se nesynchronizují. Změna `package.json`, `yarn.lock` nebo `.yarnrc.yml` znovu sestaví frontend image a nainstaluje závislosti přes `yarn install --immutable`.

Stack se ukončí příkazem:

```bash
docker compose down
```

## Živé aktualizace

Detail svazku ukazuje jména editujících a počet dalších uživatelů, kteří ho prohlížejí. Jde o upozornění, které neblokuje uložení. Prohlížeč se připojuje přes přihlášenou session na `/api/ws` (STOMP nad WebSocketem). Pokud před Gateway stojí reverzní proxy, musí na této cestě předat WebSocket upgrade a zachovat veřejný původ požadavku. Vestavěný broker předpokládá jednu instanci Gateway; dočasné záznamy přítomnosti drží Redis 8.0+.

## Backendové závislosti

Po změně verzí backendových závislostí přegenerujte lockfily všech modulů najednou:

```bash
./gradlew --no-configuration-cache resolveAndLockAll --write-locks
```

Změněné soubory `gradle.lockfile` patří do stejného commitu jako změny verzí. Nepřepisujte je ručně ani dílčím příkazem typu `test --write-locks`: ten nepokryje všechny konfigurace včetně produkčního classpath pro Jib.

## Kontejnerové obrazy pro nasazení

Lokální vývojový obraz není určený k nasazení. Obrazy pro nasazení používají prostředí Distroless s Javou 25 a sestavují se pomocí Jibu:

```bash
./gradlew --no-configuration-cache :permonik-api:jibDockerBuild
./gradlew --no-configuration-cache :permonik-export-api:jibDockerBuild
./gradlew --no-configuration-cache :permonik-identity-gateway:jibDockerBuild
```

## Exportní API

Při exportu klient načítá uložený obsah svazků z Core přes interní gRPC operaci
`BatchGetVolumeContents`. Compose nastavuje cílovou adresu `static://permonik-api:9090`;
gRPC port není vystaven na hostitelském počítači. K ověření se používá sdílený token
služby, nikoli JWT uživatele z prohlížeče. Komunikace není šifrovaná a musí zůstat
v důvěryhodné vnitřní síti. Konfiguraci, oprávnění služby ke čtení napříč vlastníky,
limity a testy bez Dockeru popisuje [dokumentace gRPC rozhraní](permonik-core-contract/README.md).

Exportní API pracuje s předlohami uloženými v PostgreSQL a výpočty provádí nad skutečnými
daty z Core. Chráněné operace jsou pod `/api/export/**`; veřejné rozhraní pro dokončené
předlohy je pod `/api/integration/**`. PostgreSQL ukládá verzované snímky předloh ve
formátu JSONB a auditní údaje a hlídá, aby měl každý svazek nejvýše jednu aktivní předlohu.
`TemplateWorkflowService` zajišťuje transakční úpravy a změny stavu včetně zamykání při
finalizaci. Veřejná integrace vyhledává čárové kódy přímo v uložených snímcích dokončených
předloh, takže nepotřebuje samostatnou vyhledávací operaci v Core.

Všechny operace pod `/api/export/**` vyžadují oprávnění `TEMPLATE_MANAGE`, které mají
role `admin`, `user` a `digitalization`. Předlohy lze spravovat napříč knihovnami bez kontroly
přiřazeného vlastníka. Veřejná integrace nevyžaduje přihlášení.

Role `user` má navíc oprávnění `VOLUME_WRITE`, `VOLUME_DELETE` a `SPECIMEN_DELETE` pro
evidenci svazků a exemplářů, nikoli však pro správu uživatelů a číselníků. Role
`digitalization` nemůže měnit zdrojová data. Zápisy svazků a exemplářů v Core nadále
vyžadují přiřazeného vlastníka, a to i u administrátora. Po změně přiřazení oprávnění
k rolím je potřeba se znovu přihlásit: relace uchovává oprávnění platná v okamžiku přihlášení.
