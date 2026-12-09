# Solr reindex on standalone helpers

Use this procedure to rebuild production indexes for a Solr upgrade or an index layout
change. It uses two local helper Solr instances:

1. an old-version instance containing a copy of the production data;
2. a new-version instance built from the current `permonik-database/cores/` configsets.

Run the script only against isolated local helpers. They are unauthenticated: leave
production `security.json` out of the local copy, not out of the production backup.
The operator manually downloads the source data and uploads the verified new index.

## Important data semantics

The source must already use the current PerMonik data model, with the original field
values retrievable by a Solr query. `reindex.py` copies every document, including
soft-deleted and orphaned records, without changing application fields. It preserves
stored values and readable DocValues such as `number_sort_key`. Solr regenerates
internal fields such as `_version_` and derived `copyField` values on the target.

This is not a data-model migration or a byte-for-byte backup. The script stops on
unexpected returned fields, missing required fields, or mismatched document counts.

## 1. Freeze and back up production

Before downloading anything:

1. announce a maintenance window and stop all writes to PerMonik;
2. keep the old production Solr data and the old production Compose/image version
   untouched until the new deployment has passed smoke checks;
3. take and verify a backup/snapshot of production `/data/solr`;
4. record document counts for every core and preserve the old production
   `docker-compose` file and Solr image tag for rollback.

The source must not change while the migration is reading it. Otherwise the cores can
represent different points in time.

## 2. Prepare local helper instances

Use the original Solr image/version for the downloaded production data. Do not open
the source with a different version. The source helper is normally exposed on `8983`.

The new helper is defined in `docker-compose.yml` and is exposed on `8990`:

```bash
cd permonik-database/reindex
python3 -m venv .venv
./.venv/bin/pip install -r requirements.txt
```

For inspecting upstream Solr changes before updating the project configsets, start the
disposable `permonik-database-precreate` service on port `8991`. It contains the
upstream `gettingstarted` config for Solr 10.1.0 and is only a comparison/reference
instance; it is not used by the migration wrapper and must not receive production data.

The whole local preparation and migration can be run with `migrate-local.sh`. The only
manual data step is copying the production `/var/solr` contents into
`reindex/old-solr-data/`. The script starts the source helper with `OLD_SOLR_IMAGE`
(default `solr:10.1.0`). The target is only prepared and started for `--apply`.

Prepare the new helper data directory with the current configsets before starting it.
The target must be empty or a disposable previous migration target:

```bash
mkdir -p new-solr-data/data

for core in metatitle edition mutation owner volume specimen user; do
  mkdir -p "new-solr-data/data/$core"
  cp -a "../cores/$core/conf" "new-solr-data/data/$core/"
  touch "new-solr-data/data/$core/core.properties"
done
```

Then start the new helper:

```bash
docker compose up -d permonik-database-new
```

Wait until the actual core endpoints respond; a running container alone is not enough:

```bash
for core in metatitle edition mutation owner volume specimen user; do
  until curl --fail --silent "http://localhost:8990/solr/$core/admin/ping?wt=json" >/dev/null; do
    sleep 2
  done
done
```

The helper Compose file uses Solr 10.1.0 and user-managed standalone mode. The old
helper must likewise run in user-managed mode with the old Solr version.

After copying the old production data into `old-solr-data/`, use the wrapper:

```bash
# Safe first pass: reads only the source helper.
./migrate-local.sh --dry-run

# Actual rebuild after reviewing the dry-run output.
./migrate-local.sh --apply
```

Use `OLD_SOLR_IMAGE=solr:<actual-old-version>` when production used a different Solr
version. The wrapper leaves the helper instances it starts running so their data can
be checked; stop them manually after verification.

## 3. Validate the migration without writing

Run this first. It reads every selected source document and checks its fields against
the current configsets without connecting to the target:

```bash
./.venv/bin/python reindex.py \
  --old-url http://localhost:8983/solr \
  --new-url http://localhost:8990/solr \
  --dry-run
```

Save the output and resolve any validation failures before continuing.

## 4. Reindex into the new helper

Only run `--apply` against the disposable new helper. The wrapper removes and recreates
the complete `new-solr-data/` directory first. This is required when field index options
changed: deleting documents alone leaves old Lucene segments with the previous schema.

```bash
./migrate-local.sh --apply \
  2>&1 | tee migration-$(date +%Y%m%d-%H%M%S).log
```

The script commits each selected core and checks that its target document count matches
the source. If a copy fails, discard the partial disposable target and rebuild it; the
source is not modified. Keep the source helper data for verification.

## 5. Verify the new index

At minimum:

1. compare source and target counts for every core; there should be no difference;
2. verify representative volume/specimen records and denormalized owner/metatitle,
   edition and mutation fields;
3. verify search, locale sorting, facets, number sorting and atomic updates;
4. run the backend regression check:

```bash
cd ../..
./gradlew :permonik-api:test --tests '*SolrIndexLayoutTest'
```

Keep the old and new count reports with the migration log as the rollout record.

## 6. Transfer and activate production

The operator performs the transfer. Copy the completed **new Solr 10.1 data** from
`new-solr-data/` to the production Solr data location only after the verification in
the previous step. Do not copy the old Lucene index files.

On production:

1. stop the application and Solr during the maintenance window;
2. preserve the old `/data/solr` as the rollback copy;
3. replace it with the verified Solr 10.1 helper data;
4. fix ownership for the Solr container user:

   ```bash
   chown -R 8983:8983 /data/solr
   ```

5. ensure the server-local Compose directory contains the matching read-only
   `scripts/start-solr.sh`;
6. start the Solr 10.1 service with the production Solr credentials;
7. wait for real core queries to stop returning `503`;
8. start the backend services and run application smoke checks.

The production Compose file recreates `security.json` on startup from
`SOLR_USERNAME` and `SOLR_PASSWORD`. The credentials must remain identical to those
used by the core API.

## 7. Rollback

If verification fails, stop the new stack and restore the saved old `/data/solr`.
Start it with the saved old production Compose file and old Solr image, not with Solr
10.1. Keep the old backup until the new application and all important user flows have
been verified in production.

## Local helper defaults

- old Solr: `http://localhost:8983/solr`;
- new Solr: `http://localhost:8990/solr`;
- batch size: `2000` documents;
- target configsets: `../cores/<core>/conf`.

Useful options:

```bash
# Copy only the selected cores into a fresh target.
./.venv/bin/python reindex.py --cores volume,specimen

# Use a larger or smaller cursor page.
./.venv/bin/python reindex.py --batch-size 1000 --dry-run
```
