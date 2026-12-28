"""Summarise ServerTickEndEvent by marked test interval, without rolling-window carryover."""
import csv,json,math,statistics,sys
from pathlib import Path
from collections import defaultdict

def profile(path):
    by=defaultdict(list)
    counter=-1
    for row in csv.DictReader(Path(path).open(encoding="utf8")):
        tick=int(row["tick"])
        ms=float(row["ms"])
        if tick<=counter or not (math.isfinite(ms) and ms>=0):
            raise ValueError("Invalid tick data")
        counter=tick
        by[row["label"]].append((tick,ms,int(row["online"]),int(row["active"])))
    result={}
    for phase,samples in by.items():
        d=sorted(ms for _,ms,_,_ in samples)
        def pct(f):return round(d[math.ceil(f*len(d))-1],3)
        worst=max(samples,key=lambda a:a[1])
        result[phase]=dict(n=len(d),start=samples[0][0],end=samples[-1][0],
             medianMs=round(statistics.median(d),3),p95Ms=pct(.95),p99Ms=pct(.99),peakMs=pct(1),
             peakAt=worst[0],peakOnline=worst[2],peakInGame=worst[3],over50ms=sum(ms>50 for ms in d))
    if not result:raise ValueError("No data")
    return result

if __name__=="__main__":
    if len(sys.argv)<2:raise SystemExit("tick_stats.py <measured.csv> ...")
    print(json.dumps({str(p):profile(p) for p in sys.argv[1:]},ensure_ascii=False,indent=2))
