"""Acquire small, attributed test slices and pinned workstation inputs. Python 3.10+."""
import argparse
import csv
import hashlib
import io
import json
import os
from pathlib import Path
import struct
import tarfile
import urllib.request
import wave
import zipfile

import numpy as np

FLEURS = "70bb2e84b976b7e960aa89f1c648e09c59f894dd"
BASE = f"https://huggingface.co/datasets/google/fleurs/resolve/{FLEURS}/data"
LOCALES = ("en_us", "hi_in", "kn_in")
MIB = 1024**2
# Previous project reservation (1.5 GiB) plus earlier AAR/model receipt (55,205,151).
# This stage's 240 MiB limit leaves room below the cumulative 2 GiB cap.
LIMIT = 240 * MIB
PINS = {
    "tqdm.whl": ("https://files.pythonhosted.org/packages/d0/30/dc54f88dd4a2b5dc8a0279bdd7270e735851848b762aeb1c1184ed1f6b14/tqdm-4.67.1-py3-none-any.whl", "26445eca388f82e72884e0d580d5464cd801a3ea01e63e5601bdff9ba6a48de2", 100000),
    "vosk-win.whl": ("https://files.pythonhosted.org/packages/c0/4c/deb0861f7da9696f8a255f1731bb73e9412cca29c4b3888a3fcb2a930a59/vosk-0.3.45-py3-none-win_amd64.whl", "6994ddc68556c7e5730c3b6f6bad13320e3519b13ce3ed2aa25a86724e7c10ac", 14*MIB),
    "whisper-win-cp310.whl": ("https://files.pythonhosted.org/packages/04/d1/d4d164e67d81ea0b3b245e7ac3eb1bdb3de51e70b7e0f6eaeed105d1706d/pywhispercpp-1.5.1-cp310-cp310-win_amd64.whl", "2b07bfe9d161546e4d9e1379b8f8b4cf53b6217f0dc03f37c00646e8906fbf71", 2*MIB),
    "vosk-model-small-hi-0.22.zip": ("https://huggingface.co/localstack/vosk-models/resolve/134b459/vosk-model-small-hi-0.22.zip", "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48", 43*MIB),
    "ggml-tiny-q5_1.bin": ("https://huggingface.co/ggerganov/whisper.cpp/resolve/f281eb4/ggml-tiny-q5_1.bin", "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7", 32*MIB),
}

def sha(data):
    return hashlib.sha256(data).hexdigest()

def save(path, obj):
    tmp = path.with_suffix(".writing")
    tmp.write_text(json.dumps(obj, ensure_ascii=False, indent=2), encoding="utf-8")
    os.replace(tmp, path)

def acquire(out, name, url, bound, digest=None, prefix=False):
    """Account each request's reserved maximum first, including unsuccessful transfers."""
    meta = out/"acquisition.json"
    ledger = json.loads(meta.read_text()) if meta.exists() else {"reserved_bytes": 0, "attempts": []}
    path = out/name
    if path.exists():
        actual = sha(path.read_bytes())
        if not any(x.get("sha256")==actual and x["name"]==name for x in ledger["attempts"]):
            raise ValueError("Cached file lacks matching receipt: "+name)
        if digest and actual!=digest:
            raise ValueError("Cached digest mismatch")
        return path
    if ledger["reserved_bytes"] + bound > LIMIT:
        raise RuntimeError("Campaign acquisition reserve reached")
    entry = dict(name=name, url=url, allowance=bound)
    ledger["attempts"].append(entry)
    ledger["reserved_bytes"] += bound
    save(meta,ledger)
    remaining = bound
    part = out/(name+".part")
    try:
        headers = {"Range":f"bytes=0-{bound-1}"} if prefix else {}
        with urllib.request.urlopen(urllib.request.Request(url,headers=headers),timeout=45) as res, part.open("xb") as f:
            if not prefix and int(res.headers.get("Content-Length","0"))>bound:
                raise ValueError("File exceeds cap")
            if prefix and res.status==206 and not res.headers.get("Content-Range","").startswith("bytes 0-"):
                raise ValueError("Unexpected start offset")
            while remaining:
                data=res.read(min(remaining,65536))
                if not data: break
                remaining-=len(data)
                f.write(data)
        actual=sha(part.read_bytes())
        if digest and digest!=actual: raise ValueError("SHA-256 mismatch")
        entry.update(sha256=actual,bytes=bound-remaining)
        os.replace(part,path)
        return path
    finally:
        ledger["reserved_bytes"]-=remaining
        save(meta,ledger)

