# PerMonik - nástroj pro porovnávání exemplářů regionálních mutací periodik

Realizováno za podpory projektu IN-PROVE: budování INtegrovaného prostředí pro PRůzkum, Ochranu, Výzkum a Evidenci novodobých knihovních fondů (DG16P02H020), který je financován z dotačního mechanismu Ministerstva kultury ČR NAKI.

## Lokální vývoj

Místní vývojové prostředí vyžaduje Docker Desktop s Docker Compose 2.32 nebo novějším. Verzi lze ověřit příkazem:

```bash
docker compose version
```

Vytvořte místní soubor `.env.local` podle `.env.example` a vyplňte všechny hodnoty. Náhodné tajné hodnoty lze vygenerovat například pomocí:

```bash
openssl rand -base64 48
```

Pro `CORE_EXPORT_GRPC_TOKEN` místo toho použijte `openssl rand -hex 32`. Tento samostatný
povinný token dostávají pouze jádro a exportní služba. Vyplněný `.env.local` nikdy
neukládejte do repozitáře a jako token nepoužívejte klíč k podepisování JWT.

Celé místní prostředí spustíte příkazem:

```bash
docker compose --env-file .env.local up --build --watch
```

Stejný příkaz včetně kontroly dostupnosti Dockeru poskytuje skript:

```bash
./start-local.sh
```

První sestavení vytvoří společný vývojový obraz s Javou 25 a naplní oddělené mezipaměti Gradlu. Další spuštění a průběžná kompilace jsou rychlejší.

| Služba | Lokální adresa |
| --- | --- |
| Administrátorské rozhraní | `http://localhost:3000` |
| API jádra | `http://localhost:8080` |
| Brána identity | `http://localhost:8081` |
| Exportní API | `http://localhost:8082` |
| PostgreSQL pro správu identit | `localhost:5433` |
| PostgreSQL pro export | `localhost:5434` |
| Redis | `localhost:6379` |
| Solr | `http://localhost:8983` |

### Limity paměti místního prostředí

Každý vývojový kontejner backendu má limit 2 GiB. Započítává se do něj aplikace,
Gradle i kompilace při načítání změn. `JAVA_TOOL_OPTIONS` omezuje haldu každé JVM
na 512 MiB, a to i u procesů spuštěných přes Compose Watch.

Kontejner frontendu má limit 2 GiB a každý proces Node.js má pro starší generaci
haldy nejvýše 1 GiB. Solr má limit 2 GiB s haldou 1 GiB, PostgreSQL 512 MiB na
databázi a Redis 100 MiB. Limity kontejnerů jsou horní hranice, nikoli rezervace
paměti. Celé prostředí je navíc omezené pamětí virtuálního stroje Docker Desktopu.
Změny limitů a proměnných prostředí se projeví po restartu přes `./start-local.sh`.

Při sestavení obrazů pro nasazení používá Jib v nastavení `configurationName`
standardní konfiguraci Spring Bootu `productionRuntimeClasspath`. Vývojové závislosti
jako DevTools se tak do obrazů nedostanou ani bez doplňkového rozšíření Jibu.
Místní `bootRun` a Compose Watch DevTools dál používají k načítání změn za běhu.

Administrátorská varianta frontendu běží v místním prostředí přes Vite. Brána ji načítá přímo z kontejneru `permonik-web`. Veřejná varianta se v místním Compose nespouští.

### Přihlašování k Solru

Nastavte `SOLR_USERNAME` a `SOLR_PASSWORD` v souboru `.env.local`, který Git ignoruje.
Uživatelské jméno může obsahovat písmena, číslice a znaky `_`, `.`, `@` a `-`.
Heslo vygenerujte pomocí `openssl rand -hex 32`. Compose předává stejné přihlašovací
údaje Solru i API jádra. Vyžaduje je také administrační rozhraní Solru na `http://localhost:8983`.

Solr zůstává v režimu `user-managed` a zachovává stávající indexy v `solr-data/`.
Sdílený skript `scripts/start-solr.sh` vytvoří z proměnných prostředí soubor
`solr-data/data/security.json`. Do něj ukládá jen otisk hesla se solí. Při restartu
se soubor přepíše, proto měňte přihlašovací údaje v `.env.local`, nikoli přes API Solru pro správu uživatelů.

Místní i testovací Compose připojují stejný skript pouze pro čtení. Při kopírování
testovacího souboru Compose na server zkopírujte také `scripts/start-solr.sh` do
adresáře `scripts/` vedle něj. Přihlašovací údaje zůstávají v nastavení prostředí na serveru.

Po přidání nebo změně přihlašovacích údajů restartujte prostředí přes `./start-local.sh`,
aby oba kontejnery dostaly nové hodnoty. Změny zdrojového kódu backendu se dál přenášejí
přes Compose Watch a načítají přes DevTools; ruční sestavení obrazu není nutné.
Při spuštění API jádra přímo z vývojového prostředí nastavte stejné přihlašovací údaje v proměnných prostředí.

Frontend lze v případě potřeby spustit také samostatně mimo Compose:

```bash
cd permonik-web
yarn install
yarn dev
```

### Automatické načítání změn backendu

