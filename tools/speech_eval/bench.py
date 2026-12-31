"""Run a single local ASR engine/language per Windows process after acquire.py."""
import argparse
import ctypes as c
import hashlib
import json
import os
from pathlib import Path
import platform
import shutil
import sys
import time
import unicodedata as ud
import wave
import zipfile

import numpy as np
from acquire import PINS, save, sha

LANG = {"en_us": "en", "hi_in": "hi", "kn_in": "kn"}
EN_HASH = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"

def normalize(text):
    folded = ud.normalize("NFC", text).casefold()
    return " ".join("".join(" " if ud.category(ch).startswith("P") else ch for ch in folded).split())

def distance(a, b):
    prev = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        line = [i]
        for j, y in enumerate(b, 1):
            line.append(min(prev[j]+1, line[-1]+1, prev[j-1]+(x!=y)))
        prev = line
    return prev[-1]

def script_ok(text, lang):
    letters = [ch for ch in text if ud.category(ch).startswith("L")]
    script = {"en":"LATIN", "hi":"DEVANAGARI", "kn":"KANNADA"}[lang]
    return bool(letters) and sum(script in ud.name(ch,"") for ch in letters) > len(letters)/2

def read_wav(path):
    with wave.open(str(path),"rb") as stream:
        if (stream.getsampwidth(),stream.getframerate(),stream.getnchannels()) != (2,16000,1):
            raise ValueError("Expected 16 kHz mono PCM16 fixture")
        return stream.readframes(stream.getnframes())

def noisy(pcm, name):
    x = np.frombuffer(pcm,"<i2").astype("float64")
    rng = np.random.default_rng(int(hashlib.sha256(name.encode()).hexdigest()[:16],16))
    n = rng.standard_normal(len(x))
    n *= np.sqrt(np.mean(x*x) / np.mean(n*n)) / 10**(12/20)
    return np.clip(np.rint(x+n),-32768,32767).astype("<i2").tobytes()

def peak_mib():
    class Memory(c.Structure):
        _fields_ = [("cb", c.c_uint32),("faults", c.c_uint32)] + [
            (name,c.c_size_t) for name in ("peak","working","pp","p","np","n","pf","ppf")]
    m=Memory()
    m.cb=c.sizeof(m)
    if not c.windll.psapi.GetProcessMemoryInfo(c.c_void_p(-1), c.byref(m),m.cb):
        raise OSError("GetProcessMemoryInfo failed")
    return round(m.peak/1048576,2)

def extract(path, expected, folder):
    if sha(path.read_bytes()) != expected:
        raise ValueError("Archive hash mismatch: "+path.name)
    folder.mkdir(exist_ok=True,parents=True)
    with zipfile.ZipFile(path) as archive:
        archive.extractall(folder)

def vosk_engine(folder, pack):
    libdir=folder/"vosk"
    dlls=os.add_dll_directory(str(libdir))
    lib=c.CDLL(str(libdir/"libvosk.dll"))
    def bind(name, ret, *args):
        f=getattr(lib,"vosk_"+name)
        f.restype=ret
        f.argtypes=args
        return f
    vp,cp=c.c_void_p,c.c_char_p
    bind("set_log_level",None,c.c_int)(-1)
    new=bind("recognizer_new",vp,vp,c.c_float)
    free=bind("recognizer_free",None,vp)
    accept=bind("recognizer_accept_waveform",c.c_int,vp,cp,c.c_int)
    result=bind("recognizer_result",cp,vp)
    final=bind("recognizer_final_result",cp,vp)
    t=time.perf_counter()
    model=bind("model_new",vp,cp)(str(pack).encode("utf-8"))
    if not model:raise RuntimeError("Could not open Vosk model")
    load=time.perf_counter()-t
    def run(pcm):
        r=new(model,16000.)
        if not r:raise RuntimeError("Could not create Vosk recognizer")
        try:
            parts=[]
            for i in range(0,len(pcm),8192):
                data=pcm[i:i+8192]
                status=accept(r,data,len(data))
                if status<0:raise RuntimeError("Vosk decode failed")
                if status:parts.append(json.loads(result(r))["text"])
            parts.append(json.loads(final(r))["text"])
            return " ".join(x for x in parts if x)
        finally:
            free(r)
    def close():
        bind("model_free",None,vp)(model)
        dlls.close()
    return run,close,load