def pcm16(audio):
    if audio[:4]!=b"RIFF" or audio[8:12]!=b"WAVE": raise ValueError("Expected WAV")
    pos=12
    while pos+8<=len(audio):
        kind=audio[pos:pos+4]
        size=struct.unpack_from("<I",audio,pos+4)[0]
        value=audio[pos+8:pos+8+size]
        if len(value)!=size: raise ValueError("Truncated WAV")
        if kind==b"fmt ":
            fmt,ch,rate,_,_,bits=struct.unpack_from("<HHIIHH",value)
        if kind==b"data": samples=value
        pos+=8+size+(size%2)
    if (ch,rate)!=(1,16000):raise ValueError("Unexpected FLEURS format")
    if (fmt,bits)==(1,16):return samples
    if (fmt,bits)==(3,32):
        return np.clip(np.rint(np.frombuffer(samples,"<f4")*32768),-32768,32767).astype("<i2").tobytes()
    raise ValueError(f"Unsupported FLEURS encoding {fmt}/{bits}")

def corpus(out, loc):
    tsv=acquire(out,loc+".tsv",f"{BASE}/{loc}/test.tsv",2*MIB)
    rows={row[1]: row for row in csv.reader(tsv.read_text(encoding="utf-8").splitlines(),delimiter="\t") if len(row)>=7}
    prefix=acquire(out,loc+".tgz.prefix",f"{BASE}/{loc}/audio/test.tar.gz",18*MIB,prefix=True)
    clips=[]
    ids=set()
    with tarfile.open(prefix,mode="r|gz") as archive:
        for member in archive:
            name=Path(member.name).name
            if not member.isfile() or name not in rows: continue
            row=rows[name]
            if row[0] in ids or int(row[5])>30*16000: continue
            audio=archive.extractfile(member).read()
            pcm=pcm16(audio)
            if len(pcm)//2!=int(row[5]):raise ValueError("Sample count mismatch")
            target=out/(loc+"-"+name)
            with wave.open(str(target),"wb") as w:
                w.setparams((1,2,16000,0,"NONE","not compressed")); w.writeframes(pcm)
            clips.append(dict(file=target.name,sha256=sha(target.read_bytes()),original_sha256=sha(audio),reference=row[3],
                prompt_id=row[0],gender=row[6],seconds=len(pcm)/32000,source_name=name))
            ids.add(row[0])
            if len(clips)==8:break
    if len(clips)!=8:raise ValueError(f"Only {len(clips)} eligible clips in prefix")
    save(out/(loc+".json"),dict(source="Google FLEURS",revision=FLEURS,license="CC-BY-4.0",locale=loc,split="test",clips=clips))

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("directory",type=Path)
    args=parser.parse_args()
    dest=args.directory.resolve()
    dest.mkdir(exist_ok=True,parents=True)
    failures={}
    for name,(url,digest,bound) in PINS.items():
        try:
            acquire(dest,name,url,bound,digest)
            print("Verified",name,flush=True)
        except Exception as e:
            failures[name]=str(e); print(name,str(e),flush=True)
    for loc in LOCALES:
        try:
            corpus(dest,loc); print("Prepared 8 speech clips",loc,flush=True)
        except Exception as e:
            failures[loc]=str(e); print(loc,str(e),flush=True)
    save(dest/"acquisition-errors.json",failures)
    return bool(failures)
if __name__=="__main__":raise SystemExit(main())
