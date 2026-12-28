"""Obtain the pinned, public compile dependencies. No deploy steps or credentials."""
import hashlib, sys, pathlib, subprocess, tempfile,zipfile

def pin(folder,check_only=False):
    folder=pathlib.Path(folder)
    expected=set()
    for row in pathlib.Path(__file__).with_name("artifacts.lock").read_text().splitlines():
        digest,rel,url=row.split()
        target=folder/rel
        expected.add(target)
        if target.is_symlink() or target.parent.is_symlink():raise ValueError(rel)
        if not target.is_file():
            if check_only:raise FileNotFoundError(rel)
            target.parent.mkdir(parents=True,exist_ok=True)
            with tempfile.TemporaryDirectory(dir=target.parent) as staged:
                f=pathlib.Path(staged)/"download.jar"
                subprocess.run(["curl","--proto","=https","--proto-redir","=https","-fsSL","--retry","2","--max-time","120","-o",str(f),url],check=True)
                if hashlib.sha256(f.read_bytes()).hexdigest()!=digest: raise ValueError("hash mismatch "+rel)
                f.replace(target)
        if hashlib.sha256(target.read_bytes()).hexdigest()!=digest or not zipfile.is_zipfile(target):
            raise ValueError("recheck "+rel)
    actual={p for p in folder.rglob("*.jar")}
    if actual!=expected:raise ValueError("unexpected jars "+str(actual-expected))
    print(f"Verified {len(expected)} dependency files")
if __name__=="__main__":
    import argparse
    cli=argparse.ArgumentParser()
    cli.add_argument("directory")
    cli.add_argument("--check-only",action="store_true")
    a=cli.parse_args()
    pin(a.directory,a.check_only)
