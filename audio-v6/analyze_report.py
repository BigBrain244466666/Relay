"""Read-only audit of automatic Relay benchmark JSON (stdlib only).
Reports complete samples only; GPU is the busiest attributed engine, not total device load.
"""
import argparse, collections, hashlib, json, statistics
from pathlib import Path

def mean(xs):
    return round(statistics.mean(xs), 3) if xs else None

def audit(path):
    raw=path.read_bytes()
    report=json.loads(raw.decode('utf-8-sig'))
    result={'file':path.name,'sha256':hashlib.sha256(raw).hexdigest(),'fixture':report['fixture'],'status':report['status'],'phases':[]}
    for p in report['phases']:
        if p['status']!='completed':
            result['phases'].append({'id':p['id'],'status':p['status']})
            continue
        samples=p['samples']; mem=[s for s in samples if s['memory_complete']]; cpu=[s for s in samples if s['cpu_complete']]
        ids={q['identity']:q['name'].lower() for s in samples for q in s['processes']}
        roles=sorted(set(ids.values()))
        def values(group,key,role):
            return [sum(q[key] for q in s['processes'] if q['name'].lower()==role and q[key] is not None) for s in group]
        by_role={role:{'private_mib':mean([v/1048576 for v in values(mem,'private_bytes',role)]),'cpu_pct':mean(values(cpu,'cpu_machine_pct',role))} for role in roles}
        gpu=collections.defaultdict(lambda:collections.defaultdict(list))
        good=[g for g in p.get('gpu_samples',[]) if g['status']=='ok']
        for g in good:
            per=collections.defaultdict(dict)
            for c in g['counters']:
                role=ids.get(c['identity'])
                if role is None: continue
                k=c['kind'];key=(c['identity'],c['instance'])
                per[(role,k)][key]=c['value']
            for (role,k),m in per.items():
                # Max per role, never sum engines or shared GPU allocations.
                gpu[role][k].append(max(m.values())/(1048576 if k.endswith('_bytes') else 1))
        gpu_out={role:{k:{'mean_max':mean(v),'observations':len(v)} for k,v in kinds.items()} for role,kinds in gpu.items()}
        result['phases'].append({'id':p['id'],'status':'completed','memory_samples':len(mem),'cpu_samples':len(cpu),'private_mib':mean([s['private_bytes']/1048576 for s in mem]),'cpu_pct':mean([s['cpu_machine_pct'] for s in cpu]),'roles':by_role,'gpu_ok_samples':len(good),'gpu_per_role_max':gpu_out,'frame_p95_ms':p['frame_ms']['p95'] if p.get('frame_ms') else None})
    return result

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('report',nargs='+',type=Path)
    args=parser.parse_args()
    print(json.dumps([audit(p) for p in args.report],indent=2))
