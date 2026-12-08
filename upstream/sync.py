#!/usr/bin/env python3
"""
Suivi du code repris de Komikku et de Suwayomi-Server.

    upstream/sync.py status [komikku|suwayomi]         commits amont pas encore intégrés
    upstream/sync.py update <nom> [--to REF] [--dry-run]

`update` :
  - entrées `copy`  : fusion à 3 voies (git merge-file) entre la version locale, la version amont au commit de
    référence et la nouvelle version amont. Nos modifications sont conservées, les conflits sont marqués
    <<<<<<< / >>>>>>> dans les fichiers.
  - entrées `watch` : le diff amont est écrit dans upstream/pending/<nom>-<commit>.diff pour être porté à la main.
  - le commit de référence est ensuite mis à jour dans upstream.conf.

Seulement la bibliothèque standard de Python 3.8+ et git.
"""

import argparse
import configparser
import os
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
CONF = HERE / "upstream.conf"


def git(repo, *args, check=True, binary=False):
    r = subprocess.run(["git", "-C", str(repo), *args], capture_output=True)
    if check and r.returncode != 0:
        sys.exit(f"git {' '.join(args)} : {r.stderr.decode(errors='replace').strip()}")
    return r.stdout if binary else r.stdout.decode(errors="replace")


def load_conf():
    conf = configparser.ConfigParser()
    conf.read(CONF, encoding="utf-8")
    return conf


def repo_for(name, section):
    env = os.environ.get(f"UPSTREAM_{name.upper()}_DIR")
    candidates = [Path(env)] if env else []
    if section.get("dir"):
        candidates.append((HERE / section["dir"]).resolve())
    for c in candidates:
        if (c / ".git").exists():
            return c
    cache = Path(os.environ.get("XDG_CACHE_HOME", Path.home() / ".cache")) / "komikku-desktop" / "upstream" / name
    if not (cache / ".git").exists():
        cache.parent.mkdir(parents=True, exist_ok=True)
        print(f"Clonage de {section['url']} dans {cache}…")
        subprocess.run(["git", "clone", "--filter=blob:none", "--no-checkout", section["url"], str(cache)], check=True)
    return cache


def fetch(repo, section):
    print(f"Récupération de {section['url']}…")
    r = subprocess.run(["git", "-C", str(repo), "fetch", "--quiet", section["url"], section["branch"]], capture_output=True)
    if r.returncode != 0:
        print(f"  (fetch impossible, utilisation de l'état local : {r.stderr.decode(errors='replace').strip()})")
        return git(repo, "rev-parse", f"origin/{section['branch']}", check=False).strip() or git(repo, "rev-parse", "HEAD").strip()
    return git(repo, "rev-parse", "FETCH_HEAD").strip()


def load_map(name):
    entries = []
    for line in (HERE / f"{name}.map").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        mode, local, remote = line.split("\t") if "\t" in line else line.split()
        if mode not in ("copy", "watch"):
            sys.exit(f"{name}.map : mode inconnu « {mode} »")
        entries.append((mode, local, remote))
    return entries


def files_at(repo, commit, path):
    if not path.endswith("/"):
        return [path] if _exists(repo, commit, path) else []
    out = git(repo, "ls-tree", "-r", "--name-only", commit, "--", path, check=False)
    return [l for l in out.splitlines() if l]


def _exists(repo, commit, path):
    return subprocess.run(["git", "-C", str(repo), "cat-file", "-e", f"{commit}:{path}"], capture_output=True).returncode == 0


def blob(repo, commit, path):
    if not _exists(repo, commit, path):
        return None
    return git(repo, "show", f"{commit}:{path}", binary=True)


def cmd_status(conf, names):
    for name in names:
        section = conf[name]
        repo = repo_for(name, section)
        target = fetch(repo, section)
        base = section["commit"]
        paths = sorted({r for _, _, r in load_map(name)})
        log = git(repo, "log", "--oneline", "--no-merges", f"{base}..{target}", "--", *paths).strip()
        print(f"\n== {name} : {base[:10]} → {target[:10]}")
        if not log:
            print("À jour.")
            continue
        print(log)
        for mode, local, remote in load_map(name):
            n = git(repo, "rev-list", "--count", f"{base}..{target}", "--", remote).strip()
            if n != "0":
                print(f"  [{mode}] {local}  ({n} commit(s) sur {remote})")


