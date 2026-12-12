"""Relay Connect: bounded opaque WebSocket transport. Never terminates the inner TLS."""
import asyncio, hashlib, hmac, os, re, secrets
from aiohttp import web, WSMsgType

ID = re.compile(r'[a-f0-9]{48}\Z')
MAX_HOSTS = 8
MAX_PER_HOST = 8
MAX_FRAME = 65536

def create_app(key):
    if len(key) < 32: raise ValueError('RELAY_CONNECT_KEY must contain at least 32 characters')
    hosts, pending, counts = {}, {}, {}
    def authorized(r):
        secret=r.headers.get('Authorization','').removeprefix('Bearer ')
        return (hmac.compare_digest(r.headers.get('X-Relay-Access',''),key) and len(secret)==64
            and hmac.compare_digest(hashlib.sha256(secret.encode()).hexdigest()[:48],r.match_info['rid']))
    def socket(): return web.WebSocketResponse(max_msg_size=MAX_FRAME, heartbeat=25, compress=False)
    async def health(r): return web.json_response({'service':'Relay Connect','protocol':1})
    async def host(r):
        rid=r.match_info['rid']
        if not authorized(r): raise web.HTTPForbidden()
        if rid not in hosts and len(hosts)>=MAX_HOSTS: raise web.HTTPServiceUnavailable()
        ws=socket(); await ws.prepare(r)
        previous=hosts.get(rid); hosts[rid]=ws
        if previous: await previous.close()
        try:
            await ws.send_str('ready')
            async for msg in ws:
                if msg.type == WSMsgType.TEXT and msg.data=='ping': await ws.send_str('pong')
                else: break
        finally:
            if hosts.get(rid) is ws: hosts.pop(rid,None)
        return ws
    async def attach(r):
        rid=r.match_info['rid']; ticket=r.match_info['ticket']; p=pending.get((rid,ticket))
        if not authorized(r) or p is None or p[0].done(): raise web.HTTPForbidden()
        future,done=p; ws=socket(); await ws.prepare(r)
        if future.done(): await ws.close(); return ws
        future.set_result(ws)
        try: await done.wait()
        finally: await ws.close()
        return ws
    async def pump(src,dst):
        async for m in src:
            if m.type != WSMsgType.BINARY: break
            await asyncio.wait_for(dst.send_bytes(m.data),30)
    async def client(r):
        rid=r.match_info['rid']; control=hosts.get(rid)
        if not ID.fullmatch(rid) or control is None or control.closed: raise web.HTTPServiceUnavailable(text='PC is offline or not registered')
        if counts.get(rid,0)>=MAX_PER_HOST: raise web.HTTPTooManyRequests()
        counts[rid]=counts.get(rid,0)+1
        ticket=secrets.token_hex(16); future=asyncio.get_running_loop().create_future(); done=asyncio.Event(); pending[rid,ticket]=(future,done)
        ws=socket(); other=None; tasks=[]
        try:
            await ws.prepare(r); await control.send_str(ticket)
            other=await asyncio.wait_for(future,12)
            await other.send_str('ready'); await ws.send_str('ready')
            tasks=[asyncio.create_task(pump(ws,other)),asyncio.create_task(pump(other,ws))]
            await asyncio.wait(tasks,return_when=asyncio.FIRST_COMPLETED)
        except (asyncio.TimeoutError,ConnectionError,RuntimeError): pass
        finally:
            for t in tasks:t.cancel()
            if tasks: await asyncio.gather(*tasks,return_exceptions=True)
            pending.pop((rid,ticket),None); done.set()
            if not future.done():future.cancel()
            counts[rid]-=1
            if counts[rid]==0: counts.pop(rid,None)
            if other is not None: await other.close()
            await ws.close()
        return ws
    app=web.Application(client_max_size=MAX_FRAME)
    app.add_routes([web.get('/',health),web.get('/host/{rid}',host),web.get('/attach/{rid}/{ticket}',attach),web.get('/client/{rid}',client)])
    return app

if __name__=='__main__':web.run_app(create_app(os.environ['RELAY_CONNECT_KEY']),host='0.0.0.0',port=int(os.environ.get('PORT','8080')),access_log=None)
