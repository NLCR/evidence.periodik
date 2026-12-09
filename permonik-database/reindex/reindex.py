import argparse
from pathlib import Path
from xml.etree import ElementTree as ET

import pysolr


CORES = ("metatitle", "edition", "mutation", "owner", "volume", "specimen", "user")
CORES_DIR = Path(__file__).resolve().parent.parent / "cores"


def load_schema(core):
    schema = ET.parse(CORES_DIR / core / "conf" / "managed-schema.xml").getroot()
    # Solr regenerates copy destinations and internal fields on the target.
    generated = {"_version_", "_text_"} | {field.attrib["dest"] for field in schema.findall("copyField")}
    fields = {field.attrib["name"] for field in schema.findall("field")} - generated
    required = {
        field.attrib["name"] for field in schema.findall("field")
        if field.get("required") == "true"
    } - generated
    return fields, required, generated


def checked_search(solr, **params):
    result = solr.search("*:*", **params)
    if (result.raw_response.get("responseHeader", {}).get("partialResults") not in (None, False)
            or result.raw_response["response"].get("numFoundExact") is False):
        raise RuntimeError(f"Incomplete search results from {solr.url}")
    return result


def reindex_core(core, source_url, target_url, batch_size, dry_run):
    print(f"--- Reindexing core '{core}' ---", flush=True)
    fields, required, generated = load_schema(core)
    source = pysolr.Solr(f"{source_url}/{core}", timeout=120)
    target = None if dry_run else pysolr.Solr(f"{target_url}/{core}", timeout=120)
    if target is not None and checked_search(target, rows=0).hits:
        raise RuntimeError(f"Target core '{core}' is not empty; use a fresh index")

    cursor = "*"
    total = 0
    expected = None
    while True:
        page = checked_search(source, fl="*", rows=batch_size, sort="id asc", cursorMark=cursor)
        if expected is None:
            expected = page.hits
        next_cursor = page.raw_response.get("nextCursorMark")
        if not next_cursor or page.hits != expected:
            raise RuntimeError(f"Core '{core}': missing cursor or inconsistent source count")

        docs = []
        for source_doc in page.docs:  # Iterating the result itself would fetch further pages.
            doc = {name: value for name, value in source_doc.items() if name not in generated}
            unknown = doc.keys() - fields
            missing = required - doc.keys()
            if unknown or missing:
                raise ValueError(
                    f"Core '{core}', doc '{doc.get('id', '<no-id>')}': "
                    f"unexpected fields {sorted(unknown)}, missing required fields {sorted(missing)}"
                )
            docs.append(doc)

        if docs and target is not None:
            target.add(docs)
        total += len(docs)
        print(f"  {total}/{expected} documents", end="\r", flush=True)
        if next_cursor == cursor:
            break
        cursor = next_cursor

    if total != expected:
        raise RuntimeError(f"Core '{core}': read {total} documents, expected {expected}")
    if target is not None:
        target.commit()
        count = checked_search(target, rows=0).hits
        if count != total:
            raise RuntimeError(f"Core '{core}': target has {count} documents, expected {total}")
    print(f"\nCore '{core}': {total} documents {'validated' if dry_run else 'copied'}.")


def main():
    parser = argparse.ArgumentParser(description="Reindex PerMonik documents into fresh Solr cores.")
    parser.add_argument("--old-url", default="http://localhost:8983/solr", help="Source Solr base URL.")
    parser.add_argument("--new-url", default="http://localhost:8990/solr", help="Target Solr base URL.")
    parser.add_argument("--batch-size", type=int, default=2000, help="Cursor page size.")
    parser.add_argument("--cores", default=",".join(CORES), help="Comma-separated core names.")
    parser.add_argument("--dry-run", action="store_true", help="Read and validate the source without writing.")
    args = parser.parse_args()
    cores = {name.strip() for name in args.cores.split(",") if name.strip()}
    if not cores or cores.difference(CORES):
        parser.error(f"--cores must select from {', '.join(CORES)}")
    if args.batch_size < 1:
        parser.error("--batch-size must be positive")
    source_url = args.old_url.rstrip("/")
    target_url = args.new_url.rstrip("/")
    if not args.dry_run and source_url == target_url:
        parser.error("Source and target must be separate Solr instances")

    print(f"Source: {source_url}\nTarget: {target_url}\nDry run: {args.dry_run}")
    for core in CORES:
        if core in cores:
            reindex_core(core, source_url, target_url, args.batch_size, args.dry_run)
    print("Reindex finished.")


if __name__ == "__main__":
    main()
