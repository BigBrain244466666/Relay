"""Bounded metadata records for user-approved offline library exchange."""
def clean_metadata(rows):
    if not isinstance(rows,list) or len(rows)>500: raise ValueError('Invalid metadata list')
    result=[]; seen=set()
    for t in rows:
        if not isinstance(t,dict): raise ValueError('Invalid metadata row')
        ident=t.get('id')
        if not isinstance(ident,str) or not 0<len(ident)<=2048 or ident in seen: raise ValueError('Invalid or duplicate track ID')
        seen.add(ident); row={'id':ident}
        for k in ('title','artist','album','date','folder'):
            if isinstance(t.get(k),str): row[k]=t[k][:500]
        if isinstance(t.get('playlists'),list): row['playlists']=list(dict.fromkeys(x[:120] for x in t['playlists'][:100] if isinstance(x,str) and x.strip()))
        if isinstance(t.get('favorite'),bool): row['favorite']=t['favorite']
        clock=t.get('favoriteClock')
        if isinstance(clock,int) and not isinstance(clock,bool) and 0<clock<2**53: row['favoriteClock']=clock
        result.append(row)
    return result