def whisper_engine(folder,model_file,language):
    for dll in folder.glob("*.data/platlib/*.dll"):
        shutil.copyfile(dll,folder/dll.name)
    # delvewheel's native DLLs share the extension module's location in an installed wheel.
    dll_dir=os.add_dll_directory(str(folder))
    sys.path.insert(0,str(folder))
    from pywhispercpp.model import Model
    t=time.perf_counter()
    model=Model(str(model_file),n_threads=2,context_params={"use_gpu":False},
                print_progress=False,print_realtime=False,print_timestamps=False,print_special=False)
    load=time.perf_counter()-t
    def run(pcm):
        x=np.frombuffer(pcm,"<i2").astype("f4")/32768
        segments=model.transcribe(x,language=language,no_context=True,translate=False,temperature=0.,temperature_inc=0.)
        return " ".join(seg.text.strip() for seg in segments).strip()
    return run,dll_dir.close,load

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("inputs",type=Path); ap.add_argument("evidence",type=Path)
    ap.add_argument("engine",choices=["vosk","whisper"]); ap.add_argument("locale",choices=LANG)
    ap.add_argument("--english-pack",type=Path); ap.add_argument("--smoke",type=Path)
    a=ap.parse_args()
    inp=a.inputs.resolve(); a.evidence.mkdir(exist_ok=True,parents=True)
    output=a.evidence/(a.engine+"-"+a.locale+".json")
    lang=LANG[a.locale]
    corpus=json.loads((inp/(a.locale+".json")).read_text(encoding="utf-8"))
    rec=dict(engine=a.engine,locale=a.locale,os=platform.platform(),cpu=platform.processor(),
             python=platform.python_version(),numpy=np.__version__,corpus_revision=corpus["revision"],
             license=corpus["license"],memory_method="Windows process peak working set; fresh process for engine/language",clips=[])
    if a.engine=="vosk":
        wheel="vosk-win.whl"
        root=inp/"win-vosk"
        extract(inp/wheel,PINS[wheel][1],root)
        archive=a.english_pack if lang=="en" else inp/"vosk-model-small-hi-0.22.zip"
        digest=EN_HASH if lang=="en" else PINS[archive.name][1]
        extract(archive,digest,inp/"vosk-packs")
        run,close,load=vosk_engine(root,inp/"vosk-packs"/archive.stem)
        rec.update(model=archive.stem,model_bytes=archive.stat().st_size,model_sha256=digest,runtime="Vosk Windows 0.3.45")
    else:
        wheel="whisper-win-cp310.whl"; root=inp/"win-whisper"
        extract(inp/wheel,PINS[wheel][1],root)
        extract(inp/"tqdm.whl",PINS["tqdm.whl"][1],root)
        model=inp/"ggml-tiny-q5_1.bin"
        if sha(model.read_bytes())!=PINS[model.name][1]:raise ValueError("Quantized weights mismatch")
        run,close,load=whisper_engine(root,model,lang)
        rec.update(model=model.name,model_bytes=model.stat().st_size,model_sha256=PINS[model.name][1],runtime="pywhispercpp 1.5.1 Windows CPU, greedy, two threads")
    rec["load_seconds"]=load
    try:
        if lang=="en":
            pcm=read_wav(a.smoke)
            t=time.perf_counter(); text=run(pcm)
            rec["historical_smoke"]=dict(reference="go forward ten meters",hypothesis=text,seconds=time.perf_counter()-t,
                sha256=sha(a.smoke.read_bytes()),exact=normalize(text)=="go forward ten meters")
        for arm in ("clean","noisy_12dB"):
            for item in corpus["clips"]:
                path=inp/item["file"]
                if sha(path.read_bytes())!=item["sha256"]:raise ValueError("Fixture digest mismatch")
                pcm=read_wav(path)
                if arm!="clean": pcm=noisy(pcm,item["file"])
                t=time.perf_counter(); text=run(pcm); elapsed=time.perf_counter()-t
                ref,hyp=normalize(item["reference"]),normalize(text)
                rw,hw=ref.split(),hyp.split()
                rc,hc=ref.replace(" ",""),hyp.replace(" ","")
                rec["clips"].append(dict(**item,arm=arm,hypothesis=text,decode_seconds=elapsed,
                    words=len(rw),chars=len(rc),word_errors=distance(rw,hw),char_errors=distance(rc,hc),script_ok=script_ok(hyp,lang)))
                rec["peak_working_set_mib"]=peak_mib()
                save(output,rec)
        rec["arms"]={}
        for arm in ("clean","noisy_12dB"):
            rows=[x for x in rec["clips"] if x["arm"]==arm]
            total=lambda key:sum(row[key] for row in rows)
            wer=total("word_errors")/total("words"); cer=total("char_errors")/total("chars")
            rec["arms"][arm]=dict(n=len(rows),wer=wer,cer=cer,audio_seconds=total("seconds"),decode_seconds=total("decode_seconds"),
                rtf=total("decode_seconds")/total("seconds"),expected_script=sum(x["script_ok"] for x in rows))
        clean=rec["arms"]["clean"]
        rec["quality_gate"]=clean["n"]==8 and clean["wer"]<=0.5 and clean["cer"]<=0.25 and clean["expected_script"]==8 and rec.get("historical_smoke",{}).get("exact",True)
        save(output,rec)
        print(a.engine,lang,"gate",rec["quality_gate"],clean,flush=True)
    finally:close()

if __name__=="__main__":main()
