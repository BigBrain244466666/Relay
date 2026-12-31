"""Generate a read-only manifest from an OFFLINE COPY of Relay 5's database.
Never opens the default user's library implicitly; never writes inside a legacy library.
"""
import argparse
import hashlib
import json
import re
import sqlite3
from contextlib import closing
from pathlib import Path

SAVED_NAME = re.compile(r"[0-9a-f]{64}-[0-9a-f]{64}\.[a-z0-9]+")

def export(db_path, audio_root, verify=False):
    db_path = Path(db_path).resolve(strict=True)
    audio_root = Path(audio_root).resolve(strict=True)
    if any(Path(str(db_path) + suffix).exists() for suffix in ("-wal", "-journal", "-shm")):
        raise ValueError("Database has journal/WAL files. Close Relay and create a consistent snapshot first.")
    # immutable on an explicitly offline copy. No SQL write or journal creation.
    uri = db_path.as_uri() + "?mode=ro&immutable=1"
    tracks, missing = [], []
    with closing(sqlite3.connect(uri, uri=True)) as db:
        for track_id, filename, sha, size, mime, metadata, used, folder in db.execute(
            "SELECT t.id,t.filename,t.sha,t.size,t.mime,t.metadata,t.used,l.folder "
            "FROM tracks t LEFT JOIN locations l ON l.filename=t.filename ORDER BY t.used DESC"
        ):
            try:
                if not SAVED_NAME.fullmatch(filename):
                    raise ValueError("invalid filename")
                # Explicit custom locations recorded by v5 may be on another drive.
                base = Path(folder) if folder else audio_root / "Songs"
                if not base.is_absolute() or base.is_symlink():
                    raise ValueError("unsafe base folder")
                path = base / filename
                if path.is_symlink() or not path.is_file() or path.stat().st_size != size:
                    raise ValueError("missing, linked or wrong-sized audio")
                if verify:
                    with path.open("rb") as f:
                        if hashlib.file_digest(f, "sha256").hexdigest() != sha:
                            raise ValueError("SHA-256 mismatch")
                meta = json.loads(metadata)
                if not isinstance(meta, dict) or meta.get("id") != track_id:
                    raise ValueError("metadata ID mismatch")
                tracks.append({"id":track_id,"path":str(path.resolve()),"title":str(meta.get("title") or track_id),
                               "artist":str(meta.get("artist") or ""),"mime":mime,"size":size,
                               "sha256":sha,"used":used,"legacy_metadata":meta})
            except (ValueError,OSError,TypeError) as exc:
                missing.append({"id":track_id,"reason":str(exc)})
    return {"schema":"relay-v5-readonly-1","hash_verified":verify,"tracks":tracks,"missing":missing}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--snapshot", type=Path, required=True)
    p.add_argument("--audio-root", type=Path, required=True)
    p.add_argument("--output", type=Path, required=True)
    p.add_argument("--verify", action="store_true")
    args=p.parse_args()
    output=args.output.resolve()
    root=args.audio_root.resolve()
    if output.is_relative_to(root) or output.is_relative_to(args.snapshot.resolve().parent):
        p.error("Output must be outside both the legacy audio root and snapshot directory.")
    result=export(args.snapshot,root,args.verify)
    # Exclusive creation, no overwrite.
    with output.open("x",encoding="utf-8") as f:
        json.dump(result,f,ensure_ascii=False,indent=2,allow_nan=False)
    print(f"{len(result['tracks'])} usable tracks; {len(result['missing'])} blocked/missing.")

if __name__=="__main__":
    main()