Backendové služby běží ve vývojovém kontejneru přes Gradle `bootRun`. Compose Watch při změně pod `src`:

1. synchronizuje změněné soubory do kontejneru,
2. spustí `classes` pouze pro změněný Gradle modul,
3. aktualizuje `.reloadtrigger`,
4. nechá Spring DevTools restartovat kontext aplikace bez restartu kontejneru.

`initial_sync` před zahájením sledování srovná zdroje na hostu s již existujícím kontejnerem. Chrání hlavně spuštění přes samostatné `docker compose watch --no-up`; při čerstvém `up --build --watch` jde o bezpečnostní pojistku.

Změna konfigurace Gradlu restartuje příslušný vývojový kontejner. Po změně vývojového souboru Dockerfile spusťte znovu `docker compose up --build --watch`.

### Automatické načítání změn frontendu

Compose Watch synchronizuje změny z `permonik-web` do vývojového kontejneru Node.js 24 na Alpine Linuxu. Vite je načítá za běhu pomocí HMR. Adresář `node_modules`, místní mezipaměť Yarnu ani výsledky sestavení se nesynchronizují. Při změně `package.json`, `yarn.lock` nebo `.yarnrc.yml` se znovu sestaví obraz frontendu a závislosti se nainstalují příkazem `yarn install --immutable`.

Prostředí ukončíte příkazem:

```bash
docker compose down
```

## Živé aktualizace

Detail svazku ukazuje jména editujících a počet dalších uživatelů, kteří ho prohlížejí. Jde o upozornění, které neblokuje uložení. Prohlížeč se pomocí přihlášené relace připojuje k `/api/ws` (STOMP nad WebSocketem). Pokud před bránou stojí reverzní proxy, musí na této cestě umožnit přechod na protokol WebSocket a zachovat původ požadavku z prohlížeče. Vestavěný zprostředkovatel zpráv předpokládá jednu instanci brány; dočasné záznamy přítomnosti uchovává Redis 8.0 nebo novější.

## Backendové závislosti

Po změně verzí backendových závislostí znovu vygenerujte soubory se zamčenými verzemi pro všechny moduly najednou:

```bash
./gradlew --no-configuration-cache resolveAndLockAll --write-locks
```

Změněné soubory `gradle.lockfile` uložte do repozitáře společně se změnami verzí. Nepřepisujte je ručně ani dílčím příkazem typu `test --write-locks`: ten nepokryje všechny konfigurace, například produkční závislosti pro Jib.

## Kontejnerové obrazy pro nasazení

Lokální vývojový obraz není určený k nasazení. Obrazy pro nasazení používají prostředí Distroless s Javou 25 a sestavují se pomocí Jibu:

```bash
./gradlew --no-configuration-cache :permonik-api:jibDockerBuild
./gradlew --no-configuration-cache :permonik-export-api:jibDockerBuild
./gradlew --no-configuration-cache :permonik-identity-gateway:jibDockerBuild
```

## Exportní API

Při exportu klient načítá uložený obsah svazků z jádra přes interní gRPC operaci
`BatchGetVolumeContents`. Compose nastavuje cílovou adresu `static://permonik-api:9090`;
gRPC port není vystaven na hostitelském počítači. K ověření se používá sdílený token
služby, nikoli JWT uživatele z prohlížeče. Komunikace není šifrovaná a musí zůstat
v důvěryhodné vnitřní síti. Konfiguraci, oprávnění služby ke čtení napříč vlastníky,
limity a testy bez Dockeru popisuje [dokumentace gRPC rozhraní](permonik-core-contract/README.md).

Exportní API pracuje s předlohami uloženými v PostgreSQL a výpočty provádí nad skutečnými
daty z jádra. Chráněné operace jsou pod `/api/export/**`; veřejné rozhraní pro dokončené
předlohy je pod `/api/integration/**`. PostgreSQL ukládá verzované snímky předloh ve
formátu JSONB a auditní údaje a hlídá, aby měl každý svazek nejvýše jednu aktivní předlohu.
`TemplateWorkflowService` zajišťuje transakční úpravy a změny stavu včetně zamykání při
finalizaci. Veřejná integrace vyhledává čárové kódy přímo v uložených snímcích dokončených
předloh, takže nepotřebuje samostatnou vyhledávací operaci v jádře.

Všechny operace pod `/api/export/**` vyžadují oprávnění `TEMPLATE_MANAGE`, které mají
role `admin`, `user` a `digitalization`. Předlohy lze spravovat napříč knihovnami bez kontroly
přiřazeného vlastníka. Veřejná integrace nevyžaduje přihlášení.

Role `user` má navíc oprávnění `VOLUME_WRITE`, `VOLUME_DELETE` a `SPECIMEN_DELETE` pro
evidenci svazků a exemplářů, nikoli však pro správu uživatelů a číselníků. Role
`digitalization` nemůže měnit zdrojová data. Zápisy svazků a exemplářů v jádře nadále
vyžadují přiřazeného vlastníka, a to i u administrátora. Po změně přiřazení oprávnění
k rolím je potřeba se znovu přihlásit: relace uchovává oprávnění platná v okamžiku přihlášení.