def cmd_update(conf, name, to, dry):
    section = conf[name]
    repo = repo_for(name, section)
    target = git(repo, "rev-parse", to).strip() if to else fetch(repo, section)
    base = section["commit"]
    if git(repo, "rev-parse", base).strip() == target:
        print("Déjà à jour.")
        return
    merged, added, conflicts, removed, watched = [], [], [], [], []
    pending = []

    for mode, local, remote in load_map(name):
        if mode == "watch":
            diff = git(repo, "diff", base, target, "--", remote)
            if diff:
                watched.append(local)
                pending.append(f"# ===== {local}  ←  {remote}\n{diff}")
            continue
        remote_files = sorted(set(files_at(repo, base, remote)) | set(files_at(repo, target, remote)))
        for rf in remote_files:
            lf = ROOT / (local + rf[len(remote):] if remote.endswith("/") else local)
            old, new = blob(repo, base, rf), blob(repo, target, rf)
            if old == new:
                continue
            rel = lf.relative_to(ROOT)
            if new is None:
                removed.append(str(rel))
                continue
            if not lf.exists():
                if old is None:
                    added.append(str(rel))
                    if not dry:
                        lf.parent.mkdir(parents=True, exist_ok=True)
                        lf.write_bytes(new)
                else:
                    print(f"  ignoré (supprimé localement) : {rel}")
                continue
            mine = lf.read_bytes()
            if b"\0" in mine or b"\0" in new:
                if mine == (old or b""):
                    merged.append(str(rel))
                    if not dry:
                        lf.write_bytes(new)
                else:
                    conflicts.append(f"{rel} (binaire modifié des deux côtés)")
                continue
            n = _merge(lf, old or b"", new, dry, base[:10], target[:10])
            (conflicts if n else merged).append(str(rel) + (f" ({n} conflit(s))" if n else ""))

    if pending and not dry:
        out = HERE / "pending" / f"{name}-{target[:10]}.diff"
        out.parent.mkdir(exist_ok=True)
        out.write_text("\n".join(pending), encoding="utf-8")
        print(f"Diff à porter à la main : {out.relative_to(ROOT)}")

    def show(title, items):
        if items:
            print(f"\n{title} :")
            for i in items:
                print(f"  {i}")

    show("Fusionnés", merged)
    show("Ajoutés", added)
    show("CONFLITS à résoudre", conflicts)
    show("Supprimés en amont (à vérifier)", removed)
    show("Ports à mettre à jour (watch)", watched)

    if not dry:
        _set_commit(name, target)
        print(f"\nRéférence {name} : {base[:10]} → {target[:10]}")
    else:
        print("\n(--dry-run : aucun fichier modifié)")


def _merge(local_file, old, new, dry, base_label, target_label):
    import tempfile

    with tempfile.TemporaryDirectory() as tmp:
        b, n = Path(tmp, "base"), Path(tmp, "new")
        b.write_bytes(old)
        n.write_bytes(new)
        r = subprocess.run(
            ["git", "merge-file", "-p", "-L", "local", "-L", f"amont {base_label}", "-L", f"amont {target_label}",
             str(local_file), str(b), str(n)],
            capture_output=True,
        )
        if r.returncode < 0 or r.returncode > 127:
            sys.exit(f"git merge-file a échoué sur {local_file}")
        if not dry:
            local_file.write_bytes(r.stdout)
        return r.returncode


def _set_commit(name, commit):
    lines = CONF.read_text(encoding="utf-8").splitlines(keepends=True)
    current = None
    for i, line in enumerate(lines):
        s = line.strip()
        if s.startswith("[") and s.endswith("]"):
            current = s[1:-1]
        elif current == name and s.startswith("commit"):
            lines[i] = f"commit = {commit}\n"
    CONF.write_text("".join(lines), encoding="utf-8")


def main():
    conf = load_conf()
    p = argparse.ArgumentParser(description="Suivi du code repris de Komikku et Suwayomi-Server")
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("status")
    s.add_argument("name", nargs="?", choices=conf.sections())
    u = sub.add_parser("update")
    u.add_argument("name", choices=conf.sections())
    u.add_argument("--to", help="commit / branche / tag amont (défaut : dernière version de la branche)")
    u.add_argument("--dry-run", action="store_true")
    a = p.parse_args()
    if a.cmd == "status":
        cmd_status(conf, [a.name] if a.name else conf.sections())
    else:
        cmd_update(conf, a.name, a.to, a.dry_run)


if __name__ == "__main__":
    main()
